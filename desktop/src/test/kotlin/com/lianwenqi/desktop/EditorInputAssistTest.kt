package com.lianwenqi.desktop

import org.junit.Assert.*
import org.junit.Test

class EditorInputAssistTest {
    private val plain = EditorPreferences(indent = 0)

    @Test fun colonQuotesOnlyForFullWidthOrCjkHalfWidthColonAndNeverDuplicateNextQuote() {
        assertEquals(EditorInputEdit("：“”", 4), assistChapterInput("他说", 2, 0, ":", plain))
        assertEquals(EditorInputEdit("：“”", 3), assistChapterInput("甲", 1, 0, "：", plain))
        for (text in listOf("http", "12", "English")) {
            assertEquals(EditorInputEdit(":", text.length + 1), assistChapterInput(text, text.length, 0, ":", plain))
        }
        for (quote in listOf('“', '”', '"', '「')) {
            assertEquals(EditorInputEdit("：", 2), assistChapterInput("甲$quote", 1, 0, "：", plain))
        }
        assertEquals(EditorInputEdit("：", 2), assistChapterInput("甲", 1, 0, "：", plain.copy(colonFollowQuote = false)))
    }

    @Test fun firstCharacterNewlineAndPastedParagraphsReceiveIndentWithoutDuplicatingIt() {
        val settings = EditorPreferences()
        assertEquals(EditorInputEdit("　　甲", 3), assistChapterInput("", 0, 0, "甲", settings))
        assertEquals(EditorInputEdit("甲", 1), assistChapterInput("　　原文", 0, 0, "甲", settings))
        assertEquals(EditorInputEdit("\n　　", 4), assistChapterInput("甲", 1, 0, "\n", settings))
        assertEquals(EditorInputEdit("\n", 2), assistChapterInput("甲　　乙", 1, 0, "\n", settings))
        assertEquals(EditorInputEdit("甲\n　　乙\n　　丙", 9), assistChapterInput("", 0, 0, "甲\n乙\n　　丙", settings))
        assertEquals(EditorInputEdit("\n", 2), assistChapterInput("甲", 1, 0, "\n", settings.copy(indent = 0)))
    }

    @Test fun focusIndentLeavesMidParagraphAndImeCompositionUntouched() {
        val settings = EditorPreferences()
        assertEquals(EditorInputEdit("　　", 2), ensureChapterIndent("原文", 0, settings))
        assertEquals(EditorInputEdit("　　", 4), ensureChapterIndent("甲\n乙", 2, settings))
        assertEquals(EditorInputEdit("", 1), ensureChapterIndent("原文", 1, settings))
        assertEquals(EditorInputEdit("", 0), ensureChapterIndent("　　原文", 0, settings))
        assertEquals(EditorInputEdit("", 0), ensureChapterIndent("", 0, settings, composing = true))
        assertEquals(EditorInputEdit("甲", 1), assistChapterInput("", 0, 0, "甲", settings, composing = true))
        assertEquals(EditorInputEdit("：", 2), assistChapterInput("甲", 1, 0, "：", settings, composing = true))
    }

    @Test fun pairedPunctuationCaretAndExplicitReplacementsRemainPredictable() {
        assertEquals(EditorInputEdit("（）", 1), assistChapterInput("", 0, 0, "（", plain))
        assertEquals(EditorInputEdit("（", 1), assistChapterInput("）", 0, 0, "（", plain))
        assertEquals(EditorInputEdit("（", 1), assistChapterInput("", 0, 0, "（", plain.copy(autoPair = false)))
        assertEquals(EditorInputEdit("　　（）", 3), assistChapterInput("", 0, 0, "（", EditorPreferences()))
        assertEquals(EditorInputEdit("甲", 1), assistChapterInput("旧", 0, 1, "甲", EditorPreferences()))
        assertEquals(EditorInputEdit("", 0), assistChapterInput("甲", 0, 1, "", EditorPreferences()))
        assertEquals(EditorInputEdit("整段正文", 4), assistChapterInput("", 0, 0, "整段正文", EditorPreferences()))
    }
}
