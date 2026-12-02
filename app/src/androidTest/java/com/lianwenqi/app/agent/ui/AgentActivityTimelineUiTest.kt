package com.lianwenqi.app.agent.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.ui.theme.AppTypography
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AgentActivityTimelineUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun collapsedTimelineShowsRecentNodesAndExpansionRetainsEveryTool() {
        val items = (1..9).map { index ->
            AgentActivityItem(
                id = "tool-$index", kind = AgentActivityKind.TOOL, title = "读取章节 $index",
                subtitle = "get_chapter", state = AgentActivityState.SUCCEEDED,
                timestamp = index.toLong(), durationMs = 230,
                details = listOf("调用参数" to """{"chapterId":$index}""", "执行结果" to "第 $index 章内容")
            )
        } + AgentActivityItem("thinking", AgentActivityKind.THINKING, "分析工具结果", state = AgentActivityState.RUNNING, timestamp = 10)
        compose.setContent {
            MaterialTheme(typography = AppTypography) {
                var expanded by remember { mutableStateOf(false) }
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
                    AgentActivityTimeline(
                        AgentActivityPresentation("思考中", "已调用 9 次工具 · 正在整理章节线索", AgentActivityState.RUNNING, AgentActivityKind.THINKING, items),
                        expanded, { expanded = !expanded }
                    )
                }
            }
        }
        compose.onNodeWithTag("agent_activity_item_tool-1").assertDoesNotExist()
        compose.onNodeWithTag("agent_activity_item_tool-9").assertExists()
        screenshot("running-collapsed")
        compose.onNodeWithTag("agent_activity_toggle").performClick()
        compose.onNodeWithText("读取章节 1").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithText("第 1 章内容").performScrollTo().assertIsDisplayed()
        screenshot("tool-details")
        compose.onNodeWithTag("agent_activity_item_thinking").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("agent_activity_item_tool-1").assertExists()
        compose.onNodeWithTag("agent_activity_show_all").performScrollTo().performClick()
        compose.onNodeWithTag("agent_activity_item_tool-1").assertDoesNotExist()
    }

    @Test
    fun waitingQuestionKeepsReopenActionVisibleWhenCollapsed() {
        var answerClicks = 0
        val question = AgentActivityItem("question", AgentActivityKind.QUESTION, "询问用户", "这一章希望使用谁的视角？", AgentActivityState.WAITING, 1)
        compose.setContent {
            MaterialTheme(typography = AppTypography) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    AgentActivityTimeline(
                        AgentActivityPresentation("等待你的回答", question.subtitle, AgentActivityState.WAITING, AgentActivityKind.QUESTION, listOf(question)),
                        expanded = false, onToggleExpanded = {}, onAnswerQuestion = { answerClicks++ }
                    )
                }
            }
        }
        compose.onNodeWithTag("agent_activity_status", useUnmergedTree = true).assertTextEquals("等待你的回答")
        compose.onNodeWithTag("agent_activity_pending_action").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(1, answerClicks) }
        screenshot("waiting-question")
    }

    @Test
    fun waitingConfirmationAndCompletedTaskHaveDistinctActions() {
        var confirmClicks = 0
        val state = mutableStateOf(AgentActivityState.WAITING)
        compose.setContent {
            MaterialTheme(typography = AppTypography) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    AgentActivityTimeline(
                        AgentActivityPresentation(
                            if (state.value == AgentActivityState.WAITING) "等待写入确认" else "任务完成",
                            "2 次工具调用", state.value, AgentActivityKind.CONFIRMATION, emptyList()
                        ),
                        expanded = false, onToggleExpanded = {}, onReviewWrites = { confirmClicks++ }
                    )
                }
            }
        }
        compose.onNodeWithTag("agent_activity_pending_action").performClick()
        compose.runOnIdle { assertEquals(1, confirmClicks); state.value = AgentActivityState.SUCCEEDED }
        compose.onNodeWithTag("agent_activity_pending_action").assertDoesNotExist()
        compose.onNodeWithTag("agent_activity_status", useUnmergedTree = true).assertTextEquals("任务完成")
    }

    @Test
    fun pendingQuestionAndWriteKeepBothActionsAvailable() {
        var answerClicks = 0
        var reviewClicks = 0
        val items = listOf(
            AgentActivityItem("question", AgentActivityKind.QUESTION, "询问用户", "这一章希望使用谁的视角？", AgentActivityState.WAITING, 1),
            AgentActivityItem("confirmation", AgentActivityKind.CONFIRMATION, "等待写入确认", "1 项内容等待确认", AgentActivityState.WAITING, 2)
        )
        compose.setContent {
            MaterialTheme(typography = AppTypography) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    AgentActivityTimeline(
                        AgentActivityPresentation("等待你的回答", "还有 1 项内容待确认", AgentActivityState.WAITING, AgentActivityKind.QUESTION, items),
                        expanded = false, onToggleExpanded = {},
                        onAnswerQuestion = { answerClicks++ }, onReviewWrites = { reviewClicks++ }
                    )
                }
            }
        }
        compose.onNodeWithText("回答问题").assertIsDisplayed().performClick()
        compose.onNodeWithText("查看待确认内容").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(1, answerClicks); assertEquals(1, reviewClicks) }
        screenshot("waiting-question-and-write")
    }

    @Test
    fun generationRequestAndToolResultCanExpandAndScrollToTheirEnds() {
        val item = AgentActivityItem(
            id = "generation", kind = AgentActivityKind.GENERATION,
            title = "Agent 正在调用生文模型", state = AgentActivityState.RUNNING,
            timestamp = 1,
            details = listOf(
                "工具" to "generate_chapter_content",
                "发给生文模型的内容" to ("上下文资料\n".repeat(4_000) + "生文请求末尾标记"),
                "结果" to ("生成内容\n".repeat(4_000) + "工具结果末尾标记")
            )
        )
        compose.setContent {
            MaterialTheme(typography = AppTypography) {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
                    AgentActivityTimeline(
                        AgentActivityPresentation(item.title, "生成章节正文", item.state, item.kind, listOf(item)),
                        expanded = true, onToggleExpanded = {}
                    )
                }
            }
        }
        compose.onNodeWithTag("agent_activity_item_toggle_generation").performClick()
        compose.onNodeWithText("生文请求末尾标记", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("工具结果末尾标记", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("agent_activity_item_toggle_generation").performScrollTo().performClick()
        compose.onNodeWithTag("agent_activity_details_generation").assertDoesNotExist()
    }

    private fun screenshot(name: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val dir = File(instrumentation.targetContext.filesDir, "agent-activity-review").apply { mkdirs() }
        val bitmap = instrumentation.uiAutomation.takeScreenshot() ?: return
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }
}
