package com.lianwenqi.app.agent.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AgentResponseControlsUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun pausedActionsUseTheSameCompactHeightAsStopAndCallTheirOwnHandlers() {
        var stopped = 0
        var resumed = 0
        var ended = 0
        compose.setContent {
            MaterialTheme {
                Surface {
                    Column(Modifier.width(320.dp).padding(12.dp)) {
                        AgentResponseControls(false, { stopped++ }, {}, {})
                        AgentResponseControls(true, {}, { resumed++ }, { ended++ })
                    }
                }
            }
        }
        compose.onNodeWithText("停止响应").assertIsDisplayed()
        compose.onNodeWithText("继续").assertIsDisplayed()
        compose.onNodeWithText("结束任务").assertIsDisplayed()
        val stopHeight = compose.onNodeWithTag("agent_stop_response").fetchSemanticsNode().boundsInRoot.height
        val continueHeight = compose.onNodeWithTag("agent_continue_task").fetchSemanticsNode().boundsInRoot.height
        val endHeight = compose.onNodeWithTag("agent_end_paused_task").fetchSemanticsNode().boundsInRoot.height
        assertEquals(stopHeight, continueHeight, 1f)
        assertEquals(stopHeight, endHeight, 1f)
        saveScreenshot("task-response-controls.png")
        compose.onNodeWithTag("agent_continue_task").performClick()
        compose.onNodeWithTag("agent_end_paused_task").performClick()
        compose.onNodeWithTag("agent_stop_response").performClick()
        compose.runOnIdle {
            assertEquals(1, stopped)
            assertEquals(1, resumed)
            assertEquals(1, ended)
        }
    }

    @Test fun bothPausedActionsRemainVisibleAtLargeFontOnNarrowScreen() {
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 1.7f)) {
                MaterialTheme {
                    Surface {
                        Column(Modifier.width(280.dp).padding(12.dp)) {
                            AgentResponseControls(true, {}, {}, {})
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("继续").assertIsDisplayed()
        compose.onNodeWithText("结束任务").assertIsDisplayed()
        saveScreenshot("task-response-controls-large-font.png")
    }

    private fun saveScreenshot(name: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        val folder = File(instrumentation.targetContext.filesDir, "agent-flow-screenshots").apply { mkdirs() }
        val fileName = if (name.endsWith(".png")) name else "$name.png"
        File(folder, fileName).outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        bitmap.recycle()
    }
}
