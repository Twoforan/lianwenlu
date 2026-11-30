package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Handyman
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
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.ui.theme.LianWenQiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChapterEditorToolboxPanelUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun fourShareActionsStayInOneRowAndInvokeTheirOwnCallbacks() {
        val shared = mutableListOf<String>()
        showPanel(onShare = { shared += it })
        val labels = listOf("生成图片", "txt", "word", "pdf")
        val bounds = labels.map { compose.onNodeWithText(it).assertIsDisplayed().fetchSemanticsNode().boundsInRoot }
        bounds.forEach { assertEquals(bounds.first().top, it.top, 0.5f) }
        labels.forEach { compose.onNodeWithText(it).performClick() }
        compose.runOnIdle { assertEquals(labels, shared) }
        compose.onNodeWithContentDescription("关闭工具箱").assertIsDisplayed()
    }

    @Test
    fun namingFiltersReachTheGeneratorAndTheResultInsertsWithANewline() {
        var personArgs: Triple<Int, Int, Int>? = null
        var placeArgs: Pair<Int, Int>? = null
        var inserted = ""
        showPanel(
            onPerson = { count, gender, length -> personArgs = Triple(count, gender, length); listOf("林川", "陈知") },
            onPlace = { count, length -> placeArgs = count to length; listOf("青石渡", "落云镇") },
            onInsert = { inserted = it }
        )
        compose.onNodeWithText("人名生成").assertIsSelected()
        compose.onNodeWithText("4字").performScrollTo().assertIsOn()
        compose.onNodeWithContentDescription("取名数量").performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(8f)) }
        compose.onNodeWithText("男").performScrollTo().performClick().assertIsOn()
        compose.onNodeWithText("2字").performClick().assertIsOn()
        compose.onNodeWithText("4字").assertIsOff()
        compose.onNodeWithText("生成").performScrollTo().performClick()
        compose.onNodeWithText("林川、陈知").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertEquals(Triple(8, 1, 2), personArgs) }

        compose.onNodeWithText("地名生成").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithText("男").assertDoesNotExist()
        compose.onNodeWithText("女").assertDoesNotExist()
        compose.onNodeWithText("3字").performScrollTo().performClick().assertIsOn()
        compose.onNodeWithText("生成").performScrollTo().performClick()
        compose.onNodeWithText("插入正文").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(8 to 3, placeArgs)
            assertEquals("\n青石渡、落云镇", inserted)
        }
        compose.onNodeWithText("点击「生成」获取随机名字").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("插入正文").assertDoesNotExist()
    }

    @Test
    fun optionalAiAndKeepScreenToolsRemainUsable() {
        var prompt = ""
        var keepScreen = false
        showPanel(onAi = { prompt = it }, onKeepScreen = { keepScreen = it })
        compose.onNodeWithText("女").performScrollTo().performClick()
        compose.onNodeWithText("更多工具").performScrollTo().performClick().assertIsOn()
        compose.onNodeWithText("AI 人名").performScrollTo().performClick()
        compose.runOnIdle {
            assertTrue(prompt.contains("女性"))
            assertTrue(prompt.contains("4个汉字"))
        }
        compose.onNodeWithText("AI 测试结果").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("保持屏幕常亮").performScrollTo().performClick().assertIsOn()
        compose.runOnIdle { assertTrue(keepScreen) }
    }

    @Test
    fun narrowLargeFontPanelScrollsToResultsAndKeepsCloseActionVisible() {
        var dismissed = false
        showPanel(width = 320, fontScale = 1.3f, onDismiss = { dismissed = true })
        compose.onNodeWithText("4字").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("生成").performScrollTo().performClick()
        compose.onNodeWithTag("chapter-toolbox-result").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("更多工具").performScrollTo().performClick()
        compose.onNodeWithText("保持屏幕常亮").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("关闭工具箱").assertIsDisplayed().performClick()
        compose.runOnIdle { assertTrue(dismissed) }
    }

    private fun showPanel(
        width: Int = 440,
        fontScale: Float = 1f,
        onShare: (String) -> Unit = {},
        onPerson: (Int, Int, Int) -> List<String> = { _, _, _ -> listOf("欧阳清和") },
        onPlace: (Int, Int) -> List<String> = { _, _ -> listOf("青石古镇") },
        onInsert: (String) -> Unit = {},
        onAi: (String) -> Unit = {},
        onKeepScreen: (Boolean) -> Unit = {},
        onDismiss: () -> Unit = {}
    ) {
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
                LianWenQiTheme(darkTheme = false) {
                    var keepScreenOn by remember { mutableStateOf(false) }
                    Box(Modifier.width(width.dp)) {
                        EditorPanelSheet("工具箱", Icons.Filled.Handyman, onDismiss) {
                            ToolboxPanel(
                                keepScreenOn = keepScreenOn,
                                onKeepScreenOn = { keepScreenOn = it; onKeepScreen(it) },
                                onShareImage = { onShare("生成图片") },
                                onShareTxt = { onShare("txt") },
                                onShareWord = { onShare("word") },
                                onSharePdf = { onShare("pdf") },
                                onLocalPerson = onPerson, onLocalPlace = onPlace,
                                onAiGenerate = { prompt, result -> onAi(prompt); result("AI 测试结果") },
                                onInsert = onInsert
                            )
                        }
                    }
                }
            }
        }
    }
}
