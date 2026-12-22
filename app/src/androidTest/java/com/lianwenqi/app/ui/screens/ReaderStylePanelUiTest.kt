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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.util.IMPORTED_FONT_PREFIX
import com.lianwenqi.app.util.ReaderBackgroundType
import com.lianwenqi.app.util.PageTurnSpeed
import com.lianwenqi.app.util.CurlStyle
import com.lianwenqi.app.util.ReaderPageStyle
import com.lianwenqi.app.util.ReaderSettings
import com.lianwenqi.app.util.StyleSettings
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReaderStylePanelUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun tapGridMovesMenuAndResets() {
        val state = showPanel(width = 360.dp, fontScale = 1f)
        compose.onNodeWithText("翻页设置").performClick()
        compose.onNodeWithText("点击区域").performClick()
        compose.onNodeWithContentDescription("第1行第1列").performClick()
        compose.onNodeWithText("无操作").performClick()
        compose.runOnIdle { assertEquals('-', state.reader.tapGrid.encoded.first()) }
        compose.onNodeWithText("恢复默认分区").performClick()
        compose.runOnIdle { assertEquals(state.initialReader, state.reader) }
    }

    @Test
    fun turnSettingsKeepModeAndRememberInkIndependently() {
        val state = showPanel(width = 440.dp, fontScale = 1f)
        compose.onNodeWithText("翻页设置").performClick()
        compose.onNodeWithText("普通").assertIsSelected()
        compose.onNodeWithText("Google").performClick().assertIsSelected()
        compose.onNodeWithText("iOS").performClick().assertIsSelected()
        compose.onNodeWithText("快速").performClick().assertIsSelected()
        compose.onNodeWithContentDescription("纸张透字程度")
            .performSemanticsAction(SemanticsActions.SetProgress) { it(0f) }
        compose.onNodeWithText("完成").performClick()
        compose.runOnIdle {
            assertEquals(state.initialReader.copy(curlStyle = CurlStyle.IOS, pageTurnSpeed = PageTurnSpeed.FAST, paperInkPercent = 0), state.reader)
        }
        compose.onNodeWithText("翻页设置").performClick()
        compose.onNodeWithText("iOS").assertIsSelected()
        compose.onNodeWithText("快速").assertIsSelected()
        compose.onNodeWithText("0%").assertIsDisplayed()
    }

    @Test
    fun referenceLayoutAndPageChoicesKeepIndependentReaderSettings() {
        val state = showPanel(width = 440.dp, fontScale = 1f)
        compose.onNodeWithText("阅读样式").assertIsDisplayed()
        compose.onNodeWithText("全书连续滚动").assertDoesNotExist()
        compose.onNodeWithText("翻页设置").assertIsDisplayed()
        compose.onNodeWithText("滚动").assertIsSelected()
        saveScreenshot("reader-style-reference.png")
        ReaderPageStyle.options.forEach { (key, label) ->
            compose.onNodeWithText(label).performScrollTo().performClick().assertIsSelected()
            compose.runOnIdle {
                assertEquals(state.initialReader.copy(pageStyle = key), state.reader)
                assertEquals(state.initialStyle, state.style)
            }
        }
        compose.onNodeWithContentDescription("关闭阅读样式").assertIsDisplayed().performClick()
        compose.onNodeWithText("阅读样式").assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, state.dismissCalls) }
    }

    @Test
    fun importedFontsSizeAndMutuallyExclusiveWeightsWorkOnNarrowLargeFontScreen() {
        val state = showPanel()
        compose.onNodeWithText("+导入字体").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, state.fontImportCalls) }
        compose.onNodeWithText("展开全部字体").performClick()
        compose.onNodeWithText("测试字体").performScrollTo().performClick().assertIsSelected()
        compose.runOnIdle { assertEquals(IMPORTED_FONT_PREFIX + "测试字体", state.style.fontLabel) }
        compose.onNodeWithText("收起全部字体").performScrollTo().performClick()
        compose.onNodeWithText("测试字体").performScrollTo().assertIsDisplayed().assertIsSelected()
        compose.onNodeWithText("宋体").performScrollTo().performClick().assertIsSelected()

        compose.onNodeWithContentDescription("字号").performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) { it(24f) }
        compose.onNodeWithText("24sp").assertIsDisplayed()
        compose.onNodeWithContentDescription("增大字号").performClick()
        compose.onNodeWithContentDescription("减小字号").performClick()
        compose.onNodeWithContentDescription("字号")
            .performSemanticsAction(SemanticsActions.SetProgress) { it(40f) }
        compose.onNodeWithContentDescription("增大字号").assertIsNotEnabled()
        compose.onNodeWithContentDescription("字号")
            .performSemanticsAction(SemanticsActions.SetProgress) { it(12f) }
        compose.onNodeWithContentDescription("减小字号").assertIsNotEnabled()

        compose.onNodeWithText("B  粗体").performScrollTo().performClick().assertIsOn()
        compose.onNodeWithText("T  细体").performClick().assertIsOn()
        compose.onNodeWithText("B  粗体").assertIsOff()
        compose.onNodeWithText("/  斜体").performClick().assertIsOn()
        compose.runOnIdle {
            assertEquals(state.initialStyle.copy(fontLabel = "宋体", fontSizeSp = 12f, thin = true, italic = true), state.style)
            assertEquals(state.initialReader, state.reader)
        }
        compose.onNodeWithText("阅读样式").assertIsDisplayed()
        saveScreenshot("reader-style-narrow.png")
    }

    @Test
    fun fontActionsAndAllStyleNamesStayVisibleAtDoubleFontScale() {
        showPanel(fontScale = 2f)
        compose.onNodeWithText("正文字体").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("+导入字体").assertIsDisplayed()
        compose.onNodeWithText("展开全部字体").assertIsDisplayed().performClick()
        compose.onNodeWithText("测试字体").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithText("B  粗体").performScrollTo().assertIsDisplayed().performClick().assertIsOn()
        compose.onNodeWithText("T  细体").assertIsDisplayed()
        compose.onNodeWithText("/  斜体").assertIsDisplayed()
        saveScreenshot("reader-style-double-font.png")
    }

    @Test
    fun colorsAndImageBackgroundsRemainReachableWithoutChangingTypography() {
        val state = showPanel(width = 440.dp, fontScale = 1f)
        // 横向色盘的 performScrollTo 只处理横向轴，先把同一行固定的自定义入口滚入纵向视口。
        compose.onNodeWithContentDescription("自定义文字颜色").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("文字颜色 #00695C").performScrollTo().performClick().assertIsSelected()
        compose.runOnIdle { assertEquals(state.initialStyle.copy(textColor = 0xFF00695C.toInt()), state.style) }
        compose.onNodeWithContentDescription("自定义文字颜色").performScrollTo().performClick()
        compose.onNodeWithText("自定义字体颜色").assertIsDisplayed()
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle { assertEquals(0xFF00695C.toInt(), state.style.textColor) }
        compose.onNodeWithContentDescription("自定义文字颜色").performClick()
        compose.onNodeWithText("确定").performClick()

        compose.onNodeWithText("纯色纸面").performScrollTo().assertIsSelected()
        compose.onNodeWithContentDescription("自定义阅读背景").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("阅读背景 #1B1B1B").performScrollTo().performClick().assertIsSelected()
        compose.runOnIdle {
            assertEquals(0xFF1B1B1B.toInt(), state.style.backgroundColor)
            assertEquals(0xFFD8D8D8.toInt(), state.style.textColor)
            assertEquals(state.initialStyle.fontSizeSp, state.style.fontSizeSp)
        }
        compose.onNodeWithContentDescription("自定义阅读背景").performClick()
        compose.onNodeWithText("自定义阅读背景").assertIsDisplayed()
        compose.onNodeWithText("取消").performClick()

        compose.onNodeWithText("背景图片").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithContentDescription("导入背景图片").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("羊皮纸").performScrollTo().performClick().assertIsSelected()
        compose.runOnIdle {
            assertEquals(state.initialReader.copy(backgroundType = ReaderBackgroundType.IMAGE), state.reader)
        }
        saveScreenshot("reader-style-backgrounds.png")
        compose.onNodeWithContentDescription("导入背景图片").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, state.imageImportCalls) }

        compose.onNodeWithContentDescription("测试背景，长按删除背景图").performScrollTo()
            .performTouchInput { longClick() }
        compose.onNodeWithText("删除背景图").assertIsDisplayed()
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle { assertEquals(emptyList<String>(), state.deleted) }
        compose.onNodeWithContentDescription("测试背景，长按删除背景图")
            .performTouchInput { longClick() }
        compose.onNodeWithText("删除").performClick()
        compose.runOnIdle { assertEquals(listOf(IMAGE_SPEC), state.deleted) }
        compose.onNodeWithText("阅读样式").assertIsDisplayed()
    }

    private fun showPanel(width: Dp = 320.dp, fontScale: Float = 1.3f): PanelState {
        val state = PanelState()
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                MaterialTheme {
                    Column(Modifier.width(width).fillMaxHeight().background(Color(0xFFF5F6FA)).testTag(FIXTURE)) {
                        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                            Text("书籍预览", color = Color(0xFF9299AB))
                        }
                        if (state.visible) {
                            ReaderStylePanel(
                                style = state.style, reader = state.reader,
                                onStyle = { update -> state.style = update(state.style) },
                                onReader = { update -> state.reader = update(state.reader) },
                                onImportFont = { state.fontImportCalls++ },
                                onImportImage = { state.imageImportCalls++ },
                                onDeleteImage = { state.deleted += it },
                                onDismiss = { state.visible = false; state.dismissCalls++ }
                            )
                        }
                        ReaderBottomBar(
                            panel = if (state.visible) READER_PANEL_STYLE else null,
                            hasPrev = true, hasNext = true, onPrevChapter = {}, onNextChapter = {}, onEntry = {}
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
            compose.onNodeWithTag(FIXTURE).captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private class PanelState {
        val initialStyle = StyleSettings(fontSizeSp = 23f, fontLabel = "宋体")
        val initialReader = ReaderSettings(
            backgroundImage = "parchment", importedFonts = setOf("测试字体|/missing/font.ttf"),
            importedImages = setOf(IMAGE_SPEC)
        )
        var style by mutableStateOf(initialStyle)
        var reader by mutableStateOf(initialReader)
        var visible by mutableStateOf(true)
        var dismissCalls = 0
        var fontImportCalls = 0
        var imageImportCalls = 0
        var deleted = emptyList<String>()
    }

    private companion object {
        const val FIXTURE = "reader-style-fixture"
        const val IMAGE_SPEC = "测试背景|/missing/background.jpg"
    }
}
