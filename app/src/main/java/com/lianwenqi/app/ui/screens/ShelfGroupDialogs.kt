package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.MoveToInbox
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lianwenqi.app.ui.components.DialogOutsideDismissLayer
import com.lianwenqi.app.ui.components.dialogContentTouchShield
import com.lianwenqi.app.data.entity.BookGroup
import kotlinx.coroutines.launch

private data class GroupDialogColors(val night: Boolean) {
    val surface = if (night) Color(0xFF201F28) else Color.White
    val card = if (night) Color(0xFF292733) else Color(0xFFF7F7FB)
    val border = if (night) Color(0xFF383543) else Color(0xFFEBEEF4)
    val title = if (night) Color(0xFFF2EFF7) else Color(0xFF202126)
    val body = if (night) Color(0xFFB1ACBD) else Color(0xFF70788A)
    val hint = if (night) Color(0xFF9C97A8) else Color(0xFF8B93A5)
    val accent = if (night) Color(0xFF9F94FF) else Color(0xFF6658E8)
    val accentSoft = if (night) Color(0xFF37304F) else Color(0xFFEEE9FF)
    val danger = if (night) Color(0xFFFF9B9B) else Color(0xFFD95560)
    val dangerSoft = if (night) Color(0xFF482C35) else Color(0xFFFFEEF0)
}

@Composable
internal fun ShelfCreateGroupDialog(
    night: Boolean,
    onDismiss: () -> Unit,
    onCreate: suspend (String) -> Long,
    onCreated: (Long) -> Unit = {}
) {
    var name by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }
    val colors = GroupDialogColors(night)
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    GroupDialogFrame(
        title = "新建分组", subtitle = "为书架创建一个新的分类，方便整理和查找。",
        icon = Icons.Filled.Folder, colors = colors, onDismiss = onDismiss,
        footer = {
            GroupDialogOutlineAction("取消", colors, Modifier.weight(1f), onDismiss)
            GroupDialogPrimaryAction(
                if (creating) "正在创建…" else "创建分组", colors,
                name.isNotBlank() && !creating, Modifier.weight(1f)
            ) {
                scope.launch {
                    creating = true
                    val groupId = onCreate(name.trim())
                    onCreated(groupId)
                    onDismiss()
                    creating = false
                }
            }
        }
    ) {
        Text("分组名称", color = colors.title, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = name, onValueChange = { name = it }, modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("例如：正在创作、灵感收藏", color = colors.hint, fontSize = 12.sp) },
            singleLine = true, shape = RoundedCornerShape(11.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = colors.accent, unfocusedBorderColor = colors.border,
                focusedTextColor = colors.title, unfocusedTextColor = colors.title,
                cursorColor = colors.accent, focusedContainerColor = colors.surface,
                unfocusedContainerColor = colors.surface
            )
        )
        Spacer(Modifier.height(4.dp))
        Text("创建后可在分组管理中查看或删除。", color = colors.hint, fontSize = 10.sp)
    }
}

@Composable
internal fun ShelfMoveGroupDialog(
    night: Boolean, groups: List<BookGroup>, title: String, subtitle: String,
    initialGroupId: Long?, hasInitialSelection: Boolean, onDismiss: () -> Unit, onMove: (Long?) -> Unit
) {
    val colors = GroupDialogColors(night)
    var selectedId by remember(groups, initialGroupId, hasInitialSelection) { mutableStateOf(initialGroupId) }
    var hasSelection by remember(groups, initialGroupId, hasInitialSelection) { mutableStateOf(hasInitialSelection) }
    GroupDialogFrame(
        title = title, subtitle = subtitle, icon = Icons.Filled.MoveToInbox,
        colors = colors, onDismiss = onDismiss,
        footer = {
            GroupDialogOutlineAction("取消", colors, Modifier.weight(1f), onDismiss)
            GroupDialogPrimaryAction("移动到此分组", colors, hasSelection, Modifier.weight(1f)) { onMove(selectedId) }
        }
    ) {
        Text("选择目标分组", color = colors.title, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        Column(Modifier.fillMaxWidth().heightIn(max = 330.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GroupChoiceRow("不分组", "移至书架的未分组区域", hasSelection && selectedId == null, colors) {
                selectedId = null; hasSelection = true
            }
            groups.forEach { group ->
                GroupChoiceRow(group.name, "书籍分组", hasSelection && selectedId == group.id, colors) {
                    selectedId = group.id; hasSelection = true
                }
            }
            if (groups.isEmpty()) Text("当前还没有分组，可先取消并新建分组。", color = colors.hint, fontSize = 11.sp)
        }
    }
}

@Composable
internal fun ShelfGroupManagementDialog(
    night: Boolean, groups: List<BookGroup>, bookCounts: Map<Long, Int>, onDismiss: () -> Unit,
    onSelect: (BookGroup) -> Unit, onCreate: () -> Unit, onDelete: (BookGroup) -> Unit
) {
    val colors = GroupDialogColors(night)
    GroupDialogFrame(
        title = "分组管理", subtitle = "查看书籍数量，或删除不再需要的分组。",
        icon = Icons.Filled.LibraryBooks, colors = colors, onDismiss = onDismiss,
        footer = {
            GroupDialogOutlineAction("新建分组", colors, Modifier.weight(1f), onCreate)
            GroupDialogPrimaryAction("完成", colors, true, Modifier.weight(1f), onClick = onDismiss)
        }
    ) {
        if (groups.isEmpty()) {
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(colors.card)
                    .border(1.dp, colors.border, RoundedCornerShape(13.dp)).padding(horizontal = 16.dp, vertical = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.Folder, null, tint = colors.accent, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("还没有分组", color = colors.title, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text("新建一个分组开始整理书籍。", color = colors.hint, fontSize = 11.sp)
                }
            }
        } else {
            Column(Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                groups.forEach { group ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(colors.card)
                            .border(1.dp, colors.border, RoundedCornerShape(13.dp))
                            .padding(start = 12.dp, end = 6.dp, top = 9.dp, bottom = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(colors.accentSoft), contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Folder, null, tint = colors.accent, modifier = Modifier.size(19.dp))
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(group.name, color = colors.title, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${bookCounts[group.id] ?: 0} 本书", color = colors.hint, fontSize = 10.sp)
                        }
                        OutlinedButton(
                            onClick = { onSelect(group) }, modifier = Modifier.height(34.dp), shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, colors.border), colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.accent),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                        ) { Text("查看", fontSize = 10.sp) }
                        IconButton(onClick = { onDelete(group) }, modifier = Modifier.size(38.dp)) {
                            Icon(Icons.Filled.DeleteOutline, "删除${group.name}", tint = colors.danger, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ShelfDeleteGroupDialog(night: Boolean, groupName: String, bookCount: Int, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val colors = GroupDialogColors(night)
    GroupDialogFrame(
        title = "删除分组", subtitle = "确认后将永久删除该分组。", icon = Icons.Filled.DeleteOutline,
        colors = colors, onDismiss = onDismiss,
        footer = {
            GroupDialogOutlineAction("取消", colors, Modifier.weight(1f), onDismiss)
            GroupDialogPrimaryAction("删除分组", colors, true, Modifier.weight(1f), danger = true, onClick = onConfirm)
        }
    ) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(colors.dangerSoft).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("“$groupName”", color = colors.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(
                if (bookCount > 0) "分组中的 $bookCount 本书会自动移至未分组，书籍内容不会删除。" else "该分组为空，不会影响其他书籍。",
                color = colors.body, fontSize = 11.sp, lineHeight = 17.sp
            )
        }
    }
}

@Composable
private fun GroupChoiceRow(title: String, subtitle: String, selected: Boolean, colors: GroupDialogColors, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (selected) colors.accentSoft else colors.card)
            .border(1.dp, if (selected) colors.accent.copy(alpha = 0.55f) else colors.border, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(colors.surface), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Folder, null, tint = colors.accent, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = colors.title, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = colors.hint, fontSize = 10.sp)
        }
        if (selected) Icon(Icons.Filled.Check, "已选择", tint = colors.accent, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun GroupDialogFrame(
    title: String, subtitle: String, icon: ImageVector, colors: GroupDialogColors, onDismiss: () -> Unit,
    footer: @Composable RowScope.() -> Unit, content: @Composable ColumnScope.() -> Unit
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            DialogOutsideDismissLayer(onDismiss)
            Surface(
                modifier = Modifier.fillMaxWidth(0.96f).widthIn(max = 460.dp)
                    .dialogContentTouchShield(),
                shape = RoundedCornerShape(15.dp),
                color = colors.surface, border = BorderStroke(1.dp, colors.border), shadowElevation = 18.dp
            ) {
            Column(Modifier.fillMaxWidth().heightIn(max = 620.dp)) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 15.dp, bottom = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(colors.accentSoft), contentAlignment = Alignment.Center) {
                        Icon(icon, null, tint = colors.accent, modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(title, color = colors.title, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(2.dp))
                        Text(subtitle, color = colors.hint, fontSize = 10.sp, lineHeight = 14.sp)
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Filled.Close, "关闭", tint = colors.hint, modifier = Modifier.size(17.dp))
                    }
                }
                HorizontalDivider(color = colors.border)
                Column(
                    Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp),
                    content = content
                )
                HorizontalDivider(color = colors.border)
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically, content = footer
                )
            }
        }
    }
}
}

@Composable
private fun GroupDialogOutlineAction(label: String, colors: GroupDialogColors, modifier: Modifier, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick, modifier = modifier.height(44.dp), shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, colors.border), colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.body),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp)
    ) { Text(label, fontSize = 12.sp, maxLines = 1) }
}

@Composable
private fun GroupDialogPrimaryAction(
    label: String, colors: GroupDialogColors, enabled: Boolean, modifier: Modifier,
    danger: Boolean = false, onClick: () -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier.height(44.dp).clip(shape)
            .background(if (danger) Brush.linearGradient(listOf(Color(0xFFD95560), Color(0xFFE97178))) else Brush.linearGradient(listOf(Color(0xFF6658E8), Color(0xFF8376F1)))
            ).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = if (enabled) Color.White else Color.White.copy(alpha = 0.68f), fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}
