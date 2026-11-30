package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lianwenqi.app.ui.components.DialogOutsideDismissLayer
import com.lianwenqi.app.ui.components.dialogContentTouchShield

/** 管理页沿用目录的配色和标题尺寸，标题与动作各自占位以适应长标题。 */
@Composable
internal fun BookDetailManagementHeader(
    title: String,
    onBack: () -> Unit,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val colors = bookDetailColors()
    BookDetailSystemBars(colors)
    Column(Modifier.background(colors.statusBar).windowInsetsPadding(WindowInsets.statusBars)) {
        Row(
            Modifier.fillMaxWidth().background(colors.page).padding(start = 8.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", Modifier.size(22.dp), tint = colors.text)
            }
            Column(Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 4.dp)) {
                Text(title, color = colors.text, fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (!subtitle.isNullOrBlank()) {
                    Text(subtitle, color = colors.secondary, fontSize = 12.sp, lineHeight = 18.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            actions()
        }
        HorizontalDivider(color = colors.divider)
    }
}

/** 用固定头尾与可伸缩正文承载长梗概和大纲差异，键盘弹出时仍可完成操作。 */
@Composable
internal fun BookDetailWorkspaceDialog(
    title: String,
    subtitle: String? = null,
    onDismissRequest: () -> Unit,
    footer: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = bookDetailColors()
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(Modifier.fillMaxSize()) {
            DialogOutsideDismissLayer(onDismissRequest)
            Box(
                Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars).imePadding()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
            Surface(
                modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth().fillMaxHeight()
                    .dialogContentTouchShield(),
                shape = RoundedCornerShape(24.dp),
                color = colors.page,
                contentColor = colors.text
            ) {
                Column {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 20.dp, top = 16.dp, end = 8.dp, bottom = 14.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(Modifier.weight(1f).padding(top = 4.dp)) {
                            Text(title, fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
                            if (!subtitle.isNullOrBlank()) {
                                Text(subtitle, Modifier.padding(top = 4.dp), color = colors.secondary,
                                    fontSize = 12.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        IconButton(onClick = onDismissRequest) {
                            Icon(Icons.Default.Close, "关闭", Modifier.size(22.dp), tint = colors.secondary)
                        }
                    }
                    HorizontalDivider(color = colors.divider)
                    Column(Modifier.weight(1f).fillMaxWidth(), content = content)
                    HorizontalDivider(color = colors.divider)
                    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) { footer() }
                }
            }
        }
        }
    }
}

@Composable
internal fun BookDetailManagementHint(title: String, detail: String, count: String? = null) {
    val colors = bookDetailColors()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)
            .clip(RoundedCornerShape(14.dp)).background(colors.accent.copy(alpha = 0.065f)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(Icons.Outlined.Info, null, Modifier.size(20.dp), tint = colors.accent)
        Column(Modifier.weight(1f)) {
            Text(title, color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.Medium, lineHeight = 20.sp)
            Text(detail, color = colors.secondary, fontSize = 12.sp, lineHeight = 18.sp)
        }
        if (count != null) Text(count, color = colors.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** 图标和说明由调用方明确传入，操作仍使用原有回调。 */
@Composable
internal fun BookDetailActionMenu(
    title: String,
    actions: List<Pair<String, () -> Unit>>,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    headerIcon: ImageVector = Icons.Outlined.FolderOpen,
    icons: List<ImageVector> = emptyList(),
    descriptions: List<String> = emptyList(),
    destructiveIndices: Set<Int> = emptySet()
) {
    val colors = bookDetailColors()
    val error = MaterialTheme.colorScheme.error
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            Modifier.padding(horizontal = 24.dp, vertical = 24.dp).widthIn(max = 440.dp).fillMaxWidth().heightIn(max = 640.dp),
            shape = RoundedCornerShape(24.dp), color = colors.page, contentColor = colors.text
        ) {
            Column {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, top = 20.dp, end = 8.dp, bottom = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(headerIcon, null, Modifier.clip(RoundedCornerShape(12.dp))
                        .background(colors.accent.copy(alpha = 0.09f)).padding(10.dp).size(22.dp), tint = colors.accent)
                    Column(Modifier.weight(1f)) {
                        Text(title, color = colors.text, fontSize = 18.sp, lineHeight = 26.sp,
                            fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        if (subtitle != null) Text(subtitle, Modifier.padding(top = 4.dp), color = colors.secondary,
                            fontSize = 12.sp, lineHeight = 18.sp)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, "关闭菜单", Modifier.size(20.dp), tint = colors.secondary)
                    }
                }
                HorizontalDivider(color = colors.divider)
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp)) {
                    actions.forEachIndexed { index, (label, action) ->
                        val danger = index in destructiveIndices
                        if (danger && index > 0) HorizontalDivider(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), color = colors.divider)
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = action)
                                .heightIn(min = 56.dp).padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Icon(icons.getOrNull(index) ?: Icons.Outlined.FolderOpen, null, Modifier.size(21.dp),
                                tint = if (danger) error else colors.accent)
                            Column(Modifier.weight(1f)) {
                                Text(label, color = if (danger) error else colors.text, fontSize = 15.sp, lineHeight = 22.sp)
                                descriptions.getOrNull(index)?.let { description ->
                                    Text(description, Modifier.padding(top = 3.dp), color = colors.secondary, fontSize = 12.sp, lineHeight = 18.sp)
                                }
                            }
                            if (!danger) Icon(Icons.Outlined.ChevronRight, null, Modifier.size(18.dp), tint = colors.secondary)
                        }
                    }
                    if (actions.isEmpty()) Text("暂无可选项", Modifier.padding(16.dp), color = colors.secondary, fontSize = 14.sp)
                }
                HorizontalDivider(color = colors.divider)
                TextButton(
                    onClick = onDismiss, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.secondary),
                    contentPadding = PaddingValues(vertical = 12.dp)
                ) { Text("取消", fontSize = 14.sp) }
            }
        }
    }
}
