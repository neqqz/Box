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

  private fun loadInterpreter(context: Context, assetPath: String, threads: Int = 4): Interpreter {
    val bytes = context.assets.open(assetPath).use { it.readBytes() }
    val buffer = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
    buffer.put(bytes)
    buffer.rewind()
    return Interpreter(buffer, Interpreter.Options().apply { numThreads = threads })
  }

  suspend fun processImageToImage(
    context: Context,
    assetPath: String,
    bitmap: Bitmap,
  ): Bitmap = withContext(Dispatchers.Default) {
    val interp = loadInterpreter(context, assetPath)
    try {
      val inShape = interp.getInputTensor(0).shape()
      val inH = if (inShape.size >= 3 && inShape[1] > 0) inShape[1] else bitmap.height
      val inW = if (inShape.size >= 3 && inShape[2] > 0) inShape[2] else bitmap.width
      val scaled = if (bitmap.width != inW || bitmap.height != inH) {
        Bitmap.createScaledBitmap(bitmap, inW, inH, true)
      } else {
        bitmap
      }
      val pixels = IntArray(inW * inH)
      scaled.getPixels(pixels, 0, inW, 0, 0, inW, inH)
      val input = Array(1) { Array(inH) { Array(inW) { FloatArray(3) } } }
      for (y in 0 until inH) {
        for (x in 0 until inW) {
          val p = pixels[y * inW + x]
          input[0][y][x][0] = ((p shr 16) and 0xFF) / 255f
          input[0][y][x][1] = ((p shr 8) and 0xFF) / 255f
          input[0][y][x][2] = (p and 0xFF) / 255f
        }
      }
      val outShape = interp.getOutputTensor(0).shape()
      val outH = outShape[1]
      val outW = outShape[2]
      val output = Array(1) { Array(outH) { Array(outW) { FloatArray(3) } } }
      interp.run(input, output)

      val result = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
      val outPixels = IntArray(outW * outH)
      for (y in 0 until outH) {
        for (x in 0 until outW) {
          val r = (output[0][y][x][0].coerceIn(0f, 1f) * 255f).toInt()
          val g = (output[0][y][x][1].coerceIn(0f, 1f) * 255f).toInt()
          val b = (output[0][y][x][2].coerceIn(0f, 1f) * 255f).toInt()
          outPixels[y * outW + x] = Color.rgb(r, g, b)
        }
      }
      result.setPixels(outPixels, 0, outW, 0, 0, outW, outH)
      result
    } finally {
      interp.close()
    }
  }

  suspend fun inpaintMigan(
    context: Context,
    bitmap: Bitmap,
    maskBitmap: Bitmap,
  ): Bitmap = withContext(Dispatchers.Default) {
    val interp = loadInterpreter(context, "migan_models/migan_fp16.tflite")
    try {
      val size = 512
      val scaledImg = Bitmap.createScaledBitmap(bitmap, size, size, true)
      val scaledMask = Bitmap.createScaledBitmap(maskBitmap, size, size, true)
      val imgPixels = IntArray(size * size)
      val maskPixels = IntArray(size * size)
      scaledImg.getPixels(imgPixels, 0, size, 0, 0, size, size)
      scaledMask.getPixels(maskPixels, 0, size, 0, 0, size, size)

      val input = Array(1) { Array(size) { Array(size) { FloatArray(4) } } }
      for (y in 0 until size) {
        for (x in 0 until size) {
          val p = imgPixels[y * size + x]
          val m = if (Color.alpha(maskPixels[y * size + x]) > 128 || Color.red(maskPixels[y * size + x]) > 128) 0f else 1f
          input[0][y][x][0] = (((p shr 16) and 0xFF) / 127.5f) - 1f
          input[0][y][x][1] = (((p shr 8) and 0xFF) / 127.5f) - 1f
          input[0][y][x][2] = ((p and 0xFF) / 127.5f) - 1f
          input[0][y][x][3] = m
        }
      }
      val output = Array(1) { Array(size) { Array(size) { FloatArray(3) } } }
      interp.run(input, output)
      val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
      val outPixels = IntArray(size * size)
      for (y in 0 until size) {
        for (x in 0 until size) {
          val r = (((output[0][y][x][0] + 1f) * 127.5f).coerceIn(0f, 255f)).toInt()
          val g = (((output[0][y][x][1] + 1f) * 127.5f).coerceIn(0f, 255f)).toInt()
          val b = (((output[0][y][x][2] + 1f) * 127.5f).coerceIn(0f, 255f)).toInt()
          outPixels[y * size + x] = Color.rgb(r, g, b)
        }
      }
      out.setPixels(outPixels, 0, size, 0, 0, size, size)
      Bitmap.createScaledBitmap(out, bitmap.width, bitmap.height, true)
    } finally {
      interp.close()
    }
  }
}
