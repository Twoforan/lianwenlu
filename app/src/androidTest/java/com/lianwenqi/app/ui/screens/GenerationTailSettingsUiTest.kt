package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.LianWenQiApplication
import com.lianwenqi.app.ui.components.GenerationOptionsMenu
import com.lianwenqi.app.ui.theme.AppTypography
import com.lianwenqi.app.ui.theme.LianWenQiTheme
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** No send/generate actions: real entry wiring plus presentation and accessibility regressions. */
@RunWith(AndroidJUnit4::class)
class GenerationTailSettingsUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun settingsAlwaysShowsSavedCountWithoutADuplicateSwitch() {
        var paragraphs by mutableStateOf(2)
        val steps = mutableListOf<Int>()
        compose.setContent {
            TestTheme {
                SettingsFixture(paragraphs, false, onParagraphAdjust = { steps += it; paragraphs += it })
            }
        }
        compose.onNodeWithText("尾部衔接").assertIsDisplayed()
        compose.onNodeWithContentDescription("尾部衔接").assertDoesNotExist()
        compose.onNodeWithText("衔接段数").assertIsDisplayed()
        compose.onNodeWithText("2 段").assertIsDisplayed()
        compose.onNodeWithText(TAIL_DESCRIPTION).assertIsDisplayed()
        compose.onNodeWithContentDescription("增加衔接段数").performClick()
        compose.onNodeWithText("3 段").assertIsDisplayed()
        compose.runOnIdle { assertEquals(listOf(1), steps) }
        saveScreenshot("tail-settings-count-only", compose.onNodeWithTag(SETTINGS_TAG))
    }

    @Test
    fun paragraphArrowsSendSignedStepsAndDisableAtBothLimits() {
        var paragraphs by mutableStateOf(2)
        val steps = mutableListOf<Int>()
        compose.setContent {
            TestTheme {
                SettingsFixture(paragraphs, false, onParagraphAdjust = { steps += it; paragraphs += it })
            }
        }
        val left = compose.onNodeWithContentDescription("减少衔接段数")
        val right = compose.onNodeWithContentDescription("增加衔接段数")
        left.performClick().assertIsNotEnabled()
        compose.onNodeWithText("1 段").assertIsDisplayed()
        left.performClick()
        compose.runOnIdle { assertEquals(listOf(-1), steps) }
        right.assertIsEnabled().performClick()
        compose.onNodeWithText("2 段").assertIsDisplayed()
        compose.runOnIdle { paragraphs = 19 }
        right.performClick().assertIsNotEnabled()
        compose.onNodeWithText("20 段").assertIsDisplayed()
        right.performClick()
        compose.runOnIdle { assertEquals(listOf(-1, 1, 1), steps) }
        val number = compose.onNodeWithText("20 段").fetchSemanticsNode().boundsInRoot
        assertTrue(left.fetchSemanticsNode().boundsInRoot.right <= number.left + 1f)
        assertTrue(number.right <= right.fetchSemanticsNode().boundsInRoot.left + 1f)
        left.assertIsEnabled().performClick()
        compose.onNodeWithText("19 段").assertIsDisplayed()
        compose.runOnIdle { assertEquals(listOf(-1, 1, 1, -1), steps) }
    }

    @Test
    fun bothRealChatMenusPersistTailToggleAndShareTheConfiguredCount() {
        val container = ApplicationProvider.getApplicationContext<LianWenQiApplication>().container
        val prefs = container.prefs
        val before = runBlocking {
            listOf(prefs.genContentTailEnabled.first(), prefs.genContentTailParagraphs.first(),
                prefs.aiChatMode.first(), prefs.activeModelId.first())
        }
        val stores = mutableListOf<ViewModelStore>()
        fun newOwner() = object : ViewModelStoreOwner {
            override val viewModelStore = ViewModelStore().also { stores += it }
        }
        var owner by mutableStateOf(newOwner())
        var surface by mutableStateOf(0) // 0 = normal, 1 = editor drawer, 2 = disposed.
        val bookId = runBlocking {
            prefs.setGenContentTailEnabled(false)
            prefs.setGenContentTailParagraphs(7)
            prefs.setAiChatMode(com.lianwenqi.app.agent.ui.AgentChatMode.NORMAL)
            container.bookRepository.createBook("Tail menu regression ${System.nanoTime()}", "", null, 0, "第%n卷", "第%n章")
        }
        val chapterId = runBlocking { container.bookRepository.getChapters(bookId).first().id }
        try {
            compose.setContent {
                CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                    LianWenQiTheme(darkTheme = false) {
                        when (surface) {
                            0 -> AiChatScreen(initialBookId = bookId)
                            1 -> AiAssistantDrawer(true, bookId, chapterId, { surface = 2 }, {}, {}, {}, {}, {}, { _, _ -> })
                        }
                    }
                }
            }
            openMenuWhenReady()
            compose.onNode(hasText("更多") and hasAnyAncestor(isPopup())).assertDoesNotExist()
            compose.onNodeWithText("生成正文时参考上一章末尾 7 个自然段").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("尾部衔接").assertIsOff().assertIsDisplayed().performClick()
            runBlocking { withTimeout(5_000) { prefs.genContentTailEnabled.first { it } } }
            compose.waitUntil(5_000) {
                runCatching { compose.onNodeWithText("尾部衔接").assertIsOn() }.isSuccess
            }
            compose.onNodeWithText("尾部衔接").assertIsOn()
            saveScreenshot("tail-menu-normal-enabled", compose.onNode(isPopup()))
            compose.runOnIdle { surface = 2 }
            compose.waitForIdle()
            compose.runOnIdle { stores.forEach { it.clear() }; owner = newOwner(); surface = 1 }
            openMenuWhenReady()
            compose.onNodeWithText("生成正文时参考上一章末尾 7 个自然段").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("尾部衔接").assertIsOn().assertIsDisplayed().performClick()
            runBlocking { withTimeout(5_000) { prefs.genContentTailEnabled.first { !it } } }
            compose.waitUntil(5_000) {
                runCatching { compose.onNodeWithText("尾部衔接").assertIsOff() }.isSuccess
            }
            compose.onNodeWithText("尾部衔接").assertIsOff()
            assertEquals(7, runBlocking { prefs.genContentTailParagraphs.first() })
            saveScreenshot("tail-menu-sidebar-disabled", compose.onNode(isPopup()))
            saveScreen("sidebar-generation-menu")

            compose.onNode(hasText("更多") and hasAnyAncestor(isPopup())).performScrollTo().performClick()
            compose.waitUntil(5_000) { compose.onAllNodes(isPopup()).fetchSemanticsNodes().isEmpty() }
            val inDialog = hasAnyAncestor(isDialog())
            compose.onNode(hasText("生成偏好") and inDialog).assertIsDisplayed()
            compose.onNodeWithText("工具库").assertDoesNotExist()
            compose.onNode(hasText("生成设置") and inDialog).assertIsDisplayed()
            compose.onNode(hasText("生成内容") and inDialog).assertIsDisplayed()
            compose.waitUntil(5_000) { compose.onAllNodesWithText("7 段").fetchSemanticsNodes().isNotEmpty() }
            val savedRange = runBlocking { prefs.genSummaryWordRange.first() }
            compose.waitUntil(5_000) {
                compose.onAllNodesWithText("当前保存范围：${savedRange.first} ～ ${savedRange.last} 字")
                    .fetchSemanticsNodes().isNotEmpty()
            }
            saveScreen("generation-preferences")
            val draft = if (savedRange.first == 111) "112" else "111"
            val summaryMin = compose.onAllNodes(hasSetTextAction() and inDialog).onFirst()
            summaryMin.performScrollTo().performTextReplacement(draft)
            compose.onNodeWithContentDescription("增加衔接段数").performScrollTo().performClick()
            runBlocking { withTimeout(5_000) { prefs.genContentTailParagraphs.first { it == 8 } } }
            compose.onNode(hasText("写入设置") and inDialog).performClick()
            compose.onNodeWithContentDescription("生成正文后自动写入").performScrollTo().assertIsDisplayed()
            saveScreen("generation-write-settings")
            compose.onNode(hasText("生成设置") and inDialog).performClick()
            compose.onNode(hasText("8 段") and inDialog).performScrollTo().assertIsDisplayed()
            compose.onNode(hasText("生成正文") and inDialog).performScrollTo().assertIsDisplayed()
            saveScreen("generation-content")
            summaryMin.performScrollTo().assertTextContains(draft)
            compose.onNodeWithContentDescription("关闭生成偏好").performClick()
            compose.onNode(isDialog()).assertDoesNotExist()
            assertEquals(savedRange, runBlocking { prefs.genSummaryWordRange.first() })
            openMenuWhenReady()
            compose.onNodeWithText("生成正文时参考上一章末尾 8 个自然段").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("尾部衔接").assertIsOff()
        } finally {
            compose.runOnIdle { surface = 2 }
            compose.waitForIdle()
            compose.runOnIdle { stores.forEach { it.clear() } }
            runBlocking {
                container.chatRepository.bookSessions(bookId).forEach { container.chatRepository.deleteSession(it.id) }
                container.bookRepository.deleteBook(bookId)
                prefs.setGenContentTailEnabled(before[0] as Boolean)
                prefs.setGenContentTailParagraphs(before[1] as Int)
                prefs.setAiChatMode(before[2] as String)
                prefs.setActiveModelId(before[3] as Long)
            }
        }
    }

    @Test
    fun oldAgentMenuCallKeepsItsTwoOptionsAndNeverExposesTail() {
        var nonStreaming by mutableStateOf(false)
        var antiTruncation by mutableStateOf(false)
        compose.setContent {
            TestTheme {
                GenerationOptionsMenu(nonStreaming, antiTruncation,
                    { nonStreaming = it }, { antiTruncation = it })
            }
        }
        compose.onNodeWithContentDescription("生成设置").performClick()
        compose.onNode(hasText("更多") and hasAnyAncestor(isPopup())).assertDoesNotExist()
        compose.onNodeWithText("尾部衔接").assertDoesNotExist()
        compose.onNodeWithText("衔接段数：AI 工具 → 生成设置").assertDoesNotExist()
        compose.onNodeWithText("非流式接收").assertIsOff().performClick().assertIsOn()
        compose.onNodeWithText("抗截断").assertIsOff().performClick().assertIsOn()
        compose.onNodeWithText("修改后，下次生成生效").assertIsDisplayed()
        compose.runOnIdle { assertTrue(nonStreaming && antiTruncation) }
    }

    @Test
    fun settingsLargeFontAndPopupBothThemesKeepGlyphsVisible() {
        var dark by mutableStateOf(false)
        var showMenu by mutableStateOf(false)
        compose.setContent {
            TestTheme(dark = dark, fontScale = 2f, windowWidth320 = true) {
                if (showMenu) {
                    GenerationOptionsMenu(false, false, {}, {}, tailEnabled = true, tailParagraphs = 20)
                } else {
                    SettingsFixture(20, dark)
                }
            }
        }
        val diagnosticFile = File(screenshotDirectory(), "tail-large-font-layouts.txt").apply { writeText("") }
        listOf(false, true).forEach { night ->
            compose.runOnIdle { dark = night; showMenu = false }
            val theme = if (night) "dark" else "light"
            listOf("尾部衔接", TAIL_DESCRIPTION, "衔接段数", "上一章末尾的自然段", "20 段", TAIL_RANGE_HELP).forEach {
                assertCompleteGlyphs(it, diagnosticFile)
            }
            saveScreenshot("tail-settings-$theme-320-large", compose.onNodeWithTag(SETTINGS_TAG))
            compose.runOnIdle { showMenu = true }
            compose.onNodeWithContentDescription("生成设置").performClick()
            listOf("生成设置", "下次生成时生效", "非流式接收", "等待完整回复，不限等待时间，可手动停止", "抗截断",
                "达到输出上限时自动有限续写", "尾部衔接", "生成正文时参考上一章末尾 20 个自然段",
                "衔接段数：20 段 · AI 工具 → 生成设置").forEach { assertCompleteGlyphs(it, diagnosticFile) }
            saveScreenshot("tail-menu-$theme-window-density", compose.onNode(isPopup()))
        }
    }

    private fun openMenuWhenReady() {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithContentDescription("生成设置").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("生成设置").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("尾部衔接").fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
    }

    private fun assertCompleteGlyphs(label: String, diagnostics: File) {
        val node = compose.onAllNodesWithText(label, useUnmergedTree = true).onFirst()
        node.performScrollTo().assertIsDisplayed()
        val layouts = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals("Expected one layout for $label", 1, layouts.size)
        val layout = layouts.single()
        val bounds = node.fetchSemanticsNode().boundsInRoot
        val detail = "text=$label; size=${layout.size}; visible=$bounds; " +
            "lines=${(0 until layout.lineCount).map { layout.getLineLeft(it) to layout.getLineRight(it) }}"
        diagnostics.appendText("$detail\n")
        assertFalse("Vertically clipped: $detail", layout.didOverflowHeight)
        repeat(layout.lineCount) { line ->
            assertFalse("Ellipsized: $detail", layout.isLineEllipsized(line))
            assertTrue("Glyphs exceed text bounds: $detail",
                layout.getLineLeft(line) >= -1f && layout.getLineRight(line) <= layout.size.width + 1f)
        }
        assertEquals("Missing final glyphs: $detail", label.length,
            layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
        assertTrue("Text exceeds visible bounds: $detail",
            bounds.width + 1f >= layout.size.width && bounds.height + 1f >= layout.size.height)
    }

    @Composable
    private fun SettingsFixture(
        paragraphs: Int, dark: Boolean,
        onParagraphAdjust: (Int) -> Unit = {}
    ) {
        // The real page has outer padding plus GenCard's 16dp inset; keep that same width budget.
        Column(Modifier.width(320.dp).verticalScroll(rememberScrollState())
            .background(MaterialTheme.colorScheme.surface).padding(horizontal = 36.dp, vertical = 16.dp)
            .testTag(SETTINGS_TAG)) {
            GenerationTailSettings(paragraphs, dark, onParagraphAdjust)
        }
    }

    @Composable
    private fun TestTheme(
        dark: Boolean = false, fontScale: Float = 1f, windowWidth320: Boolean = false,
        content: @Composable () -> Unit
    ) {
        // The density override exercises the settings card at 320dp and 2x text. Popup owns
        // a separate AndroidComposeView, so its checks use the actual window density/font scale.
        val density = if (windowWidth320) LocalContext.current.resources.displayMetrics.widthPixels / 320f
            else LocalDensity.current.density
        CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
            MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme(), typography = AppTypography) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) { content() }
            }
        }
    }

    private fun screenshotDirectory() = requireNotNull(InstrumentationRegistry.getInstrumentation().targetContext
        .getExternalFilesDir("ui-test-screenshots")).apply { assertTrue(isDirectory || mkdirs()) }

    private fun saveScreen(name: String) {
        compose.waitForIdle()
        // Window transitions and the pressed ripple can outlast Compose idleness.
        SystemClock.sleep(500)
        val bitmap = requireNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        saveBitmap(name, bitmap)
    }

    private fun saveScreenshot(name: String, node: SemanticsNodeInteraction) {
        saveBitmap(name, node.captureToImage().asAndroidBitmap())
    }

    private fun saveBitmap(name: String, bitmap: Bitmap) {
        File(screenshotDirectory(), "$name.png").outputStream().use {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
        bitmap.recycle()
    }

    private companion object {
        const val SETTINGS_TAG = "tail_settings_fixture"
        const val TAIL_DESCRIPTION = "开关在聊天页或侧边 AI 的生成设置中控制，这里仅调整段数。"
        const val TAIL_RANGE_HELP = "可选 1～20 段；不足时使用已有段落。首章或上一章为空时自动跳过。"
    }
}
