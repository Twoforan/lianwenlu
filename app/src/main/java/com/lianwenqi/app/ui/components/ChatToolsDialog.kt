package com.lianwenqi.app.ui.components

import androidx.compose.foundation.BorderStroke
import com.lianwenqi.app.ui.theme.decorativeBorder
import com.lianwenqi.app.ui.theme.uiBorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.R
import com.lianwenqi.app.agent.ui.AgentHistoryAction
import com.lianwenqi.app.agent.ui.AgentHistoryCheck
import com.lianwenqi.app.agent.ui.AgentHistoryDialog
import com.lianwenqi.app.agent.ui.agentHistoryPalette

internal data class ChatToolOption(val id: String, val name: String, val description: String)

/** 两种聊天模式共用弹窗外观；无切换回调时仅展示工具的启用状态。 */
@Composable
internal fun ChatToolsDialog(
    title: String,
    subtitle: String,
    summary: String,
    tools: List<ChatToolOption>,
    selected: Set<String>,
    onDismiss: () -> Unit,
    confirmText: String,
    onToggle: ((String) -> Unit)? = null
) {
    val colors = agentHistoryPalette()
    AgentHistoryDialog(onDismiss = onDismiss) {
        Surface(color = colors.surface) {
            Row(
                Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp, top = 14.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(46.dp).background(colors.soft, RoundedCornerShape(15.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(painterResource(R.drawable.ic_chat_tools), null, Modifier.size(25.dp), tint = colors.accent)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(title, color = colors.ink, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                    Text(subtitle, color = colors.muted, fontSize = 12.sp, lineHeight = 18.sp)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, "关闭$title", Modifier.size(20.dp), tint = colors.muted)
                }
            }
        }
        HorizontalDivider(color = colors.line)

        // 仅列表占用剩余高度，长列表、横屏与大字体下仍可访问底部按钮。
        LazyColumn(
            Modifier.weight(1f, fill = false).fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "summary") {
                Text(
                    summary, Modifier.padding(horizontal = 2.dp, vertical = 2.dp),
                    color = colors.muted, fontSize = 12.sp, lineHeight = 18.sp
                )
            }
            if (tools.isEmpty()) {
                item(key = "empty") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = colors.surface,
                        border = uiBorderStroke(1.dp, colors.line)
                    ) {
                        Text("暂无可用工具", Modifier.padding(20.dp), color = colors.muted, fontSize = 13.sp)
                    }
                }
            }
            items(tools, key = { "tool-${it.id}" }) { tool ->
                ChatToolCard(tool, tool.id in selected, onToggle)
            }
        }

        HorizontalDivider(color = colors.line)
        Surface(color = colors.surface) {
            AgentHistoryAction(
                label = confirmText,
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                primary = true
            )
        }
    }
}

@Composable
private fun ChatToolCard(tool: ChatToolOption, selected: Boolean, onToggle: ((String) -> Unit)?) {
    val colors = agentHistoryPalette()
    val shape = RoundedCornerShape(14.dp)
    val interaction = if (onToggle != null) {
        Modifier.toggleable(value = selected, role = Role.Checkbox, onValueChange = { onToggle(tool.id) })
    } else {
        Modifier.semantics(mergeDescendants = true) { stateDescription = if (selected) "已启用" else "未启用" }
    }
    Surface(
        modifier = Modifier.fillMaxWidth().clip(shape).then(interaction),
        shape = shape,
        color = if (selected) colors.soft else colors.surface,
        border = BorderStroke(1.dp, if (selected) colors.accent.copy(alpha = 0.3f) else colors.line.decorativeBorder())
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 76.dp).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AgentHistoryCheck(selected)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(tool.name, color = colors.ink, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
                Text(tool.description, color = colors.muted, fontSize = 12.sp, lineHeight = 18.sp)
            }
        }
    }
}
