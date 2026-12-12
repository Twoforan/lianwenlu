package com.lianwenqi.app.creativepersona.prompt

import com.lianwenqi.app.creativepersona.service.CreativePersonaWritingPersona
import com.lianwenqi.app.creativepersona.service.PersonaWritingPersona
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CreativePersonaModelPromptTest {
    @Test fun originalPresetAndCurrentEditedPersonaAreBothIncludedInOrder() {
        val raw = CreativePersonaWritingPersona.put("{}", PersonaWritingPersona(
            text = "原始人格正文", editedText = "以人物行动呈现选择，保留叙事留白。", material = "内部提炼材料"
        ))
        val profile = CreativePersonaModelPrompt.profile(7, "叙事人格", raw)
        val prompt = CreativePersonaModelPrompt.append("你是一位小说创作助手。", profile)
        assertTrue(prompt.startsWith("你是一位小说创作助手。\n\n"))
        assertTrue(prompt.contains("【你将扮演的人格档案】\n档案名称：叙事人格"))
        assertTrue(prompt.contains("以人物行动呈现选择，保留叙事留白。"))
        assertFalse(prompt.contains("原始人格正文"))
        assertFalse(prompt.contains("内部提炼材料"))
        assertFalse(prompt.contains("writing_persona"))
    }

    @Test fun aPersonaCanBeUsedWithoutPresetAndItsOriginalTextIsPreserved() {
        val text = "以行动表现人物。\n\n保留行间空白。\n"
        val profile = CreativePersonaModelPrompt.profile(7, "人格", CreativePersonaWritingPersona.put(
            "{}", PersonaWritingPersona(text = text)
        ))
        val prompt = CreativePersonaModelPrompt.append("", profile)
        assertTrue(prompt.startsWith("【你将扮演的人格档案】"))
        assertTrue(prompt.contains(text))
        assertEquals(text, profile.text)
    }

    @Test fun missingUnfinishedAndLegacyReportsNeverInjectReportJsonAsPersona() {
        val preset = "  保留原预设格式\n"
        assertEquals(preset, CreativePersonaModelPrompt.append(preset, null))
        listOf(null, "", "{}", "not json", """{"profile_summary":"旧分析内容"}""").forEach { raw ->
            val profile = CreativePersonaModelPrompt.profile(1, "未完成档案", raw)
            assertFalse(profile.available)
            assertEquals(preset, CreativePersonaModelPrompt.append(preset, profile))
        }
    }

    @Test fun switchingProfilesReplacesThePersonaWithoutChangingThePreset() {
        val first = CreativePersonaPromptProfile(1, "甲", "第一人格")
        val second = CreativePersonaPromptProfile(2, "乙", "第二人格")
        val prompt = CreativePersonaModelPrompt.append("预设", second)
        assertTrue(prompt.startsWith("预设\n\n"))
        assertTrue(prompt.contains(second.text))
        assertFalse(prompt.contains(first.text))
        assertEquals("预设", CreativePersonaModelPrompt.append("预设", null))
    }
}
