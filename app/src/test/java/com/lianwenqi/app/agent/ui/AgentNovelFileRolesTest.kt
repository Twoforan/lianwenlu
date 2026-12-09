package com.lianwenqi.app.agent.ui

import com.lianwenqi.app.data.ChatAttachment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentNovelFileRolesTest {
    private val novel = ChatAttachment("file", "小说.txt", "novel-path")
    private val rules = ChatAttachment("file", "规则.txt", "rules-path")
    private val image = ChatAttachment("image", "图片.jpg", "image-path")

    private fun offer(input: String = "拆书") = AgentNovelExtractionOffer(
        charCount = 110_000,
        inputSnapshot = input,
        attachments = listOf(novel, rules, image),
        sessionId = 7,
        fileCharCounts = mapOf(novel.path to 100_000L, rules.path to 10_000L)
    )

    @Test
    fun filesDefaultToNovelAndOnlyExplicitKnownTextFilesCanBecomeRules() {
        val original = offer()
        assertTrue(original.ruleFilePaths.isEmpty())
        assertTrue(original.hasNovelSource())

        val selected = original.withRuleFiles(setOf(rules.path, image.path, "unknown-path"))
        assertEquals(setOf(rules.path), selected.ruleFilePaths)
        assertEquals(100_000L, selected.charCount)
        assertEquals(original.inputSnapshot, selected.inputSnapshot)
        assertEquals(original.attachments, selected.attachments)
        assertTrue("Selection does not mutate the confirmed snapshot", original.ruleFilePaths.isEmpty())
    }

    @Test
    fun togglingRolesDoesNotAccumulateCountErrors() {
        val original = offer()
        val selected = original.withRuleFiles(setOf(rules.path))
        assertEquals(selected, selected.withRuleFiles(setOf(rules.path)))
        assertEquals(original, selected.withRuleFiles(emptySet()))
        assertEquals(0L, selected.withRuleFiles(setOf(novel.path, rules.path)).charCount)
    }

    @Test
    fun allRuleFilesCannotSubstituteForNovelSourceOrShortRequest() {
        val selected = offer().withRuleFiles(setOf(novel.path, rules.path))
        assertFalse(selected.hasNovelSource())
        assertFalse(selected.copy(inputSnapshot = "文".repeat(AgentChatViewModel.MAX_AGENT_TASK_GOAL_CHARS)).hasNovelSource())
        assertTrue(selected.copy(inputSnapshot = "文".repeat(AgentChatViewModel.MAX_AGENT_TASK_GOAL_CHARS + 1)).hasNovelSource())
        assertFalse(selected.copy(inputSnapshot = " ".repeat(AgentChatViewModel.MAX_AGENT_TASK_GOAL_CHARS + 1)).hasNovelSource())
    }
}
