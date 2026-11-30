package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Handyman
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 当前面板入口再次点击时收回，否则切换到新入口。 */
internal fun nextEditorPanel(current: String?, requested: String): String? =
    if (current == requested) null else requested

/** 章节编辑工具栏：宽屏按稿件排列，键盘/窄屏时收纳次要操作。 */
@Composable
internal fun ChapterEditorHeader(
    title: String,
    bookTitle: String,
    wordCount: Int,
    canUndo: Boolean,
    canRedo: Boolean,
    compact: Boolean = false,
    onBack: () -> Unit,
    onEditTitle: () -> Unit,
    onNewChapter: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onPreview: () -> Unit,
    onScrollToTop: () -> Unit,
    onOpenAi: () -> Unit
) {
    val colors = bookDetailColors()
    var menuOpen by remember { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compactLayout = compact || maxWidth < 380.dp
        Column(
            Modifier.fillMaxWidth().background(colors.statusBar)
                .windowInsetsPadding(WindowInsets.statusBars)
        ) {
            Row(
                Modifier.fillMaxWidth()
                    .height(if (compactLayout) 56.dp else 51.dp)
                    .background(colors.page)
                    .padding(horizontal = if (compactLayout) 8.dp else 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (compactLayout) {
                    EditorIconAction(Icons.AutoMirrored.Filled.ArrowBack, "返回书籍", onClick = onBack)
                    Box(
                        Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                            .clickable(role = Role.Button, onClickLabel = "修改章节标题", onClick = onEditTitle)
                            .padding(horizontal = 4.dp, vertical = 6.dp)
                    ) {
                        Text(
                            title.ifBlank { "未命名章节" }, color = colors.text,
                            fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    Box {
                        EditorIconAction(Icons.Filled.MoreVert, "更多编辑操作", onClick = { menuOpen = true })
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(text = { Text("新建章节") }, onClick = { menuOpen = false; onNewChapter() })
                            DropdownMenuItem(text = { Text("撤回") }, enabled = canUndo, onClick = { menuOpen = false; onUndo() })
                            DropdownMenuItem(text = { Text("还原") }, enabled = canRedo, onClick = { menuOpen = false; onRedo() })
                            DropdownMenuItem(text = { Text("预览") }, onClick = { menuOpen = false; onPreview() })
                            DropdownMenuItem(text = { Text("回到顶部") }, onClick = { menuOpen = false; onScrollToTop() })
                        }
                    }
                    EditorIconAction(Icons.AutoMirrored.Filled.Chat, "AI", accent = true, onClick = onOpenAi)
                } else {
                    EditorToolbarAction(Icons.AutoMirrored.Filled.ArrowBack, "返回书籍", onClick = onBack)
                    EditorToolbarAction(Icons.Filled.Add, "新建章节", onClick = onNewChapter)
                    EditorToolbarAction(Icons.AutoMirrored.Filled.Undo, "撤回", enabled = canUndo, onClick = onUndo)
                    EditorToolbarAction(Icons.AutoMirrored.Filled.Redo, "还原", enabled = canRedo, onClick = onRedo)
                    Row(
                        Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(10.dp))
                            .clickable(role = Role.Button, onClickLabel = "修改章节标题", onClick = onEditTitle),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            title.ifBlank { "未命名章节" }, color = colors.text,
                            fontSize = 16.sp, fontWeight = FontWeight.Medium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    EditorToolbarAction(Icons.Filled.Visibility, "预览", onClick = onPreview)
                    EditorToolbarAction(Icons.Filled.KeyboardArrowUp, "回到顶部", onClick = onScrollToTop)
                    EditorToolbarAction(Icons.AutoMirrored.Filled.Chat, "AI", accent = true, onClick = onOpenAi)
                }
            }
            HorizontalDivider(color = colors.divider)
        }
    }
}

@Composable
private fun EditorToolbarAction(
    icon: ImageVector,
    description: String,
    enabled: Boolean = true,
    accent: Boolean = false,
    onClick: () -> Unit
) {
    val colors = bookDetailColors()
    Box(
        Modifier.width(40.dp).height(48.dp).clip(RoundedCornerShape(10.dp))
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClickLabel = description,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon, description, Modifier.size(19.dp),
            tint = when {
                !enabled -> colors.secondary.copy(alpha = 0.35f)
                accent -> colors.accent
                else -> colors.text
            }
        )
    }
}

@Composable
private fun EditorIconAction(
    icon: ImageVector,
    description: String,
    enabled: Boolean = true,
    accent: Boolean = false,
    onClick: () -> Unit
) {
    val colors = bookDetailColors()
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp))
            .background(if (accent) colors.accent.copy(alpha = 0.1f) else Color.Transparent)
    ) {
        Icon(
            icon, description, Modifier.size(20.dp),
            tint = when {
                !enabled -> colors.secondary.copy(alpha = 0.35f)
                accent -> colors.accent
                else -> colors.text
            }
        )
    }
}

@Composable
internal fun EditorBottomBar(
    activePanel: String?,
    compact: Boolean = false,
    onOneKeyFormat: () -> Unit,
    onOpen: (String) -> Unit
) {
    val colors = bookDetailColors()
    Column(Modifier.background(colors.page)) {
        HorizontalDivider(color = colors.divider)
        Row(
            Modifier.fillMaxWidth().height(if (compact) 50.dp else 68.dp).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            EditorBottomItem(
                "一键排版", Icons.Filled.AutoFixHigh, false, compact,
                Modifier.weight(1f), accent = true, onClick = onOneKeyFormat
            )
            EditorBottomItem(
                "样式", Icons.Filled.Brush, activePanel == "style", compact,
                Modifier.weight(1f), onClick = { onOpen("style") }
            )
            EditorBottomItem(
                "排版", Icons.Filled.Settings, activePanel == "format", compact,
                Modifier.weight(1f), onClick = { onOpen("format") }
            )
            EditorBottomItem(
                "查看", Icons.Filled.Search, activePanel == "view", compact,
                Modifier.weight(1f), onClick = { onOpen("view") }
            )
            EditorBottomItem(
                "工具箱", Icons.Filled.Handyman, activePanel == "toolbox", compact,
                Modifier.weight(1f), onClick = { onOpen("toolbox") }
            )
        }
    }
}

@Composable
internal fun EditorPanelSheet(
    title: String,
    icon: ImageVector,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    val maxHeight = minOf(437.dp, LocalConfiguration.current.screenHeightDp.dp * 0.6f)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 15.dp, topEnd = 15.dp),
        color = Color.White,
        tonalElevation = 4.dp
    ) {
        Column(Modifier.fillMaxWidth().heightIn(max = maxHeight)) {
            Box(
                Modifier.align(Alignment.CenterHorizontally)
                    .padding(top = 14.dp, bottom = 10.dp)
                    .size(width = 34.dp, height = 5.dp)
                    .background(Color(0xFFD8D9E0), CircleShape)
            )
            Row(
                Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(37.dp).background(Color(0xFFF0EDFF), RoundedCornerShape(15.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = Color(0xFF6658E8), modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    title,
                    modifier = Modifier.weight(1f),
                    color = Color(0xFF202126),
                    fontSize = 16.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.Medium
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "关闭$title", tint = Color(0xFF9299AB), modifier = Modifier.size(16.dp))
                }
            }
            content()
        }
    }
}

@Composable
private fun EditorBottomItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    compact: Boolean,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    onClick: () -> Unit
) {
    val colors = bookDetailColors()
    val tint = if (selected || accent) colors.accent else colors.secondary
    Column(
        modifier.height(if (compact) 48.dp else 68.dp)
            .clip(RoundedCornerShape(10.dp))
            .semantics { this.selected = selected }
            .clickable(role = Role.Tab, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            icon, contentDescription = if (compact) label else null,
            modifier = Modifier.size(if (compact) 20.dp else 21.dp), tint = tint
        )
        if (!compact) {
            Spacer(Modifier.height(3.dp))
            Text(
                label, color = tint, fontSize = 9.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}
