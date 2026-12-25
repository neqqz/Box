package com.google.ai.edge.gallery.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.tensorflow.lite.Interpreter

data class ClassificationPrediction(
  val label: String,
  val score: Float,
)

object TfliteImageHelper {

  private class CachedInterpreter(val interpreter: Interpreter) {
    val lock = Any()
  }

  private val cache = mutableMapOf<String, CachedInterpreter>()
  private val cacheLock = Any()

  private fun createInterpreter(context: Context, assetPath: String, threads: Int = 4): Interpreter {
    val bytes = context.assets.open(assetPath).use { it.readBytes() }
    val buffer = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
    buffer.put(bytes)
    buffer.rewind()
    return Interpreter(buffer, Interpreter.Options().apply { numThreads = threads })
  }

  private fun getOrLoad(context: Context, assetPath: String): CachedInterpreter =
    synchronized(cacheLock) {
      cache.getOrPut(assetPath) { CachedInterpreter(createInterpreter(context, assetPath)) }
    }

  suspend fun preload(context: Context, assetPath: String) {
    withContext(Dispatchers.Default) {
      getOrLoad(context.applicationContext, assetPath)
    }
  }

  fun release(assetPath: String) {
    val entry = synchronized(cacheLock) { cache.remove(assetPath) } ?: return
    synchronized(entry.lock) {
      runCatching { entry.interpreter.close() }
    }
  }

  private inline fun <T> withInterpreter(
    context: Context,
    assetPath: String,
    block: (Interpreter) -> T,
  ): T {
    val entry = getOrLoad(context.applicationContext, assetPath)
    return synchronized(entry.lock) { block(entry.interpreter) }
  }

  /** Returns `(height, width, isNchw)` from a 4D `[1, ...]` input tensor shape. */
  private fun inputLayout(inShape: IntArray): Triple<Int, Int, Boolean> =
    if (inShape.size == 4 && inShape[1] == 3) {
      Triple(inShape[2], inShape[3], true)
    } else {
      Triple(inShape[1], inShape[2], false)
    }

  suspend fun removeBackground(context: Context, bitmap: Bitmap): Bitmap =
    withContext(Dispatchers.Default) {
      withInterpreter(context, "bgremoval_models/u2net_fp16.tflite") { interp ->
        val inShape = interp.getInputTensor(0).shape()
        val (h, w, isNchw) = inputLayout(inShape)
        val count = w * h

        val maxSide = maxOf(bitmap.width, bitmap.height)
        val work = if (maxSide <= 2048) {
          bitmap
        } else {
          val scale = 2048f / maxSide
          Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * scale).toInt().coerceAtLeast(1),
            (bitmap.height * scale).toInt().coerceAtLeast(1),
            true,
          )
        }
        val scaled = Bitmap.createScaledBitmap(work, w, h, true)
        val pixels = IntArray(count)
        scaled.getPixels(pixels, 0, w, 0, 0, w, h)
        if (scaled !== work) scaled.recycle()

        // Exact U²-Net preprocessing from APK v3.5.8 (I1liOoi.java:28-51).
        var maxRgb = 0
        for (i in 0 until count) {
          val p = pixels[i]
          val r = (p shr 16) and 0xFF
          val g = (p shr 8) and 0xFF
          val b = p and 0xFF
          if (r > maxRgb) maxRgb = r
          if (g > maxRgb) maxRgb = g
          if (b > maxRgb) maxRgb = b
        }
        val denom = if (maxRgb == 0) 1f else maxRgb.toFloat()

        val inBuf = ByteBuffer.allocateDirect(count * 3 * 4).order(ByteOrder.nativeOrder())
        val floats = FloatArray(count * 3)
        if (isNchw) {
          for (i in 0 until count) {
            val p = pixels[i]
            floats[i] = ((((p shr 16) and 0xFF) / denom) - 0.485f) / 0.229f
            floats[count + i] = ((((p shr 8) and 0xFF) / denom) - 0.456f) / 0.224f
            floats[count * 2 + i] = (((p and 0xFF) / denom) - 0.406f) / 0.225f
          }
        } else {
          for (i in 0 until count) {
            val p = pixels[i]
            val base = i * 3
            floats[base] = ((((p shr 16) and 0xFF) / denom) - 0.485f) / 0.229f
            floats[base + 1] = ((((p shr 8) and 0xFF) / denom) - 0.456f) / 0.224f
            floats[base + 2] = (((p and 0xFF) / denom) - 0.406f) / 0.225f
          }
        }
        inBuf.asFloatBuffer().put(floats)
        inBuf.rewind()

        val outShape = interp.getOutputTensor(0).shape()
        val (outH, outW) = if (outShape.size == 4 && outShape[1] == 1) {
          outShape[2] to outShape[3]
        } else {
          outShape[1] to outShape[2]
        }
        val outCount = outW * outH
        val outBuf = ByteBuffer.allocateDirect(outCount * 4).order(ByteOrder.nativeOrder())
        interp.run(inBuf, outBuf)
        outBuf.rewind()
        val maskVals = FloatArray(outCount)
        outBuf.asFloatBuffer().get(maskVals)

        // Exact min/max normalization & DST_IN compositing (I1liOilllO.java:221-254).
        var minV = Float.MAX_VALUE
        var maxV = -Float.MAX_VALUE
        for (v in maskVals) {
          if (v < minV) minV = v
          if (v > maxV) maxV = v
        }
        val range = (maxV - minV).let { if (it < 1e-6f) 1f else it }
        val maskPixels = IntArray(outCount)
        for (i in 0 until outCount) {
          val a = (((maskVals[i] - minV) / range).coerceIn(0f, 1f) * 255f + 0.5f).toInt()
          maskPixels[i] = a shl 24
        }
        val mask = Bitmap.createBitmap(maskPixels, outW, outH, Bitmap.Config.ARGB_8888)
        val resizedMask = Bitmap.createScaledBitmap(mask, work.width, work.height, true)
        if (resizedMask !== mask) mask.recycle()

        val result = Bitmap.createBitmap(work.width, work.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        canvas.drawColor(0, PorterDuff.Mode.CLEAR)
        canvas.drawBitmap(work, 0f, 0f, null)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
          xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
        canvas.drawBitmap(resizedMask, 0f, 0f, paint)
        resizedMask.recycle()
        if (work !== bitmap) work.recycle()
        result
      }
    }

  suspend fun classifyImage(
    context: Context,
    assetPath: String,
    labelsAssetPath: String,
    bitmap: Bitmap,
    topK: Int = 5,
  ): List<ClassificationPrediction> = withContext(Dispatchers.Default) {
    val labels = context.assets.open(labelsAssetPath).bufferedReader().use { it.readLines() }
    withInterpreter(context, assetPath) { interp ->
      val inShape = interp.getInputTensor(0).shape()
      val (h, w, isNchw) = inputLayout(inShape)
      val count = w * h
      val scaled = Bitmap.createScaledBitmap(bitmap, w, h, true)
      val pixels = IntArray(count)
      scaled.getPixels(pixels, 0, w, 0, 0, w, h)
      if (scaled !== bitmap) scaled.recycle()

      val inBuf = ByteBuffer.allocateDirect(count * 3 * 4).order(ByteOrder.nativeOrder())
      val floats = FloatArray(count * 3)
      if (isNchw) {
        for (i in 0 until count) {
          val p = pixels[i]
          floats[i] = ((((p shr 16) and 0xFF) / 255f) - 0.485f) / 0.229f
          floats[count + i] = ((((p shr 8) and 0xFF) / 255f) - 0.456f) / 0.224f
          floats[count * 2 + i] = (((p and 0xFF) / 255f) - 0.406f) / 0.225f
        }
      } else {
        for (i in 0 until count) {
          val p = pixels[i]
          val base = i * 3
          floats[base] = (((p shr 16) and 0xFF) / 127.5f) - 1f
          floats[base + 1] = (((p shr 8) and 0xFF) / 127.5f) - 1f
          floats[base + 2] = ((p and 0xFF) / 127.5f) - 1f
        }
      }
      inBuf.asFloatBuffer().put(floats)
      inBuf.rewind()

      val numClasses = interp.getOutputTensor(0).shape().last()
      val outBuf = ByteBuffer.allocateDirect(numClasses * 4).order(ByteOrder.nativeOrder())
      interp.run(inBuf, outBuf)
      outBuf.rewind()
      val scores = FloatArray(numClasses)
      outBuf.asFloatBuffer().get(scores)
      scores
        .mapIndexed { idx, score ->
          ClassificationPrediction(
            label = labels.getOrElse(idx) { "Class $idx" },
            score = score,
          )
        }
        .sortedByDescending { it.score }
        .take(topK)
    }
  }

  suspend fun estimateCrowdCount(context: Context, bitmap: Bitmap): Float =
    withContext(Dispatchers.Default) {
      withInterpreter(context, "dmcount_models/dmcount.tflite") { interp ->
        val inShape = interp.getInputTensor(0).shape()
        val (h, w, isNchw) = inputLayout(inShape)
        val count = w * h
        val scaled = Bitmap.createScaledBitmap(bitmap, w, h, true)
        val pixels = IntArray(count)
        scaled.getPixels(pixels, 0, w, 0, 0, w, h)
        if (scaled !== bitmap) scaled.recycle()

        val inBuf = ByteBuffer.allocateDirect(count * 3 * 4).order(ByteOrder.nativeOrder())
        val floats = FloatArray(count * 3)
        if (isNchw) {
          for (i in 0 until count) {
            val p = pixels[i]
            floats[i] = ((((p shr 16) and 0xFF) / 255f) - 0.485f) / 0.229f
            floats[count + i] = ((((p shr 8) and 0xFF) / 255f) - 0.456f) / 0.224f
            floats[count * 2 + i] = (((p and 0xFF) / 255f) - 0.406f) / 0.225f
          }
        } else {
          for (i in 0 until count) {
            val p = pixels[i]
            val base = i * 3
            floats[base] = ((p shr 16) and 0xFF) / 255f
            floats[base + 1] = ((p shr 8) and 0xFF) / 255f
            floats[base + 2] = (p and 0xFF) / 255f
          }
        }
        inBuf.asFloatBuffer().put(floats)
        inBuf.rewind()

        val outTensor = interp.getOutputTensor(0)
        val outBuf = ByteBuffer.allocateDirect(outTensor.numElements() * 4).order(ByteOrder.nativeOrder())
        interp.run(inBuf, outBuf)
        outBuf.rewind()
        var total = 0f
        while (outBuf.hasRemaining()) {
          total += outBuf.float.coerceAtLeast(0f)
        }
        total
      }
    }
}
