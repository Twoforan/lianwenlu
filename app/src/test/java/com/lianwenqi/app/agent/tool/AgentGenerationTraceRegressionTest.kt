package com.lianwenqi.app.agent.tool

import com.lianwenqi.app.ai.AiRequest
import com.lianwenqi.app.ai.AiResult
import com.lianwenqi.app.ai.ChapterGenerationRequestSnapshot
import com.lianwenqi.app.ai.ChapterGenerationService
import com.lianwenqi.app.ai.ChatTurn
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.ChatRole
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class AgentGenerationTraceRegressionTest {
    private val chapter = Chapter(id = 11, bookId = 1, title = "第一章", summary = "本章梗概")
    private val context = AgentExecutionContext(sessionId = 1, taskId = 2, runId = 1, bookId = 1)
    private val args = AgentToolArgs(buildJsonObject { put("chapterId", 11) })

    private fun generation(
        send: suspend () -> AiResult = { AiResult.ok("完整生成正文") },
        write: suspend (AgentExecutionContext, Chapter, String) -> AgentGeneratedContentWriteResult,
        preview: (suspend (AgentExecutionContext, Chapter, String) -> Long?)? = null,
        style: String = "文风要求"
    ) = AgentGenerationTools(
        bookOf = { Book(id = 1, title = "测试书") }, chapterOf = { chapter },
        chaptersOf = { listOf(chapter) }, outlineOf = { emptyList() }, volumesOf = { emptyList() },
        volumeSummariesOf = { emptyList() }, styleBlockOf = { style },
        memoryRetrieve = { _, _, _ -> emptyList() }, modelIdOfTask = { 7 },
        summaryWordRange = { 1..100_000 }, contentWordRange = { 1..100_000 },
        generationService = ChapterGenerationService { _, _, _ -> send() },
        writeGeneratedContent = write, onContentSaved = preview
    ).create().single { it.name == "generate_chapter_content" }

    @Test fun fullContentIsSavedOnceAndAtomicPreviewIdIsReused() = runBlocking {
        val text = "正文。".repeat(20_000)
        var writes = 0
        var previewCalls = 0
        val tool = generation(send = { AiResult.ok(text) }, write = { execution, snapshot, generated ->
            writes++
            assertEquals(context, execution)
            assertEquals(chapter, snapshot)
            assertEquals(text, generated)
            AgentGeneratedContentWriteResult(written = true, previewMessageId = 99)
        }, preview = { _, _, _ -> previewCalls++; 100 })
        val result = tool.execute(args, context)
        assertTrue(result.success)
        val payload = Json.parseToJsonElement(result.contentJson).jsonObject
        assertEquals(text, payload.getValue("text").jsonPrimitive.content)
        assertTrue(payload.getValue("written").jsonPrimitive.boolean)
        assertEquals(99L, payload.getValue("previewMessageId").jsonPrimitive.long)
        assertEquals(1, writes)
        assertEquals(0, previewCalls)
    }

    @Test fun failedOrCancelledModelNeverWritesOrCreatesPreview() = runBlocking {
        var writes = 0
        var previews = 0
        for (cancelled in listOf(false, true)) {
            val tool = generation(send = {
                if (cancelled) throw CancellationException("停止") else AiResult.fail("模型请求失败")
            }, write = { _, _, _ -> writes++; AgentGeneratedContentWriteResult(true) },
                preview = { _, _, _ -> previews++; 99 })
            try {
                assertFalse(tool.execute(args, context).success)
                assertFalse(cancelled)
            } catch (_: CancellationException) {
                assertTrue(cancelled)
            }
        }
        assertEquals(0, writes)
        assertEquals(0, previews)
    }

    @Test fun saveConflictRetainsGeneratedTextForInspectionAndDoesNotCreatePreview() = runBlocking {
        var previewCalls = 0
        val tool = generation(write = { _, _, _ -> AgentGeneratedContentWriteResult(false, conflict = true) },
            preview = { _, _, _ -> previewCalls++; 99 })
        val result = tool.execute(args, context)
        assertFalse(result.success)
        assertTrue(result.errorMessage.contains("修改"))
        val payload = Json.parseToJsonElement(result.contentJson).jsonObject
        assertFalse(payload.getValue("written").jsonPrimitive.boolean)
        assertEquals("完整生成正文", payload.getValue("text").jsonPrimitive.content)
        assertEquals(0, previewCalls)
    }

    @Test fun completeRequestSnapshotContainsUncutSystemAndUserMessages() = runBlocking {
        val style = "风格说明".repeat(20_000) + "风格末尾"
        val result = generation(style = style, write = { _, _, _ -> AgentGeneratedContentWriteResult(true) })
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
