package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.data.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import com.lianwenqi.app.ui.theme.LianWenQiTheme
import com.lianwenqi.app.util.FormatSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChapterEditorFormatPanelUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun slidersKeepTheirSettingsAndUseTheTwoColumnLayout() {
        var latest = FormatSettings()
        showPanel(onChange = { latest = it })

        val line = compose.onNodeWithContentDescription("行距").fetchSemanticsNode().boundsInRoot
        val paragraph = compose.onNodeWithContentDescription("段距").fetchSemanticsNode().boundsInRoot
        val indent = compose.onNodeWithContentDescription("首行缩进").fetchSemanticsNode().boundsInRoot
        val bottom = compose.onNodeWithContentDescription("底部留白").fetchSemanticsNode().boundsInRoot
        assertEquals(line.top, paragraph.top, 0.5f)
        assertEquals(indent.top, bottom.top, 0.5f)
        assertTrue(line.right < paragraph.left)
        assertTrue(indent.top > line.bottom)

        listOf("左右边距" to 18f, "行距" to 1.95f, "段距" to 1f, "首行缩进" to 3f, "底部留白" to 36f).forEach { (label, value) ->
            compose.onNodeWithContentDescription(label).performScrollTo()
                .performSemanticsAction(SemanticsActions.SetProgress) { setProgress -> assertTrue(setProgress(value)) }
            compose.waitForIdle()
        }
        compose.runOnIdle {
            assertEquals(18, latest.paddingHorizontal)
            assertEquals(1.95f, latest.lineSpacing, 0.01f)
            assertEquals(1, latest.blankLines)
            assertEquals(3, latest.indent)
            assertEquals(36, latest.paddingBottom)
        }
    }

    @Test
    fun allFourAssistOptionsToggleWithoutClosingThePanel() {
        var latest = FormatSettings()
        var dismissed = false
        showPanel(onChange = { latest = it }, onDismiss = { dismissed = true })

        listOf("快速定位上次光标", "中文冒号接双引号", "成对标点自动补全").forEach { label ->
            compose.onNodeWithText(label).performScrollTo().assertIsOn().performClick().assertIsOff()
        }
        compose.onNodeWithText("文本底线").performScrollTo().assertIsOff().performClick().assertIsOn()
        compose.runOnIdle {
            assertTrue(!latest.quickLocate && !latest.colonFollowQuote && !latest.autoPair && latest.textBaseline)
            assertTrue(!dismissed)
        }
        compose.onNodeWithContentDescription("关闭排版").assertIsDisplayed().performClick()
        compose.runOnIdle { assertTrue(dismissed) }
    }

    @Test
    fun narrowLargeFontPanelScrollsToTheLastRowAndKeepsHeaderVisible() {
        showPanel(width = 320, fontScale = 1.3f)
        compose.onNodeWithText("文本底线").performScrollTo().assertIsDisplayed().performClick().assertIsOn()
        compose.onNodeWithText("成对标点自动补全").assertIsDisplayed()
        compose.onNodeWithContentDescription("关闭排版").assertIsDisplayed()
        compose.onNodeWithText("左右边距").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("关闭排版").assertIsDisplayed()
        compose.onNodeWithText("完成").assertDoesNotExist()
        compose.onNodeWithText("正文排版").assertDoesNotExist()
    }

    @Test
    fun concurrentUpdatesPreserveOtherFieldsAndPersistBaseline() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = Prefs(context)
        val original = prefs.format.first()
        try {
            prefs.updateFormat { FormatSettings(paddingHorizontal = 0, paddingBottom = 0) }
            coroutineScope {
                repeat(20) {
                    launch(Dispatchers.Default) { prefs.updateFormat { it.copy(paddingHorizontal = it.paddingHorizontal + 1) } }
                    launch(Dispatchers.Default) { prefs.updateFormat { it.copy(paddingBottom = it.paddingBottom + 1) } }
                }
                launch(Dispatchers.Default) { prefs.updateFormat { it.copy(textBaseline = true) } }
            }
            val saved = Prefs(context).format.first()
            assertEquals(20, saved.paddingHorizontal)
            assertEquals(20, saved.paddingBottom)
            assertTrue(saved.textBaseline)
            assertEquals(FormatSettings(paddingHorizontal = 20, paddingBottom = 20, textBaseline = true), saved)
        } finally {
            prefs.updateFormat { original }
        }
    }

    private fun showPanel(
        width: Int = 440,
        fontScale: Float = 1f,
        onChange: (FormatSettings) -> Unit = {},
        onDismiss: () -> Unit = {}
    ) {
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
                LianWenQiTheme(darkTheme = false) {
                    var format by remember { mutableStateOf(FormatSettings()) }
                    Box(Modifier.width(width.dp)) {
                        EditorPanelSheet("排版", Icons.Filled.Settings, onDismiss) {
                            FormatPanel(format = format, onFormat = { update ->
                                format = update(format)
                                onChange(format)
                            })
                        }
                    }
                }
            }
        }
    }
}
