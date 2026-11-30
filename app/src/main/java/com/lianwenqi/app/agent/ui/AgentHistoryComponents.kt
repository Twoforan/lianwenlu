package com.lianwenqi.app.agent.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lianwenqi.app.ui.components.dialogContentTouchShield
import com.lianwenqi.app.agent.data.entity.AgentSession
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 与书籍、章节选择弹窗相同的灰白卡片和紫色强调，并跟随深色主题。 */
internal data class AgentHistoryPalette(
    val page: Color,
    val surface: Color,
    val ink: Color,
    val muted: Color,
    val line: Color,
    val soft: Color,
    val accent: Color,
    val accentEnd: Color
)

@Composable
internal fun agentHistoryPalette(): AgentHistoryPalette {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.surface.luminance() < 0.5f
    return if (dark) {
        AgentHistoryPalette(
            scheme.background, scheme.surface, scheme.onSurface, scheme.onSurfaceVariant,
            scheme.outlineVariant, scheme.primary.copy(alpha = 0.12f), Color(0xFFB0A7FF),
            Color(0xFFC6BDFF)
        )
    } else {
        AgentHistoryPalette(
            Color(0xFFF5F6FA), Color.White, Color(0xFF171722), Color(0xFF70798C),
            Color(0xFFE8EAF1), Color(0xFFF0EDFF), Color(0xFF6658E8), Color(0xFF8376F1)
        )
    }
}

@Composable
internal fun AgentHistoryDialog(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val colors = agentHistoryPalette()
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        BoxWithConstraints(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.union(WindowInsets.ime))
                .testTag("history-dialog-overlay"),
            contentAlignment = Alignment.Center
        ) {
            // Dialog 的窗口铺满屏幕，卡片外的透明区域负责响应点击关闭。
            Box(Modifier.matchParentSize().pointerInput(onDismiss) { detectTapGestures { onDismiss() } })
            Surface(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp)
                    .widthIn(max = 440.dp).fillMaxWidth()
                    .heightIn(max = (maxHeight - 48.dp).coerceAtLeast(1.dp).coerceAtMost(720.dp))
                    .testTag("history-dialog-card")
                    .dialogContentTouchShield(),
                shape = RoundedCornerShape(18.dp),
                color = colors.page,
                border = BorderStroke(1.dp, colors.line)
            ) {
                Column(content = content)
            }
        }
    }
}

@Composable
internal fun AgentHistoryHeading(title: String, subtitle: String, onDismiss: () -> Unit) {
    val colors = agentHistoryPalette()
    Row(
        Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(46.dp).background(colors.soft, RoundedCornerShape(15.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.History, null, Modifier.size(25.dp), tint = colors.accent)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = colors.ink, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(3.dp))
            Text(subtitle, color = colors.muted, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = onDismiss) {
            Icon(Icons.Filled.Close, "关闭", Modifier.size(20.dp), tint = colors.muted)
        }
    }
}

@Composable
internal fun AgentHistorySearch(value: String, onValueChange: (String) -> Unit, placeholder: String) {
    val colors = agentHistoryPalette()
    val textStyle = MaterialTheme.typography.bodyMedium.copy(
        color = colors.ink, fontSize = 13.sp, lineHeight = 18.sp,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    )
    Row(
        Modifier.fillMaxWidth().heightIn(min = 46.dp)
            .clip(RoundedCornerShape(12.dp)).background(colors.surface)
            .border(1.dp, colors.line, RoundedCornerShape(12.dp)).padding(start = 12.dp, end = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Search, null, Modifier.size(19.dp), tint = colors.muted)
        Spacer(Modifier.width(9.dp))
        BasicTextField(
            value = value, onValueChange = onValueChange, singleLine = true,
            textStyle = textStyle, cursorBrush = SolidColor(colors.accent),
            modifier = Modifier.weight(1f).padding(vertical = 12.dp)
                .semantics { contentDescription = placeholder },
            decorationBox = { input ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text(placeholder, style = textStyle.copy(color = colors.muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    input()
                }
            }
        )
        if (value.isNotEmpty()) {
            IconButton(onClick = { onValueChange("") }) {
                Icon(Icons.Filled.Close, "清空搜索", Modifier.size(17.dp), tint = colors.muted)
            }
        } else Spacer(Modifier.width(9.dp))
    }
}

@Composable
internal fun AgentHistoryPill(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = agentHistoryPalette()
    Surface(
        onClick = onClick, shape = RoundedCornerShape(10.dp),
        modifier = Modifier.semantics { this.selected = selected },
        color = if (selected) colors.soft else colors.surface,
        border = BorderStroke(1.dp, if (selected) colors.accent.copy(alpha = 0.25f) else colors.line)
    ) {
        Text(
            label, Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            color = if (selected) colors.accent else colors.muted,
            fontSize = 12.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1
        )
    }
}

@Composable
internal fun AgentHistoryAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
    destructive: Boolean = false
) {
    val colors = agentHistoryPalette()
    val accent = if (destructive) MaterialTheme.colorScheme.error else colors.accent
    val shape = RoundedCornerShape(13.dp)
    Box(
        modifier.heightIn(min = 46.dp).clip(shape)
            .background(
                if (primary) Brush.horizontalGradient(listOf(accent, if (destructive) accent else colors.accentEnd))
                else Brush.horizontalGradient(listOf(colors.surface, colors.surface))
            )
            .border(1.dp, if (primary) Color.Transparent else colors.line, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = (if (primary) Color(0xFF171722).takeIf { colors.surface.luminance() < 0.5f } ?: Color.White
                else if (destructive) accent else colors.muted).copy(alpha = if (enabled) 1f else 0.45f),
            fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center
        )
    }
}

@Composable
internal fun AgentHistoryEmpty(filtered: Boolean, modifier: Modifier = Modifier) {
    val colors = agentHistoryPalette()
    Column(
        modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 34.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier.size(64.dp).background(colors.soft, RoundedCornerShape(20.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(if (filtered) Icons.Filled.Search else Icons.Filled.History, null, Modifier.size(30.dp), tint = colors.accent)
        }
        Spacer(Modifier.height(16.dp))
        Text(if (filtered) "没有找到匹配的会话" else "暂无 Agent 会话", color = colors.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(7.dp))
        Text(
            if (filtered) "试试其他关键词或筛选条件" else "开始一次任务后，会话会保存在这里",
            color = colors.muted, fontSize = 12.sp, textAlign = TextAlign.Center
        )
    }
}

@Composable
internal fun AgentHistorySessionContent(
    session: AgentSession,
    bookTitle: String?,
    isCurrent: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = agentHistoryPalette()
    val date = androidx.compose.runtime.remember(session.updatedAt) {
        SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(session.updatedAt))
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(session.title, color = colors.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(Icons.AutoMirrored.Filled.MenuBook, null, Modifier.size(12.dp), tint = colors.muted)
            Text(bookTitle ?: "未绑定书籍", color = colors.muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(date, color = colors.muted, fontSize = 10.sp)
            if (isCurrent) {
                Text(
                    "当前会话", Modifier.background(colors.soft, RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                    color = colors.accent, fontSize = 10.sp, fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
internal fun AgentHistoryCheck(checked: Boolean) {
    val colors = agentHistoryPalette()
    Box(
        Modifier.size(21.dp).background(if (checked) colors.accent else colors.surface, RoundedCornerShape(6.dp))
            .border(1.4.dp, if (checked) colors.accent else colors.muted.copy(alpha = 0.4f), RoundedCornerShape(6.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (checked) Icon(Icons.Filled.Check, null, Modifier.size(15.dp), tint = if (colors.surface.luminance() < 0.5f) colors.ink.copy(red = 0.1f, green = 0.1f, blue = 0.15f) else Color.White)
    }
}
