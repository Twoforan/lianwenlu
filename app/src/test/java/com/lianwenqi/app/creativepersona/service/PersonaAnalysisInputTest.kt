package com.lianwenqi.app.creativepersona.service

import org.junit.Assert.*
import org.junit.Test

class PersonaAnalysisInputTest {
    private fun scene(text: String) = PersonaFixtures.scenes.first().copy(startOffset = 0, endOffset = text.length)

    @Test fun `auto preview omits whole marked paragraph with immutable source offsets`() {
        val source = "前一段安全选择。\n【需抽象】SYNTHETIC_SECRET\n后一段安全后果。😀"
        val preview = PersonaAnalysisInputs.preview(scene(source), source, PersonaAnalysisInputSettings())
        assertFalse(preview.waitingForSummary)
        assertEquals(1, preview.omittedParagraphs)
        assertFalse(preview.text.contains("SYNTHETIC_SECRET"))
        assertTrue(preview.text.contains("前一段安全选择")); assertTrue(preview.text.contains("后一段安全后果"))
        val omitted = preview.spans.single { it.omitted }
        assertEquals("【需抽象】SYNTHETIC_SECRET", source.substring(omitted.startOffset, omitted.endOffset))
        assertTrue(source.contains("SYNTHETIC_SECRET"))
    }

    @Test fun `auto fully omitted source can use a safe user supplement alone`() {
        val source = "【需抽象】SYNTHETIC_SECRET"
        val settings = PersonaAnalysisInputSettings(supplements = mapOf(1L to "甲隐瞒承诺，乙发现后不再信任。"))
        val preview = PersonaAnalysisInputs.preview(scene(source), source, settings)
        assertFalse(preview.waitingForSummary)
        assertTrue(preview.text.contains("甲隐瞒承诺")); assertFalse(preview.text.contains("SYNTHETIC_SECRET"))
        assertEquals(1, preview.omittedParagraphs)
    }

    @Test fun `confirmed mode never substitutes source or supplement for an approved scene summary`() {
        val source = "RAW_NOT_ALLOWED"
        val onlySupplement = PersonaAnalysisInputSettings(mode = PersonaAnalysisInputMode.CONFIRMED_SUMMARY,
            supplements = mapOf(1L to "尚未确认的补充"))
        val waiting = PersonaAnalysisInputs.preview(scene(source), source, onlySupplement)
        assertTrue(waiting.waitingForSummary); assertEquals("", waiting.text)
        val approved = PersonaAnalysisInputs.preview(scene(source), "", onlySupplement.copy(confirmedSummaries = mapOf(1L to "已确认的安全关系概要。")))
        assertFalse(approved.waitingForSummary); assertTrue(approved.text.contains("已确认的安全关系概要"))
        assertFalse(approved.text.contains("RAW_NOT_ALLOWED")); assertTrue(approved.spans.isEmpty())
    }

    @Test fun `confirmed summary and supplement both pass the paragraph gate`() {
        val settings = PersonaAnalysisInputSettings(mode = PersonaAnalysisInputMode.CONFIRMED_SUMMARY,
            confirmedSummaries = mapOf(1L to "已确认的安全概要。\n【需抽象】BAD_SUMMARY"),
            supplements = mapOf(1L to "【需抽象】BAD_SUPPLEMENT\n安全补充。"))
        val preview = PersonaAnalysisInputs.preview(scene("source"), "", settings)
        assertEquals(2, preview.omittedParagraphs)
        assertFalse(preview.text.contains("BAD_")); assertTrue(preview.text.contains("安全补充"))
    }

    @Test fun `input identity changes only with this scene mode source or supplement`() {
        val text = "安全概要。"
        val scene = scene(text)
        val settings = PersonaAnalysisInputSettings()
        val initial = PersonaAnalysisInputs.preview(scene, text, settings).inputHash
        assertEquals(initial, PersonaAnalysisInputs.preview(scene, text, settings.copy(supplements = mapOf(2L to "另一场景"))).inputHash)
        assertNotEquals(initial, PersonaAnalysisInputs.preview(scene, text, settings.copy(supplements = mapOf(1L to "本场景新信息"))).inputHash)
        assertNotEquals(initial, PersonaAnalysisInputs.preview(scene, "不同材料。", settings).inputHash)
        assertNotEquals(initial, PersonaAnalysisInputs.preview(scene, "", settings.copy(mode = PersonaAnalysisInputMode.CONFIRMED_SUMMARY,
            confirmedSummaries = mapOf(1L to text))).inputHash)
        assertEquals(settings, PersonaAnalysisInputs.decode(PersonaAnalysisInputs.encode(settings)))
    }

    @Test fun `corrupt stored approval never silently falls back to original text`() {
        assertTrue(runCatching { PersonaAnalysisInputs.decode("{broken approval") }.isFailure)
    }
}
