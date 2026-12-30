package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.data.entity.Prompt
import com.lianwenqi.app.data.entity.PromptType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatQuickPromptsTest {
    private val prompt = Prompt(id = 42L, title = "继续", content = "请接着写。")

    @Test
    fun pinResolvesCurrentContentsByIdNotListPositionOrTitle() {
        val edited = prompt.copy(title = "续写", content = "从下一段开始。")
        val items = listOf(prompt.copy(id = 7L), edited)
        assertEquals(edited, ChatQuickPrompts(items, prompt.id).pinned)
    }

    @Test
    fun noAutomaticSendForMissingBlankOrModelPrompt() {
        assertNull(ChatQuickPrompts(listOf(prompt)).pinned)
        assertNull(ChatQuickPrompts(listOf(prompt), 99L).pinned)
        assertNull(ChatQuickPrompts(listOf(prompt.copy(content = "  \n")), prompt.id).pinned)
        assertNull(ChatQuickPrompts(listOf(prompt.copy(type = PromptType.MODEL)), prompt.id).pinned)
    }
}
