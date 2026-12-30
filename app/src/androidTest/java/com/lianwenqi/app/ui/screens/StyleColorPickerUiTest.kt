package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.ui.theme.LianWenQiTheme
import com.lianwenqi.app.util.ReaderSettings
import com.lianwenqi.app.util.StyleSettings
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StyleColorPickerUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun editorCustomColorsApplyOnlyOnConfirmAndReopenWithSavedColor() {
        exercisePanel(readerMode = false)
    }

    @Test
    fun readerUsesTheSameCustomColorDialogAndKeepsOtherSettings() {
        exercisePanel(readerMode = true)
    }

    @Test
    fun largeFontDarkDialogKeepsActionsReachableAndCloseDiscardsSelection() {
        var visible by mutableStateOf(true)
        var confirmations = 0
        var dismissals = 0
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, 2f)) {
                LianWenQiTheme(darkTheme = true) {
                    if (visible) {
                        ReaderColorPickerDialog(
                            title = "自定义阅读背景", initial = RED,
                            onConfirm = { confirmations++; visible = false },
                            onDismiss = { dismissals++; visible = false }
                        )
                    }
                }
            }
        }
        compose.onNodeWithText("取消").assertIsDisplayed()
        compose.onNodeWithText("确定").assertIsDisplayed()
        compose.onNodeWithTag(WHEEL).performScrollTo().performTouchInput { click(center) }
        compose.onNodeWithText("#804040").performScrollTo().assertIsDisplayed()
        saveScreenshot("color-picker-dark-large-font.png")
        compose.onNodeWithContentDescription("关闭自定义阅读背景").assertIsDisplayed().performClick()
        compose.onNodeWithTag(DIALOG).assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(0, confirmations)
            assertEquals(1, dismissals)
        }
    }

    private fun exercisePanel(readerMode: Boolean) {
        val initial = StyleSettings(textColor = RED, backgroundColor = RED, fontSizeSp = 23f, bold = true, italic = true)
        val initialReader = ReaderSettings()
        var style by mutableStateOf(initial)
        var reader by mutableStateOf(initialReader)
        compose.setContent {
            LianWenQiTheme(darkTheme = false) {
                Box(Modifier.width(320.dp)) {
                    if (readerMode) {
                        ReaderStylePanel(
                            style = style, reader = reader,
                            onStyle = { update -> style = update(style) },
                            onReader = { update -> reader = update(reader) },
                            onImportFont = {}, onImportImage = {}, onDeleteImage = {}, onDismiss = {}
                        )
                    } else {
                        StylePanel(
                            style = style, importedFonts = emptySet(),
                            onStyle = { update -> style = update(style) },
                            onImportFont = {}, onDeleteFont = {}
                        )
                    }
                }
            }
        }
        compose.onNodeWithContentDescription("自定义文字颜色").performScrollTo().performClick()
        compose.onNodeWithTag(DIALOG).assertIsDisplayed()
        compose.onNodeWithText("自定义字体颜色").assertIsDisplayed()
        compose.onNodeWithTag(WHEEL).performTouchInput { click(center) }
        compose.onNodeWithText("#804040").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertEquals(initial, style) }
        saveScreenshot(if (readerMode) "color-picker-reader.png" else "color-picker-editor.png")
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle { assertEquals(initial, style) }

        compose.onNodeWithContentDescription("自定义文字颜色").performScrollTo().performClick()
        compose.onNodeWithText("#804040").assertDoesNotExist()
        compose.onNodeWithTag(WHEEL).performTouchInput { click(center) }
        compose.onNodeWithText("确定").performClick()
        compose.onNodeWithTag(DIALOG).assertDoesNotExist()
        compose.runOnIdle { assertEquals(initial.copy(textColor = PICKED), style) }
        compose.onNodeWithContentDescription("自定义文字颜色").performScrollTo().performClick()
        compose.onAllNodesWithText("#804040").assertCountEquals(2)
        compose.onNodeWithContentDescription("关闭自定义字体颜色").performClick()

        compose.onNodeWithContentDescription("自定义阅读背景").performScrollTo().performClick()
        compose.onNodeWithText("自定义阅读背景").assertIsDisplayed()
        compose.onNodeWithTag(WHEEL).performTouchInput { click(center) }
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle { assertEquals(initial.copy(textColor = PICKED), style) }
        compose.onNodeWithContentDescription("自定义阅读背景").performScrollTo().performClick()
        compose.onNodeWithTag(WHEEL).performTouchInput { click(center) }
        compose.onNodeWithText("确定").performClick()
        compose.runOnIdle {
            assertEquals(initial.copy(textColor = PICKED, backgroundColor = PICKED), style)
            assertEquals(initialReader, reader)
        }
    }

    private fun saveScreenshot(name: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = requireNotNull(context.getExternalFilesDir("ui-test-screenshots"))
        check(directory.isDirectory || directory.mkdirs())
        File(directory, name).outputStream().use {
            compose.onNodeWithTag(DIALOG).captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private companion object {
        const val DIALOG = "reader-color-picker-dialog"
        const val WHEEL = "reader-color-wheel"
        val RED = 0xFFFF0000.toInt()
        val PICKED = 0xFF804040.toInt()
    }
}
