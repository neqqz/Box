package com.google.ai.edge.gallery.engine

import kotlin.random.Random
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class InferencePipelineTest {
  @Test
  fun tensorViewsSurviveRuntimePositionChanges() {
    for ((inputSize, outputSize) in listOf(4 to 3, 3 to 12, 3 to 3)) {
      val buffers = ImageTensorBuffers(inputSize * 4, outputSize * 4)
      repeat(3) { step ->
        for (i in 0 until inputSize) buffers.staging[i] = (i + step).toFloat()
        buffers.writeInput()
        for (i in 0 until inputSize) assertEquals((i + step).toFloat(), buffers.input.float, 0f)
        for (i in 0 until outputSize) buffers.output.putFloat((i - step).toFloat())
        buffers.readOutput()
        for (i in 0 until outputSize) assertEquals((i - step).toFloat(), buffers.staging[i], 0f)
        assertEquals(0, buffers.output.position())
      }
    }
  }

  @Test
  fun topScoresMatchStableSortAndIgnoreScratchTail() {
    val random = Random(42)
    for (count in listOf(0, 1, 25, 1000, 1081)) {
      val scores =
        FloatArray(count + 128) {
          if (it >= count) Float.MAX_VALUE else random.nextInt(20).toFloat()
        }
      for (k in listOf(0, 1, 5, 12, 1500)) {
        val expected = (0 until count).sortedByDescending { scores[it] }.take(k).toIntArray()
        assertArrayEquals(expected, topScoreIndices(scores, count, k))
      }
    }
  }

  @Test
  fun firstDeltaIsImmediateAndStopFlushesTail() = runBlocking {
    val output = LlamaOutput()
    val chunks =
      flowOf("<think>", "hidden</think>", "Раз", " два", " три<|im_end|>", "ignored")
        .visibleDeltas(output) { 0L }
        .toList()
    assertEquals(listOf("Раз", " два три"), chunks)
    assertEquals("Раз два три", output.response())
  }

  @Test
  fun decodeCanContinueWhileFirstUpdateIsBeingDrawn() = runBlocking {
    val progressed = CompletableDeferred<Unit>()
    val pieces = flow {
      emit("a")
      emit("b")
      progressed.complete(Unit)
      emit("c")
    }
    var now = 0L
    val received = StringBuilder()
    withTimeout(3000) {
      pieces
        .visibleDeltas(LlamaOutput()) {
          now += 40_000_000L
          now
        }
        .collect {
          if (it == "a") progressed.await()
          received.append(it)
        }
    }
    assertEquals("abc", received.toString())
  }

  @Test
  fun decodeContinuesDuringThinkingCallback() = runBlocking {
    val progressed = CompletableDeferred<Unit>()
    val pieces = flow {
      emit("<think>a")
      emit("b</think>")
      progressed.complete(Unit)
      emit("answer")
    }
    val events = mutableListOf<String>()
    var now = 0L
    withTimeout(3000) {
      pieces.visibleDeltas(LlamaOutput(true), onThinking = {
        if (it == "a") progressed.await()
        events.add(it)
      }) {
        now += 40_000_000L
        now
      }.collect { events.add(it) }
    }
    assertEquals(listOf("a", "b", "answer"), events)
  }
}
