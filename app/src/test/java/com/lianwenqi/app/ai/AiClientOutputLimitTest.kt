package com.lianwenqi.app.ai

import com.lianwenqi.app.data.entity.ApiType
import com.lianwenqi.app.data.entity.ChatRole
import com.lianwenqi.app.data.entity.Provider
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.Proxy

/** Canned HTTP responses exercise all three non-streaming parsers without opening a socket. */
class AiClientOutputLimitTest {
    private data class Reply(val body: String, val code: Int = 200)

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
                    .body(reply.body.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()
    }

    private val apiTypes = listOf(
        ApiType.CHAT_COMPLETIONS,
        ApiType.RESPONSES,
        ApiType.ANTHROPIC_MESSAGES
    )
    private val turns = listOf(ChatTurn(ChatRole.USER, "Return a structured summary"))

    private fun endpoint(apiType: ApiType) = ModelEndpoint(
        provider = Provider(name = "fixture", baseUrl = "http://output-limit-test.invalid/v1", apiType = apiType),
        apiKey = "fixture-key",
        modelName = "fixture-model",
        apiType = apiType
    )

    private fun outputLimitResponse(apiType: ApiType, text: String): String {
        val content = JsonPrimitive(text).toString()
        return when (apiType) {
            ApiType.CHAT_COMPLETIONS ->
                """{"choices":[{"message":{"role":"assistant","content":$content},"finish_reason":"length"}]}"""
            ApiType.RESPONSES ->
                """{"status":"incomplete","incomplete_details":{"reason":"max_output_tokens"},"output_text":$content,"output":[]}"""
            ApiType.ANTHROPIC_MESSAGES ->
                """{"content":[{"type":"text","text":$content}],"stop_reason":"max_tokens"}"""
        }
    }

    private suspend fun request(apiType: ApiType, transport: ScriptedTransport): AiResult {
        val client = AiClient(transport.client, optionsProvider = { AiGenerationOptions(antiTruncation = true) })
        return client.chat(
            endpoint(apiType),
            turns,
            antiTruncationOverride = false,
            nonStreamingOverride = true,
            onDelta = { _, _ -> }
        )
    }

    @Test fun emptyBodyAtOutputLimitReturnsTypedFailureAndTruncationWithoutContinuation() = runBlocking {
        for (apiType in apiTypes) {
            val transport = ScriptedTransport(listOf(Reply(outputLimitResponse(apiType, ""))))

            val result = request(apiType, transport)

            assertFalse("$apiType must fail when the output limit leaves no body", result.success)
            assertTrue("$apiType must preserve the typed output limit", result.error is AiError.OutputLimit)
            assertTrue("$apiType must retain truncation", result.truncated)
            assertEquals("", result.content)
            assertEquals("", result.partialContent)
            assertEquals("$apiType must not start continuation or streaming fallback", 1, transport.requests.size)
        }
    }

    @Test fun nonEmptyBodyAtOutputLimitReturnsSuccessfulButTruncatedContentWithoutContinuation() = runBlocking {
        for (apiType in apiTypes) {
            val transport = ScriptedTransport(listOf(Reply(outputLimitResponse(apiType, "alpha"))))

            val result = request(apiType, transport)

            assertTrue("$apiType must preserve a received body", result.success)
            assertTrue("$apiType must flag the incomplete body", result.truncated)
            assertEquals("alpha", result.content)
            assertNull("$apiType must not turn received content into a failure", result.error)
            assertEquals("$apiType must not start continuation or streaming fallback", 1, transport.requests.size)
        }
    }

    @Test fun http429RemainsServerErrorRegardlessOfTruncationWording() = runBlocking {
        val messages = listOf(
            "回复被截断：已达到模型最大输出 token",
            "max_tokens max_output_tokens finish_reason length incomplete",
            "output truncated: token limit exceeded",
            "阶段汇总过长，请在6000字符内保留关键因果与独立证据"
        )
        for (apiType in apiTypes) {
            for (message in messages) {
                val body = """{"error":{"message":${JsonPrimitive(message)},"type":"rate_limit_error"}}"""
                val transport = ScriptedTransport(listOf(Reply(body, code = 429)))

                val result = request(apiType, transport)

                assertFalse("$apiType / $message must remain a failure", result.success)
                assertTrue("$apiType / $message must retain the HTTP classification", result.error is AiError.Server)
                assertEquals(429, (result.error as AiError.Server).code)
                assertFalse("$apiType / $message must not become an output limit", result.error is AiError.OutputLimit)
                assertFalse("$apiType / $message must not claim a truncated model body", result.truncated)
                assertEquals("$apiType / $message must not retry", 1, transport.requests.size)
            }
        }
    }
}
