package com.google.ai.edge.gallery.rag

import com.google.ai.edge.gallery.data.local.dao.RagChunkDao
import com.google.ai.edge.gallery.data.local.entities.RagChunkEntity
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton

data class RagSearchResult(
  val chunk: RagChunkEntity,
  val score: Float,
)

@Singleton
class RagVectorStore @Inject constructor(
  private val ragChunkDao: RagChunkDao,
) {
  suspend fun search(
    queryEmbedding: FloatArray,
    documentIds: List<String>? = null,
    topK: Int = 4,
  ): List<RagSearchResult> {
    val chunks = if (documentIds.isNullOrEmpty()) {
      ragChunkDao.getAll()
    } else {
      ragChunkDao.getForDocuments(documentIds)
    }
    return chunks
      .map { chunk ->
        val vec = bytesToFloatArray(chunk.embedding)
        RagSearchResult(chunk = chunk, score = cosineSimilarity(queryEmbedding, vec))
      }
      .sortedByDescending { it.score }
      .take(topK)
  }

  companion object {
    fun floatArrayToBytes(arr: FloatArray): ByteArray {
      val buf = ByteBuffer.allocate(arr.size * 4).order(ByteOrder.LITTLE_ENDIAN)
      arr.forEach { buf.putFloat(it) }
      return buf.array()
    }

    fun bytesToFloatArray(bytes: ByteArray): FloatArray {
      val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
      return FloatArray(bytes.size / 4) { buf.float }
    }

    fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
      val len = minOf(a.size, b.size)
      var dot = 0f
      for (i in 0 until len) dot += a[i] * b[i]
      return dot
    }
  }
}
