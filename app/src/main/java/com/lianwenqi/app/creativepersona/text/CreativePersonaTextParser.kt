package com.lianwenqi.app.creativepersona.text

/** All offsets are UTF-16 indices, with an inclusive start and exclusive end. */
data class CreativePersonaTextRange(val startOffset: Int, val endOffset: Int, val wordCount: Int)

data class CreativePersonaParsedChapter(
    val chapterIndex: Int,
    val title: String,
    val startOffset: Int,
    val endOffset: Int,
    val wordCount: Int,
    val scenes: List<CreativePersonaTextRange>
)

/**
 * Structural splitting of the immutable imported text. Normalize only at import, persist that exact
 * string, then call [parse] on it without any further trimming/normalization when resuming a run.
 * Default scenes target 50,000 UTF-16 characters; analysis further splits them when the model
 * context budget cannot fit a complete scene.
 */
class CreativePersonaTextParser(
    val targetSceneChars: Int = 50_000,
    val maxSceneChars: Int = 50_000
) {
    init {
        require(targetSceneChars >= 2)
        require(maxSceneChars >= targetSceneChars)
    }

    fun parse(source: String): List<CreativePersonaParsedChapter> {
        if (source.isBlank()) return emptyList()
        val lines = lines(source)
        val headings = lines.mapNotNull { line ->
            val title = source.substring(line.start, line.contentEnd).trim()
                .replace(MARKDOWN_PREFIX, "")
            if (title.length in 1..120 && CHAPTER_HEADING.matches(title)) line.start to title else null
        }
        val starts = mutableListOf<Pair<Int, String>>()
        if (headings.isEmpty()) {
            starts += 0 to "正文"
        } else {
            if (headings.first().first > 0) starts += 0 to "序章"
            starts += headings
        }
        return starts.mapIndexed { index, (start, title) ->
            val end = starts.getOrNull(index + 1)?.first ?: source.length
            CreativePersonaParsedChapter(
                chapterIndex = index, title = title, startOffset = start, endOffset = end,
                wordCount = countContent(source, start, end),
                scenes = splitScenes(source, start, end, lines)
            )
        }
    }

    private fun splitScenes(source: String, start: Int, end: Int, lines: List<Line>): List<CreativePersonaTextRange> {
        val paragraphs = sortedSetOf<Int>()
        val sentences = sortedSetOf<Int>()
        val minorBreaks = sortedSetOf<Int>()
        val transitions = sortedSetOf<Int>()
        val chapterLines = lines.filter { it.start >= start && it.start < end }
        for (line in chapterLines) {
            val content = source.substring(line.start, minOf(line.contentEnd, end)).trim()
            val after = minOf(line.end, end)
            if (after > start) paragraphs += after
            if (SCENE_SEPARATOR.matches(content)) {
                if (after in (start + 1) until end) transitions += after
            } else if (line.start > start && SCENE_TRANSITION.containsMatchIn(content)) {
                transitions += line.start
            }
        }
        var i = start
        while (i < end) {
            val c = source[i]
            if (c in SENTENCE_ENDS || (c == '.' && (i + 1 == end || source[i + 1].isWhitespace()))) {
                var after = i + 1
                while (after < end && source[after] in CLOSING_QUOTES) after++
                sentences += after
            } else if (c.isWhitespace() || c in MINOR_BREAKS) {
                minorBreaks += i + 1
            }
            i++
        }
        transitions += end
        val result = mutableListOf<CreativePersonaTextRange>()
        var sceneStart = start
        for (transition in transitions) {
            // A separator/heading alone is kept with the following content where possible.
            if (transition <= sceneStart) continue
            var cursor = sceneStart
            while (cursor < transition) {
                val remaining = transition - cursor
                val cut = if (remaining <= maxSceneChars && remaining <= targetSceneChars * 5L / 4L) {
                    transition
                } else {
                    val target = minOf(cursor.toLong() + targetSceneChars, transition.toLong()).toInt()
                    val limit = minOf(cursor.toLong() + maxSceneChars, transition.toLong()).toInt()
                    val minimum = cursor + targetSceneChars / 2
                    val paragraphLimit = minOf(limit.toLong(), cursor.toLong() + targetSceneChars * 5L / 4L).toInt()
                    chooseBoundary(paragraphs, minimum, target, paragraphLimit)
                        ?: chooseBoundary(sentences, minimum, target, limit)
                        ?: chooseBoundary(minorBreaks, minimum, target, limit)
                        // An unpunctuated over-budget sentence has no structural boundary. This
                        // last-resort cap advances by complete code points, never half an emoji.
                        ?: safeBoundaryBefore(source, limit)
                }
                val safeCut = safeBoundaryBefore(source, cut).coerceAtLeast(cursor + 1)
                result += CreativePersonaTextRange(cursor, safeCut, countContent(source, cursor, safeCut))
                cursor = safeCut
            }
            sceneStart = transition
        }
        return result
    }

    private fun chooseBoundary(boundaries: java.util.SortedSet<Int>, minimum: Int, target: Int, limit: Int): Int? {
        val candidates = boundaries.tailSet(minimum).headSet(limit + 1)
        if (candidates.isEmpty()) return null
        return candidates.lastOrNull { it <= target } ?: candidates.first()
    }

    private data class Line(val start: Int, val contentEnd: Int, val end: Int)

    private fun lines(source: String): List<Line> {
        val result = mutableListOf<Line>()
        var start = 0
        while (start < source.length) {
            val newline = source.indexOf('\n', start)
            if (newline < 0) {
                result += Line(start, source.length, source.length)
                break
            }
            result += Line(start, newline, newline + 1)
            start = newline + 1
        }
        return result
    }

    companion object {
        private val MARKDOWN_PREFIX = Regex("^#{1,6}\\s+")
        private val CHAPTER_HEADING = Regex(
            "^(?:第[〇零一二三四五六七八九十百千万两0-9]+[章节回卷部篇].*|" +
                "chapter\\s+(?:[0-9]+|[ivxlcdm]+)\\b.*|" +
                "(?:序章|楔子|前言|序言|引子|尾声|后记|终章|番外)(?:[：:、\\s].*|[一二三四五六七八九十0-9]+.*)?)$",
            RegexOption.IGNORE_CASE
        )
        private val SCENE_SEPARATOR = Regex("^(?:[＊*·•—_\\-][\\s＊*·•—_\\-]*){3,}$")
        private val SCENE_TRANSITION = Regex(
            "^(?:与此同时|同一时间|另一边|另一处|镜头转向|场景[：:]|地点[：:]|时间[：:]|" +
                "翌日|次日|第二天|第二日|数日后|几天后|多年后|数年后|当晚|入夜后|天亮后)(?:[，,。\\s：:]|$)"
        )
        private val SENTENCE_ENDS = setOf('。', '！', '？', '!', '?', '；', ';')
        private val CLOSING_QUOTES = setOf('”', '’', '」', '』', '）', ')', '"', '\'')
        private val MINOR_BREAKS = setOf('，', ',', '、', '：', ':')

        /** Single import normalization; preserves paragraph indentation and emoji/ZWJ sequences. */
        fun normalize(raw: String): String {
            val unified = raw.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
            return buildString(unified.length) {
                var index = 0
                while (index < unified.length) {
                    val c = unified[index]
                    when {
                        c.isHighSurrogate() && index + 1 < unified.length && unified[index + 1].isLowSurrogate() -> {
                            append(c).append(unified[++index])
                        }
                        c.isSurrogate() -> append('\uFFFD')
                        c == '\n' || c == '\t' || (c.code >= 0x20 && c.code != 0x7F) -> append(c)
                    }
                    index++
                }
            }
        }

        fun safeBoundaryBefore(source: String, offset: Int): Int {
            val bounded = offset.coerceIn(0, source.length)
            return if (bounded > 0 && bounded < source.length &&
                source[bounded - 1].isHighSurrogate() && source[bounded].isLowSurrogate()
            ) bounded - 1 else bounded
        }

        fun safeBoundaryAfter(source: String, offset: Int): Int {
            val bounded = offset.coerceIn(0, source.length)
            return if (bounded > 0 && bounded < source.length &&
                source[bounded - 1].isHighSurrogate() && source[bounded].isLowSurrogate()
            ) bounded + 1 else bounded
        }

        /** Non-whitespace Unicode code points; offsets themselves always remain UTF-16. */
        fun countContent(source: String, start: Int = 0, end: Int = source.length): Int {
            var cursor = start
            var count = 0
            while (cursor < end) {
                val codePoint = source.codePointAt(cursor)
                if (!Character.isWhitespace(codePoint)) count++
                cursor += Character.charCount(codePoint)
            }
            return count
        }
    }
}
