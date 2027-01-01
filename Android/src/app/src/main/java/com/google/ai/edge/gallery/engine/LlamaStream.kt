package com.google.ai.edge.gallery.engine

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.takeWhile

/**
 * Filter on the decoding coroutine so a stop marker still halts native generation immediately.
 * Transfer only immutable deltas. One pending update lets decode overlap main-thread rendering
 * without ever dropping text or allowing the producer to build an unbounded queue.
 */
internal fun Flow<String>.visibleDeltas(
  output: LlamaOutput,
  onThinking: suspend (String) -> Unit = {},
  clock: () -> Long = System::nanoTime,
): Flow<String> =
  flow {
      var lastUpdate: Long? = null
      this@visibleDeltas.takeWhile { piece ->
          output.append(piece)
          !output.stopped
        }
        .collect {
          val now = clock()
          val previous = lastUpdate
          if (previous == null || now - previous >= 32_000_000L) {
            val reasoning = output.thinkingDelta()
            if (reasoning.isNotEmpty()) {
              onThinking(reasoning)
              lastUpdate = now
            }
            val delta = output.delta()
            if (delta.isNotEmpty()) {
              emit(delta)
              lastUpdate = now
            }
          }
        }
      output.finish()
      val reasoning = output.thinkingDelta()
      if (reasoning.isNotEmpty()) onThinking(reasoning)
      val tail = output.delta()
      if (tail.isNotEmpty()) emit(tail)
    }
    .buffer(capacity = 1)
