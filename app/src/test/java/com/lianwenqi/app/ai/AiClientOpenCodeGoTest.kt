package com.lianwenqi.app.ai

import com.lianwenqi.app.data.entity.ApiType
import com.lianwenqi.app.data.entity.ChatRole
import com.lianwenqi.app.data.entity.Provider
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.single
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 拦截所有调用，不访问真实供应商。 */
class AiClientOpenCodeGoTest {
    private val base = "https://opencode.ai/inference/go/openai/v1"
    private val sessionHeader = "x-opencode-session"
    private val turns = listOf(ChatTurn(ChatRole.USER, "hello"))
    private val ok = """{"choices":[{"message":{"role":"assistant","content":"OK"},"finish_reason":"stop"}]}"""

    private fun endpoint(url: String = base, type: ApiType = ApiType.CHAT_COMPLETIONS) = ModelEndpoint(
        provider = Provider(name = "fixture", baseUrl = url, apiType = type),
        apiKey = "test-key", modelName = "test-model"
    )

    private fun client(reply: (Request) -> Pair<Int, String>): AiClient {
        val transport = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val (code, text) = reply(request)
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("fixture")
                .body(text.toResponseBody("application/json".toMediaType())).build()
        }.build()
        return AiClient(transport)
    }

    @Test fun testChatIdentifiesTheAppAndUsesAnIndependentSessionForEachProbe() = runBlocking {
        val requests = mutableListOf<Request>()
        val ai = client { request ->
            requests += request
            if (request.header(sessionHeader).isNullOrBlank()) 400 to "Request is missing x-opencode-session"
            else 200 to ok
        }
        assertEquals("OK", ai.testChat(endpoint("$base/")).content)
        assertEquals("OK", ai.testChat(endpoint("$base/chat/completions")).content)
        assertEquals(2, requests.size)
        for (request in requests) {
            assertEquals("POST", request.method)
            assertEquals("$base/chat/completions", request.url.toString())
            assertEquals("Bearer test-key", request.header("Authorization"))
            assertEquals("LianWenLu-Android", request.header("User-Agent"))
            assertFalse(request.headers(sessionHeader).single().contains("test-key"))
        }
        assertNotEquals(requests.first().header(sessionHeader), requests.last().header(sessionHeader))
    }

    @Test fun chatAndAgentSessionsSurviveNewTurnsAndStayIsolatedDuringConcurrentCalls() = runBlocking {
        val ai = client { request ->
            val session = request.headers(sessionHeader).single()
            200 to ok.replace("OK", session)
        }
        suspend fun turn(conversation: AiConversation) = withContext(conversation) {
            ai.chat(endpoint(), turns).content
        }
        val first = async { turn(AiConversation.chat(7L, 100L)) }
        val agent = async { turn(AiConversation.agent(7L, 100L)) }
        val next = flow {
            emit(ai.chat(endpoint(), listOf(ChatTurn(ChatRole.USER, "continue"))).content)
        }.flowOn(AiConversation.chat(7L, 100L)).single()
        assertTrue(next.isNotBlank())
        assertEquals(first.await(), next)
        assertNotEquals(next, agent.await())
        assertNotEquals(next, turn(AiConversation.chat(8L, 100L)))
        assertNotEquals(next, turn(AiConversation.chat(7L, 200L)))
        assertNotEquals(next, ai.chat(endpoint(), turns).content)
    }

    @Test fun streamingFallbackToolRetryAndContinuationKeepOneUnscopedSession() = runBlocking {
        val sessions = mutableListOf<String>()
        val ai = client { request ->
            sessions += request.headers(sessionHeader).single()
            when (sessions.size) {
                1 -> 400 to "unsupported stream"
                2 -> 400 to "unsupported tools"
                3 -> 200 to ok.replace("stop", "length").replace("OK", "part one")
                else -> 200 to ok
            }
        }
        val result = ai.chat(endpoint(), turns, onDelta = { _, _ -> }, webSearch = true, antiTruncationOverride = true)
        assertTrue(result.success && result.toolsUnsupported)
        assertEquals(4, sessions.size)
        assertTrue(sessions.distinct().single().isNotBlank())
    }

    @Test fun goSupportsResponsesAndAnthropicWithoutChangingAuthentication() = runBlocking {
        val requests = mutableListOf<Request>()
        val ai = client { request ->
            requests += request
            200 to """{"output_text":"OK","content":[{"type":"text","text":"OK"}]}"""
        }
        withContext(AiConversation.chat(7L, 100L)) {
            assertEquals("OK", ai.chat(endpoint(base, ApiType.RESPONSES), turns).content)
            val anthropic = endpoint("https://opencode.ai/inference/go/anthropic/v1", ApiType.ANTHROPIC_MESSAGES)
            assertEquals("OK", ai.chat(anthropic, turns).content)
        }
        assertEquals(2, requests.size)
        assertTrue(requests.map { it.headers(sessionHeader).single() }.distinct().single().isNotBlank())
        assertNull(requests.first().header("x-api-key"))
        assertEquals("test-key", requests.last().header("x-api-key"))
        assertEquals("2023-06-01", requests.last().header("anthropic-version"))
    }

    @Test fun noGoHeadersForOtherHostsPathsPortsOrModelListings() = runBlocking {
        val requests = mutableListOf<Request>()
        val ai = client { request ->
            requests += request
            if (request.method == "GET") 200 to """{"data":[]}""" else 200 to ok
        }
        val otherBases = listOf(
            base.replace("opencode.ai", "opencode.ai.example"), base.replace("opencode.ai", "openoode.ai"),
            base.replace("opencode.ai", "opencode.ai:9443"), base.replace("https:", "http:"),
            base.replace("/go/", "/"), base.replace("/go/", "/go-other/")
        )
        otherBases.forEach { assertTrue(ai.testChat(endpoint(it)).success) }
        assertTrue(ai.listModels(base, "test-key").isSuccess)
        assertEquals(otherBases.size + 1, requests.size)
        for (request in requests) {
            assertNull(request.header(sessionHeader))
            assertNull(request.header("User-Agent"))
        }
    }
}
