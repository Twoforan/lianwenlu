package com.lianwenqi.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.R
import com.lianwenqi.app.agent.ui.agentHistoryPalette

/** 普通聊天、侧栏和 Agent 共用的生成设置；切换后在下一次请求生效。 */
@Composable
internal fun GenerationOptionsMenu(
    nonStreaming: Boolean,
    antiTruncation: Boolean,
    onNonStreamingChange: (Boolean) -> Unit,
    onAntiTruncationChange: (Boolean) -> Unit,
    tailEnabled: Boolean? = null,
    tailParagraphs: Int = 2,
    onTailEnabledChange: (Boolean) -> Unit = {}
) {
    var expanded by remember { mutableStateOf(false) }
    val colors = agentHistoryPalette()
    Box {
        ChatToolbarAction(
            iconRes = R.drawable.ic_generation_settings,
            description = "生成设置",
            selected = expanded || nonStreaming || antiTruncation || tailEnabled == true,
            onClick = { expanded = !expanded }
        )
        // 贴着入口展开；靠近屏幕底部时由菜单自动向上避让，长内容可滚动。
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.widthIn(min = 280.dp, max = 340.dp).heightIn(max = 440.dp),
            offset = DpOffset(0.dp, 8.dp),
            shape = RoundedCornerShape(18.dp),
            containerColor = colors.surface,
            border = BorderStroke(1.dp, colors.line),
            tonalElevation = 0.dp,
            shadowElevation = 8.dp
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    Modifier.size(40.dp).background(colors.soft, RoundedCornerShape(13.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_generation_settings),
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                        tint = colors.accent
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("生成设置", color = colors.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text("下次生成时生效", color = colors.muted, fontSize = 11.sp, lineHeight = 16.sp)
                }
            }
            HorizontalDivider(color = colors.line, modifier = Modifier.padding(top = 4.dp))
            Column(
                modifier = Modifier.fillMaxWidth().background(colors.page).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GenerationOptionRow(
                    title = "非流式接收",
                    description = "等待完整回复，不限等待时间，可手动停止",
                    checked = nonStreaming,
                    onCheckedChange = onNonStreamingChange
                )
                GenerationOptionRow(
                    title = "抗截断",
                    description = "达到输出上限时自动有限续写",
                    checked = antiTruncation,
                    onCheckedChange = onAntiTruncationChange
                )
                if (tailEnabled != null) {
                    GenerationOptionRow(
                        title = "尾部衔接",
                        description = "生成正文时参考上一章末尾 ${tailParagraphs} 个自然段",
                        checked = tailEnabled,
                        onCheckedChange = onTailEnabledChange
                    )
                }
            }
            Text(
                if (tailEnabled == null) "修改后，下次生成生效"
                else "衔接段数：${tailParagraphs} 段 · AI 工具 → 生成设置",
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                color = colors.muted, fontSize = 11.sp, lineHeight = 16.sp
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
    val colors = agentHistoryPalette()
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp)
            .clip(shape)
            .background(if (checked) colors.soft else colors.surface)
            .border(1.dp, if (checked) colors.accent.copy(alpha = 0.3f) else colors.line, shape)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .semantics { stateDescription = if (checked) "已开启" else "已关闭" }
            .padding(horizontal = 13.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = colors.ink, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
            Text(description, color = colors.muted, fontSize = 11.sp, lineHeight = 16.sp)
        }
        // 整行提供唯一的开关语义与点击区域，图形延续设置页的自定义开关样式。
        if (checked) {
            Canvas(Modifier.size(width = 40.dp, height = 25.dp)) {
                drawRoundRect(color = colors.accent, cornerRadius = CornerRadius(size.height / 2f))
                drawCircle(
                    color = Color.White,
                    radius = 8.5.dp.toPx(),
                    center = Offset(28.5.dp.toPx(), size.height / 2f)
                )
            }
        } else {
            Image(
                painter = painterResource(R.drawable.ic_switch_off),
                contentDescription = null,
                modifier = Modifier.size(width = 40.dp, height = 25.dp)
            )
        }
    }
}
