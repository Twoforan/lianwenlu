package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.components.revealOnIme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp

/** 两个普通聊天入口共用；不重新请求模型，也不自动采用未完成的章节内容。 */
@Composable
internal fun GenerationDraftRecovery(vm: AiChatViewModel) {
    val drafts by vm.interruptedDrafts.collectAsState()
    var opened by remember { mutableStateOf(false) }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    if (drafts.isEmpty()) return

    TextButton(onClick = { opened = true }) {
        Text("有 ${drafts.size} 份未完成草稿 · 查看")
    }
    if (!opened) return
    val selected = drafts.firstOrNull { it.id == selectedId }
    if (selected == null) {
        AlertDialog(
            onDismissRequest = { opened = false },
            title = { Text("未完成草稿") },
            text = {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("生成停止或应用退出前接收的内容已保留，可以查看、编辑或保存到会话。")
                    drafts.forEach { draft ->
                        TextButton(onClick = { selectedId = draft.id; deleting = false }) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(when (draft.kind) {
                                    "SUMMARY" -> "梗概草稿"
                                    "CONTENT" -> "正文草稿"
                                    else -> "聊天草稿"
                                })
                                Text(
                                    draft.content.ifBlank { draft.reasoning }.take(100),
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 3
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { opened = false }) { Text("关闭") } }
        )
        return
    }
    var content by remember(selected.id) { mutableStateOf(selected.content) }
    AlertDialog(
        onDismissRequest = { selectedId = null; deleting = false },
        title = { Text(if (deleting) "删除这份草稿？" else "未完成草稿") },
        text = {
            if (deleting) {
                Text("删除后无法恢复。")
            } else {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(selected.error.ifBlank { "生成尚未完成" }, style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = content,
                        onValueChange = { content = it },
                        label = { Text("正文（可编辑）") },
                        modifier = Modifier.revealOnIme().fillMaxWidth().heightIn(min = 120.dp, max = 240.dp)
                    )
                    if (selected.reasoning.isNotBlank()) {
                        Text("思考内容", style = MaterialTheme.typography.labelMedium)
                        SelectionContainer { Text(selected.reasoning, style = MaterialTheme.typography.bodySmall) }
                    }
                    TextButton(onClick = {
                        clipboard.setText(AnnotatedString(listOf(content, selected.reasoning).filter { it.isNotBlank() }.joinToString("\n\n")))
                    }) { Text("复制全部") }
                    TextButton(onClick = { deleting = true }) { Text("删除草稿") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (deleting) vm.deleteGenerationDraft(selected.id)
                else vm.restoreGenerationDraft(selected.id, content)
                selectedId = null
                deleting = false
            }) { Text(if (deleting) "删除" else "保存到会话") }
        },
        dismissButton = {
            TextButton(onClick = { if (deleting) deleting = false else selectedId = null }) {
                Text(if (deleting) "取消" else "返回")
            }
        }
    )
}
