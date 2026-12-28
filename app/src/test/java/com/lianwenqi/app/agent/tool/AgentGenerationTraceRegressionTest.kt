package com.lianwenqi.app.agent.tool

import com.lianwenqi.app.agent.preview.AgentGenerationAction
import com.lianwenqi.app.agent.preview.SavedAgentContent
import com.lianwenqi.app.ai.AiError
import com.lianwenqi.app.ai.AiRequest
import com.lianwenqi.app.ai.AiResult
import com.lianwenqi.app.ai.ChapterGenerationRequestSnapshot
import com.lianwenqi.app.ai.ChapterGenerationService
import com.lianwenqi.app.ai.ChatTurn
import com.lianwenqi.app.ai.CacheUsage
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.ChatRole
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class AgentGenerationTraceRegressionTest {
    private val chapter = Chapter(id = 11, bookId = 1, title = "第一章", summary = "本章梗概")
    private val context = AgentExecutionContext(sessionId = 1, taskId = 2, runId = 1, bookId = 1)
    private val args = AgentToolArgs(buildJsonObject { put("chapterId", 11) })

    private fun generation(
        send: suspend (((String, String) -> Unit)?) -> AiResult = { AiResult.ok("完整生成正文") },
        preview: suspend (AgentExecutionContext, Chapter, String) -> Long = { _, _, _ -> 99 },
        action: AgentGenerationAction = AgentGenerationAction.PREVIEW,
        style: String = "文风要求",
        toolName: String = "generate_chapter_content",
        traceWriter: suspend (Long, String) -> Unit = { _, _ -> }
    ) = AgentGenerationTools(
        bookOf = { Book(id = 1, title = "测试书") }, chapterOf = { chapter },
        chaptersOf = { listOf(chapter) }, outlineOf = { emptyList() }, volumesOf = { emptyList() },
        volumeSummariesOf = { emptyList() }, styleBlockOf = { style },
        memoryRetrieve = { _, _, _ -> emptyList() }, modelIdOfTask = { 7 },
        summaryWordRange = { 1..100_000 }, contentWordRange = { 1..100_000 },
        generationService = ChapterGenerationService { _, _, onDelta -> send(onDelta) },
        saveGeneratedContentPreview = { execution, snapshot, generated ->
            SavedAgentContent(preview(execution, snapshot, generated), action)
        },
        updateToolExecutionResult = traceWriter
    ).create().single { it.name == toolName }

    @Test fun generationUsageSurvivesSuccessUnknownAndExplicitZeroForBothTools() = runBlocking {
        for (toolName in listOf("generate_chapter_synopsis", "generate_chapter_content")) {
            for (cached in listOf(800, 0, null)) {
                val updates = mutableListOf<String>()
                val result = generation(toolName = toolName,
                    send = { AiResult.ok("完整正文", completionTokens = 200,
                        cacheUsage = CacheUsage(promptTokens = 1000, cachedTokens = cached, usageReported = true)) },
                    traceWriter = { _, json -> updates += json }
                ).execute(args, context.copy(toolExecutionId = 77))
                val payload = Json.parseToJsonElement(result.contentJson).jsonObject
                val usage = payload.getValue("generationUsage").jsonObject
                assertEquals(1000, usage.getValue("promptTokens").jsonPrimitive.int)
                assertEquals(200, usage.getValue("completionTokens").jsonPrimitive.int)
                assertEquals(cached ?: -1, usage.getValue("cachedTokens").jsonPrimitive.int)
                assertEquals(usage, Json.parseToJsonElement(updates.last()).jsonObject.getValue("generationUsage"))
            }
        }
    }

    @Test fun emptyGenerationWithReportedUsageKeepsStatsWithoutCreatingPreview() = runBlocking {
        for (toolName in listOf("generate_chapter_synopsis", "generate_chapter_content")) {
            val updates = mutableListOf<String>()
            val result = generation(toolName = toolName,
                send = { AiResult.ok("   ", completionTokens = 20,
                    cacheUsage = CacheUsage(promptTokens = 1000, cachedTokens = 800, usageReported = true)) },
                preview = { _, _, _ -> fail("Empty output must not create a preview"); 99 },
                traceWriter = { _, json -> updates += json }
            ).execute(args, context.copy(toolExecutionId = 77))
            assertFalse(result.success)
            val payload = Json.parseToJsonElement(result.contentJson).jsonObject
            assertEquals("", payload.getValue("text").jsonPrimitive.content)
            assertEquals(800, payload.getValue("generationUsage").jsonObject.getValue("cachedTokens").jsonPrimitive.int)
            assertFalse(payload.getValue("previewSaved").jsonPrimitive.boolean)
            assertEquals(result.contentJson, updates.last())
        }
    }

    @Test fun failedAndCancelledPreviewSaveKeepsGeneratedUsage() = runBlocking {
        for (cancelled in listOf(false, true)) {
            val updates = mutableListOf<String>()
            val tool = generation(
                send = { AiResult.ok("完整正文", completionTokens = 200,
                    cacheUsage = CacheUsage(promptTokens = 1000, cachedTokens = 800, usageReported = true)) },
                preview = { _, _, _ ->
                    if (cancelled) throw CancellationException("暂停")
                    else throw IllegalStateException("保存失败")
                },
                traceWriter = { _, json -> updates += json }
            )
            try {
                assertFalse(tool.execute(args, context.copy(toolExecutionId = 77)).success)
                assertFalse(cancelled)
            } catch (_: CancellationException) {
                assertTrue(cancelled)
            }
            val payload = Json.parseToJsonElement(updates.last()).jsonObject
            assertEquals(1000, payload.getValue("generationUsage").jsonObject.getValue("promptTokens").jsonPrimitive.int)
            assertEquals(800, payload.getValue("generationUsage").jsonObject.getValue("cachedTokens").jsonPrimitive.int)
        }
    }

    @Test fun fullContentIsSavedOnceAsDraftAndNeverReportedAsWritten() = runBlocking {
        val text = "正文。".repeat(20_000)
        var previewCalls = 0
        val tool = generation(send = { AiResult.ok(text) }, preview = { execution, snapshot, generated ->
            previewCalls++
            assertEquals(context, execution)
            assertEquals(chapter, snapshot)
            assertEquals(text, generated)
            99
        })
        val result = tool.execute(args, context)
        assertTrue(result.success)
        val payload = Json.parseToJsonElement(result.contentJson).jsonObject
        assertEquals(text, payload.getValue("text").jsonPrimitive.content)
        assertFalse(payload.getValue("written").jsonPrimitive.boolean)
        assertTrue(payload.getValue("previewSaved").jsonPrimitive.boolean)
        assertEquals(99L, payload.getValue("previewMessageId").jsonPrimitive.long)
        assertEquals(1, previewCalls)
        assertTrue(payload.getValue("note").jsonPrimitive.content.contains("等待用户"))
        assertFalse(result.summary.contains("已写入章节"))
    }

    @Test fun contentReportsOnlyCommittedAutomaticWritesAndAlwaysKeepsTheDraft() = runBlocking {
        for (action in listOf(AgentGenerationAction.CONFIRM_OVERWRITE, AgentGenerationAction.WRITTEN)) {
            val result = generation(action = action).execute(args, context)
            assertTrue(result.success)
            val payload = Json.parseToJsonElement(result.contentJson).jsonObject
            val written = action == AgentGenerationAction.WRITTEN
            assertEquals(written, payload.getValue("written").jsonPrimitive.boolean)
            assertTrue(payload.getValue("previewSaved").jsonPrimitive.boolean)
            assertEquals(99L, payload.getValue("previewMessageId").jsonPrimitive.long)
            assertEquals(written, result.summary.contains("已写入章节"))
            val note = payload.getValue("note").jsonPrimitive.content
            assertTrue(note.contains(if (written) "已按用户设置写入" else "等待用户确认是否覆盖"))
        }
        val synopsis = generation(toolName = "generate_chapter_synopsis", action = AgentGenerationAction.WRITTEN)
            .execute(args, context)
        assertFalse(Json.parseToJsonElement(synopsis.contentJson).jsonObject.getValue("written").jsonPrimitive.boolean)
    }

    @Test fun successfulSynopsisAndContentKeepReasoningInTheirFullResults() = runBlocking {
        val reasoning = "  完整思考\n".repeat(10_000)
        for (toolName in listOf("generate_chapter_synopsis", "generate_chapter_content")) {
            val updates = mutableListOf<String>()
            val result = generation(
                toolName = toolName,
                send = { AiResult.ok("完整正文", reasoning = reasoning) },
                traceWriter = { _, json -> updates += json },
                preview = { _, _, _ ->
                    val stored = Json.parseToJsonElement(updates.last()).jsonObject
                    assertEquals(reasoning, stored.getValue("reasoning").jsonPrimitive.content)
                    assertFalse(stored.getValue("previewSaved").jsonPrimitive.boolean)
                    99
                }
            ).execute(args, context.copy(toolExecutionId = 77))

            assertTrue(result.success)
            val payload = Json.parseToJsonElement(result.contentJson).jsonObject
            assertEquals("完整正文", payload.getValue("text").jsonPrimitive.content)
            assertEquals(reasoning, payload.getValue("reasoning").jsonPrimitive.content)
            assertFalse(payload.getValue("written").jsonPrimitive.boolean)
            assertEquals(toolName == "generate_chapter_content", payload.getValue("previewSaved").jsonPrimitive.boolean)
        }
    }

    @Test fun interruptedSynopsisAndContentKeepFullPartialTextWithoutCreatingPreview() = runBlocking {
        val text = "  已收到的片段\n\n".repeat(20_000)
        val reasoning = "已收到的思考内容"
        var previewCalls = 0
        for ((toolName, generationType) in listOf(
            "generate_chapter_synopsis" to "SYNOPSIS",
            "generate_chapter_content" to "CONTENT"
        )) {
            val updates = mutableListOf<String>()
            val tool = generation(
                toolName = toolName,
                send = { AiResult.failPartial(
                    AiError.Network(java.io.IOException("连接关闭")),
                    partialContent = text,
                    reasoning = reasoning,
                    truncated = true
                ) },
                preview = { _, _, _ -> previewCalls++; 99 },
                traceWriter = { executionId, json ->
                    assertEquals(77L, executionId)
                    updates += json
                }
            )
            val result = tool.execute(args, context.copy(toolExecutionId = 77))
            assertFalse(result.success)
            assertEquals("网络连接失败", result.errorMessage)
            val payload = Json.parseToJsonElement(result.contentJson).jsonObject
            assertEquals(generationType, payload.getValue("generationType").jsonPrimitive.content)
            assertEquals(text, payload.getValue("text").jsonPrimitive.content)
            assertEquals(reasoning, payload.getValue("reasoning").jsonPrimitive.content)
            assertTrue(payload.getValue("interrupted").jsonPrimitive.boolean)
            assertTrue(payload.getValue("truncated").jsonPrimitive.boolean)
            assertFalse(payload.getValue("written").jsonPrimitive.boolean)
            assertFalse(payload.getValue("previewSaved").jsonPrimitive.boolean)
            assertFalse(payload.containsKey("previewMessageId"))
            assertEquals(result.errorMessage, payload.getValue("errorMessage").jsonPrimitive.content)
            assertTrue(payload.getValue("generationRequest").jsonObject.getValue("turns").jsonArray.isNotEmpty())
            assertEquals(result.contentJson, updates.last())
            assertFalse(result.summary.contains("已生成"))
        }
        assertEquals(0, previewCalls)
        assertEquals("本章梗概", chapter.summary)
        assertEquals("", chapter.content)
    }

    @Test fun streamedFragmentsSurviveThrownModelFailureForBothGenerationTools() = runBlocking {
        var previewCalls = 0
        for (toolName in listOf("generate_chapter_synopsis", "generate_chapter_content")) {
            val tool = generation(
                toolName = toolName,
                send = { onDelta ->
                    onDelta?.invoke("  已收到正文\n", "前半段思考")
                    onDelta?.invoke("后半段正文", "后半段思考")
                    throw java.io.IOException("连接意外关闭")
                },
                preview = { _, _, _ -> previewCalls++; 99 }
            )
            val result = tool.execute(args, context)
            assertFalse(result.success)
            assertEquals("连接意外关闭", result.errorMessage)
            val payload = Json.parseToJsonElement(result.contentJson).jsonObject
            assertEquals("  已收到正文\n后半段正文", payload.getValue("text").jsonPrimitive.content)
            assertEquals("前半段思考后半段思考", payload.getValue("reasoning").jsonPrimitive.content)
            assertTrue(payload.getValue("interrupted").jsonPrimitive.boolean)
        }
        assertEquals(0, previewCalls)
    }

    @Test fun reasoningOnlyFailureRetainsReceivedThoughtWithoutCreatingPreview() = runBlocking {
        for (toolName in listOf("generate_chapter_synopsis", "generate_chapter_content")) {
            val result = generation(
                toolName = toolName,
                send = { AiResult.failPartial(
                    AiError.Network(java.io.IOException("连接关闭")), reasoning = "只有思考的部分产出"
                ) },
                preview = { _, _, _ -> fail("Interrupted reasoning must not create a preview"); 99 }
            ).execute(args, context)
            assertFalse(result.success)
            val payload = Json.parseToJsonElement(result.contentJson).jsonObject
            assertEquals("", payload.getValue("text").jsonPrimitive.content)
            assertEquals("只有思考的部分产出", payload.getValue("reasoning").jsonPrimitive.content)
            assertTrue(payload.getValue("interrupted").jsonPrimitive.boolean)
            assertFalse(payload.getValue("written").jsonPrimitive.boolean)
        }
    }

    @Test fun interruptedOutputTraceIsSavedInNonCancellableContextAfterTaskCancellation() = runBlocking {
        for (toolName in listOf("generate_chapter_synopsis", "generate_chapter_content")) {
            val updates = mutableListOf<String>()
            var partialWrites = 0
            val tool = generation(
                toolName = toolName,
                send = {
                    currentCoroutineContext().cancel(CancellationException("任务暂停"))
                    AiResult.failPartial(
                        AiError.Network(java.io.IOException("连接关闭")), partialContent = "取消前收到的正文"
                    )
                },
                preview = { _, _, _ -> fail("Interrupted output must not create a preview"); 99 },
                traceWriter = { executionId, json ->
                    assertEquals(77L, executionId)
                    val payload = Json.parseToJsonElement(json).jsonObject
                    if (payload["interrupted"]?.jsonPrimitive?.booleanOrNull == true) {
                        assertTrue(currentCoroutineContext()[Job]?.isActive == true)
                        yield()
                        partialWrites++
                    }
                    updates += json
                }
            )
            val job = launch(start = CoroutineStart.UNDISPATCHED) {
                assertFalse(tool.execute(args, context.copy(toolExecutionId = 77)).success)
            }
            job.join()
            assertTrue(job.isCancelled)
            assertEquals(1, partialWrites)
            val payload = Json.parseToJsonElement(updates.last()).jsonObject
            assertEquals("取消前收到的正文", payload.getValue("text").jsonPrimitive.content)
            assertTrue(payload.getValue("interrupted").jsonPrimitive.boolean)
            assertFalse(payload.getValue("previewSaved").jsonPrimitive.boolean)
        }
    }

    @Test fun failedInterruptedTracePersistenceStillReturnsPartialFailureWithoutRetryOrPreview() = runBlocking {
        for (toolName in listOf("generate_chapter_synopsis", "generate_chapter_content")) {
            var sends = 0
            var partialWrites = 0
            val result = generation(
                toolName = toolName,
                send = {
                    sends++
                    AiResult.failPartial(AiError.Network(java.io.IOException("连接关闭")), partialContent = "部分正文")
                },
                preview = { _, _, _ -> fail("Interrupted output must not create a preview"); 99 },
                traceWriter = { _, json ->
                    if (Json.parseToJsonElement(json).jsonObject["interrupted"]?.jsonPrimitive?.booleanOrNull == true) {
                        partialWrites++
                        throw IllegalStateException("执行详情写入失败")
                    }
                }
            ).execute(args, context.copy(toolExecutionId = 77))
            assertFalse(result.success)
            assertEquals("网络连接失败", result.errorMessage)
            assertEquals("部分正文", Json.parseToJsonElement(result.contentJson).jsonObject.getValue("text").jsonPrimitive.content)
            assertEquals(1, sends)
            assertEquals(1, partialWrites)
        }
    }

    @Test fun failedOrCancelledModelNeverWritesOrCreatesPreview() = runBlocking {
        var previews = 0
        for (toolName in listOf("generate_chapter_synopsis", "generate_chapter_content")) {
            for (cancelled in listOf(false, true)) {
                val updates = mutableListOf<String>()
                val tool = generation(toolName = toolName, send = {
                    if (cancelled) throw CancellationException("停止") else AiResult.fail("模型请求失败")
                }, preview = { _, _, _ -> previews++; 99 }, traceWriter = { _, json -> updates += json })
                try {
                    val result = tool.execute(args, context.copy(toolExecutionId = 77))
                    assertFalse(result.success)
                    assertEquals("未知错误：模型请求失败", result.errorMessage)
                    assertEquals("{}", result.contentJson)
                    assertFalse(cancelled)
                } catch (_: CancellationException) {
                    assertTrue(cancelled)
                }
                // 仍只记录请求快照，不制造空的中断产出。
                assertEquals(1, updates.size)
                assertFalse(Json.parseToJsonElement(updates.single()).jsonObject.containsKey("text"))
            }
        }
        assertEquals(0, previews)
    }

    @Test fun failedPreviewPersistenceRetainsFullGeneratedTextWithoutReportingSuccess() = runBlocking {
        var previewCalls = 0
        val reasoning = "预览保存失败前的完整思考"
        val tool = generation(
            send = { AiResult.ok("完整生成正文", reasoning = reasoning) },
            preview = { _, _, _ ->
                previewCalls++
                throw IllegalStateException("草稿存储失败")
            }
        )
        val result = tool.execute(args, context)
        assertFalse(result.success)
        assertEquals("草稿存储失败", result.errorMessage)
        val payload = Json.parseToJsonElement(result.contentJson).jsonObject
        assertFalse(payload.getValue("written").jsonPrimitive.boolean)
        assertFalse(payload.getValue("previewSaved").jsonPrimitive.boolean)
        assertEquals("完整生成正文", payload.getValue("text").jsonPrimitive.content)
        assertEquals(reasoning, payload.getValue("reasoning").jsonPrimitive.content)
        assertEquals(1, previewCalls)
    }

    @Test fun cancelledPreviewPersistenceIsPropagatedAfterSavingTextAndReasoning() = runBlocking {
        val updates = mutableListOf<String>()
        val reasoning = "预览取消前的完整思考"
        val tool = generation(
            send = { AiResult.ok("完整生成正文", reasoning = reasoning) },
            preview = { _, _, _ -> throw CancellationException("已暂停") },
            traceWriter = { _, json -> updates += json }
        )
        try {
            tool.execute(args, context.copy(toolExecutionId = 77))
            fail("Cancellation must not become a successful draft")
        } catch (expected: CancellationException) {
            assertEquals("已暂停", expected.message)
        }
        val stored = Json.parseToJsonElement(updates.last()).jsonObject
        assertEquals("完整生成正文", stored.getValue("text").jsonPrimitive.content)
        assertEquals(reasoning, stored.getValue("reasoning").jsonPrimitive.content)
        assertFalse(stored.getValue("written").jsonPrimitive.boolean)
        assertFalse(stored.getValue("previewSaved").jsonPrimitive.boolean)
    }

    @Test fun invalidPreviewIdentityIsNotReportedAsSaved() = runBlocking {
        val result = generation(preview = { _, _, _ -> 0 }).execute(args, context)
        assertFalse(result.success)
        assertTrue(result.errorMessage.contains("预览消息"))
    }

    @Test fun completeRequestSnapshotContainsUncutSystemAndUserMessages() = runBlocking {
        val style = "风格说明".repeat(20_000) + "风格末尾"
        val result = generation(style = style)
            .execute(args, context)
        val request = Json.parseToJsonElement(result.contentJson).jsonObject.getValue("generationRequest").jsonObject
        val prompt = request.getValue("turns").jsonArray.joinToString("\n") { it.jsonObject.getValue("content").jsonPrimitive.content }
        assertTrue(prompt.contains(style))
        assertTrue(prompt.contains(chapter.summary))
    }

    @Test fun preparedConfigurationIsCapturedBeforeSendingTheSameRequest() = runBlocking {
        var captured: ChapterGenerationRequestSnapshot? = null
        var sent: AiRequest? = null
        val service = ChapterGenerationService(
            prepareRequest = { id, request ->
                assertEquals(7L, id)
                request.copy(model = "configured-model", temperature = 0.7f, maxTokens = 8192,
                    systemPrompt = "配置的系统指令", nonStreaming = true, antiTruncation = true)
            },
            sendToModel = { _, request, _ ->
                assertEquals(request, captured?.request)
                sent = request
                AiResult.ok("正文")
            }
        )
        service.complete(7, listOf(ChatTurn(ChatRole.USER, "写作要求")),
            onRequestPrepared = { captured = it })
        assertEquals("configured-model", sent?.model)
        assertEquals("配置的系统指令", captured?.request?.systemPrompt)
        assertEquals(8192, captured?.request?.maxTokens)
    }

    @Test fun modelContextLimitRetainsSaveMetadataAndNeverChangesFullTrace() {
        val text = "含引号\"和换行\n".repeat(10_000)
        val raw = buildJsonObject {
            put("generationType", "CONTENT"); put("chapterId", 11); put("text", text)
            put("written", true); put("previewSaved", true); put("previewMessageId", 99)
            putJsonObject("generationRequest") { put("systemPrompt", "完整提示".repeat(20_000)) }
        }.toString()
        val result = agentToolResultForModel(raw, 4096)
        assertTrue(result.truncated)
        assertTrue(result.json.length <= 4096)
        val payload = Json.parseToJsonElement(result.json).jsonObject
        assertTrue(payload.getValue("written").jsonPrimitive.boolean)
        assertEquals(99L, payload.getValue("previewMessageId").jsonPrimitive.long)
        assertFalse(payload.containsKey("generationRequest"))
        assertEquals(text, Json.parseToJsonElement(raw).jsonObject.getValue("text").jsonPrimitive.content)
        assertEquals(result, agentToolResultForModel(raw, 4096))
    }
}
