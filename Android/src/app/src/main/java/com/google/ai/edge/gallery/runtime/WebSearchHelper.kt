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

  data class SearchOutcome(
    val query: String,
    val results: List<SearchResult>,
    val error: String? = null,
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

  /**
   * Heuristic check so regular chat only hits the network when the prompt likely needs
   * up-to-date, external, or factual web lookup rather than greetings, chitchat, or pure coding.
   */
  fun needsWebSearch(query: String): Boolean {
    val q = query.trim().lowercase()
    if (q.length < 4) return false

    val chitchatExact = setOf(
      "привет", "здравствуй", "здравствуйте", "хай", "ку", "доброе утро", "добрый день",
      "добрый вечер", "как дела", "как ты", "что делаешь", "спасибо", "благодарю", "пока",
      "ок", "окей", "понял", "ясно", "да", "нет", "хорошо", "ладно", "тест",
      "hi", "hello", "hey", "how are you", "thanks", "thank you", "ok", "okay", "bye", "test",
    )
    val stripped = q.trimEnd('!', '?', '.', ',', ' ')
    if (stripped in chitchatExact) return false

    val explicitWebKeywords = listOf(
      "найди", "поищи", "загугли", "погугли", "в интернете", "в сети", "в гугле", "википед",
      "новости", "погода", "курс ", "цена ", "сколько стоит", "свежи", "актуальн", "сегодня",
      "вчера", "сейчас", "последн", "вышел", "релиз", "версия", "когда будет", "кто победил",
      "кто выиграл", "search", "google", "look up", "find online", "internet", "web",
      "latest", "recent", "current", "today", "news", "weather", "price", "release", "2025", "2026", "2027",
      "http://", "https://", ".com", ".ru", ".org",
    )
    if (explicitWebKeywords.any { q.contains(it) }) return true

    val localTaskPrefixes = listOf(
      "напиши код", "напиши скрипт", "напиши стих", "напиши текст", "придумай", "сочини",
      "переведи", "исправь", "сократи", "перескажи", "резюмируй", "объясни этот",
      "write a ", "write code", "translate", "summarize", "rewrite", "fix this", "debug",
    )
    if (localTaskPrefixes.any { q.startsWith(it) }) return false

    val questionSignals = listOf(
      "кто ", "где ", "когда ", "сколько ", "какой ", "какая ", "какие ", "что такое ",
      "почему ", "зачем ", "как работает ", "who ", "where ", "when ", "what is ", "how many ",
      "how much ",
    )
    return (q.contains("?") || questionSignals.any { q.startsWith(it) }) && q.split(Regex("\\s+")).size >= 3
  }

  suspend fun search(query: String, maxResults: Int = 5): List<SearchResult> =
    searchWithStatus(query, maxResults).results

  suspend fun searchWithStatus(query: String, maxResults: Int = 5): SearchOutcome =
    withContext(Dispatchers.IO) {
      val trimmed = query.trim()
      if (trimmed.isEmpty()) return@withContext SearchOutcome(trimmed, emptyList())
      if (OfflineMode.isEnabled.value) {
        return@withContext SearchOutcome(
          query = trimmed,
          results = emptyList(),
          error = "Hard Offline Mode is enabled — internet access is blocked.",
        )
      }

      var lastError: Throwable? = null

      val htmlRes = runCatching { searchDuckDuckGoHtml(trimmed, maxResults) }
        .onFailure {
          lastError = it
          Log.w(TAG, "DuckDuckGo HTML search failed: ${it.message}")
        }
      val htmlResults = htmlRes.getOrNull().orEmpty()
      if (htmlResults.isNotEmpty()) {
        return@withContext SearchOutcome(trimmed, htmlResults)
      }

      val instantRes = runCatching { searchDuckDuckGoInstant(trimmed, maxResults) }
        .onFailure {
          lastError = it
          Log.w(TAG, "DuckDuckGo Instant Answer failed: ${it.message}")
        }
      val instantResults = instantRes.getOrNull().orEmpty()
      if (instantResults.isNotEmpty()) {
        return@withContext SearchOutcome(trimmed, instantResults)
      }

      val wikiRes = runCatching { searchWikipedia(trimmed, maxResults) }
        .onFailure {
          lastError = it
          Log.w(TAG, "Wikipedia search failed: ${it.message}")
        }
      val wikiResults = wikiRes.getOrNull().orEmpty()
      if (wikiResults.isNotEmpty()) {
        return@withContext SearchOutcome(trimmed, wikiResults)
      }

      val allFailed = htmlRes.isFailure && instantRes.isFailure && wikiRes.isFailure
      val errorMsg = if (allFailed) {
        "No internet connection or search unreachable (${lastError?.message ?: "network error"})."
      } else {
        null
      }
      SearchOutcome(trimmed, emptyList(), error = errorMsg)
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

  fun formatPromptWithSearchOutcome(query: String, outcome: SearchOutcome): String {
    if (outcome.error != null) {
      return "Web search for \"$query\" failed: ${outcome.error}\n" +
        "Let the user know that web search failed due to missing internet / network error, and answer using your offline knowledge if possible.\n" +
        "User: $query"
    }
    return formatPromptWithSearchResults(query, outcome.results)
  }

  fun formatPromptWithSearchResults(query: String, results: List<SearchResult>): String {
    if (results.isEmpty()) return query
    val sb = StringBuilder()
    sb.appendLine("Web search results for: \"$query\"")
    results.take(3).forEachIndexed { idx, r ->
      val shortSnippet = r.snippet.take(220)
      sb.appendLine("[${idx + 1}] ${r.title}: $shortSnippet")
    }
    sb.appendLine("Answer the user's request using the search results above when relevant.")
    sb.append("User: $query")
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
