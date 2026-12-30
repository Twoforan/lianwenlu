package com.lianwenqi.app.agent.ui

import android.graphics.Bitmap
import android.os.Build
import android.view.KeyEvent
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.agent.data.entity.AgentWriteOperation
import com.lianwenqi.app.agent.data.entity.AgentWriteOperationStatus
import com.lianwenqi.app.agent.data.entity.AgentWriteOperationType
import com.lianwenqi.app.agent.data.entity.AgentWritePermissionPolicy
import com.lianwenqi.app.agent.data.entity.AgentWriteRiskLevel
import com.lianwenqi.app.agent.data.entity.AgentWriteTargetType
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AgentRiskWriteDialogUiTest {
    @get:Rule val compose = createComposeRule()

    private fun operation(
        id: Long = 1,
        type: String = AgentWriteOperationType.UPDATE_CHAPTER_CONTENT,
        risk: String = AgentWriteRiskLevel.HIGH_RISK_WRITE,
        status: String = AgentWriteOperationStatus.WAITING_CONFIRMATION,
        reversible: Boolean = true,
        proposed: String = "雨落在长安城的屋檐上。"
    ) = AgentWriteOperation(
        id = id, taskId = 3, sessionId = 1, toolName = "write_chapter_content",
        operationType = type, targetType = AgentWriteTargetType.CHAPTER,
        targetId = 8, bookId = 2, targetTitleSnapshot = "第八章 · 长安夜雨",
        bookTitleSnapshot = "长安夜行录", riskLevel = risk,
        beforeSnapshot = """{"content":"风吹过长安城的屋檐。"}""",
        proposedContent = proposed, operationSummary = "调整章节开篇，补充雨夜的环境描写。",
        executionStatus = status, idempotencyKey = "risk-dialog-$id", reversible = reversible
    )

    @Test
    fun highRiskListRequiresPreviewBeforeApprovalAndKeepsDecisionCallbacks() {
        val op = operation()
        val second = operation(id = 2).copy(targetTitleSnapshot = "第九章 · 长夜未央")
        var selected: AgentWriteOperation? by mutableStateOf(null)
        var approved by mutableStateOf(0L)
        var rejected by mutableStateOf(0L)
        var dismissed = 0
        compose.setContent {
            MaterialTheme(colorScheme = lightColorScheme()) {
                val preview = selected
                if (preview == null) {
                    AgentWriteConfirmationDialog(
                        operations = listOf(op, second).filter { it.id != approved && it.id != rejected },
                        notice = null, policy = AgentWritePermissionPolicy.AUTO_ALLOW_NORMAL,
                        onApprove = { approved = it; selected = null },
                        onReject = { rejected = it; selected = null },
                        onApproveAllNormal = {}, onOpen = { selected = it },
                        onOpenPolicy = {}, onDismissNotice = {}, onDismiss = { dismissed++ }
                    )
                } else {
                    AgentWritePreviewDialog(
                        preview,
                        onApprove = { approved = preview.id; selected = null },
                        onReject = { rejected = preview.id; selected = null },
                        onRollback = {}, onDismiss = { selected = null }
                    )
                }
            }
        }
        compose.onNodeWithText("高风险操作确认").assertIsDisplayed()
        operationNode(1L, "目标书籍 · 长安夜行录").performScrollTo().assertIsDisplayed()
        operationNode(2L, "目标书籍 · 长安夜行录").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("确认覆盖正文").assertDoesNotExist()
        operationNode(1L, "前往预览确认").performScrollTo().performClick()
        compose.onNodeWithText("确认覆盖正文").assertIsDisplayed()
        compose.onNodeWithText("修改前后差异").performScrollTo().assertIsDisplayed()
        screenshot("agent-risk-confirmation-light")
        compose.onNodeWithText("确认覆盖正文").performClick()
        compose.runOnIdle { assertEquals(1L, approved); assertEquals(0L, rejected) }
        operationNode(2L, "拒绝").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(2L, rejected) }
        compose.onNodeWithText("稍后处理").performClick()
        compose.runOnIdle { assertEquals(1, dismissed) }
    }

    @Test
    fun darkLargeTextPreviewScrollsWithoutMovingDecisionButtons() {
        var approved = 0
        val op = operation(proposed = (1..30).joinToString("\n") { "雨夜中的第 $it 段，灯火映着湿漉漉的青石路。" })
            .copy(targetTitleSnapshot = "第八章 · 长安城的漫长雨夜与尚未揭晓的秘密")
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, 2f)) {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    AgentWritePreviewDialog(op, { approved++ }, {}, {}, {})
                }
            }
        }
        val approve = compose.onNodeWithText("确认覆盖正文")
        val before = approve.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        compose.onNodeWithText("拒绝").assertIsDisplayed()
        compose.onNodeWithContentDescription("关闭").assertIsDisplayed()
        // 差异区使用普通滚动 Column，直接把末行及其全部滚动祖先带入视口。
        compose.onNodeWithText("+ 雨夜中的第 30 段，灯火映着湿漉漉的青石路。")
            .performScrollTo().assertIsDisplayed()
        val after = approve.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals(before.top, after.top, 1f)
        assertEquals(before.bottom, after.bottom, 1f)
        screenshot("agent-risk-preview-dark-large")
        approve.performClick()
        compose.runOnIdle { assertEquals(1, approved) }
    }

    @Test
    fun destructivePreviewDismissesWithoutApprovingOrRejecting() {
        var visible by mutableStateOf(true)
        var approved = 0
        var rejected = 0
        var dismissed = 0
        val op = operation(type = AgentWriteOperationType.DELETE_OUTLINE_CATEGORY, risk = AgentWriteRiskLevel.DESTRUCTIVE, reversible = false)
            .copy(targetTitleSnapshot = "人物设定")
        compose.setContent {
            MaterialTheme(colorScheme = lightColorScheme()) {
                if (visible) {
                    AgentWritePreviewDialog(op, { approved++ }, { rejected++ }, {}, { visible = false; dismissed++ })
                }
            }
        }
        compose.onNodeWithText("此操作不支持撤销，请谨慎确认。", substring = true).assertIsDisplayed()
        compose.onNodeWithText("确认删除大纲分类").assertIsDisplayed()
        screenshot("agent-risk-preview-destructive")
        compose.onNodeWithContentDescription("关闭").performClick()
        compose.onNodeWithTag("history-dialog-card").assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, dismissed); visible = true }
        // 重新创建的 Dialog 必须已挂载且取得焦点，系统返回键才会发往该窗口。
        compose.onNodeWithContentDescription("关闭").assertIsDisplayed()
        waitForDialogWindowFocus()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitUntil(5_000) {
            var closed = false
            compose.runOnIdle { closed = !visible }
            closed
        }
        compose.runOnIdle { assertEquals(2, dismissed); visible = true }
        compose.onNodeWithContentDescription("关闭").assertIsDisplayed()
        compose.onNodeWithTag("history-dialog-overlay").performTouchInput { click(Offset(1f, 1f)) }
        compose.runOnIdle { assertEquals(3, dismissed); assertEquals(0, approved); assertEquals(0, rejected) }
    }

    @Test
    fun executingOperationCannotBeApprovedAgainAndSuccessCanBeRolledBack() {
        var state by mutableStateOf(AgentWriteOperationStatus.EXECUTING)
        var rolledBack = false
        compose.setContent {
            MaterialTheme {
                AgentWritePreviewDialog(operation(status = state), {}, {}, { rolledBack = true }, {})
            }
        }
        compose.onNodeWithText("确认覆盖正文").assertDoesNotExist()
        compose.onNodeWithText("拒绝").assertDoesNotExist()
        compose.onNodeWithText("撤销此操作").assertDoesNotExist()
        compose.runOnIdle { state = AgentWriteOperationStatus.SUCCEEDED }
        compose.onNodeWithText("撤销此操作").assertIsDisplayed().performClick()
        compose.runOnIdle { assertTrue(rolledBack) }
    }

    private fun operationNode(id: Long, label: String) = compose.onNode(
        hasText(label) and hasAnyAncestor(hasTestTag("agent-write-confirmation-$id"))
    )

    private fun waitForDialogWindowFocus() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        compose.waitUntil(5_000) {
            var focused = false
            compose.runOnIdle {
                focused = WindowInspector.getGlobalWindowViews().any { view ->
                    val params = view.layoutParams as? WindowManager.LayoutParams
                    params?.type == WindowManager.LayoutParams.TYPE_APPLICATION && view.hasWindowFocus()
                }
            }
            focused
        }
    }

    private fun screenshot(name: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val directory = File(instrumentation.targetContext.getExternalFilesDir(null), "risk-dialog-screenshots").apply { mkdirs() }
        val bitmap = instrumentation.uiAutomation.takeScreenshot()
        try {
            File(directory, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            bitmap.recycle()
        }
    }
}
