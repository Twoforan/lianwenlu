package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.theme.surfaceElevation
import com.lianwenqi.app.ui.theme.uiBorderStroke
import com.lianwenqi.app.ui.components.revealOnIme
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.ui.components.CenteredDialog
import com.lianwenqi.app.ui.components.dialogContentTouchShield
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.Provider
import com.lianwenqi.app.data.entity.StyleProfile
import com.lianwenqi.app.data.style.StyleAnalysis
import com.lianwenqi.app.data.style.StyleAnalysisDraft
import com.lianwenqi.app.data.style.StyleAnalysisMode
import com.lianwenqi.app.data.style.StyleDistillationTask
import com.lianwenqi.app.data.style.StyleDistillationTaskStage
import com.lianwenqi.app.data.style.StyleDistillationTaskStatus
import com.lianwenqi.app.data.style.StyleDistillationPlanner
import com.lianwenqi.app.data.style.StyleSampleInput
import com.lianwenqi.app.data.style.StyleSample
import com.lianwenqi.app.data.style.StyleRequestBudget
import com.lianwenqi.app.data.style.StyleSampleStatus

/** 仅承载展示和交互回调；导入、模型调用与保存继续由原 ViewModel 负责。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StyleNewProfilePage(
    samples: List<StyleSample>,
    processing: Boolean,
    currentName: String?,
    models: List<AiModel>,
    providers: List<Provider>,
    selectedModelId: Long,
    phase: StyleAnalysisPhase,
    draft: StyleAnalysisDraft?,
    profileName: String,
    onBack: () -> Unit,
    onImport: () -> Unit,
    onPreview: (String) -> Unit,
    onRemove: (String) -> Unit,
    onSelectModel: (Long) -> Unit,
    onStartAnalysis: () -> Unit,
    onCancelAnalysis: () -> Unit,
    onResetAnalysis: () -> Unit,
    onProfileNameChange: (String) -> Unit,
    onSaveProfile: () -> Unit,
    onShowDetail: () -> Unit,
    onBackToList: () -> Unit,
    mode: StyleAnalysisMode = StyleAnalysisMode.ANALYSIS,
    distillationProgress: StyleDistillationProgress = StyleDistillationProgress(),
    onStartDistillation: () -> Unit = onStartAnalysis,
    /** 已完成批次的累计分析，只经现有详情回调交给外层展示。 */
    distillationPreview: StyleAnalysis? = null,
    backgroundTask: StyleDistillationTask? = null,
    taskCommandBusy: Boolean = false,
    taskCommandError: String? = null,
    onPauseTask: (String, Long) -> Unit = { _, _ -> onCancelAnalysis() },
    onResumeTask: (String) -> Unit = { onStartDistillation() },
    onDiscardTask: (String) -> Unit = { onResetAnalysis() },
    onSaveTask: (String, String) -> Unit = { _, _ -> onSaveProfile() },
    onSaveSnapshotTask: (String, String, Boolean, StyleDistillationTask) -> Unit = { taskId, name, _, _ ->
        onSaveTask(taskId, name)
    },
    onSkipTask: (String, Long) -> Unit = { _, _ -> },
    onLeaveBackgroundTask: () -> Unit = onBack,
    onTaskSavedDone: (String) -> Unit = { onBackToList() },
    onAnalyzeSmallSample: (() -> Unit)? = null,
    onRetrySmallBatches: ((String, Long) -> Unit)? = null
) {
    val palette = rememberStyleSettingsPalette()
    var snapshotDialogTask by remember { mutableStateOf<StyleDistillationTask?>(null) }
    var skipDialogTask by remember { mutableStateOf<StyleDistillationTask?>(null) }
    var snapshotSubmitted by remember(snapshotDialogTask) { mutableStateOf(false) }
    var snapshotSawBusy by remember(snapshotDialogTask) { mutableStateOf(false) }
    val retryPendingSave = backgroundTask?.pendingSave != null && !backgroundTask.saveError.isNullOrBlank()
    val saveBusy = taskCommandBusy || (backgroundTask?.pendingSave != null && !retryPendingSave)
    val taskMutationBusy = taskCommandBusy || backgroundTask?.pendingSave != null
    // 只有真正在保存或已保存时才锁定名称；暂停、跳过、重命名等命令进行中仍可继续输入。
    val nameLocked = (backgroundTask?.pendingSave != null && !retryPendingSave) ||
        (backgroundTask?.savedProfileId ?: 0L) > 0L
    LaunchedEffect(saveBusy, backgroundTask?.saveReceipt, backgroundTask?.lastSavedProfileId,
        backgroundTask?.saveError, taskCommandError, snapshotSubmitted) {
        if (snapshotSubmitted && saveBusy) snapshotSawBusy = true
        val opened = snapshotDialogTask
        if (snapshotSubmitted && opened != null && !saveBusy &&
            backgroundTask?.saveError == null && taskCommandError == null &&
            (snapshotSawBusy || backgroundTask?.saveReceipt != opened.saveReceipt ||
                backgroundTask?.lastSavedProfileId != opened.lastSavedProfileId)
        ) snapshotDialogTask = null
    }
    LaunchedEffect(backgroundTask?.id) {
        if (snapshotDialogTask?.id != backgroundTask?.id) snapshotDialogTask = null
        if (skipDialogTask?.id != backgroundTask?.id) skipDialogTask = null
    }
    LaunchedEffect(backgroundTask?.id, backgroundTask?.generation) {
        if (skipDialogTask != null &&
            (skipDialogTask?.id != backgroundTask?.id || skipDialogTask?.generation != backgroundTask?.generation)
        ) skipDialogTask = null
    }
    val usable = samples.filter { it.isUsable }
    val usableChars = usable.sumOf { it.charCount }
    val model = models.firstOrNull { it.id == selectedModelId }
    val requestChars = if (mode == StyleAnalysisMode.DISTILLATION) {
        backgroundTask?.batchChars ?: StyleDistillationPlanner.DEFAULT_BATCH_CHARS
    } else {
        StyleRequestBudget.sampleChars(model?.contextWindow ?: 0, model?.maxTokens ?: 0)
    }
    val analyzing = phase == StyleAnalysisPhase.Analyzing
    val distilling = phase is StyleAnalysisPhase.Distilling ||
        (backgroundTask?.status in setOf(StyleDistillationTaskStatus.QUEUED, StyleDistillationTaskStatus.RUNNING) &&
            backgroundTask?.stage == StyleDistillationTaskStage.BATCH)
    val finalizingDistillation = phase == StyleAnalysisPhase.FinalizingDistillation ||
        (backgroundTask?.status in setOf(StyleDistillationTaskStatus.QUEUED, StyleDistillationTaskStatus.RUNNING) &&
            backgroundTask?.stage == StyleDistillationTaskStage.FINALIZING)
    val saving = phase == StyleAnalysisPhase.Saving || backgroundTask?.status == StyleDistillationTaskStatus.SAVING
    val distillationTotalBatches = backgroundTask?.totalBatches ?: when (phase) {
        is StyleAnalysisPhase.Distilling -> phase.totalBatches
        is StyleAnalysisPhase.DistillationPaused -> phase.totalBatches
        is StyleAnalysisPhase.DistillationFailed -> phase.totalBatches
        is StyleAnalysisPhase.DistillationInvalidFormat -> phase.totalBatches
        else -> distillationProgress.totalBatches
    }
    val completedBatches = backgroundTask?.processedBatches ?: when (phase) {
        is StyleAnalysisPhase.DistillationPaused -> phase.completedBatches
        else -> distillationProgress.completedBatches
    }
    val successfulBatches = backgroundTask?.successfulBatches ?: completedBatches
    val skippedBatchCount = backgroundTask?.skippedBatches?.size ?: 0
    val allBatchesCompleted = distillationTotalBatches > 0 && completedBatches >= distillationTotalBatches
    val noSuccessfulFinalization = backgroundTask != null && allBatchesCompleted && successfulBatches == 0
    val finalizationPaused = (backgroundTask?.status == StyleDistillationTaskStatus.PAUSED &&
        backgroundTask.stage == StyleDistillationTaskStage.FINALIZING) ||
        (phase is StyleAnalysisPhase.DistillationPaused && allBatchesCompleted)
    val finalizationFailed = (backgroundTask?.status == StyleDistillationTaskStatus.FAILED &&
        backgroundTask.stage == StyleDistillationTaskStage.FINALIZING) ||
        phase is StyleAnalysisPhase.DistillationFinalizeFailed ||
        phase is StyleAnalysisPhase.DistillationFinalizeInvalidFormat ||
        ((phase is StyleAnalysisPhase.DistillationFailed || phase is StyleAnalysisPhase.DistillationInvalidFormat) && allBatchesCompleted)
    val batchFailed = backgroundTask?.canSkipBatch == true || when (phase) {
        is StyleAnalysisPhase.DistillationFailed -> !finalizationFailed && phase.currentBatch > 0 && phase.totalBatches > 0
        is StyleAnalysisPhase.DistillationInvalidFormat -> !finalizationFailed && phase.currentBatch > 0 && phase.totalBatches > 0
        else -> false
    }
    val noPlanFailure = (phase is StyleAnalysisPhase.DistillationFailed || phase is StyleAnalysisPhase.DistillationInvalidFormat) &&
        !finalizationFailed && !batchFailed
    val managedTask = backgroundTask != null
    val taskActive = backgroundTask?.status?.let { it != StyleDistillationTaskStatus.SAVED } == true
    val locked = analyzing || distilling || finalizingDistillation || saving || taskActive
    val hasModel = models.any { it.id == selectedModelId } || managedTask
    val canAnalyze = usable.isNotEmpty() && hasModel && !processing && !taskActive && !taskCommandBusy
    val hasResult = draft != null && (phase == StyleAnalysisPhase.ReadyToSave || saving ||
        phase is StyleAnalysisPhase.SaveFailed)

    Scaffold(
        modifier = Modifier.imePadding().testTag("style-new-profile-page"),
        containerColor = palette.page,
        topBar = {
            TopAppBar(
                title = {
                    Text("新建文风档案", color = palette.title, fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = palette.title)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = palette.page, scrolledContainerColor = palette.page
                )
            )
        },
        bottomBar = {
            if (backgroundTask != null) {
                BackgroundDistillationActionBar(
                    task = backgroundTask, profileName = profileName, palette = palette,
                    commandBusy = saveBusy,
                    canSave = hasResult && profileName.trim().isNotEmpty() &&
                        profileName.trim().length <= StyleProfile.MAX_NAME_LENGTH,
                    onPause = { onPauseTask(backgroundTask.id, backgroundTask.generation) },
                    onResume = { onResumeTask(backgroundTask.id) },
                    onDiscard = { onDiscardTask(backgroundTask.id) },
                    onSave = { onSaveTask(backgroundTask.id, profileName) },
                    onSaveSnapshot = { snapshotDialogTask = backgroundTask },
                    onDone = { onTaskSavedDone(backgroundTask.id) }
                )
            } else {
                NewStyleActionBar(
                    phase = phase, palette = palette, canAnalyze = canAnalyze,
                    canSave = hasResult && profileName.trim().isNotEmpty() &&
                        profileName.trim().length <= StyleProfile.MAX_NAME_LENGTH,
                    hint = when {
                        phase is StyleAnalysisPhase.Saved -> "可在文风管理中查看、编辑和使用此档案"
                        saving -> "正在保存分析结果，请稍候"
                        hasResult -> "确认保存后，档案才会写入文风管理"
                        analyzing -> "正在提炼文风特征，可随时取消本次分析"
                        finalizingDistillation -> if (distillationTotalBatches > 0) {
                            "全部 $distillationTotalBatches 批已完成，正在整理并校验最终文风档案"
                        } else {
                            "正在整理并校验最终文风档案"
                        }
                        distilling -> "正在按约 $requestChars 字一批提取并合并文风特征"
                        finalizationPaused -> "已完成全部 $completedBatches 批，最终整理已暂停；可继续最终整理或从头蒸馏"
                        finalizationFailed -> if (allBatchesCompleted) {
                            "已完成全部 $completedBatches 批，最终整理失败；可重试最终整理或从头蒸馏"
                        } else {
                            "最终整理失败，可重试最终整理或从头蒸馏"
                        }
                        phase is StyleAnalysisPhase.DistillationPaused -> "蒸馏已暂停，已完成批次会保留，可继续处理"
                        phase is StyleAnalysisPhase.DistillationFailed || phase is StyleAnalysisPhase.DistillationInvalidFormat ->
                            if (batchFailed) "蒸馏未完成，可重试失败批次或从头蒸馏"
                            else "蒸馏尚未开始，可调整样本或模型后再试"
                        processing -> "样本正在解析，完成后即可开始分析"
                        usable.isEmpty() -> "请先导入至少一个不少于 ${StyleSample.MIN_ANALYSIS_CHARS} 字符的样本"
                        !hasModel -> "请选择已配置的文本生成模型"
                        mode == StyleAnalysisMode.DISTILLATION -> "已就绪 · ${usable.size} 个样本，共 $usableChars 字 · 每批约 $requestChars 字"
                        else -> "已就绪 · ${usable.size} 个可用样本，共 $usableChars 字符"
                    },
                    onStart = if (mode == StyleAnalysisMode.DISTILLATION) onStartDistillation else onStartAnalysis,
                    onCancel = onCancelAnalysis,
                    onReset = onResetAnalysis, onSave = onSaveProfile, onDone = onBackToList,
                    mode = mode, distillationProgress = distillationProgress,
                    commandBusy = taskCommandBusy
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)
                .verticalScroll(rememberScrollState())
                .padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(palette.tile),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.AutoAwesome, null, tint = palette.accent, modifier = Modifier.size(22.dp))
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("从文字中，提炼专属文风", color = palette.title, fontSize = 16.sp,
                        lineHeight = 23.sp, fontWeight = FontWeight.SemiBold)
                    Text(if (mode == StyleAnalysisMode.DISTILLATION) "导入样本 · 分批蒸馏 · 命名保存" else "导入样本 · 模型分析 · 命名保存",
                        color = palette.secondary, fontSize = 11.sp, lineHeight = 17.sp)
                }
            }

            if (backgroundTask != null) {
                val taskProcessed = backgroundTask.processedBatches
                val taskSuccessful = backgroundTask.successfulBatches
                val taskSkipped = backgroundTask.skippedBatches.size
                val taskRemaining = (backgroundTask.totalBatches - taskProcessed).coerceAtLeast(0)
                val taskStatusLabel = when (backgroundTask.status) {
                    StyleDistillationTaskStatus.QUEUED -> "等待后台处理"
                    StyleDistillationTaskStatus.RUNNING -> "正在后台运行"
                    StyleDistillationTaskStatus.PAUSED -> "已暂停"
                    StyleDistillationTaskStatus.FAILED -> "需要处理"
                    StyleDistillationTaskStatus.READY_TO_SAVE -> "结果已就绪"
                    StyleDistillationTaskStatus.SAVING -> "正在保存档案"
                    StyleDistillationTaskStatus.SAVED -> "已保存"
                }
                val taskStatusMessage = when (backgroundTask.status) {
                    StyleDistillationTaskStatus.QUEUED, StyleDistillationTaskStatus.RUNNING ->
                        "离开此页后任务仍会在后台继续，成功批次会自动保存。"
                    StyleDistillationTaskStatus.PAUSED -> "任务已暂停，检查点已保存；可返回后继续处理。"
                    StyleDistillationTaskStatus.FAILED -> if (backgroundTask.canRetrySmaller && onRetrySmallBatches != null) {
                        "可按原字数重试，或从本批起缩小每批字数。缩小后会增加模型调用次数，费用可能上升。"
                    } else "任务遇到问题，已保留成功批次，可稍后重试。"
                    StyleDistillationTaskStatus.READY_TO_SAVE -> if (taskSkipped > 0) {
                        "累计结果已保留，含 $taskSkipped 个跳过批次；可命名保存实际覆盖范围。"
                    } else "蒸馏结果已保留；可稍后返回命名并保存。"
                    StyleDistillationTaskStatus.SAVING -> "档案正在保存；离开页面不会取消保存。"
                    StyleDistillationTaskStatus.SAVED -> "档案已保存到文风管理。"
                }
                Surface(
                    modifier = Modifier.fillMaxWidth().testTag("style-background-task-status"),
                    shape = RoundedCornerShape(12.dp), color = palette.card,
                    border = uiBorderStroke(1.dp, palette.border), shadowElevation = surfaceElevation(1.dp)
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(
                                Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(palette.tile),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Outlined.Info, null, tint = palette.accent, modifier = Modifier.size(18.dp))
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("后台蒸馏任务", color = palette.title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(taskStatusLabel, color = palette.accent, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                            }
                            if (backgroundTask.totalBatches > 0) {
                                Surface(shape = RoundedCornerShape(7.dp), color = palette.tile) {
                                    Text(
                                        "$taskProcessed/${backgroundTask.totalBatches} 已处理",
                                        color = palette.accent, fontSize = 10.sp, fontWeight = FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                        HorizontalDivider(color = palette.border)
                        Text(taskStatusMessage, color = palette.secondary, fontSize = 11.sp, lineHeight = 17.sp)
                        if (backgroundTask.status != StyleDistillationTaskStatus.SAVED) {
                            val taskProgress = if (backgroundTask.totalChars > 0) {
                                (backgroundTask.processedChars.toFloat() / backgroundTask.totalChars).coerceIn(0f, 1f)
                            } else 0f
                            LinearProgressIndicator(
                                progress = { taskProgress }, modifier = Modifier.fillMaxWidth(),
                                color = palette.accent, trackColor = palette.tile
                            )
                            Text(
                                "已处理 $taskProcessed / ${backgroundTask.totalBatches} 批 · 成功 $taskSuccessful · 跳过 $taskSkipped · 剩余 $taskRemaining",
                                color = palette.secondary, fontSize = 10.sp, lineHeight = 15.sp
                            )
                            Text(
                                "成功 ${backgroundTask.completedChars} / ${backgroundTask.totalChars} 字 · 已处理 ${backgroundTask.processedChars} 字",
                                color = palette.secondary, fontSize = 10.sp, lineHeight = 15.sp
                            )
                            backgroundTask.skippedBatches.takeIf { it.isNotEmpty() }?.let { skipped ->
                                Text(
                                    "已跳过：" + skipped.joinToString("、") {
                                        "第 ${it.index} 批（${it.charCount} 字）${it.reason.takeIf(String::isNotBlank)?.let { reason -> "：$reason" }.orEmpty()}"
                                    },
                                    color = palette.secondary, fontSize = 10.sp, lineHeight = 15.sp,
                                    maxLines = 3, overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        backgroundTask.error?.takeIf { it.isNotBlank() &&
                            !(hasResult && phase is StyleAnalysisPhase.SaveFailed)
                        }?.let {
                            Text(it, color = if (backgroundTask.status == StyleDistillationTaskStatus.PAUSED) palette.secondary
                                else MaterialTheme.colorScheme.error, fontSize = 11.sp, lineHeight = 16.sp)
                        }
                        backgroundTask.saveError?.takeIf { it.isNotBlank() }?.let {
                            Text("保存文风失败：$it", color = MaterialTheme.colorScheme.error,
                                fontSize = 11.sp, lineHeight = 17.sp)
                        }
                        if (retryPendingSave) {
                            Text("保存记录待确认；请重试保存，后台蒸馏与当前输入均保留。",
                                color = palette.accent, fontSize = 11.sp, lineHeight = 17.sp)
                        } else if (backgroundTask.pendingSave != null) {
                            Text("正在保存当前文风；后台任务仍会继续，关闭页面不会取消保存。",
                                color = palette.accent, fontSize = 11.sp, lineHeight = 17.sp)
                        } else if (backgroundTask.lastSavedProfileId > 0L) {
                            Text("已保存阶段文风：${backgroundTask.lastSavedProfileName}",
                                color = palette.accent, fontSize = 11.sp, lineHeight = 17.sp)
                        }
                        taskCommandError?.takeIf { it.isNotBlank() }?.let {
                            Text(it, color = MaterialTheme.colorScheme.error, fontSize = 11.sp, lineHeight = 16.sp)
                        }
                        if (backgroundTask.canRetrySmaller && onRetrySmallBatches != null) {
                            OutlinedButton(
                                onClick = { onRetrySmallBatches(backgroundTask.id, backgroundTask.generation) },
                                enabled = !taskMutationBusy,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                                shape = RoundedCornerShape(10.dp), border = uiBorderStroke(1.dp, palette.border),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent)
                            ) { Text("改为每批约 ${StyleDistillationPlanner.RETRY_BATCH_CHARS} 字并重试") }
                        }
                        if (backgroundTask.status != StyleDistillationTaskStatus.SAVED) {
                            OutlinedButton(
                                onClick = onLeaveBackgroundTask,
                                enabled = !taskCommandBusy,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                                shape = RoundedCornerShape(10.dp),
                                border = uiBorderStroke(1.dp, palette.border),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent)
                            ) {
                                Text(when (backgroundTask.status) {
                                    StyleDistillationTaskStatus.QUEUED, StyleDistillationTaskStatus.RUNNING -> "离开页面，后台继续"
                                    StyleDistillationTaskStatus.PAUSED, StyleDistillationTaskStatus.FAILED -> "返回文风中心，任务保留"
                                    StyleDistillationTaskStatus.READY_TO_SAVE -> "稍后命名保存，返回文风中心"
                                    StyleDistillationTaskStatus.SAVING -> "返回文风中心"
                                    StyleDistillationTaskStatus.SAVED -> "返回文风中心"
                                })
                            }
                        }
                    }
                }
            } else {
                taskCommandError?.takeIf { it.isNotBlank() }?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp, lineHeight = 18.sp)
                }
            }

            NewStyleCard(palette) {
                NewStyleSectionHeader("01", "文本样本", "选择能代表目标文风的文本", palette)
                if (samples.isEmpty()) {
                    NewStyleImportArea(palette, enabled = !locked && !processing, onImport = onImport)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("已导入 ${samples.size} 个文件", color = palette.secondary,
                            fontSize = 11.sp, lineHeight = 17.sp, modifier = Modifier.weight(1f))
                        Surface(shape = RoundedCornerShape(6.dp), color = palette.tile) {
                            Text("${usable.size} 个可用", color = palette.accent, fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                        }
                    }
                    samples.forEach { sample ->
                        key(sample.key) {
                            NewStyleSampleRow(sample, palette, enabled = !locked,
                                onPreview = { onPreview(sample.key) }, onRemove = { onRemove(sample.key) })
                        }
                    }
                    if (processing) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth(),
                            color = palette.accent, trackColor = palette.tile)
                        Text("正在解析：${currentName ?: "准备中…"}", color = palette.secondary,
                            fontSize = 11.sp, lineHeight = 17.sp)
                    }
                    OutlinedButton(
                        onClick = onImport, enabled = !processing && !locked,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                        shape = RoundedCornerShape(9.dp),
                        border = uiBorderStroke(1.dp, palette.border),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent)
                    ) {
                        Icon(Icons.Filled.Add, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (processing) "正在解析，请稍候" else "继续添加样本", fontSize = 12.sp)
                    }
                }
                Text("支持 TXT、EPUB、DOCX，可一次选择多个文件。每个样本至少 ${StyleSample.MIN_ANALYSIS_CHARS} 字符。",
                    color = palette.secondary, fontSize = 11.sp, lineHeight = 17.sp)
            }

            NewStyleCard(palette) {
                NewStyleSectionHeader("02", if (mode == StyleAnalysisMode.DISTILLATION) "蒸馏模型" else "分析模型",
                    "使用文本生成模型提炼写作特征", palette)
                AssistantModelSelector(
                    models = models, providers = providers, activeId = selectedModelId,
                    onSelect = onSelectModel, enabled = !locked
                )
                if (models.isEmpty()) {
                    Text("尚未配置模型，请先在「设置 → 模型」中添加文本生成模型并填写 API Key。",
                        color = MaterialTheme.colorScheme.error, fontSize = 11.sp, lineHeight = 18.sp)
                }
                HorizontalDivider(color = palette.border)
                Text(
                    if (mode == StyleAnalysisMode.DISTILLATION) {
                        if (backgroundTask?.originalBatches != null) {
                            "前 ${backgroundTask.originalBatches.count} 批保留原划分，之后每批约 $requestChars 字。每批和最终整理各调用一次模型。"
                        } else {
                            "按约 $requestChars 字分批处理全部样本，每批成功后更新累计结果。每批和最终整理各调用一次模型。"
                        }
                    } else {
                        "单次最多分析 $requestChars 字符；超出时，将均匀节选样本的开头、中段与结尾。"
                    },
                    color = palette.secondary, fontSize = 11.sp, lineHeight = 18.sp
                )
            }

            when {
                noSuccessfulFinalization -> NewStyleCard(palette) {
                    Text("暂无成功批次", color = palette.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text("所有批次均已跳过，没有可保存或最终整理的文风结果。可放弃本次任务后重新导入样本。",
                        color = palette.secondary, fontSize = 12.sp, lineHeight = 20.sp)
                }
                hasResult -> NewStyleResultCard(
                    draft = requireNotNull(draft), profileName = profileName,
                    // 每次输入都会触发后台重命名命令，命令进行中不能让输入框失焦，否则输入法会被关闭。
                    saving = saving || nameLocked,
                    error = (phase as? StyleAnalysisPhase.SaveFailed)?.message,
                    distillationBatchCount = if (mode == StyleAnalysisMode.DISTILLATION) distillationTotalBatches else 0,
                    palette = palette, onNameChange = onProfileNameChange, onShowDetail = onShowDetail,
                    task = backgroundTask
                )
                phase is StyleAnalysisPhase.Saved -> NewStyleCard(palette) {
                    Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Filled.Check, null, tint = palette.accent, modifier = Modifier.size(24.dp))
                        Text("文风档案已保存", color = palette.title, fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold)
                    }
                    Text("「${phase.name}」已加入文风管理，可为书籍绑定并在创作时复用。",
                        color = palette.secondary, fontSize = 12.sp, lineHeight = 19.sp)
                }
                analyzing -> NewStyleCard(palette) {
                    NewStyleSectionHeader("03", "正在分析文风", "分析完成后，可预览结果并命名保存", palette)
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(),
                        color = palette.accent, trackColor = palette.tile)
                    Text("正在分析 ${usable.size} 个样本，请稍候…", color = palette.secondary,
                        fontSize = 11.sp, lineHeight = 17.sp)
                }
                finalizingDistillation -> NewStyleCard(palette) {
                    NewStyleSectionHeader(
                        "03", "正在整理最终档案",
                        if (skippedBatchCount > 0) "已处理所有批次（成功 $successfulBatches · 跳过 $skippedBatchCount），正在合并并校验累计结果"
                        else "所有批次已成功，正在合并并校验累计结果",
                        palette
                    )
                    LinearProgressIndicator(progress = { if (allBatchesCompleted) 1f else 0f },
                        modifier = Modifier.fillMaxWidth(), color = palette.accent, trackColor = palette.tile)
                    Text(if (distillationTotalBatches > 0) {
                        "已处理 $completedBatches / $distillationTotalBatches 批 · 成功 $successfulBatches · 跳过 $skippedBatchCount · 正在整理最终文风档案"
                    } else {
                        "正在整理最终文风档案…"
                    }, color = palette.secondary, fontSize = 11.sp, lineHeight = 17.sp)
                    DistillationPreviewContent(
                        preview = distillationPreview, completedBatches = completedBatches,
                        totalBatches = distillationTotalBatches, palette = palette, onShowDetail = onShowDetail
                    )
                }
                distilling || phase is StyleAnalysisPhase.DistillationPaused -> {
                    val progressChars = backgroundTask?.processedChars ?: distillationProgress.completedChars
                    val progressTotalChars = backgroundTask?.totalChars ?: distillationProgress.totalChars
                    val progressFraction = if (progressTotalChars <= 0) 0f else
                        progressChars.toFloat() / progressTotalChars
                    NewStyleCard(palette) {
                        NewStyleSectionHeader("03", when {
                            distilling -> "正在蒸馏文风"
                            finalizationPaused -> "最终整理已暂停"
                            else -> "蒸馏已暂停"
                        }, when {
                            finalizationPaused -> "所有可继续的批次已处理，累计结果已保留，可继续最终整理"
                            else -> "逐批提取规律并持续合并累计结果"
                        }, palette)
                        LinearProgressIndicator(progress = { progressFraction.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(), color = palette.accent, trackColor = palette.tile)
                        val progressLabel = backgroundTask?.let { task ->
                            "已处理 ${task.processedBatches} / ${task.totalBatches} 批 · 成功 ${task.successfulBatches} · 跳过 ${task.skippedBatches.size} · 剩余 ${(task.totalBatches - task.processedBatches).coerceAtLeast(0)}"
                        } ?: when (val current = phase) {
                            is StyleAnalysisPhase.Distilling -> "第 ${current.currentBatch} / ${current.totalBatches} 批"
                            is StyleAnalysisPhase.DistillationPaused -> if (finalizationPaused) {
                                "已处理 ${current.completedBatches} / ${current.totalBatches} 批 · 最终整理已暂停"
                            } else {
                                "已处理 ${current.completedBatches} / ${current.totalBatches} 批"
                            }
                            else -> ""
                        }
                        Text(progressLabel, color = palette.secondary, fontSize = 11.sp, lineHeight = 17.sp)
                        if (backgroundTask != null) {
                            Text(
                                "成功 ${backgroundTask.completedChars} / ${backgroundTask.totalChars} 字 · 已处理 ${backgroundTask.processedChars} 字",
                                color = palette.secondary, fontSize = 10.sp, lineHeight = 15.sp
                            )
                        } else if (!finalizationPaused) {
                            Text(
                                "已处理 ${distillationProgress.completedChars} / ${distillationProgress.totalChars} 字",
                                color = palette.secondary, fontSize = 10.sp, lineHeight = 15.sp
                            )
                        }
                        DistillationPreviewContent(
                            preview = distillationPreview, completedBatches = completedBatches,
                            totalBatches = distillationTotalBatches, palette = palette, onShowDetail = onShowDetail
                        )
                    }
                }
                batchFailed || finalizationFailed || noPlanFailure -> {
                    val message = when (val current = phase) {
                        is StyleAnalysisPhase.DistillationFailed -> current.message.removeFinalizationPrefixIfNeeded()
                        is StyleAnalysisPhase.DistillationInvalidFormat -> current.message.removeFinalizationPrefixIfNeeded()
                        is StyleAnalysisPhase.DistillationFinalizeFailed -> current.message.removeFinalizationPrefixIfNeeded()
                        is StyleAnalysisPhase.DistillationFinalizeInvalidFormat -> current.message.removeFinalizationPrefixIfNeeded()
                        else -> ""
                    }
                    val title = when {
                        finalizationFailed -> "最终整理失败"
                        batchFailed -> "蒸馏未完成"
                        else -> "蒸馏尚未开始"
                    }
                    val statusMessage = when {
                        finalizationFailed -> message
                        batchFailed && backgroundTask?.canSkipBatch == true ->
                            "第 ${backgroundTask.processedBatches + 1} 批${if (backgroundTask.invalidFormat) "格式错误" else "失败"}：$message"
                        batchFailed && phase is StyleAnalysisPhase.DistillationFailed ->
                            "第 ${phase.currentBatch} 批失败：$message"
                        batchFailed && phase is StyleAnalysisPhase.DistillationInvalidFormat ->
                            "第 ${phase.currentBatch} 批格式错误：$message"
                        else -> message
                    }
                    val recoveryMessage = when {
                        finalizationFailed && backgroundTask != null ->
                            "已保留成功 ${backgroundTask.successfulBatches} 批、跳过 ${backgroundTask.skippedBatches.size} 批的累计结果；可重试最终整理或直接保存。"
                        finalizationFailed && distillationTotalBatches > 0 ->
                            "已保留全部 $distillationTotalBatches 批累计结果，可重试最终整理。"
                        finalizationFailed -> "已保留累计结果，可重试最终整理或直接保存。"
                        batchFailed && backgroundTask?.canSkipBatch == true ->
                            "此前成功 ${backgroundTask.successfulBatches} 批已保留；可重试本批、跳过继续，或保存当前累计文风。"
                        batchFailed -> "此前成功批次已保留，可重试当前批次。"
                        else -> "请先导入可用样本并选择模型，再开始蒸馏。"
                    }
                    Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(title, color = MaterialTheme.colorScheme.error, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            if (statusMessage.isNotBlank()) {
                                Text(statusMessage, color = MaterialTheme.colorScheme.error, fontSize = 12.sp, lineHeight = 19.sp)
                            }
                            Text(recoveryMessage, color = palette.secondary, fontSize = 11.sp, lineHeight = 17.sp)
                            if (backgroundTask?.canSkipBatch == true) {
                                val currentTask = backgroundTask
                                val sourceDetails = remember(samples, currentTask.id, currentTask.generation) {
                                    failedDistillationBatchSources(samples, currentTask)
                                }
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(10.dp), color = palette.card,
                                    border = uiBorderStroke(1.dp, palette.border)
                                ) {
                                    Column(Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Text("本批来源（仅显示文件名和字符范围）", color = palette.title,
                                            fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                        if (sourceDetails == null) {
                                            Text("第 ${currentTask.processedBatches + 1} 批 · 来源范围暂不可用",
                                                color = palette.secondary, fontSize = 10.sp, lineHeight = 15.sp)
                                        } else {
                                            sourceDetails.sourceRanges.forEach { range ->
                                                Text(range, color = palette.secondary, fontSize = 10.sp, lineHeight = 15.sp)
                                            }
                                            Text("本批共 ${sourceDetails.charCount} 字；跳过后不会纳入累计结果。",
                                                color = palette.secondary, fontSize = 10.sp, lineHeight = 15.sp)
                                        }
                                    }
                                }
                                OutlinedButton(
                                    onClick = { skipDialogTask = currentTask },
                                    enabled = !taskMutationBusy,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).testTag("style-skip-distillation-batch"),
                                    shape = RoundedCornerShape(10.dp),
                                    border = uiBorderStroke(1.dp, palette.border),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent)
                                ) { Text("跳过本批并继续", fontSize = 12.sp) }
                            }
                            DistillationPreviewContent(
                                preview = distillationPreview, completedBatches = completedBatches,
                                totalBatches = distillationTotalBatches, palette = palette, onShowDetail = onShowDetail
                            )
                        }
                    }
                }
                phase is StyleAnalysisPhase.Failed || phase is StyleAnalysisPhase.InvalidFormat -> {
                    val message = when (phase) {
                        is StyleAnalysisPhase.Failed -> phase.message
                        is StyleAnalysisPhase.InvalidFormat -> "分析结果格式不合法：${phase.message}"
                        else -> ""
                    }
                    Surface(shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text("本次分析未完成", color = MaterialTheme.colorScheme.error,
                                fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(message, color = MaterialTheme.colorScheme.error, fontSize = 12.sp, lineHeight = 19.sp)
                            Text("已保留导入的样本，可调整模型后重新分析。", color = palette.secondary,
                                fontSize = 11.sp, lineHeight = 17.sp)
                            if (onAnalyzeSmallSample != null && minOf(usableChars, requestChars) > StyleRequestBudget.SMALL_CHARS) {
                                Button(onClick = onAnalyzeSmallSample, enabled = canAnalyze, modifier = Modifier.fillMaxWidth()) {
                                    Text("改用最多 ${StyleRequestBudget.SMALL_CHARS} 字的节选重新分析")
                                }
                            }
                        }
                    }
                }
            }

            if (mode == StyleAnalysisMode.DISTILLATION) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.Info, null, tint = palette.secondary,
                        modifier = Modifier.padding(top = 1.dp).size(15.dp))
                    Text("后台蒸馏检查点保存在本机；离开页面不会取消任务。完成后需命名并保存，才会创建档案。",
                        color = palette.secondary, fontSize = 11.sp, lineHeight = 18.sp)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.Info, null, tint = palette.secondary,
                    modifier = Modifier.padding(top = 1.dp).size(15.dp))
                Text("导入与预览在本地完成；开始分析后，可用样本将发送至所选模型。文风档案仅保存分析结果，不保存样本原文。",
                    color = palette.secondary, fontSize = 11.sp, lineHeight = 18.sp)
            }
        }
    }
    snapshotDialogTask?.let { snapshot ->
        StyleDistillationSnapshotDialog(
            snapshot = snapshot,
            initialName = profileName,
            busy = saveBusy,
            retryPendingSave = retryPendingSave,
            error = backgroundTask?.saveError ?: taskCommandError,
            newerResultAvailable = backgroundTask?.let {
                it.processedBatches != snapshot.processedBatches || it.finalAnalysis != snapshot.finalAnalysis
            } == true,
            onDismiss = { snapshotDialogTask = null },
            onConfirm = { name, update ->
                if (!saveBusy && (retryPendingSave || backgroundTask?.canSaveCurrent == true)) {
                    snapshotSubmitted = true
                    onSaveSnapshotTask(snapshot.id, name, update, snapshot)
                }
            }
        )
    }
    skipDialogTask?.let { requested ->
        val sources = remember(samples, requested) { failedDistillationBatchSources(samples, requested) }
        StyleDistillationSkipDialog(
            task = requested, sources = sources?.sourceRanges.orEmpty(), charCount = sources?.charCount,
            busy = taskMutationBusy,
            onDismiss = { skipDialogTask = null },
            onConfirm = {
                val current = backgroundTask
                if (!taskMutationBusy && current?.id == requested.id && current.generation == requested.generation &&
                    current.canSkipBatch && current.processedBatches == requested.processedBatches
                ) onSkipTask(requested.id, requested.generation)
                skipDialogTask = null
            }
        )
    }
}

@Composable
private fun NewStyleCard(palette: StyleSettingsPalette, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
        color = palette.card, border = uiBorderStroke(1.dp, palette.border), shadowElevation = surfaceElevation(2.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
private fun NewStyleSectionHeader(number: String, title: String, description: String, palette: StyleSettingsPalette) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).background(palette.tile),
            contentAlignment = Alignment.Center) {
            Text(number, color = palette.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = palette.title, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
            Text(description, color = palette.secondary, fontSize = 11.sp, lineHeight = 17.sp)
        }
    }
}

private data class DistillationBatchSourceDetails(val charCount: Int, val sourceRanges: List<String>)

private fun failedDistillationBatchSources(
    samples: List<StyleSample>,
    task: StyleDistillationTask
): DistillationBatchSourceDetails? {
    val inputs = samples.asSequence().filter { it.isUsable }.sortedBy { it.order }.map {
        StyleSampleInput(it.fileName, it.format, it.order, it.charCount, it.text)
    }.toList()
    val batch = task.plan(inputs).batches.getOrNull(task.processedBatches)
        ?: return null
    val namesByOrder = inputs.associate { it.order to it.fileName }
    val ranges = batch.segments.groupBy { it.sampleOrder }.map { (order, segments) ->
        val position = segments.joinToString("、") { "${it.startChar + 1}-${it.endChar}" }
        "${namesByOrder[order] ?: "样本 $order"} · 第 $position 字"
    }
    return DistillationBatchSourceDetails(batch.charCount, ranges)
}

@Composable
private fun DistillationPreviewContent(
    preview: StyleAnalysis?, completedBatches: Int, totalBatches: Int,
    palette: StyleSettingsPalette, onShowDetail: () -> Unit
) {
    if (preview == null) return
    HorizontalDivider(color = palette.border)
    Text(
        if (totalBatches > 0) "累计结果预览 · 已处理 $completedBatches / $totalBatches 批" else "累计结果预览",
        color = palette.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold
    )
    Text(preview.overview, color = palette.title, fontSize = 12.sp, lineHeight = 19.sp,
        maxLines = 4, overflow = TextOverflow.Ellipsis)
    TextButton(onClick = onShowDetail, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp),
        colors = ButtonDefaults.textButtonColors(contentColor = palette.accent)) {
        Text("查看累计结果", fontSize = 12.sp)
    }
}

private fun String.removeFinalizationPrefixIfNeeded(): String =
    removePrefix("最终整理失败：").removePrefix("最终整理失败:").trimStart()

@Composable
private fun NewStyleImportArea(palette: StyleSettingsPalette, enabled: Boolean, onImport: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(palette.tile)
            .border(1.dp, palette.accent.copy(alpha = 0.18f), shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onImport)
            .testTag("style-import-samples").padding(horizontal = 14.dp, vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Icon(Icons.Outlined.FileUpload, null, tint = palette.accent, modifier = Modifier.size(28.dp))
        Text("点击导入文本样本", color = palette.accent, fontSize = 13.sp,
            lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
        Text("选取你想学习的写作片段", color = palette.secondary, fontSize = 11.sp, lineHeight = 17.sp)
    }
}

@Composable
private fun NewStyleSampleRow(
    sample: StyleSample, palette: StyleSettingsPalette, enabled: Boolean,
    onPreview: () -> Unit, onRemove: () -> Unit
) {
    val failed = sample.status == StyleSampleStatus.FAILED || sample.isTooShort
    val statusColor = if (failed) MaterialTheme.colorScheme.error else if (sample.isUsable) palette.accent else palette.secondary
    Surface(shape = RoundedCornerShape(9.dp), color = palette.page, border = uiBorderStroke(1.dp, palette.border)) {
        Column(Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp, top = 5.dp, bottom = 5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Description, null, tint = palette.accent, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(9.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("${sample.order}. ${sample.fileName}", color = palette.title, fontSize = 12.sp,
                        lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("${sample.format.label} · ${when (sample.status) {
                        StyleSampleStatus.PENDING -> "等待处理"
                        StyleSampleStatus.PARSING -> "正在解析…"
                        StyleSampleStatus.SUCCESS -> "已提取 ${sample.charCount} 字符"
                        StyleSampleStatus.FAILED -> "解析失败"
                    }}", color = statusColor, fontSize = 10.sp, lineHeight = 16.sp)
                }
                IconButton(onClick = onRemove, enabled = enabled,
                    modifier = Modifier.testTag("style-remove-${sample.key}")) {
                    Icon(Icons.Filled.Close, "移除样本 ${sample.fileName}", tint = palette.secondary,
                        modifier = Modifier.size(17.dp))
                }
            }
            if (failed) {
                Text(if (sample.isTooShort) "内容少于 ${StyleSample.MIN_ANALYSIS_CHARS} 字符，无法用于分析"
                    else sample.error ?: "解析失败，请移除后重新导入",
                    color = MaterialTheme.colorScheme.error, fontSize = 11.sp, lineHeight = 17.sp,
                    modifier = Modifier.padding(start = 29.dp, end = 10.dp, bottom = 4.dp))
            }
            if (sample.status == StyleSampleStatus.SUCCESS && sample.text.isNotBlank()) {
                TextButton(onClick = onPreview, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = palette.accent),
                    modifier = Modifier.padding(start = 21.dp).heightIn(min = 40.dp)) {
                    Text("预览正文", fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun NewStyleResultCard(
    draft: StyleAnalysisDraft, profileName: String, saving: Boolean, error: String?, distillationBatchCount: Int,
    palette: StyleSettingsPalette, onNameChange: (String) -> Unit, onShowDetail: () -> Unit,
    task: StyleDistillationTask? = null
) {
    val nameTooLong = profileName.trim().length > StyleProfile.MAX_NAME_LENGTH
    NewStyleCard(palette) {
        NewStyleSectionHeader("03", "确认文风档案", "分析已完成，预览结果后为档案命名", palette)
        Surface(shape = RoundedCornerShape(9.dp), color = palette.tile) {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("整体风格", color = palette.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Text(draft.analysis.overview, color = palette.title, fontSize = 12.sp, lineHeight = 20.sp,
                    maxLines = 6, overflow = TextOverflow.Ellipsis)
                Text("${draft.modelName} · ${draft.sampling.analyzedSampleCount} 个样本 · ${draft.sampling.includedChars} 字符",
                    color = palette.secondary, fontSize = 10.sp, lineHeight = 16.sp)
                if (distillationBatchCount > 0) {
                    if (task != null && task.skippedBatches.isNotEmpty()) {
                        Text("部分覆盖 · 成功 ${task.successfulBatches} / ${task.totalBatches} 批 · 跳过 ${task.skippedBatches.size} 批",
                            color = palette.accent, fontSize = 11.sp, lineHeight = 18.sp)
                        Text("实际纳入 ${task.completedChars} / ${task.totalChars} 字；跳过的批次未纳入文风结果。",
                            color = palette.secondary, fontSize = 10.sp, lineHeight = 17.sp)
                    } else {
                        Text("全量蒸馏 · $distillationBatchCount 批完成",
                            color = palette.secondary, fontSize = 10.sp, lineHeight = 16.sp)
                    }
                }
                Text("取样方式：${draft.sampling.strategy.label}", color = palette.secondary, fontSize = 10.sp, lineHeight = 16.sp)
                TextButton(onClick = onShowDetail, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = palette.accent)) {
                    Text("查看完整分析", fontSize = 12.sp)
                }
            }
        }
        HorizontalDivider(color = palette.border)
        OutlinedTextField(
            value = profileName, onValueChange = onNameChange, enabled = !saving, singleLine = true,
            label = { Text("档案名称", fontSize = 12.sp) },
            placeholder = { Text("例如：冷峻叙事、温柔日常", fontSize = 12.sp) },
            textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, color = palette.title),
            supportingText = {
                Text(if (nameTooLong) "档案名称不能超过 ${StyleProfile.MAX_NAME_LENGTH} 字"
                    else "${profileName.trim().length} / ${StyleProfile.MAX_NAME_LENGTH} 字", fontSize = 10.sp)
            },
            isError = nameTooLong, shape = RoundedCornerShape(9.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = palette.accent, unfocusedBorderColor = palette.border,
                focusedLabelColor = palette.accent, unfocusedLabelColor = palette.secondary,
                focusedContainerColor = palette.page, unfocusedContainerColor = palette.page,
                cursorColor = palette.accent
            ),
            modifier = Modifier.revealOnIme().fillMaxWidth().testTag("style-profile-name")
        )
        if (error != null) {
            Text(error, color = MaterialTheme.colorScheme.error, fontSize = 12.sp, lineHeight = 19.sp)
        }
    }
}

@Composable
private fun NewStyleSecondaryAction(
    label: String, onClick: () -> Unit, enabled: Boolean, palette: StyleSettingsPalette,
    stacked: Boolean, modifier: Modifier
) {
    TextButton(
        onClick = onClick, enabled = enabled,
        colors = ButtonDefaults.textButtonColors(contentColor = palette.accent),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = if (stacked) 4.dp else 10.dp),
        modifier = modifier.heightIn(min = if (stacked) 48.dp else 46.dp)
    ) {
        if (stacked) Text(label, fontSize = 12.sp, lineHeight = 18.sp, maxLines = 2)
        else Text(label, fontSize = 12.sp)
    }
}

@Composable
private fun NewStylePrimaryAction(
    label: String, onClick: () -> Unit, enabled: Boolean, showProgress: Boolean, showIcon: Boolean,
    palette: StyleSettingsPalette, stacked: Boolean, modifier: Modifier
) {
    Button(
        onClick = onClick, enabled = enabled,
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.buttonColors(containerColor = palette.accent,
            contentColor = appColors.onAccent,
            disabledContainerColor = palette.tile, disabledContentColor = palette.secondary),
        contentPadding = PaddingValues(horizontal = if (stacked) 16.dp else 24.dp,
            vertical = if (stacked) 4.dp else 10.dp),
        modifier = modifier.heightIn(min = if (stacked) 48.dp else 46.dp).testTag("style-primary-action")
    ) {
        if (showProgress) {
            CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp, color = palette.accent)
            Spacer(Modifier.width(8.dp))
        } else if (showIcon) {
            Icon(Icons.Filled.AutoAwesome, null, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(7.dp))
        }
        if (stacked) Text(label, fontSize = 13.sp, lineHeight = 18.sp,
            maxLines = 2, fontWeight = FontWeight.SemiBold)
        else Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun BackgroundDistillationActionBar(
    task: StyleDistillationTask,
    profileName: String,
    palette: StyleSettingsPalette,
    commandBusy: Boolean,
    canSave: Boolean,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onDiscard: () -> Unit,
    onSave: () -> Unit,
    onSaveSnapshot: () -> Unit,
    onDone: () -> Unit
) {
    val running = task.status == StyleDistillationTaskStatus.QUEUED ||
        task.status == StyleDistillationTaskStatus.RUNNING
    val saving = task.status == StyleDistillationTaskStatus.SAVING
    val saved = task.status == StyleDistillationTaskStatus.SAVED
    val finalizing = task.stage == StyleDistillationTaskStage.FINALIZING ||
        (task.totalBatches > 0 && task.processedBatches >= task.totalBatches)
    val hasPreviousSave = task.lastSavedProfileId > 0L
    val retryPendingSave = task.pendingSave != null && !task.saveError.isNullOrBlank()
    val mutationBusy = commandBusy || task.pendingSave != null
    val nothingToFinalize = finalizing && task.successfulBatches == 0
    val primaryLabel = when {
        retryPendingSave && task.status == StyleDistillationTaskStatus.READY_TO_SAVE -> "重试保存"
        nothingToFinalize -> "暂无成功结果"
        saved -> "返回档案列表"
        saving -> "正在保存…"
        task.status == StyleDistillationTaskStatus.READY_TO_SAVE && task.error != null -> "重试保存"
        task.status == StyleDistillationTaskStatus.READY_TO_SAVE && hasPreviousSave -> "保存文风…"
        task.status == StyleDistillationTaskStatus.READY_TO_SAVE -> "保存档案"
        running -> if (finalizing) "正在整理最终档案…" else "正在后台蒸馏…"
        task.status == StyleDistillationTaskStatus.PAUSED -> if (finalizing) "继续最终整理" else "继续蒸馏"
        task.status == StyleDistillationTaskStatus.FAILED -> if (finalizing) "重试最终整理" else "重试第 ${task.completedBatches + 1} 批"
        else -> "继续蒸馏"
    }
    val primaryAction = when {
        retryPendingSave && task.status == StyleDistillationTaskStatus.READY_TO_SAVE -> onSaveSnapshot
        saved -> onDone
        task.status == StyleDistillationTaskStatus.READY_TO_SAVE && hasPreviousSave && task.savedProfileId <= 0L -> onSaveSnapshot
        task.status == StyleDistillationTaskStatus.READY_TO_SAVE -> onSave
        task.status == StyleDistillationTaskStatus.PAUSED || task.status == StyleDistillationTaskStatus.FAILED -> onResume
        else -> ({})
    }
    val primaryEnabled = !commandBusy && !nothingToFinalize && when {
        retryPendingSave && task.status == StyleDistillationTaskStatus.READY_TO_SAVE -> true
        saved -> true
        task.status == StyleDistillationTaskStatus.READY_TO_SAVE -> if (hasPreviousSave) task.canSaveCurrent else canSave
        task.status == StyleDistillationTaskStatus.PAUSED || task.status == StyleDistillationTaskStatus.FAILED -> !mutationBusy
        else -> false
    }
    val showSecondary = !saved && task.status != StyleDistillationTaskStatus.SAVING
    val secondaryLabel = if (running) "暂停蒸馏" else "放弃本次蒸馏"
    val secondaryAction = when {
        running -> onPause
        showSecondary -> onDiscard
        else -> ({})
    }
    val hint = when {
        retryPendingSave -> "保存记录待确认；可重试保存，成功批次与当前输入均保留"
        nothingToFinalize -> "没有成功批次可保存或整理；可放弃任务后重新导入样本"
        saved -> "档案已保存，可在文风管理中查看、编辑和使用"
        saving -> "保存请求由应用任务管理器处理，请稍候"
        task.status == StyleDistillationTaskStatus.READY_TO_SAVE -> if (task.skippedBatches.isEmpty()) {
            "最终结果已整理；命名后保存才会创建文风档案"
        } else "最终结果已整理，含 ${task.skippedBatches.size} 个跳过批次；按实际成功范围保存"
        running -> "后台蒸馏正在进行；离开页面不会暂停任务"
        task.status == StyleDistillationTaskStatus.PAUSED -> "任务检查点已保留；可继续、或确认放弃任务"
        else -> "成功批次与累计结果已保留，可重试当前阶段"
    }
    Surface(color = palette.card, shadowElevation = surfaceElevation(6.dp)) {
        Column {
            HorizontalDivider(color = palette.border)
            Column(
                Modifier.navigationBarsPadding().padding(horizontal = 18.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(hint, color = palette.secondary, fontSize = 11.sp, lineHeight = 17.sp)
                if (!saved && !saving && task.status != StyleDistillationTaskStatus.READY_TO_SAVE) {
                    OutlinedButton(
                        onClick = onSaveSnapshot,
                        enabled = !commandBusy && (retryPendingSave || (task.pendingSave == null && task.canSaveCurrent)),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).testTag("style-save-current-action"),
                        shape = RoundedCornerShape(10.dp), border = uiBorderStroke(1.dp, palette.border),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent)
                    ) {
                        Text(when {
                            retryPendingSave -> "重试保存"
                            task.pendingSave != null -> "正在保存当前文风…"
                            else -> "保存当前文风"
                        },
                            Modifier.fillMaxWidth(), fontSize = 13.sp, lineHeight = 20.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
                val stacked = LocalDensity.current.fontScale >= 1.35f
                val showProgress = running || saving || commandBusy
                if (stacked) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (showSecondary) NewStyleSecondaryAction(
                            label = secondaryLabel, onClick = secondaryAction,
                            enabled = !mutationBusy, palette = palette, stacked = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        NewStylePrimaryAction(
                            label = primaryLabel, onClick = primaryAction, enabled = primaryEnabled,
                            showProgress = showProgress, showIcon = !saved && !saving,
                            palette = palette, stacked = true, modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (showSecondary) NewStyleSecondaryAction(
                            label = secondaryLabel, onClick = secondaryAction,
                            enabled = !mutationBusy, palette = palette, stacked = false,
                            modifier = Modifier
                        )
                        NewStylePrimaryAction(
                            label = primaryLabel, onClick = primaryAction, enabled = primaryEnabled,
                            showProgress = showProgress, showIcon = !saved && !saving,
                            palette = palette, stacked = false, modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NewStyleActionBar(
    phase: StyleAnalysisPhase, palette: StyleSettingsPalette, canAnalyze: Boolean, canSave: Boolean,
    hint: String, onStart: () -> Unit, onCancel: () -> Unit, onReset: () -> Unit,
    onSave: () -> Unit, onDone: () -> Unit,
    mode: StyleAnalysisMode, distillationProgress: StyleDistillationProgress,
    commandBusy: Boolean = false
) {
    val distillation = mode == StyleAnalysisMode.DISTILLATION
    val analyzing = phase == StyleAnalysisPhase.Analyzing
    val distilling = phase is StyleAnalysisPhase.Distilling
    val finalizing = phase == StyleAnalysisPhase.FinalizingDistillation
    val totalBatches = when (phase) {
        is StyleAnalysisPhase.Distilling -> phase.totalBatches
        is StyleAnalysisPhase.DistillationPaused -> phase.totalBatches
        is StyleAnalysisPhase.DistillationFailed -> phase.totalBatches
        is StyleAnalysisPhase.DistillationInvalidFormat -> phase.totalBatches
        else -> distillationProgress.totalBatches
    }
    val completedBatches = when (phase) {
        is StyleAnalysisPhase.DistillationPaused -> phase.completedBatches
        else -> distillationProgress.completedBatches
    }
    val allBatchesCompleted = totalBatches > 0 && completedBatches >= totalBatches
    val finalizationPaused = phase is StyleAnalysisPhase.DistillationPaused && allBatchesCompleted
    val finalizationFailed = phase is StyleAnalysisPhase.DistillationFinalizeFailed ||
        phase is StyleAnalysisPhase.DistillationFinalizeInvalidFormat ||
        ((phase is StyleAnalysisPhase.DistillationFailed || phase is StyleAnalysisPhase.DistillationInvalidFormat) && allBatchesCompleted)
    val batchFailed = when (phase) {
        is StyleAnalysisPhase.DistillationFailed -> !finalizationFailed && phase.currentBatch > 0 && phase.totalBatches > 0
        is StyleAnalysisPhase.DistillationInvalidFormat -> !finalizationFailed && phase.currentBatch > 0 && phase.totalBatches > 0
        else -> false
    }
    val busy = analyzing || distilling || finalizing
    val saving = phase == StyleAnalysisPhase.Saving
    val result = phase == StyleAnalysisPhase.ReadyToSave || saving || phase is StyleAnalysisPhase.SaveFailed
    val saved = phase is StyleAnalysisPhase.Saved
    val paused = phase is StyleAnalysisPhase.DistillationPaused
    Surface(color = palette.card, shadowElevation = surfaceElevation(6.dp)) {
        Column {
            HorizontalDivider(color = palette.border)
            Column(Modifier.navigationBarsPadding().padding(horizontal = 18.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(hint, color = palette.secondary, fontSize = 11.sp, lineHeight = 17.sp)
                val largeFontScale = LocalDensity.current.fontScale >= 1.35f
                val showSecondaryAction = busy || result || saved || paused || batchFailed || finalizationFailed
                val secondaryLabel = when {
                    busy && distillation -> "暂停蒸馏"
                    busy -> "取消分析"
                    distillation && (paused || batchFailed || finalizationFailed) -> "从头蒸馏"
                    distillation -> "重新蒸馏"
                    saved -> "继续分析"
                    else -> "重新分析"
                }
                val primaryAction = when { saved -> onDone; result -> onSave; else -> onStart }
                val primaryEnabled = when { saved -> true; result -> canSave && !saving; busy -> false; else -> canAnalyze }
                val primaryLabel = when {
                    saved -> "返回档案列表"
                    saving -> "正在保存…"
                    phase is StyleAnalysisPhase.SaveFailed -> "重试保存"
                    result -> "保存档案"
                    analyzing -> "正在分析…"
                    distilling -> "正在蒸馏…"
                    finalizing -> "正在整理最终档案…"
                    finalizationPaused -> "继续最终整理"
                    finalizationFailed -> "重试最终整理"
                    paused -> "继续蒸馏"
                    phase is StyleAnalysisPhase.DistillationFailed && batchFailed -> "重试第 ${phase.currentBatch} 批"
                    phase is StyleAnalysisPhase.DistillationInvalidFormat && batchFailed -> "重试第 ${phase.currentBatch} 批"
                    phase is StyleAnalysisPhase.Failed || phase is StyleAnalysisPhase.InvalidFormat -> "重新分析"
                    distillation -> "开始蒸馏"
                    else -> "开始分析"
                }
                if (largeFontScale) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (showSecondaryAction) {
                            NewStyleSecondaryAction(
                                label = secondaryLabel, onClick = if (busy) onCancel else onReset,
                                enabled = !saving, palette = palette, stacked = true, modifier = Modifier.fillMaxWidth()
                            )
                        }
                        NewStylePrimaryAction(
                            label = primaryLabel, onClick = primaryAction, enabled = primaryEnabled,
                            showProgress = busy || saving, showIcon = !result && !saved,
                            palette = palette, stacked = true, modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (showSecondaryAction) {
                            NewStyleSecondaryAction(
                                label = secondaryLabel, onClick = if (busy) onCancel else onReset,
                                enabled = !saving, palette = palette, stacked = false, modifier = Modifier
                            )
                        }
                        NewStylePrimaryAction(
                            label = primaryLabel, onClick = primaryAction, enabled = primaryEnabled,
                            showProgress = busy || saving, showIcon = !result && !saved,
                            palette = palette, stacked = false, modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}
