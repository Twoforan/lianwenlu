package com.lianwenqi.app.agent.ui

import com.lianwenqi.app.agent.data.entity.AgentMessage
import com.lianwenqi.app.agent.data.entity.AgentMessageKind
import com.lianwenqi.app.agent.data.entity.AgentMessageRole
import com.lianwenqi.app.agent.data.entity.AgentTask
import com.lianwenqi.app.agent.data.entity.AgentTaskStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentTaskResumeUiTest {
    @Test
    fun onlyExplicitContinueCommandsResumePausedTasksWithoutNewAttachments() {
        assertTrue(
            shouldResumePausedAgentTask(
                command = " 继续 ",
                taskStatus = AgentTaskStatus.PAUSED,
                pauseRequested = false,
                hasPendingAttachments = false
            )
        )
        assertTrue(
            shouldResumePausedAgentTask(
                command = "继续执行",
                taskStatus = AgentTaskStatus.RUNNING,
                pauseRequested = true,
                hasPendingAttachments = false
            )
        )
        assertFalse(
            shouldResumePausedAgentTask(
                command = "继续",
                taskStatus = AgentTaskStatus.COMPLETED,
                pauseRequested = false,
                hasPendingAttachments = false
            )
        )
        assertFalse(
            shouldResumePausedAgentTask(
                command = "继续",
                taskStatus = AgentTaskStatus.PAUSED,
                pauseRequested = false,
                hasPendingAttachments = true
            )
        )
        assertFalse(
            shouldResumePausedAgentTask(
                command = "继续一下",
                taskStatus = AgentTaskStatus.PAUSED,
                pauseRequested = false,
                hasPendingAttachments = false
            )
        )
    }

    @Test
    fun pausedBranchSnapshotIsPreservedButOnlyShownWhenThatVersionIsSelected() {
        val root = task(id = 1, status = AgentTaskStatus.COMPLETED)
        val current = task(
            id = 2,
            status = AgentTaskStatus.COMPLETED,
            parentTaskId = root.id,
            rootTaskId = root.id
        )
        val paused = task(
            id = 3,
            status = AgentTaskStatus.PAUSED,
            parentTaskId = root.id,
            rootTaskId = root.id,
            userGoal = "暂停分支原始目标"
        )
        val pausedUserMessage = AgentMessage(
            id = 30,
            sessionId = root.sessionId,
            taskId = paused.id,
            role = AgentMessageRole.USER,
            kind = AgentMessageKind.USER_INPUT,
            content = paused.userGoal,
            sequence = 3,
            attachments = "persisted-attachments-json",
            contextSnapshot = "persisted body snapshot"
        )
        val messages = listOf(
            AgentMessage(
                id = 10,
                sessionId = root.sessionId,
                taskId = root.id,
                role = AgentMessageRole.USER,
                kind = AgentMessageKind.USER_INPUT,
                content = root.userGoal,
                sequence = 1
            ),
            AgentMessage(
                id = 20,
                sessionId = root.sessionId,
                taskId = current.id,
                role = AgentMessageRole.USER,
                kind = AgentMessageKind.USER_INPUT,
                content = current.userGoal,
                sequence = 2
            ),
            pausedUserMessage
        )
        val tasks = listOf(root, current, paused)

        val withSelectedBranch = continuousMessages(messages, tasks, current)
        val withNoSelectedTask = continuousMessages(messages, tasks, null)

        assertFalse(withSelectedBranch.any { it.id == pausedUserMessage.id })
        assertEquals(listOf(messages[1]), withSelectedBranch)
        assertEquals(listOf(pausedUserMessage), withNoSelectedTask)
        val visiblePausedMessage = continuousMessages(messages, tasks, paused).single()
        assertEquals(pausedUserMessage, visiblePausedMessage)
        assertEquals(paused.userGoal, visiblePausedMessage.content)
        assertEquals("persisted-attachments-json", visiblePausedMessage.attachments)
        assertEquals("persisted body snapshot", visiblePausedMessage.contextSnapshot)
    }

    @Test
    fun userEndedTaskMessageStaysVisibleWhenAnotherBranchIsCurrent() {
        val current = task(id = 20, status = AgentTaskStatus.COMPLETED)
        val ended = task(
            id = 21,
            status = AgentTaskStatus.CANCELLED,
            userGoal = "已停止响应的原始目标"
        ).copy(errorMessage = AgentTask.USER_ENDED_REASON)
        val endedMessage = AgentMessage(
            id = 210,
            sessionId = ended.sessionId,
            taskId = ended.id,
            role = AgentMessageRole.USER,
            kind = AgentMessageKind.USER_INPUT,
            content = ended.userGoal,
            sequence = 2
        )
        val visible = continuousMessages(
            messages = listOf(
                AgentMessage(
                    id = 200,
                    sessionId = current.sessionId,
                    taskId = current.id,
                    role = AgentMessageRole.USER,
                    kind = AgentMessageKind.USER_INPUT,
                    content = current.userGoal,
                    sequence = 1
                ),
                endedMessage
            ),
            tasks = listOf(current, ended),
            currentTask = current
        )
        assertTrue(visible.any { it.id == endedMessage.id })
    }

    private fun task(
        id: Long,
        status: String,
        parentTaskId: Long? = null,
        rootTaskId: Long? = null,
        userGoal: String = "目标 $id"
    ) = AgentTask(
        id = id,
        sessionId = 9,
        userGoal = userGoal,
        status = status,
        parentTaskId = parentTaskId,
        rootTaskId = rootTaskId,
        createdAt = id,
        updatedAt = id
    )
}
