package com.google.ai.edge.gallery.runtime

import com.google.ai.edge.gallery.data.supportsQwenThinking
import com.google.ai.edge.gallery.engine.LlamaOutput
import com.google.ai.edge.gallery.engine.visibleDeltas
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ChatFeaturesTest {
  @Test fun explicitSearchAndLocalRequests() {
    assertEquals("AI", WebSearchHelper.searchQuery("/search AI"))
    assertEquals("Москва", WebSearchHelper.searchQuery("Найди в интернете: Москва"))
    assertNull(WebSearchHelper.searchQuery("напиши код для web сервера"))
    assertNull(WebSearchHelper.searchQuery("привет!"))
  }

  @Test fun resultsKeepTheirOwnSnippetsAndDirectLinks() {
    val html = """
      <div class="result"><a href="https://one.org/" class="result__a">First</a></div>
      <div class="result"><a class="result__a" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Ftwo.org%2Fa%3Fx%3D1%26y%3D2">A &amp; B</a>
      <div class="result__snippet">Only <b>second</b></div></div>
      <div class="result"><a class="result__a" href="https://one.org/">Duplicate</a></div>
      <div class="result"><a class="result__a" href="javascript:void(0)">Bad</a></div>
    """
    val results = WebSearchHelper.parseDuckDuckGo(html, 5)
    assertEquals(2, results.size)
    assertEquals("", results.first().snippet)
    assertEquals(WebSearchHelper.SearchResult("A & B", "Only second", "https://two.org/a?x=1&y=2"), results.last())
    assertTrue(WebSearchHelper.formatPromptWithSearchResults("test", results).contains("[2] two.org"))
  }

  @Test(expected = java.io.IOException::class)
  fun challengeIsNotASearchResult() {
    WebSearchHelper.parseDuckDuckGo("<form id='challenge-form'></form>", 5)
  }

  @Test fun wikipediaFallback() {
    val json = """{"query":{"search":[{"title":"Москва","snippet":"<b>Москва</b> — город"}]}}"""
    val result = WebSearchHelper.parseWikipedia(json, "ru").single()
    assertEquals("Москва — город", result.snippet)
    assertTrue(result.url.startsWith("https://ru.wikipedia.org/wiki/"))
  }

  @Test fun qwenHybridFileNames() {
    assertTrue(supportsQwenThinking("imports/Qwen3.5-4B-abliterated-Q4_K_M.gguf"))
    assertTrue(supportsQwenThinking("Qwen3-4B.gguf"))
    assertFalse(supportsQwenThinking("Qwen3-4B-Thinking-2507.gguf"))
    assertFalse(supportsQwenThinking("Qwen3-4B.litertlm"))
  }

  @Test fun splitThinkingTagsStayOutOfAnswer() = runBlocking {
    val reasoning = StringBuilder()
    val answer = "<think>abc</think>Ответ".chunked(1).asFlow()
      .visibleDeltas(LlamaOutput(true), onThinking = { reasoning.append(it) }).toList()
    assertEquals("abc", reasoning.toString())
    assertEquals("Ответ", answer.joinToString(""))
  }
}
