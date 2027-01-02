package com.google.ai.edge.gallery.engine

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.transform

private data class Update(val reasoning: String, val answer: String)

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
      suspend fun flush(now: Long) {
        val reasoning = output.thinkingDelta()
        val answer = output.delta()
        if (reasoning.isNotEmpty() || answer.isNotEmpty()) {
          emit(Update(reasoning, answer))
          lastUpdate = now
        }
      }
      this@visibleDeltas.takeWhile { piece ->
          output.append(piece)
          !output.stopped
        }
        .collect {
          val now = clock()
          val previous = lastUpdate
          if (previous == null || now - previous >= 32_000_000L) flush(now)
        }
      output.finish()
      flush(lastUpdate ?: 0L)
    }
    .buffer(capacity = 1)
    .transform { update ->
      if (update.reasoning.isNotEmpty()) onThinking(update.reasoning)
      if (update.answer.isNotEmpty()) emit(update.answer)
    }
