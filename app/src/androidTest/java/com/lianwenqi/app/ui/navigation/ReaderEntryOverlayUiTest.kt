package com.lianwenqi.app.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReaderEntryOverlayUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun sourceRemainsVisibleAndBlocksTouchesUntilReaderIsReadyThenRevealsTheReader() {
        var ready by mutableStateOf(false)
        var shown by mutableStateOf(true)
        var taps = 0
        val source = ImageBitmap(8, 8).also {
            Canvas(it).drawRect(0f, 0f, 8f, 8f, Paint().apply { color = Color.Red })
        }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Box(Modifier.size(160.dp).testTag("entry-root")) {
                Box(Modifier.fillMaxSize().background(Color.Blue).clickable { taps++ })
                if (shown) ReaderEntryOverlay(source, Offset.Zero, Color.Red, ready, { shown = false }, {})
            }
        }
        compose.onRoot().performTouchInput { click(center) }
        compose.mainClock.advanceTimeBy(320)
        compose.runOnIdle { assertEquals(0, taps) }
        assertColor(Color.Red)
        compose.runOnIdle { ready = true }
        compose.mainClock.advanceTimeBy(240)
        compose.waitForIdle()
        compose.runOnIdle { assertTrue(!shown) }
        assertColor(Color.Blue)
        compose.onRoot().performTouchInput { click(center) }
        compose.runOnIdle { assertEquals(1, taps) }
    }

    @Test
    fun slowLoadingKeepsTheSourceAndProvidesAWorkingReturnButton() {
        var dismissed = false
        var backed = false
        val source = ImageBitmap(8, 8)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ReaderEntryOverlay(source, Offset.Zero, Color.Red, false, { dismissed = true }, { backed = true })
        }
        compose.mainClock.advanceTimeBy(8_200)
        compose.runOnIdle { assertTrue(!dismissed) }
        compose.onNodeWithText("返回原页面").performClick()
        compose.runOnIdle { assertTrue(backed) }
    }

    private fun assertColor(expected: Color) {
        val pixels = compose.onNodeWithTag("entry-root").captureToImage().toPixelMap()
        assertEquals(expected, pixels[pixels.width / 2, pixels.height / 2])
    }
}
