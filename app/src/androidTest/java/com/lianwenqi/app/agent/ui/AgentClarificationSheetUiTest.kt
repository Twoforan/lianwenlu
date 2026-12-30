@file:Suppress("DEPRECATION", "DEPRECATION_ERROR")

package com.lianwenqi.app.agent.ui

import android.graphics.Bitmap
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.view.inspector.WindowInspector
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.ui.theme.LianWenQiTheme
import java.io.File
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Local UI fixtures only: no business data, model request, or task execution. */
@OptIn(InternalComposeUiApi::class)
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 30)
class AgentClarificationSheetUiTest {
    @get:Rule val compose = createComposeRule()
    private val visible = mutableStateOf(true)

    @After
    fun dismissSheetAndKeyboard() {
        compose.runOnIdle { visible.value = false }
        compose.waitForIdle()
    }

    @Test
    fun bottomAnchoredSheetSubmitsAnOptionAndKeepsActionsAboveNavigationBar() {
        var submitted: String? = null
        mount(options = listOf("主角视角", "旁观者视角"), onSubmit = { submitted = it })
        screenshot("clarification-bottom-sheet")
        diagnostics("bottom-sheet")
        assertActionsFullyVisible()
        assertBottomAnchored()
        compose.onNodeWithTag("agent-clarification-submit").assertIsNotEnabled()
        compose.onNodeWithTag("agent-clarification-option-0").performScrollTo().performClick()
        compose.runOnIdle { assertEquals("主角视角", submitted) }
    }

    @Test
    fun longQuestionAndOptionsScrollWithoutMovingOrCoveringFooter() {
        var dismissed = false
        mount(
            question = (1..16).joinToString("\n") { "问题 $it：请结合本章内容补充叙述方式和写作要求。" },
            options = (1..4).map { "方案 $it：" + "这是可以展开阅读的完整选项说明。".repeat(10) },
            onDismiss = { dismissed = true }
        )
        assertActionsFullyVisible()
        val before = compose.onNodeWithTag("agent-clarification-actions").fetchSemanticsNode().positionOnScreen
        compose.onNodeWithTag("agent-clarification-option-3").performScrollTo().assertIsDisplayed()
        assertActionsFullyVisible()
        val after = compose.onNodeWithTag("agent-clarification-actions").fetchSemanticsNode().positionOnScreen
        assertTrue("scrolling long content must not move the fixed footer", abs(before.y - after.y) <= 1f)
        screenshot("clarification-long-content")
        compose.onNodeWithTag("agent-clarification-dismiss").performClick()
        compose.runOnIdle { assertTrue(dismissed) }
    }

    @Test
    fun realKeyboardLeavesBothButtonsVisibleAndTypedAnswerIsTrimmed() {
        var submitted: String? = null
        mount(onSubmit = { submitted = it })
        val input = compose.onNodeWithTag("agent-clarification-input")
        input.performScrollTo().performClick()
        input.performTextInput("  Keep the original point of view.  ")
        val view = sheetView()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            view.context.getSystemService(InputMethodManager::class.java)
                .showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
        }
        try {
            compose.waitUntil(10_000) { sheetWindowInsets().ime > 0 }
        } finally {
            screenshot("clarification-keyboard-diagnostic")
            diagnostics("keyboard")
        }
        compose.waitForIdle()
        assertActionsFullyVisible()
        compose.onNodeWithTag("agent-clarification-submit").assertIsEnabled()
        screenshot("clarification-keyboard")
        compose.onNodeWithTag("agent-clarification-submit").performClick()
        compose.runOnIdle { assertEquals("Keep the original point of view.", submitted) }
    }

    @Test
    fun closeButtonDismissesWithoutSubmittingAnAnswer() {
        var dismissed = false
        var submitted = false
        mount(onDismiss = { dismissed = true }, onSubmit = { submitted = true })
        compose.onNodeWithContentDescription("关闭补充信息").performClick()
        compose.runOnIdle {
            assertTrue(dismissed)
            assertTrue("closing must leave the question unanswered", !submitted)
        }
    }

    private fun mount(
        question: String = "本章采用谁的叙述视角？请选择或输入补充说明。",
        options: List<String> = emptyList(),
        onDismiss: () -> Unit = {},
        onSubmit: (String) -> Unit = {}
    ) {
        compose.setContent {
            LianWenQiTheme(darkTheme = false) {
                Box(Modifier.fillMaxSize()) {
                    if (visible.value) {
                        AgentClarificationSheet(
                            clarification = AgentClarificationView(id = 1L, question = question, options = options),
                            onDismiss = onDismiss,
                            onSubmit = onSubmit
                        )
                    }
                }
            }
        }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("agent-clarification-actions").fetchSemanticsNodes().isNotEmpty()
        }
        val view = sheetView()
        compose.waitUntil(10_000) {
            var focused = false
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                focused = view.hasWindowFocus() && ViewCompat.getRootWindowInsets(view) != null
            }
            focused
        }
        compose.waitForIdle()
    }

    private fun sheetView(): View {
        val node = compose.onNodeWithTag("agent-clarification-actions").fetchSemanticsNode()
        return (node.root as ViewRootForTest).view
    }

    private data class Insets(val screenBottom: Int, val rootBottom: Int, val ime: Int, val navigation: Int)

    private fun sheetWindowInsets(): Insets {
        val view = sheetView()
        var result: Insets? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val root = view.rootView
            val insets = checkNotNull(ViewCompat.getRootWindowInsets(view))
            val location = IntArray(2)
            root.getLocationOnScreen(location)
            val manager = view.context.getSystemService(WindowManager::class.java)
            result = Insets(
                screenBottom = manager.maximumWindowMetrics.bounds.bottom,
                rootBottom = location[1] + root.height,
                ime = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom,
                navigation = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            )
        }
        return checkNotNull(result)
    }

    private fun assertActionsFullyVisible() {
        val insets = sheetWindowInsets()
        val visibleBottom = minOf(insets.rootBottom, insets.screenBottom - maxOf(insets.ime, insets.navigation))
        for (tag in listOf("agent-clarification-dismiss", "agent-clarification-submit")) {
            val node = compose.onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode()
            val bounds = node.boundsInWindow
            val top = node.positionOnScreen.y
            val bottom = top + node.size.height
            assertTrue("$tag must retain its full touch target", bounds.height >= node.size.height - 1f)
            assertTrue("$tag must fit above keyboard/navigation: top=$top bottom=$bottom visibleBottom=$visibleBottom $insets",
                top >= 0f && bottom <= visibleBottom + 1f)
        }
    }

    private fun assertBottomAnchored() {
        val insets = sheetWindowInsets()
        // The outer sheet modifier precedes Material's placement offset. The
        // footer is inside that offset and ends at the sheet's content bottom.
        val node = compose.onNodeWithTag("agent-clarification-actions").fetchSemanticsNode()
        val bottom = node.positionOnScreen.y + node.size.height
        assertTrue("sheet must reach the screen bottom: bottom=$bottom, $insets",
            abs(bottom - insets.screenBottom) <= maxOf(insets.navigation, 1) + 1f)
    }

    private fun diagnostics(name: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val rows = mutableListOf<String>()
        for (tag in listOf("agent-clarification-sheet", "agent-clarification-actions", "agent-clarification-input")) {
            val node = compose.onNodeWithTag(tag).fetchSemanticsNode()
            rows += "$tag screen=${node.positionOnScreen} window=${node.boundsInWindow} size=${node.size}"
        }
        val inputView = sheetView()
        instrumentation.runOnMainSync {
            for (view in WindowInspector.getGlobalWindowViews()) {
                val location = IntArray(2)
                view.getLocationOnScreen(location)
                val insets = ViewCompat.getRootWindowInsets(view)
                rows += "window=${view.javaClass.name} focused=${view.hasWindowFocus()} location=${location.toList()} size=${view.width}x${view.height} ime=${insets?.getInsets(WindowInsetsCompat.Type.ime())}"
            }
            val imm = inputView.context.getSystemService(InputMethodManager::class.java)
            rows += "input active=${imm.isActive(inputView)} accepting=${imm.isAcceptingText}"
        }
        val directory = File(instrumentation.targetContext.filesDir, "agent-clarification-screenshots")
        check(directory.isDirectory || directory.mkdirs())
        File(directory, "$name.txt").writeText(rows.joinToString("\n"))
    }

    private fun screenshot(name: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val directory = File(instrumentation.targetContext.filesDir, "agent-clarification-screenshots")
        check(directory.isDirectory || directory.mkdirs())
        val image = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        try {
            File(directory, "$name.png").outputStream().use {
                assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally {
            image.recycle()
        }
    }
}
