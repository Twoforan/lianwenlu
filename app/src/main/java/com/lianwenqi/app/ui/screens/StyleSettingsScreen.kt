package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.theme.overlayColor
import com.lianwenqi.app.ui.theme.surfaceElevation
import androidx.compose.foundation.border
import com.lianwenqi.app.ui.theme.decorativeBorder
import com.lianwenqi.app.ui.theme.uiBorder
import com.lianwenqi.app.ui.theme.uiBorderStroke
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.ui.theme.appPalette
import com.lianwenqi.app.ui.components.CenteredDialogLayout
import com.lianwenqi.app.ui.components.dialogContentTouchShield
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lianwenqi.app.AppContainer
import com.lianwenqi.app.data.StyleProfileStyleStats
import com.lianwenqi.app.data.StyleSampleStyleStats
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.Provider
import com.lianwenqi.app.data.entity.StyleProfile
import com.lianwenqi.app.data.entity.StyleSampleRecord
import com.lianwenqi.app.data.style.StyleAnalysis
import com.lianwenqi.app.data.style.StyleAnalysisDraft
import com.lianwenqi.app.data.style.StyleAnalysisMode
import com.lianwenqi.app.data.style.StyleAnalysisOutcome
import com.lianwenqi.app.data.style.StyleEvidence
import com.lianwenqi.app.data.style.StyleExtractResult
import com.lianwenqi.app.data.style.StyleDistillationTask
import com.lianwenqi.app.data.style.StyleDistillationTaskManager
import com.lianwenqi.app.data.style.StyleDistillationTaskStage
import com.lianwenqi.app.data.style.StyleDistillationTaskState
import com.lianwenqi.app.data.style.StyleDistillationTaskStatus
import com.lianwenqi.app.data.style.StyleLibraryState
import com.lianwenqi.app.data.style.StyleProfileRow
import com.lianwenqi.app.data.style.StyleProfileSummaryReader
import com.lianwenqi.app.data.style.StyleSample
import com.lianwenqi.app.data.style.StyleSampleInput
import com.lianwenqi.app.data.style.StyleSampleStatus
import com.lianwenqi.app.data.style.StyleSaveResult
import com.lianwenqi.app.data.style.StyleTextExtractor
import com.lianwenqi.app.data.style.detectStyleSampleFormat
import com.lianwenqi.app.data.style.renumbered
import com.lianwenqi.app.data.style.toAnalysisInput
import com.lianwenqi.app.ui.appViewModel
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 文风分析的操作状态：区分未就绪 / 待发起 / 分析中 / 成功待保存 / 分析与保存失败 */
sealed interface StyleAnalysisPhase {
    /** 尚未发起，或样本变更后结果被清空 */
    object Idle : StyleAnalysisPhase
    object Analyzing : StyleAnalysisPhase
    /** 调用失败（网络 / 鉴权 / 超时 / 空响应等） */
    data class Failed(val message: String) : StyleAnalysisPhase
    /** 模型有输出但不符合结构化协议 */
    data class InvalidFormat(val message: String) : StyleAnalysisPhase
    /** 分析成功，等待用户命名并确认保存 */
    object ReadyToSave : StyleAnalysisPhase
    object Saving : StyleAnalysisPhase
    data class SaveFailed(val message: String) : StyleAnalysisPhase
    data class Saved(val name: String) : StyleAnalysisPhase
    data class Distilling(val currentBatch: Int, val totalBatches: Int) : StyleAnalysisPhase
    data object FinalizingDistillation : StyleAnalysisPhase
    data class DistillationPaused(val completedBatches: Int, val totalBatches: Int) : StyleAnalysisPhase
    data class DistillationFailed(val currentBatch: Int, val totalBatches: Int, val message: String) : StyleAnalysisPhase
    data class DistillationInvalidFormat(val currentBatch: Int, val totalBatches: Int, val message: String) : StyleAnalysisPhase
    data class DistillationFinalizeFailed(val message: String) : StyleAnalysisPhase
    data class DistillationFinalizeInvalidFormat(val message: String) : StyleAnalysisPhase
}

data class StyleDistillationProgress(
    val completedChars: Int = 0,
    val totalChars: Int = 0,
    val completedBatches: Int = 0,
    val totalBatches: Int = 0,
    val currentBatchChars: Int = 0
)

/**
 * 文风样本导入与文风分析：文件选择、逐个解析、状态与预览，以及把样本交给所选模型分析。
 *
 * 普通分析样本只保存在页面内存；蒸馏启动后由应用级任务保留私有检查点与临时样本，支持离页恢复。
 * 样本不进入书籍正文、记忆向量或备份；只有明确点击「保存档案」才写入文风档案数据层。
 * 解析临时文件在解析结束时删除，后台蒸馏临时样本在保存或放弃后清理。
 */
class StyleImportViewModel(
    container: AppContainer,
    private val distillationTasks: StyleDistillationTaskManager = container.styleDistillationTasks
) : ViewModel() {

    private val extractor = StyleTextExtractor(container.context)
    private val analysisService = container.styleAnalysisService
    private val profileSaver = container.styleProfileSaver
    private val configRepository = container.configRepository
    private val prefs = container.prefs

    val distillationTaskState: StateFlow<StyleDistillationTaskState> = distillationTasks.state
    val distillationTaskBusy: StateFlow<Boolean> = distillationTasks.busy

    private val _creationMode = MutableStateFlow<StyleAnalysisMode?>(null)
    val creationMode: StateFlow<StyleAnalysisMode?> = _creationMode.asStateFlow()

    private val _samples = MutableStateFlow<List<StyleSample>>(emptyList())
    val samples: StateFlow<List<StyleSample>> = _samples.asStateFlow()

    private val _processing = MutableStateFlow(false)
    val processing: StateFlow<Boolean> = _processing.asStateFlow()

    private val _currentFileName = MutableStateFlow<String?>(null)
    val currentFileName: StateFlow<String?> = _currentFileName.asStateFlow()

    /** 可选的文本生成模型（复用项目现有模型配置） */
    val models: StateFlow<List<AiModel>> = configRepository.observeModels()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val providers: StateFlow<List<Provider>> = configRepository.observeProviders()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _selectedModelId = MutableStateFlow(0L)
    val selectedModelId: StateFlow<Long> = _selectedModelId.asStateFlow()

    private val _analysisPhase = MutableStateFlow<StyleAnalysisPhase>(StyleAnalysisPhase.Idle)
    val analysisPhase: StateFlow<StyleAnalysisPhase> = _analysisPhase.asStateFlow()

    /** 已通过校验、等待保存的分析草稿；保存失败时保留，重试保存无需重新调用模型 */
    private val _analysisDraft = MutableStateFlow<StyleAnalysisDraft?>(null)
    val analysisDraft: StateFlow<StyleAnalysisDraft?> = _analysisDraft.asStateFlow()

    private val _profileName = MutableStateFlow("")
    val profileName: StateFlow<String> = _profileName.asStateFlow()

    val distillationProgress: StateFlow<StyleDistillationProgress> = distillationTasks.state
        .map { snapshot ->
            val task = snapshot.task
            if (task == null) StyleDistillationProgress() else StyleDistillationProgress(
                completedChars = task.completedChars, totalChars = task.totalChars,
                completedBatches = task.completedBatches, totalBatches = task.totalBatches,
                currentBatchChars = task.currentBatchChars
            )
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, StyleDistillationProgress())

    val distillationPreview: StateFlow<StyleAnalysis?> = distillationTasks.state
        .map { it.task?.finalAnalysis ?: it.task?.accumulated }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private var worker: Job? = null
    private var preparingImports = 0
    private var analysisJob: Job? = null
    private var attachedDistillationTaskId: String? = null

    /** 任务代次：取消 / 重新发起后，旧协程的结果不得覆盖新状态 */
    private var analysisGeneration = 0

    init {
        // 清理上次异常退出可能遗留的解析临时文件
        viewModelScope.launch(Dispatchers.IO) { extractor.cleanStaleTemp() }
        // Reload a durable background task into the same public VM streams used by the screen/tests.
        viewModelScope.launch {
            distillationTasks.state.collect { snapshot ->
                if (snapshot.loading) return@collect
                val task = snapshot.task
                if (task != null) {
                    if (attachedDistillationTaskId != task.id) {
                        attachedDistillationTaskId = task.id
                        _creationMode.value = StyleAnalysisMode.DISTILLATION
                        _samples.value = snapshot.samples.map { it.toUiSample(task.id) }
                        _selectedModelId.value = task.modelId
                        _profileName.value = task.profileName
                    } else if (task.status == StyleDistillationTaskStatus.SAVED) {
                        // Drop UI's in-memory raw bodies too; the manager has already deleted its source file.
                        _samples.value = emptyList()
                        _profileName.value = task.profileName
                    } else if (task.savedProfileId > 0L) {
                        _profileName.value = task.profileName
                    }
                    _analysisDraft.value = distillationTasks.draft(snapshot)
                    _analysisPhase.value = task.toStyleAnalysisPhase()
                } else if (attachedDistillationTaskId != null) {
                    attachedDistillationTaskId = null
                    _samples.value = emptyList()
                    _analysisDraft.value = null
                    _profileName.value = ""
                    _analysisPhase.value = StyleAnalysisPhase.Idle
                }
            }
        }
        // Default model is only a fallback for an empty task slot; never replace a restored task model.
        viewModelScope.launch {
            distillationTasks.awaitReady()
            if (distillationTasks.state.value.task != null) return@launch
            val active = prefs.activeModelId.first()
            val all = configRepository.getModels()
            if (distillationTasks.state.value.task == null) {
                _selectedModelId.value =
                    all.firstOrNull { it.id == active }?.id ?: all.firstOrNull()?.id ?: 0L
            }
        }
    }

    /** 追加选择的文件；选择器返回的顺序即处理顺序（列表内连续编号） */
    fun addUris(uris: List<Uri>) {
        if (uris.isEmpty() || hasUnsavedDistillationTask() || _analysisPhase.value == StyleAnalysisPhase.Saving ||
            _analysisPhase.value == StyleAnalysisPhase.Analyzing
        ) return
        // 包括文件名准备阶段在内都阻止启动，避免分析期间又追加旧选择器返回的样本。
        clearAnalysis()
        preparingImports++
        _processing.value = true
        viewModelScope.launch {
            try {
                val prepared = withContext(Dispatchers.IO) {
                    uris.map { uri ->
                        val name = extractor.displayName(uri)
                        StyleSample(
                            key = UUID.randomUUID().toString(),
                            uri = uri.toString(), fileName = name,
                            format = detectStyleSampleFormat(name, extractor.mimeType(uri)), order = 0
                        )
                    }
                }
                _samples.update { current -> (current + prepared).renumbered() }
                startWorker()
            } finally {
                preparingImports--
                _processing.value = preparingImports > 0 || worker?.isActive == true
            }
        }
    }

    /** 移除样本（失败 / 过短 / 不需要的都可在重新导入前移除） */
    fun remove(key: String) {
        if (_analysisPhase.value == StyleAnalysisPhase.Saving ||
            _analysisPhase.value == StyleAnalysisPhase.Analyzing || hasUnsavedDistillationTask()
        ) return
        clearAnalysis()
        _samples.update { list -> list.filterNot { it.key == key }.renumbered() }
    }

    /** 交给 F4 的输入边界：按处理顺序排列、仅包含可用样本 */
    fun analysisInput(): List<StyleSampleInput> = _samples.value.toAnalysisInput()

    // ---------------- 文风分析 ----------------

    fun selectCreationMode(mode: StyleAnalysisMode) {
        val task = distillationTasks.state.value.task
        if (task != null && task.status != StyleDistillationTaskStatus.SAVED) {
            _creationMode.value = StyleAnalysisMode.DISTILLATION
            return
        }
        if (_creationMode.value != null || _analysisPhase.value != StyleAnalysisPhase.Idle) return
        _creationMode.value = mode
    }

    fun returnToModeChooser() {
        if (_analysisPhase.value == StyleAnalysisPhase.Saving) return
        val task = distillationTasks.state.value.task
        if (task != null && task.status != StyleDistillationTaskStatus.SAVED) {
            // The durable job belongs to the application manager, not this screen. Back must not discard it.
            _creationMode.value = StyleAnalysisMode.DISTILLATION
            return
        }
        clearAnalysis()
        _creationMode.value = null
    }

    fun setModel(id: Long) {
        if (_analysisPhase.value == StyleAnalysisPhase.Analyzing ||
            _analysisPhase.value == StyleAnalysisPhase.Saving || hasUnsavedDistillationTask()
        ) return
        if (_selectedModelId.value != id && _creationMode.value == StyleAnalysisMode.DISTILLATION) {
            clearAnalysis()
        }
        _selectedModelId.value = id
    }

    fun updateProfileName(value: String) {
        val task = distillationTasks.state.value.task
        if (task != null && (task.savedProfileId > 0L || task.status == StyleDistillationTaskStatus.SAVING)) return
        _profileName.value = value
        task?.takeIf { it.status == StyleDistillationTaskStatus.READY_TO_SAVE }
            ?.let { distillationTasks.rename(it.id, value) }
    }

    /** 新建后台蒸馏任务，或继续当前应用级任务；失败时由任务管理器保留检查点。 */
    fun startDistillation() {
        val snapshot = distillationTasks.state.value
        if (snapshot.loading || distillationTasks.busy.value) return
        val existing = snapshot.task
        if (existing != null && existing.status != StyleDistillationTaskStatus.SAVED) {
            if (existing.status == StyleDistillationTaskStatus.PAUSED ||
                existing.status == StyleDistillationTaskStatus.FAILED
            ) {
                distillationTasks.resume(existing.id)
            }
            return
        }
        if (_creationMode.value != StyleAnalysisMode.DISTILLATION ||
            _analysisPhase.value == StyleAnalysisPhase.Analyzing ||
            _analysisPhase.value == StyleAnalysisPhase.Saving
        ) return
        if (_processing.value) {
            _analysisPhase.value = StyleAnalysisPhase.DistillationFailed(0, 0, "样本仍在解析中，请稍候再试")
            return
        }
        val input = analysisInput()
        if (input.isEmpty()) {
            _analysisPhase.value = StyleAnalysisPhase.DistillationFailed(0, 0, "没有可用的样本，请先导入并等待解析完成")
            return
        }
        val modelId = _selectedModelId.value
        if (modelId <= 0L) {
            _analysisPhase.value = StyleAnalysisPhase.DistillationFailed(0, 0, "请先选择用于蒸馏的文本生成模型")
            return
        }

        _analysisDraft.value = null
        distillationTasks.start(modelId, input)
    }

    fun pauseDistillationTask(taskId: String, generation: Long) {
        distillationTasks.pause(taskId, generation)
    }

    fun resumeDistillationTask(taskId: String) {
        distillationTasks.resume(taskId)
    }

    fun retrySmallBatches(taskId: String, generation: Long) {
        distillationTasks.resume(taskId, generation, smallBatches = true)
    }

    fun skipDistillationBatch(taskId: String, expectedGeneration: Long) {
        distillationTasks.skip(taskId, expectedGeneration)
    }

    fun saveDistillationSnapshot(
        taskId: String,
        name: String,
        updateExisting: Boolean,
        snapshot: StyleDistillationTask
    ) {
        distillationTasks.saveSnapshot(taskId, name, updateExisting, snapshot)
    }

    fun discardDistillationTask(taskId: String) {
        distillationTasks.discard(taskId)
    }

    fun retryDistillationRecovery() {
        distillationTasks.retryRecovery()
    }

    fun discardUnreadableDistillation() {
        distillationTasks.discardUnreadable()
    }

    fun renameDistillationTask(taskId: String, name: String) {
        distillationTasks.rename(taskId, name)
    }

    fun saveDistillationTask(taskId: String, name: String) {
        distillationTasks.save(taskId, name)
    }

    fun finishSavedDistillationTask(taskId: String, onDone: () -> Unit) {
        viewModelScope.launch {
            distillationTasks.discard(taskId).join()
            onDone()
        }
    }

    fun taskDraft(snapshot: StyleDistillationTaskState): StyleAnalysisDraft? =
        distillationTasks.draft(snapshot)

    private fun hasUnsavedDistillationTask(): Boolean =
        distillationTasks.state.value.task?.status?.let { it != StyleDistillationTaskStatus.SAVED } == true


    /** 发起分析：失败时保留样本；分析中重复点击不会重复发起请求 */
    fun startAnalysis(smallSample: Boolean = false) {
        val phase = _analysisPhase.value
        if (phase == StyleAnalysisPhase.Analyzing || phase == StyleAnalysisPhase.Saving ||
            hasUnsavedDistillationTask() || _creationMode.value == StyleAnalysisMode.DISTILLATION
        ) return
        if (_processing.value) {
            _analysisPhase.value = StyleAnalysisPhase.Failed("样本仍在解析中，请稍候再试")
            return
        }
        val input = analysisInput()
        if (input.isEmpty()) {
            _analysisPhase.value = StyleAnalysisPhase.Failed("没有可用的样本，请先导入并等待解析完成")
            return
        }
        val modelId = _selectedModelId.value
        if (modelId <= 0L) {
            _analysisPhase.value = StyleAnalysisPhase.Failed("请先选择用于分析的文本生成模型")
            return
        }

        val generation = ++analysisGeneration
        _analysisDraft.value = null
        _profileName.value = ""
        _analysisPhase.value = StyleAnalysisPhase.Analyzing
        analysisJob = viewModelScope.launch {
            try {
                when (val outcome = analysisService.analyze(modelId, input, smallSample)) {
                    is StyleAnalysisOutcome.Success -> {
                        if (generation != analysisGeneration) return@launch
                        _analysisDraft.value = outcome.draft
                        _profileName.value = defaultProfileName()
                        _analysisPhase.value = StyleAnalysisPhase.ReadyToSave
                    }
                    is StyleAnalysisOutcome.Failed -> {
                        if (generation != analysisGeneration) return@launch
                        _analysisPhase.value = StyleAnalysisPhase.Failed(outcome.message)
                    }
                    is StyleAnalysisOutcome.InvalidResult -> {
                        if (generation != analysisGeneration) return@launch
                        _analysisPhase.value = StyleAnalysisPhase.InvalidFormat(outcome.message)
                    }
                }
            } catch (e: CancellationException) {
                if (generation == analysisGeneration) {
                    _analysisPhase.value = StyleAnalysisPhase.Idle
                }
            } catch (e: Exception) {
                if (generation == analysisGeneration) {
                    _analysisPhase.value =
                        StyleAnalysisPhase.Failed("分析失败：${e.message ?: "未知错误"}")
                }
            } finally {
                if (generation == analysisGeneration) analysisJob = null
            }
        }
    }

    /** 取消分析中请求；已成功的草稿与样本保持不变 */
    fun cancelAnalysis() {
        val task = distillationTasks.state.value.task
        if (task != null && task.status != StyleDistillationTaskStatus.SAVED) {
            if (task.isActive) distillationTasks.pause(task.id, task.generation)
            return
        }
        analysisGeneration++
        analysisJob?.cancel()
        analysisJob = null
        if (_analysisPhase.value == StyleAnalysisPhase.Analyzing) {
            _analysisPhase.value = StyleAnalysisPhase.Idle
        }
    }

    /** 保存分析草稿：只调用已有 Repository 写入；重试保存不会重新调用模型 */
    fun saveProfile() {
        val task = distillationTasks.state.value.task
        if (task != null && task.status != StyleDistillationTaskStatus.SAVED) {
            distillationTasks.save(task.id, _profileName.value)
            return
        }
        val draft = _analysisDraft.value ?: return
        val phase = _analysisPhase.value
        if (phase != StyleAnalysisPhase.ReadyToSave && phase !is StyleAnalysisPhase.SaveFailed) return
        val name = _profileName.value.trim()
        if (name.isEmpty()) {
            _analysisPhase.value = StyleAnalysisPhase.SaveFailed("请填写文风档案名称")
            return
        }
        _analysisPhase.value = StyleAnalysisPhase.Saving
        viewModelScope.launch {
            when (val result = profileSaver.save(name, draft)) {
                is StyleSaveResult.Success -> {
                    _analysisPhase.value = StyleAnalysisPhase.Saved(result.profile.name)
                }
                StyleSaveResult.DuplicateName -> {
                    _analysisPhase.value =
                        StyleAnalysisPhase.SaveFailed("已存在同名文风档案，请修改名称后重试")
                }
                is StyleSaveResult.Failure -> {
                    _analysisPhase.value = StyleAnalysisPhase.SaveFailed(result.message)
                }
            }
        }
    }

    /** 清空分析结果（样本保留），用于「重新分析 / 继续分析」 */
    fun resetAnalysis() {
        if (_analysisPhase.value != StyleAnalysisPhase.Saving && !hasUnsavedDistillationTask()) clearAnalysis()
    }

    private fun clearAnalysis() {
        analysisGeneration++
        analysisJob?.cancel()
        analysisJob = null
        _analysisDraft.value = null
        _profileName.value = ""
        _analysisPhase.value = StyleAnalysisPhase.Idle
    }

    private fun defaultProfileName(): String {
        val base = _samples.value.firstOrNull()?.fileName?.substringBeforeLast('.')?.trim().orEmpty()
        return if (base.isBlank()) {
            "文风档案"
        } else {
            "${base.take((StyleProfile.MAX_NAME_LENGTH - 3).coerceAtLeast(1))}·文风"
        }
    }

    private fun startWorker() {
        if (worker?.isActive == true) return
        worker = viewModelScope.launch {
            _processing.value = true
            try {
                while (true) {
                    // 每轮重新读取，兼容处理过程中继续追加的样本
                    val next = _samples.value.firstOrNull { it.status == StyleSampleStatus.PENDING }
                        ?: break
                    markParsing(next.key)
                    _currentFileName.value = next.fileName
                    applyResult(next.key, extractor.extract(Uri.parse(next.uri), next.fileName))
                }
            } finally {
                _currentFileName.value = null
                _processing.value = preparingImports > 0
            }
        }
    }

    private fun markParsing(key: String) {
        _samples.update { list ->
            list.map { if (it.key == key) it.copy(status = StyleSampleStatus.PARSING, error = null) else it }
        }
    }

    private fun applyResult(key: String, result: StyleExtractResult) {
        _samples.update { list ->
            // 解析期间被移除的样本不再回写
            if (list.none { it.key == key }) return@update list
            list.map { sample ->
                if (sample.key != key) sample
                else when (result) {
                    is StyleExtractResult.Success -> sample.copy(
                        status = StyleSampleStatus.SUCCESS,
                        text = result.text,
                        charCount = result.text.length,
                        error = null
                    )
                    is StyleExtractResult.Failure -> sample.copy(
                        status = StyleSampleStatus.FAILED,
                        text = "",
                        charCount = 0,
                        error = result.message
                    )
                }
            }
        }
    }
}

/**
 * 文风库列表：数据来自 F1 的持久化档案；Room 数据变化（新建 / 编辑 / 删除）后自动刷新。
 * 读取失败时降级为错误状态，可手动重试。
 */
class StyleLibraryViewModel(container: AppContainer) : ViewModel() {

    private val styleRepository = container.styleRepository
    val distillationTaskState: StateFlow<StyleDistillationTaskState> = container.styleDistillationTasks.state
    private val libraryRetry = MutableStateFlow(0)
    private val _deleting = MutableStateFlow(false)
    val deleting: StateFlow<Boolean> = _deleting.asStateFlow()
    private val _deleteError = MutableStateFlow<String?>(null)
    val deleteError: StateFlow<String?> = _deleteError.asStateFlow()

    fun dismissDeleteError() { _deleteError.value = null }

    fun deleteProfiles(ids: Set<Long>) {
        if (_deleting.value || ids.isEmpty()) return
        _deleting.value = true
        viewModelScope.launch {
            try {
                styleRepository.deleteProfiles(ids)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _deleteError.value = "删除文风档案失败：${e.message ?: "未知错误"}"
            } finally {
                _deleting.value = false
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val library: StateFlow<StyleLibraryState> = libraryRetry
        .flatMapLatest {
            styleRepository.observeProfiles()
                .map { profiles ->
                    StyleLibraryState(
                        loading = false,
                        rows = profiles.map { profile ->
                            StyleProfileRow(profile, StyleProfileSummaryReader.read(profile))
                        }
                    )
                }
                // 放在内层：读取失败不终止外层重试流，点「重新读取」仍会重新查询数据库
                .catch { error ->
                    emit(
                        StyleLibraryState(
                            loading = false,
                            error = "读取文风档案失败：${error.message ?: "未知错误"}"
                        )
                    )
                }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, StyleLibraryState())

    /** 重新订阅档案列表（读取失败时由用户手动重试） */
    fun retry() {
        libraryRetry.value++
    }
}

/** 文风中心的三个一级页签 */
private enum class StyleTab(val label: String) {
    Profiles("档案"),
    Samples("样本"),
    Tags("标签")
}

data class StyleSettingsPalette(
    val page: Color,
    val card: Color,
    val tile: Color,
    val title: Color,
    val secondary: Color,
    val accent: Color,
    val border: Color,
    val selectedTab: Color
)

@Composable
fun rememberStyleSettingsPalette(): StyleSettingsPalette {
    val nightMode = MaterialTheme.colorScheme.background.luminance() < 0.45f
    return StyleSettingsPalette(
        page = settingsPageBackground(nightMode),
        card = appPalette(nightMode).surface,
        tile = appPalette(nightMode).accentSoft,
        title = appPalette(nightMode).text,
        secondary = appPalette(nightMode).muted,
        accent = appPalette(nightMode).accent,
        border = appPalette(nightMode).divider,
        selectedTab = appPalette(nightMode).accentSoft
    )
}

/** 样本导入与管理共用同一个档案选择弹窗 */
private enum class StyleProfileAction { Manage }

/**
 * 文风中心：档案 / 样本 / 标签三个页签。
 *
 * 仅聚合管理与导航入口；新建档案进入独立页面 [StyleNewProfileScreen]，
 * 档案详情、档案样式、样本样式、标签库与样本管理继续复用各自原有页面。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StyleSettingsScreen(
    onBack: () -> Unit,
    onCreateProfile: () -> Unit,
    onOpenProfile: (Long) -> Unit,
    onOpenProfileTags: (Long) -> Unit,
    onOpenSampleStyle: (Long) -> Unit,
    onOpenGlobalTags: () -> Unit,
    onOpenSamples: (Long) -> Unit
) {
    val palette = rememberStyleSettingsPalette()
    val libraryVm = appViewModel { StyleLibraryViewModel(it) }
    val stylesVm = appViewModel { StyleStylesViewModel(it) }
    val library by libraryVm.library.collectAsState()
    val deleting by libraryVm.deleting.collectAsState()
    val deleteError by libraryVm.deleteError.collectAsState()
    val distillationTaskState by libraryVm.distillationTaskState.collectAsState()
    val profiles by stylesVm.profiles.collectAsState()
    val samples by stylesVm.samples.collectAsState()
    val profileStats by stylesVm.profileStats.collectAsState()
    val sampleStats by stylesVm.sampleStats.collectAsState()
    val taggingModels by stylesVm.models.collectAsState()
    val taggingProviders by stylesVm.providers.collectAsState()
    val summaryTaggingModelId by stylesVm.summaryTaggingModelId.collectAsState()
    val activeModelId by stylesVm.activeModelId.collectAsState()
    val busy by stylesVm.busy.collectAsState()
    val message by stylesVm.message.collectAsState()

    var selectedTab by rememberSaveable { mutableStateOf(StyleTab.Profiles.ordinal) }
    var profileAction by remember { mutableStateOf<StyleProfileAction?>(null) }
    var showImport by remember { mutableStateOf(false) }
    var bindingSample by remember { mutableStateOf<StyleSampleRecord?>(null) }

    // 导入样本不再强制先选档案：直接选文件或粘贴，导入后默认未绑定
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) stylesVm.importFromUri(uri)
    }

    LaunchedEffect(profiles, samples) { stylesVm.refresh(profiles, samples) }

    // 选择文件导入成功后自动关闭导入弹窗（粘贴路径在点击时已关闭），失败时保留弹窗方便重试
    LaunchedEffect(message) {
        if (message?.startsWith("已导入样本") == true) showImport = false
    }

    Scaffold(
        containerColor = palette.page,
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Text(
                            "文风管理",
                            color = palette.title,
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "返回",
                                tint = palette.title
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = palette.page,
                        titleContentColor = palette.title,
                        navigationIconContentColor = palette.title
                    )
                )
                StyleManagementTabBar(
                    selectedTab = selectedTab,
                    palette = palette,
                    profileCount = library.rows.size,
                    sampleCount = samples.size,
                    onSelect = { selectedTab = it }
                )
            }
        }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .background(palette.page)
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (StyleTab.entries.getOrElse(selectedTab) { StyleTab.Profiles }) {
                StyleTab.Profiles -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    distillationTaskState.task
                        ?.takeIf { it.status != StyleDistillationTaskStatus.SAVED }
                        ?.let { task -> StyleDistillationTaskCard(task, onClick = onCreateProfile) }
                    StyleProfilesTab(
                        library = library,
                        palette = palette,
                        onCreate = onCreateProfile,
                        onRetry = libraryVm::retry,
                        onOpenProfile = onOpenProfile,
                        onOpenProfileTags = onOpenProfileTags,
                        deleting = deleting,
                        onDeleteProfiles = libraryVm::deleteProfiles
                    )
                }

                StyleTab.Samples -> StyleSamplesTab(
                    profiles = profiles,
                    samples = samples,
                    sampleStats = sampleStats,
                    palette = palette,
                    onImport = { showImport = true },
                    onManage = { profileAction = StyleProfileAction.Manage },
                    onOpenSampleStyle = onOpenSampleStyle,
                    onBindSample = { bindingSample = it }
                )

                StyleTab.Tags -> StyleTagsTab(
                    profiles = profiles,
                    profileStats = profileStats,
                    palette = palette,
                    taggingModels = taggingModels,
                    taggingProviders = taggingProviders,
                    summaryTaggingModelId = summaryTaggingModelId,
                    activeModelId = activeModelId,
                    onSelectSummaryTaggingModel = stylesVm::setSummaryTaggingModelId,
                    onOpenGlobalTags = onOpenGlobalTags,
                    onOpenProfileTags = onOpenProfileTags,
                    onOpenProfiles = { selectedTab = StyleTab.Profiles.ordinal }
                )
            }
        }
    }

    deleteError?.let {
        AlertDialog(
            onDismissRequest = libraryVm::dismissDeleteError,
            title = { Text("删除失败") },
            text = { Text(it) },
            confirmButton = {
                TextButton(onClick = libraryVm::dismissDeleteError) { Text("知道了") }
            }
        )
    }

    if (showImport) {
        ImportSampleDialog(
            busy = busy,
            onPickFile = { picker.launch(arrayOf("*/*")) },
            onPaste = { name, text -> stylesVm.importText(name, text) },
            onDismiss = { showImport = false }
        )
    }

    message?.let {
        AlertDialog(
            onDismissRequest = stylesVm::dismissMessage,
            title = { Text("操作提示") },
            text = { Text(it) },
            confirmButton = { TextButton(onClick = stylesVm::dismissMessage) { Text("知道了") } }
        )
    }

    profileAction?.let { action ->
        StyleProfileActionDialog(
            title = "管理档案样本",
            subtitle = "进入所选档案的样本管理：导入、绑定 / 解绑、标签分析与片段预览。",
            profiles = profiles,
            onPick = { profileId ->
                profileAction = null
                onOpenSamples(profileId)
            },
            onDismiss = { profileAction = null }
        )
    }

    bindingSample?.let { sample ->
        StyleBindProfileDialog(
            profiles = profiles,
            currentProfileId = sample.styleProfileId,
            onPick = { profileId ->
                bindingSample = null
                stylesVm.bindSample(sample.id, profileId)
            },
            onDismiss = { bindingSample = null }
        )
    }
}

@Composable
internal fun StyleManagementTabBar(
    selectedTab: Int,
    palette: StyleSettingsPalette,
    profileCount: Int,
    sampleCount: Int,
    onSelect: (Int) -> Unit
) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 18.dp, end = 18.dp, top = 2.dp, bottom = 8.dp)
            .shadow(surfaceElevation(2.dp), shape)
            .clip(shape)
            .background(palette.card)
            .uiBorder(1.dp, palette.border, shape)
            .selectableGroup()
            .padding(horizontal = 5.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StyleTab.entries.forEachIndexed { index, tab ->
            val isSelected = selectedTab == index
            val count = when (tab) {
                StyleTab.Profiles -> profileCount
                StyleTab.Samples -> sampleCount
                StyleTab.Tags -> null
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 38.dp)
                    .clip(shape)
                    .background(if (isSelected) palette.selectedTab else Color.Transparent)
                    .selectable(
                        selected = isSelected,
                        role = Role.Tab,
                        onClick = { onSelect(index) }
                    )
                    .padding(horizontal = 5.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = tab.label,
                        color = if (isSelected) palette.accent else palette.secondary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                    )
                    if (count != null) {
                        Text(
                            text = count.toString(),
                            color = if (isSelected) palette.accent else palette.secondary,
                            fontSize = 10.sp,
                            lineHeight = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

/** 新建文风档案：只承载样本导入与文风分析，保存成功后返回档案列表 */
@Composable
fun StyleNewProfileScreen(onBack: () -> Unit, onDone: () -> Unit) {
    val vm = appViewModel { StyleImportViewModel(it) }
    val samples by vm.samples.collectAsState()
    val processing by vm.processing.collectAsState()
    val currentName by vm.currentFileName.collectAsState()
    val models by vm.models.collectAsState()
    val providers by vm.providers.collectAsState()
    val selectedModelId by vm.selectedModelId.collectAsState()
    val phase by vm.analysisPhase.collectAsState()
    val draft by vm.analysisDraft.collectAsState()
    val profileName by vm.profileName.collectAsState()
    val creationMode by vm.creationMode.collectAsState()
    val taskState by vm.distillationTaskState.collectAsState()
    val taskBusy by vm.distillationTaskBusy.collectAsState()
    val distillationProgress by vm.distillationProgress.collectAsState()
    val distillationPreview by vm.distillationPreview.collectAsState()

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> vm.addUris(uris) }
    var previewKey by remember { mutableStateOf<String?>(null) }
    var showDetail by remember { mutableStateOf(false) }
    var confirmDiscardTask by remember { mutableStateOf(false) }
    val task = taskState.task
    val existingTask = task?.takeIf {
        it.status != StyleDistillationTaskStatus.SAVED || creationMode == StyleAnalysisMode.DISTILLATION
    }
    val screenMode = if (existingTask != null) StyleAnalysisMode.DISTILLATION else creationMode
    val uiSamples = if (existingTask != null && taskState.samples.isNotEmpty()) {
        taskState.samples.map { it.toUiSample(existingTask.id) }
    } else samples
    val uiPhase = existingTask?.toStyleAnalysisPhase() ?: phase
    val uiDraft = existingTask?.let { vm.taskDraft(taskState) } ?: draft
    val uiProfileName = profileName
    val previewSample = uiSamples.firstOrNull { it.key == previewKey }

    if (taskState.loading) {
        StyleTaskLoadingScreen(onBack = onBack)
        return
    }

    if (taskState.recoveryFailed) {
        StyleTaskRecoveryScreen(
            error = taskState.error ?: "无法读取上次蒸馏任务，请重试。",
            busy = taskBusy, onBack = onBack,
            onRetry = vm::retryDistillationRecovery,
            onDiscard = vm::discardUnreadableDistillation
        )
        return
    }

    if (screenMode == null) {
        StyleCreationModePage(onBack = onBack, onSelect = vm::selectCreationMode)
        return
    }

    BackHandler(enabled = existingTask == null) { vm.returnToModeChooser() }
    val leaveOrReturn = if (existingTask != null) onBack else vm::returnToModeChooser
    StyleNewProfilePage(
        samples = uiSamples, processing = if (existingTask != null) false else processing,
        currentName = currentName, models = models, providers = providers,
        selectedModelId = existingTask?.modelId ?: selectedModelId,
        phase = uiPhase, draft = uiDraft, profileName = uiProfileName,
        onBack = leaveOrReturn,
        onImport = { picker.launch(arrayOf("*/*")) },
        onPreview = { previewKey = it }, onRemove = vm::remove,
        onSelectModel = vm::setModel, onStartAnalysis = { vm.startAnalysis() },
        onAnalyzeSmallSample = { vm.startAnalysis(smallSample = true) },
        onRetrySmallBatches = vm::retrySmallBatches,
        onCancelAnalysis = vm::cancelAnalysis, onResetAnalysis = vm::resetAnalysis,
        onProfileNameChange = vm::updateProfileName,
        onSaveProfile = vm::saveProfile,
        onShowDetail = { showDetail = true }, onBackToList = onDone,
        mode = screenMode,
        distillationProgress = if (existingTask != null) StyleDistillationProgress(
            completedChars = existingTask.completedChars, totalChars = existingTask.totalChars,
            completedBatches = existingTask.completedBatches, totalBatches = existingTask.totalBatches,
            currentBatchChars = existingTask.currentBatchChars
        ) else distillationProgress,
        distillationPreview = if (existingTask != null) existingTask.finalAnalysis ?: existingTask.accumulated
            else distillationPreview,
        onStartDistillation = vm::startDistillation,
        backgroundTask = existingTask,
        taskCommandBusy = taskBusy,
        taskCommandError = taskState.error,
        onPauseTask = { taskId, generation -> vm.pauseDistillationTask(taskId, generation) },
        onResumeTask = vm::resumeDistillationTask,
        onDiscardTask = { _ -> confirmDiscardTask = true },
        onSaveTask = vm::saveDistillationTask,
        onSaveSnapshotTask = vm::saveDistillationSnapshot,
        onSkipTask = vm::skipDistillationBatch,
        onLeaveBackgroundTask = onBack,
        onTaskSavedDone = { taskId -> vm.finishSavedDistillationTask(taskId, onDone) }
    )
    if (confirmDiscardTask && existingTask != null) {
        AlertDialog(
            onDismissRequest = { confirmDiscardTask = false },
            title = { Text("放弃当前蒸馏？") },
            text = { Text("已完成的批次和累计结果将被删除；样本不会写入文风档案。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDiscardTask = false
                    vm.discardDistillationTask(existingTask.id)
                }) { Text("放弃任务") }
            },
            dismissButton = { TextButton(onClick = { confirmDiscardTask = false }) { Text("继续保留") } }
        )
    }
    previewSample?.let { sample ->
        StylePreviewDialog(sample = sample, onDismiss = { previewKey = null })
    }
    if (showDetail) {
        (uiDraft?.analysis ?: distillationPreview)?.let { analysis ->
            StyleAnalysisDetailDialog(analysis = analysis, onDismiss = { showDetail = false })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StyleTaskLoadingScreen(onBack: () -> Unit) {
    val palette = rememberStyleSettingsPalette()
    Scaffold(
        containerColor = palette.page,
        topBar = {
            TopAppBar(
                title = { Text("文风蒸馏", color = palette.title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = palette.title)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = palette.page)
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            Text("正在恢复后台蒸馏任务…", color = palette.secondary)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StyleTaskRecoveryScreen(
    error: String, busy: Boolean, onBack: () -> Unit,
    onRetry: () -> Unit, onDiscard: () -> Unit
) {
    var confirmDiscard by remember { mutableStateOf(false) }
    val palette = rememberStyleSettingsPalette()
    Scaffold(
        containerColor = palette.page,
        topBar = {
            TopAppBar(
                title = { Text("恢复文风蒸馏", color = palette.title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = palette.title)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = palette.page)
            )
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(error, color = MaterialTheme.colorScheme.error)
            Text("原任务仍被保留。可重新读取，或确认放弃后重新导入样本。", color = palette.secondary)
            Button(onClick = onRetry, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text(if (busy) "正在处理…" else "重新读取任务")
            }
            OutlinedButton(onClick = { confirmDiscard = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text("放弃无法读取的任务")
            }
        }
    }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("放弃无法读取的任务？") },
            text = { Text("将删除这次蒸馏的临时样本和检查点，之后需要重新导入；已保存的文风档案不受影响。") },
            confirmButton = {
                TextButton(onClick = { confirmDiscard = false; onDiscard() }, enabled = !busy) { Text("确认放弃") }
            },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("继续保留") } }
        )
    }
}

private fun StyleDistillationTask.toStyleAnalysisPhase(): StyleAnalysisPhase = when (status) {
    StyleDistillationTaskStatus.QUEUED, StyleDistillationTaskStatus.RUNNING ->
        if (stage == StyleDistillationTaskStage.FINALIZING) StyleAnalysisPhase.FinalizingDistillation
        else StyleAnalysisPhase.Distilling((completedBatches + 1).coerceAtMost(totalBatches), totalBatches)
    StyleDistillationTaskStatus.PAUSED ->
        StyleAnalysisPhase.DistillationPaused(completedBatches, totalBatches)
    StyleDistillationTaskStatus.FAILED -> when {
        stage == StyleDistillationTaskStage.FINALIZING || completedBatches >= totalBatches ->
            if (invalidFormat) StyleAnalysisPhase.DistillationFinalizeInvalidFormat(error.orEmpty())
            else StyleAnalysisPhase.DistillationFinalizeFailed(error.orEmpty())
        invalidFormat -> StyleAnalysisPhase.DistillationInvalidFormat(completedBatches + 1, totalBatches, error.orEmpty())
        else -> StyleAnalysisPhase.DistillationFailed(completedBatches + 1, totalBatches, error.orEmpty())
    }
    StyleDistillationTaskStatus.READY_TO_SAVE -> error?.let { StyleAnalysisPhase.SaveFailed(it) }
        ?: StyleAnalysisPhase.ReadyToSave
    StyleDistillationTaskStatus.SAVING -> StyleAnalysisPhase.Saving
    StyleDistillationTaskStatus.SAVED -> StyleAnalysisPhase.Saved(profileName)
}

private fun StyleSampleInput.toUiSample(taskId: String): StyleSample = StyleSample(
    key = "$taskId-$order", uri = "task://$taskId/$order", fileName = fileName, format = format,
    order = order, status = StyleSampleStatus.SUCCESS, text = text, charCount = charCount
)


/** 档案页签：创建、排序与长按多选管理。 */
@Composable
internal fun StyleProfilesTab(
    library: StyleLibraryState,
    palette: StyleSettingsPalette,
    onCreate: () -> Unit,
    onRetry: () -> Unit,
    onOpenProfile: (Long) -> Unit,
    onOpenProfileTags: (Long) -> Unit,
    deleting: Boolean = false,
    onDeleteProfiles: (Set<Long>) -> Unit = {}
) {
    var sortMode by rememberSaveable { mutableStateOf("TIME") }
    var sortAsc by rememberSaveable { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(emptySet<Long>()) }
    var pendingDelete by remember { mutableStateOf<Set<Long>?>(null) }
    val liveIds = library.rows.map { it.profile.id }.toSet()
    val selected = selectedIds.intersect(liveIds)
    val rows = remember(library.rows, sortMode, sortAsc) {
        val comparator = if (sortMode == "NAME") {
            compareBy<StyleProfileRow> { it.profile.name.lowercase(java.util.Locale.ROOT) }
                .thenBy { it.profile.id }
        } else {
            compareBy<StyleProfileRow> { it.profile.updatedAt }.thenBy { it.profile.id }
        }
        library.rows.sortedWith(if (sortAsc) comparator else comparator.reversed())
    }
    fun exitSelection() {
        selecting = false
        selectedIds = emptySet()
        pendingDelete = null
    }
    fun toggle(id: Long) {
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }
    BackHandler(enabled = selecting && !deleting) { exitSelection() }
    LaunchedEffect(liveIds) {
        val remaining = selectedIds.intersect(liveIds)
        if (selecting && selectedIds.isNotEmpty() && remaining.isEmpty()) exitSelection()
        else selectedIds = remaining
        if (!library.loading && library.error == null && liveIds.isEmpty()) exitSelection()
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 36.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selecting) {
                Text(
                    "已选 ${selected.size} 个档案",
                    color = palette.secondary,
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f).testTag("style-profile-selection-count")
                )
                TextButton(onClick = { exitSelection() }, enabled = !deleting) { Text("取消") }
                IconButton(
                    onClick = { pendingDelete = selected.toSet() },
                    enabled = selected.isNotEmpty() && !deleting,
                    modifier = Modifier.testTag("style-profile-delete")
                ) {
                    if (deleting) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    else Icon(
                        Icons.Filled.DeleteOutline,
                        contentDescription = "删除选中文风档案",
                        tint = if (selected.isEmpty()) palette.secondary.copy(alpha = 0.4f)
                            else MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp)
                    )
                }
            } else {
                StyleCountBadge(count = library.rows.size, label = "个档案", palette = palette)
                Spacer(Modifier.weight(1f))
                StyleProfileSortMenu(
                    sortMode = sortMode,
                    sortAsc = sortAsc,
                    expanded = showSortMenu,
                    palette = palette,
                    onExpand = { showSortMenu = true },
                    onDismiss = { showSortMenu = false },
                    onSort = { mode, asc -> sortMode = mode; sortAsc = asc; showSortMenu = false }
                )
            }
        }

        if (!selecting) StyleCreateProfileCard(palette = palette, onClick = onCreate)

        when {
            library.loading -> StyleLoadingRow("正在读取文风档案…")
            library.error != null -> {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = palette.card,
                    shadowElevation = surfaceElevation(1.dp)
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            library.error.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = onRetry) { Text("重新读取") }
                    }
                }
            }
            library.rows.isEmpty() -> StyleLibraryEmptyState(palette = palette)
            else -> rows.forEach { row ->
                androidx.compose.runtime.key(row.profile.id) {
                    StyleProfileCard(
                        row = row,
                        palette = palette,
                        selecting = selecting,
                        selected = row.profile.id in selected,
                        enabled = !deleting,
                        onClick = {
                            if (selecting) toggle(row.profile.id) else onOpenProfile(row.profile.id)
                        },
                        onLongClick = {
                            if (!selecting) {
                                selecting = true
                                selectedIds = setOf(row.profile.id)
                                showSortMenu = false
                            }
                        },
                        onOpenStyle = { onOpenProfileTags(row.profile.id) }
                    )
                }
            }
        }
    }
    pendingDelete?.let { ids ->
        com.lianwenqi.app.ui.components.DeleteConfirmDialog(
            type = "文风档案",
            name = "选中的 ${ids.size} 个文风档案",
            note = "专属标签将一并删除，书籍和样本将解除绑定。书籍内容与样本原文保留。",
            onDismiss = { pendingDelete = null },
            onConfirm = {
                pendingDelete = null
                onDeleteProfiles(ids)
            },
            confirmEnabled = !deleting
        )
    }
}

/** 尺寸、描边、菜单行和分隔线沿用书架排序菜单。 */
@Composable
private fun StyleProfileSortMenu(
    sortMode: String,
    sortAsc: Boolean,
    expanded: Boolean,
    palette: StyleSettingsPalette,
    onExpand: () -> Unit,
    onDismiss: () -> Unit,
    onSort: (String, Boolean) -> Unit
) {
    val iconRes = when {
        sortMode == "TIME" && sortAsc -> com.lianwenqi.app.R.drawable.ic_sort_time_asc
        sortMode == "TIME" -> com.lianwenqi.app.R.drawable.ic_sort_time_desc
        sortAsc -> com.lianwenqi.app.R.drawable.ic_sort_name_asc
        else -> com.lianwenqi.app.R.drawable.ic_sort_name_desc
    }
    Box {
        Surface(
            modifier = Modifier.size(31.dp).testTag("style-profile-sort"),
            shape = RoundedCornerShape(10.dp),
            color = palette.card,
            border = uiBorderStroke(1.dp, palette.border)
        ) {
            Box(
                Modifier.fillMaxSize().clickable(role = Role.Button, onClick = onExpand),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    androidx.compose.ui.res.painterResource(iconRes),
                    contentDescription = "排序方式",
                    tint = palette.secondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismiss,
            modifier = Modifier.width(131.dp).testTag("style-profile-sort-menu"),
            offset = androidx.compose.ui.unit.DpOffset(0.dp, 8.dp),
            shape = RoundedCornerShape(10.dp),
            border = uiBorderStroke(1.dp, palette.border),
            containerColor = overlayColor(palette.card),
            tonalElevation = 0.dp,
            shadowElevation = surfaceElevation(8.dp)
        ) {
            listOf("按时间", "按名称", "正序", "倒序").forEachIndexed { index, label ->
                if (index > 0) HorizontalDivider(color = palette.border, thickness = 1.dp)
                Box(
                    modifier = Modifier.fillMaxWidth().height(34.dp)
                        .clickable {
                            when (index) {
                                0 -> onSort("TIME", sortAsc)
                                1 -> onSort("NAME", sortAsc)
                                2 -> onSort(sortMode, true)
                                else -> onSort(sortMode, false)
                            }
                        }
                        .padding(horizontal = 15.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(label, color = palette.title, fontSize = 12.sp, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun StyleCountBadge(count: Int, label: String, palette: StyleSettingsPalette) {
    Surface(
        shape = RoundedCornerShape(50),
        color = palette.tile
    ) {
        Text(
            "$count $label",
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            color = palette.accent,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun StyleCreateProfileCard(palette: StyleSettingsPalette, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(surfaceElevation(2.dp), shape)
            .clip(shape)
            .background(palette.card)
            .uiBorder(1.dp, palette.border, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(palette.tile),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.Add,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                "新建文风档案",
                color = palette.title,
                fontSize = 14.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                "导入文本样本，分析并保存专属风格",
                color = palette.secondary,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = "新建文风档案",
            tint = palette.accent,
            modifier = Modifier.size(22.dp)
        )
    }
}

/** 标签页签：沿用档案页的卡片层级，分别呈现全局入口与档案使用情况。 */
@Composable
private fun StyleTagsTab(
    profiles: List<StyleProfile>,
    profileStats: Map<Long, StyleProfileStyleStats>,
    palette: StyleSettingsPalette,
    taggingModels: List<AiModel>,
    taggingProviders: List<Provider>,
    summaryTaggingModelId: Long,
    activeModelId: Long,
    onSelectSummaryTaggingModel: (Long) -> Unit,
    onOpenGlobalTags: () -> Unit,
    onOpenProfileTags: (Long) -> Unit,
    onOpenProfiles: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            "标签库",
            color = palette.title,
            fontSize = 18.sp,
            lineHeight = 25.sp,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            "管理写作特征，查看标签在样本中的使用情况。",
            color = palette.secondary,
            fontSize = 12.sp,
            lineHeight = 17.sp
        )
    }

    SummaryTaggingModelCard(
        models = taggingModels,
        providers = taggingProviders,
        selectedModelId = summaryTaggingModelId,
        activeModelId = activeModelId,
        palette = palette,
        onSelectModel = onSelectSummaryTaggingModel
    )

    StyleGlobalTagsCard(palette = palette, onClick = onOpenGlobalTags)

    Column(
        modifier = Modifier.padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "档案标签与样式",
                modifier = Modifier.weight(1f),
                color = palette.title,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.SemiBold
            )
            StyleCountBadge(count = profiles.size, label = "个档案", palette = palette)
        }
        Text(
            "按档案查看专属标签与样本标记。",
            color = palette.secondary,
            fontSize = 12.sp,
            lineHeight = 17.sp
        )
    }

    if (profiles.isEmpty()) {
        StyleTagsEmptyState(palette = palette, onOpenProfiles = onOpenProfiles)
    } else {
        profiles.forEach { profile ->
            StyleTagsProfileCard(
                profile = profile,
                stats = profileStats[profile.id],
                palette = palette,
                onClick = { onOpenProfileTags(profile.id) }
            )
        }
    }
}

@Composable
private fun StyleTagsCard(
    palette: StyleSettingsPalette,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    val modifier = Modifier
        .fillMaxWidth()
        .shadow(surfaceElevation(2.dp), shape)
        .clip(shape)
        .uiBorder(1.dp, palette.border, shape)
    Surface(
        modifier = if (onClick == null) modifier else modifier.clickable(role = Role.Button, onClick = onClick),
        shape = shape,
        color = palette.card,
        content = content
    )
}

@Composable
private fun StyleGlobalTagsCard(palette: StyleSettingsPalette, onClick: () -> Unit) {
    StyleTagsCard(palette = palette, onClick = onClick) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StyleTagsIcon(isGlobal = true, palette = palette)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        "全局标签库",
                        color = palette.title,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "所有档案共用的写作特征标签",
                        color = palette.secondary,
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                }
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(22.dp)
                )
            }
            HorizontalDivider(color = palette.border)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "由你维护 · AI 仅读取使用",
                    modifier = Modifier.weight(1f),
                    color = palette.secondary,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "管理标签",
                    color = palette.accent,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun StyleTagsIcon(isGlobal: Boolean, palette: StyleSettingsPalette) {
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(palette.tile),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            if (isGlobal) Icons.AutoMirrored.Filled.Label else Icons.AutoMirrored.Filled.MenuBook,
            contentDescription = null,
            tint = palette.accent,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun StyleTagsProfileCard(
    profile: StyleProfile,
    stats: StyleProfileStyleStats?,
    palette: StyleSettingsPalette,
    onClick: () -> Unit
) {
    StyleTagsCard(palette = palette, onClick = onClick) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StyleTagsIcon(isGlobal = false, palette = palette)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        profile.name,
                        color = palette.title,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "查看专属标签与样式",
                        color = palette.secondary,
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                }
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = palette.secondary,
                    modifier = Modifier.size(22.dp)
                )
            }
            HorizontalDivider(color = palette.border)
            if (stats == null) {
                Text(
                    "统计读取中…",
                    color = palette.secondary,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StyleTagsStatistic(stats.tagCount, "专属标签", palette, Modifier.weight(1f))
                    StyleTagsStatistic(stats.sampleCount, "文风样本", palette, Modifier.weight(1f))
                    StyleTagsStatistic(stats.markedChunkCount, "已标记片段", palette, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun StyleTagsStatistic(value: Int, label: String, palette: StyleSettingsPalette, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            value.toString(),
            color = palette.accent,
            fontSize = 17.sp,
            lineHeight = 23.sp,
            fontWeight = FontWeight.SemiBold
        )
        Text(label, color = palette.secondary, fontSize = 11.sp, lineHeight = 16.sp)
    }
}

@Composable
private fun StyleTagsEmptyState(palette: StyleSettingsPalette, onOpenProfiles: () -> Unit) {
    StyleTagsCard(palette = palette) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StyleTagsIcon(isGlobal = false, palette = palette)
            Text(
                "还没有档案标签",
                color = palette.title,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                "新建文风档案后，可在这里查看专属标签与样本标记。",
                color = palette.secondary,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                textAlign = TextAlign.Center
            )
            TextButton(onClick = onOpenProfiles) {
                Text("前往档案", color = palette.accent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.width(4.dp))
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun StyleLoadingRow(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        Spacer(Modifier.width(8.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** 单个档案条目：普通点击查看，长按进入多选；多选时隐藏导航入口。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StyleProfileCard(
    row: StyleProfileRow,
    palette: StyleSettingsPalette,
    selecting: Boolean,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onOpenStyle: () -> Unit
) {
    val summary = row.summary
    val profile = row.profile
    val shape = RoundedCornerShape(12.dp)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("style-profile-${profile.id}")
            .shadow(surfaceElevation(2.dp), shape)
            .clip(shape)
            .border(1.dp, if (selected) palette.accent else palette.border.decorativeBorder(), shape)
            .combinedClickable(
                enabled = enabled,
                role = if (selecting) Role.Checkbox else Role.Button,
                onClick = onClick,
                onLongClickLabel = "多选文风档案",
                onLongClick = onLongClick
            ),
        shape = shape,
        color = if (selected) palette.selectedTab else palette.card
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (selecting) {
                    Checkbox(
                        checked = selected,
                        onCheckedChange = null,
                        enabled = enabled,
                        modifier = Modifier.size(40.dp)
                    )
                } else {
                    Box(
                        modifier = Modifier.size(40.dp)
                            .clip(RoundedCornerShape(10.dp)).background(palette.tile),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.MenuBook,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
                Spacer(Modifier.width(11.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        profile.name,
                        color = palette.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val meta = listOfNotNull(
                        summary.sourceLabel,
                        summary.modelName.takeIf { it.isNotBlank() }
                    ).joinToString(" · ")
                    Text(
                        meta.ifBlank { "文风档案" },
                        color = palette.secondary,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!selecting) Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "查看档案详情",
                    tint = palette.secondary
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                summary.overview ?: "暂无概述",
                style = MaterialTheme.typography.bodySmall,
                color = if (summary.overview == null) palette.secondary else palette.title,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            if (!summary.recognizable) {
                Spacer(Modifier.height(7.dp))
                Text(
                    "分析结果无法识别，仅可查看原始数据",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = palette.border)
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "更新于 ${formatStyleTimestamp(profile.updatedAt)}",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!selecting) TextButton(
                    onClick = onOpenStyle,
                    modifier = Modifier.testTag("style-profile-tags-${profile.id}"),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = 8.dp, vertical = 0.dp
                    )
                ) {
                    Text(
                        "查看标签库",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.accent
                    )
                }
            }
        }
    }
}

/** 文风库空状态：提示用户通过页面上方入口创建档案 */
@Composable
private fun StyleLibraryEmptyState(palette: StyleSettingsPalette) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = palette.card,
        shadowElevation = surfaceElevation(1.dp)
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.tile),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.MenuBook,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "还没有文风档案",
                color = palette.title,
                style = MaterialTheme.typography.titleSmall
            )
            Spacer(Modifier.height(5.dp))
            Text(
                "导入一段你喜欢的文本，分析后保存为可复用的写作风格。",
                color = palette.secondary,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center
            )
        }
    }
}

/** 文风样本空状态：可直接打开系统文件选择器导入样本 */
/** 完整分析结果：沿用文风中心卡片与统一居中弹窗规范。 */
@Composable
internal fun StyleAnalysisDetailDialog(analysis: StyleAnalysis, onDismiss: () -> Unit) {
    val palette = rememberStyleSettingsPalette()
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        CenteredDialogLayout(onDismissRequest = onDismiss, modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp)) {
            Surface(
                modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().heightIn(max = minOf(720.dp, maxHeight))
                    .testTag("style-analysis-detail-dialog").dialogContentTouchShield(),
                shape = RoundedCornerShape(18.dp), color = overlayColor(palette.card), contentColor = palette.title,
                border = uiBorderStroke(1.dp, palette.border), shadowElevation = surfaceElevation(16.dp)
            ) {
                Column {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 14.dp, bottom = 14.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.MenuBook, contentDescription = null,
                            modifier = Modifier.clip(RoundedCornerShape(11.dp)).background(palette.tile)
                                .padding(9.dp).size(21.dp),
                            tint = palette.accent
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("文风分析结果", color = palette.title, fontSize = 17.sp, lineHeight = 24.sp,
                                fontWeight = FontWeight.SemiBold)
                            Text("整体风格、写作特征与证据", color = palette.secondary, fontSize = 11.sp, lineHeight = 17.sp)
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Filled.Close, "关闭文风分析结果", Modifier.size(18.dp), tint = palette.secondary)
                        }
                    }
                    HorizontalDivider(color = palette.border)
                    Column(
                        Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(11.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp), color = palette.tile,
                            border = uiBorderStroke(1.dp, palette.border)
                        ) {
                            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Text("整体风格", color = palette.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Text(analysis.overview, color = palette.title, fontSize = 13.sp, lineHeight = 21.sp)
                            }
                        }
                        analysisSections(analysis).forEach { section ->
                            Surface(
                                shape = RoundedCornerShape(12.dp), color = palette.page,
                                border = uiBorderStroke(1.dp, palette.border)
                            ) {
                                Column(
                                    Modifier.fillMaxWidth().padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(section.label, color = palette.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    section.items.forEach { item ->
                                        Text("•  $item", color = palette.title, fontSize = 12.sp, lineHeight = 19.sp)
                                    }
                                }
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp), color = palette.page,
                            border = uiBorderStroke(1.dp, palette.border)
                        ) {
                            Column(
                                Modifier.fillMaxWidth().padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Text("证据与可信度", color = palette.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                analysis.evidenceAndConfidence.forEach { evidence ->
                                    Text(
                                        "${analysisDimensionLabel(evidence.dimension)} · " +
                                            "${analysisEvidenceConfidenceLabel(evidence)}\n${evidence.evidence}",
                                        color = palette.title, fontSize = 11.sp, lineHeight = 18.sp
                                    )
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = palette.border)
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
                            .heightIn(min = 46.dp),
                        shape = RoundedCornerShape(11.dp),
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                            containerColor = palette.accent,
                            contentColor = appColors.onAccent
                        )
                    ) { Text("关闭", fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
    }
}

internal data class AnalysisSection(val label: String, val items: List<String>)

internal fun analysisSections(analysis: StyleAnalysis): List<AnalysisSection> = listOf(
    AnalysisSection("叙述方式", analysis.narration),
    AnalysisSection("句式与节奏", analysis.sentenceRhythm),
    AnalysisSection("词汇与表达", analysis.diction),
    AnalysisSection("描写方法", analysis.description),
    AnalysisSection("段落组织", analysis.paragraphStructure),
    AnalysisSection("对话特征", analysis.dialogue),
    AnalysisSection("情绪表达", analysis.emotion),
    AnalysisSection("场景与叙事衔接", analysis.transition),
    AnalysisSection("可执行的仿写指导", analysis.writingGuidelines),
    AnalysisSection("应避免的写法", analysis.avoidances)
)

internal fun analysisDimensionLabel(dimension: String): String = when (dimension) {
    "narration" -> "叙述方式"
    "sentenceRhythm" -> "句式与节奏"
    "diction" -> "词汇与表达"
    "description" -> "描写方法"
    "paragraphStructure" -> "段落组织"
    "dialogue" -> "对话特征"
    "emotion" -> "情绪表达"
    "transition" -> "场景与叙事衔接"
    else -> dimension
}

internal fun analysisConfidenceLabel(confidence: String): String = when (confidence) {
    "high" -> "高可信"
    "medium" -> "中等可信"
    "low" -> "低可信"
    "insufficient" -> "证据不足"
    else -> confidence
}

/** v2 展示可信度区间与证据质量；v1 只展示原档位，不把档位换算成区间 */
internal fun analysisEvidenceConfidenceLabel(evidence: StyleEvidence): String {
    val tier = evidence.confidence?.let { analysisConfidenceLabel(it) }
    val interval = evidence.confidenceInterval
        ?.let { "${it.lower}–${it.upper}%" }
    val quality = evidence.evidenceQuality?.let { quality ->
        when (quality) {
            "strong" -> "证据强"
            "moderate" -> "证据中等"
            "weak" -> "证据弱"
            "insufficient" -> "证据不足"
            else -> quality
        }
    }
    return when {
        tier != null -> "$tier（旧版档位，无区间）"
        interval != null && quality != null -> "$interval（$quality）"
        interval != null -> interval
        quality != null -> quality
        else -> "可信度信息缺失"
    }
}

/** 正文预览：只读展示提取结果，不修改原始文件 */
@Composable
private fun StylePreviewDialog(sample: StyleSample, onDismiss: () -> Unit) {
    val limit = PREVIEW_CHARS
    val preview = remember(sample.key, sample.text) {
        if (sample.text.length > limit) sample.text.substring(0, limit) else sample.text
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("正文预览", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(
                Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    sample.fileName,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "${sample.format.label} · 共 ${sample.charCount} 字符",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Text(preview, style = MaterialTheme.typography.bodySmall)
                if (sample.charCount > limit) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "（仅显示前 $limit 字符）",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}

/** 预览最多展示的字符数 */
private const val PREVIEW_CHARS = 2000
