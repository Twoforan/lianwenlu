package com.lianwenqi.app.ai

private val blockPrefix = Regex("""^([ \t　]*)(?:#{1,6}|>|[-+*])[ \t]+""")
private val fence = Regex("""^[ \t]*```[\w+-]*[ \t]*$""")
private val inlineMarks = listOf(
    Regex("""`([^`\r\n]+)`"""),
    Regex("""\*\*([^*\r\n]+)\*\*"""),
    Regex("""~~([^~\r\n]+)~~"""),
    Regex("""(?<![A-Za-z0-9_])__([^_\r\n]+)__(?![A-Za-z0-9_])"""),
    Regex("""(?<![A-Za-z0-9_])_([^_\s](?:[^_\r\n]*[^_\s])?)_(?![A-Za-z0-9_])"""),
    Regex("""(?<![\d*])\*([^*\s](?:[^*\r\n]*[^*\s])?)\*(?![\d*])""")
)

internal fun aiChapterBody(text: String, filterMarkdown: Boolean): String {
    if (!filterMarkdown) return text
    val cleaned = text.lineSequence().filterNot { fence.matches(it) }.joinToString("\n") { line ->
        inlineMarks.fold(blockPrefix.replaceFirst(line, "$1")) { value, pattern ->
            pattern.replace(value, "$1")
        }
    }
    // Avoid overwriting a chapter with an empty result when only markers were supplied.
    return cleaned.ifBlank { text }
}
