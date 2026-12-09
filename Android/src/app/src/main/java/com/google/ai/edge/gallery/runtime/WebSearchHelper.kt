package com.google.ai.edge.gallery.runtime

import android.content.Context
import android.util.Log
import com.google.ai.edge.gallery.security.OfflineMode
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val TAG = "BoxWebSearchHelper"

/**
 * Lightweight web search helper for grounding LLM responses with live internet results.
 * Respects [OfflineMode] and persists toggle state in `box_settings`.
 */
object WebSearchHelper {

  private const val PREFS_NAME = "box_settings"
  private const val KEY_WEB_SEARCH = "web_search_enabled"
  private const val TIMEOUT_MS = 6000

  private val _isEnabled = MutableStateFlow(false)
  val isEnabled: StateFlow<Boolean> = _isEnabled.asStateFlow()

  data class SearchResult(
    val title: String,
    val snippet: String,
    val url: String,
  )

  fun init(context: Context) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    _isEnabled.value = prefs.getBoolean(KEY_WEB_SEARCH, false)
  }

  fun setEnabled(context: Context, enabled: Boolean) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit().putBoolean(KEY_WEB_SEARCH, enabled).apply()
    _isEnabled.value = enabled
  }

  suspend fun search(query: String, maxResults: Int = 5): List<SearchResult> =
    withContext(Dispatchers.IO) {
      val trimmed = query.trim()
      if (trimmed.isEmpty()) return@withContext emptyList()
      OfflineMode.assertOnlineOrThrow()

      val htmlResults = runCatching { searchDuckDuckGoHtml(trimmed, maxResults) }
        .onFailure { Log.w(TAG, "DuckDuckGo HTML search failed: ${it.message}") }
        .getOrDefault(emptyList())
      if (htmlResults.isNotEmpty()) return@withContext htmlResults

      val instantResults = runCatching { searchDuckDuckGoInstant(trimmed, maxResults) }
        .onFailure { Log.w(TAG, "DuckDuckGo Instant Answer failed: ${it.message}") }
        .getOrDefault(emptyList())
      if (instantResults.isNotEmpty()) return@withContext instantResults

      runCatching { searchWikipedia(trimmed, maxResults) }
        .onFailure { Log.w(TAG, "Wikipedia search failed: ${it.message}") }
        .getOrDefault(emptyList())
    }

  private fun searchWikipedia(query: String, maxResults: Int): List<SearchResult> {
    val encoded = URLEncoder.encode(query, "UTF-8")
    val hasCyrillic = query.any { it in '\u0400'..'\u04FF' }
    val lang = if (hasCyrillic) "ru" else "en"
    val body = httpGet(
      "https://$lang.wikipedia.org/w/api.php?action=query&list=search&srsearch=$encoded&srlimit=$maxResults&format=json&utf8=1"
    )
    if (body.isBlank()) return emptyList()
    val searchArr = JSONObject(body).optJSONObject("query")?.optJSONArray("search") ?: return emptyList()
    val results = mutableListOf<SearchResult>()
    for (i in 0 until searchArr.length()) {
      val item = searchArr.optJSONObject(i) ?: continue
      val title = item.optString("title", "").trim()
      val snippet = stripHtml(item.optString("snippet", ""))
      if (title.isNotEmpty()) {
        val url = "https://$lang.wikipedia.org/wiki/${URLEncoder.encode(title.replace(' ', '_'), "UTF-8")}"
        results.add(SearchResult(title = title, snippet = snippet, url = url))
      }
    }
    return results
  }

  fun formatPromptWithSearchResults(query: String, results: List<SearchResult>): String {
    if (results.isEmpty()) return query
    val sb = StringBuilder()
    sb.appendLine("Web search results for: \"$query\"")
    sb.appendLine("---")
    results.forEachIndexed { idx, r ->
      sb.appendLine("[${idx + 1}] ${r.title}")
      if (r.snippet.isNotBlank()) sb.appendLine(r.snippet)
      if (r.url.isNotBlank()) sb.appendLine("URL: ${r.url}")
      sb.appendLine()
    }
    sb.appendLine("---")
    sb.appendLine("Use the web search results above if relevant to answer the user's request accurately.")
    sb.appendLine("User request: $query")
    return sb.toString()
  }

  private fun searchDuckDuckGoHtml(query: String, maxResults: Int): List<SearchResult> {
    val encoded = URLEncoder.encode(query, "UTF-8")
    val html = httpGet("https://html.duckduckgo.com/html/?q=$encoded")
    if (html.isBlank()) return emptyList()

    val linkRegex = Regex(
      """<a[^>]*class="result__a"[^>]*href="([^"]+)"[^>]*>(.*?)</a>""",
      setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    val snippetRegex = Regex(
      """<a[^>]*class="result__snippet"[^>]*>(.*?)</a>|<div[^>]*class="result__snippet"[^>]*>(.*?)</div>""",
      setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )

    val links = linkRegex.findAll(html).take(maxResults).toList()
    val snippets = snippetRegex.findAll(html).take(maxResults).toList()

    return links.mapIndexed { i, match ->
      val rawUrl = match.groupValues[1]
      val title = stripHtml(match.groupValues[2])
      val rawSnippet = snippets.getOrNull(i)?.let {
        it.groupValues[1].ifEmpty { it.groupValues[2] }
      } ?: ""
      SearchResult(
        title = title,
        snippet = stripHtml(rawSnippet),
        url = rawUrl,
      )
    }.filter { it.title.isNotBlank() }
  }

  private fun searchDuckDuckGoInstant(query: String, maxResults: Int): List<SearchResult> {
    val encoded = URLEncoder.encode(query, "UTF-8")
    val body = httpGet("https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1")
    if (body.isBlank()) return emptyList()

    val json = JSONObject(body)
    val results = mutableListOf<SearchResult>()

    val abstractText = json.optString("AbstractText", "").trim()
    val abstractUrl = json.optString("AbstractURL", "").trim()
    val heading = json.optString("Heading", "").trim()
    if (abstractText.isNotEmpty()) {
      results.add(
        SearchResult(
          title = heading.ifEmpty { query },
          snippet = abstractText,
          url = abstractUrl,
        )
      )
    }

    val related = json.optJSONArray("RelatedTopics")
    if (related != null) {
      for (i in 0 until related.length()) {
        if (results.size >= maxResults) break
        val item = related.optJSONObject(i) ?: continue
        val text = item.optString("Text", "").trim()
        val firstUrl = item.optString("FirstURL", "").trim()
        if (text.isNotEmpty()) {
          results.add(SearchResult(title = text.take(80), snippet = text, url = firstUrl))
        }
      }
    }
    return results
  }

  private fun httpGet(urlStr: String): String {
    val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
      requestMethod = "GET"
      connectTimeout = TIMEOUT_MS
      readTimeout = TIMEOUT_MS
      setRequestProperty(
        "User-Agent",
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36",
      )
    }
    return try {
      if (conn.responseCode in 200..299) {
        conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
      } else {
        ""
      }
    } finally {
      conn.disconnect()
    }
  }

  private fun stripHtml(raw: String): String {
    return raw
      .replace(Regex("<[^>]+>"), " ")
      .replace("&amp;", "&")
      .replace("&quot;", "\"")
      .replace("&#39;", "'")
      .replace("&lt;", "<")
      .replace("&gt;", ">")
      .replace("&nbsp;", " ")
      .replace(Regex("\\s+"), " ")
      .trim()
  }
}
