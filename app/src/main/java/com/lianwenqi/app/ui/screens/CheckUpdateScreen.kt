package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.theme.overlayColor
import com.lianwenqi.app.ui.theme.surfaceElevation
import com.lianwenqi.app.ui.theme.uiBorderStroke
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.InstallMobile
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import com.lianwenqi.app.ui.theme.AppPalette
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.AppContainer
import com.lianwenqi.app.R
import com.lianwenqi.app.ui.appViewModel
import com.lianwenqi.app.ui.components.CenteredDialogLayout
import com.lianwenqi.app.ui.components.dialogContentTouchShield
import com.lianwenqi.app.update.UpdateCheckResult
import com.lianwenqi.app.update.UpdateDownloadPhase
import com.lianwenqi.app.update.UpdateDownloadState
import com.lianwenqi.app.update.UpdateInfo
import com.lianwenqi.app.update.UpdateManager
import com.lianwenqi.app.update.updateCheckCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale

class CheckUpdateViewModel(
    container: AppContainer,
    private val checkForUpdate: suspend () -> UpdateCheckResult = container.updateChecker::check,
    private val enqueueDownload: suspend (UpdateInfo) -> Unit =
        UpdateManager.get(container.context)::start
) : ViewModel() {
    private val checker = container.updateChecker
    private val checkCache = updateCheckCache(container.context)
    val updates = UpdateManager.get(container.context)
    val currentVersion: String = checker.currentVersionName()
    val checking = MutableStateFlow(false)
    val result = MutableStateFlow<UpdateCheckResult?>(null)
    val starting = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)
    private var checkJob: Job? = null
    private var downloadJob: Job? = null
    var isClosed: Boolean = false
        private set

    fun check() = checkInitial(null)

    fun checkInitial(initialResult: UpdateCheckResult.Newer?) {
        if (isClosed || checking.value || starting.value) return
        checking.value = true
        message.value = null
        checkJob = viewModelScope.launch {
            try {
                updates.awaitCancellation()
                if (isClosed || updates.state.value.isActive || updates.state.value.phase == UpdateDownloadPhase.READY) {
                    return@launch
                }
                result.value = null
                val checked = initialResult ?: checkForUpdate()
                if (!isClosed) {
                    result.value = checkCache.resolve(checked, checker.currentVersionCode())
                }
            } finally {
                checking.value = false
            }
        }
    }

    fun download(onStarted: () -> Unit = {}) {
        val info = (result.value as? UpdateCheckResult.Newer)?.info ?: return
        if (isClosed || starting.value || updates.state.value.isActive) return
        starting.value = true
        message.value = null
        downloadJob = viewModelScope.launch {
            try {
                enqueueDownload(info)
                if (!isClosed) onStarted()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isClosed) message.value = e.message ?: "无法启动更新，请重试"
            } finally {
                starting.value = false
            }
        }
    }

    /** Only the explicit close cancels Work; a background exit lets durable enqueue finish. */
    fun close(cancelDownload: Boolean): Boolean {
        if (isClosed) return false
        isClosed = true
        checkJob?.cancel()
        if (cancelDownload) {
            downloadJob?.cancel()
            updates.cancelDownload()
        }
        checking.value = false
        result.value = null
        message.value = null
        return true
    }
}

/** 绑定 Activity 生命周期而非弹窗生命周期，离开设置后也能继续完成安装交接。 */
@Composable
fun UpdateInstallationEffect() {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val updates = remember(context) { UpdateManager.get(context) }
    LaunchedEffect(updates, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            updates.state.collect { state ->
                if (state.phase == UpdateDownloadPhase.READY) {
                    updates.installReadyUpdateAutomatically()
                }
            }
        }
    }
}

/** Navigation hosts the window; only explicit backgrounding preserves an active download. */
@Composable
fun CheckUpdateScreen(initialResult: UpdateCheckResult.Newer? = null, onBack: () -> Unit) {
    val vm = appViewModel { CheckUpdateViewModel(it) }
    val context = LocalContext.current
    val checking by vm.checking.collectAsState()
    val result by vm.result.collectAsState()
    val download by vm.updates.state.collectAsState()
    val starting by vm.starting.collectAsState()
    val message by vm.message.collectAsState()
    var backgroundRequested by rememberSaveable { mutableStateOf(false) }
    var requestingNotifications by rememberSaveable { mutableStateOf(false) }
    var closeRequested by rememberSaveable { mutableStateOf(false) }
    var canInstall by remember { mutableStateOf(vm.updates.canInstallPackages()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    LaunchedEffect(vm) {
        if (vm.result.value == null) vm.checkInitial(initialResult)
    }
    LaunchedEffect(lifecycle, vm) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            canInstall = vm.updates.canInstallPackages()
        }
    }

    LaunchedEffect(closeRequested, lifecycle) {
        if (closeRequested) {
            // Navigation rejects pops while this destination is paused by a permission screen.
            // Keep the close intent across recreation and perform the pop once it is resumed.
            lifecycle.currentStateFlow.first { it == Lifecycle.State.RESUMED }
            onBack()
        }
    }

    fun closeDialog(cancelDownload: Boolean) {
        requestingNotifications = false
        backgroundRequested = false
        if (vm.close(cancelDownload)) closeRequested = true
    }
    fun backgroundDownload() {
        Toast.makeText(context, "已转入后台下载，可继续使用应用", Toast.LENGTH_SHORT).show()
        closeDialog(cancelDownload = false)
    }
    fun startDownload(background: Boolean) {
        if (vm.isClosed) return
        vm.download {
            if (background || backgroundRequested) backgroundDownload()
        }
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!requestingNotifications || vm.isClosed) return@rememberLauncherForActivityResult
        requestingNotifications = false
        if (!granted) {
            Toast.makeText(context, "通知未开启，下载完成后可返回应用安装", Toast.LENGTH_LONG).show()
        }
        startDownload(backgroundRequested)
    }
    fun requestDownload(background: Boolean) {
        if (vm.isClosed || requestingNotifications || starting || download.isActive) return
        backgroundRequested = background
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestingNotifications = true
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            startDownload(background)
        }
    }
    fun requestBackgroundDownload() {
        when {
            vm.isClosed -> Unit
            requestingNotifications -> backgroundRequested = true
            starting || download.isActive -> backgroundDownload()
            else -> requestDownload(true)
        }
    }

    CheckUpdateDialogContent(
        currentVersion = vm.currentVersion,
        checking = checking,
        result = result,
        download = download,
        starting = starting || requestingNotifications,
        message = message,
        canInstall = canInstall,
        onCheck = vm::check,
        onDownload = { requestDownload(false) },
        onBackgroundUpdate = ::requestBackgroundDownload,
        onInstall = { vm.updates.install() },
        onAllowInstall = { vm.updates.openUnknownSourceSettings() },
        onOpenRelease = {
            (result as? UpdateCheckResult.Newer)?.info?.htmlUrl?.let(vm.updates::openReleasePage)
        },
        onDismiss = { closeDialog(cancelDownload = true) }
    )
}

private class UpdateDialogColors(palette: AppPalette) {
    val surface = palette.surface
    val text = palette.text
    val muted = palette.muted
    val line = palette.divider
    val accent = palette.accent
    val onAccent = palette.onAccent
    val soft = palette.accentSoft
    val row = palette.page
    val success = palette.success
    val error = palette.danger
}

@Composable
internal fun CheckUpdateDialogContent(
    currentVersion: String,
    checking: Boolean,
    result: UpdateCheckResult?,
    download: UpdateDownloadState,
    starting: Boolean = false,
    message: String? = null,
    canInstall: Boolean = true,
    onCheck: () -> Unit,
    onDownload: () -> Unit,
    onBackgroundUpdate: () -> Unit,
    onInstall: () -> Unit,
    onAllowInstall: () -> Unit,
    onOpenRelease: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = appColors
    val colors = remember(palette) { UpdateDialogColors(palette) }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val newer = result as? UpdateCheckResult.Newer
    val info = newer?.info
    val cachedResult = newer?.takeIf { it.fromCache }
    val active = download.isActive || starting
    val ready = download.phase == UpdateDownloadPhase.READY
    val failed = download.phase == UpdateDownloadPhase.FAILED
    val version = if (active || ready || failed) download.versionName ?: info?.versionName else info?.versionName
    val statusTitle = when {
        ready -> "安装包已就绪"
        active -> if (download.phase == UpdateDownloadPhase.DOWNLOADING) "正在下载更新" else "正在准备下载"
        failed -> "下载未完成"
        checking -> "正在检查新版本"
        result is UpdateCheckResult.Failed -> "暂时无法检查更新"
        result == UpdateCheckResult.UpToDate -> "已是最新版本"
        cachedResult != null -> "已知有新版本"
        info != null -> "发现新版本"
        else -> "让创作体验保持最新"
    }
    val statusDescription = when {
        ready -> "${version?.let { "v$it " }.orEmpty()}已下载，可随时继续安装。"
        active -> "可在此查看进度；点“后台下载”继续使用应用，右上角关闭会停止下载。"
        failed -> download.error ?: "请检查网络连接后重试。"
        checking -> "正在获取版本信息，请稍候…"
        result is UpdateCheckResult.Failed -> result.message
        result == UpdateCheckResult.UpToDate -> "当前版本已包含最新的功能与改进。"
        cachedResult != null ->
            "上次成功检查到 v${cachedResult.info.versionName}，仍可继续下载；本次刷新失败：" +
                "${cachedResult.refreshError ?: "暂时无法连接网络"}。"
        info != null -> "v${info.versionName} 已发布，更新体验最新改进。"
        else -> "检查新版本，获取功能优化与问题修复。"
    }
    val statusColor = when {
        failed || (!active && !ready && result is UpdateCheckResult.Failed) -> colors.error
        ready || result == UpdateCheckResult.UpToDate -> colors.success
        else -> colors.accent
    }

    val nativeDialogOwner = (LocalView.current.parent as? DialogWindowProvider)
        ?.window?.callback as? OnBackPressedDispatcherOwner
    if (nativeDialogOwner != null) {
        // Bind only Back to the native Dialog lifecycle, keeping its default callback from
        // registering after ours and swallowing the event. Navigation keeps its own owner.
        CompositionLocalProvider(
            LocalOnBackPressedDispatcherOwner provides nativeDialogOwner,
            LocalLifecycleOwner provides nativeDialogOwner
        ) {
            BackHandler { if (!active) onDismiss() }
        }
    } else {
        BackHandler { if (!active) onDismiss() }
    }
    CenteredDialogLayout(
        onDismissRequest = { if (!active) onDismiss() },
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp)
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth().heightIn(max = maxHeight)
                .dialogContentTouchShield(),
            shape = RoundedCornerShape(16.dp),
            color = overlayColor(colors.surface),
            contentColor = colors.text,
            border = uiBorderStroke(1.dp, colors.line),
            shadowElevation = surfaceElevation(16.dp)
        ) {
            Column {
                Row(
                    Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp, top = 14.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(colors.soft),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(painterResource(R.drawable.ic_settings_update), null, Modifier.size(26.dp), tint = colors.accent)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("检查更新", fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
                        Text("每一次更新，都为更流畅的创作", color = colors.muted, fontSize = 11.sp, lineHeight = 16.sp)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, "关闭检查更新", Modifier.size(20.dp), tint = colors.muted)
                    }
                }
                HorizontalDivider(color = colors.line)
                Column(
                    Modifier.weight(1f, fill = false).fillMaxWidth()
                        .verticalScroll(rememberScrollState()).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(colors.row).padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("炼文炉", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text("当前版本", color = colors.muted, fontSize = 11.sp)
                            var showSupport by rememberSaveable { mutableStateOf(false) }
                            TextButton(onClick = { showSupport = true }) {
                                Text("请作者喝杯奶茶 ☕", color = colors.accent, fontSize = 13.sp)
                            }
                            if (showSupport) AuthorSupportDialog { showSupport = false }
                        }
                        Text(
                            "v$currentVersion", Modifier.clip(RoundedCornerShape(8.dp)).background(colors.soft)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            color = colors.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(
                            when {
                                ready -> Icons.Outlined.InstallMobile
                                failed || result is UpdateCheckResult.Failed -> Icons.Outlined.ErrorOutline
                                result == UpdateCheckResult.UpToDate -> Icons.Outlined.CheckCircle
                                else -> Icons.Outlined.CloudDownload
                            }, null, Modifier.padding(top = 2.dp).size(22.dp), tint = statusColor
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(statusTitle, color = statusColor, fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
                            Text(statusDescription, color = colors.muted, fontSize = 12.sp, lineHeight = 19.sp)
                        }
                    }
                    if (checking || active) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            val total = download.totalBytes
                            val fraction = if (total > 0) (download.downloadedBytes.toFloat() / total).coerceIn(0f, 1f) else 0f
                            if (!checking && total > 0) {
                                LinearProgressIndicator(
                                    progress = { fraction }, modifier = Modifier.fillMaxWidth(),
                                    color = colors.accent, trackColor = colors.soft
                                )
                            } else {
                                LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.accent, trackColor = colors.soft)
                            }
                            if (active) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(
                                        if (total > 0) "${updateSize(download.downloadedBytes)} / ${updateSize(total)}"
                                        else if (download.downloadedBytes > 0) "已下载 ${updateSize(download.downloadedBytes)}" else "正在连接下载服务…",
                                        color = colors.muted, fontSize = 11.sp
                                    )
                                    if (total > 0) Text("${(fraction * 100).toInt()}%", color = colors.accent, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                    if (info?.releaseNotes?.isNotBlank() == true) {
                        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("更新内容", Modifier.weight(1f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text("v${info.versionName}", color = colors.accent, fontSize = 11.sp)
                                IconButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(info.releaseNotes))
                                        Toast.makeText(context, "已复制更新内容", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(Icons.Outlined.ContentCopy, "复制更新内容", Modifier.size(18.dp), tint = colors.accent)
                                }
                            }
                            SelectionContainer {
                                Text(
                                    info.releaseNotes,
                                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(colors.row).padding(12.dp),
                                    color = colors.muted, fontSize = 12.sp, lineHeight = 20.sp
                                )
                            }
                        }
                    }
                    AuthorQqContactCard(
                        background = colors.row,
                        foreground = colors.text,
                        muted = colors.muted,
                        accent = colors.accent
                    )
                    if (info != null || active || ready) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Outlined.NotificationsNone, null, Modifier.size(17.dp), tint = colors.muted)
                            Text(
                                "下载完成后自动打开系统安装确认；应用在后台时，可通过通知继续安装。",
                                color = colors.muted, fontSize = 11.sp, lineHeight = 17.sp
                            )
                        }
                        if (!canInstall) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("首次更新需允许安装应用", Modifier.weight(1f), color = colors.muted, fontSize = 11.sp)
                                TextButton(
                                    onClick = onAllowInstall,
                                    colors = ButtonDefaults.textButtonColors(contentColor = colors.accent),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                ) { Text("去授权", fontSize = 12.sp) }
                            }
                        }
                    }
                    val actionError = message ?: download.error?.takeUnless { failed }
                    if (actionError != null) Text(actionError, color = colors.error, fontSize = 12.sp, lineHeight = 18.sp)
                }
                HorizontalDivider(color = colors.line)
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    when {
                        active -> {
                            UpdatePrimaryButton("后台下载", colors, onBackgroundUpdate)
                            Text("后台下载会继续任务；右上角关闭会停止下载", Modifier.align(Alignment.CenterHorizontally), color = colors.muted, fontSize = 11.sp)
                        }
                        ready -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            UpdateSecondaryButton("稍后安装", colors, onDismiss, Modifier.weight(1f))
                            UpdatePrimaryButton(if (canInstall) "立即安装" else "授权并安装", colors, onInstall, Modifier.weight(1f))
                        }
                        info?.apkUrl != null && !checking -> Column(
                            Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                UpdateSecondaryButton("后台下载", colors, onBackgroundUpdate, Modifier.weight(1f))
                                UpdatePrimaryButton(if (failed) "重新下载" else "下载并安装", colors, onDownload, Modifier.weight(1f))
                            }
                            if (cachedResult != null) {
                                TextButton(
                                    onClick = onCheck,
                                    colors = ButtonDefaults.textButtonColors(contentColor = colors.accent),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                ) { Text("重新检查", fontSize = 12.sp) }
                            }
                        }
                        info != null && !checking -> {
                            Text("此版本未提供安装包，可前往发布页查看。", color = colors.muted, fontSize = 11.sp)
                            UpdatePrimaryButton("前往发布页", colors, onOpenRelease)
                        }
                        else -> UpdatePrimaryButton(if (checking) "检查中…" else "重新检查", colors, onCheck, enabled = !checking)
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdatePrimaryButton(
    label: String,
    colors: UpdateDialogColors,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Button(
        onClick = onClick, enabled = enabled, modifier = modifier.fillMaxWidth().heightIn(min = 46.dp),
        shape = RoundedCornerShape(12.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.accent, contentColor = colors.onAccent,
            disabledContainerColor = colors.soft, disabledContentColor = colors.muted
        )
    ) { Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
}

@Composable
private fun UpdateSecondaryButton(label: String, colors: UpdateDialogColors, onClick: () -> Unit, modifier: Modifier) {
    OutlinedButton(
        onClick = onClick, modifier = modifier.heightIn(min = 46.dp), shape = RoundedCornerShape(12.dp),
        border = uiBorderStroke(1.dp, colors.line), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.accent)
    ) { Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium) }
}

private fun updateSize(bytes: Long): String =
    if (bytes < 1024 * 1024) "${bytes.coerceAtLeast(0) / 1024} KB"
    else String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0))

@Composable
private fun AuthorSupportDialog(onDismiss: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("请作者喝杯奶茶 ☕") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                androidx.compose.foundation.Image(
                    painter = androidx.compose.ui.res.painterResource(R.drawable.author_wechat),
                    contentDescription = "作者微信收款码",
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp)
                )
                Text("炼文炉由个人独立开发和维护。")
                Text("如果它让你的创作变得更加轻松，欢迎请作者喝杯奶茶，支持后续开发与维护。")
                Text("赞赏完全自愿，不影响任何功能的使用，也不附带额外权益。")
                Text("感谢每一位使用炼文炉的你。")
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } }
    )
}
