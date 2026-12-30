package com.lianwenqi.app.util

import java.util.Locale

/** Filename rules shared by exports; this object has no Android or filesystem dependency. */
internal object ExportFileNames {
    private const val MAX_STEM_LENGTH = 60
    private val unsafeCharacters = Regex("""[\\/:*?"<>|\s]""")

    fun safeName(name: String): String =
        truncateStem(name.replace(unsafeCharacters, "_"), MAX_STEM_LENGTH).ifBlank { "untitled" }

    private fun truncateStem(stem: String, maximumLength: Int): String {
        var end = minOf(stem.length, maximumLength)
        if (end > 0 && end < stem.length && stem[end - 1].isHighSurrogate() && stem[end].isLowSurrogate()) end--
        return stem.substring(0, end)
    }

    /**
     * Return one JSON filename per input tag, preserving order. Callers sort groups first
     * so allocation stays stable even if the order of the source outline items changes.
     * Reserve natural names before adding suffixes: a collision must not steal a later
     * tag's existing `_2` name. Compare complete filenames without case for extraction
     * onto case-insensitive filesystems, and leave room for suffixes before truncating.
     */
    fun outlineTagJsonNames(tags: List<String>): List<String> {
        val stems = tags.map { safeName(it.trim().ifBlank { "未分类" }) }
        val reserved = stems.mapTo(HashSet()) { "$it.json".lowercase(Locale.ROOT) }
        val used = HashSet<String>()
        return stems.map { stem ->
            val natural = "$stem.json"
            if (used.add(natural.lowercase(Locale.ROOT))) {
                natural
            } else {
                var serial = 2
                var candidate: String
                do {
                    val suffix = "_${serial++}"
                    candidate = "${truncateStem(stem, MAX_STEM_LENGTH - suffix.length)}$suffix.json"
                    val key = candidate.lowercase(Locale.ROOT)
                } while (key in reserved || !used.add(key))
                candidate
            }
        }
    }
}
