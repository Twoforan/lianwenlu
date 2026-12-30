package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.theme.overlayColor
import com.lianwenqi.app.ui.theme.decorativeBorder
import com.lianwenqi.app.ui.theme.uiBorderStroke
import com.lianwenqi.app.ui.components.revealOnIme
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Timelapse
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.AppContainer
import com.lianwenqi.app.ai.CacheRateCalculator
import com.lianwenqi.app.ai.CacheRateState
import com.lianwenqi.app.data.CompressionOutlineScopeMode
import com.lianwenqi.app.data.CompressionOutlineUpdateMode
import com.lianwenqi.app.data.CompressionSourceMode
import com.lianwenqi.app.data.VolumeCompressionConfig
import com.lianwenqi.app.data.VolumeSummaryFreshness
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.app.data.entity.Volume
import com.lianwenqi.app.data.entity.VolumeOutlineSuggestion
import com.lianwenqi.app.data.entity.VolumeOutlineUpdate
import com.lianwenqi.app.data.entity.VolumeCompressionErrorKind
import com.lianwenqi.app.data.entity.VolumeCompressionPhase
import com.lianwenqi.app.data.entity.VolumeCompressionSession
import com.lianwenqi.app.data.entity.VolumeCompressionStatus
import com.lianwenqi.app.data.entity.VolumeSummary
import com.lianwenqi.app.data.entity.VolumeSummarySourceType
import com.lianwenqi.app.data.entity.VolumeSummaryStatus
import com.lianwenqi.app.data.volume.CompressionAudit
import com.lianwenqi.app.data.volume.CompressionEstimate
import com.lianwenqi.app.data.volume.CompressionFailure
import com.lianwenqi.app.data.volume.CompressionStartResult
import com.lianwenqi.app.data.volume.CompressionEstimateResult
import com.lianwenqi.app.data.volume.OutlineApplySummary
import com.lianwenqi.app.data.volume.OutlineScopeResolved
import com.lianwenqi.app.data.volume.OutlineUpdateStatus
import com.lianwenqi.app.data.volume.OutlineScopeResolver
import com.lianwenqi.app.data.volume.VolumeCompressionInputHash
import com.lianwenqi.app.data.volume.VolumeCompressionRequest
import com.lianwenqi.app.data.volume.hasOpenSuggestions
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** BookDetail 的分卷压缩状态机；只保存派生状态，真相来自 F1 / F5 数据层 */
class VolumeCompressionViewModel(
    private val container: AppContainer,
    private val bookId: Long
) : ViewModel() {
    private val coordinator = container.volumeCompressionCoordinator
    private val summaries = container.volumeSummaryRepository
    private val prefs = container.prefs
    private val configRepository = container.configRepository

    val config: StateFlow<VolumeCompressionConfig> = prefs.compressionConfig.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        VolumeCompressionConfig.DEFAULT
    )

    val models: StateFlow<List<AiModel>> = configRepository.observeModels().stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        emptyList()
    )

    val activeSummaries: StateFlow<List<VolumeSummary>> =
        summaries.observeActiveByBook(bookId).stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            emptyList()
        )

    val sessions: StateFlow<List<VolumeCompressionSession>> =
        coordinator.observeSessions(bookId).stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            emptyList()
        )

    /** F6：后台大纲差异分析状态；分卷入口据此提示差异处理中 */
    val outlineUpdates: StateFlow<List<VolumeOutlineUpdate>> =
        container.database.volumeOutlineDao().observeUpdatesByBook(bookId).stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            emptyList()
        )

    /** F6：书籍维度的大纲建议；分卷入口据此区分「查看梗概」与「查看差异」 */
    val outlineSuggestionsByBook: StateFlow<List<VolumeOutlineSuggestion>> =
        container.database.volumeOutlineDao().observeSuggestionsByBook(bookId).stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            emptyList()
        )

    private val _freshness = MutableStateFlow<Map<Long, Boolean>>(emptyMap())
    val freshness: StateFlow<Map<Long, Boolean>> = _freshness

    /** F6：范围选择需要的真实大纲数据 */
    private val outlineRepository = container.outlineRepository
    private val outlineCoordinator = container.volumeOutlineUpdateCoordinator
    val outlineItems: StateFlow<List<OutlineItem>> = outlineRepository.observeOutline(bookId).stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        emptyList()
    )

    init {
        // 定期检查生效版是否过期；这里只做状态展示，绝不自动触发重压缩
        viewModelScope.launch {
            summaries.observeActiveByBook(bookId).collect { list ->
                val map = mutableMapOf<Long, Boolean>()
                list.forEach { summary ->
                    map[summary.id] = summaries.checkFreshness(summary.id)?.stale ?: true
                }
                _freshness.value = map
            }
        }
    }

    fun observeSession(id: Long): Flow<VolumeCompressionSession?> = coordinator.observeSession(id)

    suspend fun initialSeed(volumeId: Long): CompressionUiSeed {
        val active = coordinator.activeSession(volumeId)
        val summary = summaries.activeOfVolume(volumeId)
        val latest = coordinator.sessions(bookId)
            .filter { it.volumeId == volumeId }
            .maxByOrNull { it.createdAt }
        val outlineUpdate = (latest ?: active)?.let { outlineCoordinator.updateOf(it.id) }
        return CompressionUiSeed(active, summary, latest, outlineUpdate)
    }

    suspend fun outlineUpdateEnabled(sessionId: Long): Boolean {
        val session = coordinator.session(sessionId) ?: return false
        return VolumeCompressionConfig.decode(session.configSnapshot).outlineUpdateEnabled
    }

    /** 任务开始前按最新条目解析并冻结目标 ID 快照 */
    suspend fun resolveOutlineScope(snapshot: VolumeCompressionConfig): OutlineScopeResolved =
        OutlineScopeResolver.resolve(
            items = outlineRepository.getOutline(bookId),
            scopeMode = snapshot.outlineScopeMode
        )

    fun startOutlineUpdate(sessionId: Long) = outlineCoordinator.startAsync(sessionId)

    fun observeOutlineUpdate(sessionId: Long): Flow<VolumeOutlineUpdate?> =
        outlineCoordinator.observeUpdate(sessionId)

    fun observeOutlineSuggestions(sessionId: Long): Flow<List<VolumeOutlineSuggestion>> =
        container.database.volumeOutlineDao().observeSuggestionsBySession(sessionId)

    suspend fun outlineUpdateOf(sessionId: Long): VolumeOutlineUpdate? =
        outlineCoordinator.updateOf(sessionId)

    suspend fun outlineSuggestions(sessionId: Long): List<VolumeOutlineSuggestion> =
        outlineCoordinator.suggestionsOf(sessionId)

    /** 分卷压缩实际使用的模型：优先使用设置里的默认压缩模型，缺失时回退第一个可用模型 */
    fun resolveCompressionModelId(): Long =
        config.value.compressionModelId
            .takeIf { id -> models.value.any { it.id == id } }
            ?: models.value.firstOrNull()?.id
            ?: 0L

    suspend fun applyOutlineSuggestions(
        sessionId: Long,
        suggestionIds: List<Long>
    ): OutlineApplySummary = outlineCoordinator.applySelected(sessionId, suggestionIds)

    suspend fun dismissOutlineSuggestions(sessionId: Long) =
        outlineCoordinator.dismiss(sessionId)

    /** 预览中手动改写某条建议的新内容 */
    suspend fun updateOutlineSuggestionContent(
        sessionId: Long,
        suggestionId: Long,
        newContent: String
    ) = outlineCoordinator.updateSuggestionContent(sessionId, suggestionId, newContent)

    suspend fun estimate(
        volumeId: Long,
        source: String,
        modelId: Long,
        maxOutputTokens: Int,
        maxInputChars: Int,
        outputChars: Int
    ): CompressionEstimateResult =
        coordinator.estimate(
            VolumeCompressionRequest(
                bookId = bookId,
                volumeId = volumeId,
                modelId = modelId,
                sourceType = source,
                maxOutputTokensOverride = maxOutputTokens,
                maxInputChars = maxInputChars,
                targetOutputChars = outputChars
            )
        )

    suspend fun start(
        volumeId: Long,
        source: String,
        modelId: Long,
        snapshot: VolumeCompressionConfig,
        previousSessionId: Long?
    ): CompressionStartResult {
        // 大纲更新关闭时快照为空：任务期间零大纲请求，也不解析范围
        val scopeSnapshot = if (snapshot.outlineUpdateEnabled) {
            resolveOutlineScope(snapshot).encodeIds()
        } else {
            ""
        }
        return coordinator.start(
            request = VolumeCompressionRequest(
                bookId = bookId,
                volumeId = volumeId,
                modelId = modelId,
                sourceType = source,
                maxOutputTokensOverride = snapshot.normalized().maxOutputTokens,
                maxInputChars = snapshot.normalized().maxCharsPerRequest,
                targetOutputChars = snapshot.normalized().outputChars
            ),
            configSnapshot = VolumeCompressionConfig.encode(snapshot),
            previousSessionId = previousSessionId,
            outlineScopeSnapshot = scopeSnapshot
        )
    }

    suspend fun cancel(sessionId: Long) = coordinator.cancel(sessionId)

    /** 重试：直接复用原任务的来源、模型与配置快照重新排队，不再弹出配置向导 */
    suspend fun retry(sessionId: Long): Long? {
        val session = coordinator.session(sessionId) ?: return null
        // 旧任务还停在「待确认」时必须先丢弃，否则同卷去重会直接返回旧候选，导致未压缩就弹窗
        if (session.statusEnumValue == VolumeCompressionStatus.AWAITING_CONFIRMATION) {
            coordinator.discardCandidate(sessionId)
        }
        val snapshot = VolumeCompressionConfig.decode(session.configSnapshot)
        return when (val result = start(
            volumeId = session.volumeId,
            source = session.sourceType,
            modelId = session.modelId,
            snapshot = snapshot,
            previousSessionId = session.id
        )) {
            is CompressionStartResult.Started -> result.sessionId
            is CompressionStartResult.Existing -> result.sessionId
            is CompressionStartResult.Rejected -> null
        }
    }

    suspend fun resume(sessionId: Long) = coordinator.resume(sessionId)

    suspend fun confirm(sessionId: Long): Boolean = coordinator.confirmCandidate(sessionId)

    suspend fun discard(sessionId: Long): Boolean = coordinator.discardCandidate(sessionId)

    /** 候选不可直接编辑：先确认生效，再把用户编辑写到生效版；空文本恢复模型原文 */
    suspend fun confirmWithEdit(sessionId: Long, edited: String): Boolean {
        val session = coordinator.session(sessionId) ?: return false
        val candidateId = session.candidateSummaryId ?: return false
        val candidate = summaries.getDetail(candidateId) ?: return false
        if (!coordinator.confirmCandidate(sessionId)) return false
        val trimmed = edited.trim()
        val value = if (trimmed == candidate.modelContent.trim()) "" else edited
        if (value != candidate.userContent) summaries.saveUserContent(candidateId, value)
        return true
    }

    suspend fun summaryDetail(id: Long): VolumeSummary? = summaries.getDetail(id)

    suspend fun versions(volumeId: Long): List<VolumeSummary> = summaries.listVersions(volumeId)

    suspend fun freshnessOf(id: Long): VolumeSummaryFreshness? = summaries.checkFreshness(id)

    suspend fun sessionOf(id: Long?): VolumeCompressionSession? =
        if (id == null) null else coordinator.session(id)

    suspend fun saveUserContent(id: Long, text: String): Boolean {
        val summary = summaries.getDetail(id) ?: return false
        val value = if (text.trim() == summary.modelContent.trim()) "" else text
        return summaries.saveUserContent(id, value)
    }

    suspend fun restoreVersion(id: Long): Boolean = summaries.restoreVersion(id)

    suspend fun saveDefaultConfig(config: VolumeCompressionConfig) {
        prefs.setCompressionConfig(config.normalized())
    }
}

data class CompressionUiSeed(
    val activeSession: VolumeCompressionSession?,
    val activeSummary: VolumeSummary?,
    val latestSession: VolumeCompressionSession?,
    /** F6：最近一次大纲差异分析；用于恢复未确认的预览 */
    val outlineUpdate: VolumeOutlineUpdate? = null,
    /** 该差异是否还有未处理建议；决定入口是「查看大纲差异化」还是「查看整卷梗概」 */
    val outlineHasOpenSuggestions: Boolean = false
)

private sealed interface CompressionMode {
    object Loading : CompressionMode
    object Config : CompressionMode
    data class Progress(val sessionId: Long) : CompressionMode
    data class Candidate(val sessionId: Long) : CompressionMode
    data class Summary(val summaryId: Long) : CompressionMode
    data class Recover(val sessionId: Long) : CompressionMode
    data class Outline(val sessionId: Long) : CompressionMode
}

private sealed interface EstimateUi {
    object Loading : EstimateUi
    data class Ready(val estimate: CompressionEstimate, val audit: CompressionAudit) : EstimateUi
    data class NoInput(val audit: CompressionAudit) : EstimateUi
    data class Failed(val message: String, val audit: CompressionAudit) : EstimateUi
}

/** 分卷长按入口的标签；由真实任务 / 生效版 / 过期状态映射，不猜测 */
fun volumeCompressionLabel(
    seed: CompressionUiSeed?,
    stale: Boolean?
): String {
    val active = seed?.activeSession
    if (active != null) {
        return when (active.statusEnumValue) {
            VolumeCompressionStatus.AWAITING_CONFIRMATION -> "压缩本卷 · 待确认"
            VolumeCompressionStatus.RUNNING -> "压缩本卷 · 压缩中"
            VolumeCompressionStatus.PENDING -> "压缩本卷 · 排队中"
            else -> "压缩本卷"
        }
    }
    val summary = seed?.activeSummary
    if (summary != null) {
        // 分析中提示回来确认；分析结束且仍有未处理建议时直接进入差异，否则先看梗概
        when (seed?.outlineUpdate?.status) {
            OutlineUpdateStatus.ANALYZING -> return "确认大纲差异化中"
            OutlineUpdateStatus.READY ->
                if (seed?.outlineHasOpenSuggestions == true) return "查看大纲差异化"
        }
        return if (stale == true) "查看整卷梗概 · 已过期" else "查看整卷梗概"
    }
    val latest = seed?.latestSession
    if (latest != null && latest.statusEnumValue in listOf(
            VolumeCompressionStatus.FAILED,
            VolumeCompressionStatus.CANCELLED
        )
    ) {
        return "压缩本卷 · 上次失败"
    }
    return "压缩本卷"
}

/**
 * 长按分卷后的压缩入口宿主：配置 → 进度 → 候选 → 梗概页。
 * 所有耗时操作都在任务协调器 / 仓库里执行，本组件只负责展示与把用户决定转成调用。
 */
@Composable
fun VolumeCompressionHost(
    volume: Volume,
    chapters: List<Chapter>,
    vm: VolumeCompressionViewModel,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val config by vm.config.collectAsState()
    val models by vm.models.collectAsState()
    val sessions by vm.sessions.collectAsState()
    val activeSummaries by vm.activeSummaries.collectAsState()
    val freshness by vm.freshness.collectAsState()

    var mode by remember { mutableStateOf<CompressionMode>(CompressionMode.Loading) }
    var seed by remember { mutableStateOf<CompressionUiSeed?>(null) }
    var previousSessionId by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(volume.id, sessions.size, activeSummaries.size) {
        if (seed == null) {
            seed = vm.initialSeed(volume.id)
        }
        if (mode == CompressionMode.Loading) {
            val current = seed ?: vm.initialSeed(volume.id)
            val outline = current.outlineUpdate
            val outlineSessionId = outline?.sessionId
                ?: current.latestSession?.takeIf { it.statusEnumValue == VolumeCompressionStatus.COMPLETED }?.id
            mode = when {
                current.activeSession?.statusEnumValue ==
                    VolumeCompressionStatus.AWAITING_CONFIRMATION ->
                    CompressionMode.Candidate(current.activeSession.id)
                current.activeSession != null -> CompressionMode.Progress(current.activeSession.id)
                // F6：有未处理建议时直接看差异；否则先进梗概，确认后再跳转差异
                outlineSessionId != null && outline?.status == "ANALYZING" ->
                    CompressionMode.Outline(outlineSessionId)
                outlineSessionId != null && outline?.status == "FAILED" ->
                    CompressionMode.Outline(outlineSessionId)
                outlineSessionId != null && outline?.status == "READY" &&
                    vm.outlineSuggestions(outlineSessionId).hasOpenSuggestions() ->
                    CompressionMode.Outline(outlineSessionId)
                current.activeSummary != null -> CompressionMode.Summary(current.activeSummary.id)
                current.latestSession != null && current.latestSession.statusEnumValue in listOf(
                    VolumeCompressionStatus.FAILED,
                    VolumeCompressionStatus.CANCELLED
                ) -> CompressionMode.Recover(current.latestSession.id)
                // 手动生成入口始终先展示配置；「勾选卷梗概时自动压缩」只作用于上下文勾选
                else -> CompressionMode.Config
            }
        }
    }

    when (val current = mode) {
        CompressionMode.Loading -> Unit

        CompressionMode.Config -> CompressionConfigDialog(
            volume = volume,
            chapters = chapters,
            config = config,
            modelId = models.firstOrNull { it.id == config.compressionModelId }?.id
                ?: models.firstOrNull()?.id
                ?: 0L,
            previousSessionId = previousSessionId,
            onDismiss = onDismiss,
            onStarted = { sessionId ->
                previousSessionId = null
                seed = null
                mode = CompressionMode.Progress(sessionId)
            },
            estimate = { source, modelId ->
                vm.estimate(
                    volume.id,
                    source,
                    modelId,
                    config.normalized().maxOutputTokens,
                    config.normalized().maxCharsPerRequest,
                    config.normalized().outputChars
                )
            },
            start = { source, modelId, snapshot ->
                vm.start(volume.id, source, modelId, snapshot, previousSessionId)
            }
        )

        is CompressionMode.Progress -> {
            val context = LocalContext.current
            LaunchedEffect(current.sessionId) {
                Toast.makeText(context, "正在压缩分卷中…", Toast.LENGTH_SHORT).show()
            }
            CompressionProgressDialog(
                sessionId = current.sessionId,
                observeSession = { vm.observeSession(it) },
                onDismiss = onDismiss,
                onCancel = { scope.launch { vm.cancel(current.sessionId) } },
                onResume = { scope.launch { vm.resume(current.sessionId) } },
                onOpenCandidate = { mode = CompressionMode.Candidate(current.sessionId) },
                onWaitingConfirmation = { mode = CompressionMode.Candidate(current.sessionId) }
            )
        }

        is CompressionMode.Candidate -> CompressionCandidateDialog(
            volumeTitle = volume.title,
            session = sessions.firstOrNull { it.id == current.sessionId }
                ?: seed?.activeSession?.takeIf { it.id == current.sessionId },
            loadSession = { vm.sessionOf(it) },
            loadSummary = { vm.summaryDetail(it) },
            onDismiss = onDismiss,
            onConfirm = { sessionId, edited ->
                scope.launch {
                    if (vm.confirmWithEdit(sessionId, edited)) {
                        seed = null
                        // 确认卷梗概后才可能触发大纲分析；关闭模式不会产生任何请求
                        if (vm.outlineUpdateEnabled(sessionId)) {
                            vm.startOutlineUpdate(sessionId)
                            mode = CompressionMode.Outline(sessionId)
                        } else {
                            onDismiss()
                        }
                    }
                }
            },
            onDiscard = { sessionId ->
                scope.launch {
                    vm.discard(sessionId)
                    seed = null
                    onDismiss()
                }
            },
            onRecompress = { sessionId ->
                scope.launch {
                    val newId = vm.retry(sessionId)
                    if (newId != null) {
                        seed = null
                        previousSessionId = null
                        mode = CompressionMode.Progress(newId)
                    }
                }
            }
        )

        is CompressionMode.Summary -> CompressionSummaryDialog(
            summaryId = current.summaryId,
            volume = volume,
            loadSummary = { vm.summaryDetail(it) },
            loadFreshness = { vm.freshnessOf(it) },
            loadVersions = { vm.versions(volume.id) },
            loadSession = { vm.sessionOf(it) },
            onDismiss = onDismiss,
            onConfirmed = { sessionId ->
                scope.launch {
                    // 大纲差异与梗概同属一次压缩任务，确认梗概后默认落到对应差异
                    val update = sessionId?.let { vm.outlineUpdateOf(it) }
                    if (update != null) {
                        seed = null
                        mode = CompressionMode.Outline(update.sessionId)
                    } else {
                        onDismiss()
                    }
                }
            },
            onSave = { id, text -> vm.saveUserContent(id, text) },
            onRestore = { id -> vm.restoreVersion(id) },
            onRecompress = { sessionId ->
                previousSessionId = sessionId
                seed = null
                mode = CompressionMode.Config
            }
        )

        is CompressionMode.Outline -> {
            var update by remember(current.sessionId) { mutableStateOf<VolumeOutlineUpdate?>(null) }
            var suggestions by remember(current.sessionId) {
                mutableStateOf<List<VolumeOutlineSuggestion>>(emptyList())
            }
            LaunchedEffect(current.sessionId) {
                launch {
                    vm.observeOutlineUpdate(current.sessionId).collect { update = it }
                }
                launch {
                    vm.observeOutlineSuggestions(current.sessionId).collect { suggestions = it }
                }
            }
            OutlineDiffDialog(
                sessionId = current.sessionId,
                update = update,
                suggestions = suggestions,
                onApply = { ids -> vm.applyOutlineSuggestions(current.sessionId, ids) },
                onEditContent = { id, content ->
                    vm.updateOutlineSuggestionContent(current.sessionId, id, content)
                },
                onRetry = {
                    update = update?.copy(status = "ANALYZING")
                    vm.startOutlineUpdate(current.sessionId)
                },
                onLater = onDismiss,
                onDiscard = { vm.dismissOutlineSuggestions(current.sessionId) }
            )
        }

        is CompressionMode.Recover -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("上次整卷压缩未完成") },
            text = {
                val latest = seed?.latestSession
                Text(
                    latest?.errorMessage?.ifBlank { "任务已停止" }
                        ?: "任务已停止，可恢复继续；已完成批次不会重复请求。",
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val id = current.sessionId
                    previousSessionId = id
                    seed = null
                    mode = CompressionMode.Config
                }) { Text("重新开始") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        scope.launch {
                            vm.resume(current.sessionId)
                            seed = null
                            mode = CompressionMode.Progress(current.sessionId)
                        }
                    }) { Text("恢复继续") }
                    TextButton(onClick = onDismiss) { Text("关闭") }
                }
            }
        )
    }
}

@Composable
private fun CompressionConfigDialog(
    volume: Volume,
    chapters: List<Chapter>,
    config: VolumeCompressionConfig,
    modelId: Long,
    previousSessionId: Long?,
    estimate: suspend (String, Long) -> CompressionEstimateResult,
    start: suspend (String, Long, VolumeCompressionConfig) -> CompressionStartResult,
    onStarted: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val sourceFixed = CompressionSourceMode.normalize(config.source) != CompressionSourceMode.ASK
    var source by remember {
        mutableStateOf(
            if (sourceFixed) config.source else VolumeSummarySourceType.SYNOPSIS
        )
    }
    var estimateState by remember { mutableStateOf<EstimateUi>(EstimateUi.Loading) }
    var starting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    LaunchedEffect(source, modelId, config.maxOutputTokens, config.maxCharsPerRequest) {
        if (modelId == 0L) {
            estimateState = EstimateUi.Failed(
                "请先在设置中配置模型",
                CompressionAudit(0, 0, 0, emptyList(), emptyList(), "", emptyList())
            )
            return@LaunchedEffect
        }
        estimateState = EstimateUi.Loading
        estimateState = when (val result = estimate(source, modelId)) {
            is CompressionEstimateResult.Ready -> EstimateUi.Ready(result.estimate, result.audit)
            is CompressionEstimateResult.NoInput -> EstimateUi.NoInput(result.audit)
            is CompressionEstimateResult.Failed -> EstimateUi.Failed(result.failure.message, result.audit)
        }
    }

    val ready = estimateState as? EstimateUi.Ready
    val audit = when (val state = estimateState) {
        is EstimateUi.Ready -> state.audit
        is EstimateUi.NoInput -> state.audit
        is EstimateUi.Failed -> state.audit
        EstimateUi.Loading -> null
    }

    val colors = bookDetailColors()
    CompressionTaskDialog(
        title = "压缩本卷",
        subtitle = volume.title,
        icon = Icons.Outlined.Archive,
        onDismiss = onDismiss,
        footer = {
            CompressionTaskButton(
                label = if (starting) "正在开始…" else "开始压缩",
                modifier = Modifier.fillMaxWidth(),
                primary = true,
                enabled = ready != null && !starting && modelId > 0,
                onClick = {
                    starting = true
                    error = ""
                    val snapshot = config.copy(source = source).normalized()
                    scope.launch {
                        when (val result = start(source, modelId, snapshot)) {
                            is CompressionStartResult.Started -> onStarted(result.sessionId)
                            is CompressionStartResult.Existing -> onStarted(result.sessionId)
                            is CompressionStartResult.Rejected -> {
                                starting = false
                                error = result.message
                            }
                        }
                    }
                }
            )
            CompressionTaskButton("取消", onDismiss, Modifier.fillMaxWidth())
        }
    ) {
        CompressionTaskSection("参与章节") {
            Text(volume.title, color = colors.text, fontSize = 14.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium)
            val includedNow = audit?.includedChapterCount ?: 0
            val missingNow = audit?.missingChapterCount ?: 0
            val missingIds = audit?.missingChapterIds.orEmpty().toSet()
            val missingTitles = chapters.filter { it.id in missingIds }.map { it.title }
            CompressionTaskText(
                buildString {
                    append("共 ").append(chapters.size).append(" 章；有效内容 ")
                    append(includedNow).append(" 章")
                    if (missingNow > 0) {
                        append("，缺失 ").append(missingNow).append(" 章（将跳过）：")
                        append(
                            if (missingTitles.isEmpty()) {
                                missingIds.take(5).joinToString("、") { "id=$it" }
                            } else {
                                missingTitles.take(6).joinToString("、") +
                                    if (missingTitles.size > 6) " 等" else ""
                            }
                        )
                    }
                }
            )
        }
        CompressionTaskSection("本次来源") {
            if (sourceFixed) {
                Text(CompressionSourceMode.label(source), color = colors.text, fontSize = 14.sp, lineHeight = 22.sp)
            } else {
                listOf(VolumeSummarySourceType.SYNOPSIS, VolumeSummarySourceType.CONTENT).forEach { value ->
                    val selected = source == value
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) appColors.accentSoft else colors.page,
                        border = BorderStroke(1.dp, if (selected) colors.accent.copy(alpha = 0.35f) else colors.divider.decorativeBorder())
                    ) {
                        Row(
                            Modifier.fillMaxWidth()
                                .selectable(selected = selected, role = Role.RadioButton, onClick = { source = value })
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = null,
                                colors = RadioButtonDefaults.colors(selectedColor = colors.accent, unselectedColor = colors.secondary)
                            )
                            Text(CompressionSourceMode.label(value), color = colors.text, fontSize = 13.sp, lineHeight = 21.sp)
                        }
                    }
                }
            }
        }
        CompressionTaskSection("预计规模") {
            CompressionTaskText("字符启发式估算，不是真实计费。")
            when (val state = estimateState) {
                EstimateUi.Loading -> {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = colors.accent)
                    CompressionTaskText("正在估算…")
                }
                is EstimateUi.NoInput -> CompressionTaskText("没有可参与压缩的有效内容，无法开始", error = true)
                is EstimateUi.Failed -> CompressionTaskText(state.message, error = true)
                is EstimateUi.Ready -> {
                    Text(
                        "预计输入 ${state.estimate.inputTokens} Token · 预计输出 ${state.estimate.outputTokens} Token",
                        color = colors.text, fontSize = 13.sp, lineHeight = 21.sp
                    )
                    CompressionTaskText("最终梗概目标约 ${state.estimate.plan.outputTokenBudget} 字")
                    CompressionTaskText(
                        "提取 ${state.estimate.batchCount} 批 · 预计共 ${state.estimate.requestCount} 次请求 · " +
                            "整合 ${state.estimate.plan.plannedMergeRoundCount} 轮"
                    )
                    if (state.estimate.plan.slicedChapterCount > 0) {
                        CompressionTaskText("${state.estimate.plan.slicedChapterCount} 个超长章节会被无损切片，片段数不等于章节数")
                    }
                }
            }
        }
        if (error.isNotBlank()) {
            CompressionTaskSection("未能开始") { CompressionTaskText(error, error = true) }
        }
    }
}

@Composable
private fun CompressionProgressDialog(
    sessionId: Long,
    observeSession: (Long) -> Flow<VolumeCompressionSession?>,
    onDismiss: () -> Unit,
    onCancel: () -> Unit,
    onResume: () -> Unit,
    onOpenCandidate: () -> Unit,
    onWaitingConfirmation: () -> Unit
) {
    var session by remember { mutableStateOf<VolumeCompressionSession?>(null) }
    LaunchedEffect(sessionId) {
        observeSession(sessionId).collect { value ->
            session = value
            if (value?.statusEnumValue == VolumeCompressionStatus.AWAITING_CONFIRMATION) {
                onWaitingConfirmation()
            }
        }
    }
    val current = session
    val colors = bookDetailColors()
    val active = current?.statusEnumValue == VolumeCompressionStatus.RUNNING ||
        current?.statusEnumValue == VolumeCompressionStatus.PENDING
    CompressionTaskDialog(
        title = when (current?.statusEnumValue) {
            VolumeCompressionStatus.PENDING -> "整卷压缩 · 排队中"
            VolumeCompressionStatus.RUNNING -> "整卷压缩 · 进行中"
            VolumeCompressionStatus.FAILED -> "整卷压缩 · 失败"
            VolumeCompressionStatus.CANCELLED -> "整卷压缩 · 已取消"
            else -> "整卷压缩"
        },
        subtitle = "批次进度与服务商返回用量",
        icon = Icons.Outlined.Timelapse,
        onDismiss = onDismiss,
        footer = {
            when (current?.statusEnumValue) {
                VolumeCompressionStatus.FAILED,
                VolumeCompressionStatus.CANCELLED -> CompressionTaskButton(
                    "恢复继续", onResume, Modifier.fillMaxWidth(), primary = true
                )
                VolumeCompressionStatus.AWAITING_CONFIRMATION -> CompressionTaskButton(
                    "查看结果", onOpenCandidate, Modifier.fillMaxWidth(), primary = true
                )
                else -> CompressionTaskButton("后台运行", onDismiss, Modifier.fillMaxWidth(), primary = true)
            }
            if (active) {
                // 次级操作在窄屏或放大字号下竖排，取消与关闭始终是两个独立入口。
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    if (maxWidth < 300.dp || LocalDensity.current.fontScale > 1.3f) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            CompressionTaskButton("取消任务", onCancel, Modifier.fillMaxWidth(), destructive = true)
                            CompressionTaskButton("关闭", onDismiss, Modifier.fillMaxWidth())
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CompressionTaskButton("取消任务", onCancel, Modifier.weight(1f), destructive = true)
                            CompressionTaskButton("关闭", onDismiss, Modifier.weight(1f))
                        }
                    }
                }
            } else {
                CompressionTaskButton("关闭", onDismiss, Modifier.fillMaxWidth())
            }
        }
    ) {
        if (current == null) {
            CompressionTaskSection("执行进度") { CompressionTaskText("正在读取任务…") }
        } else {
            CompressionTaskSection("执行进度") {
                Text(phaseLabel(current), color = colors.text, fontSize = 15.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold)
                CompressionTaskText(
                    "提取批次 ${current.completedBatchCount}/${current.plannedBatchCount}" +
                        if (current.queuePosition > 0) " · 队列第 ${current.queuePosition} 位" else ""
                )
                if (active) {
                    if (current.plannedBatchCount > 0) {
                        val fraction = (current.completedBatchCount.toFloat() / current.plannedBatchCount).coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier.fillMaxWidth(),
                            color = colors.accent,
                            trackColor = colors.accent.copy(alpha = 0.12f)
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(), color = colors.accent,
                            trackColor = colors.accent.copy(alpha = 0.12f)
                        )
                    }
                }
                CompressionTaskText("预计请求 ${current.plannedRequestCount} 次 · 实际请求 ${current.actualRequestCount} 次")
            }
            CompressionTaskSection("真实用量") {
                CompressionTaskText("来自服务商返回")
                compressionUsageLines(
                    promptTokens = current.promptTokens,
                    completionTokens = current.completionTokens,
                    cachedTokens = current.cachedTokens,
                    requestCount = current.actualRequestCount,
                    requestsWithUsage = current.requestsWithUsage,
                    unknownCacheRequests = current.unknownCacheRequests,
                    unknownPromptRequests = current.unknownPromptRequests
                ).forEach { line ->
                    CompressionTaskText(line, error = line.startsWith("上游 usage 数据异常"))
                }
            }
            CompressionTaskSection("预计规模") {
                CompressionTaskText("预计输入 ${current.estimatedInputTokens} · 预计输出 ${current.estimatedOutputTokens}（仅估算）")
            }
            if (current.errorMessage.isNotBlank()) {
                CompressionTaskSection("任务提示") { CompressionTaskText(current.errorMessage, error = true) }
            }
        }
    }
}

@Composable
internal fun CompressionCandidateDialog(
    volumeTitle: String,
    session: VolumeCompressionSession?,
    loadSession: suspend (Long) -> VolumeCompressionSession?,
    loadSummary: suspend (Long) -> VolumeSummary?,
    onDismiss: () -> Unit,
    onConfirm: (Long, String) -> Unit,
    onDiscard: (Long) -> Unit,
    onRecompress: (Long) -> Unit
) {
    var latest by remember { mutableStateOf(session) }
    var candidate by remember { mutableStateOf<VolumeSummary?>(null) }
    var editing by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }

    LaunchedEffect(session?.id, session?.candidateSummaryId) {
        val id = session?.id ?: return@LaunchedEffect
        val fresh = loadSession(id)
        if (fresh != null) latest = fresh
        val candidateId = fresh?.candidateSummaryId
        if (candidateId != null) {
            candidate = loadSummary(candidateId)
            text = candidate?.effectiveContent ?: ""
        }
    }

    val current = latest ?: session
    if (current == null) {
        onDismiss()
        return
    }
    val colors = bookDetailColors()
    val focusManager = LocalFocusManager.current
    val version = candidate
    CompressionTaskDialog(
        title = "压缩完成 · 待确认",
        subtitle = volumeTitle,
        icon = Icons.Outlined.Archive,
        onDismiss = onDismiss,
        footer = {
            if (editing) {
                // 完成只回到预览；放弃只撤销本次编辑，不丢弃候选版本。
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompressionTaskButton(
                        "放弃",
                        onClick = {
                            focusManager.clearFocus()
                            text = candidate?.effectiveContent ?: ""
                            editing = false
                        },
                        modifier = Modifier.weight(1f)
                    )
                    CompressionTaskButton(
                        "完成", onClick = {
                            focusManager.clearFocus()
                            editing = false
                        },
                        modifier = Modifier.weight(1f), primary = true
                    )
                }
            } else {
                CompressionTaskButton(
                    "确认", onClick = { onConfirm(current.id, text) },
                    modifier = Modifier.fillMaxWidth(), enabled = version != null, primary = true
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompressionTaskButton(
                        "放弃", onClick = { onDiscard(current.id) },
                        modifier = Modifier.weight(1f), destructive = true
                    )
                    CompressionTaskButton(
                        "编辑", onClick = { editing = true },
                        modifier = Modifier.weight(1f), enabled = version != null
                    )
                    CompressionTaskButton(
                        "重试", onClick = { onRecompress(current.id) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    ) {
        CompressionTaskSection("候选版本") {
            Text(
                volumeTitle, color = colors.text, fontSize = 14.sp,
                lineHeight = 22.sp, fontWeight = FontWeight.Medium
            )
            CompressionTaskText("只有确认后才会替换当前生效的整卷梗概；放弃不会影响旧版本。")
            if (version != null) {
                CompressionTaskText("来源：${CompressionSourceMode.label(version.sourceType)}")
                CompressionTaskText("模型：${version.modelName.ifBlank { "未知" }}")
                CompressionTaskText(
                    "参与 ${version.processedChapterCount}/${version.sourceChapterCount} 章 · " +
                        "生成于 ${formatTime(version.createdAt)}"
                )
            }
        }
        if (version == null) {
            CompressionTaskSection("候选梗概") {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(), color = colors.accent,
                    trackColor = colors.accent.copy(alpha = 0.12f)
                )
                CompressionTaskText("正在读取候选版本…")
            }
        } else {
            CompressionTaskSection(if (editing) "编辑候选梗概" else "候选梗概") {
                if (editing) {
                    CompressionTaskText("完成后返回预览，再确认生效；编辑仅影响生效内容，不改模型原文。")
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        modifier = Modifier.revealOnIme().fillMaxWidth().heightIn(min = 180.dp, max = 320.dp),
                        minLines = 6,
                        maxLines = 12,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = colors.text, fontSize = 14.sp, lineHeight = 23.sp
                        ),
                        shape = RoundedCornerShape(12.dp),
                        label = { Text("编辑梗概") },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = colors.divider,
                            focusedLabelColor = colors.accent,
                            unfocusedLabelColor = colors.secondary,
                            cursorColor = colors.accent,
                            focusedContainerColor = colors.page,
                            unfocusedContainerColor = colors.page
                        )
                    )
                } else {
                    // 整段预览随外壳正文滚动，不再挤在固定高度的小框里。
                    SelectionContainer {
                        Text(
                            text.ifBlank { version.effectiveContent },
                            modifier = Modifier.fillMaxWidth(),
                            color = colors.text, fontSize = 14.sp, lineHeight = 23.sp
                        )
                    }
                }
            }
            CompressionTaskSection("真实用量") {
                CompressionTaskText("来自服务商返回")
                compressionUsageLines(
                    promptTokens = current.promptTokens,
                    completionTokens = current.completionTokens,
                    cachedTokens = current.cachedTokens,
                    requestCount = current.actualRequestCount,
                    requestsWithUsage = current.requestsWithUsage,
                    unknownCacheRequests = current.unknownCacheRequests,
                    unknownPromptRequests = current.unknownPromptRequests
                ).forEach { line ->
                    CompressionTaskText(line, error = line.startsWith("上游 usage 数据异常"))
                }
            }
        }
    }
}

@Composable
internal fun CompressionSummaryDialog(
    summaryId: Long,
    volume: Volume,
    loadSummary: suspend (Long) -> VolumeSummary?,
    loadFreshness: suspend (Long) -> VolumeSummaryFreshness?,
    loadVersions: suspend (Long) -> List<VolumeSummary>,
    loadSession: suspend (Long?) -> VolumeCompressionSession?,
    onDismiss: () -> Unit,
    onConfirmed: (Long?) -> Unit,
    onSave: suspend (Long, String) -> Boolean,
    onRestore: suspend (Long) -> Boolean,
    onRecompress: (Long?) -> Unit
) {
    val scope = rememberCoroutineScope()
    var summary by remember { mutableStateOf<VolumeSummary?>(null) }
    var freshness by remember { mutableStateOf<VolumeSummaryFreshness?>(null) }
    var versions by remember { mutableStateOf<List<VolumeSummary>>(emptyList()) }
    var session by remember { mutableStateOf<VolumeCompressionSession?>(null) }
    var text by remember { mutableStateOf("") }
    var loaded by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var unsavedPrompt by remember { mutableStateOf(false) }
    var restoreTarget by remember { mutableStateOf<VolumeSummary?>(null) }

    LaunchedEffect(summaryId) {
        summary = loadSummary(summaryId)
        freshness = loadFreshness(summaryId)
        session = loadSession(summary?.compressionSessionId)
        versions = loadVersions(volume.id)
        text = summary?.effectiveContent ?: ""
        loaded = true
    }

    val current = summary ?: return
    val dirty = loaded && text != current.effectiveContent
    val missing = freshness?.missingChapterCount ?: 0
    val stale = freshness?.stale ?: false
    val usage = session
    val usageLines = if (usage == null) {
        listOf("真实用量：无记录")
    } else {
        compressionUsageLines(
            promptTokens = usage.promptTokens,
            completionTokens = usage.completionTokens,
            cachedTokens = usage.cachedTokens,
            requestCount = usage.actualRequestCount,
            requestsWithUsage = usage.requestsWithUsage,
            unknownCacheRequests = usage.unknownCacheRequests,
            unknownPromptRequests = usage.unknownPromptRequests
        )
    }

    fun closeWithGuard() {
        if (editing && dirty) unsavedPrompt = true else onDismiss()
    }

    fun saveAndExitEdit() {
        scope.launch {
            if (!dirty || onSave(current.id, text)) {
                summary = loadSummary(current.id)
                text = summary?.effectiveContent ?: text
                versions = loadVersions(volume.id)
                editing = false
            }
        }
    }

    val colors = bookDetailColors()
    BookDetailWorkspaceDialog(
        title = "整卷梗概",
        subtitle = volume.title,
        onDismissRequest = { closeWithGuard() },
        footer = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (editing) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CompressionSummaryButton(
                            label = "放弃",
                            onClick = {
                                text = current.effectiveContent
                                editing = false
                            },
                            modifier = Modifier.weight(1f)
                        )
                        CompressionSummaryButton(
                            label = "完成",
                            onClick = { saveAndExitEdit() },
                            modifier = Modifier.weight(1f),
                            primary = true
                        )
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CompressionSummaryButton(
                            label = "历史",
                            onClick = { showHistory = true },
                            modifier = Modifier.weight(1f)
                        )
                        CompressionSummaryButton(
                            label = "编辑",
                            onClick = {
                                text = current.effectiveContent
                                editing = true
                            },
                            modifier = Modifier.weight(1f)
                        )
                        CompressionSummaryButton(
                            label = "重试",
                            onClick = { onRecompress(current.compressionSessionId) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    CompressionSummaryButton(
                        label = "确认",
                        onClick = {
                            val sessionId = current.compressionSessionId
                            if (dirty) {
                                scope.launch { if (onSave(current.id, text)) onConfirmed(sessionId) }
                            } else {
                                onConfirmed(sessionId)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        primary = true
                    )
                }
            }
        }
    ) {
        // 元信息、正文与完整用量一起滚动，为窄屏和键盘弹出时保留阅读空间。
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            CompressionSummaryCard(
                title = if (current.userContent.isNotBlank()) "当前展示：你编辑的内容" else "当前展示：模型原文"
            ) {
                Text(
                    "来源：${CompressionSourceMode.label(current.sourceType)}",
                    color = colors.secondary, fontSize = 12.sp, lineHeight = 20.sp
                )
                Text(
                    "模型：${current.modelName.ifBlank { "未知" }}",
                    color = colors.secondary, fontSize = 12.sp, lineHeight = 20.sp
                )
                Text(
                    "参与 ${current.processedChapterCount}/${current.sourceChapterCount} 章 · " +
                        "生成于 ${formatTime(current.createdAt)}",
                    color = colors.secondary, fontSize = 12.sp, lineHeight = 20.sp
                )
            }
            if (stale || missing > 0) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.06f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.18f))
                ) {
                    Text(
                        buildString {
                            append("已过期：章节内容或目录已变化")
                            if (missing > 0) append("；缺失 $missing 章")
                        },
                        modifier = Modifier.padding(14.dp),
                        fontSize = 13.sp, lineHeight = 21.sp,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    if (editing) "编辑梗概" else "梗概正文",
                    color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold
                )
                if (editing) {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        modifier = Modifier.revealOnIme().fillMaxWidth().heightIn(min = 300.dp),
                        label = { Text("直接编辑生效内容") },
                        supportingText = { Text("点击「完成」保存本次编辑。", fontSize = 12.sp, lineHeight = 18.sp) },
                        minLines = 12,
                        shape = RoundedCornerShape(16.dp),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = colors.text, fontSize = 16.sp, lineHeight = 28.sp
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = colors.text,
                            unfocusedTextColor = colors.text,
                            cursorColor = colors.accent,
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = colors.divider,
                            focusedLabelColor = colors.accent,
                            unfocusedLabelColor = colors.secondary,
                            focusedSupportingTextColor = colors.secondary,
                            unfocusedSupportingTextColor = colors.secondary,
                            focusedContainerColor = colors.page,
                            unfocusedContainerColor = colors.page
                        )
                    )
                } else {
                    SelectionContainer {
                        Text(
                            current.effectiveContent,
                            modifier = Modifier.fillMaxWidth(),
                            color = colors.text, fontSize = 16.sp, lineHeight = 28.sp
                        )
                    }
                }
            }
            CompressionSummaryCard(title = "用量记录") {
                usageLines.forEach { line ->
                    Text(line, color = colors.secondary, fontSize = 12.sp, lineHeight = 20.sp)
                }
            }
        }
    }

    if (showHistory) {
        BookDetailWorkspaceDialog(
            title = "历史版本",
            subtitle = "${volume.title} · ${versions.size} 个版本",
            onDismissRequest = { showHistory = false },
            footer = {
                CompressionSummaryButton(
                    label = "关闭",
                    onClick = { showHistory = false },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        ) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (versions.isEmpty()) {
                    CompressionSummaryCard(title = "暂无历史版本") {
                        Text("生成的梗概版本会保留在这里。", color = colors.secondary, fontSize = 13.sp, lineHeight = 21.sp)
                    }
                } else {
                    versions.forEach { version ->
                        CompressionSummaryCard(
                            title = if (version.status == VolumeSummaryStatus.ACTIVE) "当前生效" else "归档版本"
                        ) {
                            Text(
                                formatTime(version.createdAt),
                                color = colors.secondary, fontSize = 12.sp, lineHeight = 20.sp
                            )
                            Text(
                                version.effectiveContent,
                                modifier = Modifier.fillMaxWidth(),
                                color = colors.text, fontSize = 14.sp, lineHeight = 23.sp,
                                maxLines = 3, overflow = TextOverflow.Ellipsis
                            )
                            HorizontalDivider(Modifier.padding(vertical = 4.dp), color = colors.divider)
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    "${version.processedChapterCount} 章 · " +
                                        (if (version.userContent.isNotBlank()) "含用户编辑" else "模型原文"),
                                    modifier = Modifier.weight(1f),
                                    color = colors.secondary, fontSize = 12.sp, lineHeight = 20.sp
                                )
                                if (version.status == VolumeSummaryStatus.ARCHIVED) {
                                    CompressionSummaryButton(
                                        label = "恢复",
                                        onClick = {
                                            showHistory = false
                                            restoreTarget = version
                                        }
                                    )
                                } else {
                                    Text("生效中", color = colors.accent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (restoreTarget != null) {
        AlertDialog(
            onDismissRequest = { restoreTarget = null },
            shape = RoundedCornerShape(20.dp),
            containerColor = overlayColor(colors.page),
            titleContentColor = colors.text,
            textContentColor = colors.text,
            tonalElevation = 0.dp,
            title = { Text("恢复这个历史版本？", fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(
                        "当前生效版本会转为归档。本次未保存的编辑将先尝试保存。",
                        color = colors.secondary, fontSize = 14.sp, lineHeight = 23.sp
                    )
                    restoreTarget?.let { target ->
                        CompressionSummaryCard(title = formatTime(target.createdAt)) {
                            Text(
                                "${target.processedChapterCount} 章 · " +
                                    (if (target.userContent.isNotBlank()) "含用户编辑" else "模型原文"),
                                color = colors.secondary, fontSize = 12.sp, lineHeight = 20.sp
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CompressionSummaryButton(
                        label = "取消",
                        onClick = { restoreTarget = null },
                        modifier = Modifier.weight(1f)
                    )
                    CompressionSummaryButton(
                        label = "恢复",
                        onClick = {
                            val target = restoreTarget
                            restoreTarget = null
                            scope.launch {
                                if (dirty) {
                                    onSave(current.id, text)
                                }
                                if (target != null && onRestore(target.id)) {
                                    summary = loadSummary(target.id)
                                    freshness = loadFreshness(target.id)
                                    versions = loadVersions(volume.id)
                                    text = summary?.effectiveContent ?: ""
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                        primary = true
                    )
                }
            }
        )
    }

    if (unsavedPrompt) {
        AlertDialog(
            onDismissRequest = { unsavedPrompt = false },
            shape = RoundedCornerShape(20.dp),
            containerColor = overlayColor(colors.page),
            titleContentColor = colors.text,
            textContentColor = colors.text,
            tonalElevation = 0.dp,
            title = { Text("有未保存的编辑", fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                Text("直接关闭将丢失本次编辑，是否先保存？", color = colors.secondary, fontSize = 14.sp, lineHeight = 23.sp)
            },
            confirmButton = {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompressionSummaryButton(
                        label = "保存并关闭",
                        onClick = {
                            scope.launch {
                                onSave(current.id, text)
                                unsavedPrompt = false
                                onDismiss()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        primary = true
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CompressionSummaryButton(
                            label = "放弃编辑",
                            onClick = {
                                unsavedPrompt = false
                                onDismiss()
                            },
                            modifier = Modifier.weight(1f)
                        )
                        CompressionSummaryButton(
                            label = "继续编辑",
                            onClick = { unsavedPrompt = false },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        )
    }
}

@Composable
private fun CompressionSummaryCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = bookDetailColors()
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.page,
        contentColor = colors.text,
        border = uiBorderStroke(1.dp, colors.divider)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, color = colors.accent, fontSize = 13.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
private fun CompressionSummaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false
) {
    val colors = bookDetailColors()
    val buttonModifier = modifier.heightIn(min = 48.dp)
    val padding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)
    if (primary) {
        Button(
            onClick = onClick,
            modifier = buttonModifier,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.accent,
                contentColor = appColors.onAccent
            ),
            contentPadding = padding
        ) {
            Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        }
    } else {
        OutlinedButton(
            onClick = onClick,
            modifier = buttonModifier,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.text),
            border = uiBorderStroke(1.dp, colors.divider),
            contentPadding = padding
        ) {
            Text(label, fontSize = 14.sp, textAlign = TextAlign.Center)
        }
    }
}

private fun phaseLabel(session: VolumeCompressionSession): String = when (session.phaseEnumValue) {
    VolumeCompressionPhase.QUEUED -> "排队等待中"
    VolumeCompressionPhase.READING -> "正在读取章节"
    VolumeCompressionPhase.EXTRACTING -> "正在分批提取"
    VolumeCompressionPhase.MERGING -> "正在整合全卷"
    VolumeCompressionPhase.AWAITING_CONFIRMATION -> "等待确认候选"
    VolumeCompressionPhase.DONE -> when (session.statusEnumValue) {
        VolumeCompressionStatus.COMPLETED -> "已完成"
        VolumeCompressionStatus.CANCELLED -> "已取消"
        VolumeCompressionStatus.FAILED -> interruptedLabel(session)
        else -> "已结束"
    }
    else -> "进行中"
}

private fun interruptedLabel(session: VolumeCompressionSession): String =
    if (session.errorKind == VolumeCompressionErrorKind.INTERRUPTED) "已中断，可恢复" else "已失败"

private fun formatTime(millis: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(millis))

/** 配置弹窗里的单选项行；与来源选项保持同一种交互 */
@Composable
private fun ConfigRadioRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

/**
 * 压缩任务的真实用量展示：原始 Token 与命中率状态分开呈现。
 * 未知（供应商未提供）与明确 0 必须区分；分母缺失时不计算百分比。
 */
private fun compressionUsageLines(
    promptTokens: Int,
    completionTokens: Int,
    cachedTokens: Int,
    requestCount: Int,
    requestsWithUsage: Int,
    unknownCacheRequests: Int,
    unknownPromptRequests: Int
): List<String> {
    val rate = CacheRateCalculator.ofAggregate(
        promptTokens = promptTokens,
        cachedTokens = cachedTokens,
        requestCount = requestCount,
        requestsWithUsage = requestsWithUsage,
        unknownCacheRequests = unknownCacheRequests,
        unknownPromptRequests = unknownPromptRequests
    )
    val promptText = when {
        unknownPromptRequests <= 0 -> promptTokens.toString()
        promptTokens > 0 -> "$promptTokens（另有 $unknownPromptRequests 次未提供）"
        else -> "未知（$unknownPromptRequests 次未提供）"
    }
    val completionText = if (requestsWithUsage < requestCount) {
        "$completionTokens（另有 ${requestCount - requestsWithUsage} 次未提供）"
    } else {
        completionTokens.toString()
    }
    val cachedText = when {
        unknownCacheRequests <= 0 -> cachedTokens.toString()
        cachedTokens > 0 -> "$cachedTokens（另有 $unknownCacheRequests 次未提供）"
        else -> "未知（$unknownCacheRequests 次未提供）"
    }
    val rateText = when (rate.state) {
        CacheRateState.NO_REQUEST -> "缓存命中率：—"
        CacheRateState.UNKNOWN -> "缓存命中率：暂无供应商数据"
        CacheRateState.INCOMPLETE -> "缓存命中率：统计口径不完整"
        CacheRateState.ANOMALY ->
            "上游 usage 数据异常（缓存读取 $cachedTokens / 总输入 $promptTokens）"
        CacheRateState.ZERO, CacheRateState.HIT ->
            "缓存命中率：${rate.percent}%（缓存读取 $cachedTokens / 总输入 $promptTokens）"
    }
    return buildList {
        add("真实用量：输入 $promptText · 输出 $completionText · 缓存读取 $cachedText")
        add("$rateText · 请求 $requestCount 次")
        if (requestsWithUsage < requestCount) {
            add("其中 ${requestCount - requestsWithUsage} 次未返回用量，未虚报 Token")
        }
    }
}
