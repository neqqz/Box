package com.google.ai.edge.gallery.engine

import android.graphics.Bitmap
import android.graphics.Canvas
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

  suspend fun removeBackground(model: ImageModel, bitmap: Bitmap): Bitmap =
    model.run { interp ->
      val inShape = interp.getInputTensor(0).shape()
      val (h, w, isNchw) = inputLayout(inShape)
      val count = w * h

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
      model.predictStaged()

      val outShape = interp.getOutputTensor(0).shape()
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
        val a = (((maskVals[i] - minV) / range).coerceIn(0f, 1f) * 255f + 0.5f).toInt()
        maskPixels[i] = a shl 24
      }
      val mask = Bitmap.createBitmap(maskPixels, outW, outH, Bitmap.Config.ARGB_8888)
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
