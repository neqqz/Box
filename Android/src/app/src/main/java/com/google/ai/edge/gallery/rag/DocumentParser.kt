package com.google.ai.edge.gallery.rag

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.BufferedReader
import java.io.InputStreamReader
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Singleton
class DocumentParser @Inject constructor(
  @ApplicationContext private val context: Context,
) {
  private var pdfBoxInitialized = false

  fun resolveDisplayName(uri: Uri): String {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
      if (it.moveToFirst()) {
        val idx = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (idx >= 0) return it.getString(idx) ?: uri.lastPathSegment ?: "document"
      }
    }
    return uri.lastPathSegment ?: "document"
  }

  suspend fun extractText(uri: Uri): String = withContext(Dispatchers.IO) {
    val mimeType = context.contentResolver.getType(uri) ?: ""
    val name = resolveDisplayName(uri)
    val isPdf = mimeType.contains("pdf", ignoreCase = true) || name.endsWith(".pdf", ignoreCase = true)

    context.contentResolver.openInputStream(uri)?.use { input ->
      if (isPdf) {
        if (!pdfBoxInitialized) {
          PDFBoxResourceLoader.init(context.applicationContext)
          pdfBoxInitialized = true
        }
        PDDocument.load(input).use { doc ->
          PDFTextStripper().getText(doc)
        }
      } else {
        BufferedReader(InputStreamReader(input)).readText()
      }
    } ?: ""
  }

  fun chunkText(text: String, chunkSize: Int = 500, overlap: Int = 80): List<String> {
    val cleaned = text.replace(Regex("\\s+"), " ").trim()
    if (cleaned.isEmpty()) return emptyList()
    if (cleaned.length <= chunkSize) return listOf(cleaned)

    val chunks = mutableListOf<String>()
    var start = 0
    while (start < cleaned.length) {
      val end = (start + chunkSize).coerceAtMost(cleaned.length)
      val chunk = cleaned.substring(start, end).trim()
      if (chunk.isNotEmpty()) chunks.add(chunk)
      if (end == cleaned.length) break
      start = (end - overlap).coerceAtLeast(start + 1)
    }
    return chunks
  }
}
