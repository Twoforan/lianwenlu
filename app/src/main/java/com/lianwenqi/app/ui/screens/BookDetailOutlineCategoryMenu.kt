package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 与书架「全部分组 / 更多」保持一致的紧凑下拉菜单。 */
@Composable
internal fun OutlineCategoryMenu(
    expanded: Boolean,
    pinned: Boolean,
    updatable: Boolean,
    onDismiss: () -> Unit,
    onTogglePinned: () -> Unit,
    onToggleUpdatable: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = bookDetailColors()
    val borderColor = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) {
        Color(0xFF34313F)
    } else {
        Color(0xFFE3E6EE)
    }
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier.width(131.dp).testTag("outline-category-menu"),
        offset = DpOffset(0.dp, 8.dp),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, borderColor),
        containerColor = colors.page,
        tonalElevation = 0.dp,
        shadowElevation = 8.dp
    ) {
        OutlineCategoryMenuItem(if (pinned) "取消常驻化" else "常驻化", colors.text, onTogglePinned)
        HorizontalDivider(color = borderColor, thickness = 1.dp)
        OutlineCategoryMenuItem(if (updatable) "取消可更新" else "可更新", colors.text, onToggleUpdatable)
        HorizontalDivider(color = borderColor, thickness = 1.dp)
        OutlineCategoryMenuItem("编辑名称", colors.text, onRename)
        HorizontalDivider(color = borderColor, thickness = 1.dp)
        OutlineCategoryMenuItem("删除", colors.text, onDelete)
    }
}

@Composable
private fun OutlineCategoryMenuItem(text: String, color: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 15.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(text, color = color, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
