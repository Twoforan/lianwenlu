package com.lianwenqi.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.R

/**
 * AI 生成方式菜单。普通聊天、侧栏和 Agent 共用同一组持久化开关，
 * 猫爪图标只负责打开菜单，切换后下一次请求立即生效。
 */
@Composable
internal fun GenerationOptionsMenu(
    nonStreaming: Boolean,
    antiTruncation: Boolean,
    onNonStreamingChange: (Boolean) -> Unit,
    onAntiTruncationChange: (Boolean) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    androidx.compose.foundation.layout.Box {
        ChatToolbarAction(
            iconRes = R.drawable.ic_chat_collapse_paw,
            description = "生成方式",
            selected = expanded || nonStreaming || antiTruncation,
            onClick = { expanded = !expanded }
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.widthIn(min = 260.dp, max = 340.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_chat_collapse_paw),
                    contentDescription = null
                )
                Column {
                    Text("生成方式", fontSize = 16.sp)
                    Text("本聊天、侧栏和 Agent 共用", fontSize = 12.sp)
                }
            }
            HorizontalDivider()
            GenerationOptionRow(
                title = "非流式接收",
                description = "等待完整回复后再显示",
                checked = nonStreaming,
                onCheckedChange = onNonStreamingChange
            )
            GenerationOptionRow(
                title = "抗截断",
                description = "达到输出上限时自动有限续写",
                checked = antiTruncation,
                onCheckedChange = onAntiTruncationChange
            )
        }
    }
}

@Composable
private fun GenerationOptionRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp)
            Text(description, fontSize = 11.sp)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
