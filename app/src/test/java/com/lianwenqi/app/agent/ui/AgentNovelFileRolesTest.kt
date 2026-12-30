package com.lianwenqi.app.agent.ui

import com.lianwenqi.app.data.ChatAttachment
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Imported text files are always novel sources; their names cannot promote them to rules. */
class AgentNovelFileRolesTest {
    @Test
    fun allTextFilesAreNovelSourcesIncludingNamesContainingRules() {
        for (name in listOf("小说.txt", "规则.txt", "人设规则与世界观.txt")) {
            val offer = AgentNovelExtractionOffer(110_000, "拆书", listOf(ChatAttachment("file", name, "source-path")), 7)
            assertTrue(offer.hasNovelSource())
        }
    }

    @Test
    fun imagesLinksAndShortTaskTextDoNotSubstituteForNovelSource() {
        val offer = AgentNovelExtractionOffer(0, "拆书", listOf(
            ChatAttachment("image", "图片.jpg", "image-path"),
            ChatAttachment("link", "链接", "https://example.invalid")
        ), 7)
        assertFalse(offer.hasNovelSource())
        assertFalse(offer.copy(attachments = listOf(ChatAttachment("file", "失效原文.txt", ""))).hasNovelSource())
    }

    @Test
    fun pastedLongNovelRemainsAValidSourceWithoutAnAttachment() {
        val offer = AgentNovelExtractionOffer(0, "文".repeat(AgentChatViewModel.MAX_AGENT_TASK_GOAL_CHARS), emptyList(), 7)
        assertFalse(offer.hasNovelSource())
        assertTrue(offer.copy(inputSnapshot = offer.inputSnapshot + "文").hasNovelSource())
        assertFalse(offer.copy(inputSnapshot = " ".repeat(AgentChatViewModel.MAX_AGENT_TASK_GOAL_CHARS + 1)).hasNovelSource())
    }
}
