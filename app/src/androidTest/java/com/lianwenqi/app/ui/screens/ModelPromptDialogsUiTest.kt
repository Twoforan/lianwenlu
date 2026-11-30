package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.data.entity.Prompt
import com.lianwenqi.app.data.entity.PromptType
import com.lianwenqi.app.ui.theme.LianWenQiTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 模型提示词选择使用纯内存数据，不触及用户提示词库、模型和网络。 */
@RunWith(AndroidJUnit4::class)
class ModelPromptDialogsUiTest {
    @get:Rule val rule = createComposeRule()
    private val writing = Prompt(id = 911L, title = "小说创作助手", type = PromptType.MODEL,
        content = "你是一位小说创作助手。请遵循作者设定，保持叙述风格一致，提供清晰具体的写作建议。")
    private val character = writing.copy(id = 912L, title = "人物设定", content = "围绕 HERO 的目标、动机和冲突，完善人物的心理描写。")
    private val quick = writing.copy(id = 913L, title = "快捷提示词不应出现", type = PromptType.QUICK)

    @Test fun filtersModelTypeAndSearchesTitleAndBodyWithClearableNoResults() {
        var picked: Prompt? = null
        show { ModelPromptPickerDialog(listOf(writing, character, quick), {}, { picked = it }) }
        rule.onNodeWithText(quick.title).assertDoesNotExist()
        rule.onNodeWithText("模型提示词 · 2 条").assertIsDisplayed()
        screenshot("library", "model-prompt-picker")
        val search = rule.onNodeWithTag("model-prompt-search")
        search.performTextReplacement(" hero ")
        search.performImeAction()
        rule.onNodeWithText(character.title).assertIsDisplayed()
        rule.onNodeWithText(writing.title).assertDoesNotExist()
        search.performTextReplacement("没有匹配的内容")
        search.performImeAction()
        rule.onNodeWithText("没有找到匹配的提示词").performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag("model-prompt-picker-close").assertIsDisplayed()
        rule.onNodeWithTag("model-prompt-empty-clear").performScrollTo().performClick()
        rule.onNodeWithText(writing.title).performScrollTo().performClick()
        rule.runOnIdle { assertEquals(writing, picked) }
    }

    @Test fun quickPromptsAloneShowModelLibraryEmptyStateAndOneCloseAction() {
        var dismissed = 0
        show { ModelPromptPickerDialog(listOf(quick), { dismissed++ }, {}) }
        rule.onNodeWithText("还没有模型提示词").performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag("model-prompt-empty-clear").assertDoesNotExist()
        screenshot("empty", "model-prompt-picker")
        rule.onNodeWithTag("model-prompt-picker-close").assertIsDisplayed().performClick()
        rule.runOnIdle { assertEquals(1, dismissed) }
    }

    @Test fun longPromptCanExpandBeforePickingFullContent() {
        val long = writing.copy(content = writing.content.repeat(12))
        var picked: Prompt? = null
        show { ModelPromptPickerDialog(listOf(long), {}, { picked = it }) }
        rule.onNodeWithText("展开全文").performScrollTo().performClick()
        rule.runOnIdle { assertNull(picked) }
        rule.onNodeWithText("收起全文").performScrollTo().performClick()
        rule.onNodeWithText(long.title).performScrollTo().performClick()
        rule.runOnIdle { assertEquals(long.content, picked!!.content) }
    }

    @Test fun nightLargeTextKeepsCloseActionAndEmptySearchReachable() {
        show(night = true, large = true) { ModelPromptPickerDialog(listOf(writing, character), {}, {}) }
        rule.onNodeWithTag("model-prompt-search").performScrollTo().performTextReplacement("找不到")
        rule.onNodeWithTag("model-prompt-search").performImeAction()
        rule.onNodeWithText("没有找到匹配的提示词").performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag("model-prompt-picker-close").assertIsDisplayed()
        rule.onNodeWithTag("model-prompt-empty-clear").performScrollTo().performClick()
        rule.onNodeWithText(writing.title).performScrollTo().assertIsDisplayed()
        screenshot("library-night-large", "model-prompt-picker")
    }

    private fun show(night: Boolean = false, large: Boolean = false, content: @Composable () -> Unit) {
        rule.setContent {
            LianWenQiTheme(darkTheme = night) {
                val original = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(original.density * if (large) 1.25f else 1f, if (large) 1.5f else 1f)) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { content() }
                }
            }
        }
    }

    private fun screenshot(name: String, tag: String) {
        val bitmap = rule.onNodeWithTag(tag).captureToImage().asAndroidBitmap()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val folder = File(context.getExternalFilesDir(null), "model-dialog-ui").apply { mkdirs() }
        File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
