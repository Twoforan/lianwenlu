package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
import com.lianwenqi.app.ui.theme.LianWenQiTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 只测后台任务的 Compose 回调契约，不创建 ViewModel、任务管理器、网络或持久化存储。
 * 与旧页面的输入锁定/分析重试测试分开：这里关注离页、任务身份、后台保存和任务卡入口。
 * 字号仅覆盖 LocalDensity；截图沿用 externalFilesDir("ui-test-screenshots")。
 */
@RunWith(AndroidJUnit4::class)
class StyleDistillationBackgroundUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val model = AiModel(id = 7L, providerId = 1L, name = "fixture-background", alias = "后台测试模型")
    private val provider = Provider(id = 1L, name = "内存测试供应商", baseUrl = "https://example.invalid/v1")
    private val sample = readySample()
    private val draft = analysisDraft()

    @Test
    fun leavingAndReopeningRunningPageDoesNotDispatchPauseOrLegacyCancel() {
        val task = backgroundTask(id = "leave-running", generation = 17L)
        val fixture = PageFixture(task)
        showPage(fixture)

        compose.onNodeWithText("离开页面，后台继续").performScrollTo().assertIsEnabled().performClick()
        compose.onNodeWithText(LEFT_PAGE).assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(1, fixture.leaveCount)
            assertEquals(task, fixture.task)
            assertTrue(fixture.pauseCalls.isEmpty())
            assertTrue(fixture.legacyCalls.isEmpty())
        }
        compose.onNodeWithTag("style-distillation-task-card").assertIsDisplayed().performClick()
        compose.onNodeWithTag("style-background-task-status").assertIsDisplayed()
        compose.onNodeWithText("离开此页后任务仍会在后台继续，成功批次会自动保存。")
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("返回").performClick()
        compose.onNodeWithText(LEFT_PAGE).assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(1, fixture.backCount)
            assertEquals(listOf(task.id), fixture.openedIds)
            assertEquals(task, fixture.task)
            assertTrue(fixture.pauseCalls.isEmpty())
            assertTrue(fixture.resumeCalls.isEmpty())
            assertTrue(fixture.discardCalls.isEmpty())
            assertTrue(fixture.legacyCalls.isEmpty())
        }
    }

    @Test
    fun pauseUsesLatestGenerationAndResumeUsesLatestTaskAfterRecomposition() {
        val fixture = PageFixture(backgroundTask(id = "task-a", generation = 7L))
        showPage(fixture)
        compose.onNodeWithText("暂停蒸馏").assertIsEnabled().performClick()
        compose.runOnIdle {
            fixture.task = fixture.task.copy(generation = 11L, status = StyleDistillationTaskStatus.QUEUED)
        }
        compose.onNodeWithText("暂停蒸馏").performClick()
        compose.runOnIdle {
            fixture.task = backgroundTask(
                id = "task-b", generation = 23L, status = StyleDistillationTaskStatus.PAUSED,
                stage = StyleDistillationTaskStage.FINALIZING
            )
        }
        compose.onNodeWithText("继续最终整理").assertIsEnabled().performClick()
        compose.runOnIdle {
            fixture.task = backgroundTask(id = "task-c", generation = 31L).copy(
                status = StyleDistillationTaskStatus.FAILED, error = "夹具批次失败"
            )
        }
        compose.onNodeWithText("重试第 2 批").assertIsEnabled().performClick()
        compose.onNodeWithText("放弃本次蒸馏").performClick()
        compose.runOnIdle {
            assertEquals(listOf("task-a" to 7L, "task-a" to 11L), fixture.pauseCalls)
            // 当前恢复接口仅接收 taskId；generation 只属于暂停的快照契约。
            assertEquals(listOf("task-b", "task-c"), fixture.resumeCalls)
            assertEquals(listOf("task-c"), fixture.discardCalls)
            assertTrue(fixture.saveCalls.isEmpty())
            assertTrue(fixture.legacyCalls.isEmpty())
        }
    }

    @Test
    fun completedTaskRequiresNameAndSavesCurrentTaskBeforeDoneCallback() {
        val fixture = PageFixture(backgroundTask(id = "ready-original", status = StyleDistillationTaskStatus.READY_TO_SAVE), "")
        showPage(fixture)
        compose.onNodeWithText("蒸馏结果已保留；可稍后返回命名并保存。")
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("style-primary-action").assertIsNotEnabled()
        setProfileName("   ")
        compose.onNodeWithTag("style-primary-action").assertIsNotEnabled()

        val name = "  雨巷完成档案  "
        setProfileName(name)
        compose.runOnIdle { fixture.task = fixture.task.copy(id = "ready-restored") }
        compose.onNodeWithTag("style-profile-name").assertTextContains(name)
        compose.onNodeWithText("保存档案").assertIsEnabled()
        savePageImage("style-background-ready-to-save")
        compose.onNodeWithTag("style-primary-action").performClick()
        compose.runOnIdle {
            assertEquals(listOf("   ", name), fixture.nameChanges)
            // UI 传递当前原始输入；命名规范化由任务保存层负责。
            assertEquals(listOf("ready-restored" to name), fixture.saveCalls)
            assertTrue(fixture.legacyCalls.isEmpty())
            fixture.profileName = name.trim()
            fixture.task = fixture.task.copy(
                profileName = name.trim(), savedProfileId = 42L, error = "档案已写入，检查点收据待重试"
            )
        }
        // 档案写入成功但检查点回写失败：只能沿用 canonical name 重试收据，不能改名另存。
        compose.onNodeWithTag("style-profile-name").performScrollTo()
            .assertTextContains(name.trim()).assertIsNotEnabled()
        compose.onNodeWithText("档案已写入，检查点收据待重试").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("重试保存").assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(listOf("ready-restored" to name, "ready-restored" to name.trim()), fixture.saveCalls)
            assertEquals(listOf("   ", name), fixture.nameChanges)
            fixture.task = fixture.task.copy(status = StyleDistillationTaskStatus.SAVED, error = null)
        }
        compose.onNodeWithText("「${name.trim()}」已加入文风管理，可为书籍绑定并在创作时复用。")
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("返回档案列表").assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(listOf("ready-restored"), fixture.doneCalls)
            assertEquals(2, fixture.saveCalls.size)
            assertTrue(fixture.legacyCalls.isEmpty())
        }
    }

    @Test
    fun commandBusyAndSavingPreventDuplicateOrDestructiveCommandsButSavingCanLeave() {
        val fixture = PageFixture(backgroundTask(id = "saving-task"))
        fixture.commandBusy = true
        showPage(fixture)
        compose.onNodeWithText("暂停蒸馏").assertIsNotEnabled().performClick()
        compose.onNodeWithText("离开页面，后台继续").performScrollTo().assertIsNotEnabled().performClick()
        compose.runOnIdle {
            fixture.task = backgroundTask(id = "saving-task", status = StyleDistillationTaskStatus.READY_TO_SAVE)
        }
        compose.onNodeWithTag("style-primary-action").assertIsNotEnabled().performClick()
        compose.onNodeWithText("放弃本次蒸馏").assertIsNotEnabled().performClick()
        compose.runOnIdle {
            fixture.commandBusy = false
            fixture.task = fixture.task.copy(status = StyleDistillationTaskStatus.SAVING)
        }
        compose.onNodeWithTag("style-profile-name").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("style-remove-${sample.key}").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("继续添加样本").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("chat-model-selector").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("正在保存…").assertIsDisplayed().assertIsNotEnabled().performClick()
        compose.onNodeWithText("放弃本次蒸馏").assertDoesNotExist()
        compose.onNodeWithText("暂停蒸馏").assertDoesNotExist()
        compose.onNodeWithText("档案正在保存；离开页面不会取消保存。")
            .performScrollTo().assertIsDisplayed()
        savePageImage("style-background-saving")
        compose.onNodeWithText("返回文风中心").performScrollTo().assertIsEnabled().performClick()
        compose.onNodeWithText(LEFT_PAGE).assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(StyleDistillationTaskStatus.SAVING, fixture.task.status)
            assertEquals(1, fixture.leaveCount)
            assertTrue(fixture.pauseCalls.isEmpty())
            assertTrue(fixture.resumeCalls.isEmpty())
            assertTrue(fixture.discardCalls.isEmpty())
            assertTrue(fixture.saveCalls.isEmpty())
            assertTrue(fixture.nameChanges.isEmpty())
            assertTrue(fixture.legacyCalls.isEmpty())
        }
    }

    @Test
    fun recoveryFailureRetriesAndRequiresConfirmationBeforeDiscarding() {
        var busy by mutableStateOf(false)
        var retryCount = 0
        var discardCount = 0
        var backCount = 0
        showContent {
            StyleTaskRecoveryScreen(
                error = "夹具检查点暂时无法读取", busy = busy,
                onBack = { backCount++ }, onRetry = { retryCount++ }, onDiscard = { discardCount++ }
            )
        }
        compose.onNodeWithText("原任务仍被保留。可重新读取，或确认放弃后重新导入样本。")
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("重新读取任务").performScrollTo().assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(1, retryCount)
            assertEquals(0, discardCount)
            busy = true
        }
        compose.onNodeWithText("正在处理…").assertIsNotEnabled().performClick()
        compose.onNodeWithText("放弃无法读取的任务").assertIsNotEnabled().performClick()
        compose.runOnIdle { busy = false }
        savePageImage("style-background-recovery-failed")
        compose.onNodeWithText("放弃无法读取的任务").performClick()
        compose.onNodeWithText("放弃无法读取的任务？").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, discardCount) }
        compose.onNodeWithText("继续保留").performClick()
        compose.onNodeWithText("放弃无法读取的任务？").assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, discardCount) }
        compose.onNodeWithContentDescription("返回").performClick()
        compose.runOnIdle { assertEquals(1, backCount); assertEquals(0, discardCount) }
        compose.onNodeWithText("放弃无法读取的任务").performClick()
        compose.onNodeWithText("将删除这次蒸馏的临时样本和检查点，之后需要重新导入；已保存的文风档案不受影响。")
            .assertIsDisplayed()
        compose.onNodeWithText("确认放弃").assertIsEnabled().performClick()
        compose.onNodeWithText("放弃无法读取的任务？").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(1, retryCount)
            assertEquals(1, discardCount)
        }
    }

    @Test
    fun largeFontFinalizationActionsStayReadableAndClickableAtNarrowWidth() {
        val fixture = PageFixture(backgroundTask(
            id = "large-font-final", generation = 29L, stage = StyleDistillationTaskStage.FINALIZING
        ))
        showPage(fixture, fontScale = 1.7f, dark = true)
        // 先截图再断言：若布局回归，设备仍会留下可检查的失败现场。
        savePageImage("style-background-large-font-finalizing")
        assertReadableAction("暂停蒸馏")
        assertReadableAction("正在整理最终档案…")
        compose.onNodeWithTag("style-primary-action").assertIsNotEnabled()
        compose.onNodeWithText("暂停蒸馏").performClick()
        compose.runOnIdle {
            fixture.task = fixture.task.copy(status = StyleDistillationTaskStatus.FAILED, error = "夹具最终整理失败")
        }
        savePageImage("style-background-large-font-retry-finalizing")
        assertReadableAction("放弃本次蒸馏")
        assertReadableAction("重试最终整理")
        compose.onNodeWithTag("style-primary-action").assertIsEnabled().performClick()
        compose.onNodeWithText("返回文风中心，任务保留").performScrollTo().assertIsDisplayed()
        assertReadableAction("放弃本次蒸馏")
        assertReadableAction("重试最终整理")
        compose.runOnIdle {
            assertEquals(listOf("large-font-final" to 29L), fixture.pauseCalls)
            assertEquals(listOf("large-font-final"), fixture.resumeCalls)
            assertTrue(fixture.legacyCalls.isEmpty())
        }
    }

    private fun showPage(fixture: PageFixture, fontScale: Float = 1f, dark: Boolean = false) {
        showContent(fontScale, dark) {
            if (fixture.visible) {
                val task = fixture.task
                StyleNewProfilePage(
                    samples = listOf(sample), processing = false, currentName = null,
                    models = listOf(model), providers = listOf(provider), selectedModelId = model.id,
                    phase = phaseFor(task),
                    draft = if (task.status == StyleDistillationTaskStatus.READY_TO_SAVE ||
                        task.status == StyleDistillationTaskStatus.SAVING) draft else null,
                    profileName = fixture.profileName, mode = StyleAnalysisMode.DISTILLATION,
                    backgroundTask = task, taskCommandBusy = fixture.commandBusy,
                    distillationProgress = StyleDistillationProgress(
                        completedChars = task.completedChars, totalChars = task.totalChars,
                        completedBatches = task.completedBatches, totalBatches = task.totalBatches
                    ),
                    distillationPreview = task.accumulated,
                    onBack = { fixture.backCount++; fixture.visible = false },
                    onLeaveBackgroundTask = { fixture.leaveCount++; fixture.visible = false },
                    onImport = { fixture.legacyCalls += "import" },
                    onPreview = { fixture.legacyCalls += "preview" },
                    onRemove = { fixture.legacyCalls += "remove" },
                    onSelectModel = { fixture.legacyCalls += "select-model" },
                    onStartAnalysis = { fixture.legacyCalls += "start-analysis" },
                    onStartDistillation = { fixture.legacyCalls += "start-distillation" },
                    onCancelAnalysis = { fixture.legacyCalls += "cancel-analysis" },
                    onResetAnalysis = { fixture.legacyCalls += "reset-analysis" },
                    onProfileNameChange = { fixture.nameChanges += it; fixture.profileName = it },
                    onSaveProfile = { fixture.legacyCalls += "save-profile" },
                    onShowDetail = {}, onBackToList = { fixture.legacyCalls += "back-to-list" },
                    onPauseTask = { id, generation -> fixture.pauseCalls += id to generation },
                    onResumeTask = { fixture.resumeCalls += it },
                    onDiscardTask = { fixture.discardCalls += it },
                    onSaveTask = { id, name -> fixture.saveCalls += id to name },
                    onTaskSavedDone = { fixture.doneCalls += it }
                )
            } else {
                Column {
                    Text(LEFT_PAGE)
                    StyleDistillationTaskCard(task = fixture.task, onClick = {
                        fixture.openedIds += fixture.task.id
                        fixture.visible = true
                    })
                }
            }
        }
    }

    private fun showContent(fontScale: Float = 1f, dark: Boolean = false, content: @Composable () -> Unit) {
        compose.setContent {
            LianWenQiTheme(darkTheme = dark) {
                val density = LocalDensity.current.density
                CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        Box(Modifier.widthIn(max = 360.dp).heightIn(max = 800.dp).fillMaxSize()) {
                            content()
                        }
                    }
                }
            }
        }
    }

    private fun setProfileName(name: String) {
        // 使用编辑语义，避免软键盘挤压底部操作区，也不改设备输入法设置。
        compose.onNodeWithTag("style-profile-name").performScrollTo()
            .performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString(name)) }
    }

    private fun assertReadableAction(label: String) {
        val interaction = compose.onNodeWithText(label, useUnmergedTree = true)
        val layouts = mutableListOf<TextLayoutResult>()
        interaction.assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals("应取得 $label 的文字布局", 1, layouts.size)
        val layout = layouts.single()
        val bounds = interaction.fetchSemanticsNode().boundsInRoot
        val diagnostic = "$label: size=${layout.size}, bounds=$bounds, lines=${layout.lineCount}"
        assertTrue("操作标签不应为空；$diagnostic", layout.lineCount > 0)
        assertFalse("操作标签不应纵向裁切；$diagnostic", layout.didOverflowHeight)
        repeat(layout.lineCount) { line ->
            assertFalse("操作标签不应省略；$diagnostic", layout.isLineEllipsized(line))
            assertTrue("文字应位于布局宽度内；$diagnostic",
                layout.getLineLeft(line) >= -1f && layout.getLineRight(line) <= layout.size.width + 1f)
        }
        assertEquals("应显示操作标签全部字符；$diagnostic", label.length,
            layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
        assertTrue("标签布局不应超出可见节点；$diagnostic",
            bounds.width + 1f >= layout.size.width && bounds.height + 1f >= layout.size.height)
    }

    private fun savePageImage(name: String) {
        val directory = InstrumentationRegistry.getInstrumentation().targetContext
            .getExternalFilesDir("ui-test-screenshots")!!
        assertTrue("无法创建 UI 测试截图目录", directory.isDirectory || directory.mkdirs())
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(directory, "$name.png").outputStream().use {
            assertTrue("无法写入 $name.png", bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    private fun backgroundTask(
        id: String,
        generation: Long = 5L,
        status: StyleDistillationTaskStatus = StyleDistillationTaskStatus.RUNNING,
        stage: StyleDistillationTaskStage = StyleDistillationTaskStage.BATCH
    ): StyleDistillationTask {
        val completed = if (stage == StyleDistillationTaskStage.FINALIZING ||
            status == StyleDistillationTaskStatus.READY_TO_SAVE || status == StyleDistillationTaskStatus.SAVING ||
            status == StyleDistillationTaskStatus.SAVED) 3 else 1
        return StyleDistillationTask(
            id = id, generation = generation, status = status, stage = stage,
            modelId = model.id, modelName = model.displayName, modelIdentifier = model.name,
            profileName = "雨夜待命名", batchChars = (sample.charCount + 2) / 3,
            completedBatches = completed, totalBatches = 3,
            completedChars = sample.charCount * completed / 3, totalChars = sample.charCount,
            accumulated = draft.analysis,
            finalAnalysis = if (completed == 3) draft.analysis else null
        )
    }

    private fun phaseFor(task: StyleDistillationTask): StyleAnalysisPhase = when (task.status) {
        StyleDistillationTaskStatus.QUEUED, StyleDistillationTaskStatus.RUNNING ->
            if (task.stage == StyleDistillationTaskStage.FINALIZING) StyleAnalysisPhase.FinalizingDistillation
            else StyleAnalysisPhase.Distilling(task.completedBatches + 1, task.totalBatches)
        StyleDistillationTaskStatus.PAUSED -> StyleAnalysisPhase.DistillationPaused(task.completedBatches, task.totalBatches)
        StyleDistillationTaskStatus.FAILED ->
            if (task.stage == StyleDistillationTaskStage.FINALIZING) StyleAnalysisPhase.DistillationFinalizeFailed(task.error.orEmpty())
            else StyleAnalysisPhase.DistillationFailed(task.completedBatches + 1, task.totalBatches, task.error.orEmpty())
        StyleDistillationTaskStatus.READY_TO_SAVE -> task.error?.let { StyleAnalysisPhase.SaveFailed(it) }
            ?: StyleAnalysisPhase.ReadyToSave
        StyleDistillationTaskStatus.SAVING -> StyleAnalysisPhase.Saving
        StyleDistillationTaskStatus.SAVED -> StyleAnalysisPhase.Saved(task.profileName)
    }

    private fun readySample(): StyleSample {
        val text = "雨声敲窗，他放下茶杯，望向门口。".repeat(60)
        return StyleSample(
            key = "background-memory-sample", uri = "memory://style-background-ui/sample",
            fileName = "后台测试样本.txt", format = StyleSampleFormat.TXT,
            order = 1, status = StyleSampleStatus.SUCCESS, text = text, charCount = text.length
        )
    }

    private fun analysisDraft(): StyleAnalysisDraft {
        val analysis = StyleAnalysis(
            schemaVersion = 1, overview = "后台蒸馏已完成，叙述通过动作和雨声呈现人物情绪。",
            narration = listOf("第三人称限制视角"), sentenceRhythm = listOf("关键动作使用短句"),
            diction = listOf("使用具体动词"), description = listOf("通过声音交代环境"),
            paragraphStructure = listOf("每段围绕一个动作"), dialogue = listOf("证据不足：样本对话较少"),
            emotion = listOf("通过停顿和动作表现情绪"), transition = listOf("用时间标记衔接场景"),
            writingGuidelines = listOf("先写人物动作，再呈现情绪"), avoidances = listOf("避免抽象情绪标签"),
            evidenceAndConfidence = listOf(
                StyleEvidence("narration", "high", "样本均使用第三人称"),
                StyleEvidence("diction", "medium", "放下和望向等动词承担推进"),
                StyleEvidence("sentenceRhythm", "high", "动作使用连续短句")
            )
        )
        return StyleAnalysisDraft(
            analysis = analysis, analysisJson = StyleAnalysisCodec.encode(analysis), sourceMeta = "{}",
            sourceType = StyleSourceType.CHAPTERS, modelName = model.displayName, modelIdentifier = model.name,
            sampling = StyleSampleSampler.plan(listOf(sample).toAnalysisInput()),
            mode = StyleAnalysisMode.DISTILLATION, batchCount = 3
        )
    }

    private class PageFixture(task: StyleDistillationTask, name: String = task.profileName) {
        var task by mutableStateOf(task)
        var profileName by mutableStateOf(name)
        var commandBusy by mutableStateOf(false)
        var visible by mutableStateOf(true)
        var backCount = 0
        var leaveCount = 0
        val pauseCalls = mutableListOf<Pair<String, Long>>()
        val resumeCalls = mutableListOf<String>()
        val discardCalls = mutableListOf<String>()
        val saveCalls = mutableListOf<Pair<String, String>>()
        val doneCalls = mutableListOf<String>()
        val openedIds = mutableListOf<String>()
        val nameChanges = mutableListOf<String>()
        val legacyCalls = mutableListOf<String>()
    }

    private companion object {
        const val LEFT_PAGE = "后台任务页面已离开"
    }
}
