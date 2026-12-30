package com.lianwenqi.app.creativepersona.service

import com.lianwenqi.app.ai.AiResult
import com.lianwenqi.app.ai.ChatTurn
import com.lianwenqi.app.ai.ModelEndpoint
import com.lianwenqi.app.data.entity.ChatRole
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PersonaTrialServiceTest {
    @Test fun `comparison freezes one preset and sampling snapshot and ignores model bindings`() = runBlocking {
        var loads = 0
        val captured = mutableListOf<Pair<ModelEndpoint, List<ChatTurn>>>()
        var configured = PersonaFixtures.endpoint.copy(systemPrompt = "共同基础预设", temperature = .7f, maxTokens = 1234)
        val service = PersonaTrialService(load = { loads++; configured }, invoke = { endpoint, turns, _ ->
            captured += endpoint to turns
            AiResult.ok("合成试演回复")
        })
        val snapshot = service.prepare(1)
        configured = configured.copy(systemPrompt = "后来修改的配置", temperature = .1f)
        val context = listOf(ChatTurn(ChatRole.USER, "不许爱情与背叛，写师徒关系"))
        service.respond(snapshot, null, context)
        service.respond(snapshot, "本次临时人格乙", context)
        assertEquals(1, loads)
        assertEquals(context, captured[0].second)
        assertEquals(captured[0].second, captured[1].second)
        assertEquals("共同基础预设", captured[0].first.systemPrompt)
        assertTrue(captured[1].first.systemPrompt.startsWith("共同基础预设"))
        assertTrue(captured[1].first.systemPrompt.contains("本次临时人格乙"))
        assertFalse(captured[0].first.systemPrompt.contains("本次临时人格乙"))
        assertEquals(.7f, captured[0].first.temperature)
        assertEquals(captured[0].first.temperature, captured[1].first.temperature)
        assertEquals(captured[0].first.maxTokens, captured[1].first.maxTokens)
        assertFalse(captured[1].first.requestWebSearch)
    }

    @Test fun `oversize trial reports actionable error without sending a trimmed persona`() = runBlocking {
        var sent = false
        val service = PersonaTrialService(load = { PersonaFixtures.endpoint.copy(contextWindow = 128) },
            invoke = { _, _, _ -> sent = true; AiResult.ok("不该发送") })
        val error = runCatching { service.respond(1, "人格".repeat(2000), listOf(ChatTurn(ChatRole.USER, "问题"))) }.exceptionOrNull()
        assertNotNull(error)
        assertTrue(error!!.message.orEmpty().contains("缩短人格"))
        assertFalse(sent)
    }
}
