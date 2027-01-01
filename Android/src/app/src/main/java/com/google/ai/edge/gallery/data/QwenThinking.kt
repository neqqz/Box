package com.google.ai.edge.gallery.data

// Only hybrid Qwen chat models accept both assistant prefixes.
internal fun supportsQwenThinking(file: String): Boolean {
  val name = file.substringAfterLast('/').lowercase()
  return name.endsWith(".gguf") && Regex("""qwen[-_ ]?3(?:[.]5)?[-_ ]""").containsMatchIn(name) &&
    listOf("thinking", "instruct-2507", "coder", "embedding", "reranker").none { it in name }
}
