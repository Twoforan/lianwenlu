package com.lianwenqi.app.agent.ui

import com.lianwenqi.app.agent.data.entity.AgentMessage
import com.lianwenqi.app.agent.data.entity.AgentMessageKind
import com.lianwenqi.app.agent.data.entity.AgentMessageRole
import com.lianwenqi.app.agent.data.entity.AgentTask
import com.lianwenqi.app.agent.data.entity.AgentTaskStatus
import org.junit.Assert.assertEquals
import org.junit.Test

/** 同一次提问的重新生成是备选版本，不应作为额外对话轮次展示。 */
class AgentRegenerationMessagesTest {
    @Test
    fun stoppedThenRegeneratedShowsTheUserPromptOnlyOnce() {
        val stopped = task(1, AgentTaskStatus.CANCELLED).copy(errorMessage = AgentTask.USER_ENDED_REASON)
        val retry = task(2, AgentTaskStatus.RUNNING, stopped)
        val original = turn(stopped, "1", "123…")
        val newUser = turn(retry, "1").single()
        val messages = original + newUser

        assertEquals(listOf(newUser), continuousMessages(messages, listOf(stopped, retry), retry))
        assertEquals(original, continuousMessages(messages, listOf(stopped, retry), stopped))
        assertEquals(3, messages.size) // 原版本仍保留，可切回查看。
    }

    @Test
    fun completedThenRegeneratedHidesTheOriginalPromptAndAnswer() {
        val completed = task(1)
        val retry = task(2, AgentTaskStatus.RUNNING, completed)
        val oldTurn = turn(completed, "同一提问", "旧答案")
        val newTurn = turn(retry, "同一提问", "新答案")

        assertEquals(newTurn, continuousMessages(oldTurn + newTurn, listOf(completed, retry), retry))
        assertEquals(oldTurn, continuousMessages(oldTurn + newTurn, listOf(completed, retry), completed))
    }

    @Test
    fun pausedAndPauseRequestedVersionsDoNotLeakIntoTheSelectedVersion() {
        val root = task(1)
        val paused = task(2, AgentTaskStatus.PAUSED, root)
        val pauseRequested = task(3, AgentTaskStatus.RUNNING, root).copy(pauseRequested = true)
        val current = task(4, AgentTaskStatus.RUNNING, paused)
        val turns = listOf(root, paused, pauseRequested, current).flatMap { turn(it, "1", "回复 ${it.id}") }

        assertEquals(turn(current, "1", "回复 4"), continuousMessages(turns, listOf(root, paused, pauseRequested, current), current))
    }

    @Test
    fun editedAndRepeatedlyRegeneratedVersionsKeepOnlyOneVersionPerTurn() {
        val root = task(1)
        val edited = task(2, parent = root)
        val regenerated = task(3, parent = edited)
        val newest = task(4, AgentTaskStatus.RUNNING, regenerated)
        val tasks = listOf(root, edited, regenerated, newest)
        val turns = tasks.flatMap { turn(it, "提问 ${it.id}", "回复 ${it.id}") }

        tasks.forEach { selected ->
            assertEquals(turn(selected, "提问 ${selected.id}", "回复 ${selected.id}"), continuousMessages(turns, tasks, selected))
        }
    }

    @Test
    fun independentConversationTurnsSurviveWhenTheirPreviousTurnHasVersions() {
        val first = task(1)
        val firstRetry = task(2, parent = first)
        val second = task(3)
        val thirdStopped = task(4, AgentTaskStatus.CANCELLED).copy(errorMessage = AgentTask.USER_ENDED_REASON)
        val tasks = listOf(first, firstRetry, second, thirdStopped)
        val turns = tasks.flatMap { turn(it, "用户 ${it.id}", "回复 ${it.id}") }
        val expected = turns.filterNot { it.taskId == first.id }

        assertEquals(expected, continuousMessages(turns, tasks, second))
        assertEquals(expected.mapNotNull { it.taskId }.toSet(), selectVisibleAgentTaskIds(tasks, second))
    }

    @Test
    fun noSelectedTaskDefaultsToTheNewestVersionWithoutRevivingStoppedVersions() {
        val old = task(1, AgentTaskStatus.CANCELLED).copy(errorMessage = AgentTask.USER_ENDED_REASON)
        val current = task(2, parent = old)
        val oldTurn = turn(old, "1", "旧答案")
        val newTurn = turn(current, "1", "新答案")

        assertEquals(newTurn, continuousMessages(oldTurn + newTurn, listOf(old, current), null))
    }

    @Test
    fun selectedTaskNotYetInTheRoomTaskListDoesNotShowItsParentAgain() {
        val old = task(1)
        val current = task(2, AgentTaskStatus.RUNNING, old)
        val oldTurn = turn(old, "1", "旧答案")
        val newTurn = turn(current, "1")

        assertEquals(newTurn, continuousMessages(oldTurn + newTurn, listOf(old), current))
        assertEquals(emptyList<AgentMessage>(), continuousMessages(oldTurn, listOf(old), current))
    }

    @Test
    fun sessionMessagesAndDistinctTurnsWithIdenticalTextAreNotDeduplicatedByContent() {
        val first = task(1)
        val second = task(2)
        val sessionNotice = AgentMessage(
            id = 1, sessionId = 9, sequence = 1, role = AgentMessageRole.ASSISTANT,
            kind = AgentMessageKind.NOTICE, content = "会话提示"
        )
        val turns = listOf(sessionNotice) + turn(first, "1", "相同回复") + turn(second, "1", "相同回复")

        assertEquals(turns, continuousMessages(turns, listOf(first, second), second))
    }

    private fun task(id: Long, status: String = AgentTaskStatus.COMPLETED, parent: AgentTask? = null) = AgentTask(
        id = id, sessionId = 9, userGoal = "目标 $id", status = status,
        parentTaskId = parent?.id, rootTaskId = parent?.let { it.rootTaskId ?: it.id },
        createdAt = id, updatedAt = id
    )

    private fun turn(task: AgentTask, prompt: String, answer: String? = null): List<AgentMessage> {
        val user = AgentMessage(
            id = task.id * 10, sessionId = task.sessionId, taskId = task.id,
            role = AgentMessageRole.USER, kind = AgentMessageKind.USER_INPUT,
            content = prompt, sequence = task.id * 10, createdAt = task.id
        )
        return listOf(user) + listOfNotNull(answer?.let {
            user.copy(
                id = user.id + 1, sequence = user.sequence + 1,
                role = AgentMessageRole.ASSISTANT, kind = AgentMessageKind.FINAL_ANSWER, content = it
            )
        })
    }
}
