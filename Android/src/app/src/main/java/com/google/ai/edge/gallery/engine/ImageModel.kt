package com.google.ai.edge.gallery.engine

import android.content.Context
import android.util.Log
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.gpu.CompatibilityList
import org.tensorflow.lite.gpu.GpuDelegate

/** Constructed by ModelManager on its worker thread before publishing INITIALIZED. */
class ImageModel(context: Context, val asset: String) : AutoCloseable {
  private lateinit var interpreter: Interpreter
  private var gpu: GpuDelegate? = null
  private val buffer: ByteBuffer
  val labels =
    when {
        asset.startsWith("plantrecognise_models/") -> "plantrecognise_models/plant_labels.txt"
        asset.startsWith("mobilenet_models/") -> "mobilenet_models/imagenet_labels.txt"
        else -> null
      }
      ?.let { path -> context.assets.open(path).bufferedReader().use { it.readLines() } }
      .orEmpty()

  // GPU delegates must be created, invoked and released on the same thread.
  private val worker =
    Executors.newSingleThreadExecutor { Thread(it, "Box-image") }.asCoroutineDispatcher()

  init {
    // Map uncompressed APK assets so large weights do not need a second heap copy.
    buffer =
      try {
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
    try {
      runBlocking(worker) {
        val tryGpu = asset.startsWith("migan_models/") || asset.startsWith("bgremoval_models/")
        if (!tryGpu || !initializeGpu()) interpreter = createInterpreter(null)
      }
    } catch (failure: Throwable) {
      worker.close()
      throw failure
    }
  }

  private fun createInterpreter(delegate: GpuDelegate?): Interpreter {
    val options =
      Interpreter.Options().apply {
        setNumThreads(4)
        setUseXNNPACK(true)
        if (delegate != null) addDelegate(delegate)
      }
    val session = Interpreter(buffer, options)
    try {
      session.allocateTensors()
      return session
    } catch (failure: Throwable) {
      session.close()
      throw failure
    }
  }

  private fun initializeGpu(): Boolean {
    try {
      val delegate =
        CompatibilityList().use {
          if (!it.isDelegateSupportedOnThisDevice) return false
          GpuDelegate(it.bestOptionsForThisDevice)
        }
      try {
        interpreter = createInterpreter(delegate)
        gpu = delegate
        return true
      } finally {
        if (gpu == null) delegate.close()
      }
    } catch (failure: Throwable) {
      if (failure !is RuntimeException && failure !is LinkageError) throw failure
      Log.w("ImageModel", "GPU unavailable for $asset, using CPU", failure)
      return false
    }
  }

  // Fixed tensor sizes. All users access these buffers inside run on the same worker.
  internal val inputBuffer by lazy {
    ByteBuffer.allocateDirect(interpreter.getInputTensor(0).numBytes())
      .order(ByteOrder.nativeOrder())
  }
  internal val outputBuffer by lazy {
    ByteBuffer.allocateDirect(interpreter.getOutputTensor(0).numBytes())
      .order(ByteOrder.nativeOrder())
  }

  @Volatile private var released = false

  suspend fun <T> run(block: (Interpreter) -> T): T {
    check(!released) { "Image model has been released" }
    return withContext(worker) {
      check(!released) { "Image model has been released" }
      block(interpreter)
    }
  }

  // Retry only inference, never the caller's bitmap processing or other side effects.
  internal fun predict() {
    val input = inputBuffer.apply { rewind() }
    val output = outputBuffer.apply { rewind() }
    try {
      interpreter.run(input, output)
    } catch (failure: RuntimeException) {
      val delegate = gpu ?: throw failure
      Log.w("ImageModel", "GPU inference failed for $asset, switching to CPU", failure)
      val cpu = createInterpreter(null)
      interpreter.close()
      delegate.close()
      gpu = null
      interpreter = cpu
      input.rewind()
      output.rewind()
      cpu.run(input, output)
    }
  }

  @Synchronized
  override fun close() {
    if (released) return
    released = true
    try {
      runBlocking(worker) {
        try {
          interpreter.close()
        } finally {
          gpu?.close()
        }
      }
    } finally {
      worker.close()
    }
  }
}
