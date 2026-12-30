package com.lianwenqi.app.agent.ui

import com.lianwenqi.app.ui.components.revealOnIme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Agent 猫爪面板的会话改名弹窗。
 *
 * 使用与历史/资料弹窗相同的全屏容器，卡片外的透明区域可关闭弹窗，
 * 同时保留输入框和卡片内部控件的正常点击与输入行为。
 */
@Composable
internal fun AgentRenameSessionDialog(
    title: String,
    onTitleChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val colors = agentHistoryPalette()
    AgentHistoryDialog(onDismiss = onDismiss) {
        Row(
            Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(46.dp).background(colors.soft, RoundedCornerShape(15.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.Edit, null, Modifier.size(24.dp), tint = colors.accent)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("修改任务标题", color = colors.ink, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.size(3.dp))
                Text("为 Agent 会话设置便于识别的名称", color = colors.muted, fontSize = 12.sp)
            }
            IconButton(onClick = onDismiss) {
                Icon(Icons.Filled.Close, "关闭", Modifier.size(20.dp), tint = colors.muted)
            }
        }
        HorizontalDivider(color = colors.line)
        Column(
            Modifier.weight(1f, fill = false).fillMaxWidth()
                .verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = title,
                onValueChange = onTitleChange,
                modifier = Modifier.revealOnIme().fillMaxWidth().semantics { contentDescription = "任务标题" },
                label = { Text("任务标题") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = colors.ink,
                    unfocusedTextColor = colors.ink,
                    focusedBorderColor = colors.accent,
                    unfocusedBorderColor = colors.line,
                    focusedLabelColor = colors.accent,
                    unfocusedLabelColor = colors.muted,
                    focusedPlaceholderColor = colors.muted,
                    unfocusedPlaceholderColor = colors.muted,
                    focusedContainerColor = colors.surface,
                    unfocusedContainerColor = colors.surface,
                    cursorColor = colors.accent
                )
            )
            Text("名称会同步显示在 Agent 任务面板和历史记录中", color = colors.muted, fontSize = 12.sp)
        }
        HorizontalDivider(color = colors.line)
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AgentHistoryAction(
                label = "取消",
                onClick = onDismiss,
                modifier = Modifier.weight(1f)
            )
            AgentHistoryAction(
                label = "保存",
                onClick = onConfirm,
                modifier = Modifier.weight(1f),
                primary = true,
                enabled = title.isNotBlank()
            )
        }
    }
}
