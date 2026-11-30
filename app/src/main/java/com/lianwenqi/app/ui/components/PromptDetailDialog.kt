package com.lianwenqi.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Article
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 与模型提示词等现有弹窗保持一致的浅色 / 深色卡片配色。 */
private class PromptDetailColors(dark: Boolean) {
    val surface = if (dark) Color(0xFF201F28) else Color.White
    val canvas = if (dark) Color(0xFF24222E) else Color(0xFFF7F7FB)
    val line = if (dark) Color(0xFF383543) else Color(0xFFEBEEF4)
    val text = if (dark) Color(0xFFF2EFF7) else Color(0xFF202126)
    val secondary = if (dark) Color(0xFFB1ACBD) else Color(0xFF70788A)
    val accent = if (dark) Color(0xFFB0A7FF) else Color(0xFF6658E8)
    val soft = if (dark) Color(0xFF37304F) else Color(0xFFF3F1FF)
    val onAccent = if (dark) Color(0xFF231A54) else Color.White
}

@Composable
private fun promptDetailColors() = PromptDetailColors(MaterialTheme.colorScheme.surface.luminance() < 0.5f)

/** 普通聊天与 Agent 共用的日志 / 提示词窗口；正文独立滚动，操作固定在底部。 */
@Composable
internal fun PromptDetailDialog(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onDismiss: () -> Unit,
    onCopy: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = promptDetailColors()
    CenteredDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp)
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth()
                .heightIn(max = maxHeight.coerceAtMost(760.dp))
                .dialogContentTouchShield(),
            shape = RoundedCornerShape(24.dp),
            color = colors.surface,
            contentColor = colors.text,
            border = BorderStroke(1.dp, colors.line),
            shadowElevation = 18.dp
        ) {
            CompositionLocalProvider(
                LocalTextSelectionColors provides TextSelectionColors(
                    handleColor = colors.accent,
                    backgroundColor = colors.accent.copy(alpha = 0.2f)
                )
            ) {
                Column {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp, top = 14.dp, bottom = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            Modifier.size(42.dp).background(colors.soft, RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(icon, null, Modifier.size(22.dp), tint = colors.accent)
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                title, Modifier.semantics { heading() },
                                fontSize = 18.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold
                            )
                            Text(subtitle, color = colors.secondary, fontSize = 11.sp, lineHeight = 17.sp)
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Filled.Close, "关闭$title", Modifier.size(20.dp), tint = colors.secondary)
                        }
                    }
                    HorizontalDivider(color = colors.line)
                    Column(
                        Modifier.weight(1f, fill = false).fillMaxWidth().background(colors.canvas)
                            .verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        content = content
                    )
                    HorizontalDivider(color = colors.line)
                    Row(
                        Modifier.fillMaxWidth().padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (onCopy != null) {
                            OutlinedButton(
                                onClick = onDismiss,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, colors.line),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.secondary),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp)
                            ) {
                                Text("关闭", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                        Button(
                            onClick = { if (onCopy != null) onCopy() else onDismiss() },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp)
                        ) {
                            if (onCopy != null) {
                                Icon(Icons.Filled.ContentCopy, null, Modifier.size(17.dp))
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(if (onCopy != null) "复制全文" else "关闭", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PromptContextUsage(promptTokens: Int, contextWindow: Int) {
    val colors = promptDetailColors()
    val used = if (promptTokens >= 0) "%,d".format(promptTokens) else "未知"
    val remaining = if (promptTokens >= 0 && contextWindow > 0) {
        "%,d".format((contextWindow - promptTokens).coerceAtLeast(0))
    } else {
        "未知"
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.soft,
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf("上下文窗口占用" to used, "上下文窗口剩余" to remaining).forEach { (label, value) ->
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(label, color = colors.secondary, fontSize = 11.sp, lineHeight = 17.sp)
                    Text(value, color = colors.accent, fontSize = 18.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
internal fun PromptDetailSectionTitle(title: String) {
    val colors = promptDetailColors()
    Row(
        Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp).semantics { heading() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(Modifier.size(width = 3.dp, height = 14.dp).background(colors.accent, RoundedCornerShape(2.dp)))
        Text(title, color = colors.text, fontSize = 13.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** 节点默认收起；只在展开时创建正文，避免较长日志一次性铺满窗口。 */
@Composable
internal fun PromptDetailNode(title: String, content: @Composable ColumnScope.() -> Unit) {
    val colors = promptDetailColors()
    var expanded by remember(title) { mutableStateOf(false) }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.line),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .semantics { stateDescription = if (expanded) "已展开" else "已收起" }
                    .clickable(role = Role.Button, onClickLabel = if (expanded) "收起$title" else "展开$title") {
                        expanded = !expanded
                    }.padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(title, Modifier.weight(1f), color = colors.text, fontSize = 13.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
                Icon(
                    if (expanded) Icons.Filled.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    null, Modifier.size(18.dp), tint = colors.accent
                )
            }
            if (expanded) {
                HorizontalDivider(color = colors.line)
                Column(
                    Modifier.fillMaxWidth().padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    content = content
                )
            }
        }
    }
}

@Composable
internal fun PromptDetailText(text: String) {
    val colors = promptDetailColors()
    SelectionContainer {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.line)
        ) {
            Text(text, Modifier.fillMaxWidth().padding(14.dp), color = colors.text, fontSize = 13.sp, lineHeight = 22.sp)
        }
    }
}

@Composable
internal fun PromptDetailEmptyState(message: String) {
    val colors = promptDetailColors()
    Column(
        Modifier.fillMaxWidth().heightIn(min = 160.dp).padding(horizontal = 16.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
    ) {
        Box(Modifier.size(48.dp).background(colors.soft, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Article, null, Modifier.size(24.dp), tint = colors.accent)
        }
        Text("暂无记录", color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Text(message, color = colors.secondary, fontSize = 12.sp, lineHeight = 20.sp, textAlign = TextAlign.Center)
    }
}
