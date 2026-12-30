package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.systemBars
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.util.FormatSettings
import com.lianwenqi.app.util.ReaderPageStyle
import com.lianwenqi.app.util.ReaderSettings
import com.lianwenqi.app.util.StyleSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import androidx.compose.material3.TextField
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.lianwenqi.app.data.LayoutMode
import com.lianwenqi.app.data.entity.ChatSession
import com.lianwenqi.app.ui.LocalWindowLayout
import com.lianwenqi.app.ui.WindowLayout
import com.lianwenqi.app.ui.theme.LianWenQiTheme
import org.junit.Rule
import org.junit.Test

class TabletWorkspaceUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun rightPageBookmarkSurvivesSwitchingToASingleColumnAndBack() {
        var width by mutableStateOf(960)
        var pending by mutableStateOf<ReaderSeekRequest?>(null)
        var visible by mutableStateOf<ReaderVisiblePage?>(null)
        val chapter = Chapter(id = 1L, bookId = 1L, title = "", sortOrder = 0,
            content = (1..180).joinToString("\n") { "line $it" })
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f),
                LocalWindowLayout provides WindowLayout(LayoutMode.AUTO, width)) {
                Box(Modifier.requiredSize(width.dp, 440.dp).consumeWindowInsets(WindowInsets.systemBars)) {
                    PagedReader(chapter, StyleSettings(fontSizeSp = 16f), FormatSettings(indent = 0),
                        ReaderSettings(pageStyle = ReaderPageStyle.NONE, twoPageSpreads = true),
                        pageStyle = ReaderPageStyle.NONE, navTick = 0, navDir = 1,
                        seekRequest = pending, onSeekApplied = { pending = null },
                        previousChapterData = null, nextChapterData = null,
                        onToggleMenu = {}, onPrevChapter = {}, onNextChapter = {},
                        onProgress = { _, _ -> }, onVisiblePage = { visible = it })
                }
            }
        }
        compose.waitUntil(10_000) { visible != null }
        val spread = requireNotNull(visible)
        val offset = spread.endOffset - 2
        compose.runOnIdle { pending = ReaderSeekRequest(chapter.id, 0f, characterOffset = offset) }
        compose.waitUntil(10_000) { pending == null }
        compose.runOnIdle { width = 390 }
        compose.mainClock.advanceTimeBy(250L)
        compose.waitForIdle()
        val single = requireNotNull(visible)
        assertTrue(single.startOffset > spread.startOffset)
        assertTrue(single.contains(offset))
        compose.runOnIdle { width = 960 }
        compose.mainClock.advanceTimeBy(250L)
        compose.waitForIdle()
        assertEquals(spread, visible)
    }

    @Test fun changingWindowWidthKeepsTheActiveSessionAndComposer() {
        var width by mutableStateOf(1024)
        var current by mutableStateOf(1L)
        val sessions = listOf(ChatSession(id = 1, title = "One"), ChatSession(id = 2, title = "Two"))
        compose.setContent {
            LianWenQiTheme(darkTheme = false) {
                CompositionLocalProvider(LocalWindowLayout provides WindowLayout(LayoutMode.AUTO, width)) {
                    Box(Modifier.requiredWidth(width.dp)) {
                        ChatWorkspace(sessions, current, emptyList(), { it.id }, { it.title }, { it.bookId },
                            onOpen = { current = it }, onManage = {}) {
                            var draft by remember { mutableStateOf("") }
                            TextField(draft, { draft = it }, Modifier.testTag("draft"))
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("Two").performClick()
        compose.onNodeWithTag("draft").performTextInput("chapter draft")
        compose.runOnIdle { width = 390 }
        compose.onNodeWithTag("session-pane").assertDoesNotExist()
        compose.onNodeWithTag("draft").assertTextEquals("chapter draft")
        compose.runOnIdle { width = 1280 }
        compose.onNodeWithText("Two").assertIsSelected()
        compose.onNodeWithTag("draft").assertTextEquals("chapter draft")
    }
}
