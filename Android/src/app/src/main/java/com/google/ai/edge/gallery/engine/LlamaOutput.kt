package com.google.ai.edge.gallery.engine

/** Incremental filtering across arbitrary JNI token boundaries. */
internal class LlamaOutput(captureThinking: Boolean = false) {
    private val reasoning = if (captureThinking) StringBuilder() else null

    fun thinkingDelta(): String {
        val buffer = reasoning ?: return ""
        val text = buffer.toString()
        buffer.clear()
        return text
    }

    private val visible = StringBuilder()
    private val pending = StringBuilder()
    private var thinking = false
    private var sent = 0
    private var end = 0
    var stopped = false
        private set

    private fun appendChar(ch: Char) {
        if (thinking) {
            reasoning?.append(ch)
            return
        }
        if (visible.isEmpty() && ch.isWhitespace()) return
        visible.append(ch)
        if (!ch.isWhitespace()) end = visible.length
    }

    fun append(piece: String) {
        for (ch in piece) {
            if (stopped) return
            if (pending.isEmpty() && ch != '<' && ch != 'S') {
                appendChar(ch)
                continue
            }
            pending.append(ch)
            while (pending.isNotEmpty()) {
                val candidate = pending.toString()
                when {
                    candidate in stops -> {
                        stopped = true
                        pending.clear()
                        return
                    }
                    candidate == "<think>" -> thinking = true
                    candidate == "</think>" && thinking -> thinking = false
                    candidate == "System instruction:" -> Unit
                    markers.any { it.startsWith(candidate) && it != candidate } -> break
                    else -> {
                        appendChar(pending[0])
                        pending.deleteCharAt(0)
                        continue
                    }
                }
                pending.clear()
            }
        }
    }

    fun finish() {
        if (!stopped) for (ch in pending) appendChar(ch)
        pending.clear()
    }

    fun delta(): String {
        if (sent == end) return ""
        val text = visible.substring(sent, end)
        sent = end
        return text
    }

    fun response() = visible.substring(0, end)

    private companion object {
        val stops = setOf("<|im_end|>", "<|eot_id|>", "<|endoftext|>", "<|im_start|>")
        val markers = stops + listOf("<think>", "</think>", "System instruction:")
    }
}
