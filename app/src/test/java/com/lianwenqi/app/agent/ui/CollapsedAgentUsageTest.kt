package com.lianwenqi.app.agent.ui

import com.lianwenqi.app.agent.data.entity.AgentMessage
import com.lianwenqi.app.agent.data.entity.AgentMessageKind
import com.lianwenqi.app.agent.data.entity.AgentMessageRole
import org.junit.Assert.assertEquals
import org.junit.Test

class CollapsedAgentUsageTest {
    private val reply = AgentMessage(
        sessionId = 1, sequence = 1, role = AgentMessageRole.ASSISTANT,
        kind = AgentMessageKind.FINAL_ANSWER, content = "回答"
    )

    @Test
    fun defaultAgentSentinelsAndEmptyUsageDoNotProduceARow() {
        assertEquals(emptyList<String>(), reply.collapsedUsageLabels())
        assertEquals(emptyList<String>(), reply.copy(promptTokens = 0, cachedTokens = 0).collapsedUsageLabels())
    }

    @Test
    fun showsAvailableCountsWithoutTreatingMissingFieldsAsZero() {
        val partial = reply.copy(completionTokens = 200)
        assertEquals(
            listOf("输入 未知", "输出 200", "缓存读取 未知", "命中率 未知"),
            partial.collapsedUsageLabels()
        )
        val measured = partial.copy(promptTokens = 1000, cachedTokens = 690)
        assertEquals(
            listOf("输入 1000", "输出 200", "缓存读取 690", "命中率 69%"),
            measured.collapsedUsageLabels()
        )
        assertEquals("命中率 0%", measured.copy(cachedTokens = 0).collapsedUsageLabels().last())
    }
}
