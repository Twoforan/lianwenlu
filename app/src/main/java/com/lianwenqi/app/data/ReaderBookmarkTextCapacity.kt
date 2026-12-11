package com.lianwenqi.app.data

/** Keep bookmark rows well below Android's CursorWindow limit without clipping user text. */
internal object ReaderBookmarkTextCapacity {
    const val MAX_UTF8_BYTES = 256 * 1024
    private const val TOO_LONG = "书签备注与内容过长，合计不能超过 256 KiB，请缩短后重试"

    fun requireFits(note: String, content: String) {
        // UTF-8 needs at least one byte per UTF-16 code unit, including replacement of malformed
        // surrogates. Reject huge pasted text before allocating any encoded byte arrays.
        require(note.length.toLong() + content.length.toLong() <= MAX_UTF8_BYTES.toLong()) { TOO_LONG }
        val totalBytes = note.toByteArray(Charsets.UTF_8).size.toLong() +
            content.toByteArray(Charsets.UTF_8).size.toLong()
        require(totalBytes <= MAX_UTF8_BYTES.toLong()) { TOO_LONG }
    }
}
