package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.IntSize
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReaderEntryLayoutUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun immersiveEntryWaitsForHiddenBarsAndStableViewportThenStaysReady() {
        var size by mutableStateOf(IntSize(1080, 2200))
        var bars by mutableStateOf(WindowInsets(top = 80, bottom = 60))
        var visible by mutableStateOf(true)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val ready = rememberReaderEntryReady(true, size, bars, visible)
            Text(if (ready) "正文与菜单" else "阅读背景")
        }
        compose.onNodeWithText("阅读背景").assertIsDisplayed()

        // Visibility can change before the animated Insets reach zero.
        compose.runOnIdle { visible = false }
        compose.mainClock.advanceTimeBy(160)
        compose.onNodeWithText("阅读背景").assertIsDisplayed()
        compose.runOnIdle { bars = WindowInsets(0, 0, 0, 0) }
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(64)
        compose.onNodeWithText("阅读背景").assertIsDisplayed()

        // A late decor resize must restart settling instead of revealing the shorter page.
        compose.runOnIdle { size = IntSize(1080, 2340) }
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(80)
        compose.onNodeWithText("阅读背景").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(80)
        compose.onNodeWithText("正文与菜单").assertIsDisplayed()

        // Transient bars and rotation must preserve the already-created reader.
        compose.runOnIdle {
            visible = true
            bars = WindowInsets(top = 80, bottom = 60)
            size = IntSize(2340, 1080)
        }
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithText("正文与菜单").assertIsDisplayed()
    }

    @Test
    fun nonImmersiveEntryIsImmediateAndLaterEnablingFullscreenDoesNotHideContent() {
        var immersive by mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val ready = rememberReaderEntryReady(
                immersive, IntSize(1080, 2200), WindowInsets(top = 80), true
            )
            Text(if (ready) "正文与菜单" else "阅读背景")
        }
        compose.onNodeWithText("正文与菜单").assertIsDisplayed()
        compose.runOnIdle { immersive = true }
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithText("正文与菜单").assertIsDisplayed()
    }

    @Test
    fun systemRefusingToHideBarsCannotLeaveReaderOnBackgroundIndefinitely() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val ready = rememberReaderEntryReady(
                true, IntSize(1080, 2200), WindowInsets(top = 80), true
            )
            Text(if (ready) "正文与菜单" else "阅读背景")
        }
        compose.mainClock.advanceTimeBy(800)
        compose.onNodeWithText("阅读背景").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(240)
        compose.onNodeWithText("正文与菜单").assertIsDisplayed()
    }

    @Test
    fun disablingImmersionDuringEntryRevealsReaderImmediately() {
        var immersive by mutableStateOf(true)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val ready = rememberReaderEntryReady(
                immersive, IntSize(1080, 2200), WindowInsets(top = 80), true
            )
            Text(if (ready) "正文与菜单" else "阅读背景")
        }
        compose.onNodeWithText("阅读背景").assertIsDisplayed()
        compose.runOnIdle { immersive = false }
        compose.mainClock.advanceTimeBy(32)
        compose.onNodeWithText("正文与菜单").assertIsDisplayed()
    }
}
