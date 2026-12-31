package com.lianwenqi.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.lianwenqi.app.about.AboutItem
import com.lianwenqi.app.about.AboutPlatform
import com.lianwenqi.app.about.FirstUseConsent
import com.lianwenqi.app.about.firstUseSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun FirstUseDialog(consent: FirstUseConsent, onDecline: () -> Unit, onAccepted: () -> Unit) {
    var document by rememberSaveable { mutableStateOf<AboutItem?>(null) }
    val scroll = rememberScrollState()
    val current = document
    if (current != null) {
        BackHandler { document = null }
        AboutDocumentScreen(current) { document = null }
        return
    }

    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var saveFailed by remember { mutableStateOf(false) }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {}
    AlertDialog(
        onDismissRequest = { if (!saving) onDecline() },
        properties = DialogProperties(dismissOnClickOutside = false),
        title = { Text("使用协议与风险提示", fontSize = 20.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (section in remember { firstUseSummary(AboutPlatform.ANDROID) }) {
                    Text(section.heading, Modifier.semantics { heading() }, color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold)
                    Text(section.body, color = MaterialTheme.colorScheme.onSurface, lineHeight = 21.sp)
                }
                Text("点击「同意并继续」即表示接受以下两份条款。可在「设置 → 关于软件」随时查看。")
                for (item in listOf(AboutItem.PRIVACY, AboutItem.DISCLAIMER)) {
                    TextButton(onClick = { document = item }, enabled = !saving, modifier = Modifier.fillMaxWidth()) {
                        Text("查看" + item.title)
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDecline, enabled = !saving) { Text("不同意并退出") } },
        confirmButton = {
            Column {
                if (saveFailed) Text("无法保存同意记录，请检查存储空间后重试。", color = MaterialTheme.colorScheme.error)
                Button(enabled = !saving, onClick = {
                    saving = true
                    scope.launch {
                        saveFailed = !withContext(Dispatchers.IO) { consent.accept() }
                        saving = false
                        if (!saveFailed) onAccepted()
                    }
                }) { Text("同意并继续") }
            }
        }
    )
}
