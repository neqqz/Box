package com.google.ai.edge.gallery.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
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

  private fun loadInterpreter(context: Context, assetPath: String, threads: Int = 4): Interpreter {
    val bytes = context.assets.open(assetPath).use { it.readBytes() }
    val buffer = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
    buffer.put(bytes)
    buffer.rewind()
    return Interpreter(buffer, Interpreter.Options().apply { numThreads = threads })
  }

  suspend fun removeBackground(context: Context, bitmap: Bitmap): Bitmap =
    withContext(Dispatchers.Default) {
      val interp = loadInterpreter(context, "bgremoval_models/u2net_fp16.tflite")
      try {
        val inShape = interp.getInputTensor(0).shape()
        val h = inShape[1]
        val w = inShape[2]
        val scaled = Bitmap.createScaledBitmap(bitmap, w, h, true)
        val input = Array(1) { Array(h) { Array(w) { FloatArray(3) } } }
        val pixels = IntArray(w * h)
        scaled.getPixels(pixels, 0, w, 0, 0, w, h)
        for (y in 0 until h) {
          for (x in 0 until w) {
            val p = pixels[y * w + x]
            input[0][y][x][0] = ((p shr 16) and 0xFF) / 255f
            input[0][y][x][1] = ((p shr 8) and 0xFF) / 255f
            input[0][y][x][2] = (p and 0xFF) / 255f
          }
        }
        val outShape = interp.getOutputTensor(0).shape()
        val outH = outShape[1]
        val outW = outShape[2]
        val output = Array(1) { Array(outH) { Array(outW) { FloatArray(1) } } }
        interp.run(input, output)

        val mask = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        for (y in 0 until outH) {
          for (x in 0 until outW) {
            val alpha = (output[0][y][x][0].coerceIn(0f, 1f) * 255f).toInt()
            mask.setPixel(x, y, Color.argb(alpha, 255, 255, 255))
          }
        }
        val resizedMask = Bitmap.createScaledBitmap(mask, bitmap.width, bitmap.height, true)
        val result = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        val origPixels = IntArray(bitmap.width * bitmap.height)
        val maskPixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(origPixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        resizedMask.getPixels(maskPixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        for (i in origPixels.indices) {
          val a = Color.alpha(maskPixels[i])
          origPixels[i] = (a shl 24) or (origPixels[i] and 0x00FFFFFF)
        }
        result.setPixels(origPixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        result
      } finally {
        interp.close()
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
    val interp = loadInterpreter(context, assetPath)
    try {
      val inShape = interp.getInputTensor(0).shape()
      val h = inShape[1]
      val w = inShape[2]
      val scaled = Bitmap.createScaledBitmap(bitmap, w, h, true)
      val pixels = IntArray(w * h)
      scaled.getPixels(pixels, 0, w, 0, 0, w, h)
      val input = Array(1) { Array(h) { Array(w) { FloatArray(3) } } }
      for (y in 0 until h) {
        for (x in 0 until w) {
          val p = pixels[y * w + x]
          input[0][y][x][0] = (((p shr 16) and 0xFF) / 127.5f) - 1f
          input[0][y][x][1] = (((p shr 8) and 0xFF) / 127.5f) - 1f
          input[0][y][x][2] = ((p and 0xFF) / 127.5f) - 1f
        }
      }
      val numClasses = interp.getOutputTensor(0).shape().last()
      val output = Array(1) { FloatArray(numClasses) }
      interp.run(input, output)
      output[0]
        .mapIndexed { idx, score ->
          ClassificationPrediction(
            label = labels.getOrElse(idx) { "Class $idx" },
            score = score,
          )
        }
        .sortedByDescending { it.score }
        .take(topK)
    } finally {
      interp.close()
    }
  }

  suspend fun estimateCrowdCount(context: Context, bitmap: Bitmap): Float =
    withContext(Dispatchers.Default) {
      val interp = loadInterpreter(context, "dmcount_models/dmcount.tflite")
      try {
        val inShape = interp.getInputTensor(0).shape()
        val h = inShape[1]
        val w = inShape[2]
        val scaled = Bitmap.createScaledBitmap(bitmap, w, h, true)
        val pixels = IntArray(w * h)
        scaled.getPixels(pixels, 0, w, 0, 0, w, h)
        val input = Array(1) { Array(h) { Array(w) { FloatArray(3) } } }
        for (y in 0 until h) {
          for (x in 0 until w) {
            val p = pixels[y * w + x]
            input[0][y][x][0] = ((p shr 16) and 0xFF) / 255f
            input[0][y][x][1] = ((p shr 8) and 0xFF) / 255f
            input[0][y][x][2] = (p and 0xFF) / 255f
          }
        }
        val outTensor = interp.getOutputTensor(0)
        val outFlat = FloatArray(outTensor.numElements())
        val outBuf = ByteBuffer.allocateDirect(outFlat.size * 4).order(ByteOrder.nativeOrder())
        interp.run(input, outBuf)
        outBuf.rewind()
        var total = 0f
        while (outBuf.hasRemaining()) {
          total += outBuf.float.coerceAtLeast(0f)
        }
        total
      } finally {
        interp.close()
      }
    }
}
