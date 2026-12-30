package com.lianwenqi.app.agent.ui

import com.lianwenqi.app.agent.data.entity.*
import com.lianwenqi.app.agent.preview.AgentContentPreview
import com.lianwenqi.app.agent.preview.AgentContentPreviewCodec
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class AgentInteractionRegressionTest {
    private fun answer(id: Long, task: Long) = AgentMessage(
        id = id, sessionId = 1, taskId = task, sequence = id,
        role = AgentMessageRole.ASSISTANT, kind = AgentMessageKind.FINAL_ANSWER, content = "完成"
    )
    private fun preview(id: Long, task: Long, chapter: Long?, title: String = "第一章", type: String = "CONTENT") =
        answer(id, task).copy(kind = AgentMessageKind.CONTENT_PREVIEW,
            content = AgentContentPreviewCodec.encode(AgentContentPreview(type, title, "正文$id", chapter)))

    @Test fun repeatedChapterAcrossTasksKeepsOnlyNewestButton() {
        val replies = listOf(answer(4, 1), answer(8, 2), answer(12, 3))
        val result = agentPreviewsByReply(listOf(preview(3, 1, 9), preview(7, 2, 9), preview(11, 3, 9)) + replies, replies)
        assertEquals(listOf(11L), result.values.flatten().map { it.messageId })
    }

    @Test fun chaptersWithSameTitleAndOtherPreviewTypesRemainSeparate() {
        val reply = answer(10, 1)
        val result = agentPreviewsByReply(listOf(preview(1, 1, 9), preview(2, 1, 10),
            preview(3, 1, 9, type = "SYNOPSIS"), reply), listOf(reply))
        assertEquals(listOf(1L, 2L, 3L), result[reply.id]?.map { it.messageId })
    }

    @Test fun legacyChapterDedupUsesTaskAndTitle() {
        val reply = answer(10, 1)
        val result = agentPreviewsByReply(listOf(preview(1, 1, null), preview(2, 1, null),
            preview(3, 1, null, "第二章"), reply), listOf(reply))
        assertEquals(listOf(2L, 3L), result[reply.id]?.map { it.messageId })
    }

    @Test fun unfinishedOrHiddenNewVersionDoesNotSwallowExistingChapter() {
        val reply = answer(4, 1)
        val result = agentPreviewsByReply(listOf(preview(3, 1, 9), preview(7, 2, 9), reply), listOf(reply))
        assertEquals(listOf(3L), result.values.flatten().map { it.messageId })
    }

    @Test fun emptyToolCallsStillHaveExpandableEvidence() {
        val task = AgentTask(id = 1, sessionId = 1, userGoal = "生成", status = AgentTaskStatus.RUNNING, currentNodeId = 1)
        val tool = AgentToolExecution(id = 1, taskId = 1, nodeId = 1, toolName = "get_book", status = AgentToolStatus.RUNNING)
        val item = buildAgentActivityPresentation(task = task, tools = listOf(tool)).items.single()
        assertEquals("get_book", item.details.single { it.first == "工具" }.second)
        assertEquals("{}", item.details.single { it.first == "参数" }.second)
        assertEquals("等待工具返回", item.details.single { it.first == "结果" }.second)
    }

    @Test fun generationShowsActualCompletePromptWhileRunning() {
        val longPrompt = "上下文".repeat(20_000) + "末尾标记"
        val result = buildJsonObject {
            putJsonObject("generationRequest") {
                put("model", "test-model")
                put("systemPrompt", "系统指令")
                putJsonArray("turns") { add(buildJsonObject { put("role", "USER"); put("content", longPrompt) }) }
            }
        }.toString()
        val task = AgentTask(id = 1, sessionId = 1, userGoal = "生成", status = AgentTaskStatus.RUNNING, currentNodeId = 1)
        val tool = AgentToolExecution(id = 1, taskId = 1, nodeId = 1, toolName = "generate_chapter_content",
            status = AgentToolStatus.RUNNING, resultJson = result)
        val presentation = buildAgentActivityPresentation(task = task, tools = listOf(tool))
        assertEquals("Agent 正在调用生文模型", presentation.title)
        val item = presentation.items.single()
        assertEquals(AgentActivityKind.GENERATION, item.kind)
        assertEquals(longPrompt, item.details.single { it.first.contains("消息 1") }.second)
        assertEquals("系统指令", item.details.single { it.first.contains("系统指令") }.second)
        assertEquals("生文模型调用完成", buildAgentActivityPresentation(task = task.copy(status = AgentTaskStatus.COMPLETED),
            tools = listOf(tool.copy(status = AgentToolStatus.SUCCEEDED))).items.single().title)
    }

    @Test fun detailChunksPreserveLongSingleLinesNewlinesAndEmoji() {
        val value = "首段\n" + "x".repeat(7_996) + "😀" + "尾段\n".repeat(10_000)
        val chunks = agentActivityDetailChunks(value)
        assertTrue(chunks.size > 1)
        assertEquals(value, chunks.joinToString(""))
        assertTrue(chunks.all { it.length <= 8_000 })
        assertTrue(chunks.none { Character.isHighSurrogate(it.last()) || Character.isLowSurrogate(it.first()) })
    }
}
