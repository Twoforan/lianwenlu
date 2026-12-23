package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.data.entity.ReaderBookmark

internal data class ReaderExcerpt(
    val chapterId: Long,
    val startOffset: Int,
    val content: String,
    val sourceLength: Int
) {
    /** 书签唯一键是书籍、章节和原文起点。只生成编辑草稿，保存由用户确认。 */
    fun bookmarkDraft(bookId: Long, bookmarks: List<ReaderBookmark>): ReaderBookmark {
        val existing = bookmarks.firstOrNull {
            it.bookId == bookId && it.chapterId == chapterId && it.characterOffset == startOffset
        }
        val fraction = startOffset.toFloat() / sourceLength.coerceAtLeast(1)
        return existing?.copy(content = content, fraction = fraction) ?: ReaderBookmark(
            bookId = bookId,
            chapterId = chapterId,
            characterOffset = startOffset,
            fraction = fraction,
            note = "",
            content = content,
            createdAt = System.currentTimeMillis()
        )
    }
}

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
    val bodyStart: Int get() = segments.firstOrNull()?.renderedStart ?: text.length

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

    private fun segmentIndex(renderedOffset: Int): Int {
        val index = segments.binarySearchBy(renderedOffset) { it.renderedStart }
        return if (index >= 0) index else -index - 2
    }

    /** 返回整章排版文本内的自然段，标题、段间距和空章提示均不属于正文。 */
    fun paragraphAt(renderedOffset: Int): IntRange? {
        val segment = segments.getOrNull(segmentIndex(renderedOffset)) ?: return null
        val end = segment.renderedStart + segment.length
        return if (renderedOffset < end) segment.renderedStart until end else null
    }

    /** 选区是排版文本的左闭右开区间。跨段时按原文截取，保留真实换行与缩进。 */
    fun excerpt(chapterId: Long, renderedStart: Int, renderedEnd: Int): ReaderExcerpt? {
        var start = minOf(renderedStart, renderedEnd).coerceIn(bodyStart, text.length)
        var end = maxOf(renderedStart, renderedEnd).coerceIn(bodyStart, text.length)
        while (start < end && text[start] == '\n') start++
        while (end > start && text[end - 1] == '\n') end--
        if (start == end) return null
        // 命中代理对中间时向外扩展，避免复制半个字符。
        if (start > bodyStart && text[start].isLowSurrogate() && text[start - 1].isHighSurrogate()) start--
        if (end < text.length && text[end].isLowSurrogate() && text[end - 1].isHighSurrogate()) end++
        val sourceStart = sourceOffset(start)
        val content = source.substring(sourceStart, sourceOffset(end))
        if (content.isBlank()) return null
        return ReaderExcerpt(chapterId, sourceStart, content, source.length)
    }

    fun sourceOffset(renderedOffset: Int): Int {
        val offset = renderedOffset.coerceIn(0, text.length)
        val index = segmentIndex(offset)
        val segment = segments.getOrNull(index) ?: return 0
        val within = offset - segment.renderedStart
        if (within <= segment.length) return (segment.sourceStart + within).coerceAtMost(source.length)
        return segments.getOrNull(index + 1)?.sourceStart ?: source.length
    }

    fun renderedOffset(characterOffset: Int, excerpt: String? = null): Int {
        // 首字书摘和首页书签都可能存为 0。仅当摘录匹配正文时才跳过标题。
        if (characterOffset == 0 && !excerpt.isNullOrBlank() && source.startsWith(excerpt)) return bodyStart
        if (characterOffset <= 0) return 0
        val offset = characterOffset.coerceAtMost(source.length)
        val segment = segments.lastOrNull { it.sourceStart <= offset }
            ?: return segments.firstOrNull()?.renderedStart ?: 0
        val within = offset - segment.sourceStart
        if (within <= segment.length) return segment.renderedStart + within
        return segments.firstOrNull { it.sourceStart > offset }?.renderedStart ?: text.length
    }

    /** 只标出与原文仍一致的摘录。用户改写的书签内容不用于猜测选区。 */
    fun excerptRange(offset: Int, excerpt: String): IntRange? {
        if (excerpt.isBlank() || !source.startsWith(excerpt, offset)) return null
        val start = renderedOffset(offset).coerceAtLeast(bodyStart)
        val end = renderedOffset(offset + excerpt.length)
        return (start until end).takeUnless { it.isEmpty() }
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
