package com.google.ai.edge.gallery.engine

import android.graphics.Bitmap
import android.graphics.Color
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.tensorflow.lite.Interpreter

object TfliteImageToImageHelper {

  suspend fun processImageToImage(model: ImageModel, bitmap: Bitmap): Bitmap =
    model.run { interp ->
      val input = interp.getInputTensor(0)
      val output = interp.getOutputTensor(0)
      val src = input.shape()
      val dst = output.shape()
      val planar = src[1] == 3
      val h = src[if (planar) 2 else 1]
      val w = src[if (planar) 3 else 2]
      val scaled = Bitmap.createScaledBitmap(bitmap, w, h, true)
      val pixels = IntArray(w * h)
      scaled.getPixels(pixels, 0, w, 0, 0, w, h)
      if (scaled !== bitmap) scaled.recycle()
      // Direct buffers preserve the declared shape for both NAFNet/EDSR and NHWC models.
      val buffer = ByteBuffer.allocateDirect(input.numBytes()).order(ByteOrder.nativeOrder())
      val floats = buffer.asFloatBuffer()
      for (i in pixels.indices) {
        for (c in 0..2) {
          val index = if (planar) c * pixels.size + i else i * 3 + c
          floats.put(index, ((pixels[i] shr (16 - 8 * c)) and 255) / 255f)
        }
      }
      val result = ByteBuffer.allocateDirect(output.numBytes()).order(ByteOrder.nativeOrder())
      interp.run(buffer, result)
      result.rewind()
      val rgb = result.asFloatBuffer()
      val outPlanar = dst[1] == 3
      val outH = dst[if (outPlanar) 2 else 1]
      val outW = dst[if (outPlanar) 3 else 2]
      val count = outW * outH
      fun channel(i: Int, c: Int): Int {
        val index = if (outPlanar) c * count + i else i * 3 + c
        return (rgb.get(index).coerceIn(0f, 1f) * 255f).toInt()
      }
      val colors = IntArray(count) { i -> Color.rgb(channel(i, 0), channel(i, 1), channel(i, 2)) }
      Bitmap.createBitmap(colors, outW, outH, Bitmap.Config.ARGB_8888)
    }

  suspend fun inpaint(model: ImageModel, bitmap: Bitmap, mask: Bitmap): Bitmap =
    model.run { runMigan(it, bitmap, mask) }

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
