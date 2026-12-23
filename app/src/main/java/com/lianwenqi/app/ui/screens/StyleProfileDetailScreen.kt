package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.theme.surfaceElevation
import com.lianwenqi.app.ui.theme.uiBorderStroke
import com.lianwenqi.app.ui.components.revealOnIme
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lianwenqi.app.AppContainer
import com.lianwenqi.app.data.entity.StyleProfile
import com.lianwenqi.app.ui.components.DeleteConfirmDialog
import com.lianwenqi.app.data.style.StyleAnalysis
import com.lianwenqi.app.data.style.StyleAnalysisCodec
import com.lianwenqi.app.data.style.StyleAnalysisEditor
import com.lianwenqi.app.data.style.StyleAnalysisField
import com.lianwenqi.app.data.style.StyleAnalysisForm
import com.lianwenqi.app.data.style.StyleAnalysisParseResult
import com.lianwenqi.app.data.style.StyleProfileSummary
import com.lianwenqi.app.data.style.StyleProfileSummaryReader
import com.lianwenqi.app.data.style.StyleUpdateResult
import com.lianwenqi.app.data.style.SUPPORTED_STYLE_ANALYSIS_VERSIONS
import com.lianwenqi.app.ui.appViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 详情页读取状态 */
sealed interface StyleProfileDetailState {
    data object Loading : StyleProfileDetailState
    data class Loaded(
        val profile: StyleProfile,
        val summary: StyleProfileSummary,
        /** 能被当前协议版本完整解析时给出；否则只能按原始数据只读展示 */
        val analysis: StyleAnalysis?,
        val boundBookCount: Int
    ) : StyleProfileDetailState

    data object NotFound : StyleProfileDetailState
    data class Failed(val message: String) : StyleProfileDetailState
}

/** 保存状态：失败时界面保持编辑内容，允许原地重试 */
sealed interface StyleProfileSavePhase {
    data object Idle : StyleProfileSavePhase
    data object Saving : StyleProfileSavePhase
    data class Failed(val message: String) : StyleProfileSavePhase
    data object Saved : StyleProfileSavePhase
}

/** 删除状态：成功后才返回列表，失败时保留当前档案并显示错误 */
sealed interface StyleProfileDeletePhase {
    data object Idle : StyleProfileDeletePhase
    data object Deleting : StyleProfileDeletePhase
    data class Failed(val message: String) : StyleProfileDeletePhase
    data object Deleted : StyleProfileDeletePhase
}

/**
 * 文风档案详情：读取真实档案、结构化编辑与删除。
 *
 * 只通过 [com.lianwenqi.app.data.StyleRepository] 读写；打开页面不会重新调用模型分析，
 * 也不会改写已保存内容。分析结果版本无法识别时仅允许修改名称，原始 JSON 原样保留。
 */
class StyleProfileDetailViewModel(
    container: AppContainer,
    private val profileId: Long
) : ViewModel() {

    private val repository = container.styleRepository
    private val updater = container.styleProfileUpdater
    private val prefs = container.prefs

    private val _state = MutableStateFlow<StyleProfileDetailState>(StyleProfileDetailState.Loading)
    val state: StateFlow<StyleProfileDetailState> = _state.asStateFlow()

    private val _editing = MutableStateFlow(false)
    val editing: StateFlow<Boolean> = _editing.asStateFlow()

    private val _name = MutableStateFlow("")
    val name: StateFlow<String> = _name.asStateFlow()

    private val _form = MutableStateFlow(StyleAnalysisForm())
    val form: StateFlow<StyleAnalysisForm> = _form.asStateFlow()

    private val _savePhase = MutableStateFlow<StyleProfileSavePhase>(StyleProfileSavePhase.Idle)
    val savePhase: StateFlow<StyleProfileSavePhase> = _savePhase.asStateFlow()

    private val _showDeleteConfirm = MutableStateFlow(false)
    val showDeleteConfirm: StateFlow<Boolean> = _showDeleteConfirm.asStateFlow()

    private val _deletePhase = MutableStateFlow<StyleProfileDeletePhase>(StyleProfileDeletePhase.Idle)
    val deletePhase: StateFlow<StyleProfileDeletePhase> = _deletePhase.asStateFlow()

    private val _unknownFieldAck = MutableStateFlow(false)
    val unknownFieldAck: StateFlow<Boolean> = _unknownFieldAck.asStateFlow()

    /** 分析结果是否收起：从偏好恢复，切换后立即写回，下次进入保持上次选择 */
    private val _analysisCollapsed = MutableStateFlow(false)
    val analysisCollapsed: StateFlow<Boolean> = _analysisCollapsed.asStateFlow()

    init {
        viewModelScope.launch {
            prefs.styleAnalysisCollapsed.collect { _analysisCollapsed.value = it }
        }
        load()
    }

    fun toggleAnalysisCollapsed() {
        val next = !_analysisCollapsed.value
        _analysisCollapsed.value = next
        viewModelScope.launch { prefs.setStyleAnalysisCollapsed(next) }
    }

    fun load() {
        _state.value = StyleProfileDetailState.Loading
        viewModelScope.launch {
            try {
                val profile = repository.getProfile(profileId)
                if (profile == null) {
                    _state.value = StyleProfileDetailState.NotFound
                    return@launch
                }
                _state.value = StyleProfileDetailState.Loaded(
                    profile = profile,
                    summary = StyleProfileSummaryReader.read(profile),
                    analysis = decodeAnalysis(profile),
                    boundBookCount = repository.boundBookCount(profile.id)
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = StyleProfileDetailState.Failed(
                    "读取文风档案失败：${e.message ?: "未知错误"}"
                )
            }
        }
    }

    fun startEditing() {
        val loaded = _state.value as? StyleProfileDetailState.Loaded ?: return
        _name.value = loaded.profile.name
        _form.value = loaded.analysis?.let { StyleAnalysisEditor.toForm(it) } ?: StyleAnalysisForm()
        _unknownFieldAck.value = false
        _savePhase.value = StyleProfileSavePhase.Idle
        _editing.value = true
    }

    fun cancelEditing() {
        val loaded = _state.value as? StyleProfileDetailState.Loaded ?: return
        _editing.value = false
        _savePhase.value = StyleProfileSavePhase.Idle
        _name.value = loaded.profile.name
        _form.value = loaded.analysis?.let { StyleAnalysisEditor.toForm(it) } ?: StyleAnalysisForm()
        _unknownFieldAck.value = false
    }

    fun updateName(value: String) {
        _name.value = value
    }

    fun updateField(field: StyleAnalysisField, value: String) {
        _form.value = StyleAnalysisEditor.update(_form.value, field, value)
    }

    fun setUnknownFieldAck(value: Boolean) {
        _unknownFieldAck.value = value
    }

    /** 保存：分析结果无法识别时只改名称，原始 analysisJson 保持不动 */
    fun save() {
        val loaded = _state.value as? StyleProfileDetailState.Loaded ?: return
        if (_savePhase.value == StyleProfileSavePhase.Saving) return
        if (_savePhase.value == StyleProfileSavePhase.Saved && !_editing.value) return
        val analysis = loaded.analysis?.let {
            StyleAnalysisEditor.toAnalysis(_form.value, it)
        }
        _savePhase.value = StyleProfileSavePhase.Saving
        viewModelScope.launch {
            when (
                val result = updater.update(
                    profile = loaded.profile,
                    name = _name.value,
                    analysis = analysis,
                    confirmUnknownFieldRemoval = _unknownFieldAck.value
                )
            ) {
                is StyleUpdateResult.Success -> {
                    val saved = result.profile
                    val freshAnalysis = decodeAnalysis(saved)
                    _state.value = StyleProfileDetailState.Loaded(
                        profile = saved,
                        summary = StyleProfileSummaryReader.read(saved),
                        analysis = freshAnalysis,
                        boundBookCount = loaded.boundBookCount
                    )
                    _name.value = saved.name
                    _form.value = freshAnalysis?.let { StyleAnalysisEditor.toForm(it) }
                        ?: StyleAnalysisForm()
                    _unknownFieldAck.value = false
                    _editing.value = false
                    _savePhase.value = StyleProfileSavePhase.Saved
                }
                StyleUpdateResult.DuplicateName -> {
                    _savePhase.value = StyleProfileSavePhase.Failed("已存在同名文风档案，请修改名称后重试")
                }
                is StyleUpdateResult.Invalid -> {
                    _savePhase.value = StyleProfileSavePhase.Failed(result.message)
                }
                is StyleUpdateResult.Failure -> {
                    _savePhase.value = StyleProfileSavePhase.Failed(result.message)
                }
            }
        }
    }

    fun requestDelete() {
        _deletePhase.value = StyleProfileDeletePhase.Idle
        _showDeleteConfirm.value = true
    }

    fun dismissDelete() {
        if (_deletePhase.value == StyleProfileDeletePhase.Deleting) return
        _showDeleteConfirm.value = false
        _deletePhase.value = StyleProfileDeletePhase.Idle
    }

    fun confirmDelete() {
        if (_deletePhase.value == StyleProfileDeletePhase.Deleting) return
        _deletePhase.value = StyleProfileDeletePhase.Deleting
        viewModelScope.launch {
            try {
                // Repository 在同一事务内先解绑书籍（styleId = 0）再删除档案
                repository.deleteProfile(profileId)
                _showDeleteConfirm.value = false
                _deletePhase.value = StyleProfileDeletePhase.Deleted
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _deletePhase.value = StyleProfileDeletePhase.Failed(
                    "删除失败：${e.message ?: "未知错误"}"
                )
            }
        }
    }

    private fun decodeAnalysis(profile: StyleProfile): StyleAnalysis? =
        (StyleAnalysisCodec.parse(profile.analysisJson) as? StyleAnalysisParseResult.Success)?.analysis
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StyleProfileDetailScreen(
    profileId: Long,
    onBack: () -> Unit,
    onOpenTags: (Long) -> Unit = {},
    onOpenSamples: (Long) -> Unit = {}
) {
    val vm = appViewModel(key = "style-profile-$profileId") {
        StyleProfileDetailViewModel(it, profileId)
    }
    val state by vm.state.collectAsState()
    val editing by vm.editing.collectAsState()
    val name by vm.name.collectAsState()
    val form by vm.form.collectAsState()
    val savePhase by vm.savePhase.collectAsState()
    val deletePhase by vm.deletePhase.collectAsState()
    val showDelete by vm.showDeleteConfirm.collectAsState()
    val unknownAck by vm.unknownFieldAck.collectAsState()
    val analysisCollapsed by vm.analysisCollapsed.collectAsState()

    LaunchedEffect(deletePhase) {
        if (deletePhase == StyleProfileDeletePhase.Deleted) onBack()
    }

    val loaded = state as? StyleProfileDetailState.Loaded
    val title = loaded?.profile?.name ?: "文风档案"
    val palette = rememberStyleSettingsPalette()

    Scaffold(
        containerColor = palette.page,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = palette.title,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = palette.title)
                    }
                },
                actions = {
                    if (loaded != null) {
                        if (editing) {
                            TextButton(onClick = vm::cancelEditing) {
                                Text("取消", color = palette.accent, fontSize = 12.sp)
                            }
                        } else {
                            IconButton(onClick = vm::startEditing) {
                                Icon(Icons.Filled.Edit, contentDescription = "编辑", tint = palette.accent)
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = palette.page,
                    titleContentColor = palette.title,
                    navigationIconContentColor = palette.title,
                    actionIconContentColor = palette.accent
                )
            )
        }
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (val current = state) {
                StyleProfileDetailState.Loading -> {
                    CircularProgressIndicator(
                        Modifier.align(Alignment.Center),
                        color = palette.accent,
                        strokeWidth = 2.5.dp
                    )
                }

                StyleProfileDetailState.NotFound -> {
                    Column(
                        Modifier
                            .align(Alignment.Center)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            "文风档案不存在或已被删除",
                            color = palette.title,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = onBack,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent)
                        ) {
                            Text("返回档案列表", fontSize = 12.sp)
                        }
                    }
                }

                is StyleProfileDetailState.Failed -> {
                    Column(
                        Modifier
                            .align(Alignment.Center)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            current.message,
                            color = palette.title,
                            fontSize = 12.sp,
                            lineHeight = 18.sp
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = vm::load,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent)
                        ) { Text("重新读取", fontSize = 12.sp) }
                    }
                }

                is StyleProfileDetailState.Loaded -> {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 24.dp)
                    ) {
                        StyleProfileHeader(
                            loaded = current,
                            editing = editing,
                            name = name,
                            onNameChange = vm::updateName,
                            saved = savePhase == StyleProfileSavePhase.Saved,
                            palette = palette
                        )

                        if (!current.summary.recognizable) {
                            Spacer(Modifier.height(12.dp))
                            StyleProfileCompatibilityNotice(summary = current.summary, palette = palette)
                        }

                        Spacer(Modifier.height(16.dp))

                        if (editing && current.analysis != null) {
                            StyleAnalysisEditForm(
                                form = form,
                                onFieldChange = vm::updateField,
                                unknownFields = current.summary.unknownFields,
                                unknownAck = unknownAck,
                                onUnknownAckChange = vm::setUnknownFieldAck,
                                palette = palette
                            )
                        } else {
                            StyleProfileReadonlyContent(
                                loaded = current,
                                collapsed = analysisCollapsed,
                                onToggleCollapsed = vm::toggleAnalysisCollapsed,
                                palette = palette
                            )
                            if (editing) {
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    "当前档案的分析结果版本无法识别，仅支持修改名称；分析内容保持原样。",
                                    color = palette.secondary,
                                    fontSize = 11.sp,
                                    lineHeight = 17.sp
                                )
                            }
                        }

                        if (editing) {
                            val failure = savePhase as? StyleProfileSavePhase.Failed
                            if (failure != null) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    failure.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            Surface(shape = RoundedCornerShape(12.dp), color = palette.tile) {
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TextButton(
                                        onClick = vm::cancelEditing,
                                        enabled = savePhase != StyleProfileSavePhase.Saving
                                    ) { Text("取消", color = palette.secondary, fontSize = 12.sp) }
                                    Spacer(Modifier.weight(1f))
                                    Button(
                                        onClick = vm::save,
                                        enabled = savePhase != StyleProfileSavePhase.Saving,
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent)
                                    ) {
                                        Text(
                                            if (savePhase == StyleProfileSavePhase.Saving) "正在保存…" else "保存",
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }
                            Text(
                                "保存只更新本档案，不会重新调用模型，也不会影响已有生成内容。",
                                color = palette.secondary,
                                fontSize = 10.sp,
                                lineHeight = 16.sp
                            )
                        } else {
                            Spacer(Modifier.height(20.dp))
                            StyleProfileTagEntry(
                                title = "专属标签库",
                                subtitle = "管理本档案的标签；AI 分析样本时只能新增，不会修改或删除",
                                palette = palette,
                                onClick = { onOpenTags(current.profile.id) }
                            )
                            Spacer(Modifier.height(8.dp))
                            StyleProfileTagEntry(
                                title = "文风样本",
                                subtitle = "导入、绑定 / 解绑样本，按片段分析标签；未绑定样本不参与文风检索",
                                palette = palette,
                                onClick = { onOpenSamples(current.profile.id) }
                            )
                            Spacer(Modifier.height(24.dp))
                            HorizontalDivider(color = palette.border)
                            Spacer(Modifier.height(16.dp))
                            OutlinedButton(
                                onClick = vm::requestDelete,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                                shape = RoundedCornerShape(10.dp),
                                border = uiBorderStroke(1.dp, palette.border),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                            ) {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("删除档案", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDelete && loaded != null) {
        StyleProfileDeleteDialog(
            profileName = loaded.profile.name,
            boundBookCount = loaded.boundBookCount,
            deleting = deletePhase == StyleProfileDeletePhase.Deleting,
            error = (deletePhase as? StyleProfileDeletePhase.Failed)?.message,
            palette = palette,
            onConfirm = vm::confirmDelete,
            onDismiss = vm::dismissDelete
        )
    }
}

@Composable
private fun StyleProfileHeader(
    loaded: StyleProfileDetailState.Loaded,
    editing: Boolean,
    name: String,
    onNameChange: (String) -> Unit,
    saved: Boolean,
    palette: StyleSettingsPalette
) {
    val shape = RoundedCornerShape(16.dp)
    Surface(
        modifier = Modifier.fillMaxWidth().shadow(surfaceElevation(2.dp), shape),
        shape = shape,
        color = palette.card,
        border = uiBorderStroke(1.dp, palette.border)
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StyleDetailIcon(Icons.AutoMirrored.Outlined.MenuBook, palette, large = true)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    if (editing) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = onNameChange,
                            label = { Text("档案名称", fontSize = 11.sp) },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            colors = styleDetailFieldColors(palette),
                            modifier = Modifier.revealOnIme().fillMaxWidth()
                        )
                    } else {
                        Text(
                            loaded.profile.name,
                            color = palette.title,
                            fontSize = 17.sp,
                            lineHeight = 24.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text("专属文风档案", color = palette.secondary, fontSize = 11.sp, lineHeight = 16.sp)
                }
                if (saved && !editing) StyleDetailBadge("已保存", palette)
            }
            HorizontalDivider(color = palette.border)
            Text(metaLine(loaded.summary), color = palette.secondary, fontSize = 11.sp, lineHeight = 17.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Outlined.Info, null, Modifier.size(14.dp), tint = palette.secondary)
                Text(timeLine(loaded.profile), color = palette.secondary, fontSize = 10.sp, lineHeight = 15.sp)
            }
            if (loaded.boundBookCount > 0) {
                StyleDetailBadge("已绑定 ${loaded.boundBookCount} 本书", palette)
            }
        }
    }
}

/** 分析结果无法识别 / 版本不支持时的提示：保留原始数据，不做猜测性改写 */
@Composable
private fun StyleProfileCompatibilityNotice(summary: StyleProfileSummary, palette: StyleSettingsPalette) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = palette.tile,
        border = uiBorderStroke(1.dp, palette.border)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(Icons.Outlined.Info, null, Modifier.size(18.dp), tint = palette.accent)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    when {
                        summary.schemaVersion == null -> "无法识别该档案的分析结果"
                        summary.schemaVersion !in SUPPORTED_STYLE_ANALYSIS_VERSIONS ->
                            "分析结果版本 ${summary.schemaVersion} 暂不支持"
                        else -> "分析结果不完整或格式不受支持"
                    },
                    color = palette.title,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "部分内容可能无法显示或编辑。原始分析数据会原样保留，不会被自动改写。",
                    color = palette.secondary,
                    fontSize = 11.sp,
                    lineHeight = 17.sp
                )
            }
        }
    }
}

/** 只读展示：名称以外不修改任何已保存内容 */
@Composable
private fun StyleProfileReadonlyContent(
    loaded: StyleProfileDetailState.Loaded,
    collapsed: Boolean,
    onToggleCollapsed: () -> Unit,
    palette: StyleSettingsPalette
) {
    val analysis = loaded.analysis
    var showRaw by remember(loaded.profile.id) { mutableStateOf(false) }

    if (analysis == null) {
        StyleDetailOverview(
            overview = loaded.summary.overview ?: "暂无概述",
            palette = palette,
            empty = loaded.summary.overview == null
        )
        StyleDetailInlineAction(
            text = if (showRaw) "收起原始分析数据" else "查看原始分析数据",
            palette = palette,
            onClick = { showRaw = !showRaw }
        )
        if (showRaw) StyleRawAnalysis(loaded.profile.analysisJson, palette)
        return
    }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("文风分析结果", color = palette.title, fontSize = 14.sp, lineHeight = 21.sp,
                fontWeight = FontWeight.SemiBold)
            Text("基于档案样本提炼的写作特征", color = palette.secondary, fontSize = 11.sp, lineHeight = 16.sp)
        }
        StyleDetailInlineAction(
            text = if (collapsed) "展开" else "收起",
            palette = palette,
            onClick = onToggleCollapsed
        )
    }

    if (!collapsed) {
        Spacer(Modifier.height(10.dp))
        StyleDetailOverview(analysis.overview, palette)
        analysisSections(analysis).forEach { section ->
            Spacer(Modifier.height(10.dp))
            StyleDetailSection(title = section.label, items = section.items, palette = palette)
        }
        Spacer(Modifier.height(10.dp))
        StyleDetailSection(
            title = "证据与可信度",
            items = analysis.evidenceAndConfidence.map { evidence ->
                "${analysisDimensionLabel(evidence.dimension)}｜" +
                    "${analysisEvidenceConfidenceLabel(evidence)}：${evidence.evidence}"
            },
            palette = palette
        )
        if (analysis.evidenceAndConfidence.isEmpty()) {
            Text("该档案没有保存证据说明。", color = palette.secondary, fontSize = 10.sp,
                lineHeight = 16.sp, modifier = Modifier.padding(start = 4.dp, top = 2.dp))
        }
    }
}

@Composable
private fun StyleDetailOverview(overview: String, palette: StyleSettingsPalette, empty: Boolean = false) {
    val shape = RoundedCornerShape(14.dp)
    Surface(
        modifier = Modifier.fillMaxWidth().shadow(surfaceElevation(1.dp), shape),
        shape = shape,
        color = palette.card,
        border = uiBorderStroke(1.dp, palette.border)
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StyleDetailIcon(Icons.Outlined.Description, palette)
                Text("整体风格", color = palette.title, fontSize = 13.sp, lineHeight = 19.sp,
                    fontWeight = FontWeight.SemiBold)
            }
            Text(overview, color = if (empty) palette.secondary else palette.title,
                fontSize = 12.sp, lineHeight = 21.sp)
        }
    }
}

@Composable
private fun StyleRawAnalysis(raw: String, palette: StyleSettingsPalette) {
    val shape = RoundedCornerShape(12.dp)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        color = palette.card,
        border = uiBorderStroke(1.dp, palette.border)
    ) {
        SelectionContainer {
            Text(raw, color = palette.secondary, fontSize = 10.sp, lineHeight = 16.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState()).padding(12.dp))
        }
    }
}

@Composable
private fun StyleDetailInlineAction(text: String, palette: StyleSettingsPalette, onClick: () -> Unit) {
    TextButton(onClick = onClick, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 6.dp)) {
        Text(text, color = palette.accent, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun StyleDetailSection(title: String, items: List<String>, palette: StyleSettingsPalette) {
    val shape = RoundedCornerShape(14.dp)
    Surface(
        modifier = Modifier.fillMaxWidth().shadow(surfaceElevation(1.dp), shape),
        shape = shape,
        color = palette.card,
        border = uiBorderStroke(1.dp, palette.border)
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text(title, color = palette.title, fontSize = 13.sp, lineHeight = 19.sp,
                fontWeight = FontWeight.SemiBold)
            HorizontalDivider(color = palette.border)
            if (items.isEmpty()) {
                Text("暂无内容", color = palette.secondary, fontSize = 11.sp, lineHeight = 17.sp)
            } else {
                items.forEach { item ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                        Box(
                            Modifier.padding(top = 7.dp).size(5.dp)
                                .background(palette.accent, RoundedCornerShape(50))
                        )
                        Text(item, color = palette.title, fontSize = 12.sp, lineHeight = 20.sp)
                    }
                }
            }
        }
    }
}

/** 结构化编辑：只编辑可与 F4 协议对应的文本字段，证据与版本保持不变 */
@Composable
private fun StyleAnalysisEditForm(
    form: StyleAnalysisForm,
    onFieldChange: (StyleAnalysisField, String) -> Unit,
    unknownFields: List<String>,
    unknownAck: Boolean,
    onUnknownAckChange: (Boolean) -> Unit,
    palette: StyleSettingsPalette
) {
    val shape = RoundedCornerShape(16.dp)
    Surface(
        modifier = Modifier.fillMaxWidth().shadow(surfaceElevation(2.dp), shape),
        shape = shape,
        color = palette.card,
        border = uiBorderStroke(1.dp, palette.border)
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("编辑分析内容", color = palette.title, fontSize = 15.sp, lineHeight = 22.sp,
                fontWeight = FontWeight.SemiBold)
            Text(
                "结构化字段按条编辑，${StyleAnalysisEditor.ITEMS_HINT}。保存前会按当前分析协议校验。",
                color = palette.secondary, fontSize = 11.sp, lineHeight = 17.sp
            )
            HorizontalDivider(color = palette.border)
            FormTextField("整体风格", form.overview, palette, minLines = 3) {
                onFieldChange(StyleAnalysisField.OVERVIEW, it)
            }
            FormTextField("叙述方式", form.narration, palette) { onFieldChange(StyleAnalysisField.NARRATION, it) }
            FormTextField("句式与节奏", form.sentenceRhythm, palette) {
                onFieldChange(StyleAnalysisField.SENTENCE_RHYTHM, it)
            }
            FormTextField("词汇与表达", form.diction, palette) { onFieldChange(StyleAnalysisField.DICTION, it) }
            FormTextField("描写方法", form.description, palette) { onFieldChange(StyleAnalysisField.DESCRIPTION, it) }
            FormTextField("段落组织", form.paragraphStructure, palette) {
                onFieldChange(StyleAnalysisField.PARAGRAPH_STRUCTURE, it)
            }
            FormTextField("对话特征", form.dialogue, palette) { onFieldChange(StyleAnalysisField.DIALOGUE, it) }
            FormTextField("情绪表达", form.emotion, palette) { onFieldChange(StyleAnalysisField.EMOTION, it) }
            FormTextField("场景与叙事衔接", form.transition, palette) {
                onFieldChange(StyleAnalysisField.TRANSITION, it)
            }
            FormTextField("可执行的仿写指导", form.writingGuidelines, palette) {
                onFieldChange(StyleAnalysisField.GUIDELINES, it)
            }
            FormTextField("应避免的写法", form.avoidances, palette) {
                onFieldChange(StyleAnalysisField.AVOIDANCES, it)
            }
            Text("证据与可信度沿用原档案，不会被本次编辑修改。",
                color = palette.secondary, fontSize = 10.sp, lineHeight = 16.sp)
            if (unknownFields.isNotEmpty()) {
                Surface(shape = RoundedCornerShape(10.dp), color = palette.tile) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("档案包含当前版本未识别的字段：${unknownFields.joinToString("、")}",
                            color = palette.title, fontSize = 11.sp, lineHeight = 17.sp)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clickable { onUnknownAckChange(!unknownAck) }
                        ) {
                            Checkbox(checked = unknownAck, onCheckedChange = onUnknownAckChange)
                            Text("我已了解保存分析内容会移除上述字段",
                                color = palette.title, fontSize = 11.sp, lineHeight = 17.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FormTextField(
    label: String,
    value: String,
    palette: StyleSettingsPalette,
    minLines: Int = 2,
    onValueChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, fontSize = 11.sp) },
        minLines = minLines,
        maxLines = 12,
        shape = RoundedCornerShape(10.dp),
        colors = styleDetailFieldColors(palette),
        textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp, lineHeight = 19.sp),
        modifier = Modifier.revealOnIme().fillMaxWidth()
    )
}

@Composable
private fun StyleProfileTagEntry(
    title: String,
    subtitle: String,
    palette: StyleSettingsPalette,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    Surface(
        modifier = Modifier.fillMaxWidth().shadow(surfaceElevation(1.dp), shape).clip(shape).clickable(onClick = onClick),
        shape = shape,
        color = palette.card,
        border = uiBorderStroke(1.dp, palette.border)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            StyleDetailIcon(
                if (title == "专属标签库") Icons.AutoMirrored.Outlined.MenuBook else Icons.Outlined.Description,
                palette
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, color = palette.title, fontSize = 13.sp, lineHeight = 19.sp,
                    fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = palette.secondary, fontSize = 10.sp, lineHeight = 16.sp)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "进入$title",
                Modifier.size(20.dp), tint = palette.accent)
        }
    }
}

@Composable
private fun StyleDetailIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    palette: StyleSettingsPalette,
    large: Boolean = false
) {
    val size = if (large) 50.dp else 38.dp
    Box(
        Modifier.size(size).clip(RoundedCornerShape(if (large) 14.dp else 10.dp)).background(palette.tile),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, Modifier.size(if (large) 25.dp else 19.dp), tint = palette.accent)
    }
}

@Composable
private fun StyleDetailBadge(text: String, palette: StyleSettingsPalette) {
    Surface(shape = RoundedCornerShape(6.dp), color = palette.tile) {
        Text(text, color = palette.accent, fontSize = 10.sp, lineHeight = 15.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
    }
}

@Composable
private fun styleDetailFieldColors(palette: StyleSettingsPalette) = OutlinedTextFieldDefaults.colors(
    focusedTextColor = palette.title,
    unfocusedTextColor = palette.title,
    focusedBorderColor = palette.accent,
    unfocusedBorderColor = palette.border,
    focusedLabelColor = palette.accent,
    unfocusedLabelColor = palette.secondary,
    cursorColor = palette.accent
)

@Composable
private fun StyleProfileDeleteDialog(
    profileName: String,
    boundBookCount: Int,
    deleting: Boolean,
    error: String?,
    palette: StyleSettingsPalette,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    DeleteConfirmDialog(
        type = "文风档案",
        name = profileName,
        onDismiss = { if (!deleting) onDismiss() },
        onConfirm = onConfirm,
        note = when {
            error != null -> error
            boundBookCount > 0 ->
                "删除后不可恢复。有 $boundBookCount 本书绑定了该档案，删除后将一并解除绑定（不会删除书籍或改动其他数据）。"
            else -> "删除后不可恢复。"
        },
        noteColor = if (error != null) MaterialTheme.colorScheme.error else palette.secondary,
        confirmLabel = if (deleting) "正在删除…" else "删除",
        confirmEnabled = !deleting
    )
}

private fun metaLine(summary: StyleProfileSummary): String {
    val parts = mutableListOf<String>()
    parts += summary.sourceLabel
    if (summary.modelName.isNotBlank()) parts += summary.modelName
    if (summary.analyzedSamples != null && summary.includedChars != null) {
        val strategy = summary.strategyLabel?.let { "（$it）" } ?: ""
        parts += "分析 ${summary.analyzedSamples} 个样本 / ${summary.includedChars} 字符$strategy"
    }
    return parts.joinToString(" · ")
}

private fun timeLine(profile: StyleProfile): String {
    val updated = formatStyleTimestamp(profile.updatedAt)
    return if (profile.updatedAt > profile.createdAt) {
        "创建于 ${formatStyleTimestamp(profile.createdAt)} · 更新于 $updated"
    } else {
        "创建于 $updated"
    }
}

/** 档案时间展示格式（与项目其他页面一致） */
internal fun formatStyleTimestamp(millis: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(millis))
