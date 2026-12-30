package com.google.ai.edge.gallery.rag

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.tensorflow.lite.Interpreter

@Singleton
class EmbeddingModel @Inject constructor(
  @ApplicationContext private val context: Context,
) {
  companion object {
    private const val MODEL_ASSET = "embedding/all-MiniLM-L6-v2.tflite"
    private const val VOCAB_ASSET = "embedding/vocab.txt"
    private const val MAX_SEQ_LEN = 128
    private const val EMBEDDING_DIM = 384
  }

  private val vocab: Map<String, Int> by lazy {
    BufferedReader(InputStreamReader(context.assets.open(VOCAB_ASSET), Charsets.UTF_8)).use { reader ->
      reader.lineSequence().withIndex().associate { (idx, word) -> word to idx }
    }
  }

  private val interpreter: Interpreter by lazy {
    val bytes = context.assets.open(MODEL_ASSET).use { it.readBytes() }
    val buffer = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
    buffer.put(bytes)
    buffer.rewind()
    val options = Interpreter.Options().apply { numThreads = 4 }
    Interpreter(buffer, options)
  }

  fun prepare() {
    check(vocab.isNotEmpty()) { "Empty embedding vocabulary" }
    synchronized(interpreter) { interpreter.allocateTensors() }
  }

  suspend fun embed(text: String): FloatArray = withContext(Dispatchers.Default) {
    val tokenIds = tokenize(text)
    val inputIds = Array(1) { IntArray(MAX_SEQ_LEN) }
    val attentionMask = Array(1) { IntArray(MAX_SEQ_LEN) }
    val tokenTypeIds = Array(1) { IntArray(MAX_SEQ_LEN) }

    val len = tokenIds.size.coerceAtMost(MAX_SEQ_LEN)
    for (i in 0 until len) {
      inputIds[0][i] = tokenIds[i]
      attentionMask[0][i] = 1
    }

    val output = Array(1) { FloatArray(EMBEDDING_DIM) }
    synchronized(interpreter) {
      val inputCount = interpreter.inputTensorCount
      if (inputCount >= 3) {
        val inputs = arrayOf<Any>(inputIds, attentionMask, tokenTypeIds)
        val outputs = mapOf(0 to output)
        interpreter.runForMultipleInputsOutputs(inputs, outputs)
      } else if (inputCount == 2) {
        val inputs = arrayOf<Any>(inputIds, attentionMask)
        val outputs = mapOf(0 to output)
        interpreter.runForMultipleInputsOutputs(inputs, outputs)
      } else {
        interpreter.run(inputIds, output)
      }
    }

    l2Normalize(output[0])
  }

  private fun tokenize(text: String): IntArray {
    val clsId = vocab["[CLS]"] ?: 101
    val sepId = vocab["[SEP]"] ?: 102
    val unkId = vocab["[UNK]"] ?: 100
    val ids = mutableListOf(clsId)
    val words = text.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    for (word in words) {
      if (ids.size >= MAX_SEQ_LEN - 1) break
      val subTokens = wordPieceTokenize(word, unkId)
      for (t in subTokens) {
        if (ids.size >= MAX_SEQ_LEN - 1) break
        ids.add(t)
      }
    }
    ids.add(sepId)
    return ids.toIntArray()
  }

  private fun wordPieceTokenize(word: String, unkId: Int): List<Int> {
    vocab[word]?.let { return listOf(it) }
    val result = mutableListOf<Int>()
    var start = 0
    while (start < word.length) {
      var end = word.length
      var foundId: Int? = null
      while (start < end) {
        val sub = if (start == 0) word.substring(start, end) else "##" + word.substring(start, end)
        val id = vocab[sub]
        if (id != null) {
          foundId = id
          break
        }
        end--
      }
      if (foundId == null) {
        return listOf(unkId)
      }
      result.add(foundId)
      start = end
    }
    return result
  }

  private fun l2Normalize(vec: FloatArray): FloatArray {
    var sumSq = 0f
    for (v in vec) sumSq += v * v
    val norm = sqrt(sumSq)
    if (norm > 1e-12f) {
      for (i in vec.indices) vec[i] /= norm
    }
    return vec
  }
}
