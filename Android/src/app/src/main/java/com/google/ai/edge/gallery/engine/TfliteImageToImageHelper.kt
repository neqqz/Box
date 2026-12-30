package com.google.ai.edge.gallery.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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

  suspend fun processImageToImage(context: Context, assetPath: String, bitmap: Bitmap): Bitmap =
    withContext(Dispatchers.Default) {
      val interp = loadInterpreter(context, assetPath)
      try {
        val inShape = interp.getInputTensor(0).shape()
        val inH = if (inShape.size >= 3 && inShape[1] > 0) inShape[1] else bitmap.height
        val inW = if (inShape.size >= 3 && inShape[2] > 0) inShape[2] else bitmap.width
        val scaled =
          if (bitmap.width != inW || bitmap.height != inH) {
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

  class MiganSession(private val context: Context) {
    private val gate = Mutex()
    private val model = lazy { loadInterpreter(context, "migan_models/migan_fp16.tflite") }
    private var closed = false

    suspend fun prepare() =
      withContext(Dispatchers.Default) {
        gate.withLock {
          check(!closed)
          model.value.allocateTensors()
        }
      }

    suspend fun close() =
      withContext(NonCancellable + Dispatchers.IO) {
        gate.withLock {
          if (!closed && model.isInitialized()) model.value.close()
          closed = true
        }
      }

    suspend fun inpaint(bitmap: Bitmap, mask: Bitmap): Bitmap =
      withContext(Dispatchers.Default) {
        gate.withLock {
          check(!closed)
          runMigan(model.value, bitmap, mask)
        }
      }
  }

  private fun runMigan(interp: Interpreter, bitmap: Bitmap, mask: Bitmap): Bitmap {
    val size = 512
    val area = size * size
    require(mask.width == bitmap.width && mask.height == bitmap.height)
    require(interp.getInputTensor(0).shape().contentEquals(intArrayOf(1, 4, size, size)))
    require(interp.getOutputTensor(0).shape().contentEquals(intArrayOf(1, 3, size, size)))

    fun pixels(source: Bitmap): IntArray =
      IntArray(area).also {
        Bitmap.createScaledBitmap(source, size, size, true).getPixels(it, 0, size, 0, 0, size, size)
      }
    val image = pixels(bitmap)
    val strokes = pixels(mask)
    // MI-GAN expects NCHW: centered keep mask, then three masked RGB planes.
    val input =
      ByteBuffer.allocateDirect(4 * area * Float.SIZE_BYTES).order(ByteOrder.nativeOrder())
    val planes = input.asFloatBuffer()
    for (i in image.indices) {
      val keep = if (Color.alpha(strokes[i]) >= 128) 0f else 1f
      planes.put(i, keep - 0.5f)
      planes.put(area + i, (Color.red(image[i]) / 127.5f - 1f) * keep)
      planes.put(2 * area + i, (Color.green(image[i]) / 127.5f - 1f) * keep)
      planes.put(3 * area + i, (Color.blue(image[i]) / 127.5f - 1f) * keep)
    }
    val output =
      ByteBuffer.allocateDirect(3 * area * Float.SIZE_BYTES).order(ByteOrder.nativeOrder())
    interp.run(input, output)
    output.rewind()
    val rgb = output.asFloatBuffer()
    fun channel(index: Int) = ((rgb.get(index) + 1f) * 127.5f).toInt().coerceIn(0, 255)
    for (i in image.indices) {
      image[i] = Color.rgb(channel(i), channel(area + i), channel(2 * area + i))
    }
    // Composite at source resolution so untouched pixels survive repeated edits.
    val generated = Bitmap.createBitmap(image, size, size, Bitmap.Config.ARGB_8888)
    val result = bitmap.copy(Bitmap.Config.ARGB_8888, true)
    val canvas = android.graphics.Canvas(result)
    val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
    val bounds = android.graphics.Rect(0, 0, bitmap.width, bitmap.height)
    val layer = canvas.saveLayer(null, null)
    canvas.drawBitmap(generated, null, bounds, paint)
    paint.blendMode = android.graphics.BlendMode.DST_IN
    canvas.drawBitmap(mask, null, bounds, paint)
    canvas.restoreToCount(layer)
    return result
  }
}
