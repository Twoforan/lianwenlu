package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.data.LayoutMode
import com.lianwenqi.app.ui.LocalWindowLayout
import androidx.compose.runtime.saveable.rememberSaveable

import com.lianwenqi.app.ui.theme.frostedBackdrop
import com.lianwenqi.app.ui.theme.overlayColor
import com.lianwenqi.app.ui.theme.surfaceElevation
import com.lianwenqi.app.ui.theme.decorativeBorder
import com.lianwenqi.app.ui.theme.uiBorder
import com.lianwenqi.app.ui.theme.uiBorderStroke
import com.lianwenqi.app.ui.components.revealOnIme
import android.net.Uri
import android.widget.Toast

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.material.icons.outlined.Hexagon
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Article
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.CardDefaults
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.ui.theme.AppPalette
import com.lianwenqi.app.AppContainer
import com.lianwenqi.app.R
import com.lianwenqi.app.ui.components.CenteredDialog
import com.lianwenqi.app.ui.components.DeleteConfirmDialog
import com.lianwenqi.app.ui.components.dialogContentTouchShield
import com.lianwenqi.app.ai.AiError
import com.lianwenqi.app.ai.AiException
import com.lianwenqi.app.ai.AiResult
import com.lianwenqi.app.ai.ReasoningLevel
import com.lianwenqi.app.ai.RemoteModelInfo
import com.lianwenqi.app.creativepersona.prompt.CreativePersonaPromptProfile
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.ApiType
import com.lianwenqi.app.data.entity.Prompt
import com.lianwenqi.app.data.entity.PromptType
import com.lianwenqi.app.data.entity.Provider
import com.lianwenqi.app.data.entity.ProviderKey
import com.lianwenqi.app.data.BackupPayload
import com.lianwenqi.app.data.BackupSections
import com.lianwenqi.app.data.RestoreResult
import com.lianwenqi.app.ui.appViewModel
import com.lianwenqi.app.util.ExportUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File

/** 仅用于展示，保留接口路径，避免把 URL 中的认证信息放进测试结果或截图。 */
private fun providerDisplayUrl(rawUrl: String): String {
    val url = rawUrl.toHttpUrlOrNull() ?: return "地址格式无效"
    return url.newBuilder().username("").password("").query(null).fragment(null).build().toString()
}

// 有些网关会在返回的错误说明里重复请求地址。
private val providerUrlPattern = Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE)

private fun String.hideProviderCredentials(apiKey: String): String {
    val stripped = providerUrlPattern.replace(this) { providerDisplayUrl(it.value) }
    return if (apiKey.isBlank()) stripped else stripped.replace(apiKey.trim(), "****")
}

internal fun chatTestMessage(modelName: String, result: AiResult, url: String, apiKey: String): String {
    val message = if (result.success) {
        val reply = result.content.trim().hideProviderCredentials(apiKey).replace(Regex("\\s+"), " ").take(40)
        "对话测试成功（$modelName）" + if (reply.isBlank()) "" else "，模型返回：$reply"
    } else {
        val reason = result.error?.userMessage?.hideProviderCredentials(apiKey) ?: "未知错误"
        "对话测试失败（$modelName）：$reason"
    }
    return "$message\n请求地址：${providerDisplayUrl(url).hideProviderCredentials(apiKey)}"
}

class SettingsViewModel(private val container: AppContainer) : ViewModel() {
    internal val providerTests = ProviderTestState()
    private val configRepository = container.configRepository
    private val prefs = container.prefs
    private val backupRepository = container.backupRepository

    val providers: StateFlow<List<Provider>> =
        configRepository.observeProviders().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val providerKeys: StateFlow<List<ProviderKey>> =
        configRepository.observeProviderKeys().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val models: StateFlow<List<AiModel>> =
        configRepository.observeModels().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val prompts: StateFlow<List<Prompt>> =
        configRepository.observePrompts().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val pinnedQuickPromptId = prefs.pinnedQuickPromptId
    /** 模型配置页「从提示词库选择」只看模型提示词，不会混入快捷提示词 */
    val modelPrompts: StateFlow<List<Prompt>> =
        configRepository.observePrompts(PromptType.MODEL)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val creativePersonaProfiles: StateFlow<List<CreativePersonaPromptProfile>> =
        configRepository.observeCreativePersonaProfiles()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val nightMode: StateFlow<Boolean> =
        prefs.nightMode.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val activeModelId: StateFlow<Long> =
        prefs.activeModelId.stateIn(viewModelScope, SharingStarted.Eagerly, 0L)
    /** 供应商卡片展开状态（默认全部收起） */
    val expandedProviderIds: StateFlow<Set<Long>> =
        prefs.expandedProviderIds.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    fun setProviderExpanded(id: Long, expanded: Boolean) =
        viewModelScope.launch { prefs.setProviderExpanded(id, expanded) }

    fun saveProvider(provider: Provider) = viewModelScope.launch { configRepository.saveProvider(provider) }
    fun deleteProvider(id: Long) = viewModelScope.launch { configRepository.deleteProvider(id) }

    /** 新建供应商，可选同时创建第一个 API 密钥 */
    fun createProvider(provider: Provider, firstKey: ProviderKey?) = viewModelScope.launch {
        val id = configRepository.saveProvider(provider)
        if (firstKey != null && firstKey.apiKey.isNotBlank()) {
            runCatching { configRepository.saveProviderKey(firstKey.copy(providerId = id)) }
        }
    }

    /** 保存密钥；[onResult] 回传错误文案（null 表示成功） */
    fun saveProviderKey(key: ProviderKey, onResult: (String?) -> Unit) = viewModelScope.launch {
        onResult(runCatching { configRepository.saveProviderKey(key) }.exceptionOrNull()
            ?.let { (it as? IllegalArgumentException)?.message ?: it.message ?: "保存失败" })
    }

    fun deleteProviderKey(id: Long) = viewModelScope.launch { configRepository.deleteProviderKey(id) }

    fun fetchModels(provider: Provider, key: ProviderKey, onResult: (List<RemoteModelInfo>, String?) -> Unit) =
        viewModelScope.launch {
            // 兜底再包一层：即使底层意外抛出（如非法配置），也只把错误交给 UI，绝不让异常逃出协程崩 App
            runCatching { configRepository.fetchRemoteModelInfos(provider, key) }
                .getOrElse { Result.failure(it) }
                .onSuccess { infos ->
                    // 只回填当前密钥下仍为「未知」的模型，绝不跨密钥覆盖
                    runCatching { configRepository.syncModelContextWindows(key.id, infos) }
                        .onFailure { if (it is CancellationException) throw it }
                    onResult(infos, null)
                }
                // 失败时展示按类型区分后的提示（未填 key / 非法字符 / 鉴权 / 超时 / 服务器错误…）
                .onFailure {
                    if (it is CancellationException) throw it
                    val error = (it as? AiException)?.error ?: AiError.fromThrowable(it)
                    onResult(emptyList(), error.userMessage.hideProviderCredentials(key.apiKey))
                }
        }

    /**
     * 真实对话测试：`/models` 能通不代表 `/chat/completions` 能通。
     * 使用该密钥的真实 API Key 与密钥下的模型发一次最小对话，并回传实际请求地址。
     */
    fun testChat(provider: Provider, key: ProviderKey, model: AiModel?, onResult: (Boolean, String) -> Unit) =
        viewModelScope.launch {
            if (model == null) {
                onResult(false, "对话测试失败，请先为该密钥添加模型")
                return@launch
            }
            val url = container.aiClient.chatUrl(provider.baseUrl, key.apiType)
            val endpoint = com.lianwenqi.app.ai.ModelEndpoint(
                provider = provider,
                apiKey = key.apiKey,
                blockedReason = when {
                    !key.enabled -> "密钥「${key.name}」已禁用，请先启用后再测试"
                    key.apiKey.isBlank() -> "密钥「${key.name}」未填写 API Key，请先补填"
                    else -> null
                },
                modelName = model.name,
                apiType = key.apiType
            )
            val result = runCatching { container.aiClient.testChat(endpoint) }
                .getOrElse {
                    if (it is CancellationException) throw it
                    AiResult.fail((it as? AiException)?.error ?: AiError.fromThrowable(it))
                }
            onResult(result.success, chatTestMessage(model.name, result, url, key.apiKey))
        }

    fun saveModel(model: AiModel) = viewModelScope.launch { configRepository.saveModel(model) }

    /** 远程多选批量添加模型 */
    fun saveModels(models: List<AiModel>) = viewModelScope.launch { configRepository.saveModels(models) }

    fun deleteModel(id: Long) = viewModelScope.launch { configRepository.deleteModel(id) }
    fun setActiveModel(id: Long) = viewModelScope.launch { prefs.setActiveModelId(id) }

    fun savePrompt(prompt: Prompt) = viewModelScope.launch { configRepository.savePrompt(prompt) }
    fun togglePinnedQuickPrompt(id: Long) = viewModelScope.launch { prefs.togglePinnedQuickPrompt(id) }
    fun deletePrompt(id: Long) = viewModelScope.launch { configRepository.deletePrompt(id) }

    fun setLayout(mode: LayoutMode) = viewModelScope.launch { prefs.setLayoutMode(mode) }
    fun setNight(v: Boolean) = viewModelScope.launch { prefs.setNightMode(v) }

    // ---------------- 数据备份 / 数据恢复 ----------------

    fun defaultBackupName(): String = backupRepository.defaultFileName()

    /** 打包勾选的分区到缓存 zip（供分享） */
    fun createBackup(sections: Set<String>, onDone: (Result<File>) -> Unit) = viewModelScope.launch {
        onDone(runCatching { withContext(Dispatchers.IO) { backupRepository.createBackupZip(sections) } })
    }

    /** 打包勾选的分区并写入用户选中的保存位置，回调备份的书籍数量 */
    fun saveBackupTo(uri: Uri, sections: Set<String>, onDone: (Result<Int>) -> Unit) =
        viewModelScope.launch {
            onDone(
                runCatching {
                    withContext(Dispatchers.IO) { backupRepository.writeBackupTo(uri, sections) }
                }
            )
        }

    /** 备份实际包含的分区（旧备份按内容推断） */
    fun sectionsOf(payload: BackupPayload): Set<String> = backupRepository.availableSections(payload)

    /** 读取并校验备份，同时返回与现有书籍重名的书名 */
    fun inspectBackup(uri: Uri, onDone: (Result<Pair<BackupPayload, List<String>>>) -> Unit) =
        viewModelScope.launch {
            onDone(
                runCatching {
                    val payload = withContext(Dispatchers.IO) { backupRepository.readBackup(uri) }
                    payload to backupRepository.conflictTitles(payload)
                }
            )
        }

    /**
     * 恢复备份：[overwrite] 为 true 时整本覆盖同名书籍，否则跳过同名书籍；
     * [sections] 为本次勾选要恢复的分区。
     */
    fun restoreBackup(
        payload: BackupPayload,
        overwrite: Boolean,
        sections: Set<String>,
        onDone: (Result<RestoreResult>) -> Unit
    ) = viewModelScope.launch {
        onDone(runCatching { backupRepository.restore(payload, overwrite, sections) })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onOpenAiTools: () -> Unit = {},
    onOpenPrefix: () -> Unit = {},
    onOpenMemory: () -> Unit = {},
    onOpenStyle: () -> Unit = {},
    onOpenCreativePersona: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
    onOpenUpdate: () -> Unit = {},
    onOpenCompression: () -> Unit = {},
    onOpenPersonalization: () -> Unit = {},
    onOpenBackgroundRunning: () -> Unit = {},
    onOpenStorage: () -> Unit = {},
    onOpenBackup: () -> Unit = {},
    onOpenRestore: () -> Unit = {},
    onOpenLanSync: () -> Unit = {}
) {
    val vm = appViewModel { SettingsViewModel(it) }
    val providers by vm.providers.collectAsState()
    val providerKeys by vm.providerKeys.collectAsState()
    val models by vm.models.collectAsState()
    val prompts by vm.prompts.collectAsState()
    val modelPrompts by vm.modelPrompts.collectAsState()
    val creativePersonaProfiles by vm.creativePersonaProfiles.collectAsState()
    val activeModelId by vm.activeModelId.collectAsState()
    val expandedProviderIds by vm.expandedProviderIds.collectAsState()
    val nightMode by vm.nightMode.collectAsState()

    // 默认停在「通用」页：点击底部「设置」以及从 AI 工具 / 前缀词管理 / 检查更新等子页面返回时，
    // 都会回到该页（返回时本页重新组合，记住的 tab 复位为默认值 2）
    var tab by rememberSaveable { mutableStateOf(2) }
    var showLayout by rememberSaveable { mutableStateOf(false) }
    if (showLayout) LayoutModeDialog(onDismiss = { showLayout = false }) {
        showLayout = false
        vm.setLayout(it)
    }
    var editProvider by remember { mutableStateOf<Provider?>(null) }
    var showProviderDialog by remember { mutableStateOf(false) }
    // 密钥弹窗：addKeyFor 非空表示「添加」；editKey 非空表示「编辑」
    var addKeyFor by remember { mutableStateOf<Provider?>(null) }
    var editKey by remember { mutableStateOf<ProviderKey?>(null) }
    var addModelFor by remember { mutableStateOf<Pair<Provider, ProviderKey>?>(null) }
    var editModel by remember { mutableStateOf<AiModel?>(null) }
    var editPrompt by remember { mutableStateOf<Prompt?>(null) }
    var showPromptDialog by remember { mutableStateOf(false) }
    /** 新建提示词时使用的类型（由提示词库当前分类决定） */
    var newPromptType by remember { mutableStateOf(PromptType.QUICK) }
    var deletePromptTarget by remember { mutableStateOf<Prompt?>(null) }

    // 数据备份 / 恢复：showBackupMenu 为备份多选弹窗；busyText 非空时展示不可取消的进度弹窗
    val context = LocalContext.current
    var showBackupMenu by remember { mutableStateOf(false) }
    var busyText by remember { mutableStateOf<String?>(null) }
    var conflicts by remember { mutableStateOf<List<String>>(emptyList()) }
    var pendingPayload by remember { mutableStateOf<BackupPayload?>(null) }
    // 备份多选：提示词库 / 系统设置 / 全部书籍内容
    var backupPrompts by remember { mutableStateOf(true) }
    var backupSettings by remember { mutableStateOf(true) }
    var backupBooks by remember { mutableStateOf(true) }
    var pendingBackupSections by remember { mutableStateOf<Set<String>>(emptySet()) }
    // 恢复多选：读取备份后展示该备份实际包含的分区
    var showRestoreOptions by remember { mutableStateOf(false) }
    var restorePayload by remember { mutableStateOf<BackupPayload?>(null) }
    var restoreConflicts by remember { mutableStateOf<List<String>>(emptyList()) }
    var conflictSections by remember { mutableStateOf<Set<String>>(emptySet()) }

    fun restore(payload: BackupPayload, overwrite: Boolean, sections: Set<String>) {
        busyText = if (overwrite) "正在覆盖恢复…" else "正在恢复数据…"
        vm.restoreBackup(payload, overwrite, sections) { result ->
            busyText = null
            result.onSuccess { r ->
                val parts = buildList {
                    if (BackupSections.BOOKS in sections) {
                        add("新建 ${r.created} 本，覆盖 ${r.replaced} 本，跳过 ${r.skipped} 本")
                    }
                    if (r.prompts > 0) add("提示词 ${r.prompts} 条")
                    if (r.settingsRestored > 0) add("系统设置 ${r.settingsRestored} 项")
                }
                val suffix = if (parts.isEmpty()) "" else "：" + parts.joinToString("；")
                Toast.makeText(context, "恢复完成$suffix", Toast.LENGTH_LONG).show()
            }.onFailure {
                Toast.makeText(context, "恢复失败：${it.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun shareBackup(sections: Set<String>) {
        busyText = "正在打包备份…"
        vm.createBackup(sections) { result ->
            busyText = null
            result.onSuccess { file ->
                runCatching { ExportUtil.shareFile(context, file, "application/zip", "分享备份") }
                    .onFailure { Toast.makeText(context, "分享失败：${it.message}", Toast.LENGTH_LONG).show() }
            }.onFailure {
                Toast.makeText(context, "备份失败：${it.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    val backupSaveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        uri?.let {
            busyText = "正在导出备份…"
            vm.saveBackupTo(it, pendingBackupSections) { result ->
                busyText = null
                result.onSuccess {
                    Toast.makeText(context, "备份已保存", Toast.LENGTH_LONG).show()
                }.onFailure {
                    Toast.makeText(context, "备份失败：${it.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val backupOpenLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            busyText = "正在读取备份…"
            vm.inspectBackup(it) { result ->
                busyText = null
                result.onSuccess { (payload, duplicated) ->
                    // 读取后按该备份实际包含的分区让用户勾选要恢复的内容
                    restorePayload = payload
                    restoreConflicts = duplicated
                    showRestoreOptions = true
                }.onFailure {
                    Toast.makeText(context, "恢复失败：${it.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val pageBackground = settingsTabBackground(nightMode)
    // 弹窗使用独立原生窗口处理系统栏与键盘边距，定位不受页面布局影响。
    Box(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = pageBackground,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                SettingsPageHeader(
                    selectedTabIndex = tab,
                    nightMode = nightMode,
                    onSelectTab = { tab = it },
                    onOpenPersonalization = onOpenPersonalization,
                    onOpenUpdate = onOpenUpdate
                )
            }
        ) { padding ->
            Row(Modifier.fillMaxSize().padding(padding).background(pageBackground)) {
                if (LocalWindowLayout.current.twoPanes) SettingsSideMenu(tab) { tab = it }
                Column(Modifier.weight(1f)) {
                when (tab) {
                    0 -> ProvidersTab(
                        tests = vm.providerTests,
                        providers = providers,
                        providerKeys = providerKeys,
                        models = models,
                        activeModelId = activeModelId,
                        expandedProviderIds = expandedProviderIds,
                        onToggleProvider = { id, expanded -> vm.setProviderExpanded(id, expanded) },
                        onAddProvider = { editProvider = null; showProviderDialog = true },
                        onEditProvider = { editProvider = it; showProviderDialog = true },
                        onDeleteProvider = { vm.deleteProvider(it.id) },
                        onAddKey = { addKeyFor = it },
                        onEditKey = { editKey = it },
                        onDeleteKey = { vm.deleteProviderKey(it.id) },
                        onToggleKey = { key, enabled -> vm.saveProviderKey(key.copy(enabled = enabled)) {} },
                        onAddModel = { p, k -> addModelFor = p to k },
                        onEditModel = { editModel = it },
                        onDeleteModel = { vm.deleteModel(it.id) },
                        onSetActive = { vm.setActiveModel(it.id) },
                        onFetchModels = { p, k, cb -> vm.fetchModels(p, k, cb) },
                        onTestChat = { p, k, m, cb -> vm.testChat(p, k, m, cb) }
                    )
                    1 -> PromptsTab(
                        prompts = prompts,
                        pinnedQuickPromptId = vm.pinnedQuickPromptId.collectAsState(initial = null).value,
                        onTogglePin = vm::togglePinnedQuickPrompt,
                        onAdd = { type -> newPromptType = type; editPrompt = null; showPromptDialog = true },
                        onEdit = { editPrompt = it; showPromptDialog = true },
                        onDelete = { deletePromptTarget = it }
                    )
                    // 通用设置页按设计稿使用卡片式入口；旧布局保留在不可达分支，便于后续回溯已有文案与逻辑
                    else -> Box(Modifier.fillMaxSize()) {
                        GeneralSettingsTab(
                            nightMode = nightMode,
                            onOpenLayout = { showLayout = true },
                            onOpenAbout = onOpenAbout,
                            onOpenPrefix = onOpenPrefix,
                            onOpenBackup = onOpenBackup,
                            onOpenLanSync = onOpenLanSync,
                            onOpenRestore = onOpenRestore,
                            onOpenAiTools = onOpenAiTools,
                            onOpenCompression = onOpenCompression,
                            onOpenMemory = onOpenMemory,
                            onOpenStyle = onOpenStyle,
                            onOpenCreativePersona = onOpenCreativePersona,
                            onOpenBackgroundRunning = onOpenBackgroundRunning,
                            onOpenStorage = onOpenStorage
                        )
                        if (false) Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp)
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onOpenPersonalization)
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Outlined.Palette,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("个性化设置")
                                Text(
                                    "自定义应用外观",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        HorizontalDivider()
                        Spacer(Modifier.height(12.dp))
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onOpenAbout)
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("关于软件")
                                Text(
                                    "使用说明、版本更新、隐私协议与开源许可",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        HorizontalDivider()
                        Spacer(Modifier.height(12.dp))
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onOpenPrefix)
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("前缀词管理")
                                Text(
                                    "上下文前缀化、大纲前缀化与自定义前缀",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        HorizontalDivider()
                        Spacer(Modifier.height(12.dp))
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { showBackupMenu = true }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("数据备份")
                                Text(
                                    "可选择备份提示词库、系统设置与全部书籍的大纲、正文、梗概和卷梗概",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        HorizontalDivider()
                        Spacer(Modifier.height(12.dp))
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    backupOpenLauncher.launch(
                                        arrayOf(
                                            "application/zip",
                                            "application/x-zip-compressed",
                                            "application/octet-stream"
                                        )
                                    )
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("数据恢复")
                                Text(
                                    "导入本应用生成的备份 zip，按备份里的分区勾选要恢复的内容",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        HorizontalDivider()
                        Spacer(Modifier.height(12.dp))
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onOpenAiTools)
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("AI工具")
                                Text(
                                    "写入大纲等 AI 辅助工具",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        HorizontalDivider()
                        Spacer(Modifier.height(12.dp))
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onOpenCompression)
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("分卷压缩")
                                Text(
                                    "整卷梗概的默认来源、完成后是否更新大纲，以及大纲更新范围",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        HorizontalDivider()
                        Spacer(Modifier.height(12.dp))
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onOpenMemory)
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("长期记忆（书本向量化）")
                                Text(
                                    "书籍正文向量化后，发送时按本章梗概与提示词语义检索相关片段，作为参考资料写入本轮对话",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        HorizontalDivider()
                        Spacer(Modifier.height(12.dp))
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onOpenStyle)
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("文风")
                                Text(
                                    "管理文风档案、样本与标签",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        HorizontalDivider()
                        Spacer(Modifier.height(12.dp))
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onOpenUpdate)
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("检查更新")
                                Text(
                                    "从 GitHub 获取最新版本，有新版本可直接下载安装",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    }
                }
                }
            }
        }

        if (showProviderDialog) {
            ProviderDialog(
                initial = editProvider,
                onDismiss = { showProviderDialog = false },
                onSave = { provider, firstKey ->
                    if (provider.id == 0L) vm.createProvider(provider, firstKey) else vm.saveProvider(provider)
                    showProviderDialog = false
                }
            )
        }

        addKeyFor?.let { provider ->
            KeyDialog(
                provider = provider,
                initial = null,
                onDismiss = { addKeyFor = null },
                onSave = { key, onError ->
                    vm.saveProviderKey(key) { err ->
                        if (err == null) addKeyFor = null else onError(err)
                    }
                }
            )
        }

        editKey?.let { key ->
            val provider = providers.firstOrNull { it.id == key.providerId }
            if (provider != null) {
                KeyDialog(
                    provider = provider,
                    initial = key,
                    onDismiss = { editKey = null },
                    onSave = { updated, onError ->
                        vm.saveProviderKey(updated) { err ->
                            if (err == null) editKey = null else onError(err)
                        }
                    }
                )
            }
        }

        addModelFor?.let { (provider, key) ->
            AddModelDialog(
                provider = provider,
                key = key,
                existing = models.filter { it.providerKeyId == key.id },
                modelPrompts = modelPrompts,
                creativePersonaProfiles = creativePersonaProfiles,
                onDismiss = { addModelFor = null },
                onFetch = { cb -> vm.fetchModels(provider, key, cb) },
                onSaveList = { list -> vm.saveModels(list); addModelFor = null }
            )
        }

        editModel?.let { model ->
            ModelDetailDialog(
                model = model,
                modelPrompts = modelPrompts,
                creativePersonaProfiles = creativePersonaProfiles,
                onDismiss = { editModel = null },
                onDelete = { vm.deleteModel(model.id); editModel = null },
                onSave = { vm.saveModel(it); editModel = null }
            )
        }

        if (showPromptDialog) {
            PromptDialog(
                initial = editPrompt,
                // 编辑时用原记录的类型，保证不会因为切换分类而改类型
                type = editPrompt?.type ?: newPromptType,
                onDismiss = { showPromptDialog = false },
                onSave = { vm.savePrompt(it); showPromptDialog = false }
            )
        }

        deletePromptTarget?.let { target ->
            DeleteConfirmDialog(
                type = "提示词",
                name = target.title,
                onDismiss = { deletePromptTarget = null },
                onConfirm = {
                    vm.deletePrompt(target.id)
                    deletePromptTarget = null
                }
            )
        }

        // 备份：多选要导出的分区，再选择保存到文件或分享
        if (showBackupMenu) {
            val sections = buildSet {
                if (backupBooks) add(BackupSections.BOOKS)
                if (backupPrompts) add(BackupSections.PROMPTS)
                if (backupSettings) add(BackupSections.SETTINGS)
            }
            DataBackupDialog(
                selectedSections = sections,
                onSelectionChange = { selected ->
                    backupPrompts = BackupSections.PROMPTS in selected
                    backupSettings = BackupSections.SETTINGS in selected
                    backupBooks = BackupSections.BOOKS in selected
                },
                onDismiss = { showBackupMenu = false },
                onSave = {
                    pendingBackupSections = sections
                    showBackupMenu = false
                    backupSaveLauncher.launch(vm.defaultBackupName())
                },
                onShare = {
                    pendingBackupSections = sections
                    showBackupMenu = false
                    shareBackup(sections)
                }
            )
        }

        // 恢复：只列出该备份实际包含的分区，按勾选恢复
        val restoreSource = restorePayload
        if (showRestoreOptions && restoreSource != null) {
            val available = remember(restoreSource) { vm.sectionsOf(restoreSource) }
            var restoreBooks by remember(restoreSource) {
                mutableStateOf(BackupSections.BOOKS in available)
            }
            var restorePrompts by remember(restoreSource) {
                mutableStateOf(BackupSections.PROMPTS in available)
            }
            var restoreSettings by remember(restoreSource) {
                mutableStateOf(BackupSections.SETTINGS in available)
            }
            val selectedSections = buildSet {
                if (restoreBooks) add(BackupSections.BOOKS)
                if (restorePrompts) add(BackupSections.PROMPTS)
                if (restoreSettings) add(BackupSections.SETTINGS)
            }
            AlertDialog(
                onDismissRequest = {
                    showRestoreOptions = false
                    restorePayload = null
                },
                title = { Text("数据恢复") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "备份里包含以下内容，勾选要恢复的部分：",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (BackupSections.BOOKS in available) {
                            BackupSectionRow(
                                "全部书籍（大纲 / 正文 / 梗概 / 卷梗概）",
                                restoreBooks
                            ) { restoreBooks = it }
                        }
                        if (BackupSections.PROMPTS in available) {
                            BackupSectionRow("提示词库", restorePrompts) { restorePrompts = it }
                        }
                        if (BackupSections.SETTINGS in available) {
                            BackupSectionRow("系统设置", restoreSettings) { restoreSettings = it }
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = selectedSections.isNotEmpty(),
                        onClick = {
                            showRestoreOptions = false
                            restorePayload = null
                            if (BackupSections.BOOKS in selectedSections && restoreConflicts.isNotEmpty()) {
                                pendingPayload = restoreSource
                                conflicts = restoreConflicts
                                conflictSections = selectedSections
                            } else {
                                restore(restoreSource, overwrite = false, sections = selectedSections)
                            }
                        }
                    ) { Text("开始恢复") }
                },
                dismissButton = {
                    TextButton(onClick = {
                        showRestoreOptions = false
                        restorePayload = null
                    }) { Text("取消") }
                }
            )
        }

        // 同名书籍：询问覆盖还是跳过
        pendingPayload?.let { payload ->
            AlertDialog(
                onDismissRequest = { pendingPayload = null; conflicts = emptyList() },
                title = { Text("发现同名书籍") },
                text = {
                    Column(
                        Modifier
                            .heightIn(max = 280.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        Text("备份里以下书籍与书架上现有的书籍同名：")
                        Spacer(Modifier.height(8.dp))
                        conflicts.forEach { Text("· $it") }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "「覆盖」会用备份里的内容整本替换现有书籍；" +
                                "「跳过」则保留现有书籍，只恢复其它书。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        pendingPayload = null
                        conflicts = emptyList()
                        restore(payload, overwrite = true, sections = conflictSections)
                    }) { Text("覆盖") }
                },
                dismissButton = {
                    Row {
                        TextButton(onClick = {
                            pendingPayload = null
                            conflicts = emptyList()
                            restore(payload, overwrite = false, sections = conflictSections)
                        }) { Text("跳过") }
                        TextButton(onClick = {
                            pendingPayload = null
                            conflicts = emptyList()
                            conflictSections = emptySet()
                        }) { Text("取消") }
                    }
                }
            )
        }

        // 打包 / 读取 / 恢复进度：不可取消，避免中途留下半份数据
        busyText?.let { message ->
            AlertDialog(
                onDismissRequest = {},
                confirmButton = {},
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(message)
                    }
                }
            )
        }
    }
}

private class ProviderUiColors(palette: AppPalette) {
    val card = palette.surface
    val text = palette.text
    val muted = palette.muted
    val border = palette.divider
    val accent = palette.accent
    val onAccent = palette.onAccent
    val accentSoft = palette.accentSoft
    val row = palette.page
}

@Composable
private fun providerUiColors(): ProviderUiColors {
    val palette = appColors
    return remember(palette) { ProviderUiColors(palette) }
}

internal data class ProviderTestResult(val success: Boolean, val message: String)

/** 两种测试独立更新，切换设置标签后仍能看到在途状态和结果，避免重复点击计费。 */
internal class ProviderTestState {
    var reading by mutableStateOf<Long?>(null)
    var chatting by mutableStateOf<Long?>(null)
    val readResults = mutableStateMapOf<Long, ProviderTestResult>()
    val chatResults = mutableStateMapOf<Long, ProviderTestResult>()
}

@Composable
internal fun ProvidersTab(
    providers: List<Provider>,
    providerKeys: List<ProviderKey>,
    models: List<AiModel>,
    activeModelId: Long,
    expandedProviderIds: Set<Long>,
    onToggleProvider: (Long, Boolean) -> Unit,
    onAddProvider: () -> Unit,
    onEditProvider: (Provider) -> Unit,
    onDeleteProvider: (Provider) -> Unit,
    onAddKey: (Provider) -> Unit,
    onEditKey: (ProviderKey) -> Unit,
    onDeleteKey: (ProviderKey) -> Unit,
    onToggleKey: (ProviderKey, Boolean) -> Unit,
    onAddModel: (Provider, ProviderKey) -> Unit,
    onEditModel: (AiModel) -> Unit,
    onDeleteModel: (AiModel) -> Unit,
    onSetActive: (AiModel) -> Unit,
    onFetchModels: (Provider, ProviderKey, (List<RemoteModelInfo>, String?) -> Unit) -> Unit,
    onTestChat: (Provider, ProviderKey, AiModel?, (Boolean, String) -> Unit) -> Unit,
    tests: ProviderTestState = remember { ProviderTestState() }
) {
    val context = LocalContext.current
    // 二次确认删除：值为 "m<模型id>" 或 "k<密钥id>"，点其他任意操作都会清空
    var pendingDelete by remember { mutableStateOf<String?>(null) }
    var deleteTarget by remember { mutableStateOf<DeleteTarget?>(null) }
    val scheme = MaterialTheme.colorScheme
    val colors = providerUiColors()
    val activeModel = models.firstOrNull { it.id == activeModelId }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "当前使用：${activeModel?.displayName ?: "未选择模型"}",
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "共 ${providers.size} 个供应商 · 共 ${providerKeys.size} 个密钥",
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Button(
                    onClick = onAddProvider,
                    modifier = Modifier.heightIn(min = 38.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Filled.Add, null, Modifier.size(14.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("添加供应商", fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
        if (providers.isEmpty()) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(colors.accentSoft),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.Dns, null, Modifier.size(26.dp), tint = colors.accent)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("还没有模型供应商", fontSize = 14.sp, color = colors.text, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "点击右上角「添加供应商」，填写接口地址与 API 密钥",
                        fontSize = 11.sp,
                        lineHeight = 17.sp,
                        color = colors.muted,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        }
        items(providers, key = { it.id }) { p ->
            val keys = providerKeys.filter { it.providerId == p.id }
            val providerModels = models.filter { it.providerId == p.id }
            val orphans = providerModels.filter { m -> keys.none { it.id == m.providerKeyId } }
            val expanded = p.id in expandedProviderIds
            Card(
                Modifier.fillMaxWidth().frostedBackdrop(12.dp),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = colors.card),
                border = uiBorderStroke(1.dp, colors.border),
                elevation = CardDefaults.cardElevation(defaultElevation = if (appColors.frosted) 0.dp else 2.dp)
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { pendingDelete = null; onToggleProvider(p.id, !expanded) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(colors.accentSoft),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                p.name.trim().take(1).uppercase().ifBlank { "?" },
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.accent
                            )
                        }
                        Spacer(Modifier.width(9.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                p.name,
                                color = colors.text,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "${keys.size} 个密钥 · ${providerModels.size} 个模型",
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                color = colors.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { onEditProvider(p) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Outlined.Edit, "编辑供应商", Modifier.size(15.dp), tint = colors.muted)
                        }
                        IconButton(
                            onClick = {
                                deleteTarget = DeleteTarget("供应商", p.name) { onDeleteProvider(p) }
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Outlined.Delete, "删除供应商", Modifier.size(15.dp), tint = colors.muted)
                        }
                        Icon(
                            if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                            contentDescription = if (expanded) "收起供应商" else "展开供应商",
                            modifier = Modifier.size(18.dp),
                            tint = colors.muted
                        )
                    }
                    if (expanded) {
                        HorizontalDivider(color = colors.border)
                        Column(
                            Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(top = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    remember(p.baseUrl) { providerDisplayUrl(p.baseUrl) },
                                    modifier = Modifier.weight(1f),
                                    fontSize = 10.sp,
                                    lineHeight = 14.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = colors.muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "API 密钥",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.text,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = { pendingDelete = null; onAddKey(p) },
                                    colors = ButtonDefaults.textButtonColors(contentColor = colors.accent),
                                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
                                    modifier = Modifier.heightIn(min = 32.dp)
                                ) {
                                    Icon(Icons.Filled.Add, null, Modifier.size(13.dp))
                                    Spacer(Modifier.width(2.dp))
                                    Text("添加密钥", fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                            if (keys.isEmpty()) {
                                Text(
                                    "还没有 API 密钥，请先添加密钥，再为密钥添加模型",
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(colors.row)
                                        .padding(12.dp),
                                    fontSize = 11.sp,
                                    lineHeight = 17.sp,
                                    color = colors.muted
                                )
                            }
                            keys.forEach { key ->
                                val keyModels = providerModels.filter { it.providerKeyId == key.id }
                                Surface(
                                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    color = colors.card,
                                    border = uiBorderStroke(1.dp, colors.border)
                                ) {
                                    Column(Modifier.padding(10.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Box(
                                                Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(colors.accentSoft),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(Icons.Outlined.Key, null, Modifier.size(16.dp), tint = colors.accent)
                                            }
                                            Spacer(Modifier.width(8.dp))
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    key.name,
                                                    fontSize = 12.sp,
                                                    lineHeight = 18.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = colors.text,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    "${keyModels.size} 个模型 · ${key.maskedKey}${if (key.enabled) "" else " · 已禁用"}",
                                                    fontSize = 10.sp,
                                                    lineHeight = 15.sp,
                                                    color = colors.muted,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            ProviderKeyToggle(
                                                checked = key.enabled,
                                                description = "启用密钥 ${key.name}",
                                                onCheckedChange = { pendingDelete = null; onToggleKey(key, it) }
                                            )
                                            IconButton(
                                                onClick = { pendingDelete = null; onEditKey(key) },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(Icons.Outlined.Edit, "编辑密钥", Modifier.size(14.dp), tint = colors.muted)
                                            }
                                            IconButton(
                                                onClick = {
                                                    deleteTarget = DeleteTarget(
                                                        "API 密钥",
                                                        key.name.ifBlank { key.maskedKey }
                                                    ) { onDeleteKey(key) }
                                                },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(Icons.Outlined.Delete, "删除密钥", Modifier.size(14.dp), tint = colors.muted)
                                            }
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        HorizontalDivider(color = colors.border)
                                        if (keyModels.isNotEmpty()) {
                                            Spacer(Modifier.height(10.dp))
                                            Column(
                                                verticalArrangement = Arrangement.spacedBy(7.dp)
                                            ) {
                                                keyModels.forEach { m ->
                                                    ModelRowItem(
                                                        model = m,
                                                        active = m.id == activeModelId,
                                                        confirmDelete = false,
                                                        onEdit = { pendingDelete = null; onEditModel(m) },
                                                        onSetActive = { pendingDelete = null; onSetActive(m) },
                                                        onRequestDelete = {
                                                            pendingDelete = null
                                                            deleteTarget = DeleteTarget(
                                                                "模型",
                                                                m.displayName.ifBlank { m.name }
                                                            ) { onDeleteModel(m) }
                                                        },
                                                        onDelete = { pendingDelete = null }
                                                    )
                                                }
                                            }
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        ProviderKeyActions(
                                            reading = tests.reading == key.id,
                                            chatting = tests.chatting == key.id,
                                            readEnabled = tests.reading == null,
                                            chatEnabled = tests.chatting == null,
                                            onAdd = { pendingDelete = null; onAddModel(p, key) },
                                            onRead = read@{
                                                if (tests.reading != null) return@read
                                                tests.reading = key.id
                                                tests.readResults.remove(key.id)
                                                onFetchModels(p, key) { list, err ->
                                                    tests.reading = null
                                                    val hint = if (p.baseUrl.trim().trimEnd('/').endsWith("/v1")) ""
                                                    else "。可尝试在 baseUrl 后添加 /v1"
                                                    val msg = when {
                                                        err != null -> "读取模型失败：$err" + hint
                                                        list.isEmpty() ->
                                                            "模型列表为空，请检查 API Key 和 baseUrl" + hint
                                                        else -> "读取成功，共 ${list.size} 个模型"
                                                    }
                                                    tests.readResults[key.id] = ProviderTestResult(err == null, msg)
                                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                                }
                                            },
                                            onChat = chat@{
                                                if (tests.chatting != null) return@chat
                                                val model = keyModels.firstOrNull { it.id == activeModelId }
                                                    ?: keyModels.firstOrNull()
                                                tests.chatting = key.id
                                                tests.chatResults.remove(key.id)
                                                onTestChat(p, key, model) { ok, msg ->
                                                    tests.chatting = null
                                                    tests.chatResults[key.id] = ProviderTestResult(ok, msg)
                                                    Toast.makeText(
                                                        context,
                                                        msg.lineSequence().first(),
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                            }
                                        )
                                        listOfNotNull(tests.readResults[key.id], tests.chatResults[key.id]).forEach { (ok, msg) ->
                                            Spacer(Modifier.height(8.dp))
                                            Row(
                                                Modifier
                                                    .padding(end = 8.dp)
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(
                                                        if (ok) appColors.success.copy(alpha = 0.08f)
                                                        else scheme.errorContainer
                                                    )
                                                    .padding(8.dp)
                                            ) {
                                                Icon(
                                                    if (ok) Icons.Filled.CheckCircle else Icons.Filled.Error,
                                                    null,
                                                    Modifier.size(16.dp),
                                                    tint = if (ok) appColors.success else scheme.error
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    msg,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (ok) appColors.success else colors.text
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            if (orphans.isNotEmpty()) {
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    "未绑定密钥的模型（请编辑后重新保存以绑定）",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = scheme.error
                                )
                                Spacer(Modifier.height(4.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    orphans.forEach { m ->
                                        ModelRowItem(
                                            model = m,
                                            active = m.id == activeModelId,
                                            confirmDelete = false,
                                            onEdit = { pendingDelete = null; onEditModel(m) },
                                            onSetActive = { pendingDelete = null; onSetActive(m) },
                                            onRequestDelete = {
                                                pendingDelete = null
                                                deleteTarget = DeleteTarget(
                                                    "模型",
                                                    m.displayName.ifBlank { m.name }
                                                ) { onDeleteModel(m) }
                                            },
                                            onDelete = { pendingDelete = null }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    // 统一删除确认弹窗
    deleteTarget?.let { target ->
        DeleteConfirmDialog(
            type = target.type,
            name = target.name,
            onDismiss = { deleteTarget = null },
            onConfirm = {
                deleteTarget = null
                target.confirm()
            }
        )
    }
}

/** 删除确认弹窗的目标描述 */
private data class DeleteTarget(
    val type: String,
    val name: String,
    val confirm: () -> Unit
)

/** 小圆角状态标签 */
@Composable
private fun StatusPill(text: String, container: Color, content: Color) {
    Text(
        text,
        Modifier
            .clip(RoundedCornerShape(50))
            .background(container)
            .padding(horizontal = 7.dp, vertical = 1.dp),
        style = MaterialTheme.typography.labelSmall,
        fontSize = 10.sp,
        color = content,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

/** 密钥开关保留开关语义，视觉尺寸按参考稿收紧，点击区域为 40 × 36dp。 */
@Composable
private fun ProviderKeyToggle(checked: Boolean, description: String, onCheckedChange: (Boolean) -> Unit) {
    val colors = providerUiColors()
    Box(
        Modifier
            .size(width = 40.dp, height = 36.dp)
            .semantics { contentDescription = description }
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .size(width = 32.dp, height = 18.dp)
                .clip(CircleShape)
                .background(if (checked) colors.accent else appColors.switchOffTrack)
                .padding(2.dp)
        ) {
            Box(
                Modifier
                    .size(14.dp)
                    .align(if (checked) Alignment.CenterEnd else Alignment.CenterStart)
                    .clip(CircleShape)
                    .background(if (checked) appColors.surface else appColors.switchOffThumb)
            )
        }
    }
}

/** 密钥卡片底部的紧凑操作按钮：添加模型用浅紫虚线边框。 */
@Composable
private fun KeyActionButton(
    text: String,
    icon: ImageVector,
    primary: Boolean,
    enabled: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val colors = providerUiColors()
    val shape = RoundedCornerShape(8.dp)
    val tint = (if (primary) colors.accent else colors.muted).copy(alpha = if (enabled) 1f else 0.5f)
    Row(
        modifier
            .heightIn(min = 34.dp)
            .clip(shape)
            .background(if (primary) colors.accentSoft.copy(alpha = 0.65f) else colors.card)
            .then(
                if (primary) Modifier.drawBehind {
                    drawRoundRect(
                        color = colors.accent.copy(alpha = 0.35f),
                        cornerRadius = CornerRadius(8.dp.toPx()),
                        style = Stroke(
                            width = 1.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))
                        )
                    )
                } else Modifier.uiBorder(1.dp, colors.border, shape)
            )
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 5.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(icon, null, Modifier.size(12.dp), tint = tint)
        Spacer(Modifier.width(3.dp))
        Text(
            text,
            modifier = Modifier.weight(1f, fill = false),
            color = tint,
            fontSize = 10.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** 窄屏或放大字体时将添加按钮单列，避免三个操作名称被截断。 */
@Composable
private fun ProviderKeyActions(
    reading: Boolean,
    chatting: Boolean,
    readEnabled: Boolean,
    chatEnabled: Boolean,
    onAdd: () -> Unit,
    onRead: () -> Unit,
    onChat: () -> Unit
) {
    val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stacked = maxWidth < 275.dp || fontScale > 1.15f
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (stacked) {
                KeyActionButton("添加模型", Icons.Filled.Add, true, true, Modifier.fillMaxWidth(), onAdd)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!stacked) {
                    KeyActionButton("添加模型", Icons.Filled.Add, true, true, Modifier.weight(1.6f), onAdd)
                }
                KeyActionButton(
                    if (reading) "测试中…" else "测试读取",
                    Icons.Outlined.NetworkCheck,
                    false,
                    readEnabled,
                    Modifier.weight(1f),
                    onRead
                )
                KeyActionButton(
                    if (chatting) "测试中…" else "测试会话",
                    Icons.AutoMirrored.Outlined.Chat,
                    false,
                    chatEnabled,
                    Modifier.weight(1f),
                    onChat
                )
            }
        }
    }
}

/** 模型行保留整行编辑与当前模型选择，使用色块和六边形图标区分层级。 */
@Composable
private fun ModelRowItem(
    model: AiModel,
    active: Boolean,
    confirmDelete: Boolean,
    onEdit: () -> Unit,
    onSetActive: () -> Unit,
    onRequestDelete: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = providerUiColors()
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(8.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (active) colors.accentSoft else colors.row)
            .then(if (active) Modifier.border(1.dp, colors.accent.copy(alpha = 0.22f), shape) else Modifier)
            .clickable(onClickLabel = "编辑模型", onClick = onEdit)
            .padding(start = 8.dp, top = 6.dp, bottom = 6.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(26.dp).clip(RoundedCornerShape(6.dp)).background(colors.card),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Outlined.Hexagon, null, Modifier.size(15.dp), tint = colors.accent)
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                model.displayName,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = colors.text,
                fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                buildString {
                    if (model.alias.isNotBlank()) append(model.name).append(" · ")
                    append("温度 ").append("%.1f".format(model.temperature))
                },
                fontSize = 9.sp,
                lineHeight = 14.sp,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(4.dp))
        if (active) {
            StatusPill("使用中", colors.accent, colors.onAccent)
        } else {
            TextButton(
                onClick = onSetActive,
                colors = ButtonDefaults.textButtonColors(contentColor = colors.accent),
                contentPadding = PaddingValues(horizontal = 7.dp, vertical = 0.dp),
                modifier = Modifier.heightIn(min = 30.dp)
            ) {
                Text("使用", fontSize = 10.sp)
            }
        }
        IconButton(onClick = if (confirmDelete) onDelete else onRequestDelete, modifier = Modifier.size(30.dp)) {
            if (confirmDelete) {
                Icon(Icons.Filled.Check, "确认删除", Modifier.size(15.dp), tint = scheme.error)
            } else {
                Icon(Icons.Outlined.Delete, "删除模型", Modifier.size(14.dp), tint = colors.muted)
            }
        }
    }
}

/**
 * 带输入框的原生居中弹窗：正文限高滚动，键盘弹出时在上方可用区域内居中。
 * 用于「预设提示词 / 提示词库」等长文本编辑：光标在屏幕下方时也不会被键盘遮住。
 *
 * [CenteredDialog] 使用 decorFitsSystemWindows = false 的窗口，处理对称系统栏边距与输入法 inset，
 * 避免设置页的工具栏或底部导航栏 padding 限制弹窗定位。
 */
@Composable
private fun InputDialog(
    title: String,
    onDismiss: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    CenteredDialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .heightIn(max = maxHeight * 0.9f)
                .padding(24.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { },
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp
        ) {
            Column(Modifier.padding(24.dp)) {
                Text(title, style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(16.dp))
                // 内容区最多占满剩余高度并可滚动，输入框获得焦点时自动滚入可视区
                Column(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                ) { content() }
                Spacer(Modifier.height(20.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    dismissButton()
                    Spacer(Modifier.width(8.dp))
                    confirmButton()
                }
            }
        }
    }
}

/** 常见供应商预设：选中后自动填入 baseUrl 与接口类型（名称留空时一并填入） */
private data class VendorPreset(val label: String, val baseUrl: String, val apiType: ApiType)

private val vendorPresets = listOf(
    VendorPreset("DeepSeek", "https://api.deepseek.com/v1", ApiType.CHAT_COMPLETIONS),
    VendorPreset("OpenAI（GPT）", "https://api.openai.com/v1", ApiType.CHAT_COMPLETIONS),
    VendorPreset("Claude（Anthropic）", "https://api.anthropic.com/v1", ApiType.ANTHROPIC_MESSAGES),
    VendorPreset("硅基流动 SiliconFlow", "https://api.siliconflow.cn/v1", ApiType.CHAT_COMPLETIONS),
    VendorPreset("月之暗面 Kimi", "https://api.moonshot.cn/v1", ApiType.CHAT_COMPLETIONS),
    VendorPreset("智谱 GLM", "https://open.bigmodel.cn/api/paas/v4", ApiType.CHAT_COMPLETIONS),
    VendorPreset("通义千问（兼容模式）", "https://dashscope.aliyuncs.com/compatible-mode/v1", ApiType.CHAT_COMPLETIONS),
    VendorPreset("Google Gemini（OpenAI 兼容）", "https://generativelanguage.googleapis.com/v1beta/openai", ApiType.CHAT_COMPLETIONS)
)

private const val CustomVendorLabel = "自定义（手动填写）"

@Composable
private fun ProviderDialog(
    initial: Provider?,
    onDismiss: () -> Unit,
    onSave: (Provider, ProviderKey?) -> Unit
) {
    val editing = initial != null
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var baseUrl by remember { mutableStateOf(initial?.baseUrl ?: "") }
    var apiType by remember { mutableStateOf(initial?.apiType ?: ApiType.CHAT_COMPLETIONS) }
    // 新建供应商时可选同时添加第一个密钥（编辑供应商不涉及密钥）
    var firstKeyName by remember { mutableStateOf("") }
    var firstKeyApiKey by remember { mutableStateOf("") }
    // 内置供应商：默认按 baseUrl 反查，匹配不到即视为自定义
    var vendorLabel by remember {
        mutableStateOf(
            initial?.let { p -> vendorPresets.firstOrNull { it.baseUrl == p.baseUrl }?.label }
                ?: if (initial == null) "" else CustomVendorLabel
        )
    }
    var presetOpen by remember { mutableStateOf(false) }
    var typeOpen by remember { mutableStateOf(false) }

    fun chooseVendor(preset: VendorPreset?) {
        presetOpen = false
        if (preset == null) {
            vendorLabel = CustomVendorLabel
            return
        }
        vendorLabel = preset.label
        baseUrl = preset.baseUrl
        apiType = preset.apiType
        if (name.isBlank()) name = preset.label
    }

    val canSave = name.isNotBlank() && baseUrl.isNotBlank()
    fun doSave() {
        if (!canSave) return
        val provider = (initial ?: Provider(name = name, baseUrl = baseUrl))
            .copy(name = name.trim(), baseUrl = baseUrl.trim(), apiType = apiType)
        val firstKey = if (!editing && firstKeyApiKey.isNotBlank()) {
            ProviderKey(
                providerId = provider.id,
                name = firstKeyName.trim().ifBlank { "默认密钥" },
                apiKey = firstKeyApiKey.trim(),
                apiType = apiType
            )
        } else null
        onSave(provider, firstKey)
    }

    CenteredDialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                // 新建和编辑均按内容收缩，展开选项或键盘出现时只滚动表单。
                .heightIn(max = maxHeight * 0.9f)
                .padding(horizontal = 14.dp, vertical = 16.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { },
            shape = RoundedCornerShape(24.dp),
            color = appColors.overlay,
            border = uiBorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)),
            shadowElevation = surfaceElevation(22.dp)
        ) {
            Column(Modifier.fillMaxWidth()) {
                // ---------- 头部：渐变四角星 + 标题 + 副标题 ----------
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 6.dp, top = 16.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_provider_star),
                        contentDescription = null,
                        colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(appColors.accent),
                        modifier = Modifier.size(44.dp).background(appColors.accentSoft, RoundedCornerShape(32))
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (editing) "编辑供应商" else "添加供应商",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.text
                        )
                        Text("配置api服务供应商", fontSize = 10.sp, color = appColors.muted)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, "关闭", Modifier.size(18.dp), tint = appColors.muted)
                    }
                }
                HorizontalDivider(color = appColors.divider)

                // ---------- 内容区 ----------
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    // 供应商信息
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        DialogSectionTitle("供应商信息")
                        DialogFieldLabel("内置供应商")
                        DialogDropdownField(
                            value = vendorLabel,
                            placeholder = "请选择供应商",
                            expanded = presetOpen,
                            onToggle = { presetOpen = !presetOpen }
                        )
                        if (presetOpen) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 260.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(appColors.surface)
                                    .uiBorder(1.dp, appColors.divider, RoundedCornerShape(10.dp))
                                    .verticalScroll(rememberScrollState())
                            ) {
                                vendorPresets.forEachIndexed { index, v ->
                                    if (index > 0) HorizontalDivider(color = appColors.divider)
                                    ProviderPresetRow(
                                        label = v.label,
                                        baseUrl = v.baseUrl,
                                        selected = vendorLabel == v.label
                                    ) { chooseVendor(v) }
                                }
                                HorizontalDivider(color = appColors.divider)
                                ProviderPresetRow(
                                    label = CustomVendorLabel,
                                    baseUrl = "手动填写名称与 BaseURL",
                                    selected = vendorLabel == CustomVendorLabel
                                ) { chooseVendor(null) }
                            }
                        }
                        DialogFieldLabel("供应商名称")
                        DialogField(
                            value = name,
                            onValueChange = { name = it },
                            placeholder = "例如：DeepSeek"
                        )
                        DialogFieldLabel("BaseURL")
                        DialogField(
                            value = baseUrl,
                            onValueChange = { baseUrl = it },
                            placeholder = "https://api.example.com/v1",
                            keyboardType = KeyboardType.Uri
                        )
                        // 自定义供应商才需要手动指定接口协议
                        if (vendorLabel == CustomVendorLabel) {
                            DialogFieldLabel("接口协议")
                            DialogDropdownField(
                                value = apiType.label,
                                placeholder = "请选择接口协议",
                                expanded = typeOpen,
                                onToggle = { typeOpen = !typeOpen }
                            )
                            if (typeOpen) {
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(appColors.surface)
                                        .uiBorder(1.dp, appColors.divider, RoundedCornerShape(10.dp))
                                ) {
                                    ApiType.entries.forEachIndexed { index, t ->
                                        if (index > 0) HorizontalDivider(color = appColors.divider)
                                        Row(
                                            Modifier
                                                .fillMaxWidth()
                                                .clickable { apiType = t; typeOpen = false }
                                                .padding(horizontal = 12.dp, vertical = 11.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                t.label,
                                                Modifier.weight(1f),
                                                fontSize = 12.sp,
                                                color = if (apiType == t) appColors.accent else appColors.text,
                                                fontWeight = if (apiType == t) FontWeight.Medium else FontWeight.Normal
                                            )
                                            if (apiType == t) {
                                                Icon(
                                                    Icons.Filled.Check,
                                                    "已选择",
                                                    Modifier.size(14.dp),
                                                    tint = appColors.accent
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 首个 API 密钥（仅新建时提供，可留空）
                    if (!editing) {
                        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            DialogSectionTitle("首个api秘钥（可稍后添加）")
                            DialogFieldLabel("秘钥备注")
                            DialogField(
                                value = firstKeyName,
                                onValueChange = { firstKeyName = it },
                                placeholder = "例如：自动化使用"
                            )
                            DialogFieldLabel("API Key")
                            DialogField(
                                value = firstKeyApiKey,
                                onValueChange = { firstKeyApiKey = it },
                                placeholder = "粘贴你的API Key",
                                password = true
                            )
                        }
                    }
                }

                // ---------- 底部按钮 ----------
                HorizontalDivider(color = appColors.divider)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = RoundedCornerShape(13.dp),
                        border = uiBorderStroke(1.dp, appColors.divider),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.muted)
                    ) { Text("取消", fontSize = 12.sp) }
                    Box(
                        Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(appColors.accent)
                            .then(
                                if (canSave) Modifier.clickable { doSave() }
                                else Modifier.clickable(enabled = false) { }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (editing) "保存供应商" else "添加供应商",
                                color = if (canSave) appColors.onAccent else appColors.onAccent.copy(alpha = 0.75f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowForward,
                                null,
                                Modifier.size(14.dp),
                                tint = if (canSave) appColors.onAccent else appColors.onAccent.copy(alpha = 0.75f)
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 内置供应商下拉选项：名称 + BaseURL，选中显示紫色对勾 */
@Composable
private fun ProviderPresetRow(
    label: String,
    baseUrl: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                label,
                fontSize = 12.sp,
                color = if (selected) appColors.accent else appColors.text,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                baseUrl,
                fontSize = 9.sp,
                color = appColors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (selected) {
            Icon(Icons.Filled.Check, "已选择", Modifier.size(14.dp), tint = appColors.accent)
        }
    }
}

/**
 * 添加 / 编辑 API 密钥。
 *
 * 编辑时 API Key 预填原值（输入框脱敏显示），不修改即保留原值；
 * 保存前校验非空与同供应商下重复，错误回显在弹窗内。
 */
@Composable
internal fun KeyDialog(
    provider: Provider,
    initial: ProviderKey?,
    onDismiss: () -> Unit,
    onSave: (ProviderKey, (String) -> Unit) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var apiKey by remember { mutableStateOf(initial?.apiKey ?: "") }
    var apiType by remember { mutableStateOf(initial?.apiType ?: ApiType.CHAT_COMPLETIONS) }
    var typeOpen by remember { mutableStateOf(false) }
    var enabled by remember { mutableStateOf(initial?.enabled ?: true) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val canSave = apiKey.isNotBlank() && !saving

    fun doSave() {
        if (!canSave) return
        saving = true
        error = null
        onSave(
            (initial ?: ProviderKey(providerId = provider.id)).copy(
                providerId = provider.id,
                name = name,
                apiKey = apiKey,
                apiType = apiType,
                enabled = enabled
            )
        ) { msg ->
            saving = false
            error = msg
        }
    }

    CenteredDialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .heightIn(max = maxHeight * 0.9f)
                .padding(horizontal = 16.dp, vertical = 16.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { },
            shape = RoundedCornerShape(24.dp),
            color = appColors.overlay,
            border = uiBorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)),
            shadowElevation = surfaceElevation(22.dp)
        ) {
            Column {
                // 头部：钥匙图标 + 标题 + 供应商
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 15.dp, end = 6.dp, top = 16.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        painterResource(R.drawable.ic_key_svg),
                        contentDescription = null,
                        colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(appColors.accent),
                        modifier = Modifier.size(48.dp).background(appColors.accentSoft, RoundedCornerShape(32))
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (initial == null) "添加API秘钥" else "编辑API秘钥",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.text
                        )
                        Text(
                            provider.name,
                            fontSize = 10.sp,
                            color = appColors.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, "关闭", Modifier.size(18.dp), tint = appColors.muted)
                    }
                }
                HorizontalDivider(color = appColors.divider)

                // 内容区：接口列表展开或键盘弹出时滚动，保留底部操作按钮。
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    DialogSectionTitle("秘钥信息")
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        DialogFieldLabel("API备注名称")
                        DialogField(
                            value = name,
                            onValueChange = { name = it },
                            placeholder = "例如：个人主秘钥，备用秘钥"
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        DialogFieldLabel("API接口")
                        DialogDropdownField(
                            value = apiType.label,
                            placeholder = "请选择API接口",
                            expanded = typeOpen,
                            onToggle = { typeOpen = !typeOpen }
                        )
                        if (typeOpen) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(appColors.surface)
                                    .uiBorder(1.dp, appColors.divider, RoundedCornerShape(10.dp))
                            ) {
                                ApiType.entries.forEachIndexed { index, type ->
                                    if (index > 0) HorizontalDivider(color = appColors.divider)
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .clickable { apiType = type; typeOpen = false }
                                            .padding(horizontal = 12.dp, vertical = 11.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            type.label,
                                            Modifier.weight(1f),
                                            fontSize = 12.sp,
                                            color = if (apiType == type) appColors.accent else appColors.text,
                                            fontWeight = if (apiType == type) FontWeight.Medium else FontWeight.Normal
                                        )
                                        if (apiType == type) {
                                            Icon(
                                                Icons.Filled.Check,
                                                "已选择",
                                                Modifier.size(14.dp),
                                                tint = appColors.accent
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        DialogFieldLabel("API Key")
                        DialogField(
                            value = apiKey,
                            onValueChange = { apiKey = it },
                            placeholder = "粘贴你的API Key",
                            password = true
                        )
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(appColors.surface)
                            .uiBorder(1.dp, appColors.divider, RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "启用该秘钥",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = appColors.text
                            )
                            Text(
                                "启用后，该秘钥可用于API请求",
                                fontSize = 10.sp,
                                color = appColors.muted
                            )
                        }
                        DialogSwitchBox(checked = enabled, onCheckedChange = { enabled = it })
                    }
                    if (initial != null) {
                        Text(
                            "修改 API Key 后，建议重新测试该密钥并重新读取模型",
                            fontSize = 10.sp,
                            color = appColors.muted
                        )
                    }
                    error?.let {
                        Text(it, fontSize = 11.sp, color = appColors.danger)
                    }
                }

                // 底部按钮
                HorizontalDivider(color = appColors.divider)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = RoundedCornerShape(13.dp),
                        border = uiBorderStroke(1.dp, appColors.divider),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.muted)
                    ) { Text("取消", fontSize = 12.sp) }
                    Box(
                        Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(appColors.accent)
                            .clickable(enabled = canSave) { doSave() },
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (initial == null) "添加秘钥" else "保存",
                                color = if (canSave) appColors.onAccent else appColors.onAccent.copy(alpha = 0.75f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowForward,
                                null,
                                Modifier.size(14.dp),
                                tint = if (canSave) appColors.onAccent else appColors.onAccent.copy(alpha = 0.75f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddModelDialog(
    provider: Provider,
    key: ProviderKey,
    existing: List<AiModel>,
    modelPrompts: List<Prompt>,
    creativePersonaProfiles: List<CreativePersonaPromptProfile>,
    onDismiss: () -> Unit,
    onFetch: ((List<RemoteModelInfo>, String?) -> Unit) -> Unit,
    onSaveList: (List<AiModel>) -> Unit
) {
    var alias by remember { mutableStateOf("") }
    var temperature by remember { mutableStateOf(0.8f) }
    var maxTokens by remember { mutableStateOf(8192) }
    var unlimited by remember { mutableStateOf(false) }
    var maxContext by remember { mutableStateOf(20) }
    var contextWindow by remember { mutableStateOf(0) }
    var systemPrompt by remember { mutableStateOf("") }
    var creativePersonaProfileId by remember { mutableStateOf<Long?>(null) }
    var reasoningEnabled by remember { mutableStateOf(true) }
    var reasoningLevel by remember { mutableStateOf(ReasoningLevel.DEFAULT.storage) }
    var webSearchEnabled by remember { mutableStateOf(false) }
    var remote by remember { mutableStateOf<List<RemoteModelInfo>>(emptyList()) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    // 「读取可选模型」下拉框是否展开
    var dropdownOpen by remember { mutableStateOf(false) }
    // 当前密钥下已存在的模型标识：读取列表里标记「已添加」，但不影响同供应商其他密钥
    val existingNames = remember(existing) { existing.map { it.name }.toSet() }

    fun buildModel(modelName: String, ctx: Int): AiModel = AiModel(
        providerId = provider.id,
        providerKeyId = key.id,
        name = modelName,
        alias = alias.trim(),
        temperature = temperature,
        maxTokens = if (unlimited) 0 else maxTokens,
        maxContext = maxContext,
        contextWindow = ctx,
        systemPrompt = systemPrompt,
        creativePersonaProfileId = creativePersonaProfileId,
        reasoningEnabled = reasoningEnabled,
        reasoningLevel = reasoningLevel,
        webSearchEnabled = webSearchEnabled,
        custom = false
    )

    fun doFetch() {
        if (loading) return
        loading = true
        error = null
        onFetch { list, err ->
            loading = false
            remote = list
            error = err
            selected = emptySet()
        }
    }

    fun doSave() {
        if (selected.isEmpty()) return
        onSaveList(
            remote.filter { it.id in selected }
                .map { buildModel(it.id, it.contextWindow) }
        )
    }

    CenteredDialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .heightIn(max = maxHeight * 0.9f)
                .padding(horizontal = 14.dp, vertical = 16.dp)
                .dialogContentTouchShield(),
            shape = RoundedCornerShape(24.dp),
            color = appColors.overlay,
            border = uiBorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)),
            shadowElevation = surfaceElevation(22.dp)
        ) {
            Column(Modifier.fillMaxWidth()) {
                // ---------- 头部：图标 + 标题 + 厂商·密钥 ----------
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 6.dp, top = 16.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(44.dp)
                            .background(
                                appColors.accentSoft,
                                RoundedCornerShape(14.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.AutoAwesome, null, Modifier.size(22.dp), tint = appColors.accent)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("添加模型", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            "${provider.name} · ${key.name}",
                            fontSize = 10.sp,
                            color = appColors.muted
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, "关闭", Modifier.size(18.dp), tint = appColors.muted)
                    }
                }
                HorizontalDivider(color = appColors.divider)

                // ---------- 内容区 ----------
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    // 模型信息
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        DialogSectionTitle("模型信息")
                        DialogFieldLabel("读取可选模型")
                        // 纯下拉框：点击展开可选模型列表（多选），不可手动输入
                        DialogDropdownField(
                            value = selected.sorted().joinToString("、"),
                            placeholder = "请选择模型…",
                            expanded = dropdownOpen,
                            onToggle = {
                                val next = !dropdownOpen
                                dropdownOpen = next
                                if (next && remote.isEmpty() && !loading) doFetch()
                            }
                        )
                        if (dropdownOpen) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 260.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(appColors.surface)
                                    .uiBorder(1.dp, appColors.divider, RoundedCornerShape(10.dp))
                                    .verticalScroll(rememberScrollState())
                            ) {
                                when {
                                    loading -> DropdownHintRow("正在读取可选模型…")
                                    error != null -> DropdownHintRow(error!!, onClick = { doFetch() })
                                    remote.isEmpty() -> DropdownHintRow("没有读取到模型，请检查密钥或稍后重试")
                                    else -> remote.forEachIndexed { index, r ->
                                        if (index > 0) HorizontalDivider(color = appColors.divider)
                                        DialogDropdownRow(
                                            title = r.id,
                                            contextWindow = r.contextWindow,
                                            selected = r.id in selected,
                                            already = r.id in existingNames,
                                            // 已添加的模型也允许再次勾选，方便为同一个模型建多份不同参数的配置
                                            onClick = {
                                                selected = if (r.id in selected) selected - r.id else selected + r.id
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        DialogFieldLabel("显示名称")
                        DialogField(
                            value = alias,
                            onValueChange = { alias = it },
                            placeholder = "例如：DeepSeekV3.2（写作专用）"
                        )
                    }

                    // 生成参数
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        DialogSectionTitle("生成参数")
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("温度", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = appColors.muted)
                            Spacer(Modifier.weight(1f))
                            Text(
                                "%.2f".format(temperature),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = appColors.accent
                            )
                        }
                        Slider(
                            value = temperature,
                            onValueChange = { temperature = it },
                            valueRange = 0f..2f,
                            thumb = {
                                Box(
                                    Modifier
                                        .size(14.dp)
                                        .background(appColors.accent, CircleShape)
                                )
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = appColors.accent,
                                activeTrackColor = appColors.accent,
                                inactiveTrackColor = appColors.divider
                            )
                        )
                        DialogFieldLabel("最大输出 token")
                        DialogField(
                            value = if (unlimited) "" else maxTokens.toString(),
                            onValueChange = { text ->
                                maxTokens = text.filter { it.isDigit() }.take(6).toIntOrNull() ?: 0
                            },
                            keyboardType = KeyboardType.Number,
                            placeholder = if (unlimited) "不限" else "8192",
                            trailing = { DialogUnlimitedToggle(unlimited) { unlimited = it } }
                        )
                        DialogFieldLabel("最大上下文条数")
                        DialogField(
                            value = if (maxContext <= 0) "" else maxContext.toString(),
                            onValueChange = { text ->
                                maxContext = text.filter { it.isDigit() }.take(3).toIntOrNull() ?: 0
                            },
                            keyboardType = KeyboardType.Number,
                            placeholder = if (maxContext <= 0) "不限" else "20",
                            trailing = {
                                DialogUnlimitedToggle(maxContext <= 0) { on ->
                                    maxContext = if (on) 0 else 20
                                }
                            }
                        )
                        DialogFieldLabel("模型最大上下文（tokens）")
                        DialogField(
                            value = if (contextWindow > 0) contextWindow.toString() else "",
                            onValueChange = { text ->
                                contextWindow = text.filter { it.isDigit() }.take(9).toIntOrNull() ?: 0
                            },
                            keyboardType = KeyboardType.Number,
                            placeholder = "例如：114514（留空自动读取，若无则取默认值）"
                        )
                    }

                    // 模型能力
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DialogSectionTitle("模型能力")
                        DialogToggleRow(
                            title = "思考模式",
                            desc = "启用模型的推理/思考能力",
                            checked = reasoningEnabled,
                            onCheckedChange = { reasoningEnabled = it }
                        )
                        if (reasoningEnabled) {
                            Text("思考强度", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = appColors.text)
                            DialogEffortSegments(ReasoningLevel.normalize(reasoningLevel)) {
                                reasoningLevel = it.storage
                            }
                        }
                        HorizontalDivider(color = appColors.divider)
                        DialogToggleRow(
                            title = "联网搜索",
                            desc = "是否开启模型的联网搜索能力",
                            checked = webSearchEnabled,
                            onCheckedChange = { webSearchEnabled = it }
                        )
                    }

                    // 预设提示词
                    DialogSystemPrompt(
                        value = systemPrompt,
                        prompts = modelPrompts,
                        onValueChange = { systemPrompt = it },
                        personaProfiles = creativePersonaProfiles,
                        selectedPersonaId = creativePersonaProfileId,
                        onPersonaChange = { creativePersonaProfileId = it }
                    )
                }

                // ---------- 底部按钮 ----------
                HorizontalDivider(color = appColors.divider)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = RoundedCornerShape(13.dp),
                        border = uiBorderStroke(1.dp, appColors.divider),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.muted)
                    ) { Text("取消", fontSize = 12.sp) }
                    val canSave = selected.isNotEmpty()
                    Box(
                        Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(appColors.accent)
                            .then(
                                if (canSave) Modifier.clickable { doSave() }
                                else Modifier.clickable(enabled = false) { }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (selected.isNotEmpty()) "添加选中 ${selected.size} 个" else "添加模型",
                                color = if (canSave) appColors.onAccent else appColors.onAccent.copy(alpha = 0.75f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowForward,
                                null,
                                Modifier.size(14.dp),
                                tint = if (canSave) appColors.onAccent else appColors.onAccent.copy(alpha = 0.75f)
                            )
                        }
                    }
                }
            }
        }
    }
}

// ---------------- 「添加模型」弹窗配套样式组件（对齐设计稿） ----------------

/** 思考强度分段：低 / 中 / 高 / 极 */
@Composable
private fun DialogEffortSegments(current: ReasoningLevel, onPick: (ReasoningLevel) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ReasoningLevel.ordered.forEach { lv ->
            val selected = lv == current
            Box(
                Modifier
                    .weight(1f)
                    .height(33.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) appColors.accentSoft else appColors.surface)
                    .border(
                        1.dp,
                        if (selected) appColors.accentSoft else appColors.divider.decorativeBorder(),
                        RoundedCornerShape(10.dp)
                    )
                    .clickable { onPick(lv) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    lv.label,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (selected) appColors.accent else appColors.muted
                )
            }
        }
    }
}

/** 预设提示词与人格档案共用模型表单的输入和下拉样式。 */
@Composable
internal fun DialogSystemPrompt(
    value: String,
    prompts: List<Prompt>,
    onValueChange: (String) -> Unit,
    personaProfiles: List<CreativePersonaPromptProfile>,
    selectedPersonaId: Long?,
    onPersonaChange: (Long?) -> Unit
) {
    var showPicker by remember { mutableStateOf(false) }
    var pendingTemplate by remember { mutableStateOf<Prompt?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        DialogSectionTitle("预设提示词")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("从提示词库中选填", fontSize = 11.sp, color = appColors.muted)
            Spacer(Modifier.weight(1f))
            Text(
                "浏览提示词库",
                fontSize = 11.sp,
                color = appColors.accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { showPicker = true }
                    .padding(vertical = 2.dp)
            )
        }
        DialogField(
            value = value,
            onValueChange = onValueChange,
            placeholder = "留空则不注入预设提示词",
            singleLine = false
        )
        DialogCreativePersonaPicker(
            profiles = personaProfiles,
            selectedId = selectedPersonaId,
            onPick = onPersonaChange
        )
    }

    if (showPicker) {
        ModelPromptPickerDialog(
            prompts = prompts,
            onDismiss = { showPicker = false },
            onPick = { picked ->
                showPicker = false
                if (value.isBlank()) onValueChange(picked.content) else pendingTemplate = picked
            }
        )
    }

    pendingTemplate?.let { picked ->
        AlertDialog(
            onDismissRequest = { pendingTemplate = null },
            title = { Text("已有预设提示词") },
            text = { Text("当前已填写 ${value.length} 个字，请选择如何处理「${picked.title}」：") },
            confirmButton = {
                Button(onClick = {
                    onValueChange(picked.content)
                    pendingTemplate = null
                }) { Text("替换") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { pendingTemplate = null }) { Text("取消") }
                    TextButton(onClick = {
                        // 用空行分隔，避免原内容与模板直接粘连
                        onValueChange(value.trimEnd() + "\n\n" + picked.content)
                        pendingTemplate = null
                    }) { Text("追加") }
                }
            }
        )
    }
}

@Composable
private fun DialogCreativePersonaPicker(
    profiles: List<CreativePersonaPromptProfile>,
    selectedId: Long?,
    onPick: (Long?) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val selected = profiles.firstOrNull { it.id == selectedId }
    DialogFieldLabel("人格档案")
    DialogDropdownField(
        value = when {
            selectedId == null -> "不使用人格档案"
            selected == null -> "人格档案不可用"
            else -> selected.name
        },
        placeholder = "请选择人格档案…",
        expanded = expanded,
        onToggle = { expanded = !expanded }
    )
    if (expanded) {
        Column(
            Modifier.fillMaxWidth()
                .heightIn(max = 220.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(appColors.surface)
                .uiBorder(1.dp, appColors.divider, RoundedCornerShape(10.dp))
                .verticalScroll(rememberScrollState())
        ) {
            DialogDropdownRow(
                title = "不使用人格档案",
                contextWindow = 0,
                selected = selectedId == null,
                already = false,
                onClick = { onPick(null); expanded = false }
            )
            profiles.forEach { profile ->
                HorizontalDivider(color = appColors.divider)
                DialogDropdownRow(
                    title = profile.name + if (profile.available) "" else "（尚未提炼人格）",
                    contextWindow = 0,
                    selected = selectedId == profile.id,
                    already = false,
                    enabled = profile.available,
                    onClick = { onPick(profile.id); expanded = false }
                )
            }
            if (profiles.isEmpty()) {
                HorizontalDivider(color = appColors.divider)
                DropdownHintRow("暂无人格档案，请先在「创作人格」中创建并提炼人格。")
            }
        }
    }
    Text(
        when {
            selectedId != null && selected == null -> "所选档案当前不可用，本次仅注入预设提示词。"
            selected != null && !selected.available -> "该档案尚未提炼人格，暂不注入；提炼完成后会自动生效。"
            else -> "选择后，将在预设提示词之外注入该档案当前生效的人格正文。"
        },
        fontSize = 10.sp,
        lineHeight = 16.sp,
        color = appColors.muted
    )
}

/** 模型详情：布局与「添加模型」保持一致，可修改显示名称、生成参数、能力与预设提示词 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ModelDetailDialog(
    model: AiModel,
    modelPrompts: List<Prompt>,
    creativePersonaProfiles: List<CreativePersonaPromptProfile>,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
    onSave: (AiModel) -> Unit
) {
    var name by remember { mutableStateOf(model.name) }
    var alias by remember { mutableStateOf(model.alias) }
    var temperature by remember { mutableStateOf(model.temperature) }
    var maxTokens by remember { mutableStateOf(if (model.maxTokens > 0) model.maxTokens else 8192) }
    var unlimited by remember { mutableStateOf(model.maxTokens <= 0) }
    var maxContext by remember { mutableStateOf(model.maxContext) }
    var contextWindow by remember { mutableStateOf(model.contextWindow) }
    var systemPrompt by remember { mutableStateOf(model.systemPrompt) }
    var creativePersonaProfileId by remember { mutableStateOf(model.creativePersonaProfileId) }
    var reasoningEnabled by remember { mutableStateOf(model.reasoningEnabled) }
    var reasoningLevel by remember { mutableStateOf(model.reasoningLevel) }
    var webSearchEnabled by remember { mutableStateOf(model.webSearchEnabled) }
    val canSave = name.isNotBlank()

    fun doSave() {
        if (!canSave) return
        onSave(
            model.copy(
                name = name.trim(),
                alias = alias.trim(),
                temperature = temperature,
                maxTokens = if (unlimited) 0 else maxTokens,
                maxContext = maxContext,
                contextWindow = contextWindow,
                systemPrompt = systemPrompt,
                creativePersonaProfileId = creativePersonaProfileId,
                reasoningEnabled = reasoningEnabled,
                reasoningLevel = reasoningLevel,
                webSearchEnabled = webSearchEnabled
            )
        )
    }

    CenteredDialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .heightIn(max = maxHeight * 0.9f)
                .padding(horizontal = 14.dp, vertical = 16.dp)
                .dialogContentTouchShield(),
            shape = RoundedCornerShape(14.dp),
            color = appColors.overlay,
            border = uiBorderStroke(1.dp, appColors.divider),
            shadowElevation = surfaceElevation(16.dp)
        ) {
            Column(Modifier.fillMaxWidth()) {
                // 头部：与「添加模型」一致的图标 + 标题 + 副标题
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 6.dp, top = 16.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(44.dp)
                            .background(
                                appColors.accentSoft,
                                RoundedCornerShape(14.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.AutoAwesome, null, Modifier.size(22.dp), tint = appColors.accent)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("模型设置", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = appColors.text)
                        Text(
                            "${model.name} · ${if (model.custom) "自定义模型" else "厂商模型"}",
                            fontSize = 10.sp,
                            color = appColors.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, "关闭", Modifier.size(18.dp), tint = appColors.muted)
                    }
                }
                HorizontalDivider(color = appColors.divider)

                // 内容区
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    // 模型信息
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        DialogSectionTitle("模型信息")
                        DialogFieldLabel(if (model.custom) "模型（接口名）" else "模型（厂商提供，不可修改）")
                        DialogField(
                            value = name,
                            onValueChange = { name = it },
                            placeholder = "模型接口名",
                            readOnly = !model.custom
                        )
                        DialogFieldLabel("显示名称")
                        DialogField(
                            value = alias,
                            onValueChange = { alias = it },
                            placeholder = "用于区分同类模型"
                        )
                    }

                    // 生成参数
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DialogSectionTitle("生成参数")
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "输出温度",
                                Modifier.weight(1f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = appColors.muted
                            )
                            Text(
                                "%.2f".format(temperature),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = appColors.accent
                            )
                        }
                        Slider(
                            value = temperature,
                            onValueChange = { temperature = it },
                            valueRange = 0f..2f,
                            thumb = {
                                Box(
                                    Modifier
                                        .size(14.dp)
                                        .background(appColors.accent, CircleShape)
                                )
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = appColors.accent,
                                activeTrackColor = appColors.accent,
                                inactiveTrackColor = appColors.divider
                            )
                        )
                        DialogFieldLabel("最大输出 token")
                        DialogField(
                            value = if (unlimited) "" else maxTokens.toString(),
                            onValueChange = { text ->
                                maxTokens = text.filter { it.isDigit() }.take(6).toIntOrNull() ?: 0
                            },
                            keyboardType = KeyboardType.Number,
                            placeholder = if (unlimited) "不限" else "8192",
                            trailing = { DialogUnlimitedToggle(unlimited) { unlimited = it } }
                        )
                        DialogFieldLabel("最大上下文条数")
                        DialogField(
                            value = if (maxContext <= 0) "" else maxContext.toString(),
                            onValueChange = { text ->
                                maxContext = text.filter { it.isDigit() }.take(3).toIntOrNull() ?: 0
                            },
                            keyboardType = KeyboardType.Number,
                            placeholder = if (maxContext <= 0) "不限" else "20",
                            trailing = {
                                DialogUnlimitedToggle(maxContext <= 0) { on ->
                                    maxContext = if (on) 0 else 20
                                }
                            }
                        )
                        DialogFieldLabel("模型最大上下文（tokens）")
                        DialogField(
                            value = if (contextWindow > 0) contextWindow.toString() else "",
                            onValueChange = { text ->
                                contextWindow = text.filter { it.isDigit() }.take(9).toIntOrNull() ?: 0
                            },
                            keyboardType = KeyboardType.Number,
                            placeholder = "例如：114514（留空自动读取，若无则取默认值）"
                        )
                    }

                    // 模型能力
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DialogSectionTitle("模型能力")
                        DialogToggleRow(
                            title = "思考模式",
                            desc = "启用模型的推理/思考能力",
                            checked = reasoningEnabled,
                            onCheckedChange = { reasoningEnabled = it }
                        )
                        if (reasoningEnabled) {
                            Text("思考强度", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = appColors.text)
                            DialogEffortSegments(ReasoningLevel.normalize(reasoningLevel)) {
                                reasoningLevel = it.storage
                            }
                        }
                        HorizontalDivider(color = appColors.divider)
                        DialogToggleRow(
                            title = "联网搜索",
                            desc = "是否开启模型的联网搜索能力",
                            checked = webSearchEnabled,
                            onCheckedChange = { webSearchEnabled = it }
                        )
                    }

                    // 预设提示词
                    DialogSystemPrompt(
                        value = systemPrompt,
                        prompts = modelPrompts,
                        onValueChange = { systemPrompt = it },
                        personaProfiles = creativePersonaProfiles,
                        selectedPersonaId = creativePersonaProfileId,
                        onPersonaChange = { creativePersonaProfileId = it }
                    )
                }

                // 底部按钮
                HorizontalDivider(color = appColors.divider)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = RoundedCornerShape(13.dp),
                        border = uiBorderStroke(1.dp, appColors.divider),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        )
                    ) { Text("删除", fontSize = 12.sp, color = MaterialTheme.colorScheme.error) }
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = RoundedCornerShape(13.dp),
                        border = uiBorderStroke(1.dp, appColors.divider),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.muted)
                    ) { Text("取消", fontSize = 12.sp) }
                    Box(
                        Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(appColors.accent)
                            .clickable(enabled = canSave) { doSave() },
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "保存",
                                color = if (canSave) appColors.onAccent else appColors.onAccent.copy(alpha = 0.75f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowForward,
                                null,
                                Modifier.size(14.dp),
                                tint = if (canSave) appColors.onAccent else appColors.onAccent.copy(alpha = 0.75f)
                            )
                        }
                    }
                }
            }
        }
    }
}


/** 分组标题：紫色小竖条 + 标题 */
@Composable
private fun DialogSectionTitle(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(width = 3.dp, height = 12.dp)
                .background(appColors.accent, RoundedCornerShape(2.dp))
        )
        Spacer(Modifier.width(6.dp))
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = appColors.text)
    }
}

@Composable
private fun DialogFieldLabel(text: String) {
    Text(text, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = appColors.muted)
}

/** 设计稿风格的输入框：白底、10 圆角、1dp 描边，聚焦无额外描边 */
@Composable
private fun DialogField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    readOnly: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    password: Boolean = false,
    multilineMinHeight: Dp = 120.dp,
    trailing: (@Composable () -> Unit)? = null
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = singleLine,
        readOnly = readOnly,
        textStyle = TextStyle(fontSize = 12.sp, color = appColors.text),
        cursorBrush = SolidColor(appColors.accent),
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        modifier = modifier.revealOnIme(),
        decorationBox = { inner ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .then(if (singleLine) Modifier.height(39.dp) else Modifier.heightIn(min = multilineMinHeight))
                    .clip(RoundedCornerShape(10.dp))
                    .background(appColors.surface)
                    .uiBorder(1.dp, appColors.divider, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = if (singleLine) 0.dp else 10.dp),
                verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top
            ) {
                Box(
                    Modifier.weight(1f),
                    // 单行时让文字/光标与外层行同高居中；多行保持顶部对齐
                    contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart
                ) {
                    if (value.isEmpty()) {
                        Text(
                            placeholder,
                            fontSize = 11.sp,
                            color = appColors.muted,
                            // 显式行高：避免继承 Material 默认的 24sp 行高导致占位文字撑高容器、光标贴顶
                            lineHeight = 16.sp,
                            maxLines = if (singleLine) 1 else 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    inner()
                }
                trailing?.invoke()
            }
        }
    )
}

/** 纯下拉框：只展示当前选择，整行点击展开 / 收起列表，不可输入文字 */
@Composable
private fun DialogDropdownField(
    value: String,
    placeholder: String,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(39.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(appColors.surface)
            .uiBorder(1.dp, appColors.divider, RoundedCornerShape(10.dp))
            .clickable { onToggle() }
            .padding(start = 12.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = value.ifEmpty { placeholder },
            modifier = Modifier.weight(1f),
            fontSize = if (value.isEmpty()) 11.sp else 12.sp,
            color = if (value.isEmpty()) appColors.muted else appColors.text,
            lineHeight = 16.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Icon(
            if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
            if (expanded) "收起列表" else "展开列表",
            Modifier.size(20.dp),
            tint = appColors.accent
        )
    }
}

/** 下拉框内的一行模型：名称 + token + 已添加标签 + 勾选状态 */
@Composable
private fun DialogDropdownRow(
    title: String,
    contextWindow: Int,
    selected: Boolean,
    already: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title,
            Modifier.weight(1f),
            fontSize = 12.sp,
            color = when {
                !enabled -> appColors.muted
                selected -> appColors.accent
                else -> appColors.text
            },
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (contextWindow > 0) {
            Text("${contextWindow} token", fontSize = 9.sp, color = appColors.muted)
            Spacer(Modifier.width(6.dp))
        }
        if (already) {
            Text(
                "已添加",
                fontSize = 9.sp,
                color = appColors.accent,
                modifier = Modifier
                    .background(appColors.accentSoft, RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
            Spacer(Modifier.width(6.dp))
        }
        if (selected) {
            Icon(Icons.Filled.Check, "已选择", Modifier.size(14.dp), tint = appColors.accent)
        }
    }
}

/** 下拉框内的提示行（加载中 / 失败可重试 / 空列表） */
@Composable
private fun DropdownHintRow(text: String, onClick: (() -> Unit)? = null) {
    Text(
        text,
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        fontSize = 11.sp,
        color = appColors.muted
    )
}

/** 「不限」小开关：圆圈图标 + 紫色文字 */
@Composable
private fun DialogUnlimitedToggle(on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable { onChange(!on) }
            .padding(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (on) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
            null,
            Modifier.size(14.dp),
            tint = appColors.accent
        )
        Spacer(Modifier.width(4.dp))
        Text("不限", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = appColors.accent)
    }
}

/** 开关行：左侧标题 + 说明，右侧紫色开关 */
@Composable
private fun DialogToggleRow(
    title: String,
    desc: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = appColors.text)
            Text(desc, fontSize = 10.sp, color = appColors.muted)
        }
        DialogSwitchBox(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun DialogSwitchBox(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Box(Modifier.clickable { onCheckedChange(!checked) }) {
        SwitchIndicator(checked)
    }
}


@Composable
private fun PromptDialog(
    initial: Prompt?,
    type: PromptType,
    onDismiss: () -> Unit,
    onSave: (Prompt) -> Unit
) {
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var content by remember { mutableStateOf(initial?.content ?: "") }
    val typeLabel = if (type == PromptType.MODEL) "模型提示词" else "快捷提示词"
    val canSave = title.isNotBlank() && content.isNotBlank()

    fun doSave() {
        if (!canSave) return
        // 新建按当前分类落类型；编辑沿用原记录的类型，绝不因入口变化而改类型
        onSave(
            (initial ?: Prompt(title = title, content = content, type = type))
                .copy(title = title.trim(), content = content)
        )
    }

    CenteredDialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .heightIn(max = maxHeight * 0.9f)
                .padding(horizontal = 16.dp, vertical = 16.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { },
            shape = RoundedCornerShape(24.dp),
            color = overlayColor(MaterialTheme.colorScheme.surface),
            border = uiBorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)),
            shadowElevation = surfaceElevation(22.dp)
        ) {
            Column {
                // 头部：提示词图标 + 标题 + 说明
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 15.dp, end = 16.dp, top = 16.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        painterResource(R.drawable.ic_prompt_pen),
                        contentDescription = null,
                        colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(appColors.accent),
                        modifier = Modifier.size(48.dp).background(appColors.accentSoft, RoundedCornerShape(32))
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (initial == null) "新建$typeLabel" else "编辑$typeLabel",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.text
                        )
                        Text(
                            if (initial == null) "创建一条可重复使用的提示词内容" else "修改这条提示词的标题与内容",
                            fontSize = 10.sp,
                            color = appColors.muted
                        )
                    }
                }
                HorizontalDivider(color = appColors.divider)

                // 内容区
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 17.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // 设计稿中的分组标题：紫色竖条 +「提示词内容」
                    DialogSectionTitle("提示词内容")
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        DialogFieldLabel("提示词标题")
                        DialogField(
                            value = title,
                            onValueChange = { title = it },
                            placeholder = "例如：心理描写"
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        DialogFieldLabel("提示词内容")
                        DialogField(
                            value = content,
                            onValueChange = { content = it },
                            placeholder = "例如：要求仔细描写人物心理与动作",
                            singleLine = false,
                            multilineMinHeight = 193.dp
                        )
                    }
                }

                // 底部按钮
                HorizontalDivider(color = appColors.divider)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = RoundedCornerShape(13.dp),
                        border = uiBorderStroke(1.dp, appColors.divider),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.muted)
                    ) { Text("取消", fontSize = 12.sp) }
                    Box(
                        Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(appColors.accent)
                            .clickable(enabled = canSave) { doSave() },
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (initial == null) "添加提示词" else "保存",
                                color = if (canSave) appColors.onAccent else appColors.onAccent.copy(alpha = 0.75f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowForward,
                                null,
                                Modifier.size(14.dp),
                                tint = if (canSave) appColors.onAccent else appColors.onAccent.copy(alpha = 0.75f)
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 最大输出 token：可切换「不限」（不限时不向接口发送 max_tokens） */
@Composable
private fun MaxTokensSetting(
    maxTokens: Int,
    unlimited: Boolean,
    onTokensChange: (Int) -> Unit,
    onUnlimitedChange: (Boolean) -> Unit
) {
    Text("最大输出 token：${if (unlimited) "不限" else maxTokens.toString()}")
    Row(verticalAlignment = Alignment.CenterVertically) {
        SettingsSwitch(checked = unlimited, onCheckedChange = onUnlimitedChange, label = "最大输出 token")
        Spacer(Modifier.width(8.dp))
        Text("不限（不限制输出长度）", style = MaterialTheme.typography.labelMedium)
    }
    if (!unlimited) {
        Slider(
            value = maxTokens.toFloat(),
            onValueChange = { onTokensChange(it.toInt()) },
            valueRange = 256f..32768f
        )
    }
}

/** 最大上下文：携带的历史消息条数；「不限」时存 0，发送全部历史 */
@Composable
private fun MaxContextSetting(maxContext: Int, onContextChange: (Int) -> Unit) {
    val unlimited = maxContext <= 0
    Text("最大上下文：${if (unlimited) "不限" else "$maxContext 条"}")
    Row(verticalAlignment = Alignment.CenterVertically) {
        SettingsSwitch(checked = unlimited, onCheckedChange = { on -> onContextChange(if (on) 0 else 20) }, label = "最大上下文")
        Spacer(Modifier.width(8.dp))
        Text("不限（携带全部历史消息）", style = MaterialTheme.typography.labelMedium)
    }
    if (!unlimited) {
        Slider(
            value = maxContext.toFloat(),
            onValueChange = { onContextChange(it.toInt().coerceAtLeast(1)) },
            valueRange = 1f..30f,
            steps = 28
        )
    }
    Text(
        if (unlimited) "发送时携带全部历史消息（长对话下前缀更稳定，缓存命中率更高）"
        else "发送时最多携带最近 $maxContext 条历史消息",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/** 备份 / 恢复弹窗里的一行分区复选项 */
@Composable
private fun BackupSectionRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

/** 思考模式：开关 + 思考强度档位（低 / 中 / 高 / 极）；关闭即关闭模型的思考/推理 */
@Composable
private fun ReasoningSetting(
    enabled: Boolean,
    level: String,
    onEnabledChange: (Boolean) -> Unit,
    onLevelChange: (String) -> Unit
) {
    val current = ReasoningLevel.normalize(level)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("思考模式", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.weight(1f))
        SettingsSwitch(checked = enabled, onCheckedChange = onEnabledChange, label = "思考模式")
    }
    Text(
        if (enabled) "已开启：模型先思考再作答，可调思考强度"
        else "已关闭：模型直接作答，不做思考/推理",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    if (enabled) {
        Spacer(Modifier.height(8.dp))
        Text("思考强度：${current.label}")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ReasoningLevel.ordered.forEach { lv ->
                FilterChip(
                    selected = lv == current,
                    onClick = { onLevelChange(lv.storage) },
                    label = { Text(lv.label) }
                )
            }
        }
        Text(
            "低 → 极：数值越大，模型思考越充分（不同模型支持的最高强度不同，超出部分会自动取该模型的最大值）",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
