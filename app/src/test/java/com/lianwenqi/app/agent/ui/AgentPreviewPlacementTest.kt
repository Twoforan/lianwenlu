package com.lianwenqi.app.agent.ui

import com.lianwenqi.app.agent.data.entity.AgentMessage
import com.lianwenqi.app.agent.data.entity.AgentMessageKind
import com.lianwenqi.app.agent.data.entity.AgentMessageRole
import com.lianwenqi.app.agent.data.entity.AgentTask
import com.lianwenqi.app.agent.data.entity.AgentTaskStatus
import com.lianwenqi.app.agent.preview.AgentContentPreview
import com.lianwenqi.app.agent.preview.AgentContentPreviewCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentPreviewPlacementTest {
    private fun message(id: Long, taskId: Long, kind: String, content: String = "回复") = AgentMessage(
        id = id, sessionId = 1, taskId = taskId, role = AgentMessageRole.ASSISTANT,
        kind = kind, content = content, sequence = id
    )
    private fun preview(id: Long, taskId: Long, title: String) = message(
        id, taskId, AgentMessageKind.CONTENT_PREVIEW,
        AgentContentPreviewCodec.encode(AgentContentPreview("CONTENT", title, "正文内容"))
    )

    @Test fun previewCreatedBeforeAnswerAppearsAfterItsOwnFinalReply() {
        val first = message(3, 10, AgentMessageKind.FINAL_ANSWER)
        val second = message(6, 20, AgentMessageKind.FINAL_ANSWER)
        val result = agentPreviewsByReply(
            listOf(preview(2, 10, "第一章"), first, preview(5, 20, "第二章"), second),
            listOf(first, second)
        )
        assertEquals(listOf(2L), result[first.id]?.map { it.messageId })
        assertEquals("第二章", result[second.id]?.single()?.preview?.title)
    }

    @Test fun hiddenBranchesAndUnfinishedTasksDoNotLeakButtons() {
        val answer = message(8, 30, AgentMessageKind.FINAL_ANSWER)
        val result = agentPreviewsByReply(
            listOf(preview(1, 10, "隐藏分支"), preview(2, 20, "生成中")), listOf(answer)
        )
        assertTrue(result.isEmpty())
    }

    @Test fun interruptedTasksKeepSavedPreviewsWithoutDuplicatingAnsweredOrRunningTasks() {
        val states = listOf(AgentTaskStatus.FAILED, AgentTaskStatus.CANCELLED, AgentTaskStatus.PAUSED,
            AgentTaskStatus.WAITING_CONFIRMATION, AgentTaskStatus.COMPLETED, AgentTaskStatus.RUNNING)
        val tasks = states.mapIndexed { i, state ->
            AgentTask(id = i.toLong() + 1, sessionId = 1, title = state, userGoal = "草稿", status = state)
        }
        val previews = tasks.map { preview(it.id + 100, it.id, it.title) }
        val answer = message(200, 5, AgentMessageKind.FINAL_ANSWER)
        val result = agentUnansweredPreviewsByTask(previews, listOf(answer), tasks)
        assertEquals(setOf(1L, 2L, 3L, 4L), result.keys)
        assertEquals(AgentTaskStatus.FAILED, result[1L]?.single()?.preview?.title)
        assertTrue(agentUnansweredPreviewsByTask(emptyList(), listOf(answer), tasks).isEmpty())
        assertTrue(agentUnansweredPreviewsByTask(previews, emptyList(), emptyList()).isEmpty())
    }

    @Test fun invalidMetadataIsIgnoredAndSeveralPreviewsKeepTheirOrder() {
        val answer = message(10, 30, AgentMessageKind.FINAL_ANSWER)
        val result = agentPreviewsByReply(
            listOf(preview(1, 30, "初稿"), message(2, 30, AgentMessageKind.CONTENT_PREVIEW, "broken"),
                preview(3, 30, "重写稿")), listOf(answer)
        )
        assertEquals(listOf("初稿", "重写稿"), result[10]?.map { it.preview.title })
    }
}
