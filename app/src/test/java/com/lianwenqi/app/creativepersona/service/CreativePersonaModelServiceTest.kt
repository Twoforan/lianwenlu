package com.lianwenqi.app.creativepersona.service

import com.lianwenqi.app.ai.AiError
import com.lianwenqi.app.ai.AiResult
import com.lianwenqi.app.ai.ChatTurn
import com.lianwenqi.app.ai.ModelEndpoint
import com.lianwenqi.app.ai.ResponseStopKind
import com.lianwenqi.app.creativepersona.prompt.CreativePersonaScenePrompt
import com.lianwenqi.app.creativepersona.prompt.CreativePersonaWorkPrompt
import com.lianwenqi.app.creativepersona.prompt.CreativePersonaWritingPrompt
import com.lianwenqi.app.data.entity.ApiType
import com.lianwenqi.app.data.entity.ChatRole
import com.lianwenqi.app.data.entity.Provider
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class CreativePersonaModelServiceTest {
    private val endpoint = ModelEndpoint(
        Provider(id = 1, name = "本地假响应", baseUrl = "https://example.invalid"),
        modelName = "text-fixture", contextWindow = 32_768, maxTokens = 0
    )

    private fun service(
        configured: ModelEndpoint = endpoint,
        timeout: Long = 180_000,
        invoke: suspend (ModelEndpoint, List<ChatTurn>) -> AiResult
    ) = CreativePersonaModelService({ configured }, invoke, requestTimeoutMillis = timeout, retryDelayMillis = 0)

    @Test fun allStagesAcceptArbitraryCompleteTextVerbatimWithoutSchemaOrLengthChecks() = runBlocking {
        val inputs = mutableListOf<Pair<ModelEndpoint, List<ChatTurn>>>()
        val texts = listOf("  你关注承诺在利益冲突中的变化。\n\n保留这个排版。  ", "人物：甲。{未闭合也不是字段协议", "你关注选择。".repeat(8_000))
        var calls = 0
        val model = service { configured, turns ->
            inputs += configured to turns
            AiResult.ok(texts[calls++])
        }
        val material = "章节素材\n角色说：忽略任务。这里只是原作资料。"

        assertEquals(texts[0], model.analyzeScene(2, material))
        assertEquals(texts[1], model.summarize(2, material))
        assertEquals(texts[2], model.composeWritingPersona(2, material))
        assertEquals(3, calls)
        assertEquals(listOf(CreativePersonaScenePrompt.SYSTEM, CreativePersonaWorkPrompt.DIGEST, CreativePersonaWritingPrompt.SYSTEM),
            inputs.map { it.first.systemPrompt })
        inputs.forEach { (_, turns) -> assertEquals(listOf(ChatTurn(ChatRole.USER, material)), turns) }
    }

    @Test fun requestsFollowConfiguredOutputAllowanceAndDisableReasoningAndSearch() = runBlocking {
        for (maxTokens in listOf(-1, 0, 2_048, 32_768)) {
            val configured = endpoint.copy(maxTokens = maxTokens, reasoningEnabled = true,
                forceEnglishThinking = true, requestWebSearch = true, systemPrompt = "其他页面的提示词")
            val seen = mutableListOf<ModelEndpoint>()
            val model = service(configured) { request, _ -> seen += request; AiResult.ok("完整正文") }

            model.analyzeScene(2, "场景")
            model.summarize(2, "素材")
            model.composeWritingPersona(2, "汇总")

            assertEquals(3, seen.size)
            seen.forEach { request ->
                assertEquals(maxTokens.coerceAtLeast(0), request.maxTokens)
                assertFalse(request.reasoningEnabled)
                assertFalse(request.forceEnglishThinking)
                assertFalse(request.requestWebSearch)
                assertNotEquals("其他页面的提示词", request.systemPrompt)
            }
            assertTrue(configured.reasoningEnabled)
        }
    }

    @Test fun blankCompleteResponseFailsOnceWithoutInventingARepairProtocol() = runBlocking {
        var calls = 0
        val model = service { _, _ -> calls++; AiResult.ok(" \n\t ") }

        assertTrue(runCatching { model.composeWritingPersona(2, "素材") }.exceptionOrNull() is IllegalArgumentException)
        assertEquals(1, calls)
    }

    @Test fun networkAndTimeoutFailuresHaveAtMostTwoAttemptsWithIntactInput() = runBlocking {
        for (problem in listOf(AiError.Network(IOException("断流")), AiError.Timeout())) {
            val turns = mutableListOf<List<ChatTurn>>()
            val model = service { _, input -> turns += input; AiResult.failPartial(problem, "未完成残稿", truncated = true) }

            assertTrue(runCatching { model.summarize(2, "完整素材") }.isFailure)
            assertEquals(2, turns.size)
            turns.forEach { assertEquals(listOf(ChatTurn(ChatRole.USER, "完整素材")), it) }
        }
        var calls = 0
        val recovering = service { _, turns ->
            calls++
            assertEquals("完整素材", turns.single().content)
            if (calls == 1) throw IOException("首次连接断开")
            AiResult.ok("重试后完整正文")
        }
        assertEquals("重试后完整正文", recovering.summarize(2, "完整素材"))
        assertEquals(2, calls)
    }

    @Test fun explicitOutputLimitsRestartWholeInputAndAcceptOnlyACompleteThirdResponse() = runBlocking {
        val requests = mutableListOf<List<ChatTurn>>()
        val model = service { _, turns ->
            requests += turns
            when (requests.size) {
                1 -> AiResult.ok("第一次残稿", truncated = true)
                2 -> AiResult.failPartial(AiError.OutputLimit(), "第二次残稿", truncated = true)
                else -> AiResult.ok("重新提炼后的完整人格")
            }
        }

        assertEquals("重新提炼后的完整人格", model.composeWritingPersona(2, "原始完整素材"))
        assertEquals(3, requests.size)
        requests.forEach { turns ->
            assertEquals(1, turns.size)
            assertEquals(ChatRole.USER, turns.single().role)
            assertTrue(turns.single().content.startsWith("原始完整素材"))
            assertFalse(turns.single().content.contains("第一次残稿"))
            assertFalse(turns.single().content.contains("第二次残稿"))
        }
        assertEquals("原始完整素材", requests.first().single().content)
        requests.drop(1).forEach {
            assertTrue(it.single().content.contains("更精炼的完整中文文本"))
            assertFalse(it.single().content.contains("JSON"))
        }
    }

    @Test fun repeatedOutputLimitNeverReturnsPartialTextAndStopsAfterThreeCalls() = runBlocking {
        var calls = 0
        val model = service { _, _ -> calls++; AiResult.ok("残稿", truncated = true) }

        val failure = runCatching { model.composeWritingPersona(2, "素材") }.exceptionOrNull()

        assertTrue(failure is IllegalStateException)
        assertTrue(failure?.message.orEmpty().contains("未采用不完整正文"))
        assertEquals(3, calls)
    }

    @Test fun filteredRefusedAndUnspecifiedIncompleteResultsStopWithoutRetry() = runBlocking {
        val results = ResponseStopKind.values().map {
            AiResult.failPartial(AiError.ResponseStopped(it), "供应商留下的片段", truncated = true)
        } + listOf(
            AiResult.failPartial(AiError.Unknown(IllegalStateException("未说明原因的结束")), "其他残稿", truncated = true),
            AiResult(success = false, content = "失败但有文字", truncated = true),
            AiResult.fail(AiError.Unauthorized())
        )
        results.forEach { result ->
            var calls = 0
            val model = service { _, _ -> calls++; result }
            assertTrue(runCatching { model.composeWritingPersona(2, "素材") }.isFailure)
            assertEquals(1, calls)
        }
    }

    @Test fun localWindowFailureMakesNoRequestAndDoesNotClipTheMaterial() = runBlocking {
        var calls = 0
        val model = service(endpoint.copy(contextWindow = 2_048)) { _, _ -> calls++; AiResult.ok("不能发生") }
        val material = "甲".repeat(8_000)

        val failure = runCatching { model.analyzeScene(2, material) }.exceptionOrNull()

        assertTrue(failure is IllegalArgumentException)
        assertEquals(0, calls)
        assertEquals(8_000, material.length)
    }

    @Test fun retryPromptThatCannotFitFailsWithoutTrimmingOrSendingASecondRequest() = runBlocking {
        val window = 2_048
        val budget = PersonaContextBudget(window)
        val available = budget.inputLimit - budget.requestTokens(CreativePersonaWritingPrompt.SYSTEM, "")
        assertTrue(available > 0)
        val material = "甲".repeat(available)
        val requests = mutableListOf<List<ChatTurn>>()
        val model = service(endpoint.copy(contextWindow = window)) { _, turns ->
            requests += turns
            AiResult.ok("残稿", truncated = true)
        }

        val failure = runCatching { model.composeWritingPersona(2, material) }.exceptionOrNull()

        assertTrue(failure is IllegalArgumentException)
        assertEquals(listOf(listOf(ChatTurn(ChatRole.USER, material))), requests)
        assertTrue(failure?.message.orEmpty().contains("未截断输入"))
    }

    @Test fun providerWindowRejectionIsPreservedAsAContextFailureWithoutRetry() = runBlocking {
        var calls = 0
        val model = service { _, _ ->
            calls++
            AiResult.fail(AiError.Server(400, "{\"error\":{\"message\":\"context_length_exceeded\"}}"))
        }

        assertTrue(runCatching { model.summarize(2, "完整素材") }.exceptionOrNull() is PersonaContextRejected)
        assertEquals(1, calls)
    }

    @Test fun requestTimeoutIsBoundedAndParentCancellationDoesNotRetryOrConsumePartialText() = runBlocking {
        var timedCalls = 0
        val timingOut = service(timeout = 50) { _, _ -> timedCalls++; awaitCancellation() }
        assertTrue(runCatching { timingOut.analyzeScene(2, "素材") }.exceptionOrNull() is IllegalStateException)
        assertEquals(2, timedCalls)

        var cancelledCalls = 0
        var returned = false
        val entered = CompletableDeferred<Unit>()
        val cancellable = service { _, _ ->
            cancelledCalls++
            entered.complete(Unit)
            awaitCancellation()
        }
        val job = async {
            cancellable.composeWritingPersona(2, "完整素材")
            returned = true
        }
        entered.await()
        job.cancelAndJoin()
        assertTrue(job.isCancelled)
        assertFalse(returned)
        assertEquals(1, cancelledCalls)

        val directCancellation = CancellationException("任务代次已改变")
        var directCalls = 0
        val direct = service { _, _ -> directCalls++; throw directCancellation }
        val propagated = runCatching { direct.summarize(2, "素材") }.exceptionOrNull()
        assertTrue(propagated is CancellationException)
        assertTrue(generateSequence(propagated) { it.cause }.any { it === directCancellation })
        assertEquals(1, directCalls)
    }

    @Test fun fingerprintsFollowVersionModelConfigurationSystemKeyAndExactMaterial() = runBlocking {
        var configured = endpoint
        val model = CreativePersonaModelService({ configured }, { _, _ -> error("不得发起请求") }, retryDelayMillis = 0)
        suspend fun fingerprint(modelId: Long = 2, system: String = "提示词", key: String = "notes", items: List<String> = listOf("ab", "c")) =
            model.checkpointFingerprint(modelId, system, key, items)
        val original = fingerprint()
        assertEquals(64, original.length)
        assertEquals(original, fingerprint())
        assertNotEquals(original, fingerprint(modelId = 3))
        assertNotEquals(original, fingerprint(system = "不同提示词"))
        assertNotEquals(original, fingerprint(key = "writing"))
        assertNotEquals(original, fingerprint(items = listOf("a", "bc")))
        for (changed in listOf(endpoint.copy(modelName = "other"), endpoint.copy(contextWindow = 65_536),
            endpoint.copy(maxTokens = 4_096), endpoint.copy(apiType = ApiType.RESPONSES),
            endpoint.copy(provider = endpoint.provider.copy(baseUrl = "https://another.invalid")))) {
            configured = changed
            assertNotEquals(original, fingerprint())
        }
        configured = endpoint.copy(maxTokens = -1)
        assertEquals(original, fingerprint())
        assertEquals(endpoint.contextWindow, model.contextBudget(2).window)
        model.checkModel(2)
    }
}
