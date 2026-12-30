package com.lianwenqi.app.creativepersona.ui

import com.lianwenqi.app.creativepersona.data.CreativePersonaAnalysis
import com.lianwenqi.app.creativepersona.data.CreativePersonaDetails
import com.lianwenqi.app.creativepersona.service.CreativePersonaWritingPersona
import com.lianwenqi.app.creativepersona.service.PersonaWritingPersona
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CreativePersonaPresentationTest {
    @Test
    fun fourTabsLeadWithOverviewAndSeparatePortrait() {
        assertEquals(listOf("总览", "画像", "深层心理", "六价值"), PersonaTab.entries.map { it.title })
        assertEquals(listOf("Overview", "Portrait", "Psychology", "Values"), PersonaTab.entries.map { it.name })
    }

    @Test
    fun freeWritingBodyIsNotReformattedOrCombinedWithAnalysisMetadata() {
        val body = "你在创作中重视人物的选择。\n\n不同人物可以给出不同答案😀。"
        val report = writingReport(body)
        val presentation = personaWritingPresentation(CreativePersonaDetails(analysis = report))
        assertEquals(body, presentation.text)
        assertTrue(presentation.hasText)
        assertFalse(presentation.edited)
        listOf("旧分析总结", "内部素材", "置信度", "writing_persona").forEach {
            assertFalse(presentation.text.contains(it))
        }
    }

    @Test
    fun manualTextWinsAndAiOriginalRemainsReadable() {
        val original = "自由正文\n\n没有固定标题。"
        val edited = "人工版本\n\n  保留排版😀\n结尾。"
        val report = writingReport(original, edited)
        val presentation = personaWritingPresentation(CreativePersonaDetails(analysis = report))
        assertEquals(edited, presentation.text)
        assertTrue(presentation.edited)
        assertEquals(original, requireNotNull(CreativePersonaWritingPersona.read(report.rawResultJson)).text)
    }

    @Test
    fun missingOrMalformedWritingDoesNotExposeOldAnalysisAsPersonaBody() {
        assertFalse(personaWritingPresentation(CreativePersonaDetails()).hasText)
        val report = writingReport("正文")
        listOf("", "{}", "不是JSON", "{\"writing_persona\":null}").forEach { raw ->
            val presentation = personaWritingPresentation(CreativePersonaDetails(analysis = report.copy(rawResultJson = raw)))
            assertEquals("", presentation.text)
            assertFalse(presentation.hasText)
        }
    }

    @Test
    fun composingTaskPrefixDistinguishesStandaloneRetryFromFullWork() {
        assertTrue(personaIsRunning("COMPOSING_PERSONA"))
        assertFalse(personaIsRunning("PAUSED"))
        assertTrue(personaIsWritingTask("创作人格提炼：已暂停"))
        assertTrue(personaIsWritingTask("创作人格提炼：失败"))
        assertFalse(personaIsWritingTask("生成创作人格"))
        assertFalse(personaIsWritingTask("场景素材整理"))
        assertEquals(3, personaProgressStep("COMPOSING_PERSONA", "生成创作人格", false))
        assertEquals(3, personaProgressStep("PAUSED", "创作人格提炼：已暂停", false))
        assertEquals(3, personaProgressStep("COMPLETED", "", false))
        assertEquals(4, personaProgressStep("COMPLETED", "", true))
        assertEquals(2, personaProgressStep("VERIFYING", "", false))
    }

    @Test
    fun chapterOffsetsStayRelativeToPersistedSourceAndRejectInvalidRange() {
        val chapter = "开头。人物作出选择。结束。"
        val phrase = "人物作出选择"
        val start = chapter.indexOf(phrase)
        val location = PersonaSourceLocation("章节", "第二章", chapter, 1200, 1200 + start, 1200 + start + phrase.length)
        val window = personaSourceWindow(location, false)
        assertEquals(phrase, window.text.substring(window.highlightStart, window.highlightEnd))
        assertEquals(location.startOffset, window.startOffset + window.highlightStart)
        assertEquals(location.endOffset, window.startOffset + window.highlightEnd)
        assertTrue(runCatching { personaSourceWindow(location.copy(startOffset = 1100), false) }.isFailure)
    }

    @Test
    fun twoMillionCharacterChapterIsPagedWithoutLosingLaterRanges() {
        val chapter = "甲".repeat(2_000_000)
        val location = PersonaSourceLocation("章节", "正文", chapter, 500, 500, 2_000_500)
        val first = personaSourceWindow(location, false)
        assertEquals(500, first.startOffset)
        assertEquals(6_000, first.nextPageStart)
        val second = personaSourceWindow(location, true, first.nextPageStart)
        assertEquals(first.startOffset + first.text.length, second.startOffset)
        assertTrue(second.text.length <= 6_000)
        val last = personaSourceWindow(location, true, 1_998_000)
        assertEquals(2_000, last.text.length)
        assertEquals(null, last.nextPageStart)
    }

    @Test
    fun contextAndPageBoundariesNeverSplitEmoji() {
        val chapter = "甲".repeat(100) + "😀" + "乙".repeat(6_500)
        val location = PersonaSourceLocation("场景", "正文", chapter, 0, 501, 502)
        val context = personaSourceWindow(location, false)
        val page = personaSourceWindow(location, true, 101)
        assertEquals(100, context.startOffset)
        assertEquals("乙", context.text.substring(context.highlightStart, context.highlightEnd))
        assertEquals(100, page.startOffset)
        assertFalse(page.text.first().isLowSurrogate())
        assertFalse(page.text.last().isHighSurrogate())
    }

    @Test
    fun historicalJsonRemainsReadableAndKeepsFirstAiBackup() {
        assertEquals("", personaHistoryJsonText("[]"))
        assertEquals("", personaHistoryJsonText("null"))
        assertEquals("旧的非JSON正文", personaHistoryJsonText("旧的非JSON正文"))
        val original = JsonObject(mapOf("name" to JsonPrimitive("AI名称"), "hypothesis" to JsonPrimitive("旧假设")))
        val row = JsonObject(mapOf("name" to JsonPrimitive("人工名称"), "originalJson" to JsonPrimitive(original.toString())))
        val payload = JsonObject(mapOf("creative_persona_trait" to JsonArray(listOf(row))))
        val tables = personaHistoryTables(payload.toString())
        val text = personaHistoryRowText(tables.single().second.single())
        assertEquals("creative_persona_trait", tables.single().first)
        assertTrue(text.contains("名称：人工名称"))
        assertTrue(text.contains("AI 原始备份"))
        assertTrue(text.contains("假设：旧假设"))
        assertFalse(text.contains("originalJson"))
    }

    @Test
    fun largeHistoryPagesRetainAllTextAndUnicode() {
        val large = "甲".repeat(5_998) + "😀" + "乙".repeat(5_997) + "👩‍🚀" + "尾".repeat(2_000_000)
        val pages = (0 until personaHistoryPageCount(large)).map { personaHistoryWindow(large, it) }
        assertEquals(large, pages.joinToString(""))
        assertTrue(pages.all { it.length <= 6_000 })
        assertTrue(pages.none { it.firstOrNull()?.isLowSurrogate() == true || it.lastOrNull()?.isHighSurrogate() == true })
        assertEquals("", personaHistoryWindow("", 0))
    }

    @Test
    fun fileNameSuggestionRemovesOnlyTheLastExtension() {
        assertEquals("作品.修订版", personaFileBaseName("作品.修订版.EPUB"))
        assertEquals("未命名作品", personaFileBaseName(".txt"))
    }

    private fun writingReport(text: String, edited: String? = null): CreativePersonaAnalysis {
        val value = PersonaWritingPersona(text = text, editedText = edited, material = "内部素材")
        return CreativePersonaAnalysis(
            profileId = 1, profileSummary = "旧分析总结", dimensionsJson = "{}", motifsJson = "[]",
            contradictionsJson = "[]", emotionalTone = "", rawResultJson = CreativePersonaWritingPersona.put("{}", value)
        )
    }
}
