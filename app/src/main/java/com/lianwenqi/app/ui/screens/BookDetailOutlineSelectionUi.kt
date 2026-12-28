package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.BorderStroke
import com.lianwenqi.app.ui.theme.decorativeBorder
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.ui.theme.appColors

/** 长按统计底栏进入多选；操作按钮沿用设计稿的红色描边和紫色实底。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun OutlineFooter(
    itemCount: Int,
    categoryCount: Int,
    pinnedCount: Int,
    onNewOutline: () -> Unit,
    onStartSelection: () -> Unit,
    selectionMode: Boolean,
    selectedCount: Int,
    busy: Boolean,
    onDeleteSelected: () -> Unit,
    onMoveSelected: () -> Unit,
    onShowVersions: (() -> Unit)? = null
) {
    val colors = bookDetailColors()
    val error = appColors.danger
    Column(
        Modifier.fillMaxWidth().background(colors.page).testTag("outline-footer")
            .combinedClickable(
                enabled = !busy,
                onClick = {},
                onLongClickLabel = "进入大纲多选",
                onLongClick = onStartSelection
            )
    ) {
        HorizontalDivider(thickness = 1.dp, color = colors.divider)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 78.dp).padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    if (selectionMode) "已选择${selectedCount}条大纲" else if (onShowVersions != null) "${itemCount}条大纲" else "已整理${itemCount}条大纲",
                    color = colors.text, fontSize = 11.sp, fontWeight = FontWeight.Medium
                )
                Text("${categoryCount}个分类·${pinnedCount}条常驻", color = colors.secondary, fontSize = 9.sp)
            }
            if (selectionMode) {
                OutlinedButton(
                    onClick = onDeleteSelected,
                    enabled = selectedCount > 0 && !busy,
                    modifier = Modifier.widthIn(min = 80.dp).heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (selectedCount > 0 && !busy) error else colors.divider.decorativeBorder()),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = error),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) { Text("删除大纲", fontSize = 12.sp, maxLines = 1) }
                Button(
                    onClick = onMoveSelected,
                    enabled = selectedCount > 0 && !busy,
                    modifier = Modifier.widthIn(min = 80.dp).heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = appColors.onAccent),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) { Text(if (busy) "处理中…" else "移动大纲", fontSize = 12.sp, maxLines = 1) }
            } else {
                if (onShowVersions != null) {
                    OutlinedButton(
                        onClick = onShowVersions,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("outline-versions"),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.accent),
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) { Text("大纲版本", fontSize = 12.sp, maxLines = 1) }
                }
                Button(
                    onClick = onNewOutline,
                    modifier = Modifier.widthIn(min = if (onShowVersions == null) 112.dp else 84.dp).heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = appColors.onAccent),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Filled.Add, null, Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("新建大纲", fontSize = 12.sp, maxLines = 1)
                }
            }
        }
    }
}

@Composable
internal fun OutlineSelectionToolbar(
    selectedCount: Int,
    allVisibleSelected: Boolean,
    hasVisibleItems: Boolean,
    busy: Boolean,
    onToggleAll: () -> Unit,
    onExit: () -> Unit
) {
    val colors = bookDetailColors()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("已选 $selectedCount 条", Modifier.weight(1f), color = colors.text, fontSize = 13.sp)
        TextButton(onClick = onToggleAll, enabled = hasVisibleItems && !busy) {
            Text(if (allVisibleSelected) "取消全选" else "全选当前分类", fontSize = 12.sp)
        }
        TextButton(onClick = onExit, enabled = !busy) { Text("退出多选", fontSize = 12.sp) }
    }
}
