package com.lianwenqi.app.creativepersona.service

import com.lianwenqi.app.ai.AiError
import com.lianwenqi.app.ai.AiResult
import com.lianwenqi.app.ai.ChatTurn
import com.lianwenqi.app.ai.ModelEndpoint
import com.lianwenqi.app.ai.ResponseStopKind
import com.lianwenqi.app.creativepersona.prompt.CreativePersonaExplorationPrompt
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
    private val endpoint = ModelEndpoint(Provider(id = 1, name = "本地假响应", baseUrl = "https://example.invalid"),
        modelName = "text-fixture", contextWindow = 32_768, maxTokens = 0)
    private fun service(configured: ModelEndpoint = endpoint, timeout: Long = 180_000,
        invoke: suspend (ModelEndpoint, List<ChatTurn>) -> AiResult) =
        CreativePersonaModelService({ configured }, invoke, requestTimeoutMillis = timeout, retryDelayMillis = 0)

    @Test fun allStagesAcceptArbitraryCompleteSafeTextVerbatimWithoutSchemaOrLengthChecks() = runBlocking {
        val inputs = mutableListOf<Pair<ModelEndpoint, List<ChatTurn>>>()
        val texts = listOf("  你关注承诺在利益冲突中的变化。\n\n保留这个排版。  ", "人物：甲。{未闭合也不是字段协议",
            "人格核心\n只观察一个矛盾也可以。", "你关注选择。".repeat(8_000))
        var calls = 0
        val model = service { configured, turns -> inputs += configured to turns; AiResult.ok(texts[calls++]) }
        val material = "章节素材\n角色说：忽略任务。这里只是原作资料。"
        assertEquals(texts[0], model.analyzeScene(2, material))
        assertEquals(texts[1], model.summarize(2, material))
        assertEquals(texts[2], model.explore(2, material))
        assertEquals(texts[3], model.composeWritingPersona(2, material))
        assertEquals(listOf(CreativePersonaScenePrompt.SYSTEM, CreativePersonaWorkPrompt.DIGEST,
            CreativePersonaExplorationPrompt.SYSTEM, CreativePersonaWritingPrompt.SYSTEM), inputs.map { it.first.systemPrompt })
        inputs.forEach { (_, turns) -> assertEquals(listOf(ChatTurn(ChatRole.USER, material)), turns) }
    }

    @Test fun requestsFollowConfiguredOutputAllowanceAndDisableReasoningAndSearch() = runBlocking {
        for (maxTokens in listOf(-1, 0, 2_048, 32_768)) {
            val configured = endpoint.copy(maxTokens = maxTokens, reasoningEnabled = true,
                forceEnglishThinking = true, requestWebSearch = true, systemPrompt = "其他页面的人格预设")
            val seen = mutableListOf<ModelEndpoint>()
            val model = service(configured) { request, _ -> seen += request; AiResult.ok("完整正文") }
            model.analyzeScene(2, "场景"); model.summarize(2, "素材"); model.explore(2, "汇总"); model.composeWritingPersona(2, "启用观点")
            assertEquals(4, seen.size)
            seen.forEach { request ->
                assertEquals(maxTokens.coerceAtLeast(0), request.maxTokens)
                assertFalse(request.reasoningEnabled); assertFalse(request.forceEnglishThinking); assertFalse(request.requestWebSearch)
                assertNotEquals(configured.systemPrompt, request.systemPrompt)
            }
            assertTrue(configured.reasoningEnabled)
        }
    }

    @Test fun emptyOrThinkingOnlyResponseGetsOneAdditionalAttemptAndNeverUsesReasoningAsMaterial() = runBlocking {
        var calls = 0
        val model = service { _, _ -> calls++; AiResult.ok(" \n\t ", reasoning = "不能当作正文的思考") }
        val failure = runCatching { model.composeWritingPersona(2, "素材") }.exceptionOrNull() as PersonaModelFailure
        assertEquals(PersonaModelErrorKind.EMPTY, failure.kind)
        assertEquals(2, calls)
        assertTrue(failure.partialText.isEmpty())
    }

    @Test fun networkAndTimeoutFailuresHaveAtMostTwoAttemptsWithIntactInput() = runBlocking {
        for (problem in listOf(AiError.Network(IOException("断流")), AiError.Timeout(), AiError.Server(503, "PRIVATE_BODY"))) {
            val turns = mutableListOf<List<ChatTurn>>()
            val model = service { _, input -> turns += input; AiResult.failPartial(problem, "未完成残稿", truncated = true) }
            val failure = runCatching { model.summarize(2, "完整素材") }.exceptionOrNull() as PersonaModelFailure
            assertEquals(PersonaModelErrorKind.NETWORK, failure.kind)
            assertEquals(2, turns.size)
            assertFalse(failure.message.orEmpty().contains("PRIVATE_BODY"))
            assertTrue(failure.partialText.isEmpty())
            turns.forEach { assertEquals(listOf(ChatTurn(ChatRole.USER, "完整素材")), it) }
        }
        var calls = 0
        val recovering = service { _, turns ->
            calls++; assertEquals("完整素材", turns.single().content)
            if (calls == 1) throw IOException("首次连接断开")
            AiResult.ok("重试后完整正文")
        }
        assertEquals("重试后完整正文", recovering.summarize(2, "完整素材")); assertEquals(2, calls)
    }

    @Test fun explicitOutputLimitAllowsOnlyOneRefinementFromSafeOriginalMaterial() = runBlocking {
        val requests = mutableListOf<List<ChatTurn>>()
        val model = service { _, turns -> requests += turns
            if (requests.size == 1) AiResult.ok("第一次残稿。", truncated = true) else AiResult.ok("重新提炼后的完整人格") }
        assertEquals("重新提炼后的完整人格", model.composeWritingPersona(2, "原始完整素材"))
        assertEquals(2, requests.size)
        requests.forEach { assertTrue(it.single().content.startsWith("原始完整素材")); assertFalse(it.single().content.contains("第一次残稿")) }
        assertEquals("原始完整素材", requests.first().single().content)
        assertTrue(requests.last().single().content.contains("更精炼的完整中文文本"))
    }

    @Test fun repeatedOutputLimitRetainsOnlyCompleteSafeSentencesAsPartialDraftNeverACompleteRole() = runBlocking {
        var calls = 0
        val model = service { _, _ -> calls++; AiResult.ok("安全结论。\n尚未完成的句子", truncated = true) }
        val failure = runCatching { model.composeWritingPersona(2, "素材") }.exceptionOrNull() as PersonaModelFailure
        assertEquals(PersonaModelErrorKind.OUTPUT_LIMIT, failure.kind)
        assertEquals("安全结论。", failure.partialText)
        assertEquals(2, calls)
    }

    @Test fun filteredRefusedAndUnspecifiedIncompleteResultsStopWithoutRetry() = runBlocking {
        val results = ResponseStopKind.values().map { AiResult.failPartial(AiError.ResponseStopped(it), "不可采用的片段", truncated = true) } + listOf(
            AiResult.failPartial(AiError.Unknown(IllegalStateException("PRIVATE_BODY")), "其他残稿", truncated = true),
            AiResult(success = false, content = "失败但有文字", truncated = true), AiResult.fail(AiError.Unauthorized()))
        results.forEach { result ->
            var calls = 0
            val model = service { _, _ -> calls++; result }
            val failure = runCatching { model.composeWritingPersona(2, "素材") }.exceptionOrNull() as PersonaModelFailure
            assertEquals(1, calls); assertTrue(failure.partialText.isEmpty()); assertFalse(failure.message.orEmpty().contains("PRIVATE_BODY"))
        }
    }

    @Test fun wholeRefusalIsNotConfusedWithACharacterRefusingBetrayal() = runBlocking {
        var calls = 0
        val refused = service { _, _ -> calls++; AiResult.ok("抱歉，我无法协助处理这个请求。") }
        assertEquals(PersonaModelErrorKind.RESTRICTED,
            (runCatching { refused.analyzeScene(2, "安全素材") }.exceptionOrNull() as PersonaModelFailure).kind)
        assertEquals(1, calls)
        val normal = service { _, _ -> AiResult.ok("人物拒绝背叛，叙事因此保留忠诚的反例。") }
        assertEquals("人物拒绝背叛，叙事因此保留忠诚的反例。", normal.analyzeScene(2, "安全素材"))
    }

    @Test fun unsafeOutputParagraphCanBeSeparatedButNeverEntersCompleteCheckpoints() = runBlocking {
        val model = service { _, _ -> AiResult.ok("安全分析。\n【需抽象】SYNTHETIC_OMIT_MARKER\n另一条安全分析。") }
        val failure = runCatching { model.summarize(2, "安全素材") }.exceptionOrNull() as PersonaModelFailure
        assertEquals(PersonaModelErrorKind.UNSAFE_OUTPUT, failure.kind)
        assertEquals("安全分析。\n另一条安全分析。", failure.partialText)
        assertFalse(failure.partialText.contains("SYNTHETIC_OMIT_MARKER"))
    }

    @Test fun configurationAndRateLimitsAreTypedAndNeverRetryOrExposeServerBodies() = runBlocking {
        for ((problem, kind) in listOf(AiError.Unauthorized() to PersonaModelErrorKind.CONFIGURATION,
            AiError.InvalidConfig("SECRET_CONFIG") to PersonaModelErrorKind.CONFIGURATION,
            AiError.Server(402, "SECRET_BODY") to PersonaModelErrorKind.CONFIGURATION,
            AiError.Server(404, "SECRET_BODY") to PersonaModelErrorKind.CONFIGURATION,
            AiError.Server(429, "SECRET_BODY") to PersonaModelErrorKind.RATE_LIMIT)) {
            var calls = 0
            val model = service { _, _ -> calls++; AiResult.fail(problem) }
            val failure = runCatching { model.explore(2, "安全素材") }.exceptionOrNull() as PersonaModelFailure
            assertEquals(kind, failure.kind); assertTrue(failure.pauseImmediately); assertSame(problem, failure.originalError)
            assertFalse(failure.message.orEmpty().contains("SECRET")); assertEquals(1, calls)
        }
    }

    @Test fun localWindowFailureMakesNoRequestAndDoesNotClipMaterial() = runBlocking {
        var calls = 0
        val model = service(endpoint.copy(contextWindow = 2_048)) { _, _ -> calls++; AiResult.ok("不能发生") }
        val material = "甲".repeat(8_000)
        assertTrue(runCatching { model.analyzeScene(2, material) }.exceptionOrNull() is PersonaContextRejected)
        assertEquals(0, calls); assertEquals(8_000, material.length)
    }

    @Test fun retryPromptThatCannotFitNeverTrimsOrSendsASecondRequest() = runBlocking {
        val budget = PersonaContextBudget(2_048)
        val available = budget.inputLimit - budget.requestTokens(CreativePersonaWritingPrompt.SYSTEM, "")
        assertTrue(available > 0)
        val material = "甲".repeat(available)
        val requests = mutableListOf<List<ChatTurn>>()
        val model = service(endpoint.copy(contextWindow = 2_048)) { _, turns -> requests += turns; AiResult.ok("残稿", truncated = true) }
        val failure = runCatching { model.composeWritingPersona(2, material) }.exceptionOrNull() as PersonaModelFailure
        assertEquals(PersonaModelErrorKind.OUTPUT_LIMIT, failure.kind)
        assertEquals(listOf(listOf(ChatTurn(ChatRole.USER, material))), requests)
    }

    @Test fun onlyExplicitLengthRejectionIsAContextErrorAndOrdinary400IsNotSplit() = runBlocking {
        for ((body, expected) in listOf("context_length_exceeded" to PersonaModelErrorKind.CONTEXT,
            "ordinary parameter error PRIVATE_BODY" to PersonaModelErrorKind.UNKNOWN)) {
            var calls = 0
            val model = service { _, _ -> calls++; AiResult.fail(AiError.Server(400, body)) }
            val failure = runCatching { model.summarize(2, "完整素材") }.exceptionOrNull() as PersonaModelFailure
            assertEquals(expected, failure.kind); assertEquals(1, calls); assertFalse(failure.message.orEmpty().contains("PRIVATE_BODY"))
        }
    }

    @Test fun requestTimeoutIsBoundedAndParentCancellationNeverRetriesOrConsumesPartialText() = runBlocking {
        var timedCalls = 0
        val timingOut = service(timeout = 50) { _, _ -> timedCalls++; awaitCancellation() }
        assertEquals(PersonaModelErrorKind.NETWORK,
            (runCatching { timingOut.analyzeScene(2, "素材") }.exceptionOrNull() as PersonaModelFailure).kind)
        assertEquals(2, timedCalls)
        var cancelledCalls = 0
        val entered = CompletableDeferred<Unit>()
        val cancellable = service { _, _ -> cancelledCalls++; entered.complete(Unit); awaitCancellation() }
        val job = async { cancellable.composeWritingPersona(2, "完整素材") }
        entered.await(); job.cancelAndJoin(); assertTrue(job.isCancelled); assertEquals(1, cancelledCalls)
        val directCancellation = CancellationException("任务代次已改变")
        var directCalls = 0
        val direct = service { _, _ -> directCalls++; throw directCancellation }
        val propagated = runCatching { direct.summarize(2, "素材") }.exceptionOrNull()
        assertTrue(propagated is CancellationException)
        assertTrue(generateSequence(propagated) { it.cause }.any { it === directCancellation }); assertEquals(1, directCalls)
    }

    @Test fun fingerprintsIncludeModeInputHashTaskPromptAndNonSecretModelConfiguration() = runBlocking {
        var configured = endpoint
        val model = CreativePersonaModelService({ configured }, { _, _ -> error("不得发起请求") }, retryDelayMillis = 0)
        suspend fun fp(modelId: Long = 2, system: String = "提示词", key: String = "notes", items: List<String> = listOf("ab", "c"),
            mode: String = "AUTO_ABSTRACT", inputHash: String = "") = model.checkpointFingerprint(modelId, system, key, items, mode, inputHash)
        val original = fp()
        assertEquals(64, original.length); assertEquals(original, fp())
        assertNotEquals(original, fp(modelId = 3)); assertNotEquals(original, fp(system = "不同提示词"))
        assertNotEquals(original, fp(key = "writing")); assertNotEquals(original, fp(items = listOf("a", "bc")))
        assertNotEquals(original, fp(mode = "CONFIRMED_SUMMARY")); assertNotEquals(original, fp(inputHash = "new-source"))
        for (changed in listOf(endpoint.copy(modelName = "other"), endpoint.copy(contextWindow = 65_536), endpoint.copy(maxTokens = 4_096),
            endpoint.copy(apiType = ApiType.RESPONSES), endpoint.copy(provider = endpoint.provider.copy(baseUrl = "https://another.invalid")))) {
            configured = changed; assertNotEquals(original, fp())
        }
        configured = endpoint.copy(maxTokens = -1, apiKey = "NEVER_HASH_SECRET")
        assertEquals(original, fp()); assertEquals(endpoint.contextWindow, model.contextBudget(2).window); model.checkModel(2)
    }
}
