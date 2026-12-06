package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.TextSnippet
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lianwenqi.app.ui.components.CenteredDialogLayout
import com.lianwenqi.app.ui.components.dialogContentTouchShield

internal enum class BookExportAction {
    BOOK_TXT,
    BOOK_WORD,
    BOOK_PDF,
    OUTLINE_JSON,
    OUTLINE_TAG_ZIP
}

private class ExportDialogColors(night: Boolean) {
    val surface = if (night) Color(0xFF201F28) else Color.White
    val card = if (night) Color(0xFF292733) else Color(0xFFF7F7FB)
    val border = if (night) Color(0xFF383543) else Color(0xFFEBEEF4)
    val title = if (night) Color(0xFFF2EFF7) else Color(0xFF202126)
    val body = if (night) Color(0xFFB1ACBD) else Color(0xFF70788A)
    val hint = if (night) Color(0xFF9C97A8) else Color(0xFF8B93A5)
    val accent = if (night) Color(0xFF9F94FF) else Color(0xFF6658E8)
    val accentSoft = if (night) Color(0xFF37304F) else Color(0xFFF3F1FF)
}

@Composable
internal fun BookExportDialog(
    night: Boolean,
    bookTitle: String,
    onDismiss: () -> Unit,
    onExport: (BookExportAction) -> Unit
) {
    val colors = ExportDialogColors(night)
    val actionShape = RoundedCornerShape(12.dp)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        CenteredDialogLayout(
            onDismissRequest = onDismiss,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp)
        ) {
            Surface(
                modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth()
                    .heightIn(max = minOf(720.dp, maxHeight))
                    .testTag("book-export-dialog").dialogContentTouchShield(),
                shape = RoundedCornerShape(16.dp), color = colors.surface,
                contentColor = colors.title, border = BorderStroke(1.dp, colors.border),
                shadowElevation = 18.dp
            ) {
                Column {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 14.dp, bottom = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(colors.accentSoft),
                            contentAlignment = Alignment.Center
                        ) { Icon(Icons.Outlined.MenuBook, null, Modifier.size(22.dp), tint = colors.accent) }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("导出书籍", modifier = Modifier.semantics { heading() }, fontSize = 18.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold)
                            Text("《$bookTitle》 · 选择要导出的内容与格式", color = colors.hint, fontSize = 11.sp, lineHeight = 16.sp)
                        }
                        IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, "关闭导出书籍", Modifier.size(18.dp), tint = colors.hint) }
                    }
                    HorizontalDivider(color = colors.border)
                    Column(
                        Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        ExportSection("导出书籍正文", "将整本正文整理为一个文件", colors)
                        ExportActionCard("导出整本为单个 txt", "整本正文 · 单个 .txt 文件", Icons.Outlined.TextSnippet, colors, Modifier.testTag("book-export-txt")) { onExport(BookExportAction.BOOK_TXT) }
                        ExportActionCard("导出整本为单个 word", "整本正文 · 单个 .doc 文件", Icons.Outlined.Description, colors, Modifier.testTag("book-export-word")) { onExport(BookExportAction.BOOK_WORD) }
                        ExportActionCard("导出整本为单个 pdf", "整本正文 · 单个 .pdf 文件", Icons.Outlined.PictureAsPdf, colors, Modifier.testTag("book-export-pdf")) { onExport(BookExportAction.BOOK_PDF) }
                        ExportSection("导出世界书", "导出本书的全部大纲条目", colors)
                        ExportActionCard("导出所有大纲为单个 json", "所有分类与条目 · 单个 .json 文件", Icons.Outlined.Code, colors, Modifier.testTag("book-export-outline-json")) { onExport(BookExportAction.OUTLINE_JSON) }
                        ExportActionCard("按照标签导出 json", "按条目的标签分别生成 JSON · ZIP 压缩包", Icons.Outlined.Archive, colors, Modifier.testTag("book-export-outline-tag-zip")) { onExport(BookExportAction.OUTLINE_TAG_ZIP) }
                    }
                    HorizontalDivider(color = colors.border)
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.End) {
                        OutlinedButton(
                            onClick = onDismiss, modifier = Modifier.heightIn(min = 44.dp), shape = actionShape,
                            border = BorderStroke(1.dp, colors.border), colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.body),
                            contentPadding = PaddingValues(horizontal = 22.dp, vertical = 10.dp)
                        ) { Text("取消", fontSize = 12.sp) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExportSection(title: String, subtitle: String, colors: ExportDialogColors) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.padding(top = 2.dp)) {
        Text(title, color = colors.title, fontSize = 13.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold)
        Text(subtitle, color = colors.hint, fontSize = 11.sp, lineHeight = 16.sp)
    }
}

@Composable
private fun ExportActionCard(
    title: String,
    description: String,
    icon: ImageVector,
    colors: ExportDialogColors,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier.fillMaxWidth().clip(shape).background(colors.card).border(1.dp, colors.border, shape)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(colors.accentSoft), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(20.dp), tint = colors.accent)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = colors.title, fontSize = 13.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
            Text(description, color = colors.body, fontSize = 11.sp, lineHeight = 17.sp)
        }
        Text("导出", color = colors.accent, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}
