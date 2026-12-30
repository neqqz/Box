package com.google.ai.edge.gallery.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class MiganSessionTest {
  @Test
  fun consecutiveErasesOnlyChangeMaskedPixels() = runBlocking {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val session = ImageModel(context, "migan_models/migan_fp16.tflite")
    try {
      val source = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888)
      source.eraseColor(Color.GRAY)
      for (x in listOf(160, 480)) {
        source.setPixel(x, 240, Color.MAGENTA)
        val mask = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888)
        Canvas(mask).drawCircle(x.toFloat(), 240f, 40f, Paint().apply { color = Color.WHITE })
        val result = TfliteImageToImageHelper.inpaint(session, source, mask)
        assertEquals(source.width, result.width)
        assertEquals(source.height, result.height)
        assertNotEquals(Color.MAGENTA, result.getPixel(x, 240))
        assertEquals(Color.MAGENTA, source.getPixel(x, 240))
        if (x == 480) assertEquals(Color.MAGENTA, result.getPixel(160, 240))
        assertEquals(Color.GRAY, result.getPixel(0, 0))
      }
    } finally {
      session.close()
    }
  }
}
