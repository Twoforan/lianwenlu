package com.lianwenqi.app.ai

import com.lianwenqi.app.agent.execution.AgentFailureClassifier
import com.lianwenqi.app.agent.execution.AgentRetryPolicy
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
import org.junit.Assert.*
import org.junit.Test
import java.net.Proxy

/** Real parser/continuation paths with interceptor fixtures; no provider sockets are opened. */
class AiClientFinishReasonTest {
    private data class Reply(val body: String, val streaming: Boolean = false, val code: Int = 200)
    private class Transport(private val replies: List<Reply>) {
        val requests = mutableListOf<Request>()
        val client = OkHttpClient.Builder().proxy(Proxy.NO_PROXY).addInterceptor { chain ->
            val index = requests.size
            requests += chain.request()
            check(index < replies.size) { "Unexpected follow-up request #${index + 1}" }
            val reply = replies[index]
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(reply.code)
                .message("Local fixture")
                .body(reply.body.toResponseBody((if (reply.streaming) "text/event-stream" else "application/json").toMediaType()))
                .build()
        }.build()
    }
    private val apiTypes = listOf(ApiType.CHAT_COMPLETIONS, ApiType.RESPONSES, ApiType.ANTHROPIC_MESSAGES)
    private val turns = listOf(ChatTurn(ChatRole.USER, "Return a structured response"))
    private val tools = listOf(AiToolSpec("probe", "fixture tool", """{"type":"object","properties":{}}"""))

    private fun endpoint(apiType: ApiType) = ModelEndpoint(
        Provider(name = "fixture", baseUrl = "http://finish-reason.invalid/v1", apiType = apiType),
        apiKey = "fixture-key", modelName = "fixture", apiType = apiType, reasoningEnabled = false
    )
    private fun sse(vararg events: String) = events.joinToString("\n\n", postfix = "\n\n") { "data: $it" }
    private fun quote(text: String) = JsonPrimitive(text).toString()
    private fun toolItem(apiType: ApiType): String = when (apiType) {
        ApiType.CHAT_COMPLETIONS -> """{"id":"call-1","function":{"name":"probe","arguments":"{}"}}"""
        ApiType.RESPONSES -> """{"type":"function_call","id":"item-1","call_id":"call-1","name":"probe","arguments":"{}"}"""
        ApiType.ANTHROPIC_MESSAGES -> """{"type":"tool_use","id":"call-1","name":"probe","input":{}}"""
    }

    private fun full(apiType: ApiType, text: String, reason: String, withTool: Boolean = false): Reply {
        val literal = quote(text)
        val body = when (apiType) {
            ApiType.CHAT_COMPLETIONS -> {
                val calls = if (withTool) ",\"tool_calls\":[${toolItem(apiType)}]" else ""
                """{"choices":[{"message":{"role":"assistant","content":$literal$calls},"finish_reason":${quote(reason)}}]}"""
            }
            ApiType.RESPONSES -> {
                val status = if (reason == "stop") "completed" else "incomplete"
                val detail = if (reason == "stop") "" else ",\"incomplete_details\":{\"reason\":${quote(reason)}}"
                val output = if (withTool) toolItem(apiType) else ""
                """{"status":"$status"$detail,"output_text":$literal,"output":[$output]}"""
            }
            ApiType.ANTHROPIC_MESSAGES -> {
                val call = if (withTool) ",${toolItem(apiType)}" else ""
                """{"content":[{"type":"text","text":$literal}$call],"stop_reason":${quote(reason)}}"""
            }
        }
        return Reply(body)
    }

    private fun streamed(apiType: ApiType, text: String, reason: String, withTool: Boolean = false): Reply {
        val events = mutableListOf<String>()
        when (apiType) {
            ApiType.CHAT_COMPLETIONS -> {
                events += """{"choices":[{"delta":{"content":${quote(text)}}}]}"""
                if (withTool) events += """{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"call-1","function":{"name":"probe","arguments":"{}"}}]}}]}"""
                events += """{"choices":[{"delta":{},"finish_reason":${quote(reason)}}]}"""
                events += "[DONE]"
            }
            ApiType.RESPONSES -> {
                events += """{"type":"response.output_text.delta","delta":${quote(text)}}"""
                if (withTool) events += """{"type":"response.output_item.added","item":${toolItem(apiType)}}"""
                if (reason == "stop") events += """{"type":"response.completed","response":{"status":"completed"}}"""
                else events += """{"type":"response.incomplete","response":{"status":"incomplete","incomplete_details":{"reason":${quote(reason)}}}}"""
            }
            ApiType.ANTHROPIC_MESSAGES -> {
                events += """{"type":"content_block_delta","delta":{"type":"text_delta","text":${quote(text)}}}"""
                if (withTool) {
                    events += """{"type":"content_block_start","index":1,"content_block":${toolItem(apiType)}}"""
                    events += """{"type":"content_block_delta","index":1,"delta":{"type":"input_json_delta","partial_json":"{}"}}"""
                }
                events += """{"type":"message_delta","delta":{"stop_reason":${quote(reason)}}}"""
                events += """{"type":"message_stop"}"""
            }
        }
        return Reply(sse(*events.toTypedArray()), streaming = true)
    }
    private fun reply(apiType: ApiType, stream: Boolean, text: String, reason: String, withTool: Boolean = false) =
        if (stream) streamed(apiType, text, reason, withTool) else full(apiType, text, reason, withTool)
    private fun limitReason(apiType: ApiType) = when (apiType) {
        ApiType.CHAT_COMPLETIONS -> "length"
        ApiType.RESPONSES -> "max_output_tokens"
        ApiType.ANTHROPIC_MESSAGES -> "max_tokens"
    }
    private fun blockedReason(apiType: ApiType) = if (apiType == ApiType.ANTHROPIC_MESSAGES) "refusal" else "content_filter"
    private fun blockedKind(apiType: ApiType) = if (apiType == ApiType.ANTHROPIC_MESSAGES) ResponseStopKind.REFUSAL else ResponseStopKind.CONTENT_FILTER
    private suspend fun ask(apiType: ApiType, transport: Transport, stream: Boolean = false, anti: Boolean = true, withTools: Boolean = false): AiResult =
        AiClient(transport.client, optionsProvider = { AiGenerationOptions(antiTruncation = anti) }).chat(
            endpoint(apiType), turns, tools = if (withTools) tools else emptyList(),
            onDelta = if (stream) ({ _, _ -> }) else null, nonStreamingOverride = !stream
        )
    private fun assertStopped(result: AiResult, kind: ResponseStopKind) {
        assertFalse(result.success)
        assertTrue(result.error is AiError.ResponseStopped)
        assertEquals(kind, (result.error as AiError.ResponseStopped).kind)
        assertFalse(result.truncated)
        assertTrue(result.toolCalls.isEmpty())
        if (kind != ResponseStopKind.INCOMPLETE) {
            assertEquals("", result.content)
            assertEquals("", result.partialContent)
            assertEquals("", result.reasoning)
        }
    }

    @Test fun nonStreamingExplicitStopsCannotLookLikeSuccessfulOrLengthLimitedOutput() = runBlocking {
        for (apiType in apiTypes) for (text in listOf("", "blocked-payload")) {
            val transport = Transport(listOf(reply(apiType, false, text, blockedReason(apiType))))
            assertStopped(ask(apiType, transport), blockedKind(apiType))
            assertEquals(1, transport.requests.size)
        }
    }
    @Test fun nonStreamingStoppedOutputCannotExposeToolCalls() = runBlocking {
        for (apiType in apiTypes) {
            val transport = Transport(listOf(reply(apiType, false, "blocked-payload", blockedReason(apiType), true)))
            assertStopped(ask(apiType, transport, withTools = true), blockedKind(apiType))
            assertEquals(1, transport.requests.size)
        }
    }
    @Test fun streamingExplicitStopsDoNotContinueOrFallbackToNonStreaming() = runBlocking {
        for (apiType in apiTypes) for (text in listOf("", "blocked-payload")) {
            val transport = Transport(listOf(reply(apiType, true, text, blockedReason(apiType))))
            assertStopped(ask(apiType, transport, stream = true), blockedKind(apiType))
            assertEquals(1, transport.requests.size)
        }
    }
    @Test fun streamingStoppedOutputCannotExposeAccumulatedToolCalls() = runBlocking {
        for (apiType in apiTypes) {
            val transport = Transport(listOf(reply(apiType, true, "blocked-payload", blockedReason(apiType), true)))
            assertStopped(ask(apiType, transport, stream = true, withTools = true), blockedKind(apiType))
            assertEquals(1, transport.requests.size)
        }
    }
    @Test fun structuredRefusalFieldsOverrideApparentlyNormalFinishReasons() = runBlocking {
        val bodies = mapOf(
            ApiType.CHAT_COMPLETIONS to """{"choices":[{"message":{"role":"assistant","content":"blocked-payload","refusal":"refused","tool_calls":[${toolItem(ApiType.CHAT_COMPLETIONS)}]},"finish_reason":"stop"}]}""",
            ApiType.RESPONSES to """{"status":"completed","output_text":"blocked-payload","output":[{"type":"message","content":[{"type":"refusal","refusal":"refused"}]},${toolItem(ApiType.RESPONSES)}]}"""
        )
        for ((apiType, body) in bodies) {
            val transport = Transport(listOf(Reply(body)))
            assertStopped(ask(apiType, transport, withTools = true), ResponseStopKind.REFUSAL)
            assertEquals(1, transport.requests.size)
        }
    }
    @Test fun streamingRefusalEventsAndPartsAreNotEmittedAsOrdinaryText() = runBlocking {
        val bodies = listOf(
            ApiType.CHAT_COMPLETIONS to sse("""{"choices":[{"delta":{"content":"blocked-payload","refusal":"refused"}}]}"""),
            ApiType.RESPONSES to sse("""{"type":"response.refusal.delta","delta":"refused"}"""),
            ApiType.RESPONSES to sse("""{"type":"response.content_part.added","part":{"type":"refusal","refusal":"refused"}}"""),
            ApiType.ANTHROPIC_MESSAGES to sse("""{"type":"content_block_start","index":0,"content_block":{"type":"refusal","text":"refused"}}""")
        )
        for ((apiType, body) in bodies) {
            val transport = Transport(listOf(Reply(body, streaming = true)))
            val deltas = StringBuilder()
            val result = AiClient(transport.client, optionsProvider = { AiGenerationOptions(antiTruncation = true) }).chat(
                endpoint(apiType), turns, onDelta = { text, thought -> deltas.append(text).append(thought) }
            )
            assertStopped(result, ResponseStopKind.REFUSAL)
            assertTrue(deltas.isEmpty())
            assertEquals(1, transport.requests.size)
        }
    }
    @Test fun unknownOrAbsentResponsesIncompleteReasonIsNotAnOutputLimit() = runBlocking {
        for (details in listOf("", ",\"incomplete_details\":null", ",\"incomplete_details\":{}", ",\"incomplete_details\":{\"reason\":\"provider_other\"}")) {
            val body = """{"status":"incomplete"$details,"output_text":"partial","output":[${toolItem(ApiType.RESPONSES)}]}"""
            val transport = Transport(listOf(Reply(body)))
            val result = ask(ApiType.RESPONSES, transport)
            assertStopped(result, ResponseStopKind.INCOMPLETE)
            assertEquals("", result.content)
            assertEquals("partial", result.partialContent)
            assertEquals(1, transport.requests.size)
        }
    }
    @Test fun streamingUnknownIncompleteIsTerminalWithoutPretendingTheConnectionDropped() = runBlocking {
        for (ending in listOf(
            """{"type":"response.incomplete","response":{"status":"incomplete"}}""",
            """{"type":"response.completed","response":{"status":"incomplete","incomplete_details":{"reason":"other"}}}""",
            """{"type":"response.incomplete"}"""
        )) {
            val transport = Transport(listOf(Reply(sse("""{"type":"response.output_text.delta","delta":"partial"}""", ending), true)))
            val result = ask(ApiType.RESPONSES, transport, stream = true)
            assertStopped(result, ResponseStopKind.INCOMPLETE)
            assertEquals("partial", result.partialContent)
            assertEquals(1, transport.requests.size)
        }
    }
    @Test fun actualOutputLimitKeepsTypedEmptyFailureAndTruncatedPartialSuccess() = runBlocking {
        for (apiType in apiTypes) for (stream in listOf(false, true)) for (text in listOf("", "alpha")) {
            val transport = Transport(listOf(reply(apiType, stream, text, limitReason(apiType))))
            val result = ask(apiType, transport, stream, anti = false)
            assertTrue(result.truncated)
            if (text.isEmpty()) {
                assertFalse(result.success)
                assertTrue(result.error is AiError.OutputLimit)
            } else {
                assertTrue(result.success)
                assertEquals("alpha", result.content)
                assertNull(result.error)
            }
            assertEquals(1, transport.requests.size)
        }
    }
    @Test fun explicitOutputLimitStillAllowsAnOrdinaryContinuation() = runBlocking {
        for (apiType in apiTypes) for (stream in listOf(false, true)) {
            val transport = Transport(listOf(reply(apiType, stream, "alpha", limitReason(apiType)), reply(apiType, stream, "beta", "stop")))
            val result = ask(apiType, transport, stream)
            assertTrue(result.success)
            assertFalse(result.truncated)
            assertEquals("alphabeta", result.content)
            assertEquals(2, transport.requests.size)
        }
    }
    @Test fun laterExplicitStopDuringContinuationDoesNotReturnEarlierBodyAsACompleteResult() = runBlocking {
        for (apiType in apiTypes) for (stream in listOf(false, true)) {
            val transport = Transport(listOf(reply(apiType, stream, "alpha", limitReason(apiType)), reply(apiType, stream, "blocked-payload", blockedReason(apiType))))
            assertStopped(ask(apiType, transport, stream), blockedKind(apiType))
            assertEquals(2, transport.requests.size)
        }
    }
    @Test fun ordinaryTextMentioningFilterOrRefusalIsNotAProviderVerdict() = runBlocking {
        val text = "content_filter refusal max_output_tokens: fictional dialogue"
        for (apiType in apiTypes) for (stream in listOf(false, true)) {
            val transport = Transport(listOf(reply(apiType, stream, text, "stop")))
            val result = ask(apiType, transport, stream)
            assertTrue(result.success)
            assertEquals(text, result.content)
            assertFalse(result.truncated)
            assertEquals(1, transport.requests.size)
        }
    }
    @Test fun providerStopsAreNotRetriedByAgentTaskOrModelPolicies() {
        for (stop in ResponseStopKind.entries) {
            val kind = AgentFailureClassifier.fromAiError(AiError.ResponseStopped(stop))
            assertFalse(AgentRetryPolicy.isTransient(kind))
            assertFalse(AgentRetryPolicy.modelDecision(kind, 1).retryable)
            assertFalse(AgentRetryPolicy.taskDecision(kind, 1).retryable)
        }
    }
    @Test fun httpErrorWordingDoesNotInventAContentFilterVerdict() = runBlocking {
        for (apiType in apiTypes) {
            val transport = Transport(listOf(Reply("""{"error":{"message":"content_filter refusal max_output_tokens"}}""", code = 429)))
            val result = ask(apiType, transport)
            assertFalse(result.success)
            assertTrue(result.error is AiError.Server)
            assertFalse(result.truncated)
            assertEquals(1, transport.requests.size)
        }
    }
}
