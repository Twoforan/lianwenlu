package com.lianwenqi.app.creativepersona.text

import android.content.Context
import android.net.Uri
import com.lianwenqi.app.data.style.StyleExtractResult
import com.lianwenqi.app.data.style.StyleTextExtractor

/**
 * Uses the existing BOM/UTF-8/GB18030 TXT decoding, EPUB spine and DOCX paragraph extraction.
 * The success text is handed directly to createProfile; source files are never extracted again.
 */
class CreativePersonaTextImporter(context: Context) {
    private val extractor = StyleTextExtractor(context, strict = true)

    fun displayName(uri: Uri): String = extractor.displayName(uri)
    fun cleanStaleTemp() = extractor.cleanStaleTemp()

    suspend fun extract(uri: Uri, fileName: String? = null): StyleExtractResult =
        extractor.extract(uri, fileName)
}
