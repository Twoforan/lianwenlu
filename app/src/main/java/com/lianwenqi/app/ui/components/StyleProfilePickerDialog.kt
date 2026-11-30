package com.lianwenqi.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.data.style.StyleLibraryState

/** 与书架和文风样本弹窗保持一致的白色浮卡、细边框和紫色强调。 */
private class StylePickerColors(dark: Boolean) {
    val surface = if (dark) Color(0xFF201F28) else Color.White
    val canvas = if (dark) Color(0xFF292733) else Color(0xFFF7F7FB)
    val border = if (dark) Color(0xFF383543) else Color(0xFFEBEEF4)
    val title = if (dark) Color(0xFFF2EFF7) else Color(0xFF202126)
    val body = if (dark) Color(0xFFB1ACBD) else Color(0xFF70788A)
    val accent = if (dark) Color(0xFFB0A7FF) else Color(0xFF6658E8)
    val accentSoft = if (dark) Color(0xFF37304F) else Color(0xFFF3F1FF)
    val onAccent = if (dark) Color(0xFF231A54) else Color.White
}

/**
 * 新建 / 编辑书籍共用的文风档案选择弹窗。
 *
 * 数据来自 [StyleLibraryState]；「不绑定档案」始终可选。
 * 仅在点击「确认选择」时回调，取消不会改动原选择。
 */
@Composable
fun StyleProfilePickerDialog(
    state: StyleLibraryState,
    selectedId: Long,
    onRetry: () -> Unit,
    onConfirm: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    // 只暂存本次选择；读取完成前不把尚未核验的档案当作有效选择。
    var pending by remember(selectedId) { mutableStateOf(selectedId) }
    val colors = StylePickerColors(MaterialTheme.colorScheme.surface.luminance() < 0.5f)
    val profilesReady = !state.loading && state.error == null
    val pendingProfile = state.rows.firstOrNull { it.profile.id == pending }
    val missingProfile = profilesReady && pending != 0L && pendingProfile == null
    val canConfirm = pending == 0L || (profilesReady && pendingProfile != null)
    val actionShape = RoundedCornerShape(12.dp)

    CenteredDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp)
    ) {
        val compact = maxHeight < 420.dp
        Surface(
            modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth()
                .heightIn(max = minOf(680.dp, maxHeight))
                .dialogContentTouchShield(),
            shape = RoundedCornerShape(16.dp),
            color = colors.surface,
            contentColor = colors.title,
            border = BorderStroke(1.dp, colors.border),
            shadowElevation = 18.dp
        ) {
            Column {
                Row(
                    Modifier.fillMaxWidth().padding(
                        start = 16.dp, end = 6.dp,
                        top = if (compact) 10.dp else 14.dp,
                        bottom = if (compact) 10.dp else 14.dp
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(11.dp)
                ) {
                    Box(
                        Modifier.size(if (compact) 36.dp else 42.dp)
                            .background(colors.accentSoft, RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.MenuBook, null, Modifier.size(22.dp), tint = colors.accent)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            "选择文风档案", Modifier.semantics { heading() },
                            fontSize = 18.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold
                        )
                        Text(
                            "为本书绑定文风，确认后应用选择", color = colors.body, fontSize = 11.sp, lineHeight = 17.sp,
                            maxLines = if (compact) 1 else 2, overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, "关闭文风选择", Modifier.size(18.dp), tint = colors.body)
                    }
                }
                HorizontalDivider(color = colors.border)

                LazyColumn(
                    modifier = Modifier.weight(1f, fill = false).fillMaxWidth()
                        .background(colors.canvas).selectableGroup(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item(key = "unbound") {
                        StyleOptionRow(
                            title = "不绑定档案",
                            subtitle = "不使用文风档案，之后可随时更换",
                            selected = pending == 0L,
                            colors = colors,
                            onClick = { pending = 0L }
                        )
                    }
                    when {
                        state.loading -> item(key = "loading") {
                            Surface(
                                color = colors.surface, shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, colors.border)
                            ) {
                                Row(
                                    Modifier.fillMaxWidth().padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(Modifier.size(20.dp), color = colors.accent, strokeWidth = 2.dp)
                                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text("正在加载文风档案…", color = colors.title, fontSize = 12.sp, lineHeight = 18.sp)
                                        Text("请稍候，也可以先不绑定档案。", color = colors.body, fontSize = 11.sp, lineHeight = 17.sp)
                                    }
                                }
                            }
                        }
                        state.error != null -> item(key = "error") {
                            StylePickerNotice(
                                title = "文风档案读取失败",
                                message = state.error.ifBlank { "暂时无法读取文风档案，请重试，或先不绑定档案。" },
                                colors = colors,
                                onRetry = onRetry
                            )
                        }
                        else -> {
                            if (missingProfile) {
                                item(key = "missing") {
                                    StylePickerNotice(
                                        title = "所选档案已不可用",
                                        message = "该档案可能已被删除，请重新选择可用档案，或选择「不绑定档案」。",
                                        colors = colors
                                    )
                                }
                            }
                            if (state.rows.isEmpty()) {
                                item(key = "empty") {
                                    StylePickerNotice(
                                        title = "还没有文风档案",
                                        message = "可先在「设置 → 通用设置 → 文风」中新建档案、导入样本并完成分析；" +
                                            "现在也可以先不绑定档案，之后再设置。",
                                        colors = colors
                                    )
                                }
                            } else {
                                item(key = "profiles-heading") {
                                    Text(
                                        "可用文风 · ${state.rows.size}", Modifier.semantics { heading() },
                                        color = colors.body, fontSize = 11.sp, lineHeight = 17.sp
                                    )
                                }
                                items(state.rows, key = { "profile-${it.profile.id}" }) { row ->
                                    StyleOptionRow(
                                        title = row.profile.name.ifBlank { "未命名文风档案" },
                                        subtitle = row.summary.overview?.takeIf { it.isNotBlank() } ?: "暂无文风概述",
                                        selected = pending == row.profile.id,
                                        colors = colors,
                                        onClick = { pending = row.profile.id }
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = colors.border)
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = if (compact) 10.dp else 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!compact) {
                        Text(
                            text = when {
                                pending == 0L -> "确认后，本书将不绑定文风档案。"
                                state.loading -> "正在核对所选档案，请稍候或选择不绑定档案。"
                                state.error != null -> "请重试读取，或选择不绑定档案。"
                                missingProfile -> "请重新选择可用档案，或选择不绑定档案。"
                                else -> "将绑定：${pendingProfile?.profile?.name?.ifBlank { "未命名文风档案" }}"
                            },
                            color = if (canConfirm) colors.body else colors.accent,
                            fontSize = 11.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                            shape = actionShape,
                            border = BorderStroke(1.dp, colors.border),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.body),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp)
                        ) {
                            Text("取消", fontSize = 12.sp, lineHeight = 18.sp)
                        }
                        Button(
                            onClick = { if (canConfirm) onConfirm(pending) },
                            enabled = canConfirm,
                            modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                            shape = actionShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accent, contentColor = colors.onAccent,
                                disabledContainerColor = colors.canvas, disabledContentColor = colors.body
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp)
                        ) {
                            Text("确认选择", fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StyleOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    colors: StylePickerColors,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape)
            .background(if (selected) colors.accentSoft else colors.surface)
            .border(1.dp, if (selected) colors.accent.copy(alpha = 0.55f) else colors.border, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            Modifier.size(36.dp).background(if (selected) colors.surface else colors.canvas, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Outlined.Description, null, Modifier.size(20.dp), tint = colors.accent)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                title, color = colors.title, fontSize = 13.sp, lineHeight = 19.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            Text(
                subtitle, color = colors.body, fontSize = 11.sp, lineHeight = 17.sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            Modifier.size(22.dp).clip(RoundedCornerShape(50))
                .background(if (selected) colors.accent else colors.surface)
                .border(1.dp, if (selected) colors.accent else colors.body.copy(alpha = 0.45f), RoundedCornerShape(50)),
            contentAlignment = Alignment.Center
        ) {
            if (selected) Icon(Icons.Filled.Check, null, Modifier.size(15.dp), tint = colors.onAccent)
        }
    }
}

@Composable
private fun StylePickerNotice(
    title: String,
    message: String,
    colors: StylePickerColors,
    onRetry: (() -> Unit)? = null
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, colors.border)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.Info, null, Modifier.size(18.dp), tint = colors.accent)
                Text(title, color = colors.title, fontSize = 13.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
            }
            Text(message, color = colors.body, fontSize = 11.sp, lineHeight = 18.sp)
            if (onRetry != null) {
                OutlinedButton(
                    onClick = onRetry,
                    modifier = Modifier.heightIn(min = 44.dp),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, colors.border),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.accent),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Text("重新读取", fontSize = 12.sp, lineHeight = 18.sp)
                }
            }
        }
    }
}
