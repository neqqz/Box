package com.google.ai.edge.gallery.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.tensorflow.lite.Interpreter

object TfliteImageToImageHelper {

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

  private fun layout3c(shape: IntArray, fallbackH: Int, fallbackW: Int): Triple<Int, Int, Boolean> =
    if (shape.size == 4 && shape[1] == 3) {
      Triple(shape[2].takeIf { it > 0 } ?: fallbackH, shape[3].takeIf { it > 0 } ?: fallbackW, true)
    } else if (shape.size == 4) {
      Triple(shape[1].takeIf { it > 0 } ?: fallbackH, shape[2].takeIf { it > 0 } ?: fallbackW, false)
    } else {
      Triple(fallbackH, fallbackW, false)
    }

  suspend fun processImageToImage(
    context: Context,
    assetPath: String,
    bitmap: Bitmap,
  ): Bitmap = withContext(Dispatchers.Default) {
    withInterpreter(context, assetPath) { interp ->
      val inShape = interp.getInputTensor(0).shape()
      val (inH, inW, inNchw) = layout3c(inShape, bitmap.height, bitmap.width)
      val scaled = if (bitmap.width != inW || bitmap.height != inH) {
        Bitmap.createScaledBitmap(bitmap, inW, inH, true)
      } else {
        bitmap
      }
      val inCount = inW * inH
      val pixels = IntArray(inCount)
      scaled.getPixels(pixels, 0, inW, 0, 0, inW, inH)
      if (scaled !== bitmap) scaled.recycle()

      val inFloats = FloatArray(inCount * 3)
      if (inNchw) {
        for (i in 0 until inCount) {
          val p = pixels[i]
          inFloats[i] = ((p shr 16) and 0xFF) / 255f
          inFloats[inCount + i] = ((p shr 8) and 0xFF) / 255f
          inFloats[inCount * 2 + i] = (p and 0xFF) / 255f
        }
      } else {
        for (i in 0 until inCount) {
          val p = pixels[i]
          val base = i * 3
          inFloats[base] = ((p shr 16) and 0xFF) / 255f
          inFloats[base + 1] = ((p shr 8) and 0xFF) / 255f
          inFloats[base + 2] = (p and 0xFF) / 255f
        }
      }
      val inBuf = ByteBuffer.allocateDirect(inCount * 3 * 4).order(ByteOrder.nativeOrder())
      inBuf.asFloatBuffer().put(inFloats)
      inBuf.rewind()

      val outShape = interp.getOutputTensor(0).shape()
      val (outH, outW, outNchw) = layout3c(outShape, inH, inW)
      val outCount = outW * outH
      val outBuf = ByteBuffer.allocateDirect(outCount * 3 * 4).order(ByteOrder.nativeOrder())
      interp.run(inBuf, outBuf)
      outBuf.rewind()
      val outFloats = FloatArray(outCount * 3)
      outBuf.asFloatBuffer().get(outFloats)

      val result = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
      val outPixels = IntArray(outCount)
      if (outNchw) {
        for (i in 0 until outCount) {
          val r = (outFloats[i].coerceIn(0f, 1f) * 255f).toInt()
          val g = (outFloats[outCount + i].coerceIn(0f, 1f) * 255f).toInt()
          val b = (outFloats[outCount * 2 + i].coerceIn(0f, 1f) * 255f).toInt()
          outPixels[i] = Color.rgb(r, g, b)
        }
      } else {
        for (i in 0 until outCount) {
          val base = i * 3
          val r = (outFloats[base].coerceIn(0f, 1f) * 255f).toInt()
          val g = (outFloats[base + 1].coerceIn(0f, 1f) * 255f).toInt()
          val b = (outFloats[base + 2].coerceIn(0f, 1f) * 255f).toInt()
          outPixels[i] = Color.rgb(r, g, b)
        }
      }
      result.setPixels(outPixels, 0, outW, 0, 0, outW, outH)
      result
    }
  }

  suspend fun inpaintMigan(
    context: Context,
    bitmap: Bitmap,
    maskBitmap: Bitmap,
  ): Bitmap = withContext(Dispatchers.Default) {
    withInterpreter(context, "migan_models/migan_fp16.tflite") { interp ->
      val size = 512
      val count = size * size
      val scaledImg = Bitmap.createScaledBitmap(bitmap, size, size, true)
      val scaledMask = Bitmap.createScaledBitmap(maskBitmap, size, size, true)
      val imgPixels = IntArray(count)
      val maskPixels = IntArray(count)
      scaledImg.getPixels(imgPixels, 0, size, 0, 0, size, size)
      scaledMask.getPixels(maskPixels, 0, size, 0, 0, size, size)
      if (scaledImg !== bitmap) scaledImg.recycle()
      if (scaledMask !== maskBitmap) scaledMask.recycle()

      // Exact MI-GAN 512 NCHW input from APK v3.5.8 (I0Iolooi.java:1020-1030):
      // [keep - 0.5, R * keep, G * keep, B * keep], where keep=1 keeps the pixel and keep=0 erases it.
      val inFloats = FloatArray(count * 4)
      val keepMask = FloatArray(count)
      for (i in 0 until count) {
        val mp = maskPixels[i]
        val isErased = Color.alpha(mp) > 128 || Color.red(mp) > 128
        val keep = if (isErased) 0f else 1f
        keepMask[i] = keep
        inFloats[i] = keep - 0.5f
        val p = imgPixels[i]
        inFloats[count + i] = ((((p shr 16) and 0xFF) / 127.5f) - 1f) * keep
        inFloats[count * 2 + i] = ((((p shr 8) and 0xFF) / 127.5f) - 1f) * keep
        inFloats[count * 3 + i] = (((p and 0xFF) / 127.5f) - 1f) * keep
      }
      val inBuf = ByteBuffer.allocateDirect(count * 4 * 4).order(ByteOrder.nativeOrder())
      inBuf.asFloatBuffer().put(inFloats)
      inBuf.rewind()

      val outBuf = ByteBuffer.allocateDirect(count * 3 * 4).order(ByteOrder.nativeOrder())
      interp.run(inBuf, outBuf)
      outBuf.rewind()
      val outFloats = FloatArray(count * 3)
      outBuf.asFloatBuffer().get(outFloats)

      val outPixels = IntArray(count)
      for (i in 0 until count) {
        if (keepMask[i] >= 0.5f) {
          outPixels[i] = imgPixels[i] or 0xFF000000.toInt()
        } else {
          val r = (((outFloats[i] + 1f) * 127.5f).coerceIn(0f, 255f)).toInt()
          val g = (((outFloats[count + i] + 1f) * 127.5f).coerceIn(0f, 255f)).toInt()
          val b = (((outFloats[count * 2 + i] + 1f) * 127.5f).coerceIn(0f, 255f)).toInt()
          outPixels[i] = Color.rgb(r, g, b)
        }
      }
      val out = Bitmap.createBitmap(outPixels, size, size, Bitmap.Config.ARGB_8888)
      val scaledOut = Bitmap.createScaledBitmap(out, bitmap.width, bitmap.height, true)
      if (scaledOut !== out) out.recycle()
      scaledOut
    }
  }
}
