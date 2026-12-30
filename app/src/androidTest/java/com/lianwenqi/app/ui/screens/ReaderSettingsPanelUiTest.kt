package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.util.FormatSettings
import com.lianwenqi.app.util.ReaderPageStyle
import com.lianwenqi.app.util.ReaderSettings
import com.lianwenqi.app.util.StyleSettings
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Real panel interactions in a narrow, large-font fixture; no Reader ViewModel or database. */
@RunWith(AndroidJUnit4::class)
class ReaderSettingsPanelUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun fontSizeSupportsAccessibilityAndTouchWithoutChangingOtherSettings() {
        val state = showPanel()
        compose.onNodeWithText("阅读设置").assertIsDisplayed()
        saveScreenshot("reader-settings-top.png")

        compose.onNodeWithContentDescription("正文字号")
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.SetProgress) { setProgress -> setProgress(24f) }
        compose.onNodeWithText("24sp").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(state.initialStyle.copy(fontSizeSp = 24f), state.style)
            assertEquals(state.initialFormat, state.format)
            assertEquals(state.initialReader, state.reader)
        }

        // Start inside the physical track: Slider expands its accessibility bounds beyond its hit area.
        compose.onNodeWithContentDescription("正文字号").performTouchInput {
            swipe(
                start = Offset(width * 0.5f, centerY),
                end = Offset(width * 0.85f, centerY),
                durationMillis = 500
            )
        }
        saveScreenshot("reader-settings-drag.png")
        compose.runOnIdle {
            assertTrue("Dragging right must increase the displayed font size; actual=${state.style.fontSizeSp}", state.style.fontSizeSp > 24f)
            assertTrue(state.style.fontSizeSp <= 40f)
            assertEquals(state.initialStyle, state.style.copy(fontSizeSp = state.initialStyle.fontSizeSp))
            assertEquals(state.initialFormat, state.format)
            assertEquals(state.initialReader, state.reader)
        }
    }

    @Test
    fun formattingAndFourMarginsCanBeChangedIndependentlyAfterScrolling() {
        val state = showPanel()
        compose.onNodeWithContentDescription("下边距").assertIsNotDisplayed()

        var expected = state.initialFormat.copy(lineSpacing = 2.25f)
        changeFormatSlider("行距", 2.25f, expected, state)
        expected = expected.copy(blankLines = 2)
        changeFormatSlider("段距", 2f, expected, state)
        expected = expected.copy(indent = 3)
        changeFormatSlider("首行缩进", 3f, expected, state)
        expected = expected.copy(readerPadStart = 8)
        changeFormatSlider("左边距", 8f, expected, state)
        expected = expected.copy(readerPadEnd = 32)
        changeFormatSlider("右边距", 32f, expected, state)
        expected = expected.copy(readerPadTop = 20)
        changeFormatSlider("上边距", 20f, expected, state)
        expected = expected.copy(readerPadBottom = 28)
        changeFormatSlider("下边距", 28f, expected, state)

        compose.onNodeWithText("阅读设置").assertIsDisplayed()
        compose.onNodeWithContentDescription("关闭阅读设置").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(state.initialStyle, state.style)
            assertEquals(state.initialReader, state.reader)
            assertEquals(false, state.immersive)
        }
    }

    @Test
    fun hiddenBehaviorSwitchesRemainReachableAndHeaderCanDismissThePanel() {
        val state = showPanel()
        compose.onNodeWithText("音量键翻页").assertIsNotDisplayed()

        compose.onNodeWithText("全屏阅读")
            .performScrollTo().assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
            .assertHasClickAction().assertIsOff().performClick().assertIsOn()
        compose.runOnIdle { assertEquals(true, state.immersive) }

        compose.onNodeWithText("音量键翻页")
            .performScrollTo().assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
            .assertHasClickAction().assertIsOff().performClick().assertIsOn()
        compose.runOnIdle {
            assertEquals(state.initialReader.copy(volumeKeys = true), state.reader)
            assertEquals(true, state.immersive)
            assertEquals(state.initialStyle, state.style)
            assertEquals(state.initialFormat, state.format)
        }
        saveScreenshot("reader-settings-bottom.png")

        compose.onNodeWithText("音量键翻页").performClick().assertIsOff()
        compose.runOnIdle { assertEquals(state.initialReader, state.reader) }
        compose.onNodeWithText("阅读设置").assertIsDisplayed()
        compose.onNodeWithContentDescription("关闭阅读设置")
            .assertIsDisplayed().assertHasClickAction()
            .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
            .performClick()
        compose.onNodeWithText("阅读设置").assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, state.dismissCalls) }
    }

    @Test
    fun referenceWidthKeepsGroupedControlsAlignedAndFullyReachable() {
        showPanel(panelWidth = 440.dp, fontScale = 1f)
        val lineLabel = compose.onNodeWithText("行距").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val paragraphLabel = compose.onNodeWithText("段距").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals("Line and paragraph spacing share one row", lineLabel.top, paragraphLabel.top, 1f)
        assertTrue("Two-column labels must not overlap", lineLabel.right < paragraphLabel.left)
        saveScreenshot("reader-settings-reference.png")
        compose.onNodeWithText("音量键翻页").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("全屏阅读").assertIsDisplayed()
        compose.onNodeWithContentDescription("关闭阅读设置").assertIsDisplayed()
        saveScreenshot("reader-settings-reference-bottom.png")
    }

    private fun changeFormatSlider(label: String, value: Float, expected: FormatSettings, state: PanelState) {
        compose.onNodeWithContentDescription(label)
            .performScrollTo().assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.SetProgress) { setProgress -> setProgress(value) }
        compose.runOnIdle { assertEquals("Changing $label must preserve all other formatting", expected, state.format) }
    }

    private fun showPanel(panelWidth: Dp = 320.dp, fontScale: Float = 1.3f): PanelState {
        val state = PanelState()
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                MaterialTheme {
                    Column(Modifier.width(panelWidth).fillMaxHeight().background(Color(0xFFF5F6FA)).testTag(FIXTURE_TAG)) {
                        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                            Text("书籍预览", color = Color(0xFF9299AB))
                        }
                        if (state.visible) {
                            ReaderSettingsPanel(
                                style = state.style,
                                format = state.format,
                                reader = state.reader,
                                immersive = state.immersive,
                                onStyle = { update -> state.style = update(state.style) },
                                onFormat = { update -> state.format = update(state.format) },
                                onReader = { update -> state.reader = update(state.reader) },
                                onImmersive = { state.immersive = it },
                                onDismiss = {
                                    state.dismissCalls++
                                    state.visible = false
                                }
                            )
                        }
                        ReaderBottomBar(
                            panel = if (state.visible) READER_PANEL_SETTINGS else null,
                            hasPrev = true,
                            hasNext = true,
                            onPrevChapter = {},
                            onNextChapter = {},
                            onEntry = {}
                        )
                    }
                }
            }
        }
        return state
    }

    private fun saveScreenshot(name: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = requireNotNull(context.getExternalFilesDir("ui-test-screenshots"))
        check(directory.isDirectory || directory.mkdirs())
        File(directory, name).outputStream().use {
            compose.onNodeWithTag(FIXTURE_TAG).captureToImage().asAndroidBitmap()
                .compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private class PanelState {
        val initialStyle = StyleSettings(fontSizeSp = 17f, bold = true)
        val initialFormat = FormatSettings(readerPadStart = 16, readerPadEnd = 24, readerPadTop = 12, readerPadBottom = 16)
        val initialReader = ReaderSettings(pageStyle = ReaderPageStyle.SIMULATION, backgroundImage = "parchment")
        var style by mutableStateOf(initialStyle)
        var format by mutableStateOf(initialFormat)
        var reader by mutableStateOf(initialReader)
        var immersive by mutableStateOf(false)
        var visible by mutableStateOf(true)
        var dismissCalls = 0
    }

    private companion object {
        const val FIXTURE_TAG = "reader-settings-fixture"
    }
}
