package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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

/** 后台运行设置：开关状态持久化，并在无系统权限时引导用户授权。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackgroundRunningSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val vm = appViewModel { BackgroundRunningSettingsViewModel(it) }
    val enabled by vm.enabled.collectAsState()
    val nightMode by vm.nightMode.collectAsState()
    val error by vm.error.collectAsState()
    val palette = backgroundPalette(nightMode)
    var permissionGranted by remember { mutableStateOf(isBackgroundRunningPermissionGranted(context)) }
    var pendingEnable by rememberSaveable { mutableStateOf(false) }
    var showPermissionDialog by remember { mutableStateOf(false) }

    fun refreshPermission() {
        permissionGranted = isBackgroundRunningPermissionGranted(context)
        vm.refresh()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshPermission()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(permissionGranted, pendingEnable) {
        if (permissionGranted && pendingEnable) {
            pendingEnable = false
            vm.setEnabled(true)
        }
    }

    if (showPermissionDialog) {
        AlertDialog(
            onDismissRequest = { showPermissionDialog = false },
            title = { Text("需要允许后台运行") },
            text = {
                Text(
                    "系统当前限制了炼文炉的后台活动。允许“电池不受限制”后，切出应用时正在进行的生成请求才能继续。接下来会打开系统的应用后台权限设置。"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showPermissionDialog = false
                    pendingEnable = true
                    if (!openBackgroundRunningPermissionSettings(context)) {
                        openAppDetailsSettings(context)
                    }
                }) { Text("去设置") }
            },
            dismissButton = { TextButton(onClick = { showPermissionDialog = false }) { Text("稍后") } }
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
                enabled = enabled && permissionGranted,
                permissionGranted = permissionGranted,
                onCheckedChange = { checked ->
                    if (!checked) {
                        pendingEnable = false
                        vm.setEnabled(false)
                    } else if (permissionGranted) {
                        vm.setEnabled(true)
                    } else {
                        showPermissionDialog = true
                    }
                }
            )
            PermissionStatusCard(
                palette = palette,
                granted = permissionGranted,
                error = error,
                onOpenSettings = {
                    if (!openBackgroundRunningPermissionSettings(context)) openAppDetailsSettings(context)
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
                Text("切出应用也不中断生成", color = palette.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text("开启后会显示一个低优先级通知，用于保持生成任务稳定运行。", color = palette.body, fontSize = 12.sp, lineHeight = 18.sp)
            }
        }
    }
}

@Composable
private fun BackgroundSwitchCard(
    palette: BackgroundPalette,
    enabled: Boolean,
    permissionGranted: Boolean,
    onCheckedChange: (Boolean) -> Unit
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
                    if (enabled) "已开启，切出应用后会继续生成"
                    else if (permissionGranted) "开启后可在后台继续生成"
                    else "需要先允许应用在后台运行",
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
    }
}

@Composable
private fun PermissionStatusCard(
    palette: BackgroundPalette,
    granted: Boolean,
    error: String?,
    onOpenSettings: () -> Unit
) {
    InfoCard(palette) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Info, null, tint = palette.accent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.size(10.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(if (granted) "后台权限已允许" else "后台权限未允许", color = palette.title, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text(
                    if (granted) "可以直接开启后台运行。"
                    else "请在系统设置中将电池策略改为“不受限制”，部分手机还需要允许自启动。",
                    color = palette.body,
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
                if (!error.isNullOrBlank()) {
                    Text(error, color = Color(0xFFC62828), fontSize = 12.sp, lineHeight = 18.sp)
                }
            }
            if (!granted) {
                TextButton(onClick = onOpenSettings) {
                    Icon(Icons.Default.OpenInNew, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("去设置")
                }
            }
        }
    }
}

@Composable
private fun PermissionGuideCard(palette: BackgroundPalette) {
    InfoCard(palette) {
        Text("常见手机开启方式", color = palette.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        val guides = listOf(
            "小米 / Redmi" to "设置 > 应用设置 > 应用管理 > 炼文炉 > 省电策略选择“无限制”，并打开“自启动”。",
            "华为" to "设置 > 应用和服务 > 应用启动管理 > 炼文炉，关闭自动管理并允许自启动、后台活动。",
            "OPPO / realme" to "设置 > 应用 > 炼文炉 > 电池，允许后台活动并关闭省电限制；再在权限中允许自启动。",
            "vivo" to "设置 > 应用与权限 > 应用管理 > 炼文炉 > 电池，选择“允许后台高耗电”；在自启动中允许炼文炉。",
            "三星" to "设置 > 电池 > 后台使用限制 > 永不自动休眠的应用 > 添加炼文炉。",
            "其它 Android 手机" to "在系统设置中搜索“电池优化”“后台运行”或“自启动”，将炼文炉设为“不受限制 / 允许”。"
        )
        guides.forEach { (brand, text) ->
            Column(modifier = Modifier.padding(bottom = 9.dp)) {
                Text(brand, color = palette.title, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Text(text, color = palette.body, fontSize = 12.sp, lineHeight = 18.sp)
            }
        }
        Text(
            "不同系统版本的名称可能略有差异；若授权后开关仍未开启，请返回本页重试。",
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
