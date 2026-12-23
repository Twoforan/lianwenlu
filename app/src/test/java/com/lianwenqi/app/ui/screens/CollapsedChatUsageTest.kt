package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.data.entity.ChatMessage
import com.lianwenqi.app.data.entity.ChatRole
import org.junit.Assert.assertEquals
import org.junit.Test

class CollapsedChatUsageTest {
    private val reply = ChatMessage(sessionId = 1, role = ChatRole.ASSISTANT, content = "回答")

    @Test
    fun legacyReplyHasNoUsageRow() {
        assertEquals(emptyList<String>(), reply.collapsedUsageLabels())
    }

    @Test
    fun distinguishesHitsMissesAndMissingCacheData() {
        val message = reply.copy(promptTokens = 32000, completionTokens = 1800)
        assertEquals(
            listOf("输入 32000", "输出 1800", "缓存读取 24000", "命中率 75%"),
            message.copy(cachedTokens = 24000).collapsedUsageLabels()
        )
        assertEquals(listOf("缓存读取 0", "命中率 0%"), message.collapsedUsageLabels().takeLast(2))
        assertEquals(
            listOf("缓存读取 未知", "命中率 未知"),
            message.copy(cachedTokens = ChatMessage.CACHE_TOKENS_UNKNOWN).collapsedUsageLabels().takeLast(2)
        )
    }

    @Test
    fun preservesReportedCacheCountWithoutInventingAPercentage() {
        val message = reply.copy(promptTokens = ChatMessage.PROMPT_TOKENS_UNKNOWN, cachedTokens = 800)
        assertEquals(
            listOf("输入 未知", "输出 0", "缓存读取 800", "命中率 无法计算"),
            message.collapsedUsageLabels()
        )
        assertEquals("命中率 无法计算", message.copy(promptTokens = 0).collapsedUsageLabels().last())
        assertEquals("命中率 数据异常", message.copy(promptTokens = 200).collapsedUsageLabels().last())
    }
}
