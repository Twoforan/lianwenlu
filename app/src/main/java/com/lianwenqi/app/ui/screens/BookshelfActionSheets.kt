package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.data.BookSummary
import com.lianwenqi.app.ui.components.BookCover

/** 与阅读预览面板使用同一套圆角、把手、标题和紫色强调色。 */
private data class ShelfSheetColors(val night: Boolean) {
    val surface = if (night) Color(0xFF201F28) else Color.White
    val card = if (night) Color(0xFF292733) else Color(0xFFF5F6FA)
    val border = if (night) Color(0xFF34313F) else Color(0xFFECEAF0)
    val text = if (night) Color(0xFFF2EFF7) else Color(0xFF202126)
    val muted = if (night) Color(0xFF9C97A8) else Color(0xFF9299AB)
    val handle = if (night) Color(0xFF504B5F) else Color(0xFFD8D9E0)
    val accent = if (night) Color(0xFF9F94FF) else Color(0xFF6658E8)
    val accentBackground = if (night) Color(0xFF37304F) else Color(0xFFF0EDFF)
    val danger = if (night) Color(0xFFFF9B9B) else Color(0xFFD95560)
    val dangerBackground = if (night) Color(0xFF482C35) else Color(0xFFFFEEF0)
}

@Composable
private fun ShelfSheetHeader(
    title: String,
    icon: ImageVector,
    colors: ShelfSheetColors,
    dismissLabel: String,
    onDismiss: () -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier.align(Alignment.CenterHorizontally)
                .padding(top = 14.dp, bottom = 10.dp)
                .size(width = 34.dp, height = 5.dp)
                .background(colors.handle, CircleShape)
        )
        Row(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(37.dp).background(colors.accentBackground, RoundedCornerShape(15.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = colors.accent, modifier = Modifier.size(19.dp))
            }
            Spacer(Modifier.width(12.dp))
            Text(
                title, modifier = Modifier.weight(1f), color = colors.text,
                fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium
            )
            IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                Icon(
                    Icons.Rounded.Close, contentDescription = dismissLabel,
                    tint = colors.muted, modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

/** 保持非模态，选书时不会被遮罩阻挡；由 Scaffold 为列表预留面板高度。 */
@Composable
internal fun ShelfBatchManagementPanel(
    selectedCount: Int,
    visibleCount: Int,
    allSelected: Boolean,
    night: Boolean,
    onToggleAll: () -> Unit,
    onMoveToGroup: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = ShelfSheetColors(night)
    val maxHeight = minOf(437.dp, LocalConfiguration.current.screenHeightDp.dp * 0.6f)
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("shelf-batch-panel"),
        shape = RoundedCornerShape(topStart = 15.dp, topEnd = 15.dp),
        color = colors.surface,
        shadowElevation = 4.dp
    ) {
        Column(Modifier.fillMaxWidth().heightIn(max = maxHeight)) {
            ShelfSheetHeader("批量管理", Icons.Outlined.LibraryBooks, colors, "取消批量管理", onDismiss)
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                    .padding(start = 24.dp, end = 24.dp, bottom = 20.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth()
                        .background(colors.card, RoundedCornerShape(16.dp))
                        .border(1.dp, colors.border, RoundedCornerShape(16.dp))
                        .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "已选 $selectedCount 本", color = colors.text,
                            fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium
                        )
                        Text("当前显示 $visibleCount 本", color = colors.muted, fontSize = 12.sp, lineHeight = 18.sp)
                    }
                    TextButton(
                        enabled = visibleCount > 0,
                        onClick = onToggleAll,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = colors.accent,
                            disabledContentColor = colors.muted.copy(alpha = 0.5f)
                        )
                    ) {
                        Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (allSelected) "取消全选" else "全选", fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ShelfBatchAction(
                        "纳入分组", Icons.Outlined.DriveFileMove, selectedCount > 0,
                        colors.accentBackground, colors.accent, onMoveToGroup, Modifier.weight(1f)
                    )
                    ShelfBatchAction(
                        "删除", Icons.Outlined.DeleteOutline, selectedCount > 0,
                        colors.dangerBackground, colors.danger, onDelete, Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun ShelfBatchAction(
    label: String,
    icon: ImageVector,
    enabled: Boolean,
    background: Color,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onClick, enabled = enabled,
        modifier = modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = background, contentColor = tint,
            disabledContainerColor = background.copy(alpha = 0.5f),
            disabledContentColor = tint.copy(alpha = 0.38f)
        ),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 12.dp)
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, fontSize = 13.sp, lineHeight = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

internal data class ShelfBookAction(
    val icon: ImageVector,
    val label: String,
    val danger: Boolean = false,
    val onClick: () -> Unit
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShelfBookMoreSheet(
    item: BookSummary,
    actions: List<ShelfBookAction>,
    night: Boolean,
    onDismiss: () -> Unit
) {
    val colors = ShelfSheetColors(night)
    val maxHeight = minOf(437.dp, LocalConfiguration.current.screenHeightDp.dp * 0.6f)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 15.dp, topEnd = 15.dp),
        containerColor = colors.surface,
        contentColor = colors.text,
        tonalElevation = 0.dp,
        dragHandle = null
    ) {
        Column(Modifier.fillMaxWidth().heightIn(max = maxHeight).testTag("shelf-book-more-sheet")) {
            ShelfSheetHeader("更多操作", Icons.Outlined.MenuBook, colors, "关闭书本更多", onDismiss)
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                    .padding(start = 24.dp, end = 24.dp, bottom = 20.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth()
                        .background(colors.card, RoundedCornerShape(16.dp))
                        .border(1.dp, colors.border, RoundedCornerShape(16.dp))
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BookCover(item.book, Modifier.size(width = 40.dp, height = 52.dp), cornerRadius = 5.dp, titleSize = 8)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            item.book.title.ifBlank { "未命名书籍" }, color = colors.text,
                            fontSize = 14.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium,
                            maxLines = 2, overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "${item.chapterCount} 章 · ${item.wordCount} 字", color = colors.muted,
                            fontSize = 12.sp, lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                Column(
                    Modifier.fillMaxWidth()
                        .background(colors.card, RoundedCornerShape(16.dp))
                        .border(1.dp, colors.border, RoundedCornerShape(16.dp))
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    actions.chunked(4).forEach { rowActions ->
                        Row(Modifier.fillMaxWidth()) {
                            rowActions.forEach { action ->
                                ShelfBookGridAction(action, colors, Modifier.weight(1f))
                            }
                            repeat(4 - rowActions.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShelfBookGridAction(action: ShelfBookAction, colors: ShelfSheetColors, modifier: Modifier) {
    val tint = if (action.danger) colors.danger else colors.accent
    Column(
        modifier.clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = action.onClick)
            .padding(horizontal = 2.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            Modifier.size(40.dp).background(
                if (action.danger) colors.dangerBackground else colors.accentBackground,
                RoundedCornerShape(13.dp)
            ),
            contentAlignment = Alignment.Center
        ) {
            Icon(action.icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        }
        Text(
            action.label, color = if (action.danger) colors.danger else colors.text,
            fontSize = 12.sp, lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}
