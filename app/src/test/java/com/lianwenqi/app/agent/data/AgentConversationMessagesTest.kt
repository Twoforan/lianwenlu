package com.lianwenqi.app.agent.data

import com.lianwenqi.app.agent.data.entity.AgentMessage
import com.lianwenqi.app.agent.data.entity.AgentMessageKind
import com.lianwenqi.app.agent.data.entity.AgentMessageRole
import com.lianwenqi.app.agent.data.entity.AgentTask
import com.lianwenqi.app.agent.data.entity.AgentTaskStatus
import org.junit.Assert.assertEquals
import org.junit.Test

/** 只用数据快照验证轮次和版本选择，不依赖 Room、协程或真实模型请求。 */
class AgentConversationMessagesTest {
    @Test
    fun currentHistoryExcludesStoppedPausedAndCompletedVersionsOfTheSameQuestion() {
        val stopped = task(10, status = AgentTaskStatus.CANCELLED)
            .copy(errorMessage = AgentTask.USER_ENDED_REASON)
        val paused = task(11, root = 10, parent = 10, status = AgentTaskStatus.PAUSED)
        val completed = task(12, root = 10, parent = 11)
        val current = task(13, root = 10, parent = 12, status = AgentTaskStatus.RUNNING)
        val earlierRound = task(1)
        val earlierUser = user(1, earlierRound)
        val earlierAnswer = answer(2, earlierRound)
        val messages = listOf(
            earlierUser, earlierAnswer,
            user(10, stopped), answer(11, stopped, "123"),
            user(20, paused), answer(21, paused, "第二版部分结果"),
            user(30, completed), answer(31, completed, "旧版完整结果"),
            user(40, current), answer(41, current, "本轮已有结果")
        )

        assertEquals(
            listOf(earlierUser, earlierAnswer),
            selectAgentHistoryMessages(messages, listOf(completed, earlierRound, current, stopped, paused), current)
        )
    }

    @Test
    fun otherRoundsContributeOnlyTheirLatestQuestionAndAnswerInMessageOrder() {
        val first = task(10)
        val firstNew = task(11, root = 10, parent = 10)
        val second = task(20)
        val secondNew = task(21, root = 20, parent = 20)
        val current = task(30, status = AgentTaskStatus.RUNNING)
        val newFirstUser = user(5, firstNew)
        val newSecondUser = user(7, secondNew)
        val newSecondAnswer = answer(8, secondNew)
        val newFirstAnswer = answer(9, firstNew)
        val plan = answer(10, firstNew).copy(kind = AgentMessageKind.PLAN)
        val preview = answer(11, secondNew).copy(kind = AgentMessageKind.CONTENT_PREVIEW)
        val notice = answer(12, secondNew).copy(kind = AgentMessageKind.NOTICE)
        val messages = listOf(
            user(1, first), answer(2, first), user(3, second), answer(4, second),
            newFirstUser, user(6, current), newSecondUser, newSecondAnswer, newFirstAnswer,
            plan, preview, notice
        )

        assertEquals(
            listOf(newFirstUser, newSecondUser, newSecondAnswer, newFirstAnswer),
            selectAgentHistoryMessages(messages, listOf(secondNew, current, firstNew, second, first), current)
        )
    }

    @Test
    fun preparingANewRoundKeepsThePreviouslySelectedOldVersionAndItsSnapshot() {
        val selected = task(10, status = AgentTaskStatus.PAUSED)
        val newer = task(11, root = 10, parent = 10)
        val otherRound = task(20)
        val selectedUser = user(1, selected).copy(
            attachments = "fixture-attachment-list",
            contextSnapshot = "选中旧版本的冻结上下文"
        )
        val selectedAnswer = answer(2, selected)
        val otherUser = user(5, otherRound)
        val otherAnswer = answer(6, otherRound)
        val messages = listOf(
            selectedUser, selectedAnswer, user(3, newer), answer(4, newer), otherUser, otherAnswer
        )

        // VM 在新任务尚未创建时使用会话投影；上一轮 selected 仍是历史，不能整轮排除。
        assertEquals(
            listOf(selectedUser, selectedAnswer, otherUser, otherAnswer),
            selectAgentConversationMessages(messages, listOf(newer, otherRound, selected), selected)
        )
    }

    @Test
    fun currentTaskCanArriveBeforeTheTaskListWithoutRestoringItsOldVersions() {
        val original = task(10)
        val sibling = task(11, root = 10, parent = 10)
        val current = task(12, root = 10, parent = 11, status = AgentTaskStatus.RUNNING)
        val otherRound = task(1)
        val otherUser = user(1, otherRound)
        val otherAnswer = answer(2, otherRound)
        val currentUser = user(7, current)
        val messages = listOf(
            otherUser, otherAnswer, user(3, original), answer(4, original),
            user(5, sibling), answer(6, sibling), currentUser
        )
        val tasksBeforeCurrentEmission = listOf(original, otherRound, sibling)

        assertEquals(
            listOf(otherUser, otherAnswer, currentUser),
            selectAgentConversationMessages(messages, tasksBeforeCurrentEmission, current)
        )
        assertEquals(
            listOf(otherUser, otherAnswer),
            selectAgentHistoryMessages(messages, tasksBeforeCurrentEmission, current)
        )
    }

    @Test
    fun missingRootRecordDoesNotTurnDescendantsIntoSeparateRounds() {
        val missingRoot = task(10)
        val older = task(11, root = 10, parent = 10)
        val latest = task(12, root = 10, parent = 11)
        val current = task(20, status = AgentTaskStatus.RUNNING)
        val latestUser = user(5, latest)
        val latestAnswer = answer(6, latest)
        val currentUser = user(7, current)
        val messages = listOf(
            user(1, missingRoot), answer(2, missingRoot), user(3, older), answer(4, older),
            latestUser, latestAnswer, currentUser
        )
        val tasksWithoutRoot = listOf(latest, current, older)

        assertEquals(
            listOf(latestUser, latestAnswer, currentUser),
            selectAgentConversationMessages(messages, tasksWithoutRoot, current)
        )
        assertEquals(
            listOf(currentUser),
            selectAgentHistoryMessages(messages, tasksWithoutRoot, latest)
        )
    }

    @Test
    fun equalCreationTimesChooseTheLargerTaskIdRegardlessOfInputOrder() {
        val original = task(10, createdAt = 100)
        val lowerId = task(11, root = 10, parent = 10, createdAt = 200)
        val higherId = task(12, root = 10, parent = 10, createdAt = 200)
        val higherUser = user(5, higherId)
        val higherAnswer = answer(6, higherId)
        val messages = listOf(
            user(1, original), answer(2, original), user(3, lowerId), answer(4, lowerId),
            higherUser, higherAnswer
        )

        assertEquals(
            listOf(higherUser, higherAnswer),
            selectAgentConversationMessages(messages, listOf(higherId, original, lowerId), null)
        )
        assertEquals(
            listOf(higherUser, higherAnswer),
            selectAgentConversationMessages(messages, listOf(lowerId, higherId, original), null)
        )
    }

    @Test
    fun sessionMessagesAndIdenticalQuestionsInIndependentRoundsAreNotDeduplicated() {
        val first = task(10).copy(userGoal = "1")
        val second = task(20).copy(userGoal = "1")
        val current = task(30, status = AgentTaskStatus.RUNNING)
        val sessionUser = user(1, null, "会话级用户消息")
        val sessionNotice = answer(2, null, "会话级系统提示").copy(kind = AgentMessageKind.NOTICE)
        val firstUser = user(3, first)
        val firstAnswer = answer(4, first)
        val secondUser = user(5, second)
        val secondAnswer = answer(6, second)
        val currentUser = user(7, current)
        val messages = listOf(
            sessionUser, sessionNotice, firstUser, firstAnswer, secondUser, secondAnswer, currentUser
        )
        val tasks = listOf(current, second, first)

        assertEquals(messages, selectAgentConversationMessages(messages, tasks, current))
        assertEquals(
            listOf(sessionUser, firstUser, firstAnswer, secondUser, secondAnswer),
            selectAgentHistoryMessages(messages, tasks, current)
        )
    }

    @Test
    fun selectedTaskObjectReplacesItsStaleSnapshotBeforeChoosingOtherFamilies() {
        val selectedRoot = task(10)
        val selected = task(11, root = 10, parent = 10)
        val otherRoot = task(20)
        val otherLatest = task(21, root = 20, parent = 20)
        // 故意构造同 ID 的冲突元数据，确保旧列表对象不会再替其他家族抢占 selected。
        val staleSelected = selected.copy(rootTaskId = 20, parentTaskId = 20)
        val selectedUser = user(3, selected)
        val selectedAnswer = answer(4, selected)
        val otherUser = user(7, otherLatest)
        val otherAnswer = answer(8, otherLatest)
        val messages = listOf(
            user(1, selectedRoot), answer(2, selectedRoot), selectedUser, selectedAnswer,
            user(5, otherRoot), answer(6, otherRoot), otherUser, otherAnswer
        )
        val staleTasks = listOf(otherLatest, staleSelected, selectedRoot, otherRoot)

        assertEquals(
            listOf(selectedUser, selectedAnswer, otherUser, otherAnswer),
            selectAgentConversationMessages(messages, staleTasks, selected)
        )
        assertEquals(
            listOf(otherUser, otherAnswer),
            selectAgentHistoryMessages(messages, staleTasks, selected)
        )
    }

    private fun task(
        id: Long,
        root: Long? = null,
        parent: Long? = null,
        status: String = AgentTaskStatus.COMPLETED,
        createdAt: Long = id
    ) = AgentTask(
        id = id,
        sessionId = 9,
        userGoal = "用户目标 $id",
        status = status,
        parentTaskId = parent,
        rootTaskId = root,
        createdAt = createdAt,
        updatedAt = createdAt
    )

    private fun user(id: Long, task: AgentTask?, content: String = task?.userGoal.orEmpty()) = AgentMessage(
        id = id,
        sessionId = 9,
        taskId = task?.id,
        role = AgentMessageRole.USER,
        kind = AgentMessageKind.USER_INPUT,
        content = content,
        sequence = id,
        createdAt = id
    )

    private fun answer(id: Long, task: AgentTask?, content: String = "Agent 回复 $id") = AgentMessage(
        id = id,
        sessionId = 9,
        taskId = task?.id,
        role = AgentMessageRole.ASSISTANT,
        kind = AgentMessageKind.FINAL_ANSWER,
        content = content,
        sequence = id,
        createdAt = id
    )
}
