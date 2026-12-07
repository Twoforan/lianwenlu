package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.Provider
import com.lianwenqi.app.ui.theme.AppTypography
import com.lianwenqi.app.ui.theme.Indigo40
import com.lianwenqi.app.ui.theme.Indigo80
import com.lianwenqi.app.ui.theme.IndigoGrey40
import com.lianwenqi.app.ui.theme.IndigoGrey80
import com.lianwenqi.app.ui.theme.PaperDark
import com.lianwenqi.app.ui.theme.PaperLight
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 直接渲染梗概标注模型卡片：只验证内存回调与展示，不创建 ViewModel、不读写 Prefs、不调用 AI。
 * 截图输出到 externalFilesDir("ui-test-screenshots")，由隔离 runner 导出并改名到 dist/。
 */
@RunWith(AndroidJUnit4::class)
class SummaryTaggingModelUiTest {
    @get:Rule val compose = createComposeRule()

    private val providers = listOf(
        Provider(id = 1L, name = "本地演示供应商", baseUrl = "https://example.invalid/v1"),
        Provider(id = 2L, name = "中英文混合供应商名称很长用于省略", baseUrl = "https://example.invalid/v1")
    )
    private val models = listOf(
        AiModel(id = 101L, providerId = 1L, name = "writer-main", alias = "当前正文模型"),
        AiModel(id = 202L, providerId = 2L, name = "summary-model", alias = "梗概标签专用模型（长名称省略检查）")
    )

    @Test
    fun followAndCustomSelectionDispatchWithoutChangingCurrentWritingModel() {
        val selected = mutableStateOf(0L)
        val active = 101L
        compose.setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Indigo40, secondary = IndigoGrey40, background = PaperLight, surface = PaperLight
                ),
                typography = AppTypography
            ) {
                Box(Modifier.fillMaxSize().padding(16.dp)) {
                    SummaryTaggingModelCard(
                        models = models,
                        providers = providers,
                        selectedModelId = selected.value,
                        activeModelId = active,
                        palette = rememberStyleSettingsPalette(),
                        onSelectModel = { selected.value = it }
                    )
                }
            }
        }
        compose.onNodeWithText("跟随当前写作模型").assertIsDisplayed()
        compose.onNodeWithTag("summary-tagging-model-selector").performClick()
        compose.onNodeWithTag("summary-tagging-model-option-202").performClick()
        compose.runOnIdle {
            assertEquals(202L, selected.value)
            assertEquals(101L, active)
        }
        compose.onNodeWithTag("summary-tagging-model-selector").performClick()
        compose.onNodeWithTag("summary-tagging-follow").performClick()
        compose.runOnIdle {
            assertEquals(0L, selected.value)
            assertEquals(101L, active)
        }
        compose.onNodeWithTag("summary-tagging-model-selector").performClick()
        compose.onNodeWithContentDescription("关闭标注模型选择").performClick()
        compose.onNodeWithTag("summary-tagging-model-dialog").assertDoesNotExist()
    }

    @Test
    fun deletedModelDoesNotFallbackAndEmptyListStillOffersFollow() {
        val selected = mutableStateOf(999L)
        val availableModels = mutableStateOf(models)
        compose.setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Indigo40, secondary = IndigoGrey40, background = PaperLight, surface = PaperLight
                ),
                typography = AppTypography
            ) {
                Box(Modifier.fillMaxSize().padding(16.dp)) {
                    SummaryTaggingModelCard(
                        models = availableModels.value,
                        providers = providers,
                        selectedModelId = selected.value,
                        activeModelId = 101L,
                        palette = rememberStyleSettingsPalette(),
                        onSelectModel = { selected.value = it }
                    )
                }
            }
        }
        compose.onNodeWithText("所选模型已删除，请重新选择").assertIsDisplayed()
        compose.onNodeWithText("原选择已保留，不会自动改用当前写作模型").assertIsDisplayed()
        compose.onNodeWithTag("summary-tagging-model-selector").performClick()
        compose.onNodeWithText("跟随当前写作模型").assertIsDisplayed()
        compose.onNodeWithContentDescription("关闭标注模型选择").performClick()

        compose.runOnIdle { availableModels.value = emptyList() }
        compose.onNodeWithTag("summary-tagging-model-selector").performClick()
        compose.onNodeWithText("暂无已配置模型").assertIsDisplayed()
        compose.onNodeWithText("请到设置添加供应商和文本模型，再回来选择。").assertIsDisplayed()
    }

    @Test
    fun lightAndDarkCardsExportScreenshots() {
        val dark = mutableStateOf(false)
        val selected = mutableStateOf(1101L)
        val previewProviders = listOf(
            Provider(id = 11, name = "DeepSeek · 标注专用", baseUrl = "https://example.invalid/v1"),
            Provider(id = 22, name = "本地反代 · 正文写作", baseUrl = "https://example.invalid/v1"),
            Provider(id = 33, name = "自定义供应商 · 备用模型", baseUrl = "https://example.invalid/v1")
        )
        val previewModels = listOf(
            AiModel(id = 1101, providerId = 11, name = "deepseek-chat", alias = "DeepSeek Chat · 梗概打标"),
            AiModel(id = 1102, providerId = 11, name = "deepseek-reasoner", alias = "DeepSeek Reasoner"),
            AiModel(id = 2201, providerId = 22, name = "4a-pro", alias = "4a Pro · 主力写作"),
            AiModel(id = 2202, providerId = 22, name = "gpt-4.1-mini", alias = "GPT-4.1 mini"),
            AiModel(id = 3301, providerId = 33, name = "qwen-plus", alias = "Qwen Plus · 备用标注"),
            AiModel(id = 3302, providerId = 33, name = "custom-summary-model-long-name",
                alias = "自定义梗概标签模型 · 长名称展示与换行效果")
        )
        compose.setContent {
            MaterialTheme(
                colorScheme = if (dark.value) darkColorScheme(
                    primary = Indigo80, secondary = IndigoGrey80, background = PaperDark, surface = PaperDark
                ) else lightColorScheme(
                    primary = Indigo40, secondary = IndigoGrey40, background = PaperLight, surface = PaperLight
                ),
                typography = AppTypography
            ) {
                Box(Modifier.fillMaxSize().padding(16.dp)) {
                    SummaryTaggingModelCard(
                        models = previewModels,
                        providers = previewProviders,
                        selectedModelId = selected.value,
                        activeModelId = 2201L,
                        palette = rememberStyleSettingsPalette(),
                        onSelectModel = { selected.value = it }
                    )
                }
            }
        }
        compose.onNodeWithTag("summary-tagging-model-selector").performClick()
        compose.onNodeWithTag("summary-tagging-model-option-1101").assertIsDisplayed().assertIsSelected()
        compose.onNodeWithTag("summary-tagging-model-option-1102").assertIsDisplayed()
        saveScreenshot("summary-tagging-model-light.png")
        compose.onNodeWithContentDescription("关闭标注模型选择").performClick()
        compose.runOnIdle { dark.value = true }
        compose.onNodeWithTag("summary-tagging-model-selector").performClick()
        compose.onNodeWithTag("summary-tagging-model-option-1101").assertIsDisplayed().assertIsSelected()
        saveScreenshot("summary-tagging-model-dark.png")
        compose.onNodeWithTag("summary-tagging-model-options")
            .performScrollToNode(hasTestTag("summary-tagging-model-option-3302"))
        compose.onNodeWithTag("summary-tagging-model-option-3302").assertIsDisplayed()
        saveScreenshot("summary-tagging-model-dark-scrolled.png")
    }

    private fun saveScreenshot(name: String) {
        compose.waitForIdle()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = requireNotNull(context.getExternalFilesDir("ui-test-screenshots"))
        check(directory.exists() || directory.mkdirs())
        File(directory, name).outputStream().use { output ->
            compose.onNodeWithTag("summary-tagging-model-dialog").captureToImage().asAndroidBitmap()
                .compress(Bitmap.CompressFormat.PNG, 100, output)
        }
    }
}
