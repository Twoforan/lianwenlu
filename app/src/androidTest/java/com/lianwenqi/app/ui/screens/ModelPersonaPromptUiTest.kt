package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.creativepersona.prompt.CreativePersonaPromptProfile
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.ui.theme.LianWenQiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Isolated forms only: no user database, providers, or network requests. */
@RunWith(AndroidJUnit4::class)
class ModelPersonaPromptUiTest {
    @get:Rule val rule = createComposeRule()
    private val profiles = listOf(
        CreativePersonaPromptProfile(7, "克制叙事人格", "通过人物行动呈现叙事。"),
        CreativePersonaPromptProfile(8, "尚未完成", "")
    )

    @Test fun selectingSavingReopeningAndClearingPersonaPreservesThePreset() {
        var model = AiModel(id = 3, providerId = 1, name = "fixture", systemPrompt = "原有预设")
        var visible by mutableStateOf(true)
        rule.setContent {
            LianWenQiTheme(darkTheme = false) {
                if (visible) ModelDetailDialog(
                    model = model, modelPrompts = emptyList(), creativePersonaProfiles = profiles,
                    onDismiss = { visible = false }, onDelete = {},
                    onSave = { model = it; visible = false }
                )
            }
        }
        rule.onNodeWithText("模型设置").assertIsDisplayed().performClick()
        rule.onNodeWithText("保存").assertIsDisplayed()
        val form = rule.onNode(hasScrollAction() and hasAnyDescendant(hasText("浏览提示词库")))
        rule.onNodeWithText("不使用人格档案").performScrollTo().assertIsDisplayed().performClick()
        form.performScrollToNode(hasText("尚未完成（尚未提炼人格）"))
        rule.onNodeWithText("尚未完成（尚未提炼人格）").assertIsDisplayed().assertIsNotEnabled()
        form.performScrollToNode(hasText(profiles.first().name))
        rule.onNodeWithText(profiles.first().name).assertIsDisplayed().performClick()
        rule.onNodeWithText("保存").assertIsDisplayed().performClick()
        rule.runOnIdle {
            assertEquals(7L, model.creativePersonaProfileId)
            assertEquals("原有预设", model.systemPrompt)
            visible = true
        }
        rule.onNodeWithText(profiles.first().name).performScrollTo().assertIsDisplayed().performClick()
        form.performScrollToNode(hasText("不使用人格档案"))
        rule.onNodeWithText("不使用人格档案").assertIsDisplayed().performClick()
        rule.onNodeWithText("保存").assertIsDisplayed().performClick()
        rule.runOnIdle {
            assertEquals(null, model.creativePersonaProfileId)
            assertEquals("原有预设", model.systemPrompt)
        }
    }

    @Test fun longSelectionAndDropdownStayAlignedWithPresetOnNarrowLargeFontLayout() {
        val name = "用于检查窄屏回显与长名称省略的人格档案名称".repeat(3)
        var selected by mutableStateOf<Long?>(7)
        rule.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, 1.3f)) {
                LianWenQiTheme(darkTheme = false) {
                    Column(Modifier.width(320.dp).padding(16.dp)) {
                        DialogSystemPrompt(
                            value = "原有预设", prompts = emptyList(), onValueChange = {},
                            personaProfiles = listOf(CreativePersonaPromptProfile(7, name, "人格正文")),
                            selectedPersonaId = selected, onPersonaChange = { selected = it }
                        )
                    }
                }
            }
        }
        val preset = rule.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInRoot
        val field = rule.onNodeWithText(name).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals(preset.left, field.left, 1f)
        assertEquals(preset.right, field.right, 1f)
        rule.onNodeWithText(name).performClick()
        val item = rule.onAllNodesWithText(name)[1].assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals(field.left, item.left, 1f)
        assertEquals(field.right, item.right, 1f)
        val directory = requireNotNull(InstrumentationRegistry.getInstrumentation().targetContext
            .getExternalFilesDir("persona-prompt-review")).apply { mkdirs() }
        File(directory, "narrow-large-font-expanded.png").outputStream().use {
            rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        rule.onNodeWithText("不使用人格档案").performClick()
        rule.runOnIdle { assertEquals(null, selected) }
        rule.onNodeWithText("不使用人格档案").assertIsDisplayed()
    }

    @Test fun missingSelectionAndEmptyListCanBeCleared() {
        var selected by mutableStateOf<Long?>(99)
        rule.setContent {
            LianWenQiTheme(darkTheme = false) {
                Column(Modifier.padding(16.dp)) {
                    DialogSystemPrompt(
                        value = "预设保留", prompts = emptyList(), onValueChange = {},
                        personaProfiles = emptyList(), selectedPersonaId = selected,
                        onPersonaChange = { selected = it }
                    )
                }
            }
        }
        rule.onNodeWithText("人格档案不可用").assertIsDisplayed().performClick()
        rule.onNodeWithText("暂无人格档案，请先在「创作人格」中创建并提炼人格。").assertIsDisplayed()
        rule.onNodeWithText("不使用人格档案").performClick()
        rule.runOnIdle { assertTrue(selected == null) }
        rule.onNodeWithText("预设保留").assertIsDisplayed()
    }
}
