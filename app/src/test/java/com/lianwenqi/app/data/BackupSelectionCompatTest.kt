package com.lianwenqi.app.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupSelectionCompatTest {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun legacyPayloadWithoutBookContentSelectionMeansFullBookBackup() {
        val raw = """{"app":"lianwenlu","format":1,"exportedAt":1,"books":[{"title":"旧书","chapters":[{"title":"第一章","summary":"梗概","content":"正文"}]}]}"""

        val payload = json.decodeFromString<BackupPayload>(raw)

        assertNull(payload.bookContentSections)
        assertEquals("旧书", payload.books.single().title)
        assertEquals("梗概", payload.books.single().chapters.single().summary)
        assertEquals("正文", payload.books.single().chapters.single().content)
        assertNull(payload.books.single().coverImageEntry)
        assertNull(payload.books.single().coverGlyph)
    }

    @Test
    fun newPayloadPreservesCoverConfigurationAndSelectedBookContentTypes() {
        val payload = BackupPayload(
            format = 2,
            bookContentSections = listOf(
                BackupBookContentSections.OUTLINES,
                BackupBookContentSections.CHAPTER_CONTENT
            ),
            books = listOf(
                BackupBook(
                    title = "测试书",
                    coverColor = 0xFF6658E8.toInt(),
                    coverGlyph = "☾",
                    coverEnglish = "TEST",
                    coverTitleMode = 1,
                    chapters = listOf(BackupChapter("第一章", content = "正文"))
                )
            ),
            coverAssetPaths = mapOf("covers/cover_0.img" to "temporary-file")
        )

        val encoded = json.encodeToString(BackupPayload.serializer(), payload)
        val decoded = json.decodeFromString<BackupPayload>(encoded)

        assertEquals(2, decoded.format)
        assertEquals(payload.bookContentSections, decoded.bookContentSections)
        assertEquals(0xFF6658E8.toInt(), decoded.books.single().coverColor)
        assertEquals("☾", decoded.books.single().coverGlyph)
        assertEquals("TEST", decoded.books.single().coverEnglish)
        assertEquals(1, decoded.books.single().coverTitleMode)
        assertFalse(encoded.contains("coverAssetPaths"))
        assertTrue(decoded.coverAssetPaths.isEmpty())
    }

    @Test
    fun standaloneChoicesRequireSavedUsableAnalysis() {
        val valid = com.lianwenqi.app.data.entity.StyleProfile(name = "有效方案",
            analysisJson = com.lianwenqi.app.data.style.StyleAnalysisFixtures.validJson())
        assertTrue(BackupStyleSelection.isAnalyzed(valid))
        assertFalse(BackupStyleSelection.isAnalyzed(valid.copy(analysisJson = "{}")))
        assertFalse(BackupStyleSelection.isAnalyzed(valid.copy(analysisJson = "broken")))
        assertFalse(BackupStyleSelection.isAnalyzed(valid.copy(name = " ")))
    }

    @Test
    fun legacyStylesBecomeAnIndependentRecoverySection() {
        val legacy = BackupPayload(format = 1, sections = listOf(BackupSections.BOOKS),
            styleProfiles = listOf(BackupStyleProfile(name = "旧版方案")))
        assertTrue(BackupSections.STYLES in BackupStyleSelection.availableSections(legacy))
        val styleOnly = legacy.copy(sections = emptyList())
        assertEquals(setOf(BackupSections.STYLES), BackupStyleSelection.availableSections(styleOnly))
    }

    @Test
    fun explicitSelectionCanOmitUnboundStylesWhileKeepingBookDependency() {
        val payload = BackupPayload(books = listOf(BackupBook("所选书", styleId = 7), BackupBook("别的书", styleId = 9)),
            styleProfiles = listOf(BackupStyleProfile(id = 7, name = "绑定"), BackupStyleProfile(id = 9, name = "未选"),
                BackupStyleProfile(name = "独立")))
        assertEquals(setOf(0), BackupStyleSelection.restoreIndexes(payload, setOf(BackupSections.BOOKS), setOf("所选书"), emptySet()))
        assertEquals(setOf(0, 2), BackupStyleSelection.restoreIndexes(payload,
            setOf(BackupSections.BOOKS, BackupSections.STYLES), setOf("所选书"), setOf(2, 100)))
        assertEquals(setOf(2), BackupStyleSelection.restoreIndexes(payload, setOf(BackupSections.STYLES), emptySet(), setOf(2)))
    }

    @Test
    fun emptySelectionNeverActsLikeLegacyAllSelection() {
        val payload = BackupPayload(books = listOf(BackupBook("旧书")), styleProfiles = listOf(BackupStyleProfile(name = "未绑定")))
        assertEquals(setOf(0), BackupStyleSelection.restoreIndexes(payload, setOf(BackupSections.BOOKS), null, null))
        assertTrue(BackupStyleSelection.restoreIndexes(payload, setOf(BackupSections.BOOKS), setOf("旧书"), emptySet()).isEmpty())
        assertTrue(BackupStyleSelection.restoreIndexes(payload, setOf(BackupSections.STYLES), emptySet(), emptySet()).isEmpty())
    }

}
