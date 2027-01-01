package com.google.ai.edge.gallery.engine

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ImageModelTest {
  @Test
  fun editorOutputIsPopulatedBeforeFirstPhoto() = runBlocking {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    for (asset in listOf("bgremoval_models/u2net_fp16.tflite", "migan_models/migan_fp16.tflite")) {
      ImageModel(context, asset).use { model ->
        model.run {
          val output = model.outputBuffer.asFloatBuffer()
          assertTrue(asset, (0 until output.limit()).any { output.get(it) != 0f })
          assertTrue(asset, (0 until output.limit()).all { output.get(it).isFinite() })
        }
      }
    }
  }

  @Test
  fun backgroundRemovalReusesInterpreterUntilRelease() = runBlocking {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val model = ImageModel(context, "bgremoval_models/u2net_fp16.tflite")
    val worker = model.run { Thread.currentThread() }
    val buffer = model.run { model.inputBuffer }
    try {
      for (color in listOf(Color.RED, Color.BLUE)) {
        val source = Bitmap.createBitmap(320, 240, Bitmap.Config.ARGB_8888)
        source.eraseColor(color)
        val result = TfliteImageHelper.removeBackground(model, source)
        assertSame(worker, model.run { Thread.currentThread() })
        assertSame(buffer, model.run { model.inputBuffer })
        assertEquals(source.width, result.width)
        assertEquals(source.height, result.height)
        assertEquals(color, source.getPixel(0, 0))
      }
    } finally {
      model.close()
    }
    model.close()
    assertTrue(
      runCatching { model.run { it.inputTensorCount } }.exceptionOrNull() is IllegalStateException
    )
  }

  @Test
  fun restoreAndUpscaleRespectPlanarAndInterleavedTensors() = runBlocking {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val input = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
    for ((asset, side) in
      listOf(
        "restore_models/nafnet_gopro_fp16.tflite" to 128,
        "upscale_models/edsr.tflite" to 512,
        "upscale_models/xlsr.tflite" to 512,
      )) {
      ImageModel(context, asset).use { model ->
        val output = TfliteImageToImageHelper.processImageToImage(model, input)
        assertEquals(side, output.width)
        assertEquals(side, output.height)
      }
    }
  }
}
