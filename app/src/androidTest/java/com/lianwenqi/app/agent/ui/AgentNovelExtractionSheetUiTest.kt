package com.lianwenqi.app.agent.ui

import android.view.KeyEvent
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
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
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.agent.novel.AgentNovelExtractionPlans
import com.lianwenqi.app.agent.novel.AgentNovelTarget
import com.lianwenqi.app.data.ChatAttachment
import com.lianwenqi.app.ui.theme.LianWenQiTheme
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    @Test
    fun importedFilesAreListedAsNovelSourcesWithoutAnyRoleSelection() {
        val novel = ChatAttachment("file", "小说.txt", "novel-path")
        val rules = ChatAttachment("file", "规则.txt", "rules-path")
        var starts = 0
        var normalSends = 0
        mount(
            attachments = listOf(novel, rules),
            onStart = { starts++ },
            onSendNormally = { normalSends++ }
        )

        compose.onNodeWithTag("agent_novel_rule_source").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("小说原文（2 份）").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("小说.txt").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("规则.txt").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("agent_novel_file_1_rule").assertDoesNotExist()
        targetNode(AgentNovelTarget.WORLD).performScrollTo().performClick().assertIsOn()
        compose.onNodeWithTag("agent_novel_start").assertIsEnabled().performClick()

        compose.runOnIdle {
            assertEquals(1, starts)
            assertEquals(0, normalSends)
            assertEquals("这段长文本输入应在关闭面板后保留。", input.value)
        }
    }

    @Test
    fun validationErrorRemainsVisibleAboveActionsWithoutDismissingSheet() {
        val message = "请添加小说原文后再开始拆书"
        mount(errorMessage = message)
        compose.onNodeWithTag("agent_novel_error").assertTextEquals(message).assertIsDisplayed()
        compose.onNodeWithTag("agent_novel_actions").assertIsDisplayed()
        compose.onNodeWithTag("agent_novel_extraction_sheet").assertIsDisplayed()
    }

    @Test
    fun busySheetCannotChangeItsDecisionOrDismissAndRetainsItsSelection() {
        val busy = mutableStateOf(false)
        val novel = ChatAttachment("file", "小说.txt", "novel-path")
        val rules = ChatAttachment("file", "规则.txt", "rules-path")
        var starts = 0
        var normalSends = 0
        var dismissals = 0
        var bookChanges = 0
        mount(
            attachments = listOf(novel, rules),
            onStart = { starts++ },
            onSendNormally = { normalSends++ },
            onDismiss = { dismissals++ },
            onChangeBook = { bookChanges++ },
            busy = { busy.value }
        )
        targetNode(AgentNovelTarget.WORLD).performScrollTo().performClick().assertIsOn()
        compose.runOnIdle { busy.value = true }

        compose.onNodeWithTag("agent_novel_start").assertIsNotEnabled().performClick()
        compose.onNodeWithTag("agent_novel_send_normally").assertIsNotEnabled().performClick()
        compose.onNodeWithTag("agent_novel_dismiss").assertIsNotEnabled().performClick()
        compose.onNodeWithTag("agent_novel_book_picker").performScrollTo().assertIsNotEnabled().performClick()
        targetNode(AgentNovelTarget.WORLD).performScrollTo().assertIsNotEnabled().performClick().assertIsOn()
        waitForSheetWindowFocus()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitForIdle()

        compose.onNodeWithTag("agent_novel_extraction_sheet").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(0, starts)
            assertEquals(0, normalSends)
            assertEquals(0, dismissals)
            assertEquals(0, bookChanges)
            assertEquals("这段长文本输入应在关闭面板后保留。", input.value)
            busy.value = false
        }
        targetNode(AgentNovelTarget.WORLD).performScrollTo().assertIsOn()
        compose.onNodeWithTag("agent_novel_start").assertIsEnabled()
        compose.onNodeWithTag("agent_novel_send_normally").assertIsEnabled()
    }

    @Test
    fun customRequirementsAreOptionalAndOnlySubmittedOnExplicitStart() {
        var submitted: Pair<Set<String>, String>? = null
        val requirements = "重点提取人物关系。\n世界观按地理、功法分类。"
        mount(onStartWithRequirements = { targets, text -> submitted = targets to text })
        targetNode(AgentNovelTarget.WORLD).performScrollTo().performClick()
        val field = compose.onNodeWithTag("agent_novel_requirements")
        field.performScrollTo().assertIsDisplayed().performTextInput("  $requirements  ")
        field.assertTextContains("  $requirements  ")
        compose.runOnIdle {
            assertEquals(null, submitted)
            assertEquals("这段长文本输入应在关闭面板后保留。", input.value)
        }

        compose.onNodeWithTag("agent_novel_start").assertIsEnabled().performClick()

        compose.runOnIdle { assertEquals(setOf(AgentNovelTarget.WORLD) to requirements, submitted) }
    }

    @Test
    fun blankCustomRequirementsKeepDefaultExtractionAvailable() {
        var submitted: String? = null
        mount(onStartWithRequirements = { _, text -> submitted = text })
        targetNode(AgentNovelTarget.CHARACTERS).performScrollTo().performClick()
        compose.onNodeWithTag("agent_novel_requirements").performScrollTo().performTextInput("  \n  ")

        compose.onNodeWithTag("agent_novel_start").assertIsEnabled().performClick()

        compose.runOnIdle { assertEquals("", submitted) }
    }

    @Test
    fun overlongRequirementsArePreservedForEditingAndBlockStartUntilCorrected() {
        var starts = 0
        mount(onStart = { starts++ })
        targetNode(AgentNovelTarget.WORLD).performScrollTo().performClick()
        val field = compose.onNodeWithTag("agent_novel_requirements")
        val tooLong = "文".repeat(AgentNovelExtractionPlans.MAX_CUSTOM_REQUIREMENTS_CHARS + 1)
        field.performScrollTo().performTextReplacement(tooLong)
        field.assertTextContains(tooLong)
        compose.onNodeWithTag("agent_novel_start").assertIsNotEnabled().performClick()
        compose.runOnIdle { assertEquals(0, starts) }

        field.performTextReplacement("只提取地理设定")
        compose.onNodeWithTag("agent_novel_start").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(1, starts) }
    }

    @Test
    fun busyRefreshRetainsRequirementsAndDisablesEditing() {
        val busy = mutableStateOf(false)
        mount(busy = { busy.value })
        val field = compose.onNodeWithTag("agent_novel_requirements")
        field.performScrollTo().performTextInput("只记录初始公开的人设")

        compose.runOnIdle { busy.value = true }

        field.assertIsNotEnabled().assertTextContains("只记录初始公开的人设")
        compose.runOnIdle { busy.value = false }
        field.performScrollTo().assertIsEnabled().assertTextContains("只记录初始公开的人设")
    }

    @Test
    @SdkSuppress(minSdkVersion = 30)
    fun realKeyboardKeepsRequirementsAndBothActionsAboveItsTopEdge() {
        mount(darkTheme = true)
        targetNode(AgentNovelTarget.WORLD).performScrollTo().performClick()
        val field = compose.onNodeWithTag("agent_novel_requirements")
        field.performScrollTo().performClick().performTextInput("重点提取人物关系和地理设定")
        val view = (compose.onNodeWithTag("agent_novel_actions").fetchSemanticsNode().root as ViewRootForTest).view
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            view.context.getSystemService(InputMethodManager::class.java)
                .showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
        }
        compose.waitUntil(10_000) {
            var imeVisible = false
            instrumentation.runOnMainSync {
                imeVisible = (ViewCompat.getRootWindowInsets(view)?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0) > 0
            }
            imeVisible
        }
        compose.waitForIdle()
        var keyboardTop = 0
        instrumentation.runOnMainSync {
            val insets = checkNotNull(ViewCompat.getRootWindowInsets(view))
            val screen = view.context.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
            keyboardTop = screen.bottom - insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
        }
        for (tag in listOf("agent_novel_requirements", "agent_novel_start", "agent_novel_send_normally")) {
            val node = compose.onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode()
            assertTrue("$tag must be above the keyboard", node.positionOnScreen.y + node.size.height <= keyboardTop + 1f)
            assertTrue("$tag must not be clipped", node.boundsInWindow.height >= node.size.height - 1f)
        }
        compose.onNodeWithTag("agent_novel_start").assertIsEnabled()
        val screenshot = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        try {
            File(instrumentation.targetContext.cacheDir, "novel-requirements-keyboard.png").outputStream().use {
                assertTrue(screenshot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally {
            screenshot.recycle()
        }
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
        onStartWithRequirements: (Set<String>, String) -> Unit = { _, _ -> },
        onSendNormally: () -> Unit = {},
        onDismiss: () -> Unit = {},
        onChangeBook: () -> Unit = {},
        attachments: List<ChatAttachment> = emptyList(),
        errorMessage: String? = null,
        busy: () -> Boolean = { false }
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
                                onStart = { targets, requirements ->
                                    onStart(targets)
                                    onStartWithRequirements(targets, requirements)
                                },
                                onSendNormally = onSendNormally,
                                onDismiss = { visible.value = false; onDismiss() },
                                onChangeBook = onChangeBook,
                                attachments = attachments,
                                errorMessage = errorMessage,
                                busy = busy()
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
