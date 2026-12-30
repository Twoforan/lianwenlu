package com.lianwenqi.desktop

/** Replacement is the string to insert at the requested offset. Caret is absolute in the resulting document. */
internal data class EditorInputEdit(val replacement: String, val caret: Int)

/** Apply typing assistance without changing surrounding manuscript characters or interfering with IME composition. */
internal fun assistChapterInput(
    text: String, offset: Int, removed: Int, insertion: String,
    settings: EditorPreferences, composing: Boolean = false
): EditorInputEdit {
    require(offset in 0..text.length && removed >= 0 && removed <= text.length - offset)
    val unchanged = EditorInputEdit(insertion, offset + insertion.length)
    // Replacements also implement search, AI writes and selections. Formatting those is an explicit action.
    if (composing || removed > 0 || insertion.isEmpty()) return unchanged
    val indent = "　".repeat(settings.indent.coerceIn(0, 4))
    val suffix = text.substring(offset)
    var replacement = insertion
    var within = replacement.length

    if (insertion.length == 1) {
        val char = insertion[0]
        val colon = char == '：' || char == ':' && offset > 0 && isEditorCjk(text[offset - 1])
        if (settings.colonFollowQuote && colon && suffix.firstOrNull() !in setOf('“', '”', '"', '「')) {
            replacement = "：“”"
            within = 2
        } else if (settings.autoPair) {
            val close = editorPairs[char]
            if (close != null && suffix.firstOrNull() != close) {
                replacement += close
                within = 1
            }
        }
        // A first character entered at an unindented paragraph start receives the configured indent.
        if (indent.isNotEmpty() && char != '\n' && char != '\r' &&
            (offset == 0 || text[offset - 1] == '\n') && !suffix.startsWith(indent)) {
            replacement = indent + replacement
            within += indent.length
        }
    }

    if (indent.isNotEmpty() && insertion.contains('\n')) {
        val adjusted = StringBuilder()
        for ((index, char) in replacement.withIndex()) {
            adjusted.append(char)
            if (char == '\n') {
                val next = index + 1
                val alreadyIndented = if (next + indent.length <= replacement.length) replacement.startsWith(indent, next)
                    else (replacement.substring(next) + suffix).startsWith(indent)
                if (!alreadyIndented) adjusted.append(indent)
            }
        }
        replacement = adjusted.toString()
        within = replacement.length
    }
    return EditorInputEdit(replacement, offset + within)
}

/** On focus at a paragraph start, insert this replacement at caret. An empty replacement leaves the document intact. */
internal fun ensureChapterIndent(
    text: String, caret: Int, settings: EditorPreferences, composing: Boolean = false
): EditorInputEdit {
    require(caret in 0..text.length)
    val indent = "　".repeat(settings.indent.coerceIn(0, 4))
    if (composing || indent.isEmpty() || caret > 0 && text[caret - 1] != '\n' || text.startsWith(indent, caret)) {
        return EditorInputEdit("", caret)
    }
    return EditorInputEdit(indent, caret + indent.length)
}

private fun isEditorCjk(char: Char): Boolean = char.code in 0x3400..0x4DBF || char.code in 0x4E00..0x9FFF ||
    char.code in 0x3040..0x30FF || char.code in 0xAC00..0xD7AF

private val editorPairs = mapOf('“' to '”', '‘' to '’', '（' to '）', '《' to '》', '【' to '】', '「' to '」',
    '(' to ')', '[' to ']', '"' to '"')
