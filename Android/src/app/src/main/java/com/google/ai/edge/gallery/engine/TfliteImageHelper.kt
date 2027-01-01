package com.google.ai.edge.gallery.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect

data class ClassificationPrediction(val label: String, val score: Float)

object TfliteImageHelper {

  /** Returns `(height, width, isNchw)` from a 4D `[1, ...]` input tensor shape. */
  private fun inputLayout(inShape: IntArray): Triple<Int, Int, Boolean> =
    if (inShape.size == 4 && inShape[1] == 3) {
      Triple(inShape[2], inShape[3], true)
    } else {
      Triple(inShape[1], inShape[2], false)
    }

  // Both 3.5.8 U²-Net models use max-RGB scaling and ImageNet normalization.
  private fun u2Map(
    model: ImageModel,
    interp: org.tensorflow.lite.Interpreter,
    work: Bitmap,
    sketch: Boolean,
    progress: (Float) -> Unit = {},
  ): Bitmap {
    val inShape = interp.getInputTensor(0).shape()
    val (h, w, isNchw) = inputLayout(inShape)
    val count = w * h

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

    val floats = model.staging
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
    val outShape = interp.getOutputTensor(0).shape()
    model.predictStaged()
    if (sketch) progress(0.7f)
    val (outH, outW) =
      if (outShape.size == 4 && outShape[1] == 1) {
        outShape[2] to outShape[3]
      } else {
        outShape[1] to outShape[2]
      }
    val outCount = outW * outH
    val maskVals = model.staging

    // Exact min/max normalization & DST_IN compositing (I1liOilllO.java:221-254).
    var minV = Float.MAX_VALUE
    var maxV = -Float.MAX_VALUE
    for (i in 0 until outCount) {
      val v = maskVals[i]
      if (v < minV) minV = v
      if (v > maxV) maxV = v
    }
    val range = (maxV - minV).let { if (it < 1e-6f) 1f else it }
    val maskPixels = if (outCount <= pixels.size) pixels else IntArray(outCount)
    for (i in 0 until outCount) {
      val normalized = ((maskVals[i] - minV) / range).coerceIn(0f, 1f)
      if (sketch) {
        val gray = ((1f - normalized) * 255f + 0.5f).toInt()
        maskPixels[i] = Color.rgb(gray, gray, gray)
      } else {
        maskPixels[i] = ((normalized * 255f + 0.5f).toInt() shl 24)
      }
    }
    return Bitmap.createBitmap(maskPixels, outW, outH, Bitmap.Config.ARGB_8888)
  }

  suspend fun sketch(model: ImageModel, bitmap: Bitmap, progress: (Float) -> Unit): Bitmap =
    model.run { interp ->
      progress(0.1f)
      val map = u2Map(model, interp, bitmap, true, progress)
      progress(0.9f)
      val result = Bitmap.createScaledBitmap(map, bitmap.width, bitmap.height, true)
      if (map !== result) map.recycle()
      progress(1f)
      result
    }

  suspend fun removeBackground(model: ImageModel, bitmap: Bitmap): Bitmap =
    model.run { interp ->
      val maxSide = maxOf(bitmap.width, bitmap.height)
      val work =
        if (maxSide <= 2048) {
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
      val mask = u2Map(model, interp, work, false)
      val result = Bitmap.createBitmap(work.width, work.height, Bitmap.Config.ARGB_8888)
      val canvas = Canvas(result)
      canvas.drawBitmap(work, 0f, 0f, null)
      val paint =
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
          xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
      // Scale during compositing, avoiding an extra full-resolution ARGB mask.
      canvas.drawBitmap(mask, null, Rect(0, 0, work.width, work.height), paint)
      mask.recycle()
      if (work !== bitmap) work.recycle()
      result
    }

  suspend fun flatten(model: ImageModel, bitmap: Bitmap, progress: (Float) -> Unit): Bitmap =
    model.run { interp ->
      require(interp.getInputTensor(0).shape().contentEquals(intArrayOf(1, 3, 256, 256)))
      require(interp.getOutputTensor(0).shape().contentEquals(intArrayOf(1, 2, 128, 128)))
      progress(0.1f)
      val scaled = Bitmap.createScaledBitmap(bitmap, 256, 256, true)
      val pixels = IntArray(256 * 256)
      scaled.getPixels(pixels, 0, 256, 0, 0, 256, 256)
      if (scaled !== bitmap) scaled.recycle()
      DewarpGrid.packBgr(pixels, model.staging)
      model.predictStaged()
      progress(0.5f)
      val grid = DewarpGrid.smooth(model.staging)
      progress(0.6f)
      val w = bitmap.width
      val h = bitmap.height
      val source = IntArray(w * h)
      bitmap.getPixels(source, 0, w, 0, 0, w, h)
      val result =
        Bitmap.createBitmap(DewarpGrid.remap(source, w, h, grid), w, h, Bitmap.Config.ARGB_8888)
      progress(1f)
      result
    }

  suspend fun classifyImage(
    model: ImageModel,
    bitmap: Bitmap,
    topK: Int = 5,
  ): List<ClassificationPrediction> =
    model.run { interp ->
      val labels = model.labels
      val inShape = interp.getInputTensor(0).shape()
      val (h, w, isNchw) = inputLayout(inShape)
      val count = w * h
      val scaled = Bitmap.createScaledBitmap(bitmap, w, h, true)
      val pixels = IntArray(count)
      scaled.getPixels(pixels, 0, w, 0, 0, w, h)
      if (scaled !== bitmap) scaled.recycle()

      val floats = model.staging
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
      model.predictStaged()

      val numClasses = interp.getOutputTensor(0).shape().last()
      val scores = model.staging
      topScoreIndices(scores, numClasses, topK).map { idx ->
        ClassificationPrediction(
          label = labels.getOrElse(idx) { "Class $idx" },
          score = scores[idx],
        )
      }
    }

  suspend fun estimateCrowdCount(model: ImageModel, bitmap: Bitmap): Float =
    model.run { interp ->
      val inShape = interp.getInputTensor(0).shape()
      val (h, w, isNchw) = inputLayout(inShape)
      val count = w * h
      val scaled = Bitmap.createScaledBitmap(bitmap, w, h, true)
      val pixels = IntArray(count)
      scaled.getPixels(pixels, 0, w, 0, 0, w, h)
      if (scaled !== bitmap) scaled.recycle()

      val floats = model.staging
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
      model.predictStaged()

      val countValues = interp.getOutputTensor(0).numElements()
      var total = 0f
      for (i in 0 until countValues) {
        total += floats[i].coerceAtLeast(0f)
      }
      total
    }
}
