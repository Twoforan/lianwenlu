package com.lianwenqi.app.ui.screens

import android.net.Uri
import android.widget.Toast
import java.io.IOException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lianwenqi.app.AppContainer
import com.lianwenqi.app.ui.appViewModel
import com.lianwenqi.app.ui.theme.ThemeAccent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 个性化设置：主题、日夜模式与四处独立的背景图。
 *
 * 图片复制、替换与删除都在 [PersonalizationViewModel] 中执行，Composable 只负责展示与触发。
 */
class PersonalizationViewModel(private val container: AppContainer) : ViewModel() {

    private val prefs = container.prefs
    private val store = container.shelfBackgroundStore
    private val aiChatStore = container.aiChatBackgroundStore
    private val agentStore = container.agentBackgroundStore
    private val settingsStore = container.settingsBackgroundStore

    /** 当前可用的书架背景图；文件缺失时视为未设置，自动回退默认背景 */
    val shelfBackgroundPath: StateFlow<String?> = prefs.shelfBackgroundImage
        .map { path -> path?.takeIf { store.isUsable(it) } }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** 当前可用的 AI 聊天背景图；与书架背景图单独保存 */
    val aiChatBackgroundPath: StateFlow<String?> = prefs.aiChatBackgroundImage
        .map { path -> path?.takeIf { aiChatStore.isUsable(it) } }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** 当前可用的 Agent 会话背景图；仅供自动化模式读取 */
    val agentBackgroundPath: StateFlow<String?> = prefs.agentBackgroundImage
        .map { path -> path?.takeIf { agentStore.isUsable(it) } }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val settingsBackgroundPath: StateFlow<String?> = prefs.settingsBackgroundImage
        .map { path -> path?.takeIf { settingsStore.isUsable(it) } }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

    // 页面关闭后仍完成写入。直接由 DataStore 回传选中态，保存失败时不显示错误的选择。
    private fun saveAppearance(write: suspend () -> Unit) {
        container.appScope.launch(Dispatchers.Main.immediate) {
            try {
                write()
            } catch (_: IOException) {
                Toast.makeText(container.context, "外观设置保存失败，请重试", Toast.LENGTH_SHORT).show()
            }
        }
    }

    internal fun selectTheme(theme: ThemeAccent) = saveAppearance { prefs.setThemeAccentId(theme.id) }
    fun selectShelfBorder(enabled: Boolean) = saveAppearance { prefs.setShelfBorder(enabled) }
    fun selectUiBorder(enabled: Boolean) = saveAppearance { prefs.setUiBorder(enabled) }
    fun selectFrostedGlass(enabled: Boolean) = saveAppearance { prefs.setFrostedGlass(enabled) }
    fun selectTransparency(shelf: Boolean, percent: Int) = saveAppearance {
        prefs.setGlassTransparency(shelf, percent)
    }
    fun selectNight(night: Boolean) = saveAppearance { prefs.setNightMode(night) }

    /**
     * 导入或更换背景图：先复制成功并写入配置，再删除旧文件；
     * 写入配置失败时删除刚复制的新文件，保证原背景不受影响。
     */
    fun importImage(uri: Uri, onResult: (String?) -> Unit) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            val oldPath = prefs.shelfBackgroundImage.first()
            store.copyFromUri(uri)
                .onSuccess { newPath ->
                    runCatching { prefs.setShelfBackgroundImage(newPath) }
                        .onSuccess {
                            if (!oldPath.isNullOrBlank() && oldPath != newPath) {
                                store.deleteFile(oldPath)
                            }
                            onResult(null)
                        }
                        .onFailure { error ->
                            store.deleteFile(newPath)
                            onResult("保存背景设置失败：${error.message ?: "未知错误"}")
                        }
                }
                .onFailure { error ->
                    onResult("图片导入失败：${error.message ?: "未知错误"}")
                }
            _busy.value = false
        }
    }

    /** 恢复默认背景：清除配置并删除已不再使用的图片文件 */
    fun restoreDefault(onResult: (String?) -> Unit) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            val oldPath = prefs.shelfBackgroundImage.first()
            runCatching { prefs.setShelfBackgroundImage(null) }
                .onSuccess {
                    store.deleteFile(oldPath)
                    onResult(null)
                }
                .onFailure { error ->
                    onResult("恢复默认失败：${error.message ?: "未知错误"}")
                }
            _busy.value = false
        }
    }

    /** 导入或更换 AI 聊天背景图，与书架背景使用独立配置和文件目录 */
    fun importAiChatBackgroundImage(uri: Uri, onResult: (String?) -> Unit) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            val oldPath = prefs.aiChatBackgroundImage.first()
            aiChatStore.copyFromUri(uri)
                .onSuccess { newPath ->
                    runCatching { prefs.setAiChatBackgroundImage(newPath) }
                        .onSuccess {
                            if (!oldPath.isNullOrBlank() && oldPath != newPath) {
                                aiChatStore.deleteFile(oldPath)
                            }
                            onResult(null)
                        }
                        .onFailure { error ->
                            aiChatStore.deleteFile(newPath)
                            onResult("保存 AI 聊天背景设置失败：${error.message ?: "未知错误"}")
                        }
                }
                .onFailure { error ->
                    onResult("图片导入失败：${error.message ?: "未知错误"}")
                }
            _busy.value = false
        }
    }

    /** 恢复 AI 聊天界面默认背景，不影响书架背景 */
    fun restoreAiChatBackground(onResult: (String?) -> Unit) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            val oldPath = prefs.aiChatBackgroundImage.first()
            runCatching { prefs.setAiChatBackgroundImage(null) }
                .onSuccess {
                    aiChatStore.deleteFile(oldPath)
                    onResult(null)
                }
                .onFailure { error ->
                    onResult("恢复默认失败：${error.message ?: "未知错误"}")
                }
            _busy.value = false
        }
    }

    fun updateBackground(settings: Boolean, uri: Uri?, onResult: (String?) -> Unit) {
        if (_busy.value) return
        _busy.value = true
        val target = if (settings) settingsStore else agentStore
        val paths = if (settings) prefs.settingsBackgroundImage else prefs.agentBackgroundImage
        viewModelScope.launch {
            try {
                val oldPath = paths.first()
                val newPath = uri?.let { target.copyFromUri(it).getOrThrow() }
                try {
                    if (settings) prefs.setSettingsBackgroundImage(newPath)
                    else prefs.setAgentBackgroundImage(newPath)
                } catch (error: IOException) {
                    target.deleteFile(newPath)
                    throw error
                }
                if (oldPath != newPath) target.deleteFile(oldPath)
                onResult(null)
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                onResult("背景图更新失败：${error.message ?: "未知错误"}")
            } finally {
                _busy.value = false
            }
        }
    }
}

@Composable
fun PersonalizationSettingsScreen(onBack: () -> Unit) {
    val vm = appViewModel { PersonalizationViewModel(it) }
    val context = LocalContext.current
    val backgroundPath by vm.shelfBackgroundPath.collectAsState()
    val aiChatBackgroundPath by vm.aiChatBackgroundPath.collectAsState()
    val agentBackgroundPath by vm.agentBackgroundPath.collectAsState()
    val settingsBackgroundPath by vm.settingsBackgroundPath.collectAsState()
    val busy by vm.busy.collectAsState()
    var showRestoreConfirm by rememberSaveable { mutableStateOf(false) }
    var showRestoreAiChatConfirm by rememberSaveable { mutableStateOf(false) }
    var showRestoreAgentConfirm by rememberSaveable { mutableStateOf(false) }
    var showRestoreSettingsConfirm by rememberSaveable { mutableStateOf(false) }

    // 系统图片选择器：取消选择时 uri 为 null，直接忽略
    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            vm.importImage(uri) { error ->
                Toast.makeText(context, error ?: "已设置书架背景图", Toast.LENGTH_SHORT).show()
            }
        }
    }
    val aiChatImagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            vm.importAiChatBackgroundImage(uri) { error ->
                Toast.makeText(context, error ?: "已设置 AI 聊天背景图", Toast.LENGTH_SHORT).show()
            }
        }
    }
    val agentImagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            vm.updateBackground(false, uri) { error ->
                Toast.makeText(context, error ?: "已设置 Agent 背景图", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val settingsImagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            vm.updateBackground(true, uri) { error ->
                Toast.makeText(context, error ?: "设置页背景图已更新", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun pickImage() {
        imagePicker.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    fun pickAiChatImage() {
        aiChatImagePicker.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    fun pickAgentImage() {
        agentImagePicker.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    fun pickSettingsImage() {
        settingsImagePicker.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    PersonalizationSettingsPage(
        shelfBackgroundPath = backgroundPath,
        aiChatBackgroundPath = aiChatBackgroundPath,
        busy = busy,
        onSelectTheme = vm::selectTheme,
        onSelectNight = vm::selectNight,
        onShelfBorder = vm::selectShelfBorder,
        onUiBorder = vm::selectUiBorder,
        onSelectFrostedGlass = vm::selectFrostedGlass,
        onBack = onBack,
        onPickShelfImage = { pickImage() },
        onPickAiChatImage = { pickAiChatImage() },
        onRestoreShelf = { showRestoreConfirm = true },
        onRestoreAiChat = { showRestoreAiChatConfirm = true },
        onTransparency = vm::selectTransparency,
        settingsBackgroundPath = settingsBackgroundPath,
        onPickSettingsImage = { pickSettingsImage() },
        onRestoreSettings = { showRestoreSettingsConfirm = true },
        agentBackgroundPath = agentBackgroundPath,
        onPickAgentImage = { pickAgentImage() },
        onRestoreAgent = { showRestoreAgentConfirm = true }
    )

    if (showRestoreConfirm) {
        PersonalizationRestoreDialog(
            chat = false,
            onDismiss = { showRestoreConfirm = false },
            onConfirm = {
                showRestoreConfirm = false
                vm.restoreDefault { error ->
                    Toast.makeText(context, error ?: "已恢复默认背景", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }
    if (showRestoreAiChatConfirm) {
        PersonalizationRestoreDialog(
            chat = true,
            onDismiss = { showRestoreAiChatConfirm = false },
            onConfirm = {
                showRestoreAiChatConfirm = false
                vm.restoreAiChatBackground { error ->
                    Toast.makeText(context, error ?: "已恢复 AI 聊天默认背景", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }
    if (showRestoreAgentConfirm) {
        PersonalizationRestoreDialog(
            chat = false,
            agent = true,
            onDismiss = { showRestoreAgentConfirm = false },
            onConfirm = {
                showRestoreAgentConfirm = false
                vm.updateBackground(false, null) { error ->
                    Toast.makeText(context, error ?: "已恢复 Agent 默认背景", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }
    if (showRestoreSettingsConfirm) {
        PersonalizationRestoreDialog(
            chat = false,
            settings = true,
            onDismiss = { showRestoreSettingsConfirm = false },
            onConfirm = {
                showRestoreSettingsConfirm = false
                vm.updateBackground(true, null) { error ->
                    Toast.makeText(context, error ?: "已恢复设置页默认背景", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }
}
