package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.ui.theme.LianWenQiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Chrome-only fixtures: no editor ViewModel, database writes, or real keyboard dependency. */
@RunWith(AndroidJUnit4::class)
class ChapterEditorChromeUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun tappingCurrentPanelTogglesItClosedAndAnotherPanelSwitches() {
        assertEquals("style", nextEditorPanel(null, "style"))
        assertEquals("format", nextEditorPanel("style", "format"))
        assertEquals(null, nextEditorPanel("style", "style"))
    }

    @Test
    fun fullHeaderAt440dpKeepsAllActionsAndTitleClickable() {
        val calls = mutableListOf<String>()
        showHeader(calls = calls, widthDp = 440)

        compose.onNodeWithText(LONG_TITLE).assertIsDisplayed().assertHasClickAction().performClick()
        compose.onNodeWithText(BOOK_AND_COUNT).assertDoesNotExist()
        listOf("返回书籍", "新建章节", "撤回", "还原", "预览", "回到顶部", "AI").forEach { description ->
            compose.onNodeWithContentDescription(description)
                .assertIsDisplayed().assertIsEnabled()
                .assertWidthIsAtLeast(40.dp).assertHeightIsAtLeast(48.dp)
                .performClick()
        }
        compose.onNodeWithText("新建章节").assertDoesNotExist()
        compose.onNodeWithContentDescription("更多编辑操作").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(listOf("title", "back", "new", "undo", "redo", "preview", "top", "ai"), calls)
        }
    }

    @Test
    fun fullHeaderDoesNotDispatchDisabledUndoOrRedo() {
        val calls = mutableListOf<String>()
        showHeader(calls = calls, canUndo = false, canRedo = false, widthDp = 440)

        listOf("撤回", "还原").forEach { description ->
            compose.onNodeWithContentDescription(description)
                .assertIsDisplayed().assertIsNotEnabled()
                .performTouchInput { click() }
        }
        compose.onNodeWithContentDescription("新建章节").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(listOf("new"), calls) }
    }

    @Test
    fun narrowHeaderAt320dpKeepsTitleAndAllActionsDirectlyClickable() {
        val calls = mutableListOf<String>()
        showHeader(calls = calls, widthDp = 320)

        compose.onNodeWithText(LONG_TITLE).assertIsDisplayed().assertHasClickAction().performClick()
        compose.onNodeWithText(BOOK_AND_COUNT).assertDoesNotExist()
        compose.onNodeWithContentDescription("更多编辑操作").assertDoesNotExist()
        listOf("返回书籍", "新建章节", "撤回", "还原", "预览", "回到顶部", "AI").forEach { description ->
            compose.onNodeWithContentDescription(description)
                .assertIsDisplayed().assertIsEnabled()
                .assertWidthIsEqualTo(32.dp).assertHeightIsEqualTo(40.dp)
                .performTouchInput { click() }
        }
        compose.runOnIdle {
            assertEquals(listOf("title", "back", "new", "undo", "redo", "preview", "top", "ai"), calls)
        }
    }

    @Test
    fun compactHeaderKeepsUndoAndRedoDisabled() {
        val calls = mutableListOf<String>()
        showHeader(calls = calls, compact = true, canUndo = false, canRedo = false, widthDp = 390)

        listOf("撤回", "还原").forEach { label ->
            compose.onNodeWithContentDescription(label).assertIsDisplayed().assertIsNotEnabled()
                .assertWidthIsEqualTo(36.dp).assertHeightIsEqualTo(40.dp)
                .performTouchInput { click() }
        }
        compose.onNodeWithContentDescription("预览").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(listOf("preview"), calls) }
    }

    @Test
    fun narrowTabletPaneKeepsCatalogAndFocusAlongsideEditorActions() {
        val calls = mutableListOf<String>()
        showHeader(calls = calls, widthDp = 400, multiPane = true)

        compose.onNodeWithText(LONG_TITLE).assertIsDisplayed().assertHasClickAction().performClick()
        listOf("切换目录", "返回书籍", "新建章节", "撤回", "还原", "预览", "回到顶部", "AI", "专注写作").forEach { label ->
            compose.onNodeWithContentDescription(label).assertIsDisplayed().assertIsEnabled()
                .performTouchInput { click() }
        }
        compose.runOnIdle {
            assertEquals(listOf("title", "catalog", "back", "new", "undo", "redo", "preview", "top", "ai", "focus"), calls)
        }
    }

    @Test
    fun normalBottomBarAt320dpWithLargeFontShowsFullLabelsAndTracksSelection() {
        val calls = mutableListOf<String>()
        showBottomBar(calls = calls)

        bottomLabels.forEach { label ->
            bottomAction(label, compact = false)
                .assertIsDisplayed().assertIsNotSelected()
                .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(68.dp)
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(label, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action -> action(layouts) }
            assertEquals("Expected the rendered label for $label", 1, layouts.size)
            assertFalse(
                "$label must not be clipped or ellipsized at 320dp / 1.3 font scale",
                layouts.single().hasVisualOverflow
            )
        }
        exerciseBottomActions(calls, compact = false)
    }

    @Test
    fun tappingActiveBottomPanelClosesIt() {
        compose.setContent {
            var activePanel by remember { mutableStateOf<String?>(null) }
            NarrowLargeFontFixture {
                EditorBottomBar(
                    activePanel = activePanel,
                    onOneKeyFormat = {},
                    onOpen = { key -> activePanel = nextEditorPanel(activePanel, key) }
                )
            }
        }

        bottomAction("样式", compact = false).performClick().assertIsSelected()
        bottomAction("样式", compact = false).performClick().assertIsNotSelected()
    }

    @Test
    fun compactBottomBarKeepsEveryActionAccessibleAndTracksSelection() {
        val calls = mutableListOf<String>()
        showBottomBar(calls = calls, compact = true)

        bottomLabels.forEach { label ->
            compose.onNodeWithText(label).assertDoesNotExist()
            bottomAction(label, compact = true)
                .assertIsDisplayed().assertHasClickAction().assertIsNotSelected()
                .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        }
        exerciseBottomActions(calls, compact = true)
    }

    private fun showHeader(
        calls: MutableList<String>,
        compact: Boolean = false,
        canUndo: Boolean = true,
        canRedo: Boolean = true,
        widthDp: Int = 320,
        multiPane: Boolean = false
    ) {
        compose.setContent {
            NarrowLargeFontFixture(widthDp = widthDp) {
                ChapterEditorHeader(
                    title = LONG_TITLE,
                    bookTitle = BOOK_TITLE,
                    wordCount = 1234,
                    canUndo = canUndo,
                    canRedo = canRedo,
                    compact = compact,
                    onBack = { calls += "back" },
                    onEditTitle = { calls += "title" },
                    onNewChapter = { calls += "new" },
                    onUndo = { calls += "undo" },
                    onRedo = { calls += "redo" },
                    onPreview = { calls += "preview" },
                    onScrollToTop = { calls += "top" },
                    onToggleCatalog = if (multiPane) ({ calls += "catalog" }) else null,
                    onFocusMode = if (multiPane) ({ calls += "focus" }) else null,
                    onOpenAi = { calls += "ai" }
                )
            }
        }
        compose.onNodeWithTag(FIXTURE_TAG).assertWidthIsEqualTo(widthDp.dp)
    }

    private fun showBottomBar(calls: MutableList<String>, compact: Boolean = false) {
        compose.setContent {
            var activePanel by remember { mutableStateOf<String?>(null) }
            NarrowLargeFontFixture {
                EditorBottomBar(
                    activePanel = activePanel,
                    compact = compact,
                    onOneKeyFormat = { calls += "one-key" },
                    onOpen = { key ->
                        calls += key
                        activePanel = key
                    }
                )
            }
        }
        compose.onNodeWithTag(FIXTURE_TAG).assertWidthIsEqualTo(320.dp)
    }

    private fun exerciseBottomActions(calls: List<String>, compact: Boolean) {
        bottomAction("一键排版", compact).performClick().assertIsNotSelected()
        listOf("样式", "排版", "查看", "工具箱").forEach { selectedLabel ->
            bottomAction(selectedLabel, compact).performClick()
            bottomLabels.forEach { label ->
                val action = bottomAction(label, compact)
                if (label == selectedLabel) action.assertIsSelected() else action.assertIsNotSelected()
            }
        }
        // Formatting is an immediate command: it must not replace the currently selected panel.
        bottomAction("一键排版", compact).performClick().assertIsNotSelected()
        bottomAction("工具箱", compact).assertIsSelected()
        compose.runOnIdle {
            assertEquals(listOf("one-key", "style", "format", "view", "toolbox", "one-key"), calls)
        }
    }

    private fun bottomAction(label: String, compact: Boolean): SemanticsNodeInteraction =
        if (compact) compose.onNodeWithContentDescription(label) else compose.onNodeWithText(label)

    @Composable
    private fun NarrowLargeFontFixture(widthDp: Int = 320, content: @Composable () -> Unit) {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, 1.3f)) {
            LianWenQiTheme {
                // Keep the fixture independent from the emulator's configured screen size/font scale.
                Box(Modifier.width(widthDp.dp).testTag(FIXTURE_TAG)) { content() }
            }
        }
    }

    private val bottomLabels = listOf("一键排版", "样式", "排版", "查看", "工具箱")

    private companion object {
        const val FIXTURE_TAG = "chapter-editor-chrome-320dp-font130"
        const val LONG_TITLE = "第十二章：漫长旅途中的旧信与未解之谜，章节标题很长仍可点击"
        const val BOOK_TITLE = "一本很长的小说书名"
        const val BOOK_AND_COUNT = "$BOOK_TITLE · 1234 字"
    }
}
