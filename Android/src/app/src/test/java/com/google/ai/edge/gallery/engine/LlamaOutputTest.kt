package com.google.ai.edge.gallery.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class LlamaOutputTest {
  @Test
  fun streamIsIndependentOfPieceBoundaries() {
    val cases = mapOf(
      "  Hello world  " to "Hello world",
      "<think>hidden</think>Привет!<|im_end|>ignored" to "Привет!",
      "x < 2 && y > 1" to "x < 2 && y > 1",
      "A <think>hidden</think>B" to "A B",
      "hi<|eot_id|>ignored" to "hi",
      "<think>unfinished" to "",
      "1 <" to "1 <",
    )
    for ((input, expected) in cases) {
      for (size in 1..input.length) {
        val output = LlamaOutput()
        val streamed = buildString {
          for (piece in input.chunked(size)) {
            output.append(piece)
            append(output.delta())
          }
          output.finish()
          append(output.delta())
        }
        assertEquals(expected, streamed)
        assertEquals(expected, output.response())
      }
    }
  }
}
