package com.lianwenqi.app.ai

/**
 * Removes an exact repeated boundary when a model restarts continuation from recently emitted text.
 * Short overlaps are left untouched to avoid trimming common openings such as punctuation or a word.
 */
internal fun continuationAddition(existing: String, next: String): String {
    if (existing.isEmpty() || next.isEmpty()) return next
    val maxOverlap = minOf(existing.length, next.length, MAX_CONTINUATION_OVERLAP_CHARS)
    for (overlap in maxOverlap downTo MIN_CONTINUATION_OVERLAP_CHARS) {
        if (existing.regionMatches(existing.length - overlap, next, 0, overlap)) {
            return next.substring(overlap)
        }
    }
    return next
}

private const val MIN_CONTINUATION_OVERLAP_CHARS = 16
private const val MAX_CONTINUATION_OVERLAP_CHARS = 4096
