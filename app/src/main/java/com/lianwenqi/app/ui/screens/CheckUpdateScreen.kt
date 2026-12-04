package com.lianwenqi.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.CheckCircle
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import com.lianwenqi.app.AppContainer
import com.lianwenqi.app.R
import com.lianwenqi.app.ui.appViewModel
import com.lianwenqi.app.ui.components.CenteredDialogLayout
import com.lianwenqi.app.ui.components.dialogContentTouchShield
import com.lianwenqi.app.update.UpdateCheckResult
import com.lianwenqi.app.update.UpdateDownloadPhase
import com.lianwenqi.app.update.UpdateDownloadState
import com.lianwenqi.app.update.UpdateManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.util.Locale

class CheckUpdateViewModel(container: AppContainer) : ViewModel() {
    private val checker = container.updateChecker
    val updates = UpdateManager.get(container.context)
    val currentVersion: String = checker.currentVersionName()
    val checking = MutableStateFlow(false)
    val result = MutableStateFlow<UpdateCheckResult?>(null)
    val starting = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)

    fun check() {
        if (checking.value || starting.value || updates.state.value.isActive) return
        viewModelScope.launch {
            checking.value = true
            message.value = null
            try {
                result.value = checker.check()
            } finally {
                checking.value = false
            }
        }
    }

    fun download(onStarted: () -> Unit) {
        val info = (result.value as? UpdateCheckResult.Newer)?.info ?: return
        if (starting.value || updates.state.value.isActive) return
        starting.value = true
        message.value = null
        viewModelScope.launch {
            try {
                updates.start(info)
                onStarted()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message.value = e.message ?: "无法启动更新，请重试"
            } finally {
                starting.value = false
            }
        }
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

/** 由 Navigation 的 dialog 目的地承载；关闭弹窗不会取消已持久化的下载。 */
@Composable
fun CheckUpdateScreen(onBack: () -> Unit) {
    val vm = appViewModel { CheckUpdateViewModel(it) }
    val context = LocalContext.current
    val checking by vm.checking.collectAsState()
    val result by vm.result.collectAsState()
    val download by vm.updates.state.collectAsState()
    val starting by vm.starting.collectAsState()
    val message by vm.message.collectAsState()
    var backgroundRequested by remember { mutableStateOf(false) }
    var requestingNotifications by remember { mutableStateOf(false) }
    var canInstall by remember { mutableStateOf(vm.updates.canInstallPackages()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    LaunchedEffect(vm) {
        if (!vm.updates.state.value.isActive && vm.updates.state.value.phase != UpdateDownloadPhase.READY) {
            vm.check()
        }
    }
    LaunchedEffect(lifecycle, vm) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            canInstall = vm.updates.canInstallPackages()
        }
    }

    fun startDownload(background: Boolean) {
        vm.download {
            if (background) {
                Toast.makeText(context, "已转入后台更新，可继续使用应用", Toast.LENGTH_SHORT).show()
            }
            // 任一下载方式成功启动后立即关闭弹窗；关闭入口本身仍不会发起下载。
            onBack()
        }
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        requestingNotifications = false
        if (!granted) {
            Toast.makeText(context, "通知未开启，下载完成后可返回应用安装", Toast.LENGTH_LONG).show()
        }
        startDownload(backgroundRequested)
    }
    fun requestDownload(background: Boolean) {
        if (requestingNotifications || starting || download.isActive) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            backgroundRequested = background
            requestingNotifications = true
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            startDownload(background)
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
        onBackgroundUpdate = { requestDownload(true) },
        onInstall = { vm.updates.install() },
        onAllowInstall = { vm.updates.openUnknownSourceSettings() },
        onOpenRelease = {
            (result as? UpdateCheckResult.Newer)?.info?.htmlUrl?.let(vm.updates::openReleasePage)
        },
        onDismiss = onBack
    )
}

private class UpdateDialogColors(dark: Boolean) {
    val surface = if (dark) Color(0xFF201F28) else Color.White
    val text = if (dark) Color(0xFFF2EFF7) else Color(0xFF1C2030)
    val muted = if (dark) Color(0xFFAAA5B8) else Color(0xFF70798C)
    val line = if (dark) Color(0xFF373340) else Color(0xFFEAECF2)
    val accent = if (dark) Color(0xFFB0A7FF) else Color(0xFF6658E8)
    val onAccent = if (dark) Color(0xFF231A54) else Color.White
    val soft = if (dark) Color(0xFF302A4D) else Color(0xFFF0EFFF)
    val row = if (dark) Color(0xFF292630) else Color(0xFFF8F8FB)
    val success = if (dark) Color(0xFF88D8B0) else Color(0xFF29976B)
    val error = if (dark) Color(0xFFFFADA7) else Color(0xFFC94343)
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
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val colors = remember(dark) { UpdateDialogColors(dark) }
    val info = (result as? UpdateCheckResult.Newer)?.info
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
        info != null -> "发现新版本"
        else -> "让创作体验保持最新"
    }
    val statusDescription = when {
        ready -> "${version?.let { "v$it " }.orEmpty()}已下载，可随时继续安装。"
        active -> "关闭弹窗或切换页面，下载仍会继续。"
        failed -> download.error ?: "请检查网络连接后重试。"
        checking -> "正在获取版本信息，请稍候…"
        result is UpdateCheckResult.Failed -> result.message
        result == UpdateCheckResult.UpToDate -> "当前版本已包含最新的功能与改进。"
        info != null -> "v${info.versionName} 已发布，更新体验最新改进。"
        else -> "检查新版本，获取功能优化与问题修复。"
    }
    val statusColor = when {
        failed || (!active && !ready && result is UpdateCheckResult.Failed) -> colors.error
        ready || result == UpdateCheckResult.UpToDate -> colors.success
        else -> colors.accent
    }

    CenteredDialogLayout(
        onDismissRequest = onDismiss,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp)
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth().heightIn(max = maxHeight)
                .dialogContentTouchShield(),
            shape = RoundedCornerShape(16.dp),
            color = colors.surface,
            contentColor = colors.text,
            border = BorderStroke(1.dp, colors.line),
            shadowElevation = 16.dp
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
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("更新内容", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text("v${info.versionName}", color = colors.accent, fontSize = 11.sp)
                            }
                            Text(
                                info.releaseNotes,
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(colors.row).padding(12.dp),
                                color = colors.muted, fontSize = 12.sp, lineHeight = 20.sp
                            )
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
                            UpdatePrimaryButton("后台更新", colors, onDismiss, enabled = !starting)
                            Text("可关闭此弹窗，继续你的创作", Modifier.align(Alignment.CenterHorizontally), color = colors.muted, fontSize = 11.sp)
                        }
                        ready -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            UpdateSecondaryButton("稍后安装", colors, onDismiss, Modifier.weight(1f))
                            UpdatePrimaryButton(if (canInstall) "立即安装" else "授权并安装", colors, onInstall, Modifier.weight(1f))
                        }
                        info?.apkUrl != null && !checking -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            UpdateSecondaryButton("后台更新", colors, onBackgroundUpdate, Modifier.weight(1f))
                            UpdatePrimaryButton(if (failed) "重新下载" else "下载并安装", colors, onDownload, Modifier.weight(1f))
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
        border = BorderStroke(1.dp, colors.line), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.accent)
    ) { Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium) }
}

private fun updateSize(bytes: Long): String =
    if (bytes < 1024 * 1024) "${bytes.coerceAtLeast(0) / 1024} KB"
    else String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0))
