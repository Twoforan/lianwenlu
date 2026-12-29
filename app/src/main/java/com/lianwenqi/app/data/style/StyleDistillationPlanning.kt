package com.lianwenqi.app.data.style

import kotlinx.serialization.Serializable

/** 一段连续来源文本，范围使用原样本文本中的 UTF-16 offset；文本切片彼此无重叠、不漏字。 */
data class StyleDistillationSegment(
    val sampleOrder: Int,
    val format: StyleSampleFormat,
    val startChar: Int,
    val endChar: Int,
    /** 引用内存中的原始样本，不在规划时复制片段；请求组装时才创建当前批次字符串。 */
    val sourceText: String
) {
    val charCount: Int get() = endChar - startChar
    val text: String get() = sourceText.substring(startChar, endChar)
}

/** 一次蒸馏请求处理一批按序连续的原文；Unicode 边界保护可能让字符预算有少量上浮。 */
data class StyleDistillationBatch(
    val index: Int,
    val segments: List<StyleDistillationSegment>
) {
    val charCount: Int get() = segments.sumOf { it.charCount }

    fun asPromptText(): String = buildString {
        segments.forEachIndexed { index, segment ->
            appendLine("【样本 ${segment.sampleOrder} · ${segment.format.label} · 片段 ${segment.startChar + 1}-${segment.endChar}】")
            appendLine(segment.text)
            if (index != segments.lastIndex) appendLine()
        }
    }
}

/** 缩小批次前已处理的部分仍用原来的字数预算切分，保留自然断句和跳过记录。 */
@Serializable
data class StyleDistillationBatchPrefix(val count: Int, val batchChars: Int)

data class StyleDistillationPlan(
    val batches: List<StyleDistillationBatch>,
    val totalChars: Int,
    val batchChars: Int
) {
    val totalBatches: Int get() = batches.size
}

/**
 * 将所有可用样本文本按顺序完整切分为约 50,000 字符的批次。
 * 优先在段落 / 句子边界切分；若近期没有自然边界，则在目标字符边界切分。
 */
object StyleDistillationPlanner {
    const val DEFAULT_BATCH_CHARS = 50_000
    const val RETRY_BATCH_CHARS = 12_000
    private const val MIN_PREFERRED_BOUNDARY_RATIO = 0.70
    private val preferredBreaks = setOf('。', '！', '？', '!', '?', '；', ';', '\n', '\r', '…')

    fun plan(
        samples: List<StyleSampleInput>,
        batchChars: Int = DEFAULT_BATCH_CHARS,
        originalBatches: StyleDistillationBatchPrefix? = null
    ): StyleDistillationPlan {
        require(batchChars > 0 && (originalBatches == null || originalBatches.batchChars > 0)) { "每批字符数必须大于 0" }
        val usable = samples.asSequence()
            // 保留纯空白文本，它仍属于来源原文；仅忽略真正为空的样本。
            .filter { it.text.isNotEmpty() }
            .sortedBy { it.order }
            .toList()
        val totalChars = usable.sumOf { it.text.length }
        if (usable.isEmpty()) return StyleDistillationPlan(emptyList(), 0, batchChars)

        val result = mutableListOf<StyleDistillationBatch>()
        var currentSegments = mutableListOf<StyleDistillationSegment>()
        var currentChars = 0

        fun flush() {
            if (currentSegments.isEmpty()) return
            result += StyleDistillationBatch(result.size + 1, currentSegments.toList())
            currentSegments = mutableListOf()
            currentChars = 0
        }

        usable.forEach { sample ->
            var start = 0
            while (start < sample.text.length) {
                val limit = if (originalBatches != null && result.size < originalBatches.count) {
                    originalBatches.batchChars
                } else batchChars
                val available = limit - currentChars
                if (available <= 0) {
                    flush()
                    continue
                }
                val proposedEnd = start + minOf(available, sample.text.length - start)
                val targetEnd = safeEnd(sample.text, start, proposedEnd)
                val boundary = chooseBoundary(sample.text, start, targetEnd, available)
                currentSegments += StyleDistillationSegment(
                    sampleOrder = sample.order,
                    format = sample.format,
                    startChar = start,
                    endChar = boundary.end,
                    sourceText = sample.text
                )
                currentChars += boundary.end - start
                start = boundary.end
                // A natural break inside a sample is a batch boundary; sample ends can still pack together.
                if (currentChars >= limit || (boundary.isNatural && start < sample.text.length)) flush()
            }
        }
        flush()
        return StyleDistillationPlan(result, totalChars, batchChars)
    }

    private data class BoundaryChoice(val end: Int, val isNatural: Boolean)

    private fun chooseBoundary(text: String, start: Int, targetEnd: Int, available: Int): BoundaryChoice {
        if (targetEnd >= text.length) return BoundaryChoice(targetEnd, isNatural = false)
        val minimum = start + (available * MIN_PREFERRED_BOUNDARY_RATIO).toInt().coerceAtLeast(1)
        for (index in (targetEnd - 1).downTo(minimum.coerceAtMost(targetEnd - 1))) {
            if (text[index] in preferredBreaks) {
                return BoundaryChoice(safeEnd(text, start, index + 1), isNatural = true)
            }
        }
        return BoundaryChoice(targetEnd, isNatural = false)
    }

    /**
     * Move a cut to the next Unicode text boundary when possible. Offsets and budgets are UTF-16
     * units for compatibility with String, but slices must not bisect surrogate pairs, combining
     * sequences, emoji joiner sequences, flag pairs, or CRLF line endings.
     */
    private fun safeEnd(text: String, start: Int, proposed: Int): Int {
        var end = proposed.coerceAtLeast(start + 1).coerceAtMost(text.length)
        if (end < text.length && end > start && text[end - 1].isHighSurrogate() && text[end].isLowSurrogate()) {
            end++
        }
        while (end < text.length && end > start) {
            val next = text.codePointAt(end)
            val previous = text.codePointBefore(end)
            val joinsPrevious = next == '\n'.code && previous == '\r'.code ||
                isExtendingCodePoint(next) ||
                next == ZERO_WIDTH_JOINER || previous == ZERO_WIDTH_JOINER ||
                completesRegionalIndicatorPair(text, start, end, next)
            if (!joinsPrevious) break
            end += Character.charCount(next)
        }
        return if (end <= start) proposed.coerceAtMost(text.length) else end
    }

    private fun isExtendingCodePoint(codePoint: Int): Boolean =
        Character.getType(codePoint) in setOf(
            Character.NON_SPACING_MARK.toInt(),
            Character.COMBINING_SPACING_MARK.toInt(),
            Character.ENCLOSING_MARK.toInt()
        ) || codePoint in VARIATION_SELECTOR_START..VARIATION_SELECTOR_END ||
        codePoint in SUPPLEMENTARY_VARIATION_SELECTOR_START..SUPPLEMENTARY_VARIATION_SELECTOR_END ||
        codePoint in EMOJI_MODIFIER_START..EMOJI_MODIFIER_END ||
        codePoint in EMOJI_TAG_START..EMOJI_TAG_END

    /** Regional indicators are paired left-to-right; never leave a single flag half in a batch. */
    private fun completesRegionalIndicatorPair(
        text: String,
        start: Int,
        boundary: Int,
        next: Int
    ): Boolean {
        if (!next.isRegionalIndicator() || !text.codePointBefore(boundary).isRegionalIndicator()) return false
        var count = 0
        var cursor = boundary
        while (cursor > start) {
            val codePoint = text.codePointBefore(cursor)
            if (!codePoint.isRegionalIndicator()) break
            count++
            cursor -= Character.charCount(codePoint)
        }
        return count % 2 == 1
    }

    private fun Int.isRegionalIndicator(): Boolean = this in REGIONAL_INDICATOR_START..REGIONAL_INDICATOR_END

    private const val ZERO_WIDTH_JOINER = 0x200D
    private const val VARIATION_SELECTOR_START = 0xFE00
    private const val VARIATION_SELECTOR_END = 0xFE0F
    private const val SUPPLEMENTARY_VARIATION_SELECTOR_START = 0xE0100
    private const val SUPPLEMENTARY_VARIATION_SELECTOR_END = 0xE01EF
    private const val EMOJI_MODIFIER_START = 0x1F3FB
    private const val EMOJI_MODIFIER_END = 0x1F3FF
    private const val EMOJI_TAG_START = 0xE0020
    private const val EMOJI_TAG_END = 0xE007F
    private const val REGIONAL_INDICATOR_START = 0x1F1E6
    private const val REGIONAL_INDICATOR_END = 0x1F1FF
}
