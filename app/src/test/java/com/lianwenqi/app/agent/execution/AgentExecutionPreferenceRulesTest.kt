package com.lianwenqi.app.agent.execution

import com.lianwenqi.app.agent.context.AgentContextCompressor
import com.lianwenqi.app.agent.planning.AgentModelClient
import com.lianwenqi.app.agent.rules.AgentPreferenceRule
import com.lianwenqi.app.agent.rules.AgentPreferenceRuleLoadException
import com.lianwenqi.app.ai.ChatTurn
import com.lianwenqi.app.data.entity.ChatRole
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** 验证引擎在每次实际请求及重试前使用的系统提示刷新入口。 */
class AgentExecutionPreferenceRulesTest {
    @Test
    fun 计划执行和自动模式每轮重读规则且不累积旧规则() = runBlocking {
        for (autoMode in listOf(false, true)) {
            var current = listOf(rule("第一轮偏好"))
            var loads = 0
            val provider: suspend () -> List<AgentPreferenceRule> = { loads++; current }
            val turns = mutableListOf(
                ChatTurn(ChatRole.SYSTEM, "初始系统"),
                ChatTurn(ChatRole.USER, "本轮明确指令和普通资料")
            )
            val user = turns.last()
            AgentExecutionPrompt.refreshSystemPrompt(turns, autoMode, provider)
            assertTrue(turns.first().content.contains("第一轮偏好"))
            assertTrue(turns.first().content.contains("不能跳过受控写入、预览和用户确认"))
            current = listOf(rule("第一轮偏好", false), rule("重试最新偏好"))
            AgentExecutionPrompt.refreshSystemPrompt(turns, autoMode, provider)
            assertFalse(turns.first().content.contains("第一轮偏好"))
            assertTrue(turns.first().content.contains("重试最新偏好"))
            assertSame(user, turns.last())
            current = emptyList()
            AgentExecutionPrompt.refreshSystemPrompt(turns, autoMode, provider)
            assertFalse(turns.first().content.contains("重试最新偏好"))
            assertTrue(turns.first().content.lineSequence().any { it == "[]" })
            assertEquals(1, turns.count { it.role == ChatRole.SYSTEM })
            assertEquals(3, loads)
        }
    }

    @Test
    fun 压缩不损失系统规则且恢复后能替换最新状态() = runBlocking {
        val unusedClient = AgentModelClient(endpointFor = { null }, invoke = { _, _ -> error("不应调用") })
        val compressor = AgentContextCompressor(unusedClient)
        for (autoMode in listOf(false, true)) {
            val original = mutableListOf(
                ChatTurn(ChatRole.SYSTEM, "初始系统"),
                ChatTurn(ChatRole.USER, "任务和普通资料"),
                ChatTurn(ChatRole.ASSISTANT, "工具结果")
            )
            AgentExecutionPrompt.refreshSystemPrompt(original, autoMode) { listOf(rule("压缩前偏好")) }
            val turns = compressor.rebuildTurns(
                original, "摘要无需包含偏好", 4096, preserveFirstUser = !autoMode
            ).toMutableList()
            assertEquals(original.first(), turns.first())
            assertTrue(turns.first().content.contains("压缩前偏好"))
            AgentExecutionPrompt.refreshSystemPrompt(turns, autoMode) { listOf(rule("继续最新偏好")) }
            assertFalse(turns.first().content.contains("压缩前偏好"))
            assertTrue(turns.first().content.contains("继续最新偏好"))
            assertTrue(turns.any { it.content.contains("摘要无需包含偏好") })
        }
    }

    @Test
    fun 读取失败阻断请求准备且取消原样传播() = runBlocking {
        val turns = mutableListOf(ChatTurn(ChatRole.SYSTEM, "系统"))
        var requestCalled = false
        try {
            AgentExecutionPrompt.refreshSystemPrompt(turns, false) { error("规则仓库不可用") }
            requestCalled = true
            fail("不应继续请求")
        } catch (e: AgentPreferenceRuleLoadException) {
            assertTrue(e.message.orEmpty().contains("偏好规则加载失败"))
        }
        assertFalse(requestCalled)
        val cancellation = CancellationException("停止")
        try {
            AgentExecutionPrompt.refreshSystemPrompt(turns, false) { throw cancellation }
            fail("取消必须传播")
        } catch (e: CancellationException) {
            assertSame(cancellation, e)
        }
    }

    private fun rule(content: String, enabled: Boolean = true) =
        AgentPreferenceRule(1L, content, enabled, 1L, 1L)
}
