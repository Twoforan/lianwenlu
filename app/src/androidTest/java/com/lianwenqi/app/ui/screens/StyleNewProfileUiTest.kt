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
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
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
import com.lianwenqi.app.data.style.StyleAnalysisMode
import com.lianwenqi.app.data.style.StyleDistillationTask
import com.lianwenqi.app.data.style.StyleDistillationTaskStage
import com.lianwenqi.app.data.style.StyleDistillationTaskStatus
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
    fun analysisResultUsesCenteredStyleDialogAndKeepsAllDetailsScrollable() {
        var dismissed = false
        val analysis = analysisDraft(listOf(readySample())).analysis
        compose.setContent {
            MaterialTheme(colorScheme = lightColorScheme(
                primary = Indigo40, secondary = IndigoGrey40, tertiary = Teal40,
                background = PaperLight, surface = PaperLight
            ), typography = AppTypography) {
                if (!dismissed) StyleAnalysisDetailDialog(analysis = analysis, onDismiss = { dismissed = true })
            }
        }

        compose.onNodeWithTag("style-analysis-detail-dialog").assertIsDisplayed()
        compose.onNodeWithText("文风分析结果").assertIsDisplayed()
        compose.onNodeWithText(analysis.overview).assertIsDisplayed()
        compose.onNodeWithText("叙述方式").assertIsDisplayed()
        compose.onNodeWithText("证据与可信度").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("关闭文风分析结果").performClick()
        compose.runOnIdle { assertTrue(dismissed) }
    }

    @Test
    fun creationModeChooserDispatchesBothOriginalModes() {
        val selectedModes = mutableListOf<StyleAnalysisMode>()
        compose.setContent {
            MaterialTheme(colorScheme = lightColorScheme(
                primary = Indigo40, secondary = IndigoGrey40, tertiary = Teal40,
                background = PaperLight, surface = PaperLight
            ), typography = AppTypography) {
                StyleCreationModePage(onBack = {}, onSelect = { selectedModes += it })
            }
        }
        compose.onNodeWithText("一次模型调用 · 按模型上下文调整节选长度").assertIsDisplayed()
        compose.onNodeWithText("每批约 50,000 字", substring = true).performScrollTo().assertIsDisplayed()
        savePageImage("style-creation-mode", root = true)
        compose.onNodeWithText("文风分析").performScrollTo().performClick()
        compose.onNodeWithText("文风蒸馏").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(listOf(StyleAnalysisMode.ANALYSIS, StyleAnalysisMode.DISTILLATION), selectedModes)
        }
    }

    @Test
    fun distillationOffersSmallerBatchesOnlyAfterRequestFailure() {
        val sample = readySample().copy(text = "甲".repeat(70_000), charCount = 70_000)
        val fixture = PageFixture(samples = listOf(sample), mode = StyleAnalysisMode.DISTILLATION)
        showPage(fixture)
        val small = compose.onNodeWithText("改为每批约 12000 字并重试")
        compose.onNodeWithText("每批约 50000 字", substring = true).assertIsDisplayed()
        compose.onNodeWithText("按约 50000 字分批处理全部样本", substring = true).performScrollTo().assertIsDisplayed()
        small.assertDoesNotExist()
        val task = backgroundTask(StyleDistillationTaskStatus.PAUSED, completedBatches = 1,
            totalBatches = 2, completedChars = 50_000, totalChars = 70_000)
        compose.runOnIdle {
            fixture.backgroundTask = task
            fixture.phase = StyleAnalysisPhase.DistillationPaused(1, 2)
        }
        small.assertDoesNotExist()
        compose.runOnIdle {
            fixture.backgroundTask = task.copy(status = StyleDistillationTaskStatus.FAILED, batchRequestFailed = false)
            fixture.phase = StyleAnalysisPhase.DistillationFailed(2, 2, "调度失败")
        }
        small.assertDoesNotExist()
        compose.runOnIdle {
            fixture.backgroundTask = task.copy(status = StyleDistillationTaskStatus.FAILED, batchRequestFailed = true)
            fixture.phase = StyleAnalysisPhase.DistillationFailed(2, 2, "请求过大")
        }
        compose.onNodeWithText("重试第 2 批").assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(1, fixture.resumeTaskCount)
            assertTrue(fixture.smallRetries.isEmpty())
        }
        small.performScrollTo().assertIsDisplayed().assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(listOf(task.id to task.generation), fixture.smallRetries) }
        compose.runOnIdle {
            fixture.backgroundTask = task.copy(status = StyleDistillationTaskStatus.FAILED,
                stage = StyleDistillationTaskStage.FINALIZING, completedBatches = 2, completedChars = 70_000)
            fixture.phase = StyleAnalysisPhase.DistillationFinalizeFailed("整理失败")
        }
        small.assertDoesNotExist()
        compose.onNodeWithText("重试最终整理").assertIsEnabled()
    }

    @Test
    fun persistentDistillationTaskCardShowsProgressAndOpensExistingTask() {
        val task = backgroundTask(
            status = StyleDistillationTaskStatus.RUNNING,
            completedBatches = 1, totalBatches = 3,
            completedChars = 50_000, totalChars = 120_000
        )
        var opened = 0
        compose.setContent {
            MaterialTheme(colorScheme = lightColorScheme(
                primary = Indigo40, secondary = IndigoGrey40, tertiary = Teal40,
                background = PaperLight, surface = PaperLight
            ), typography = AppTypography) {
                StyleDistillationTaskCard(task, onClick = { opened++ })
            }
        }
        compose.onNodeWithText("文风蒸馏任务").assertIsDisplayed()
        compose.onNodeWithText("正在后台蒸馏 · 第 2 / 3 批").assertIsDisplayed()
        compose.onNodeWithText("已处理 1 / 3 批 · 成功 1 · 跳过 0 · 剩余 2").assertIsDisplayed()
        compose.onNodeWithText("成功 50000 / 120000 字 · 已处理 50000 字").assertIsDisplayed()
        compose.onNodeWithTag("style-distillation-task-card").performClick()
        compose.runOnIdle { assertEquals(1, opened) }
    }

    @Test
    fun backgroundRunningTaskLocksInputsAndOffersLeaveAndPauseActions() {
        val sample = readySample()
        val fixture = PageFixture(
            samples = listOf(sample), mode = StyleAnalysisMode.DISTILLATION,
            phase = StyleAnalysisPhase.Distilling(2, 3),
            backgroundTask = backgroundTask(
                status = StyleDistillationTaskStatus.RUNNING, completedBatches = 1,
                totalBatches = 3, completedChars = 50_000, totalChars = 120_000
            )
        )
        showPage(fixture)
        compose.onNodeWithTag("style-remove-${sample.key}").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("继续添加样本").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("chat-model-selector").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("离开页面，后台继续").performScrollTo().assertIsEnabled().performClick()
        compose.onNodeWithText("暂停蒸馏").assertIsDisplayed().assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(1, fixture.leaveTaskCount)
            assertEquals(1, fixture.pauseTaskCount)
            assertEquals(0, fixture.startCount)
        }
    }

    @Test
    fun pausedBackgroundTaskRemainsReadOnlyAndExposesResumeAndExplicitDiscard() {
        val sample = readySample()
        val fixture = PageFixture(
            samples = listOf(sample), mode = StyleAnalysisMode.DISTILLATION,
            phase = StyleAnalysisPhase.DistillationPaused(1, 3),
            backgroundTask = backgroundTask(
                status = StyleDistillationTaskStatus.PAUSED, completedBatches = 1,
                totalBatches = 3, completedChars = 50_000, totalChars = 120_000,
                error = "上次运行被系统中断，继续会重试未完成步骤"
            )
        )
        showPage(fixture)
        compose.onNodeWithTag("style-remove-${sample.key}").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("chat-model-selector").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("任务已暂停，检查点已保存；可返回后继续处理。")
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("继续蒸馏").performClick()
        compose.onNodeWithText("放弃本次蒸馏").performClick()
        compose.runOnIdle {
            assertEquals(1, fixture.resumeTaskCount)
            assertEquals(1, fixture.discardTaskCount)
        }
    }

    @Test
    fun finalizingDistillationLocksInputsCanPauseAndShowsAccumulatedPreview() {
        val samples = listOf(readySample())
        val fixture = PageFixture(
            samples = samples, phase = StyleAnalysisPhase.FinalizingDistillation,
            mode = StyleAnalysisMode.DISTILLATION,
            progress = StyleDistillationProgress(
                completedChars = 80_000, totalChars = 80_000, completedBatches = 2, totalBatches = 2
            ),
            distillationPreview = analysisDraft(samples).analysis
        )
        showPage(fixture)
        compose.onNodeWithTag("style-remove-${samples.single().key}").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("继续添加样本").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("chat-model-selector").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("style-primary-action").assertIsNotEnabled()
        compose.onNodeWithText("暂停蒸馏").assertIsDisplayed().assertIsEnabled().performClick()
        compose.onNodeWithText("已处理 2 / 2 批 · 成功 2 · 跳过 0 · 正在整理最终文风档案").performScrollTo().assertIsDisplayed()
        savePageImage("style-distillation-finalizing")
        compose.onNodeWithText("查看累计结果").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithText("后台蒸馏检查点保存在本机；离开页面不会取消任务。完成后需命名并保存，才会创建档案。")
            .performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, fixture.detailCount); assertEquals(1, fixture.cancelCount) }
    }

    @Test
    fun distillationBatchBusyPauseAndRetryUseAccurateBatchLabels() {
        val sample = readySample()
        val fixture = PageFixture(
            samples = listOf(sample), mode = StyleAnalysisMode.DISTILLATION,
            phase = StyleAnalysisPhase.Distilling(2, 3),
            progress = StyleDistillationProgress(
                completedChars = 50_000, totalChars = 120_000, completedBatches = 1, totalBatches = 3
            )
        )
        showPage(fixture)
        compose.onNodeWithTag("style-primary-action").assertIsNotEnabled()
        compose.onNodeWithText("暂停蒸馏").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(1, fixture.cancelCount) }
        compose.runOnIdle { fixture.phase = StyleAnalysisPhase.DistillationPaused(1, 3) }
        compose.onNodeWithText("继续蒸馏").assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithTag("style-primary-action").performClick()
        compose.runOnIdle { assertEquals(1, fixture.distillationStartCount) }
        compose.runOnIdle { fixture.phase = StyleAnalysisPhase.DistillationFailed(2, 3, "测试网络超时") }
        compose.onNodeWithText("第 2 批失败：测试网络超时").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("重试第 2 批").assertIsDisplayed().assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(2, fixture.distillationStartCount) }
    }

    @Test
    fun finalizationPauseAndFailuresResumeFinalizationWithoutRetryingLastBatch() {
        val samples = listOf(readySample())
        val fixture = PageFixture(
            samples = samples, mode = StyleAnalysisMode.DISTILLATION,
            phase = StyleAnalysisPhase.DistillationPaused(3, 3),
            progress = StyleDistillationProgress(
                completedChars = 150_000, totalChars = 150_000, completedBatches = 3, totalBatches = 3
            ),
            distillationPreview = analysisDraft(samples).analysis
        )
        showPage(fixture, fontScale = 1.7f)
        compose.onNodeWithText("最终整理已暂停").performScrollTo().assertIsDisplayed()
        savePageImage("style-distillation-final-paused-before-overflow-assert", root = true)
        assertTextLayoutNotOverflowed("继续最终整理")
        assertTextLayoutNotOverflowed("从头蒸馏")
        savePageImage("style-distillation-final-paused-large-font")
        compose.onNodeWithText("继续最终整理").assertIsDisplayed().assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(1, fixture.distillationStartCount) }

        val failures = listOf(
            StyleAnalysisPhase.DistillationFinalizeFailed("最终整理失败：测试网络超时"),
            StyleAnalysisPhase.DistillationFinalizeInvalidFormat("最终整理输出缺少整体风格字段"),
            StyleAnalysisPhase.DistillationFailed(3, 3, "最终整理失败：累计结果调用超时")
        )
        failures.forEachIndexed { index, failure ->
            compose.runOnIdle { fixture.phase = failure }
            savePageImage("style-distillation-final-failure-$index-before-overflow-assert", root = true)
            compose.onNodeWithText("最终整理失败").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("重试最终整理").assertIsDisplayed().assertIsEnabled()
            assertTextLayoutNotOverflowed("重试最终整理")
            assertTextLayoutNotOverflowed("从头蒸馏")
            compose.onNodeWithText("重试第 3 批").assertDoesNotExist()
            compose.onNodeWithText("已保留全部 3 批累计结果，可重试最终整理。")
                .performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(
                when (failure) {
                    is StyleAnalysisPhase.DistillationFinalizeFailed -> "测试网络超时"
                    is StyleAnalysisPhase.DistillationFinalizeInvalidFormat -> failure.message
                    is StyleAnalysisPhase.DistillationFailed -> "累计结果调用超时"
                    else -> error("Unexpected phase")
                }
            ).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("重试最终整理").performClick()
            compose.runOnIdle { assertEquals(index + 2, fixture.distillationStartCount) }
        }
    }

    @Test
    fun distillationResultShowsAllBatchesWhileAnalysisResultKeepsExistingMetadata() {
        val samples = listOf(readySample())
        val fixture = PageFixture(
            samples = samples, mode = StyleAnalysisMode.DISTILLATION,
            phase = StyleAnalysisPhase.ReadyToSave, draft = analysisDraft(samples),
            profileName = "雨夜叙事",
            progress = StyleDistillationProgress(
                completedChars = 150_000, totalChars = 150_000, completedBatches = 3, totalBatches = 3
            )
        )
        showPage(fixture)
        compose.onNodeWithText("全量蒸馏 · 3 批完成").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("${fixture.draft!!.modelName} · 1 个样本 · ${fixture.draft!!.sampling.includedChars} 字符")
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("取样方式：${fixture.draft!!.sampling.strategy.label}")
            .performScrollTo().assertIsDisplayed()
    }

    @Test
    fun zeroBatchDistillationFailureDoesNotClaimBatchZero() {
        val fixture = PageFixture(
            mode = StyleAnalysisMode.DISTILLATION,
            phase = StyleAnalysisPhase.DistillationFailed(0, 0, "没有可用的样本")
        )
        showPage(fixture)
        compose.onNodeWithText("蒸馏尚未开始").performScrollTo().assertIsDisplayed()
        val failureMessage = compose.onNodeWithText("没有可用的样本")
        failureMessage.performScrollTo()
        savePageImage("style-zero-batch-failure", root = true)
        failureMessage.assertIsDisplayed()
        compose.onNodeWithText("第 0 批失败：没有可用的样本").assertDoesNotExist()
        compose.onNodeWithText("重试第 0 批").assertDoesNotExist()
    }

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
        compose.onNodeWithText("全量蒸馏").assertDoesNotExist()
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
        savePageImage("style-new-profile-dark-large-font-before-overflow-assert", root = true)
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
                                mode = fixture.mode, distillationProgress = fixture.progress,
                                distillationPreview = fixture.distillationPreview,
                                onBack = { fixture.backCount++ }, onImport = { fixture.importCount++ },
                                onPreview = { fixture.previewedKeys += it },
                                onRemove = { fixture.removedKeys += it },
                                onSelectModel = { fixture.selectedModelIds += it; fixture.selectedModelId = it },
                                onStartAnalysis = { fixture.startCount++ },
                                onStartDistillation = { fixture.distillationStartCount++ },
                                onCancelAnalysis = { fixture.cancelCount++ },
                                onResetAnalysis = { fixture.resetCount++ },
                                onProfileNameChange = { fixture.changedNames += it; fixture.profileName = it },
                                onSaveProfile = { fixture.savedNames += fixture.profileName },
                                onShowDetail = { fixture.detailCount++ },
                                onBackToList = { fixture.backToListCount++ },
                                backgroundTask = fixture.backgroundTask,
                                taskCommandBusy = fixture.taskCommandBusy,
                                taskCommandError = fixture.taskCommandError,
                                onPauseTask = { _, _ -> fixture.pauseTaskCount++ },
                                onResumeTask = { _ -> fixture.resumeTaskCount++ },
                                onRetrySmallBatches = { id, generation -> fixture.smallRetries += id to generation },
                                onDiscardTask = { _ -> fixture.discardTaskCount++ },
                                onSaveTask = { _, _ -> fixture.taskSaveCount++ },
                                onLeaveBackgroundTask = { fixture.leaveTaskCount++ },
                                onTaskSavedDone = { _ -> fixture.taskDoneCount++ }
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

    private fun assertTextLayoutNotOverflowed(label: String) {
        val interaction = compose.onNodeWithText(label, useUnmergedTree = true)
        val layouts = mutableListOf<TextLayoutResult>()
        interaction.assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals("应获取到 $label 的实际文字布局", 1, layouts.size)
        val layout = layouts.single()
        val nodeBounds = interaction.fetchSemanticsNode().boundsInRoot
        val diagnostic = "size=${layout.size.width}x${layout.size.height}px, " +
            "lines=${layout.lineCount}, overflowWidth=${layout.didOverflowWidth}, " +
            "overflowHeight=${layout.didOverflowHeight}, constraints=${layout.layoutInput.constraints}, " +
            "fontSize=${layout.layoutInput.style.fontSize}, lineHeight=${layout.layoutInput.style.lineHeight}, " +
            "paragraphWidth=${layout.multiParagraph.width}, " +
            "lineRight=${(0 until layout.lineCount).map(layout::getLineRight)}, nodeBounds=$nodeBounds"
        // Material Text 的段落可能保留父 Row 的最大宽度，而节点按内容收紧；
        // didOverflowWidth 比较的是段落宽度，不能据此判定实际文字被裁切。
        assertFalse("大字体下 $label 不应纵向裁切；$diagnostic", layout.didOverflowHeight)
        repeat(layout.lineCount) { line ->
            assertFalse("大字体下 $label 不应省略；$diagnostic", layout.isLineEllipsized(line))
            assertTrue("大字体下 $label 的实际文字应在节点内；$diagnostic",
                layout.getLineLeft(line) >= -1f && layout.getLineRight(line) <= layout.size.width + 1f)
        }
        assertEquals("应显示 $label 的全部字符；$diagnostic", label.length,
            layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
        assertTrue("$label 的布局不应超出可见节点；$diagnostic",
            nodeBounds.width + 1f >= layout.size.width && nodeBounds.height + 1f >= layout.size.height)
    }

    private fun assertResultActionsVisibleAndUnclipped() {
        compose.onNodeWithTag("style-primary-action").assertIsDisplayed().assertIsEnabled()
        listOf("重新分析", "保存档案").forEach(::assertTextLayoutNotOverflowed)
        compose.onNodeWithText("重新分析").assertIsEnabled()
    }

    private fun savePageImage(name: String, root: Boolean = false) {
        val directory = InstrumentationRegistry.getInstrumentation().targetContext
            .getExternalFilesDir("ui-test-screenshots")!!
        assertTrue("无法创建 UI 测试截图目录", directory.isDirectory || directory.mkdirs())
        val node = if (root) compose.onRoot() else compose.onNodeWithTag("style-new-profile-page")
        val bitmap = node.captureToImage().asAndroidBitmap()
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

    private fun backgroundTask(
        status: StyleDistillationTaskStatus,
        completedBatches: Int = 0,
        totalBatches: Int = 3,
        completedChars: Int = 0,
        totalChars: Int = 120_000,
        error: String? = null,
        stage: StyleDistillationTaskStage = StyleDistillationTaskStage.BATCH
    ) = StyleDistillationTask(
        id = "fixture-task", status = status, stage = stage,
        modelId = models.first().id, modelName = models.first().displayName,
        modelIdentifier = models.first().name, profileName = "雨夜文风",
        completedBatches = completedBatches, totalBatches = totalBatches,
        completedChars = completedChars, totalChars = totalChars, error = error
    )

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
        profileName: String = "",
        mode: StyleAnalysisMode = StyleAnalysisMode.ANALYSIS,
        progress: StyleDistillationProgress = StyleDistillationProgress(),
        distillationPreview: StyleAnalysis? = null,
        backgroundTask: StyleDistillationTask? = null,
        taskCommandBusy: Boolean = false,
        taskCommandError: String? = null
    ) {
        val mode = mode
        var samples by mutableStateOf(samples)
        var processing by mutableStateOf(false)
        var selectedModelId by mutableStateOf(selectedModelId)
        var phase by mutableStateOf(phase)
        var draft by mutableStateOf(draft)
        var profileName by mutableStateOf(profileName)
        var progress by mutableStateOf(progress)
        var distillationPreview by mutableStateOf(distillationPreview)
        var backgroundTask by mutableStateOf(backgroundTask)
        val smallRetries = mutableListOf<Pair<String, Long>>()
        val taskCommandBusy = taskCommandBusy
        val taskCommandError = taskCommandError
        var leaveTaskCount = 0
        var pauseTaskCount = 0
        var resumeTaskCount = 0
        var discardTaskCount = 0
        var taskSaveCount = 0
        var taskDoneCount = 0
        var backCount = 0
        var importCount = 0
        var startCount = 0
        var distillationStartCount = 0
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
