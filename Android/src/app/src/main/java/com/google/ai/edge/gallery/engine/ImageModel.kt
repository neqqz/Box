package com.google.ai.edge.gallery.engine

import android.content.Context
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.tensorflow.lite.Interpreter

/** Constructed by ModelManager on its worker thread before publishing INITIALIZED. */
class ImageModel(context: Context, val asset: String) : AutoCloseable {
  private val interpreter: Interpreter
  private var closed = false
  val labels =
    when {
        asset.startsWith("plantrecognise_models/") -> "plantrecognise_models/plant_labels.txt"
        asset.startsWith("mobilenet_models/") -> "mobilenet_models/imagenet_labels.txt"
        else -> null
      }
      ?.let { path -> context.assets.open(path).bufferedReader().use { it.readLines() } }
      .orEmpty()

  init {
    // Map uncompressed APK assets so large weights do not need a second heap copy.
    val buffer = try {
      context.assets.openFd(asset).use { fd ->
        fd.createInputStream().use { stream ->
          // Touch the mapped weights on the initialization worker, before the first action.
          stream.channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.length).load()
        }
      }
    } catch (_: IOException) {
      val bytes = context.assets.open(asset).use { it.readBytes() }
      ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).apply {
        put(bytes)
        rewind()
      }
    }
    interpreter = Interpreter(buffer, Interpreter.Options().apply { numThreads = 4 })
    try {
      interpreter.allocateTensors()
    } catch (failure: Throwable) {
      interpreter.close()
      throw failure
    }
  }

  // TFLite interpreters are not thread safe. Never release one during inference.
  suspend fun <T> run(block: (Interpreter) -> T): T =
    withContext(Dispatchers.Default) {
      synchronized(this@ImageModel) {
        check(!closed) { "Image model has been released" }
        block(interpreter)
      }
    }

  @Synchronized
  override fun close() {
    if (!closed) {
      closed = true
      interpreter.close()
    }
  }
}
