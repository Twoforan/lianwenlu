package com.lianwenqi.app.agent.ui

import android.graphics.Bitmap
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.agent.data.AgentNodeSpec
import com.lianwenqi.app.agent.data.entity.AgentMessageKind
import com.lianwenqi.app.agent.data.entity.AgentMessageRole
import com.lianwenqi.app.agent.data.entity.AgentModelRequestStatus
import com.lianwenqi.app.agent.data.entity.AgentNodeStatus
import com.lianwenqi.app.agent.data.entity.AgentNodeType
import com.lianwenqi.app.agent.data.entity.AgentTask
import com.lianwenqi.app.agent.data.entity.AgentTaskStatus
import com.lianwenqi.app.agent.data.entity.AgentToolStatus
import com.lianwenqi.app.agent.data.entity.AgentWorkMode
import com.lianwenqi.app.appContainer
import com.lianwenqi.app.ui.theme.LianWenQiTheme
import java.io.File
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Exercises the real Room -> AgentChatViewModel -> AgentChatScreen activity timeline.
 * Fixtures are paused or waiting on a clarification, so opening the screen never schedules
 * execution or sends a provider request. No book or configured model is created.
 */
@RunWith(AndroidJUnit4::class)
class AgentActivityScreenTest {
    @get:Rule val compose = createComposeRule()

    private val container get() = InstrumentationRegistry.getInstrumentation().targetContext.appContainer
    private var originalLastSessionId: Long? = null
    private var testSessionId = 0L
    private val showScreen = mutableStateOf(true)
    private var screenMounted = false

    @Before
    fun createTemporarySession() = runBlocking {
        originalLastSessionId = container.prefs.agentLastSessionId.first()
        val marker = UUID.randomUUID().toString().take(8)
        testSessionId = container.agentSessionRepository.createSession(
            title = "运行时间线集成测试-$marker"
        )
    }

    @After
    fun removeOnlyOwnedSessionAndRestoreLastSessionPreference() {
        try {
            if (screenMounted) {
                compose.runOnIdle { showScreen.value = false }
                compose.waitForIdle()
            }
        } finally {
            runBlocking {
                try {
                    if (testSessionId > 0L) {
                        container.agentSessionRepository.deleteSession(testSessionId)
                    }
                } finally {
                    originalLastSessionId?.let { container.prefs.setAgentLastSessionId(it) }
                }
            }
        }
    }

    @Test
    fun pausedAutoTaskShowsRealToolAndModelStagesWithoutFinalReply() = runBlocking {
        val marker = UUID.randomUUID().toString().take(8)
        val runId = "activity-screen-$marker"
        val goal = "临时集成任务：检查暂停后的运行时间线。"
        val taskId = createTask(
            title = "暂停态运行时间线-$marker",
            goal = goal,
            status = AgentTaskStatus.PAUSED
        )
        val taskDao = container.database.agentTaskDao()
        val nodes = container.agentExecutionNodeRepository
        val nodeIds = nodes.createNodes(
            taskId = taskId,
            specs = listOf(
                AgentNodeSpec(
                    nodeKey = "$runId:step_001",
                    nodeType = AgentNodeType.SEARCH_CHAPTER,
                    title = "读取临时章节-$marker",
                    description = "集成测试中的只读步骤",
                    inputJson = """{"runId":"$runId","stepId":"step_001"}"""
                ),
                AgentNodeSpec(
                    nodeKey = "$runId:step_002",
                    nodeType = AgentNodeType.ANALYZE_RESULT,
                    title = "暂停后的待续步骤-$marker",
                    description = "任务保持暂停，不会执行此节点",
                    inputJson = """{"runId":"$runId","stepId":"step_002"}"""
                )
            ),
            startSequence = 0
        )
        val toolNodeId = nodeIds[0]
        val pausedNodeId = nodeIds[1]
        nodes.updateStatus(toolNodeId, AgentNodeStatus.RUNNING)

        val modelRequests = container.agentModelRequestRepository
        val toolRequest = modelRequests.begin(
            taskId = taskId,
            nodeId = toolNodeId,
            runId = runId,
            round = 0,
            modelId = 0L,
            modelName = "本地集成模型-A-$marker"
        )
        modelRequests.succeed(
            id = toolRequest.id,
            latencyMs = 31,
            responseChars = 48,
            toolCallCount = 1
        )
        delay(3)

        val displayToolName = "真实工具阶段-$marker"
        val toolRepository = container.agentToolExecutionRepository
        val toolId = toolRepository.createExecution(
            taskId = taskId,
            nodeId = toolNodeId,
            toolName = "fixture_read_chapter_$marker",
            toolDisplayName = displayToolName,
            argumentsJson = """{"fixture":"$marker"}""",
            idempotencyKey = "activity-screen:$marker"
        )
        toolRepository.start(toolId)
        toolRepository.succeed(
            executionId = toolId,
            resultJson = """{"summary":"只保存在临时 Room 测试数据中"}""",
            durationMs = 17
        )
        modelRequests.markApplied(toolRequest.id)
        delay(3)

        val finalRequest = modelRequests.begin(
            taskId = taskId,
            nodeId = toolNodeId,
            runId = runId,
            round = 1,
            modelId = 0L,
            modelName = "本地集成模型-B-$marker"
        )
        modelRequests.succeed(
            id = finalRequest.id,
            latencyMs = 23,
            responseChars = 56,
            toolCallCount = 0
        )
        nodes.updateStatus(
            nodeId = toolNodeId,
            status = AgentNodeStatus.COMPLETED,
            outputJson = """{"stepId":"step_001","result":"本地测试结果已保存"}"""
        )
        modelRequests.markApplied(finalRequest.id)
        nodes.updateStatus(
            nodeId = pausedNodeId,
            status = AgentNodeStatus.WAITING,
            errorMessage = "用户暂停"
        )
        taskDao.updateTask(
            requireNotNull(taskDao.getTask(taskId)).copy(
                currentNodeId = pausedNodeId,
                executionRunId = runId,
                executionCursor = 1,
                startedAt = System.currentTimeMillis(),
                executionAttempt = 1,
                updatedAt = System.currentTimeMillis()
            )
        )

        mountScreen()
        waitForTag("agent_activity_timeline")
        compose.onNodeWithText(goal, useUnmergedTree = true)
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("agent_activity_timeline", useUnmergedTree = true)
            .performScrollTo().assertIsDisplayed()
        val finalAnswers = container.agentSessionRepository.getMessages(testSessionId)
            .filter { it.taskId == taskId && it.kind == AgentMessageKind.FINAL_ANSWER }
        assertTrue("paused fixture must not contain a final answer", finalAnswers.isEmpty())
        screenshot("paused-collapsed")
        compose.onNodeWithTag("agent_activity_toggle", useUnmergedTree = true).performClick()
        compose.onNodeWithText("读取临时章节-$marker", substring = true, useUnmergedTree = true)
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("agent_activity_item_tool:$toolId", useUnmergedTree = true)
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("agent_activity_item_model:${toolRequest.id}", useUnmergedTree = true)
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("agent_activity_item_model:${finalRequest.id}", useUnmergedTree = true)
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(displayToolName, substring = true, useUnmergedTree = true)
            .performScrollTo().assertIsDisplayed()
        val completedModelStages = compose.onAllNodesWithText("分析完成", substring = true, useUnmergedTree = true)
            .fetchSemanticsNodes()
        assertTrue("both persisted model requests should appear as completed stages", completedModelStages.size >= 2)
        compose.onNodeWithText(displayToolName, substring = true).performClick()
        compose.onNodeWithText("只保存在临时 Room 测试数据中", substring = true, useUnmergedTree = true)
            .performScrollTo().assertIsDisplayed()
        screenshot("paused-expanded")

        val storedTools = toolRepository.executionsOfTask(taskId)
        val storedRequests = modelRequests.requestsOfTask(taskId)
        assertEquals(AgentToolStatus.SUCCEEDED, storedTools.single().status)
        assertEquals(2, storedRequests.size)
        assertTrue(storedRequests.all { it.status == AgentModelRequestStatus.SUCCEEDED && it.applied })
    }

    @Test
    fun dismissedAutoQuestionCanBeReopenedFromWaitingTimeline() = runBlocking {
        val marker = UUID.randomUUID().toString().take(8)
        val question = "临时集成问题-$marker：本章采用谁的叙述视角？"
        val taskId = createTask(
            title = "等待回答运行时间线-$marker",
            goal = "临时集成任务：等待一个本地问题的回答。",
            status = AgentTaskStatus.WAITING_CONFIRMATION
        )
        container.agentTaskRepository.createClarification(
            taskId = taskId,
            question = question,
            options = listOf("主角视角", "旁观者视角")
        )

        mountScreen()
        waitForText("Agent 需要你补充信息")
        compose.onNode(hasText(question, substring = true) and hasAnyAncestor(hasTestTag("agent-clarification-sheet")))
            .assertIsDisplayed()
        screenshot("clarification-in-agent-chat")
        compose.onNodeWithContentDescription("关闭补充信息").performClick()
        waitForTextGone("Agent 需要你补充信息")

        compose.onNodeWithTag("agent_activity_timeline", useUnmergedTree = true)
            .performScrollTo().assertIsDisplayed()
        screenshot("waiting-question-dismissed")
        compose.onNodeWithTag("agent_activity_status", useUnmergedTree = true)
            .assertTextEquals("等待你的回答")
        compose.onNodeWithTag("agent_activity_pending_action", useUnmergedTree = true)
            .performScrollTo().assertIsDisplayed()
            .performClick()
        waitForText("Agent 需要你补充信息")
        compose.onNode(hasText(question, substring = true) and hasAnyAncestor(hasTestTag("agent-clarification-sheet")))
            .assertIsDisplayed()

        val task = requireNotNull(container.agentTaskRepository.getTask(taskId))
        assertEquals(AgentTaskStatus.WAITING_CONFIRMATION, task.status)
        assertTrue(
            "question fixture must not send a model request",
            container.agentModelRequestRepository.requestsOfTask(taskId).isEmpty()
        )
    }

    private suspend fun createTask(title: String, goal: String, status: String): Long {
        val now = System.currentTimeMillis()
        val taskId = container.database.agentTaskDao().insertTask(
            AgentTask(
                sessionId = testSessionId,
                title = title,
                userGoal = goal,
                status = status,
                workMode = AgentWorkMode.AUTO,
                createdAt = now,
                startedAt = if (status == AgentTaskStatus.PAUSED) now else null,
                updatedAt = now
            )
        )
        container.database.agentDao().setLastTaskId(testSessionId, taskId, now)
        container.agentSessionRepository.addMessage(
            sessionId = testSessionId,
            taskId = taskId,
            role = AgentMessageRole.USER,
            kind = AgentMessageKind.USER_INPUT,
            content = goal
        )
        container.prefs.setAgentLastSessionId(testSessionId)
        return taskId
    }

    private fun mountScreen() {
        compose.setContent {
            LianWenQiTheme(darkTheme = false) {
                if (showScreen.value) AgentChatScreen(onModeChange = {})
            }
        }
        screenMounted = true
    }

    private fun screenshot(name: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val parent = instrumentation.targetContext.filesDir
        val directory = File(parent, "agent-activity-review")
        check(directory.isDirectory || directory.mkdirs())
        val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        try {
            File(directory, "$name.png").outputStream().use {
                assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally {
            bitmap.recycle()
        }
    }

    private fun waitForTag(tag: String) {
        try {
            compose.waitUntil(10_000) {
                compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
        } catch (failure: androidx.compose.ui.test.ComposeTimeoutException) {
            screenshot("missing-$tag")
            throw AssertionError(
                "Missing $tag\n${compose.onRoot(useUnmergedTree = true).printToString()}",
                failure
            )
        }
    }

    private fun waitForText(text: String) {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForTextGone(text: String) {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isEmpty()
        }
    }
}
