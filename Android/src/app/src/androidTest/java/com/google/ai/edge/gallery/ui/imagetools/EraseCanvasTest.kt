package com.google.ai.edge.gallery.ui.imagetools

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import org.junit.Assert.assertEquals
import org.junit.Test

class EraseCanvasTest {
  @Test
  fun cropIsCenteredBeforeScaling() {
    for ((w, h) in listOf(800 to 400, 400 to 800)) {
      val source = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
      source.eraseColor(Color.BLUE)
      val canvas = Canvas(source)
      canvas.translate((w - 400) / 2f, (h - 400) / 2f)
      canvas.drawRect(0f, 0f, 400f, 400f, Paint().apply { color = Color.RED })
      val result = eraseCanvas(source)
      assertEquals(512, result.width)
      assertEquals(512, result.height)
      for (i in listOf(0, 511)) assertEquals(Color.RED, result.getPixel(i, i))
    }
  }
}
