package com.google.ai.edge.gallery.engine

import android.graphics.Bitmap
import android.graphics.Color
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.tensorflow.lite.Interpreter

object TfliteImageToImageHelper {

  suspend fun processImageToImage(
    model: ImageModel,
    bitmap: Bitmap,
    progress: (Float) -> Unit = {},
  ): Bitmap {
    val context = currentCoroutineContext()
    return model.run { interp ->
      val input = interp.getInputTensor(0)
      val output = interp.getOutputTensor(0)
      val src = input.shape()
      val dst = output.shape()
      val planar = src[1] == 3
      val h = src[if (planar) 2 else 1]
      val w = src[if (planar) 3 else 2]
      val outPlanar = dst[1] == 3
      val outH = dst[if (outPlanar) 2 else 1]
      val outW = dst[if (outPlanar) 3 else 2]
      require(w == h && outW == outH && ((w == 128 && outW == 512) || (w == 256 && outW == 256)))
      val factor = outW / w
      val limit = if (factor == 4) 1024 else 2048
      val ratio = minOf(1f, limit.toFloat() / maxOf(bitmap.width, bitmap.height))
      val width = (bitmap.width * ratio).toInt().coerceAtLeast(1)
      val height = (bitmap.height * ratio).toInt().coerceAtLeast(1)
      val source = Bitmap.createScaledBitmap(bitmap, width, height, true)
      val small = factor == 4 && width <= w && height <= h
      val work = if (small) Bitmap.createScaledBitmap(source, w, h, true) else source
      val result =
        if (small) null
        else Bitmap.createBitmap(width * factor, height * factor, Bitmap.Config.ARGB_8888)
      val pixels = IntArray(w * h)
      val colors = IntArray(outW * outH)
      val floats = model.staging
      fun channel(i: Int, c: Int): Int {
        val index = if (outPlanar) c * colors.size + i else i * 3 + c
        return (floats[index].coerceIn(0f, 1f) * 255f + 0.5f).toInt()
      }

      val margin = w / 16
      val columns = tileStarts(work.width, w)
      val rows = tileStarts(work.height, h)
      var completed = 0
      for (y in rows) {
        for (x in columns) {
          context.ensureActive()
          // Zero padding for narrow images. Only write the valid region back.
          val readW = minOf(w, work.width)
          val readH = minOf(h, work.height)
          work.getPixels(pixels, 0, w, x, y, readW, readH)
          for (i in pixels.indices) {
            for (c in 0..2) {
              val index = if (planar) c * pixels.size + i else i * 3 + c
              floats[index] = ((pixels[i] shr (16 - 8 * c)) and 255) / 255f
            }
          }
          model.predictStaged()
          if (small) {
            for (i in colors.indices) {
              colors[i] = Color.rgb(channel(i, 0), channel(i, 1), channel(i, 2))
            }
            val tile = Bitmap.createBitmap(colors, outW, outH, Bitmap.Config.ARGB_8888)
            progress(1f)
            return@run Bitmap.createScaledBitmap(tile, width * factor, height * factor, true)
          }
          val left = if (x == 0) 0 else margin
          val top = if (y == 0) 0 else margin
          val right = if (x + w >= width) readW else w - margin
          val bottom = if (y + h >= height) readH else h - margin
          // Convert only the valid interior. Overlap and zero padding are discarded.
          for (row in top * factor until bottom * factor) {
            val base = row * outW
            for (i in base + left * factor until base + right * factor) {
              colors[i] = Color.rgb(channel(i, 0), channel(i, 1), channel(i, 2))
            }
          }
          checkNotNull(result)
            .setPixels(
              colors,
              (top * outW + left) * factor,
              outW,
              (x + left) * factor,
              (y + top) * factor,
              (right - left) * factor,
              (bottom - top) * factor,
            )
          progress((++completed).toFloat() / (columns.size * rows.size))
        }
      }
      checkNotNull(result)
    }
  }

  suspend fun inpaint(model: ImageModel, bitmap: Bitmap, mask: Bitmap): Bitmap =
    model.run { runMigan(model, it, bitmap, mask) }

  private fun runMigan(
    model: ImageModel,
    interp: Interpreter,
    bitmap: Bitmap,
    mask: Bitmap,
  ): Bitmap {
    val size = 512
    val area = size * size
    require(mask.width == bitmap.width && mask.height == bitmap.height)
    require(interp.getInputTensor(0).shape().contentEquals(intArrayOf(1, 4, size, size)))
    require(interp.getOutputTensor(0).shape().contentEquals(intArrayOf(1, 3, size, size)))

    fun pixels(source: Bitmap): IntArray {
      val scaled =
        if (source.width == size && source.height == size) {
          source
        } else {
          Bitmap.createScaledBitmap(source, size, size, true)
        }
      return IntArray(area).also {
        scaled.getPixels(it, 0, size, 0, 0, size, size)
        if (scaled !== source) scaled.recycle()
      }
    }
    val image = pixels(bitmap)
    val strokes = pixels(mask)
    // MI-GAN expects NCHW: centered keep mask, then three masked RGB planes.
    // Bulk FloatArray copy avoids ~1.8M per-element direct ByteBuffer JNI calls.
    val inputFloats = model.staging
    for (i in image.indices) {
      val px = image[i]
      val keep = if ((strokes[i] ushr 24) >= 128) 0f else 1f
      inputFloats[i] = keep - 0.5f
      inputFloats[area + i] = (((px shr 16) and 0xFF) / 127.5f - 1f) * keep
      inputFloats[2 * area + i] = (((px shr 8) and 0xFF) / 127.5f - 1f) * keep
      inputFloats[3 * area + i] = ((px and 0xFF) / 127.5f - 1f) * keep
    }
    model.predictStaged()
    val outputFloats = model.staging
    fun channel(index: Int) = ((outputFloats[index] + 1f) * 127.5f).toInt().coerceIn(0, 255)
    for (i in image.indices) {
      image[i] = Color.rgb(channel(i), channel(area + i), channel(2 * area + i))
    }
    // Composite at source resolution so untouched pixels survive repeated edits.
    val generated = Bitmap.createBitmap(image, size, size, Bitmap.Config.ARGB_8888)
    val result = bitmap.copy(Bitmap.Config.ARGB_8888, true)
    try {
      val canvas = android.graphics.Canvas(result)
      val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
      val bounds = android.graphics.Rect(0, 0, bitmap.width, bitmap.height)
      val layer = canvas.saveLayer(null, null)
      canvas.drawBitmap(generated, null, bounds, paint)
      paint.blendMode = android.graphics.BlendMode.DST_IN
      canvas.drawBitmap(mask, null, bounds, paint)
      canvas.restoreToCount(layer)
    } finally {
      generated.recycle()
    }
    return result
  }
}
