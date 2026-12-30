package com.lianwenqi.app.data

import com.lianwenqi.app.data.entity.StyleProfile
import com.lianwenqi.app.data.style.StyleAnalysisCodec
import com.lianwenqi.app.data.style.StyleAnalysisParseResult

/** Shared selection rules for the ZIP writer, recovery and both pages. */
object BackupStyleSelection {
    /** Only saved, usable analysis results appear in the independent export list. */
    fun isAnalyzed(profile: StyleProfile): Boolean =
        profile.name.isNotBlank() &&
            StyleAnalysisCodec.parse(profile.analysisJson) is StyleAnalysisParseResult.Success

    fun availableSections(payload: BackupPayload): Set<String> = buildSet {
        val declared = payload.sections.filter { it in BackupSections.all }.toSet()
        addAll(declared)
        if (declared.isEmpty()) {
            if (payload.books.isNotEmpty()) add(BackupSections.BOOKS)
            if (payload.prompts.isNotEmpty()) add(BackupSections.PROMPTS)
            if (payload.settings.isNotEmpty()) add(BackupSections.SETTINGS)
        }
        // Older ZIPs kept profiles inside the books section. They can now be picked separately.
        if (payload.styleProfiles.isNotEmpty()) add(BackupSections.STYLES)
    }

    /** Use manifest indexes rather than ids: legacy profiles may have id = 0. */
    fun requiredForBooks(
        payload: BackupPayload,
        sections: Set<String>,
        bookTitles: Set<String>?
    ): Set<Int> {
        if (BackupSections.BOOKS !in sections) return emptySet()
        val ids = payload.books.filter { bookTitles == null || it.title.trim() in bookTitles }
            .map { it.styleId }.filter { it > 0L }.toSet()
        return payload.styleProfiles.indices.filter { payload.styleProfiles[it].id in ids }.toSet()
    }

    fun restoreIndexes(
        payload: BackupPayload,
        sections: Set<String>,
        bookTitles: Set<String>?,
        selectedIndexes: Set<Int>?
    ): Set<Int> {
        val required = requiredForBooks(payload, sections, bookTitles)
        val independent = if (BackupSections.STYLES in sections) {
            selectedIndexes ?: payload.styleProfiles.indices.toSet()
        } else if (selectedIndexes == null && BackupSections.BOOKS in sections &&
            (bookTitles == null || payload.books.isEmpty() || payload.books.all { it.title.trim() in bookTitles })) {
            // Preserve the old repository API's full-book restore, including unbound profiles.
            payload.styleProfiles.indices.toSet()
        } else emptySet()
        return (required + independent).filter { it in payload.styleProfiles.indices }.toSet()
    }
}
