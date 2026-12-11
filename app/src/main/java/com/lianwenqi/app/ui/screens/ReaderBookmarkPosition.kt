package com.lianwenqi.app.ui.screens

/** 当前可见正文的源字符范围；不依赖字号、页码或菜单是否打开。 */
internal data class ReaderVisiblePage(
    val chapterId: Long,
    val startOffset: Int,
    val endOffset: Int,
    val content: String,
    val sourceLength: Int
) {
    fun contains(characterOffset: Int): Boolean {
        // 与跳转使用同一有效锚点；正文缩短后仍编辑旧书签，不在章尾另建一条。
        val effectiveOffset = characterOffset.coerceAtMost(sourceLength)
        return effectiveOffset >= startOffset && effectiveOffset < endOffset.coerceAtLeast(startOffset + 1)
    }
}

/** 把排版后的标题、段间空行映射回原始正文，书签不会因段距变化而漂移。 */
internal class ReaderBookmarkTextMap(title: String, private val source: String, blankLines: Int) {
    private data class Segment(val renderedStart: Int, val sourceStart: Int, val length: Int)
    private val segments: List<Segment>
    val text: String

    init {
        val parts = ArrayList<Segment>()
        text = buildString {
            if (title.isNotBlank()) append(title).append("\n\n")
            var sourceStart = 0
            var hasParagraph = false
            while (sourceStart <= source.length) {
                val newline = source.indexOf('\n', sourceStart).let { if (it < 0) source.length else it }
                val sourceEnd = if (newline < source.length && newline > sourceStart && source[newline - 1] == '\r') newline - 1 else newline
                val line = source.substring(sourceStart, sourceEnd)
                if (line.isNotBlank()) {
                    if (hasParagraph) append("\n".repeat(blankLines.coerceAtLeast(0) + 1))
                    parts.add(Segment(length, sourceStart, line.length))
                    append(line)
                    hasParagraph = true
                }
                if (newline == source.length) break
                sourceStart = newline + 1
            }
            if (!hasParagraph) append("（本章暂无正文）")
        }
        segments = parts
    }

    fun sourceOffset(renderedOffset: Int): Int {
        val offset = renderedOffset.coerceIn(0, text.length)
        val segment = segments.lastOrNull { it.renderedStart <= offset } ?: return 0
        val within = offset - segment.renderedStart
        if (within <= segment.length) return (segment.sourceStart + within).coerceAtMost(source.length)
        return segments.firstOrNull { it.renderedStart > offset }?.sourceStart ?: source.length
    }

    fun renderedOffset(characterOffset: Int): Int {
        if (characterOffset <= 0) return 0
        val offset = characterOffset.coerceAtMost(source.length)
        val segment = segments.lastOrNull { it.sourceStart <= offset }
            ?: return segments.firstOrNull()?.renderedStart ?: 0
        val within = offset - segment.sourceStart
        if (within <= segment.length) return segment.renderedStart + within
        return segments.firstOrNull { it.sourceStart > offset }?.renderedStart ?: text.length
    }

    fun visiblePage(chapterId: Long, renderedStart: Int, renderedEnd: Int): ReaderVisiblePage {
        val start = renderedStart.coerceIn(0, text.length)
        val end = renderedEnd.coerceIn(start, text.length)
        return ReaderVisiblePage(
            chapterId = chapterId,
            startOffset = sourceOffset(start),
            endOffset = if (end == text.length) source.length + 1 else sourceOffset(end),
            content = text.substring(start, end).trim(),
            sourceLength = source.length
        )
    }
}
