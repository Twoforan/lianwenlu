package com.lianwenqi.app.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.data.entity.Prompt
import com.lianwenqi.app.ui.screens.ChatComposer
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 验证省略预览仍返回完整提示词，以及长列表、大字体时收起和输入区仍可访问。 */
@RunWith(AndroidJUnit4::class)
class QuickPromptPanelUiTest {
    @get:Rule val compose = createComposeRule()

    private val prompts = (1..20).map { index ->
        Prompt(
            id = index.toLong(),
            title = if (index == 1) "续写正文" else "写作提示词 $index",
            content = "请根据当前章节的梗概继续创作，保持人物性格、叙事视角与前文一致。\n" +
                "保留所有细节要求，不要因面板中的省略预览而截断实际填入的内容。".repeat(6)
        )
    }

    @Test
    fun selectingTruncatedPreviewReturnsTheCompleteOriginalPrompt() {
        val selected = mutableListOf<Prompt>()
        showPanel(prompts, onSelect = { selected += it })
        compose.onNodeWithTag("composer").assertIsDisplayed()
        compose.onNodeWithText(prompts.first().title).assertIsDisplayed()
        screenshot("light")
        compose.onNodeWithText(prompts.first().title).performClick()
        compose.runOnIdle { assertEquals(listOf(prompts.first()), selected) }
    }

    @Test
    fun narrowDarkLargeFontListKeepsHeaderAndComposerReachable() {
        val selected = mutableListOf<Prompt>()
        var dismissed = 0
        showPanel(
            prompts, width = 280.dp, dark = true, fontScale = 1.5f, maxHeight = 250.dp,
            onSelect = { selected += it }, onDismiss = { dismissed++ }
        )
        compose.onNodeWithTag("quick-prompt-list").performScrollToIndex(prompts.lastIndex)
        compose.onNodeWithText(prompts.last().title).assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("收起快捷提示词").assertIsDisplayed()
        compose.onNodeWithTag("composer").assertIsDisplayed()
        screenshot("dark-large-font")
        compose.onNodeWithContentDescription("收起快捷提示词").performClick()
        compose.runOnIdle {
            assertEquals(listOf(prompts.last()), selected)
            assertEquals(1, dismissed)
        }
    }

    @Test
    fun emptyLibraryShowsGuidanceAndCanBeDismissed() {
        var dismissed = false
        showPanel(emptyList(), onDismiss = { dismissed = true })
        compose.onNodeWithText("暂无快捷提示词").assertIsDisplayed()
        compose.onNodeWithText("在「设置 → 提示词库」添加快捷提示词后，即可在这里使用。").assertIsDisplayed()
        compose.onNodeWithTag("composer").assertIsDisplayed()
        screenshot("empty")
        compose.onNodeWithContentDescription("收起快捷提示词").performClick()
        compose.runOnIdle { assertTrue(dismissed) }
    }

    private fun showPanel(
        items: List<Prompt>,
        width: Dp = 360.dp,
        dark: Boolean = false,
        fontScale: Float = 1f,
        maxHeight: Dp = 260.dp,
        onSelect: (Prompt) -> Unit = {},
        onDismiss: () -> Unit = {}
    ) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                    Column(
                        Modifier.width(width).background(MaterialTheme.colorScheme.background)
                            .padding(12.dp).testTag("quick-prompt-preview")
                    ) {
                        QuickPromptPanel(items, onSelect, onDismiss, maxHeight = maxHeight)
                        ChatComposer(
                            value = "补充你的创作要求……", onValueChange = {},
                            placeholder = "说点什么吧……", sendEnabled = true, onSend = {},
                            modifier = Modifier.padding(top = 10.dp).testTag("composer"),
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            cursorColor = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }

    private fun screenshot(name: String) {
        val bitmap = compose.onNodeWithTag("quick-prompt-preview").captureToImage().asAndroidBitmap()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.getExternalFilesDir(null), "quick-prompts-59e77a0b/$name.png")
        file.parentFile!!.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
