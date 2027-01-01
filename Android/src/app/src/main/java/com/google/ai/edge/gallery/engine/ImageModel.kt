package com.google.ai.edge.gallery.engine

import android.content.Context
import android.util.Log
import java.io.File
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
class ImageModel private constructor(context: Context, val asset: String, file: File?) :
  AutoCloseable {
  constructor(context: Context, asset: String) : this(context, asset, null)

  constructor(context: Context, file: File) : this(context, file.name, file)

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

  private val tensors by lazy {
    ImageTensorBuffers(
      interpreter.getInputTensor(0).numBytes(),
      interpreter.getOutputTensor(0).numBytes(),
    )
  }
  internal val inputBuffer
    get() = tensors.input

  internal val outputBuffer
    get() = tensors.output

  internal val staging
    get() = tensors.staging

  internal fun predictStaged() {
    tensors.writeInput()
    predict()
    tensors.readOutput()
  }

  @Volatile private var released = false

  init {
    // Map uncompressed APK assets so large weights do not need a second heap copy.
    buffer =
      if (file != null) {
        file.inputStream().channel.use { channel ->
          channel.map(FileChannel.MapMode.READ_ONLY, 0, channel.size()).load()
        }
      } else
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
        val warmEditor = asset.startsWith("migan_models/") || asset.startsWith("bgremoval_models/")
        val tryGpu =
          warmEditor ||
            file != null ||
            asset.startsWith("restore_models/") ||
            asset.startsWith("upscale_models/")
        if (!tryGpu || !initializeGpu()) interpreter = createInterpreter(null)
        if (warmEditor) {
          try {
            // Complete first invocation (including GPU compilation or CPU fallback) before
            // ModelManager publishes the editor. Reuse these same buffers for the first photo.
            warmUpEditor()
          } catch (failure: Throwable) {
            releaseSession()
            throw failure
          }
        }
      }
    } catch (failure: Throwable) {
      worker.close()
      throw failure
    }
  }

  private fun warmUpEditor() {
    // The staging array starts zeroed. Use neutral RGB and a centered MI-GAN keep mask.
    if (asset.startsWith("migan_models/")) {
      val side = interpreter.getInputTensor(0).shape().last()
      val planes = staging
      planes.fill(0.5f, 0, side * side)
      for (y in side / 4 until 3 * side / 4) {
        planes.fill(-0.5f, y * side + side / 4, y * side + 3 * side / 4)
      }
    }
    predictStaged()
    inputBuffer.clear()
    outputBuffer.clear()
    Log.d("ImageModel", "Warmed $asset with ${if (gpu == null) "CPU" else "GPU delegate"}")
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

  suspend fun <T> run(block: (Interpreter) -> T): T {
    check(!released) { "Image model has been released" }
    return withContext(worker) {
      check(!released) { "Image model has been released" }
      block(interpreter)
    }
  }

  // Retry only inference, never the caller's bitmap processing or other side effects.
  private fun predict() {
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

  private fun releaseSession() {
    try {
      interpreter.close()
    } finally {
      gpu?.close()
    }
  }

  @Synchronized
  override fun close() {
    if (released) return
    released = true
    try {
      runBlocking(worker) { releaseSession() }
    } finally {
      worker.close()
    }
  }
}
