package com.lianwenqi.app.agent.ui

import android.view.KeyEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.agent.novel.AgentNovelTarget
import com.lianwenqi.app.ui.theme.LianWenQiTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Local UI fixtures only; no task execution, model calls, or stored book changes. */
@OptIn(InternalComposeUiApi::class)
@RunWith(AndroidJUnit4::class)
class AgentNovelExtractionSheetUiTest {
    @get:Rule val compose = createComposeRule()
    private val visible = mutableStateOf(true)
    private val input = mutableStateOf("这段长文本输入应在关闭面板后保留。")

    @After
    fun dismissSheet() {
        compose.runOnIdle { visible.value = false }
        compose.waitForIdle()
    }

    @Test
    fun showsLongCharacterCountAndBoundBookWithNoDefaultSelection() {
        mount(charCount = Long.MAX_VALUE)

        compose.onNodeWithTag("agent_novel_extraction_sheet").assertIsDisplayed()
        compose.onNodeWithText("是否执行拆书任务？").assertIsDisplayed()
        compose.onNodeWithText("检测到共 ${Long.MAX_VALUE} 字纯文字，将按批次处理并保存到绑定书籍。")
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("agent_novel_book").assertTextEquals("长安夜行录")
        for (target in listOf(AgentNovelTarget.CONTENT, AgentNovelTarget.WORLD, AgentNovelTarget.CHARACTERS)) {
            targetNode(target).assertIsOff()
        }
        compose.onNodeWithTag("agent_novel_start").assertIsNotEnabled()
        compose.onNodeWithTag("agent_novel_send_normally").assertIsEnabled()
    }

    @Test
    fun boundBookRowOpensBookPickerWithoutStartingExtraction() {
        var changeBookRequests = 0
        var starts = 0
        mount(onChangeBook = { changeBookRequests++ }, onStart = { starts++ })

        compose.onNodeWithTag("agent_novel_book_picker").performScrollTo().assertIsDisplayed().performClick()

        compose.runOnIdle {
            assertEquals(1, changeBookRequests)
            assertEquals(0, starts)
        }
    }

    @Test
    fun multipleTargetsCanBeToggledAndOnlyExplicitStartReturnsTheirSnapshot() {
        var started: Set<String>? = null
        var normalSends = 0
        var dismissals = 0
        mount(onStart = { started = it }, onSendNormally = { normalSends++ }, onDismiss = { dismissals++ })

        for (target in listOf(AgentNovelTarget.CONTENT, AgentNovelTarget.WORLD, AgentNovelTarget.CHARACTERS)) {
            targetNode(target).performScrollTo().performClick().assertIsOn()
        }
        targetNode(AgentNovelTarget.WORLD).performScrollTo().performClick().assertIsOff()
        targetNode(AgentNovelTarget.CONTENT).assertIsOn()
        targetNode(AgentNovelTarget.CHARACTERS).assertIsOn()
        compose.runOnIdle { assertEquals(null, started) }
        compose.onNodeWithTag("agent_novel_start").assertIsEnabled().performClick()

        compose.runOnIdle {
            assertEquals(setOf(AgentNovelTarget.CONTENT, AgentNovelTarget.CHARACTERS), started)
            assertEquals(0, normalSends)
            assertEquals(0, dismissals)
        }
        targetNode(AgentNovelTarget.CHARACTERS).performScrollTo().performClick().assertIsOff()
        compose.runOnIdle {
            assertEquals("later changes must not mutate the submitted selection", setOf(AgentNovelTarget.CONTENT, AgentNovelTarget.CHARACTERS), started)
        }
    }

    @Test
    fun emptySelectionCannotStartInitiallyOrAfterClearingTheLastTarget() {
        var starts = 0
        mount(onStart = { starts++ })

        compose.onNodeWithTag("agent_novel_start").assertIsNotEnabled().performClick()
        targetNode(AgentNovelTarget.CONTENT).performScrollTo().performClick()
        compose.onNodeWithTag("agent_novel_start").assertIsEnabled()
        targetNode(AgentNovelTarget.CONTENT).performClick().assertIsOff()
        compose.onNodeWithTag("agent_novel_start").assertIsNotEnabled().performClick()
        compose.runOnIdle { assertEquals(0, starts) }
    }

    @Test
    fun missingBookCannotStartEvenWithSelectedTargets() {
        assertUnboundBookCannotStart(bookTitle = null)
    }

    @Test
    fun blankBookTitleAlsoRequiresBinding() {
        assertUnboundBookCannotStart(bookTitle = "   ")
    }

    @Test
    fun closeCancelsWithoutStartingOrSendingAndLeavesHostInputIntact() {
        var starts = 0
        var normalSends = 0
        var dismissals = 0
        mount(onStart = { starts++ }, onSendNormally = { normalSends++ }, onDismiss = { dismissals++ })
        targetNode(AgentNovelTarget.WORLD).performScrollTo().performClick()
        compose.onNodeWithTag("agent_novel_dismiss").performClick()

        compose.onNodeWithTag("agent_novel_extraction_sheet").assertDoesNotExist()
        compose.onNodeWithTag("agent_novel_test_input").assertTextEquals("这段长文本输入应在关闭面板后保留。")
        compose.runOnIdle {
            assertEquals(1, dismissals)
            assertEquals(0, starts)
            assertEquals(0, normalSends)
        }
    }

    @Test
    fun systemBackOnlyDismissesEvenAfterChoosingTargets() {
        var starts = 0
        var normalSends = 0
        var dismissals = 0
        mount(onStart = { starts++ }, onSendNormally = { normalSends++ }, onDismiss = { dismissals++ })
        targetNode(AgentNovelTarget.CHARACTERS).performScrollTo().performClick()
        waitForSheetWindowFocus()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitForIdle()

        compose.onNodeWithTag("agent_novel_extraction_sheet").assertDoesNotExist()
        compose.onNodeWithTag("agent_novel_test_input").assertTextEquals("这段长文本输入应在关闭面板后保留。")
        compose.runOnIdle {
            assertEquals(1, dismissals)
            assertEquals(0, starts)
            assertEquals(0, normalSends)
        }
    }

    @Test
    fun ordinaryAttachmentExplicitlySendsWithoutStartingOrDismissing() {
        var starts = 0
        var normalSends = 0
        var dismissals = 0
        mount(
            bookTitle = null,
            onStart = { starts++ },
            onSendNormally = { normalSends++ },
            onDismiss = { dismissals++ }
        )
        targetNode(AgentNovelTarget.CONTENT).performScrollTo().performClick()
        compose.onNodeWithTag("agent_novel_start").assertIsNotEnabled()
        compose.onNodeWithTag("agent_novel_send_normally").assertIsEnabled().performClick()

        compose.runOnIdle {
            assertEquals(1, normalSends)
            assertEquals(0, starts)
            assertEquals(0, dismissals)
        }
    }

    @Test
    fun longBookAndLargeTextScrollWithoutMovingFooter() {
        mount(bookTitle = "长安夜行录：漫长雨夜与尚未揭晓的秘密。".repeat(30), fontScale = 1.6f, darkTheme = true)
        val actions = compose.onNodeWithTag("agent_novel_actions")
        val before = actions.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        compose.onNodeWithTag("agent_novel_start").assertIsDisplayed()
        compose.onNodeWithTag("agent_novel_send_normally").assertIsDisplayed()

        targetNode(AgentNovelTarget.CHARACTERS).performScrollTo().assertIsDisplayed()
        val after = actions.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals(before.top, after.top, 1f)
        assertEquals(before.bottom, after.bottom, 1f)
        compose.onNodeWithTag("agent_novel_start").assertIsDisplayed()
        compose.onNodeWithTag("agent_novel_send_normally").assertIsDisplayed()
    }

    private fun assertUnboundBookCannotStart(bookTitle: String?) {
        var starts = 0
        mount(bookTitle = bookTitle, onStart = { starts++ })
        compose.onNodeWithTag("agent_novel_book")
            .performScrollTo().assertTextEquals("尚未绑定书籍，请先绑定书籍再开始拆书。")
        targetNode(AgentNovelTarget.WORLD).performScrollTo().performClick().assertIsOn()
        compose.onNodeWithTag("agent_novel_start").assertIsNotEnabled().performClick()
        compose.onNodeWithTag("agent_novel_send_normally").assertIsEnabled()
        compose.runOnIdle { assertEquals(0, starts) }
    }

    private fun targetNode(target: String) = compose.onNodeWithTag("agent_novel_target_$target")

    private fun mount(
        charCount: Long = 120_000L,
        bookTitle: String? = "长安夜行录",
        fontScale: Float = 1f,
        darkTheme: Boolean = false,
        onStart: (Set<String>) -> Unit = {},
        onSendNormally: () -> Unit = {},
        onDismiss: () -> Unit = {},
        onChangeBook: () -> Unit = {}
    ) {
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
                LianWenQiTheme(darkTheme = darkTheme) {
                    Box(Modifier.fillMaxSize()) {
                        BasicTextField(
                            value = input.value,
                            onValueChange = { input.value = it },
                            modifier = Modifier.testTag("agent_novel_test_input")
                        )
                        if (visible.value) {
                            AgentNovelExtractionSheet(
                                charCount = charCount,
                                bookTitle = bookTitle,
                                onStart = onStart,
                                onSendNormally = onSendNormally,
                                onDismiss = { visible.value = false; onDismiss() },
                                onChangeBook = onChangeBook
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun waitForSheetWindowFocus() {
        val root = compose.onNodeWithTag("agent_novel_actions").fetchSemanticsNode().root as ViewRootForTest
        compose.waitUntil(5_000) {
            var focused = false
            InstrumentationRegistry.getInstrumentation().runOnMainSync { focused = root.view.hasWindowFocus() }
            focused
        }
    }
}
