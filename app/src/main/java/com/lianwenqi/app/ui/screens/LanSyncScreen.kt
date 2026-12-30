package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.theme.frostedBackdrop
import androidx.compose.ui.draw.clip
import com.lianwenqi.app.ui.components.revealOnIme
import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lianwenqi.app.appContainer

@Composable
fun LanSyncScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val activity = generateSequence(context) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<ComponentActivity>().first()
    LanSyncContent(viewModel(viewModelStoreOwner = activity) {
        LanSyncViewModel(context.appContainer.database,context.getSharedPreferences("lan_devices",0),
            context.applicationContext.getSystemService(android.net.wifi.WifiManager::class.java),
            java.io.File(context.filesDir,"covers"))
    },onBack)
}

@Composable
private fun SyncSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clip(CardDefaults.shape).frostedBackdrop(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title,style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LanSyncContent(vm: LanSyncViewModel, onBack: () -> Unit) {
    val s by vm.state.collectAsState()
    val link = vm.link
    if (s.verify.isNotEmpty()) AlertDialog(onDismissRequest = { link.approve(false) },
        title = { Text("允许连接「${s.peer}」？") },
        text = { Text("请核对两端显示的身份指纹一致\n${s.verify}\n\n${s.scope.label()}\n允许后会记住此设备，以后可直接连接。") },
        confirmButton = { TextButton({ link.approve(true) }) { Text("允许并记住") } },
        dismissButton = { TextButton({ link.approve(false) }) { Text("拒绝") } })
    Scaffold(topBar = { TopAppBar(title = { Text("局域网同步") }, navigationIcon = {
        IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack,"返回") }
    }) }) { padding ->
        Column(Modifier.padding(padding).consumeWindowInsets(padding).imePadding()
            .verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (s.peer.isNotEmpty()) SyncSection(if (s.connected) "已连接 · ${s.peer}" else s.peer) {
                Text(s.status,color = MaterialTheme.colorScheme.primary)
                if (s.working) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (s.connected) {
                    Text("主数据库",style = MaterialTheme.typography.titleSmall)
                    if (s.incoming) Text("由发起端设置主库和模式")
                    for ((phone,name) in listOf(true to s.name,false to s.peer)) {
                        FilterChip(selected = s.primaryPhone == phone, enabled = !s.incoming && !s.working,
                            onClick = { link.mode(phone,s.auto) },label = { Text((if (phone) "手机" else "电脑") + " · " + name) })
                    }
                    Text("保留两端独有的书籍，冲突时优先保留主库版本。",style = MaterialTheme.typography.bodySmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("自动同步 · 每 30 秒", Modifier.weight(1f))
                        Switch(s.auto, { link.mode(s.primaryPhone, it) }, enabled = !s.incoming && !s.working,
                            colors = settingsSwitchColors())
                    }
                    Button(link::sync,Modifier.fillMaxWidth(),enabled = s.primaryPhone != null && !s.working) { Text("立即同步") }
                }
                OutlinedButton(link::disconnect,Modifier.fillMaxWidth()) { Text("断开连接") }
            }
            SyncSection("我的设备") {
                OutlinedTextField(s.name,{ link.configure(it,s.scope) },Modifier.revealOnIme().fillMaxWidth(),
                    enabled = !s.visible,label = { Text("局域网名称") },singleLine = true)
                if (!s.visible) TextButton(link::forgetDevices) { Text("清除已授权设备") }
                Text("返回书架后仍保持连接。关闭可见会断开连接。",style = MaterialTheme.typography.bodySmall)
            }
            SyncSection(if (s.peer.isEmpty()) "同步范围" else "双方共同范围") {
                val scope = s.scope
                for ((label,checked,next) in listOf(
                    Triple("全部书籍",scope.books,scope.copy(books = !scope.books)),
                    Triple("AI 信息 · 对话与文风",scope.ai,scope.copy(ai = !scope.ai)),
                    Triple("厂商配置 · 不含密钥",scope.providers,scope.copy(providers = !scope.providers)))) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked,{ link.configure(s.name,next) },enabled = !s.visible)
                        Text(label)
                    }
                }
                Text("只同步双方都勾选的内容。单选 AI 时仅同步共同书籍的对话和绑定文风。",style = MaterialTheme.typography.bodySmall)
                Button({ if (s.visible) link.close() else link.start() },Modifier.fillMaxWidth()) {
                    Text(if (s.visible) "关闭局域网可见" else "开启可见并搜索")
                }
            }
            if (s.peer.isEmpty()) SyncSection("在线电脑") {
                Text(s.status,color = MaterialTheme.colorScheme.primary)
                if (s.visible) {
                    if (s.searching) LinearProgressIndicator(Modifier.fillMaxWidth())
                    s.devices.forEach { peer ->
                        OutlinedButton({ link.connect(peer) },Modifier.fillMaxWidth()) { Text("连接 · ${peer.name}   ${peer.endpoint.substringBefore(':')}") }
                    }
                    TextButton(link::search,enabled = !s.searching) { Text("刷新设备") }
                }
            }
        }
    }
}
