package com.lianwenqi.app.creativepersona.service

import com.lianwenqi.app.ai.ChatTurn

/** Local Token estimates, not provider usage. The half-window is a trigger, never an output cap. */
class PersonaContextBudget(configuredWindow: Int) {
    val knownWindow = configuredWindow > 0
    val window: Int = configuredWindow.takeIf { it > 0 } ?: 32_768
    val compressionThreshold: Int = window / 2
    // Leave room for protocol differences and a response. This is a real context boundary only.
    val inputLimit: Int = window - maxOf(1, window / 20)

    fun tokens(text: String): Int {
        var weighted = 0L
        var index = 0
        while (index < text.length) {
            val point = text.codePointAt(index)
            weighted += when {
                point < 128 -> 1L
                point in 0x2E80..0x9FFF || point in 0xAC00..0xD7AF || point in 0xF900..0xFAFF || point in 0xFF00..0xFFEF -> 4L
                point > 0xFFFF -> 16L
                else -> 8L
            }
            index += Character.charCount(point)
        }
        return bounded((weighted + 3) / 4)
    }

    fun requestTokens(system: String, content: String): Int =
        bounded(tokens(system).toLong() + tokens(content) + 12)

    fun requestTokens(system: String, turns: List<ChatTurn>): Int = bounded(
        tokens(system).toLong() + 6 + turns.sumOf { tokens(it.content).toLong() + 6 }
    )

    fun fits(system: String, content: String): Boolean = requestTokens(system, content) <= inputLimit
    fun shouldCompress(system: String, content: String): Boolean = requestTokens(system, content) >= compressionThreshold

    /** Lossless partitioning is needed only when one item cannot fit the real request window. */
    fun split(text: String, system: String, prefix: String = "", render: (String) -> String = { it }): List<String> {
        require(fits(system, prefix + render(""))) { "模型上下文无法容纳分析提示词，请填写正确的模型上下文Token窗口" }
        if (fits(system, prefix + render(text))) return listOf(text)
        val baseTokens = requestTokens(system, prefix + render(""))
        val splitLimit = if (baseTokens >= compressionThreshold) inputLimit else compressionThreshold
        val pieces = mutableListOf<String>()
        var start = 0
        while (start < text.length) {
            val firstEnd = start + Character.charCount(text.codePointAt(start))
            val minimum = requestTokens(system, prefix + render(text.substring(start, firstEnd)))
            val currentLimit = if (minimum > splitLimit) inputLimit else splitLimit
            // Start at a complete code point: a midpoint inside the first surrogate pair
            // would otherwise move the upper bound left and miss its valid end boundary.
            var low = firstEnd
            var high = text.length
            var best = start
            while (low <= high) {
                val middle = low + (high - low) / 2
                val end = safeBoundary(text, middle)
                if (end > start && requestTokens(system, prefix + render(text.substring(start, end))) <= currentLimit) {
                    best = end
                    low = middle + 1
                } else high = middle - 1
            }
            require(best > start) { "模型上下文无法容纳完整字符与分析提示词" }
            pieces += text.substring(start, best)
            start = best
        }
        return pieces
    }

    private fun safeBoundary(text: String, offset: Int): Int =
        if (offset > 0 && offset < text.length && text[offset - 1].isHighSurrogate() && text[offset].isLowSurrogate()) offset - 1 else offset

    private fun bounded(value: Long): Int = value.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
}
