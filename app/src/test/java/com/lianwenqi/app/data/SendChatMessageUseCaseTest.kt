package com.lianwenqi.app.data

import com.lianwenqi.app.ai.AiError
import com.lianwenqi.app.ai.AiRequest
import com.lianwenqi.app.ai.AiResult
import com.lianwenqi.app.ai.AiToolCall
import com.lianwenqi.app.ai.ChatTurn
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.ChatMessage
import com.lianwenqi.app.data.entity.ChatRole
import com.lianwenqi.app.data.entity.ContextSnapshot
import com.lianwenqi.app.util.AI_OUTLINE_BEGIN
import com.lianwenqi.app.util.AI_OUTLINE_END
import com.lianwenqi.app.util.AI_TOOL_IMPORT_CHAPTER_NAME
import com.lianwenqi.app.util.AI_TOOL_IMPORT_OUTLINE_NAME
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [SendChatMessageUseCase] 的 JVM 单元测试。
 *
 * 用手写 fake 替换窄接口依赖（[ChatGateway] / [ModelGateway]），
 * 被测的解析逻辑（parseAiOutlineBlocks 等）与提示词常量使用真实实现。
 * 不使用 Mockito / MockK。
 */
class SendChatMessageUseCaseTest {

    // ---------------- 手写 fake ----------------

    /** 对话侧 fake：记录被写入的助手消息与取消的版本标记 */
    private class FakeChatGateway(
        var messages: List<ChatMessage> = emptyList(),
        var context: String = ""
    ) : ChatGateway {
        val savedMessages = mutableListOf<ChatMessage>()
        val deactivatedReplyToIds = mutableListOf<Long>()
        var buildContextCallCount = 0

        override suspend fun getMessages(sessionId: Long): List<ChatMessage> = messages

        override suspend fun buildContext(
            bookIds: List<Long>,
            chapterIds: List<Long>,
            outlineIds: List<Long>,
            contentChapterIds: Set<Long>,
            summaryChapterIds: Set<Long>,
            volumeSummaryIds: List<Long>
        ): String {
            buildContextCallCount++
            return context
        }

        override suspend fun deactivateVariants(replyToId: Long) {
            deactivatedReplyToIds.add(replyToId)
        }

        override suspend fun addMessage(
            sessionId: Long,
            role: ChatRole,
            content: String,
            replyToId: Long,
            variantIndex: Int,
            reasoning: String,
            contextSnapshot: String,
            promptExtra: String,
            promptTokens: Int,
            completionTokens: Int,
            cachedTokens: Int?,
            chapterId: Long,
            promptLog: String,
            attachments: String
        ): Long {
            savedMessages.add(
                ChatMessage(
                    sessionId = sessionId,
                    role = role,
                    content = content,
                    replyToId = replyToId,
                    variantIndex = variantIndex,
                    reasoning = reasoning,
                    contextSnapshot = contextSnapshot,
                    promptExtra = promptExtra,
                    promptTokens = promptTokens,
                    completionTokens = completionTokens,
                    cachedTokens = cachedTokens ?: ChatMessage.CACHE_TOKENS_UNKNOWN,
                    chapterId = chapterId,
                    promptLog = promptLog,
                    attachments = attachments
                )
            )
            return savedMessages.size.toLong()
        }
    }

    /** 模型侧 fake：按预设分片调用 onDelta，再返回预设结果（可选直接抛异常） */
    private class FakeModelGateway(
        var model: AiModel? = null,
        var chunks: List<String> = emptyList(),
        var result: AiResult = AiResult.fail("未设置结果"),
        var throwOnSend: Throwable? = null,
        var reasoningChunks: List<String> = emptyList(),
        var throwAfterChunks: Throwable? = null,
        var resolvedSystemPrompt: String? = null
    ) : ModelGateway {
        var lastRequest: AiRequest? = null

        override suspend fun getModel(id: Long): AiModel? = model

        override suspend fun effectiveSystemPrompt(modelId: Long, fallback: String): String =
            resolvedSystemPrompt ?: (model?.systemPrompt?.takeIf { it.isNotBlank() } ?: fallback)

        override suspend fun sendToModel(
            modelId: Long,
            request: AiRequest,
            onDelta: ((String, String) -> Unit)?
        ): AiResult {
            lastRequest = request
            throwOnSend?.let { throw it }
            chunks.forEach { onDelta?.invoke(it, "") }
            reasoningChunks.forEach { onDelta?.invoke("", it) }
            throwAfterChunks?.let { throw it }
            return result
        }
    }

    // ---------------- 测试数据构造 ----------------

    private fun userMessage(id: Long = 1L, content: String = "你好") =
        ChatMessage(id = id, sessionId = 1L, role = ChatRole.USER, content = content)

    private fun request(
        writeOutlineTool: Boolean = false,
        chapterImportTool: Boolean = false,
        replyToUserId: Long = 0L,
        historyEndId: Long = 1L,
        historyPrefix: String = "",
        historySummary: String = "",
        historyContent: String = "",
        rounds: List<PromptLogRound> = emptyList(),
        stylePrefix: String = "",
        prefixText: String = "",
        referencePrefix: String = "",
        promptExtraOverride: String? = null
    ) = SendChatRequest(
        sessionId = 1L,
        modelId = 1L,
        systemPrompt = "",
        selection = ContextSnapshot(),
        replyToUserId = replyToUserId,
        historyEndId = historyEndId,
        variantIndex = 0,
        writeOutlineTool = writeOutlineTool,
        chapterImportTool = chapterImportTool,
        stylePrefix = stylePrefix,
        prefixText = prefixText,
        referencePrefix = referencePrefix,
        historyPrefix = historyPrefix,
        historySummary = historySummary,
        historyContent = historyContent,
        logContext = PromptLogContext(rounds = rounds),
        promptExtraOverride = promptExtraOverride
    )

    @Test
    fun resolvedPersonaSnapshotIsSentIntactButSuccessAndInterruptedLogsOnlyContainMetadata() = runTest {
        val snapshot = "预设提示词\n\n【你将扮演的人格档案】\nPRIVATE_PERSONA_SENTINEL\n【人格档案结束】"
        for (succeeds in listOf(true, false)) {
            val chat = FakeChatGateway(messages = listOf(userMessage()))
            val model = FakeModelGateway(
                model = AiModel(providerId = 1, name = "fixture", systemPrompt = "模型旧预设"),
                result = if (succeeds) AiResult.ok("回答") else AiResult.fail("连接中断"),
                chunks = if (succeeds) emptyList() else listOf("未完成回答"),
                resolvedSystemPrompt = snapshot
            )
            SendChatMessageUseCase(chat, model)(request().copy(systemPrompt = "备用预设")).toList()
            assertEquals(snapshot, model.lastRequest!!.systemPrompt)
            assertTrue(model.lastRequest!!.systemPromptResolved)
            assertEquals(com.lianwenqi.app.ai.PersonaPurpose.CHAT, model.lastRequest!!.personaPurpose)
            val log = PromptLog.decode(chat.savedMessages.single().promptLog)!!
            assertTrue(log.systemPrompt.startsWith("预设提示词"))
            assertTrue(log.systemPrompt.contains("purpose=CHAT"))
            org.junit.Assert.assertFalse(log.encode().contains("PRIVATE_PERSONA_SENTINEL"))
        }
    }

    // ---------------- 场景 1：正常发送 ----------------

    @Test
    fun normalSend_streamsReplyAndSavesMessage() = runTest {
        // Given：会话里已有一条用户消息，模型将分两个分片流式回复
        val chat = FakeChatGateway(messages = listOf(userMessage(id = 1L, content = "你好")))
        val model = FakeModelGateway(chunks = listOf("你", "好"), result = AiResult.ok("你好"))
        val useCase = SendChatMessageUseCase(chat, model)

        // When：发送消息并收集全部事件
        val events = useCase(request(replyToUserId = 1L)).toList()

        // Then：依次收到流式正文分片与完成事件
        assertEquals(
            listOf(ChatEvent.Chunk("你"), ChatEvent.Chunk("好"), ChatEvent.Done),
            events
        )
        // Then：助手消息以完整正文写库，且归属到该用户消息
        assertEquals(1, chat.savedMessages.size)
        val saved = chat.savedMessages.single()
        assertEquals(ChatRole.ASSISTANT, saved.role)
        assertEquals("你好", saved.content)
        assertEquals(1L, saved.replyToId)
        // Then：插入新版本前先清除旧版本展示标记
        assertEquals(listOf(1L), chat.deactivatedReplyToIds)
    }

    // ---------------- 场景 2：AI 返回工具调用（写大纲） ----------------

    @Test
    fun outlineToolCall_parsesBlocksAndEmitsReady() = runTest {
        // Given：勾选了「写入大纲工具」，AI 回复里带标准大纲标记块
        val outlineText = buildString {
            append("这是给你的人设：\n")
            append(AI_OUTLINE_BEGIN).append('\n')
            append("""{"blocks":[{"type":"人设","name":"主角","fields":[{"key":"姓名","value":"张三"}]}]}""")
            append('\n').append(AI_OUTLINE_END)
        }
        val chat = FakeChatGateway(messages = listOf(userMessage(content = "写个主角人设")))
        val model = FakeModelGateway(result = AiResult.ok(outlineText))
        val useCase = SendChatMessageUseCase(chat, model)

        // When
        val events = useCase(request(writeOutlineTool = true, replyToUserId = 1L)).toList()

        // Then：解析出 1 个大纲区块并通过 OutlineBlocksReady 上报
        // （按代码实际行为：UseCase 只负责解析 + 上报，真正写库由 UI 在用户确认后触发）
        val ready = events.filterIsInstance<ChatEvent.OutlineBlocksReady>().single()
        assertEquals(1, ready.blocks.size)
        val block = ready.blocks.single()
        assertEquals("人设", block.type)
        assertEquals("主角", block.name)
        assertEquals(listOf("姓名" to "张三"), block.fields)
        // Then：AI 正文照常落库，最后以 Done 收尾
        assertEquals(outlineText, chat.savedMessages.single().content)
        assertEquals(ChatEvent.Done, events.last())
    }

    // ---------------- 场景 3：AI 返回畸形 JSON ----------------

    @Test
    fun malformedJson_emitsError_andDoesNotWriteOutline() = runTest {
        // Given：标记存在，但其中的 JSON 非法
        val brokenText = "前言\n$AI_OUTLINE_BEGIN\n{ 这不是合法 JSON }\n$AI_OUTLINE_END"
        val chat = FakeChatGateway(messages = listOf(userMessage(content = "写个人设")))
        val model = FakeModelGateway(result = AiResult.ok(brokenText))
        val useCase = SendChatMessageUseCase(chat, model)

        // When
        val events = useCase(request(writeOutlineTool = true, replyToUserId = 1L)).toList()

        // Then：不再静默吞错 —— 发出 Error 事件，告知用户工具没生效
        val error = events.filterIsInstance<ChatEvent.Error>().single()
        assertTrue(error.message.isNotBlank())
        // Then：绝不写入大纲（不上报 OutlineBlocksReady），且不发 Done
        assertTrue(events.none { it is ChatEvent.OutlineBlocksReady })
        assertTrue(events.none { it is ChatEvent.Done })
        // Then：AI 正文本身仍然落库（工具解析失败不影响正文保存）
        assertEquals(brokenText, chat.savedMessages.single().content)
        assertEquals(1L, error.savedMessageId)
    }

    @Test
    fun malformedNativeToolArguments_reportsSavedAnswerIdForBothImportTools() = runTest {
        for (toolName in listOf(AI_TOOL_IMPORT_OUTLINE_NAME, AI_TOOL_IMPORT_CHAPTER_NAME)) {
            val chat = FakeChatGateway(messages = listOf(userMessage()))
            val model = FakeModelGateway(result = AiResult.ok(
                "已保存的助手回答",
                toolCalls = listOf(AiToolCall(id = "call_1", name = toolName, arguments = "{ malformed"))
            ))

            val events = SendChatMessageUseCase(chat, model)(
                request(writeOutlineTool = true, chapterImportTool = true, replyToUserId = 1L)
            ).toList()

            assertEquals("已保存的助手回答", chat.savedMessages.single().content)
            val error = events.filterIsInstance<ChatEvent.Error>().single()
            assertTrue(error.message.isNotBlank())
            assertEquals(1L, error.savedMessageId)
            assertEquals(error, events.last())
            assertTrue(events.none { it is ChatEvent.Done || it is ChatEvent.OutlineBlocksReady || it is ChatEvent.ChapterBlocksReady })
        }
    }

    // ---------------- 场景 4：AI 请求失败 ----------------

    @Test
    fun requestFailure_emitsErrorEvent_andDoesNotSave() = runTest {
        // Given：模型侧返回失败，且失败原因是有类型的 AiError（网络失败）
        val chat = FakeChatGateway(messages = listOf(userMessage()))
        val model = FakeModelGateway(result = AiResult.fail(AiError.Network(RuntimeException("连接被拒绝"))))
        val useCase = SendChatMessageUseCase(chat, model)

        // When
        val events = useCase(request(replyToUserId = 1L)).toList()

        // Then：收到 Error 事件，展示的是该类型对应的提示文案
        val error = events.filterIsInstance<ChatEvent.Error>().single()
        assertEquals("网络连接失败", error.message)
        // Then：失败时不落库、不发 Done
        assertTrue(chat.savedMessages.isEmpty())
        assertTrue(chat.deactivatedReplyToIds.isEmpty())
        assertEquals(null, error.savedMessageId)
        assertTrue(events.none { it is ChatEvent.Done })
    }

    @Test
    fun partialFailure_savesStreamedBodyAndReasoning_beforeEmittingError() = runTest {
        val chat = FakeChatGateway(messages = listOf(userMessage()))
        val model = FakeModelGateway(
            chunks = listOf("已有", "正文"),
            reasoningChunks = listOf("已有", "思考"),
            result = AiResult.fail(AiError.Network(RuntimeException("连接断开")))
        )

        val events = SendChatMessageUseCase(chat, model)(
            request(replyToUserId = 1L).copy(chapterId = 9L, variantIndex = 3, generationDraftId = "request-checkpoint")
        ).toList()

        val saved = chat.savedMessages.single()
        assertEquals(ChatRole.ASSISTANT, saved.role)
        assertTrue(saved.content.startsWith("【生成中断】网络连接失败"))
        assertTrue(saved.content.endsWith("\n\n已有正文"))
        assertEquals("已有思考", saved.reasoning)
        assertEquals(1L, saved.replyToId)
        assertEquals(3, saved.variantIndex)
        assertEquals(9L, saved.chapterId)
        assertEquals("已有正文", PromptLog.decode(saved.promptLog)?.rawResponse)
        assertEquals("request-checkpoint", PromptLog.decode(saved.promptLog)?.recoveredDraftId)
        val error = events.last() as ChatEvent.Error
        assertEquals("网络连接失败", error.message)
        assertEquals(1L, error.savedMessageId)
        assertTrue(chat.deactivatedReplyToIds.isEmpty())
        assertTrue(events.none { it is ChatEvent.Done || it is ChatEvent.OutlineBlocksReady || it is ChatEvent.ChapterBlocksReady })
    }

    @Test
    fun partialFailure_prefersFinalBodyAndReasoningOverNonEmptyDeltaCache() = runTest {
        val text = "  初稿与续写正文\n"
        val reasoning = "  初稿与续写思考\n"
        for (finalUsesContent in listOf(false, true)) {
            val chat = FakeChatGateway(messages = listOf(userMessage()))
            val partial = AiResult.failPartial(
                AiError.Network(RuntimeException("续写断开")),
                partialContent = if (finalUsesContent) "不应选择的 partialContent" else text,
                reasoning = reasoning
            )
            val model = FakeModelGateway(
                chunks = listOf("只有续写尾段"),
                reasoningChunks = listOf("只有续写思考尾段"),
                result = if (finalUsesContent) partial.copy(content = text) else partial
            )

            val events = SendChatMessageUseCase(chat, model)(request(replyToUserId = 1L)).toList()

            val saved = chat.savedMessages.single()
            assertTrue(saved.content.endsWith("\n\n$text"))
            assertEquals(reasoning, saved.reasoning)
            assertEquals(text, PromptLog.decode(saved.promptLog)?.rawResponse)
            assertEquals(1L, (events.last() as ChatEvent.Error).savedMessageId)
            assertTrue(events.none { it is ChatEvent.Done })
        }
    }

    @Test
    fun reasoningOnlyFailure_savesReasoningWithInterruptedPlaceholder() = runTest {
        val chat = FakeChatGateway(messages = listOf(userMessage()))
        val model = FakeModelGateway(
            reasoningChunks = listOf("尚未输出正文的思考"),
            result = AiResult.fail(AiError.Network(RuntimeException("连接断开")))
        )

        val events = SendChatMessageUseCase(chat, model)(request(replyToUserId = 1L)).toList()

        val saved = chat.savedMessages.single()
        assertTrue(saved.content.startsWith("【生成中断】"))
        assertEquals("尚未输出正文的思考", saved.reasoning)
        assertTrue((events.last() as ChatEvent.Error).savedMessageId != null)
        assertTrue(chat.deactivatedReplyToIds.isEmpty())
    }

    @Test
    fun exceptionAfterChunks_savesReceivedContentAndStillEmitsError() = runTest {
        val chat = FakeChatGateway(messages = listOf(userMessage()))
        val model = FakeModelGateway(
            chunks = listOf("异常前收到的正文"),
            reasoningChunks = listOf("异常前收到的思考"),
            throwAfterChunks = java.net.SocketTimeoutException("读取超时")
        )

        val events = SendChatMessageUseCase(chat, model)(request(replyToUserId = 1L)).toList()

        val saved = chat.savedMessages.single()
        assertTrue(saved.content.endsWith("异常前收到的正文"))
        assertEquals("异常前收到的思考", saved.reasoning)
        assertEquals("请求超时", (events.last() as ChatEvent.Error).message)
        assertTrue(chat.deactivatedReplyToIds.isEmpty())
        assertTrue(events.none { it is ChatEvent.Done })
    }

    @Test
    fun partialFailure_withOldActiveReply_keepsOldVersionAndSavesVisibleStandaloneReply() = runTest {
        val oldReply = assistantMessage(id = 2L, content = "之前完整的成功回答")
        val chat = FakeChatGateway(messages = listOf(userMessage(), oldReply))
        val model = FakeModelGateway(
            chunks = listOf("重新生成中断前的文字"),
            result = AiResult.fail(AiError.Network(RuntimeException("连接断开")))
        )

        val events = SendChatMessageUseCase(chat, model)(
            request(replyToUserId = 1L).copy(variantIndex = 1)
        ).toList()

        assertTrue(chat.deactivatedReplyToIds.isEmpty())
        assertEquals(oldReply, chat.messages.single { it.id == oldReply.id })
        assertTrue(chat.messages.single { it.id == oldReply.id }.active)
        val saved = chat.savedMessages.single()
        assertEquals(0L, saved.replyToId)
        assertTrue(saved.content.endsWith("重新生成中断前的文字"))
        assertTrue((events.last() as ChatEvent.Error).savedMessageId != null)
    }

    @Test
    fun cancellationAfterChunks_propagatesAndDoesNotSavePartialReply() = runTest {
        val chat = FakeChatGateway(messages = listOf(userMessage()))
        val model = FakeModelGateway(
            chunks = listOf("主动停止前的正文"),
            reasoningChunks = listOf("主动停止前的思考"),
            throwAfterChunks = CancellationException("用户停止响应")
        )

        val failure = runCatching {
            SendChatMessageUseCase(chat, model)(request(replyToUserId = 1L)).toList()
        }.exceptionOrNull()

        assertTrue(failure is CancellationException)
        assertTrue(chat.savedMessages.isEmpty())
        assertTrue(chat.deactivatedReplyToIds.isEmpty())
    }

    @Test
    fun partialFailure_withoutDeltas_usesPartialResultWithoutDuplicatingText() = runTest {
        val chat = FakeChatGateway(messages = listOf(userMessage()))
        val model = FakeModelGateway(
            result = AiResult.failPartial(
                AiError.Network(RuntimeException("连接断开")),
                partialContent = "结果中保留的正文",
                reasoning = "结果中保留的思考"
            )
        )

        val events = SendChatMessageUseCase(chat, model)(request(replyToUserId = 1L)).toList()

        val saved = chat.savedMessages.single()
        assertTrue(saved.content.endsWith("\n\n结果中保留的正文"))
        assertEquals("结果中保留的思考", saved.reasoning)
        assertTrue((events.last() as ChatEvent.Error).savedMessageId != null)
    }

    // ---------------- 场景 4 补充：模型侧真正抛异常（验证兜底 + 类型映射） ----------------

    @Test
    fun sendToModelThrows_isConvertedToErrorEvent() = runTest {
        // Given：模型侧直接抛出 SocketTimeoutException（模拟底层硬失败 / 其他 AiClient 实现）
        val chat = FakeChatGateway(messages = listOf(userMessage()))
        val model = FakeModelGateway(throwOnSend = java.net.SocketTimeoutException("读取超时"))
        val useCase = SendChatMessageUseCase(chat, model)

        // When：异常被 UseCase 兜底，不应冲出 Flow 导致崩溃
        val events = useCase(request(replyToUserId = 1L)).toList()

        // Then：收到 Error 事件（超时被映射为 Timeout 类型），而非异常
        val error = events.filterIsInstance<ChatEvent.Error>().single()
        assertEquals("请求超时", error.message)
        // Then：失败时不落库、不发 Done
        assertTrue(chat.savedMessages.isEmpty())
        assertTrue(chat.deactivatedReplyToIds.isEmpty())
        assertEquals(null, error.savedMessageId)
        assertTrue(events.none { it is ChatEvent.Done })
    }

    // ---------------- 场景 5：长期记忆参考资料随用户消息落库 ----------------

    private fun assistantMessage(id: Long, content: String) =
        ChatMessage(id = id, sessionId = 1L, role = ChatRole.ASSISTANT, content = content, replyToId = 1L)

    @Test
    fun memoryReferenceKeptInPromptExtra_isReplayedAsPartOfHistory() = runTest {
        val memory = "【长期记忆·本书相关正文片段】\n片段1：旧桥段"
        val history = listOf(
            ChatMessage(
                id = 1L, sessionId = 1L, role = ChatRole.USER,
                content = "继续写", promptExtra = memory
            )
        )
        val chat = FakeChatGateway(messages = history)
        val model = FakeModelGateway(result = AiResult.ok("好的"))
        SendChatMessageUseCase(chat, model)(request(replyToUserId = 1L, historyEndId = 1L)).toList()

        val turns = model.lastRequest!!.turns
        assertEquals(listOf(ChatRole.USER), turns.map { it.role })
        // 检索结果作为历史对话的一部分随用户消息发送（与落库时逐字节一致），
        // 且置于用户指令之前，保证本轮最后一句话仍是用户的要求
        assertEquals("$memory\n\n继续写", turns.single().content)
    }

    @Test
    fun plainSend_emptyPromptExtraOverrideOmitsOldSummaryButKeepsCurrentTextAndReferences() = runTest {
        val oldHiddenSummary = "【旧自动梗概】不应再次发送的内容"
        val currentText = "请从这里继续写"
        val reference = "【参考资料】本轮需要保留的材料"
        val chat = FakeChatGateway(
            messages = listOf(
                ChatMessage(
                    id = 1L,
                    sessionId = 1L,
                    role = ChatRole.USER,
                    content = currentText,
                    promptExtra = oldHiddenSummary
                )
            )
        )
        val model = FakeModelGateway(result = AiResult.ok("好的"))

        SendChatMessageUseCase(chat, model)(
            request(
                replyToUserId = 1L,
                historyEndId = 1L,
                referencePrefix = reference,
                promptExtraOverride = ""
            )
        ).toList()

        val turns = model.lastRequest!!.turns
        assertEquals(ChatRole.USER, turns.last().role)
        assertEquals(currentText, turns.last().content)
        assertTrue(turns.any { it.role == ChatRole.SYSTEM && it.content.contains(reference) })
        assertTrue(turns.none { it.content.contains(oldHiddenSummary) })
    }

    @Test
    fun plainSendAfterGeneration_replaysSnapshotWithoutOtherChapterContext() = runTest {
        val chapterId = 41L
        val generatedPrompt = "上一轮生成时的原始提示词"
        val generatedSummary = "生成时保存的梗概快照"
        val oldUserExtra = "【旧用户隐藏梗概】不得从 promptExtra 重放"
        val generationReference = "【生成资料】仅供上一轮生成"
        val currentText = "本轮普通用户文字"
        val currentAutoSummary = "【当前自动梗概】不应读入本轮"
        val currentReference = "【参考资料】本轮仍需保留"
        val currentId = 4L
        val messages = listOf(
            ChatMessage(
                id = 1L,
                sessionId = 1L,
                role = ChatRole.USER,
                content = HistoryReplay.CONTENT_LABEL + "\n" + generatedPrompt,
                promptExtra = "$oldUserExtra\n$generationReference",
                chapterId = chapterId
            ),
            ChatMessage(
                id = 2L,
                sessionId = 1L,
                role = ChatRole.ASSISTANT,
                content = "同章 AI 正文",
                replyToId = 1L,
                chapterId = chapterId,
                promptLog = PromptLog(summary = generatedSummary).encode()
            ),
            ChatMessage(
                id = 3L,
                sessionId = 1L,
                role = ChatRole.USER,
                content = "另一章的用户消息",
                promptExtra = "另一章的隐藏梗概",
                chapterId = chapterId + 1L
            ),
            ChatMessage(
                id = currentId,
                sessionId = 1L,
                role = ChatRole.USER,
                content = currentText,
                promptExtra = currentAutoSummary,
                chapterId = chapterId
            )
        )
        val picked = HistoryPrefix.pick(
            messages,
            cutoffExclusive = currentId,
            aiOn = true,
            userOn = true,
            chapterId = chapterId
        )
        assertEquals(listOf(1L, 2L), picked.map { it.id })
        val chapterHistory = HistoryReplay.forChapter(picked)
        val historyTurns = chapterHistory.map { ChatTurn(it.role, it.content) }
        val expectedGeneratedTurn = "【本章梗概】\n$generatedSummary\n\n$generatedPrompt"
        assertEquals(expectedGeneratedTurn, chapterHistory.first().content)
        assertTrue(chapterHistory.all { it.promptExtra.isEmpty() })
        val chat = FakeChatGateway(messages = messages)
        val model = FakeModelGateway(result = AiResult.ok("好的"))

        SendChatMessageUseCase(chat, model)(
            request(
                replyToUserId = currentId,
                historyEndId = currentId,
                referencePrefix = currentReference,
                promptExtraOverride = ""
            ).copy(historyTurns = historyTurns)
        ).toList()

        val turns = model.lastRequest!!.turns
        assertEquals(
            listOf(ChatRole.SYSTEM, ChatRole.USER, ChatRole.ASSISTANT, ChatRole.USER),
            turns.map { it.role }
        )
        assertTrue(turns[0].content.contains(currentReference))
        assertEquals(expectedGeneratedTurn, turns[1].content)
        assertEquals("同章 AI 正文", turns[2].content)
        assertEquals(currentText, turns[3].content)
        assertTrue(turns.none { turn ->
            listOf(
                oldUserExtra, generationReference, "另一章的用户消息", "另一章的隐藏梗概",
                currentAutoSummary, HistoryReplay.CONTENT_LABEL
            ).any { forbidden -> turn.content.contains(forbidden) }
        })
    }

    // ---------------- 场景 6：历史统一以「历史对话前缀」System 块注入 ----------------

    @Test
    fun historyEndingWithAssistant_appendsContinueUserTurn() = runTest {
        // 历史以助手消息结尾（编辑回答后继续）：历史对话块携带它，末尾补一句「继续」的指令
        val chat = FakeChatGateway(messages = listOf(assistantMessage(id = 1L, content = "上文回答")))
        val model = FakeModelGateway(result = AiResult.ok("好的"))
        SendChatMessageUseCase(chat, model)(
            request(
                replyToUserId = 0L,
                historyEndId = 1L,
                historyPrefix = "【历史对话】\nAI：上文回答"
            )
        ).toList()

        val turns = model.lastRequest!!.turns
        assertEquals(listOf(ChatRole.SYSTEM, ChatRole.USER), turns.map { it.role })
        assertTrue(turns[0].content.contains("上文回答"))
        assertEquals("请基于以上内容继续往下写。", turns.last().content)
    }

    @Test
    fun historyPrefix_isSentAsSystemBlockBeforeUserInput() = runTest {
        // 历史不再逐条作为对话轮次发送：只保留一个 System「历史对话」块 + 本轮真实的用户输入，
        // 这样与生成路径逐字节同构，两种请求可共享同一段服务端前缀缓存
        val chat = FakeChatGateway(
            messages = listOf(
                userMessage(id = 1L, content = "写第一章"),
                ChatMessage(id = 2L, sessionId = 1L, role = ChatRole.ASSISTANT, content = "最终版", replyToId = 1L, variantIndex = 2, active = true),
                userMessage(id = 5L, content = "继续写第二章")
            )
        )
        val model = FakeModelGateway(result = AiResult.ok("好的"))
        val history = "【历史对话】\n用户：写第一章\nAI：最终版"
        SendChatMessageUseCase(chat, model)(
            request(replyToUserId = 5L, historyEndId = 5L, historyPrefix = history)
        ).toList()

        val turns = model.lastRequest!!.turns
        assertEquals(listOf(ChatRole.SYSTEM, ChatRole.USER), turns.map { it.role })
        assertTrue(turns[0].content.contains("用户：写第一章"))
        assertTrue(turns[0].content.contains("AI：最终版"))
        assertEquals("继续写第二章", turns.last().content)
    }

    // ---------------- 场景 7：提示词日志与实际注入内容一致 ----------------

    @Test
    fun promptLog_replaysInjectedHistoryBlocks() = runTest {
        val chat = FakeChatGateway(messages = listOf(userMessage(id = 1L, content = "你好")))
        val model = FakeModelGateway(result = AiResult.ok("好的"))
        val historyBody = "用户：上一问"
        SendChatMessageUseCase(chat, model)(
            request(
                replyToUserId = 1L,
                historyPrefix = "【历史对话】\n$historyBody",
                historySummary = "【章节】第1章\n梗概：旧梗概",
                historyContent = "【章节】第1章\n正文：旧正文",
                rounds = listOf(PromptLogRound(user = "上一问", assistant = "上一答"))
            )
        ).toList()

        val log = PromptLog.decode(chat.savedMessages.single().promptLog)!!
        assertEquals("【章节】第1章\n梗概：旧梗概", log.historySummary)
        assertEquals("【章节】第1章\n正文：旧正文", log.historyContent)
        assertEquals("【历史对话】\n$historyBody", log.historyDialogue)
        assertEquals(listOf(PromptLogRound(user = "上一问", assistant = "上一答")), log.rounds)
        // 日志里的历史块与实际发送的 System 块逐字一致
        assertEquals(log.historyDialogue, model.lastRequest!!.turns[0].content)
    }

    @Test
    fun allHistoryOff_sendsNoHistoryBlock() = runTest {
        val chat = FakeChatGateway(messages = listOf(userMessage(id = 1L, content = "你好")))
        val model = FakeModelGateway(result = AiResult.ok("好的"))
        SendChatMessageUseCase(chat, model)(request(replyToUserId = 1L)).toList()

        val turns = model.lastRequest!!.turns
        assertEquals(listOf(ChatRole.USER), turns.map { it.role })
        val log = PromptLog.decode(chat.savedMessages.single().promptLog)!!
        assertTrue(log.historySummary.isBlank())
        assertTrue(log.historyContent.isBlank())
        assertTrue(log.historyDialogue.isBlank())
        assertTrue(log.rounds.isEmpty())
    }

    // ---------------- 场景 8：动态历史对话块排在稳定前缀之后 ----------------

    @Test
    fun historyBlock_isPlacedAfterStablePrefix_beforeUserTurn() = runTest {
        val chat = FakeChatGateway(messages = listOf(userMessage(id = 1L, content = "本轮输入")))
        val model = FakeModelGateway(result = AiResult.ok("好的"))
        SendChatMessageUseCase(chat, model)(
            request(
                replyToUserId = 1L,
                stylePrefix = "文风约束",
                prefixText = "自定义前缀",
                referencePrefix = "参考资料",
                historyPrefix = "【历史对话】\n用户：上一问"
            )
        ).toList()

        val turns = model.lastRequest!!.turns
        assertEquals(
            listOf(ChatRole.SYSTEM, ChatRole.SYSTEM, ChatRole.SYSTEM, ChatRole.SYSTEM, ChatRole.USER),
            turns.map { it.role }
        )
        assertEquals("文风约束", turns[0].content)
        assertEquals("自定义前缀", turns[1].content)
        assertTrue(turns[2].content.contains("参考资料"))
        assertEquals("【历史对话】\n用户：上一问", turns[3].content)
        assertEquals("本轮输入", turns[4].content)
    }
}
