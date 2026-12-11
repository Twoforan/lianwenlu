package com.lianwenqi.app.ai

import com.lianwenqi.app.data.entity.ApiType
import com.lianwenqi.app.data.entity.ChatRole
import com.lianwenqi.app.data.entity.Provider
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.Proxy

/** Canned interceptor responses exercise the real parsers without opening a socket. */
class AiClientStreamRecoveryTest {
    private data class Reply(
        val body: String,
        val contentType: String = "text/event-stream",
        val code: Int = 200
    )

    private class ScriptedTransport(private val replies: List<Reply>) {
        val requests = mutableListOf<Request>()
        val client = OkHttpClient.Builder()
            .proxy(Proxy.NO_PROXY)
            .addInterceptor { chain ->
                val request = chain.request()
                val index = requests.size
                requests += request
                check(index < replies.size) { "Unexpected model request #${index + 1}" }
                val reply = replies[index]
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(reply.code)
                    .message("Scripted response")
                    .body(reply.body.toResponseBody(reply.contentType.toMediaType()))
                    .build()
            }
            .build()
    }

    private val apiTypes = listOf(
        ApiType.CHAT_COMPLETIONS,
        ApiType.RESPONSES,
        ApiType.ANTHROPIC_MESSAGES
    )
    private val turns = listOf(ChatTurn(ChatRole.USER, "Write a chapter"))
    private val errorEvent = """{"type":"error","error":{"message":"stream failed"}}"""

    private fun endpoint(apiType: ApiType) = ModelEndpoint(
        provider = Provider(name = "fixture", baseUrl = "http://stream-test.invalid/v1", apiType = apiType),
        apiKey = "fixture-key",
        modelName = "fixture-model",
        apiType = apiType
    )

    private fun sse(events: List<String>) = events.joinToString("\n\n", postfix = "\n\n") { "data: $it" }

    private fun deltaEvents(apiType: ApiType, text: String, reasoning: String): List<String> = when (apiType) {
        ApiType.CHAT_COMPLETIONS -> listOf(
            """{"choices":[{"delta":{"content":"$text","reasoning_content":"$reasoning"}}]}"""
        )
        ApiType.RESPONSES -> listOf(
            """{"type":"response.output_text.delta","delta":"$text"}""",
            """{"type":"response.reasoning_text.delta","delta":"$reasoning"}"""
        )
        ApiType.ANTHROPIC_MESSAGES -> listOf(
            """{"type":"content_block_delta","delta":{"type":"text_delta","text":"$text"}}""",
            """{"type":"content_block_delta","delta":{"type":"thinking_delta","thinking":"$reasoning"}}"""
        )
    }

    private fun truncatedEnding(apiType: ApiType): List<String> = when (apiType) {
        ApiType.CHAT_COMPLETIONS -> listOf(
            """{"choices":[{"delta":{},"finish_reason":"length"}]}""", "[DONE]"
        )
        ApiType.RESPONSES -> listOf(
            """{"type":"response.completed","response":{"status":"incomplete","incomplete_details":{"reason":"max_output_tokens"},"output":[]}}"""
        )
        ApiType.ANTHROPIC_MESSAGES -> listOf(
            """{"type":"message_delta","delta":{"stop_reason":"max_tokens"}}""",
            """{"type":"message_stop"}"""
        )
    }

    @Test fun errorFramesPreserveFragmentsWithoutStartingAnExtraContinuation() = runBlocking {
        for (apiType in apiTypes) {
            val transport = ScriptedTransport(listOf(
                Reply(sse(deltaEvents(apiType, "alpha", "thought-one") + errorEvent))
            ))
            val client = AiClient(transport.client, optionsProvider = { AiGenerationOptions(antiTruncation = true) })

            val result = client.chat(endpoint(apiType), turns, onDelta = { _, _ -> })

            assertFalse(result.success)
            assertEquals("alpha", result.partialContent)
            assertEquals("thought-one", result.reasoning)
            assertEquals("未知错误：stream failed", result.error?.userMessage)
            assertEquals(1, transport.requests.size)
        }
    }

    @Test fun continuationErrorFramesPreserveBothBodyAndReasoningWithoutDuplicatingDeltas() = runBlocking {
        for (apiType in apiTypes) {
            val transport = ScriptedTransport(listOf(
                Reply(sse(deltaEvents(apiType, "alpha", "thought-one") + truncatedEnding(apiType))),
                Reply(sse(deltaEvents(apiType, "beta", "thought-two") + errorEvent))
            ))
            val client = AiClient(transport.client, optionsProvider = { AiGenerationOptions(antiTruncation = true) })
            val text = StringBuilder()
            val reasoning = StringBuilder()

            val result = client.chat(endpoint(apiType), turns, onDelta = { content, thought ->
                text.append(content)
                reasoning.append(thought)
            })

            assertFalse(result.success)
            assertEquals("alphabeta", result.content)
            assertEquals(result.content, text.toString())
            assertTrue(result.reasoning.startsWith("thought-one"))
            assertTrue(result.reasoning.endsWith("thought-two"))
            assertEquals("thought-onethought-two", reasoning.toString())
            assertEquals("未知错误：stream failed", result.error?.userMessage)
            assertEquals(2, transport.requests.size)
        }
    }

    @Test fun reasoningOnlyContinuationFailureStillReturnsAndEmitsTheReceivedThought() = runBlocking {
        for (apiType in apiTypes) {
            val transport = ScriptedTransport(listOf(
                Reply(sse(deltaEvents(apiType, "alpha", "") + truncatedEnding(apiType))),
                Reply(sse(deltaEvents(apiType, "", "thought-two") + errorEvent))
            ))
            val client = AiClient(transport.client, optionsProvider = { AiGenerationOptions(antiTruncation = true) })
            val text = StringBuilder()
            val reasoning = StringBuilder()

            val result = client.chat(endpoint(apiType), turns, onDelta = { content, thought ->
                text.append(content)
                reasoning.append(thought)
            })

            assertFalse(result.success)
            assertTrue(result.truncated)
            assertEquals("alpha", result.content)
            assertEquals("alpha", text.toString())
            assertEquals("thought-two", result.reasoning)
            assertEquals("thought-two", reasoning.toString())
            assertEquals("未知错误：stream failed", result.error?.userMessage)
            assertEquals(2, transport.requests.size)
        }
    }

    @Test fun sseFallbackAndLaterContinuationFailureReturnMoreThanTheDeltaCache() = runBlocking {
        val transport = ScriptedTransport(listOf(
            Reply("""{"error":{"message":"stream unsupported"}}""", "application/json", 400),
            Reply("""{"choices":[{"message":{"role":"assistant","content":"alpha","reasoning_content":"thought-one"},"finish_reason":"length"}]}""", "application/json"),
            Reply("""{"choices":[{"message":{"role":"assistant","content":"beta","reasoning_content":"thought-two"},"finish_reason":"length"}],"usage":{"prompt_tokens":20,"completion_tokens":4,"prompt_tokens_details":{"cached_tokens":7}}}""", "application/json"),
            Reply("unavailable", "text/plain", 503)
        ))
        val client = AiClient(transport.client, optionsProvider = { AiGenerationOptions(antiTruncation = true) })
        val text = StringBuilder()
        val reasoning = StringBuilder()

        val result = client.chat(endpoint(ApiType.CHAT_COMPLETIONS), turns, onDelta = { content, thought ->
            text.append(content)
            reasoning.append(thought)
        })

        assertFalse(result.success)
        assertEquals("alphabeta", result.content)
        assertTrue(result.reasoning.startsWith("thought-one"))
        assertTrue(result.reasoning.endsWith("thought-two"))
        assertEquals("beta", text.toString())
        assertEquals("thought-two", reasoning.toString())
        assertEquals(7, result.cachedTokens)
        assertEquals(4, transport.requests.size)
        assertTrue(result.error is AiError.Server)
    }
}
