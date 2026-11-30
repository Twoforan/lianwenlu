package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.Provider
import com.lianwenqi.app.data.entity.StyleSourceType
import com.lianwenqi.app.data.style.StyleAnalysis
import com.lianwenqi.app.data.style.StyleAnalysisCodec
import com.lianwenqi.app.data.style.StyleAnalysisDraft
import com.lianwenqi.app.data.style.StyleEvidence
import com.lianwenqi.app.data.style.StyleSample
import com.lianwenqi.app.data.style.StyleSampleFormat
import com.lianwenqi.app.data.style.StyleSampleSampler
import com.lianwenqi.app.data.style.StyleSampleStatus
import com.lianwenqi.app.data.style.toAnalysisInput
import com.lianwenqi.app.ui.theme.AppTypography
import com.lianwenqi.app.ui.theme.Indigo40
import com.lianwenqi.app.ui.theme.Indigo80
import com.lianwenqi.app.ui.theme.IndigoGrey40
import com.lianwenqi.app.ui.theme.IndigoGrey80
import com.lianwenqi.app.ui.theme.PaperDark
import com.lianwenqi.app.ui.theme.PaperLight
import com.lianwenqi.app.ui.theme.Teal40
import com.lianwenqi.app.ui.theme.Teal80
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 直接渲染纯 UI：样本、模型、phase 和 draft 全在内存中，不创建 ViewModel、不读写书库、不调用 API。
 * 失败/完成状态由 fixture 显式推进，验证页面展示和回调契约；不替代分析、保存的数据层测试。
 * 截图仅写入应用 externalFilesDir("ui-test-screenshots")，统一限制到不超过 360dp 宽。
 */
@RunWith(AndroidJUnit4::class)
class StyleNewProfileUiTest {
    @get:Rule val compose = createComposeRule()

    private val models = listOf(
        AiModel(id = 7L, providerId = 1L, name = "fixture-chat", alias = "测试分析模型"),
        AiModel(id = 8L, providerId = 1L, name = "fixture-chat-alternate", alias = "备用分析模型")
    )
    private val providers = listOf(
        Provider(id = 1L, name = "内存测试供应商", baseUrl = "https://example.invalid/v1")
    )

    @Test
    fun emptyAndUnusableSamplesCannotAnalyzeButImportDispatches() {
        val fixture = PageFixture()
        showPage(fixture)
        compose.onNodeWithText("新建文风档案").assertIsDisplayed()
        compose.onNodeWithTag("style-primary-action").assertIsDisplayed().assertIsNotEnabled().performClick()
        compose.onNodeWithTag("style-import-samples").assertIsDisplayed().assertIsEnabled().performClick()
        savePageImage("style-new-profile-empty")
        compose.runOnIdle {
            assertEquals(1, fixture.importCount)
            assertEquals(0, fixture.startCount)
            fixture.samples = listOf(
                readySample().copy(text = "过短的样本", charCount = "过短的样本".length),
                readySample("broken", "损坏样本.docx", 2).copy(
                    format = StyleSampleFormat.DOCX, status = StyleSampleStatus.FAILED,
                    text = "", charCount = 0, error = "测试解析失败"
                )
            )
        }
        compose.onNodeWithText("0 个可用").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("内容少于 ${StyleSample.MIN_ANALYSIS_CHARS} 字符，无法用于分析")
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("style-primary-action").assertIsNotEnabled().performClick()
        compose.runOnIdle { assertEquals(0, fixture.startCount) }
    }

    @Test
    fun usableSampleStillRequiresSelectedModelAndFinishedParsing() {
        val fixture = PageFixture(samples = listOf(readySample()), selectedModelId = -1L)
        showPage(fixture)
        compose.onNodeWithText("请选择已配置的文本生成模型").assertIsDisplayed()
        compose.onNodeWithTag("style-primary-action").assertIsNotEnabled().performClick()
        compose.runOnIdle {
            assertEquals(0, fixture.startCount)
            fixture.selectedModelId = models.first().id
        }
        compose.onNodeWithTag("style-primary-action").assertIsEnabled()
        compose.runOnIdle { fixture.processing = true }
        compose.onNodeWithText("正在解析，请稍候").performScrollTo().assertIsNotEnabled().performClick()
        compose.onNodeWithTag("style-primary-action").assertIsNotEnabled().performClick()
        compose.runOnIdle {
            assertEquals(0, fixture.importCount)
            assertEquals(0, fixture.startCount)
            fixture.processing = false
        }
        compose.onNodeWithTag("style-primary-action").assertIsEnabled()
    }

    @Test
    fun readySamplesDispatchExactPreviewRemoveModelAndStartCallbacks() {
        val first = readySample()
        val second = readySample("street", "街巷片段.txt", 2)
        val fixture = PageFixture(samples = listOf(first, second))
        showPage(fixture)
        compose.onNodeWithText("2 个可用").performScrollTo().assertIsDisplayed()
        compose.onAllNodesWithText("预览正文")[1].performScrollTo().performClick()
        compose.onNodeWithTag("style-remove-${second.key}").performScrollTo().assertIsEnabled().performClick()
        compose.onNodeWithText("继续添加样本").performScrollTo().assertIsEnabled().performClick()
        compose.onNodeWithTag("chat-model-selector").performScrollTo().assertIsEnabled().performClick()
        compose.onNodeWithTag("chat-model-option-1-8-1").performClick()
        compose.onNodeWithTag("chat-model-menu").assertDoesNotExist()
        compose.onNodeWithTag("style-primary-action").assertIsDisplayed().assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(listOf(second.key), fixture.previewedKeys)
            assertEquals(listOf(second.key), fixture.removedKeys)
            assertEquals(listOf(models[1].id), fixture.selectedModelIds)
            assertEquals(models[1].id, fixture.selectedModelId)
            assertEquals(1, fixture.importCount)
            assertEquals(1, fixture.startCount)
            assertEquals(0, fixture.cancelCount)
            assertEquals(emptyList<String>(), fixture.savedNames)
        }
        compose.onNodeWithText("1. ${first.fileName}").performScrollTo()
        savePageImage("style-new-profile-ready")
    }

    @Test
    fun analyzingDisablesImportRemoveAndModelSelectionWhileCancelRemainsAvailable() {
        val sample = readySample()
        val fixture = PageFixture(samples = listOf(sample), phase = StyleAnalysisPhase.Analyzing)
        showPage(fixture)
        compose.onNodeWithTag("style-remove-${sample.key}").performScrollTo().assertIsNotEnabled().performClick()
        compose.onNodeWithText("继续添加样本").performScrollTo().assertIsNotEnabled().performClick()
        compose.onNodeWithTag("chat-model-selector").performScrollTo().assertIsNotEnabled().performClick()
        compose.onNodeWithTag("chat-model-menu").assertDoesNotExist()
        compose.onNodeWithTag("style-primary-action").assertIsDisplayed().assertIsNotEnabled().performClick()
        compose.onNodeWithText("取消分析").assertIsDisplayed().assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(0, fixture.importCount)
            assertTrue(fixture.removedKeys.isEmpty())
            assertTrue(fixture.selectedModelIds.isEmpty())
            assertEquals(0, fixture.startCount)
            assertEquals(1, fixture.cancelCount)
        }
    }

    @Test
    fun failedAndInvalidAnalysisKeepSamplesVisibleAndAllowRetry() {
        val sample = readySample()
        val fixture = PageFixture(samples = listOf(sample), phase = StyleAnalysisPhase.Analyzing)
        showPage(fixture)
        val failures = listOf(
            StyleAnalysisPhase.Failed("测试网络超时，请重试"),
            StyleAnalysisPhase.InvalidFormat("缺少整体风格字段")
        )
        failures.forEachIndexed { index, failure ->
            compose.runOnIdle { fixture.phase = failure }
            compose.onNodeWithText("1. ${sample.fileName}").performScrollTo().assertIsDisplayed()
            compose.onNodeWithTag("style-remove-${sample.key}").assertIsEnabled()
            compose.onNodeWithText("已保留导入的样本，可调整模型后重新分析。")
                .performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(
                if (failure is StyleAnalysisPhase.Failed) failure.message
                else "分析结果格式不合法：${(failure as StyleAnalysisPhase.InvalidFormat).message}"
            ).assertIsDisplayed()
            compose.onNodeWithText("重新分析").assertIsDisplayed().assertIsEnabled().performClick()
            compose.runOnIdle {
                assertEquals(listOf(sample), fixture.samples)
                assertEquals(index + 1, fixture.startCount)
                assertTrue(fixture.savedNames.isEmpty())
            }
        }
    }

    @Test
    fun completedAnalysisRequiresNameAndKeepsDraftForSaveRetry() {
        val samples = listOf(readySample())
        val draft = analysisDraft(samples)
        val fixture = PageFixture(samples = samples, phase = StyleAnalysisPhase.ReadyToSave, draft = draft)
        showPage(fixture)
        compose.onNodeWithText(draft.analysis.overview).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("${draft.modelName} · 1 个样本 · ${draft.sampling.includedChars} 字符")
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("style-primary-action").assertIsDisplayed().assertIsNotEnabled().performClick()
        setProfileName("   ")
        compose.onNodeWithTag("style-primary-action").assertIsNotEnabled().performClick()
        compose.runOnIdle { assertTrue(fixture.savedNames.isEmpty()) }
        setProfileName("冷峻叙事")
        compose.onNodeWithText("查看完整分析").performScrollTo().performClick()
        compose.onNodeWithText("重新分析").assertIsDisplayed().assertIsEnabled().performClick()
        compose.onNodeWithTag("style-profile-name").performScrollTo()
        compose.onNodeWithTag("style-primary-action").assertIsDisplayed().assertIsEnabled()
        savePageImage("style-new-profile-result")
        compose.onNodeWithTag("style-primary-action").performClick()
        compose.runOnIdle {
            assertEquals(listOf("   ", "冷峻叙事"), fixture.changedNames)
            assertEquals(listOf("冷峻叙事"), fixture.savedNames)
            assertEquals(1, fixture.detailCount)
            assertEquals(1, fixture.resetCount)
            fixture.phase = StyleAnalysisPhase.Saving
        }
        compose.onNodeWithTag("style-profile-name").assertIsNotEnabled()
        compose.onNodeWithText("重新分析").assertIsNotEnabled()
        compose.onNodeWithTag("style-primary-action").assertIsNotEnabled().performClick()
        compose.runOnIdle {
            assertEquals(listOf("冷峻叙事"), fixture.savedNames)
            fixture.phase = StyleAnalysisPhase.SaveFailed("测试保存失败，草稿仍在")
        }
        compose.onNodeWithText("测试保存失败，草稿仍在").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("style-profile-name").assertIsEnabled()
        compose.onNodeWithText("重试保存").assertIsDisplayed().assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(draft, fixture.draft)
            assertEquals(samples, fixture.samples)
            assertEquals(listOf("冷峻叙事", "冷峻叙事"), fixture.savedNames)
            fixture.phase = StyleAnalysisPhase.Saved("冷峻叙事")
        }
        compose.onNodeWithText("返回档案列表").assertIsDisplayed().assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(1, fixture.backToListCount) }
    }

    @Test
    fun darkLargeFontResultKeepsBothActionsVisibleAndUnclippedAfterScrolling() {
        val samples = (1..8).map { index ->
            readySample("sample-$index", "用于验证长文件名换行与滚动的雨夜样本片段-$index.txt", index)
        }
        val fixture = PageFixture(
            samples = samples, phase = StyleAnalysisPhase.ReadyToSave,
            draft = analysisDraft(samples), profileName = "雨夜冷峻叙事"
        )
        showPage(fixture, dark = true, fontScale = 1.7f)
        assertResultActionsVisibleAndUnclipped()
        compose.onNodeWithText(PRIVACY_NOTICE).performScrollTo().assertIsDisplayed()
        assertResultActionsVisibleAndUnclipped()
        compose.onNodeWithText("从文字中，提炼专属文风").performScrollTo().assertIsDisplayed()
        assertResultActionsVisibleAndUnclipped()
        compose.onNodeWithTag("style-profile-name").performScrollTo().assertIsDisplayed()
        assertResultActionsVisibleAndUnclipped()
        savePageImage("style-new-profile-dark-large-font")
        compose.onNodeWithTag("style-primary-action").performClick()
        compose.runOnIdle { assertEquals(listOf("雨夜冷峻叙事"), fixture.savedNames) }
    }

    private fun showPage(fixture: PageFixture, dark: Boolean = false, fontScale: Float = 1f) {
        compose.setContent {
            val colors = if (dark) darkColorScheme(
                primary = Indigo80, secondary = IndigoGrey80, tertiary = Teal80,
                background = PaperDark, surface = PaperDark
            ) else lightColorScheme(
                primary = Indigo40, secondary = IndigoGrey40, tertiary = Teal40,
                background = PaperLight, surface = PaperLight
            )
            MaterialTheme(colorScheme = colors, typography = AppTypography) {
                val density = LocalDensity.current.density
                CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        Box(Modifier.widthIn(max = 360.dp).heightIn(max = 800.dp).fillMaxSize()) {
                            StyleNewProfilePage(
                                samples = fixture.samples, processing = fixture.processing,
                                currentName = fixture.samples.lastOrNull()?.fileName,
                                models = models, providers = providers, selectedModelId = fixture.selectedModelId,
                                phase = fixture.phase, draft = fixture.draft, profileName = fixture.profileName,
                                onBack = { fixture.backCount++ }, onImport = { fixture.importCount++ },
                                onPreview = { fixture.previewedKeys += it },
                                onRemove = { fixture.removedKeys += it },
                                onSelectModel = { fixture.selectedModelIds += it; fixture.selectedModelId = it },
                                onStartAnalysis = { fixture.startCount++ },
                                onCancelAnalysis = { fixture.cancelCount++ },
                                onResetAnalysis = { fixture.resetCount++ },
                                onProfileNameChange = { fixture.changedNames += it; fixture.profileName = it },
                                onSaveProfile = { fixture.savedNames += fixture.profileName },
                                onShowDetail = { fixture.detailCount++ },
                                onBackToList = { fixture.backToListCount++ }
                            )
                        }
                    }
                }
            }
        }
    }

    private fun setProfileName(name: String) {
        // 直接执行输入框的编辑语义，避免软键盘改变结果截图与底栏的可用高度。
        compose.onNodeWithTag("style-profile-name").performScrollTo()
            .performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString(name)) }
    }

    private fun assertResultActionsVisibleAndUnclipped() {
        compose.onNodeWithTag("style-primary-action").assertIsDisplayed().assertIsEnabled()
        listOf("重新分析", "保存档案").forEach { label ->
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertEquals("应获取到 $label 的实际文字布局", 1, layouts.size)
            assertFalse("360dp / 1.7 倍字体下 $label 不应裁切或省略", layouts.single().hasVisualOverflow)
        }
        compose.onNodeWithText("重新分析").assertIsEnabled()
    }

    private fun savePageImage(name: String) {
        val directory = InstrumentationRegistry.getInstrumentation().targetContext
            .getExternalFilesDir("ui-test-screenshots")!!
        assertTrue("无法创建 UI 测试截图目录", directory.isDirectory || directory.mkdirs())
        val bitmap = compose.onNodeWithTag("style-new-profile-page").captureToImage().asAndroidBitmap()
        File(directory, "$name.png").outputStream().use {
            assertTrue("无法写入 $name.png", bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    private fun readySample(key: String = "rain", fileName: String = "雨夜样本.txt", order: Int = 1): StyleSample {
        val text = "窗外雨声不断，他把杯子放回桌面，又望了一眼门口。".repeat(12)
        return StyleSample(
            key = key, uri = "memory://style-ui/$key", fileName = fileName,
            format = StyleSampleFormat.TXT, order = order, status = StyleSampleStatus.SUCCESS,
            text = text, charCount = text.length
        )
    }

    private fun analysisDraft(samples: List<StyleSample>): StyleAnalysisDraft {
        // 与现有 StyleAnalysisFixtures / StyleAnalysisSaveTest 同类的 v1 合法内存结果。
        val analysis = StyleAnalysis(
            schemaVersion = 1,
            overview = "整体偏冷峻克制，叙述围绕人物的即时反应展开，很少直接评论。",
            narration = listOf("多采用第三人称限制视角，叙述者极少评论人物动机"),
            sentenceRhythm = listOf("段落以中短句为主，关键动作处连续使用短句形成停顿"),
            diction = listOf("动词密度高于形容词，情绪多通过动作与物件细节间接呈现"),
            description = listOf("环境描写集中在光线与声音，人物描写偏向局部动作"),
            paragraphStructure = listOf("段落普遍较短，一段只推进一个动作或一个信息点"),
            dialogue = listOf("证据不足：样本对话较少，无法判断对话长度与口吻"),
            emotion = listOf("情绪表达克制，很少直接使用情绪标签，多由停顿承载"),
            transition = listOf("场景转换依靠时间标记与动作衔接，较少使用过渡句"),
            writingGuidelines = listOf("写人物迟疑时先写动作停顿，再用一句短对白交代态度"),
            avoidances = listOf("避免连续使用抽象情绪形容词收束段落"),
            evidenceAndConfidence = listOf(
                StyleEvidence("narration", "high", "全篇未见叙述者评论性插入"),
                StyleEvidence("diction", "medium", "动作动词密集而形容词较少"),
                StyleEvidence("sentenceRhythm", "high", "关键动作处短句连续出现")
            )
        )
        return StyleAnalysisDraft(
            analysis = analysis, analysisJson = StyleAnalysisCodec.encode(analysis), sourceMeta = "{}",
            sourceType = StyleSourceType.CHAPTERS, modelName = models.first().displayName,
            modelIdentifier = models.first().name, sampling = StyleSampleSampler.plan(samples.toAnalysisInput())
        )
    }

    private class PageFixture(
        samples: List<StyleSample> = emptyList(),
        selectedModelId: Long = 7L,
        phase: StyleAnalysisPhase = StyleAnalysisPhase.Idle,
        draft: StyleAnalysisDraft? = null,
        profileName: String = ""
    ) {
        var samples by mutableStateOf(samples)
        var processing by mutableStateOf(false)
        var selectedModelId by mutableStateOf(selectedModelId)
        var phase by mutableStateOf(phase)
        var draft by mutableStateOf(draft)
        var profileName by mutableStateOf(profileName)
        var backCount = 0
        var importCount = 0
        var startCount = 0
        var cancelCount = 0
        var resetCount = 0
        var detailCount = 0
        var backToListCount = 0
        val previewedKeys = mutableListOf<String>()
        val removedKeys = mutableListOf<String>()
        val selectedModelIds = mutableListOf<Long>()
        val changedNames = mutableListOf<String>()
        val savedNames = mutableListOf<String>()
    }

    private companion object {
        const val PRIVACY_NOTICE = "导入与预览在本地完成；开始分析后，可用样本将发送至所选模型。文风档案仅保存分析结果，不保存样本原文。"
    }
}
