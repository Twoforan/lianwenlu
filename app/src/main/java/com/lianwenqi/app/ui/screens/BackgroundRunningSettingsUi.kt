package com.lianwenqi.app.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lianwenqi.app.AppContainer
import com.lianwenqi.app.background.BackgroundRunningController
import com.lianwenqi.app.background.BackgroundRunningPermissionState
import com.lianwenqi.app.background.BackgroundRunningPermissions
import com.lianwenqi.app.ui.appViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class BackgroundRunningSettingsViewModel(container: AppContainer) : ViewModel() {
    private val prefs = container.prefs
    private val controller: BackgroundRunningController = container.backgroundRunningController
    val enabled: StateFlow<Boolean> = prefs.backgroundRunning.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        false
    )
    val running: StateFlow<Boolean> = controller.running
    val nightMode: StateFlow<Boolean> = prefs.nightMode.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        false
    )
    val error: StateFlow<String?> = controller.error

    fun setEnabled(value: Boolean) {
        viewModelScope.launch { controller.setEnabled(value) }
    }

    fun refresh() = controller.refresh()
}

private data class BackgroundPalette(
    val page: Color,
    val card: Color,
    val title: Color,
    val body: Color,
    val accent: Color,
    val accentSoft: Color,
    val border: Color
)

private fun backgroundPalette(nightMode: Boolean) = BackgroundPalette(
    page = settingsPageBackground(nightMode),
    card = if (nightMode) Color(0xFF201F28) else Color.White,
    title = if (nightMode) Color(0xFFF2EFF7) else Color(0xFF202133),
    body = if (nightMode) Color(0xFFA6A1B3) else Color(0xFF70798C),
    accent = if (nightMode) Color(0xFF9F94FF) else Color(0xFF6658E8),
    accentSoft = if (nightMode) Color(0xFF302A4D) else Color(0xFFF0EFFF),
    border = if (nightMode) Color(0xFF34313F) else Color(0xFFE8EAF0)
)

/** 后台运行设置：展示系统实时授权状态，并在全部条件满足后才允许开启。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackgroundRunningSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val vm = appViewModel { BackgroundRunningSettingsViewModel(it) }
    val enabled by vm.enabled.collectAsState()
    val running by vm.running.collectAsState()
    val nightMode by vm.nightMode.collectAsState()
    val error by vm.error.collectAsState()
    val palette = backgroundPalette(nightMode)
    var permissionState by remember {
        mutableStateOf(BackgroundRunningPermissions.read(context))
    }
    var pendingEnable by rememberSaveable { mutableStateOf(false) }
    var showBatteryPermissionDialog by remember { mutableStateOf(false) }

    fun refreshPermission() {
        // Always read Android's current state; returning from Settings alone is not authorization.
        permissionState = BackgroundRunningPermissions.read(context)
        vm.refresh()
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        refreshPermission()
    }

    fun continueEnableFlow() {
        val current = BackgroundRunningPermissions.read(context)
        permissionState = current
        vm.refresh()
        when {
            current.canRun -> {
                pendingEnable = false
                vm.setEnabled(true)
            }
            !current.batteryExempt -> showBatteryPermissionDialog = true
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !current.notificationPermissionGranted -> {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            !current.notificationsEnabled -> {
                if (!openBackgroundNotificationSettings(context)) openAppDetailsSettings(context)
            }
            !current.channelEnabled -> {
                if (!openBackgroundNotificationSettings(
                        context,
                        BackgroundRunningPermissions.CHANNEL_ID
                    )
                ) {
                    openAppDetailsSettings(context)
                }
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshPermission()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(context) {
        BackgroundRunningPermissions.ensureChannel(context)
        refreshPermission()
    }

    LaunchedEffect(permissionState, pendingEnable) {
        // A pending request can complete only after every required system setting reads as granted.
        if (pendingEnable && permissionState.canRun) {
            pendingEnable = false
            vm.setEnabled(true)
        }
    }

    if (showBatteryPermissionDialog) {
        AlertDialog(
            onDismissRequest = {
                showBatteryPermissionDialog = false
                pendingEnable = false
            },
            title = { Text("需要允许后台运行") },
            text = {
                Text(
                    "请允许炼文炉的电池使用不受限制。返回本页后会重新读取系统授权状态；完成电池、通知和常驻通知渠道的全部要求后，后台运行才会开启。"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showBatteryPermissionDialog = false
                    pendingEnable = true
                    if (!openBackgroundRunningPermissionSettings(context)) {
                        openAppDetailsSettings(context)
                    }
                }) { Text("去设置") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showBatteryPermissionDialog = false
                    pendingEnable = false
                }) { Text("稍后") }
            }
        )
    }

    Scaffold(
        containerColor = palette.page,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "后台运行",
                        color = palette.title,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = palette.title)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = palette.page,
                    titleContentColor = palette.title
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.page)
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            BackgroundIntroCard(palette)
            BackgroundSwitchCard(
                palette = palette,
                enabled = enabled && permissionState.canRun,
                pendingEnable = pendingEnable,
                missingPermissionMessage = permissionState.missingPermissionMessage,
                running = running,
                onCheckedChange = { checked ->
                    if (!checked) {
                        pendingEnable = false
                        showBatteryPermissionDialog = false
                        vm.setEnabled(false)
                    } else if (permissionState.canRun) {
                        vm.setEnabled(true)
                    } else {
                        pendingEnable = true
                        continueEnableFlow()
                    }
                },
                onCancelPending = {
                    pendingEnable = false
                    showBatteryPermissionDialog = false
                    vm.setEnabled(false)
                },
                onContinuePending = ::continueEnableFlow
            )
            RunningStatusCard(
                palette = palette,
                enabled = enabled,
                running = running,
                error = error
            )
            PermissionStatusCard(
                palette = palette,
                state = permissionState,
                onOpenBatterySettings = { showBatteryPermissionDialog = true },
                onRequestNotificationPermission = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                },
                onOpenNotificationSettings = {
                    if (!openBackgroundNotificationSettings(context)) openAppDetailsSettings(context)
                },
                onOpenChannelSettings = {
                    if (!openBackgroundNotificationSettings(
                            context,
                            BackgroundRunningPermissions.CHANNEL_ID
                        )
                    ) {
                        openAppDetailsSettings(context)
                    }
                }
            )
            PermissionGuideCard(palette)
        }
    }
}

@Composable
private fun BackgroundIntroCard(palette: BackgroundPalette) {
    InfoCard(palette) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier
                    .size(46.dp)
                    .background(palette.accentSoft, RoundedCornerShape(12.dp)),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Default.BatteryChargingFull, null, tint = palette.accent, modifier = Modifier.size(25.dp))
            }
            Spacer(Modifier.size(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("后台生成与常驻服务", color = palette.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "开启后立即启动前台服务并显示常驻通知；AI 请求结束后服务仍保持，直到手动关闭。系统或厂商策略仍可能限制后台任务。",
                    color = palette.body,
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
            }
        }
    }
}

@Composable
private fun BackgroundSwitchCard(
    palette: BackgroundPalette,
    enabled: Boolean,
    pendingEnable: Boolean,
    missingPermissionMessage: String?,
    running: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onCancelPending: () -> Unit,
    onContinuePending: () -> Unit
) {
    InfoCard(palette) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    role = Role.Switch
                    stateDescription = if (enabled) "已开启" else "已关闭"
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("后台运行", color = palette.title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text(
                    when {
                        pendingEnable -> "待授权开启：完成全部系统授权后才会启用"
                        enabled && running -> "已开启，常驻前台服务正在运行"
                        enabled -> "已开启，服务当前未报告运行状态"
                        else -> "开启后会先核验并引导完成所需授权"
                    },
                    color = palette.body,
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
            }
            Switch(
                checked = enabled,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = palette.accent,
                    uncheckedTrackColor = palette.border,
                    uncheckedBorderColor = palette.border
                )
            )
        }
        if (pendingEnable) {
            Spacer(Modifier.height(6.dp))
            Text(
                "还缺少：${missingPermissionMessage ?: "请重新读取系统授权状态"}",
                color = palette.body,
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onContinuePending) { Text("继续授权") }
                TextButton(onClick = onCancelPending) { Text("取消待开启") }
            }
        }
    }
}

@Composable
private fun RunningStatusCard(
    palette: BackgroundPalette,
    enabled: Boolean,
    running: Boolean,
    error: String?
) {
    InfoCard(palette) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Info, null, tint = palette.accent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.size(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    if (running) "常驻前台服务正在运行" else "常驻前台服务当前未运行",
                    color = palette.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    when {
                        running -> "通知会持续显示；AI 请求结束后仍保持运行，直到关闭后台运行。"
                        enabled -> "后台运行设置已开启，但服务当前未报告运行；返回应用后可查看错误信息并重试。"
                        else -> "开启后台运行后，服务会按系统要求显示常驻通知。"
                    },
                    color = palette.body,
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
                if (!error.isNullOrBlank()) {
                    Text(error, color = Color(0xFFC62828), fontSize = 12.sp, lineHeight = 18.sp)
                }
            }
        }
    }
}

@Composable
private fun PermissionStatusCard(
    palette: BackgroundPalette,
    state: BackgroundRunningPermissionState,
    onOpenBatterySettings: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenChannelSettings: () -> Unit
) {
    InfoCard(palette) {
        Text("授权状态", color = palette.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        PermissionStatusRow(
            palette = palette,
            title = "电池不受限制",
            detail = if (state.batteryExempt) "系统电池优化豁免已开启。" else "系统仍可按电池优化策略限制后台活动。",
            granted = state.batteryExempt,
            actionLabel = if (state.batteryExempt) null else "去授权",
            onAction = onOpenBatterySettings
        )
        PermissionStatusRow(
            palette = palette,
            title = "通知运行时授权（Android 13+）",
            detail = if (state.notificationPermissionGranted) "通知授权已允许。" else "未授权时无法可靠展示前台服务通知；开启时会请求 POST_NOTIFICATIONS。",
            granted = state.notificationPermissionGranted,
            actionLabel = if (state.notificationPermissionGranted) null else "请求授权",
            onAction = onRequestNotificationPermission
        )
        PermissionStatusRow(
            palette = palette,
            title = "应用系统通知总开关",
            detail = if (state.notificationsEnabled) "应用通知在系统设置中已开启。" else "应用通知总开关已关闭，请到系统通知设置中开启。",
            granted = state.notificationsEnabled,
            actionLabel = "通知设置",
            onAction = onOpenNotificationSettings
        )
        PermissionStatusRow(
            palette = palette,
            title = "常驻通知渠道",
            detail = if (state.channelEnabled) "后台运行通知渠道已开启。" else "常驻通知渠道已关闭，请在系统渠道设置中开启。",
            granted = state.channelEnabled,
            actionLabel = "渠道设置",
            onAction = onOpenChannelSettings
        )
        if (!state.canRun && !state.missingPermissionMessage.isNullOrBlank()) {
            Text(
                state.missingPermissionMessage!!,
                color = palette.body,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

@Composable
private fun PermissionStatusRow(
    palette: BackgroundPalette,
    title: String,
    detail: String,
    granted: Boolean,
    actionLabel: String?,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                "$title · ${if (granted) "已允许" else "未允许"}",
                color = palette.title,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
            Text(detail, color = palette.body, fontSize = 11.sp, lineHeight = 16.sp)
        }
        if (actionLabel != null) {
            TextButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

@Composable
private fun PermissionGuideCard(palette: BackgroundPalette) {
    InfoCard(palette) {
        Text("厂商后台设置参考", color = palette.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        val guides = listOf(
            "小米 / Redmi" to "设置 > 应用设置 > 应用管理 > 炼文炉 > 省电策略选择“无限制”，并手动确认“自启动”。",
            "华为" to "设置 > 应用和服务 > 应用启动管理 > 炼文炉，关闭自动管理并手动允许自启动、后台活动。",
            "OPPO / realme" to "设置 > 应用 > 炼文炉 > 电池，允许后台活动并关闭省电限制；再手动确认自启动。",
            "vivo" to "设置 > 应用与权限 > 应用管理 > 炼文炉 > 电池，选择“允许后台高耗电”；再手动确认自启动。",
            "三星" to "设置 > 电池 > 后台使用限制 > 永不自动休眠的应用 > 添加炼文炉。",
            "其它 Android 手机" to "在系统设置中搜索“电池优化”“后台运行”或“自启动”，按系统提示设置炼文炉。"
        )
        guides.forEach { (brand, text) ->
            Column(modifier = Modifier.padding(bottom = 9.dp)) {
                Text(brand, color = palette.title, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Text(text, color = palette.body, fontSize = 12.sp, lineHeight = 18.sp)
            }
        }
        Text(
            "返回本页后会重新读取系统授权状态；厂商自启动权限无法统一检测，请按机型手动确认。电池策略、系统版本或厂商管理仍可能中断后台任务。",
            color = palette.body,
            fontSize = 11.sp,
            lineHeight = 16.sp
        )
    }
}

@Composable
private fun InfoCard(palette: BackgroundPalette, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, palette.border, RoundedCornerShape(12.dp))
            .background(palette.card, RoundedCornerShape(12.dp))
            .padding(16.dp),
        content = content
    )
}
