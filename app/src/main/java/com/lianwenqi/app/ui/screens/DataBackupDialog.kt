package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lianwenqi.app.ui.components.DialogOutsideDismissLayer
import com.lianwenqi.app.ui.components.dialogContentTouchShield
import com.lianwenqi.app.R
import com.lianwenqi.app.data.BackupSections

/** 沿用设置页与选择器弹窗的紫色、细边框和固定底部操作。 */
private class BackupDialogColors(dark: Boolean) {
    val surface = if (dark) Color(0xFF201F28) else Color.White
    val text = if (dark) Color(0xFFF2EFF7) else Color(0xFF1C2030)
    val muted = if (dark) Color(0xFFAAA5B8) else Color(0xFF70798C)
    val line = if (dark) Color(0xFF373340) else Color(0xFFEAECF2)
    val accent = if (dark) Color(0xFFB0A7FF) else Color(0xFF6658E8)
    val onAccent = if (dark) Color(0xFF231A54) else Color.White
    val soft = if (dark) Color(0xFF302A4D) else Color(0xFFF0EFFF)
    val row = if (dark) Color(0xFF292630) else Color(0xFFF8F8FB)
}

@Composable
internal fun DataBackupDialog(
    selectedSections: Set<String>,
    onSelectionChange: (Set<String>) -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit
) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val colors = remember(dark) { BackupDialogColors(dark) }
    val selectedCount = BackupSections.all.count { it in selectedSections }
    val allSelected = selectedCount == BackupSections.all.size
    val canExport = selectedCount > 0

    fun toggleSection(section: String, checked: Boolean) {
        onSelectionChange(if (checked) selectedSections + section else selectedSections - section)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BoxWithConstraints(
            Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            DialogOutsideDismissLayer(onDismiss)
            Surface(
                modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth().heightIn(max = maxHeight)
                    .dialogContentTouchShield(),
                shape = RoundedCornerShape(16.dp),
                color = colors.surface,
                contentColor = colors.text,
                border = BorderStroke(1.dp, colors.line),
                shadowElevation = 16.dp
            ) {
                Column {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp, top = 14.dp, bottom = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(colors.soft),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(painterResource(R.drawable.ic_general_backup), null, Modifier.size(26.dp), tint = colors.accent)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("数据备份", fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
                            Text("选择内容，留存一份创作备份", color = colors.muted, fontSize = 11.sp, lineHeight = 16.sp)
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Filled.Close, "关闭数据备份", Modifier.size(20.dp), tint = colors.muted)
                        }
                    }
                    HorizontalDivider(color = colors.line)

                    Column(
                        Modifier.weight(1f, fill = false).fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("备份内容", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                "已选 $selectedCount / ${BackupSections.all.size} 项",
                                Modifier.weight(1f).padding(start = 8.dp),
                                color = colors.muted, fontSize = 11.sp
                            )
                            TextButton(
                                onClick = { onSelectionChange(if (allSelected) emptySet() else BackupSections.all.toSet()) },
                                colors = ButtonDefaults.textButtonColors(contentColor = colors.accent),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                Text(if (allSelected) "取消全选" else "全选", fontSize = 12.sp)
                            }
                        }
                        BackupOptionCard(
                            title = "提示词库", description = "模型提示词与快捷提示词",
                            icon = Icons.Outlined.AutoAwesome, checked = BackupSections.PROMPTS in selectedSections,
                            colors = colors, onCheckedChange = { toggleSection(BackupSections.PROMPTS, it) }
                        )
                        BackupOptionCard(
                            title = "系统设置", description = "当前应用的系统设置与偏好配置",
                            icon = Icons.Outlined.Tune, checked = BackupSections.SETTINGS in selectedSections,
                            colors = colors, onCheckedChange = { toggleSection(BackupSections.SETTINGS, it) }
                        )
                        BackupOptionCard(
                            title = "全部书籍", description = "大纲、正文、章节梗概与卷梗概",
                            icon = Icons.AutoMirrored.Outlined.MenuBook, checked = BackupSections.BOOKS in selectedSections,
                            colors = colors, onCheckedChange = { toggleSection(BackupSections.BOOKS, it) }
                        )
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(colors.row).padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Outlined.FolderZip, null, Modifier.size(18.dp), tint = colors.muted)
                            Text(
                                "导出为 ZIP 文件，可在「数据恢复」中导入。",
                                color = colors.muted, fontSize = 11.sp, lineHeight = 17.sp
                            )
                        }
                    }

                    HorizontalDivider(color = colors.line)
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (!canExport) {
                            Text("请至少选择一项备份内容", color = colors.muted, fontSize = 12.sp, lineHeight = 18.sp)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { if (canExport) onShare() }, enabled = canExport,
                                modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, colors.line),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = colors.accent,
                                    disabledContentColor = colors.muted.copy(alpha = 0.5f)
                                ),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp)
                            ) {
                                Icon(Icons.Outlined.Share, null, Modifier.size(17.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("分享备份", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            }
                            Button(
                                onClick = { if (canExport) onSave() }, enabled = canExport,
                                modifier = Modifier.weight(1.3f).heightIn(min = 46.dp),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.accent, contentColor = colors.onAccent,
                                    disabledContainerColor = colors.soft,
                                    disabledContentColor = colors.muted.copy(alpha = 0.5f)
                                ),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp)
                            ) {
                                Icon(Icons.Outlined.FileDownload, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("保存到文件", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BackupOptionCard(
    title: String,
    description: String,
    icon: ImageVector,
    checked: Boolean,
    colors: BackupDialogColors,
    onCheckedChange: (Boolean) -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape)
            .background(if (checked) colors.soft.copy(alpha = 0.6f) else colors.surface)
            .border(1.dp, if (checked) colors.accent.copy(alpha = 0.35f) else colors.line, shape)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onCheckedChange)
            .padding(horizontal = 12.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(if (checked) colors.soft else colors.row),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, Modifier.size(21.dp), tint = if (checked) colors.accent else colors.muted)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = colors.text, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
            Text(description, color = colors.muted, fontSize = 11.sp, lineHeight = 17.sp)
        }
        Box(
            Modifier.size(22.dp).clip(RoundedCornerShape(7.dp))
                .background(if (checked) colors.accent else colors.surface)
                .border(1.dp, if (checked) colors.accent else colors.muted.copy(alpha = 0.45f), RoundedCornerShape(7.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (checked) Icon(Icons.Filled.Check, null, Modifier.size(15.dp), tint = colors.onAccent)
        }
    }
}
