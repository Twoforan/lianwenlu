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
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lianwenqi.app.ui.components.DialogOutsideDismissLayer
import com.lianwenqi.app.ui.components.dialogContentTouchShield
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.ui.components.BookCover

/** 与书架分组弹窗保持一致，显式跟随书架的日 / 夜间模式。 */
private class CopyBookDialogColors(night: Boolean) {
    val surface = if (night) Color(0xFF201F28) else Color.White
    val card = if (night) Color(0xFF292733) else Color(0xFFF7F7FB)
    val border = if (night) Color(0xFF383543) else Color(0xFFEBEEF4)
    val title = if (night) Color(0xFFF2EFF7) else Color(0xFF202126)
    val body = if (night) Color(0xFFB1ACBD) else Color(0xFF70788A)
    val hint = if (night) Color(0xFF9C97A8) else Color(0xFF8B93A5)
    val accent = if (night) Color(0xFF9F94FF) else Color(0xFF6658E8)
    val accentSoft = if (night) Color(0xFF37304F) else Color(0xFFF3F1FF)
    val onAccent = if (night) Color(0xFF231A54) else Color.White
}

/** 只管理复制选项；创建副本与书架定位仍由原有 ViewModel 负责。 */
@Composable
internal fun ShelfCopyBookDialog(
    book: Book,
    night: Boolean,
    onDismiss: () -> Unit,
    onCopy: (copyOutline: Boolean, copySummaries: Boolean, copyContent: Boolean) -> Unit
) {
    var copyOutline by rememberSaveable(book.id) { mutableStateOf(true) }
    var copySummaries by rememberSaveable(book.id) { mutableStateOf(false) }
    var copyContent by rememberSaveable(book.id) { mutableStateOf(false) }
    val colors = CopyBookDialogColors(night)
    val selectedCount = listOf(copyOutline, copySummaries, copyContent).count { it }
    val canCopy = selectedCount > 0
    val actionShape = RoundedCornerShape(12.dp)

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
                modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth()
                    .heightIn(max = minOf(680.dp, maxHeight)).testTag("shelf-copy-dialog")
                    .dialogContentTouchShield(),
                shape = RoundedCornerShape(16.dp),
                color = colors.surface,
                contentColor = colors.title,
                border = BorderStroke(1.dp, colors.border),
                shadowElevation = 18.dp
            ) {
                Column {
                    Row(
                        Modifier.fillMaxWidth()
                            .padding(start = 16.dp, end = 6.dp, top = 14.dp, bottom = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(colors.accentSoft),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Outlined.ContentCopy, null, Modifier.size(22.dp), tint = colors.accent)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                "复制本书", modifier = Modifier.semantics { heading() },
                                fontSize = 18.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold
                            )
                            Text("选择内容，创建新的创作副本", color = colors.hint, fontSize = 11.sp, lineHeight = 16.sp)
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Filled.Close, "关闭复制本书", Modifier.size(18.dp), tint = colors.hint)
                        }
                    }
                    HorizontalDivider(color = colors.border)

                    Column(
                        Modifier.weight(1f, fill = false).fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .background(colors.card).border(1.dp, colors.border, RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            BookCover(
                                book = book,
                                modifier = Modifier.size(width = 42.dp, height = 58.dp).clearAndSetSemantics { },
                                cornerRadius = 5.dp,
                                titleSize = 7
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("复制来源", color = colors.hint, fontSize = 10.sp, lineHeight = 15.sp)
                                Text(
                                    book.title.ifBlank { "未命名书籍" }, color = colors.title, fontSize = 14.sp, lineHeight = 20.sp,
                                    fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis
                                )
                                Text("保留书籍信息、分组与文风绑定", color = colors.body, fontSize = 10.sp, lineHeight = 15.sp)
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("复制内容", Modifier.weight(1f), fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
                            Text("已选 $selectedCount / 3 项", color = colors.accent, fontSize = 11.sp, lineHeight = 17.sp)
                        }
                        CopyBookOptionCard(
                            title = "本书大纲", description = "大纲条目、分类与字段模板",
                            icon = Icons.Outlined.AccountTree, checked = copyOutline, colors = colors,
                            modifier = Modifier.testTag("shelf-copy-outline"),
                            onCheckedChange = { copyOutline = it }
                        )
                        CopyBookOptionCard(
                            title = "所有梗概", description = "章节梗概与当前生效的卷梗概",
                            icon = Icons.Outlined.Description, checked = copySummaries, colors = colors,
                            modifier = Modifier.testTag("shelf-copy-summaries"),
                            onCheckedChange = { copySummaries = it }
                        )
                        CopyBookOptionCard(
                            title = "章节正文", description = "全部章节正文与目录结构",
                            icon = Icons.AutoMirrored.Outlined.MenuBook, checked = copyContent, colors = colors,
                            modifier = Modifier.testTag("shelf-copy-content"),
                            onCheckedChange = { copyContent = it }
                        )
                    }

                    HorizontalDivider(color = colors.border)
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            if (canCopy) "新书书名将自动添加序号，原书内容不会改变。" else "请至少选择一项复制内容",
                            color = if (canCopy) colors.hint else colors.accent,
                            fontSize = 11.sp, lineHeight = 17.sp,
                            modifier = Modifier.testTag("shelf-copy-hint")
                        )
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
                                onClick = { if (canCopy) onCopy(copyOutline, copySummaries, copyContent) },
                                enabled = canCopy,
                                modifier = Modifier.weight(1f).heightIn(min = 46.dp)
                                    .background(
                                        if (canCopy) Brush.horizontalGradient(listOf(Color(0xFF6658E8), Color(0xFF8376F1)))
                                        else Brush.horizontalGradient(listOf(colors.card, colors.card)),
                                        actionShape
                                    ).testTag("shelf-copy-confirm"),
                                shape = actionShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.Transparent, contentColor = Color.White,
                                    disabledContainerColor = Color.Transparent, disabledContentColor = colors.hint
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp)
                            ) {
                                Icon(Icons.Outlined.ContentCopy, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("开始复制", fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CopyBookOptionCard(
    title: String,
    description: String,
    icon: ImageVector,
    checked: Boolean,
    colors: CopyBookDialogColors,
    modifier: Modifier = Modifier,
    onCheckedChange: (Boolean) -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier.fillMaxWidth().clip(shape)
            .background(if (checked) colors.accentSoft else colors.surface)
            .border(1.dp, if (checked) colors.accent.copy(alpha = 0.45f) else colors.border, shape)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onCheckedChange)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            Modifier.size(36.dp).clip(RoundedCornerShape(10.dp))
                .background(if (checked) colors.surface else colors.card),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, Modifier.size(20.dp), tint = if (checked) colors.accent else colors.body)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = colors.title, fontSize = 13.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
            Text(description, color = colors.body, fontSize = 11.sp, lineHeight = 17.sp)
        }
        Box(
            Modifier.size(21.dp).clip(RoundedCornerShape(6.dp))
                .background(if (checked) colors.accent else colors.surface)
                .border(1.dp, if (checked) colors.accent else colors.hint.copy(alpha = 0.55f), RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (checked) Icon(Icons.Filled.Check, null, Modifier.size(15.dp), tint = colors.onAccent)
        }
    }
}
