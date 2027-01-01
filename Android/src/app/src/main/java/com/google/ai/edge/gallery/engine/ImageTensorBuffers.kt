package com.google.ai.edge.gallery.engine

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Fixed FP32 image tensors. Confined to one ImageModel worker. */
internal class ImageTensorBuffers(inputBytes: Int, outputBytes: Int) {
  val input = ByteBuffer.allocateDirect(inputBytes).order(ByteOrder.nativeOrder())
  val output = ByteBuffer.allocateDirect(outputBytes).order(ByteOrder.nativeOrder())
  // Create views before the runtime can advance the underlying buffer positions.
  private val inputView = input.asFloatBuffer()
  private val outputView = output.asFloatBuffer()
  val staging = FloatArray(maxOf(inputView.capacity(), outputView.capacity()))

  fun writeInput() {
    input.clear()
    output.clear()
    inputView.clear()
    inputView.put(staging, 0, inputView.capacity())
  }

  fun readOutput() {
    outputView.clear()
    outputView.get(staging, 0, outputView.capacity())
    output.rewind()
  }
}
