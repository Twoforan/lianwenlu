package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReaderFirstFrameUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun onlyReportsAfterReadyContentHasDrawnAndDoesNotReplayAfterRecomposition() {
        var ready by mutableStateOf(false)
        var color by mutableStateOf(Color.Red)
        var calls = 0
        compose.setContent {
            Box(Modifier.size(80.dp).background(color).readerFirstFrame(ready) { calls++ })
        }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(0, calls) }
        compose.runOnIdle { ready = true }
        compose.waitUntil(10_000) { calls == 1 }
        compose.runOnIdle { color = Color.Blue }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(1, calls) }
    }
}
