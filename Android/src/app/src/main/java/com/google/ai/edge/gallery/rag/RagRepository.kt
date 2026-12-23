package com.google.ai.edge.gallery.rag

import android.net.Uri
import com.google.ai.edge.gallery.data.local.dao.RagChunkDao
import com.google.ai.edge.gallery.data.local.dao.RagDocumentDao
import com.google.ai.edge.gallery.data.local.entities.RagChunkEntity
import com.google.ai.edge.gallery.data.local.entities.RagDocumentEntity
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

@Singleton
class RagRepository @Inject constructor(
  private val documentParser: DocumentParser,
  private val embeddingModel: EmbeddingModel,
  private val ragDocumentDao: RagDocumentDao,
  private val ragChunkDao: RagChunkDao,
  private val vectorStore: RagVectorStore,
) {
  fun observeDocuments(): Flow<List<RagDocumentEntity>> = ragDocumentDao.observeAll()

  suspend fun indexDocument(
    uri: Uri,
    titleOverride: String? = null,
    onProgress: (String) -> Unit = {},
  ): RagDocumentEntity {
    onProgress("Reading PDF…")
    val title = titleOverride ?: documentParser.resolveDisplayName(uri)
    onProgress("Extracting text…")
    val text = documentParser.extractText(uri)
    val chunks = documentParser.chunkText(text)
    onProgress("Splitting into ${chunks.size} chunks…")
    val docId = UUID.randomUUID().toString()
    val doc = RagDocumentEntity(
      id = docId,
      title = title,
      uri = uri.toString(),
      createdAt = System.currentTimeMillis(),
      chunkCount = chunks.size,
    )
    ragDocumentDao.insert(doc)
    val entities = chunks.mapIndexed { index, chunkText ->
      onProgress("Embedding chunk ${index + 1}/${chunks.size}…")
      val emb = embeddingModel.embed(chunkText)
      RagChunkEntity(
        documentId = docId,
        ordinal = index,
        text = chunkText,
        embedding = RagVectorStore.floatArrayToBytes(emb),
      )
    }
    if (entities.isNotEmpty()) {
      ragChunkDao.insertAll(entities)
    }
    return doc
  }

  suspend fun deleteDocument(docId: String) {
    val doc = ragDocumentDao.getById(docId) ?: return
    ragDocumentDao.delete(doc)
  }

  suspend fun retrieveContext(
    query: String,
    documentIds: List<String>? = null,
    topK: Int = 4,
  ): List<RagSearchResult> {
    val queryEmb = embeddingModel.embed(query)
    return vectorStore.search(queryEmb, documentIds, topK)
  }
}
