package com.lianwenqi.app.agent.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.agent.data.entity.AgentWriteOperation
import com.lianwenqi.app.agent.data.entity.AgentWriteOperationStatus
import com.lianwenqi.app.agent.data.entity.AgentWriteOperationType
import com.lianwenqi.app.agent.data.entity.AgentWriteRiskLevel
import com.lianwenqi.app.agent.data.entity.AgentWriteTargetType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AgentWritePreviewDialogUiTest {
    @get:Rule val compose = createComposeRule()

    private fun operation(
        status: String = AgentWriteOperationStatus.WAITING_CONFIRMATION,
        proposed: String = "新梗概内容",
        reversible: Boolean = true
    ) = AgentWriteOperation(
        id = 31L,
        taskId = 7L,
        sessionId = 3L,
        toolName = "update_chapter_synopsis",
        operationType = AgentWriteOperationType.UPDATE_CHAPTER_SYNOPSIS,
        targetType = AgentWriteTargetType.CHAPTER,
        targetId = 8L,
        bookId = 2L,
        targetTitleSnapshot = "第八章 · 长安夜雨",
        bookTitleSnapshot = "长安夜行录",
        riskLevel = AgentWriteRiskLevel.NORMAL_WRITE,
        beforeSnapshot = """{"summary":"旧梗概内容"}""",
        proposedContent = proposed,
        operationSummary = "调整章节梗概并补充关键线索。",
        executionStatus = status,
        idempotencyKey = "normal-preview-31",
        reversible = reversible,
        confirmedAt = 1_700_000_000_000L,
        executedAt = 1_700_000_060_000L
    )

    @Test
    fun ordinaryPreviewUsesHistoryDialogShowsDiffAndApproves() {
        var approved = 0
        var rejected = 0
        var dismissed = 0
        compose.setContent {
            MaterialTheme {
                AgentWritePreviewDialog(
                    operation(),
                    onApprove = { approved++ },
                    onReject = { rejected++ },
                    onRollback = {},
                    onDismiss = { dismissed++ }
                )
            }
        }

        compose.onNodeWithTag("history-dialog-card").assertIsDisplayed()
        compose.onNodeWithTag("agent-write-preview-content").assertIsDisplayed()
        compose.onNodeWithText("确认一般写入").assertIsDisplayed()
        compose.onNodeWithText("目标：长安夜行录 / 第八章 · 长安夜雨").assertIsDisplayed()
        compose.onNodeWithText("发起：Agent 任务 #7 · 工具：update_chapter_synopsis").assertIsDisplayed()
        compose.onNodeWithText("调整章节梗概并补充关键线索。").assertIsDisplayed()
        compose.onNodeWithText("确认时间：${agentWriteFormatTime(requireNotNull(operation().confirmedAt))}").assertIsDisplayed()
        compose.onNodeWithText("执行时间：${agentWriteFormatTime(requireNotNull(operation().executedAt))}").assertIsDisplayed()
        compose.onNodeWithText("修改前后差异").assertIsDisplayed()
        compose.onNodeWithText("- 旧梗概内容").assertIsDisplayed()
        compose.onNodeWithText("+ 新梗概内容").assertIsDisplayed()

        compose.onNodeWithText("确认修改梗概").performClick()
        compose.runOnIdle {
            assertEquals(1, approved)
            assertEquals(0, rejected)
            assertEquals(0, dismissed)
        }
    }

    @Test
    fun rejectAndCloseInvokeOnlyTheirOwnCallbacks() {
        var rejected = 0
        var dismissed = 0
        compose.setContent {
            MaterialTheme {
                AgentWritePreviewDialog(
                    operation(),
                    onApprove = {},
                    onReject = { rejected++ },
                    onRollback = {},
                    onDismiss = { dismissed++ }
                )
            }
        }

        compose.onNodeWithText("拒绝").performClick()
        compose.runOnIdle { assertEquals(1, rejected); assertEquals(0, dismissed) }
        // Keep the second action independent; the callback itself must not approve/reject.
        compose.onNodeWithContentDescription("关闭").performClick()
        compose.runOnIdle { assertEquals(1, rejected); assertEquals(1, dismissed) }
    }

    @Test
    fun succeededOperationCanBeRolledBackAndCloseRemainsAvailable() {
        var rolledBack = 0
        var dismissed = 0
        compose.setContent {
            MaterialTheme {
                AgentWritePreviewDialog(
                    operation(status = AgentWriteOperationStatus.SUCCEEDED),
                    onApprove = {},
                    onReject = {},
                    onRollback = { rolledBack++ },
                    onDismiss = { dismissed++ }
                )
            }
        }

        compose.onNodeWithText("拒绝").assertDoesNotExist()
        compose.onNodeWithText("确认修改梗概").assertDoesNotExist()
        compose.onNodeWithText("撤销此操作").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(1, rolledBack); assertEquals(0, dismissed) }
    }

    @Test
    fun longPreviewScrollsInDarkThemeWhileActionsStayVisible() {
        var approved = 0
        val longText = (1..36).joinToString("\n") { "长梗概预览段落 $it" }
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, 1.4f)) {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    AgentWritePreviewDialog(
                        operation(proposed = longText),
                        onApprove = { approved++ },
                        onReject = {},
                        onRollback = {},
                        onDismiss = {}
                    )
                }
            }
        }

        val approve = compose.onNodeWithText("确认修改梗概")
        val before = approve.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        compose.onNodeWithText("拒绝").assertIsDisplayed()
        compose.onNodeWithTag("agent-write-preview-content")
            .performScrollToNode(hasText("+ 长梗概预览段落 36"))
        compose.onNodeWithText("+ 长梗概预览段落 36").assertIsDisplayed()
        val after = approve.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals(before.top, after.top, 1f)
        assertEquals(before.bottom, after.bottom, 1f)
        approve.performClick()
        compose.runOnIdle { assertEquals(1, approved) }
    }
}
