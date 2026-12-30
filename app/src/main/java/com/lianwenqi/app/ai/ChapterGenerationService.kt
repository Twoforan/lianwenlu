package com.lianwenqi.app.ai

import kotlinx.coroutines.CancellationException

/** 生文模型即将发送的安全请求快照；不包含 API Key 或其他凭据。 */
data class ChapterGenerationRequestSnapshot(
    val modelId: Long,
    val request: AiRequest
)

/** 一次生成请求的原始结果（未做字数兜底，供需要自行解析的调用方使用） */
data class ChapterCompletion(
    val text: String = "",
    val promptTokens: Int = PROMPT_TOKENS_UNKNOWN,
    val completionTokens: Int = 0,
    /** null 表示服务端未提供缓存统计 */
    val cachedTokens: Int? = null,
    val errorMessage: String = "",
    /** 已收到的思考内容；请求失败时仍保留，供调用方保存中断草稿。 */
    val reasoning: String = "",
    /** 请求准备时固定的预设与人格正文，日志无需在响应后重新读取配置。 */
    val systemPrompt: String = ""
) {
    val success: Boolean get() = errorMessage.isBlank() && text.isNotBlank()
}

/** 按字数范围处理过的章节生成结果；正文超限时保留完整输出并通过 [over] 标记 */
data class ChapterGenerationResult(
    val text: String = "",
    val over: Boolean = false,
    val under: Boolean = false,
    val promptTokens: Int = PROMPT_TOKENS_UNKNOWN,
    val completionTokens: Int = 0,
    val cachedTokens: Int? = null,
    val errorMessage: String = "",
    /** 已收到的思考内容；请求失败时仍保留，供调用方保存中断草稿。 */
    val reasoning: String = ""
) {
    val success: Boolean get() = errorMessage.isBlank() && text.isNotBlank()
}

/**
 * 章节梗概 / 正文生成的共享入口。
 *
 * 普通 AI 助手与 Agent 工具都通过这里发起模型请求并使用同一套提示词构造、
 * 字数兜底与错误文案，避免两条生成路径行为漂移。
 * 服务不读写聊天会话，也不落库；调用方决定结果如何展示、保存或写入。
 */
class ChapterGenerationService(
    private val prepareRequest: suspend (Long, AiRequest) -> AiRequest = { _, request -> request },
    private val sendToModel: suspend (
        modelId: Long,
        request: AiRequest,
        onDelta: ((String, String) -> Unit)?
    ) -> AiResult
) {

    /** 执行一次已组装好的生成请求；只做模型调用与空结果判定 */
    suspend fun complete(
        modelId: Long,
        turns: List<ChatTurn>,
        onDelta: ((String, String) -> Unit)? = null,
        onRequestPrepared: (suspend (ChapterGenerationRequestSnapshot) -> Unit)? = null,
        purpose: PersonaPurpose = PersonaPurpose.INTERNAL
    ): ChapterCompletion {
        if (modelId <= 0L) {
            return ChapterCompletion(errorMessage = "请先在设置中配置并选择一个模型")
        }
        val content = StringBuilder()
        val reasoning = StringBuilder()
        // 只有调用方请求流式时才包装回调，保持 null 对应非流式的原有语义。
        val collectingDelta = onDelta?.let { callback ->
            { text: String, thought: String ->
                content.append(text)
                reasoning.append(thought)
                callback(text, thought)
            }
        }
        var systemPrompt = ""
        val result = try {
            val request = prepareRequest(modelId, AiRequest(
                turns = turns, model = "", temperature = 0f, maxTokens = 0, personaPurpose = purpose
            ))
            systemPrompt = request.systemPrompt
            onRequestPrepared?.invoke(ChapterGenerationRequestSnapshot(modelId, request))
            sendToModel(
                modelId,
                request,
                collectingDelta
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            return ChapterCompletion(
                systemPrompt = systemPrompt,
                text = content.toString(),
                errorMessage = e.message?.takeIf { it.isNotBlank() } ?: "生成失败",
                reasoning = reasoning.toString()
            )
        }
        // 部分供应商把达到输出上限也报为成功。未续写完整的正文只能作为中断稿保留。
        if (!result.success || (purpose == PersonaPurpose.BODY && result.truncated)) {
            // 抗截断续写可能将部分正文放在 content；普通断流放在 partialContent。
            // 使用最终结果，只有结果未携带片段时才回退到本次请求累积的增量，避免重复拼接。
            return ChapterCompletion(
                systemPrompt = systemPrompt,
                text = result.content.ifEmpty { result.partialContent }.ifEmpty { content.toString() },
                promptTokens = result.storedPromptTokens,
                completionTokens = result.completionTokens,
                cachedTokens = result.cachedTokens,
                errorMessage = result.error?.userMessage?.takeIf { it.isNotBlank() }
                    ?: if (result.truncated) "正文生成已中断" else "生成失败",
                reasoning = result.reasoning.ifEmpty { reasoning.toString() }
            )
        }
        val text = result.content.trim()
        if (text.isBlank()) {
            return ChapterCompletion(
                systemPrompt = systemPrompt,
                errorMessage = "模型返回空内容",
                promptTokens = result.storedPromptTokens,
                completionTokens = result.completionTokens,
                cachedTokens = result.cachedTokens,
                reasoning = result.reasoning.ifEmpty { reasoning.toString() }
            )
        }
        return ChapterCompletion(
            systemPrompt = systemPrompt,
            text = text,
            promptTokens = result.storedPromptTokens,
            completionTokens = result.completionTokens,
            cachedTokens = result.cachedTokens,
            reasoning = result.reasoning.ifEmpty { reasoning.toString() }
        )
    }

    /** 生成章节梗概草稿：提示词与普通生成共用 [buildSummaryTurns] */
    suspend fun generateSynopsis(
        modelId: Long,
        chapterTitle: String,
        instruction: String,
        range: IntRange?,
        styleBlock: String = "",
        referenceBlock: String = "",
        /** 非空时走流式请求，可用于实时显示或保持长连接 */
        onDelta: ((String, String) -> Unit)? = null,
        /** 请求组装完成、发送前回调；快照不含 API Key */
        onRequestPrepared: (suspend (ChapterGenerationRequestSnapshot) -> Unit)? = null
    ): ChapterGenerationResult {
        val turns = buildGenerationPrefixTurns(
            customPrefix = "",
            reference = "",
            styleBlock = styleBlock
        ) + buildSummaryTurns(
            input = instruction,
            range = range,
            referenceBlock = referenceBlock,
            chapterTitle = chapterTitle
        )
        val completion = complete(
            modelId = modelId,
            turns = turns,
            onDelta = onDelta,
            onRequestPrepared = onRequestPrepared,
            purpose = PersonaPurpose.SUMMARY
        )
        if (!completion.success) {
            return ChapterGenerationResult(
                text = completion.text,
                promptTokens = completion.promptTokens,
                completionTokens = completion.completionTokens,
                cachedTokens = completion.cachedTokens,
                errorMessage = completion.errorMessage,
                reasoning = completion.reasoning
            )
        }
        val enforced = enforceWordRange(completion.text, range)
        return ChapterGenerationResult(
            text = enforced.text,
            over = enforced.over,
            under = enforced.under,
            promptTokens = completion.promptTokens,
            completionTokens = completion.completionTokens,
            cachedTokens = completion.cachedTokens,
            reasoning = completion.reasoning
        )
    }

    /** 生成章节正文草稿：提示词与普通生成共用 [buildContentTurns] */
    suspend fun generateContent(
        modelId: Long,
        chapterTitle: String,
        instruction: String,
        summary: String,
        outlineBlock: String,
        memoryBlock: String,
        range: IntRange?,
        styleBlock: String = "",
        /** 非空时走流式请求，可用于实时显示或保持长连接 */
        onDelta: ((String, String) -> Unit)? = null,
        /** 请求组装完成、发送前回调；快照不含 API Key */
        onRequestPrepared: (suspend (ChapterGenerationRequestSnapshot) -> Unit)? = null
    ): ChapterGenerationResult {
        val turns = buildGenerationPrefixTurns(
            customPrefix = "",
            reference = "",
            styleBlock = styleBlock
        ) + buildContentTurns(
            summary = summary,
            outlineSlot = outlineBlock,
            memoryBlock = memoryBlock,
            userInput = instruction,
            range = range,
            chapterTitle = chapterTitle
        )
        val completion = complete(
            modelId = modelId,
            turns = turns,
            onDelta = onDelta,
            onRequestPrepared = onRequestPrepared,
            purpose = PersonaPurpose.BODY
        )
        if (!completion.success) {
            return ChapterGenerationResult(
                text = completion.text,
                promptTokens = completion.promptTokens,
                completionTokens = completion.completionTokens,
                cachedTokens = completion.cachedTokens,
                errorMessage = completion.errorMessage,
                reasoning = completion.reasoning
            )
        }
        val enforced = enforceWordRange(completion.text, range, truncateOverLimit = false)
        return ChapterGenerationResult(
            text = enforced.text,
            over = enforced.over,
            under = enforced.under,
            promptTokens = completion.promptTokens,
            completionTokens = completion.completionTokens,
            cachedTokens = completion.cachedTokens,
            reasoning = completion.reasoning
        )
    }
}
