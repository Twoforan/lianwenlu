package com.lianwenqi.app.ui.screens

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.R

/** 首字头像和独立标题；右侧保留移动、删除入口。 */
@Composable
internal fun OutlineItemHeader(
    label: String,
    onMove: () -> Unit,
    onDelete: () -> Unit,
    showManagementActions: Boolean = true
) {
    val colors = bookDetailColors()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(30.dp).clip(RoundedCornerShape(10.dp))
                .background(appColors.accentSoft),
            contentAlignment = Alignment.Center
        ) {
            // 头像是标题的装饰，不重复朗读，也不拆开补充平面的 Unicode 字符。
            Text(
                label.ifBlank { "纲" }.let { it.take(Character.charCount(it.codePointAt(0))) },
                Modifier.clearAndSetSemantics {},
                color = colors.accent, fontSize = 14.sp, fontWeight = FontWeight.Medium
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            label, Modifier.weight(1f), color = colors.text,
            fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        if (showManagementActions) {
            OutlineItemHeaderActions(onMove = onMove, onDelete = onDelete)
        }
    }
}

/** 图标保持轻量，点击区域仍为48dp。 */
@Composable
internal fun OutlineItemHeaderActions(
    onMove: () -> Unit,
    onDelete: () -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlineAction(R.drawable.ic_outline_move, "移动到其他分类", onMove, tint = appColors.muted)
        OutlineAction(R.drawable.ic_outline_delete, "删除大纲条目", onDelete, tint = MaterialTheme.colorScheme.error)
    }
}

/** 底部横向图文操作；24dp视觉标签放在48dp高的独立点击区内。 */
@Composable
internal fun OutlineItemActions(
    pinned: Boolean,
    updatable: Boolean,
    onTogglePinned: () -> Unit,
    onToggleUpdatable: () -> Unit,
    onEdit: () -> Unit,
    showManagementActions: Boolean = true
) {
    val colors = bookDetailColors()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (showManagementActions) {
            OutlineStatusAction(R.drawable.ic_outline_pin, "常驻化", pinned, onTogglePinned)
            OutlineStatusAction(R.drawable.ic_outline_update, "可更新", updatable, onToggleUpdatable)
        }
        Spacer(Modifier.weight(1f))
        Box(
            Modifier.widthIn(min = 48.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(6.dp))
                .clickable(role = Role.Button, onClick = onEdit)
                .semantics(mergeDescendants = true) { contentDescription = "编辑大纲条目" }
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(painterResource(R.drawable.ic_outline_edit), null, Modifier.size(12.dp), tint = colors.accent)
                Text("编辑", color = colors.accent, fontSize = 10.sp, maxLines = 1)
            }
        }
    }
}

@Composable
private fun OutlineStatusAction(
    @DrawableRes icon: Int,
    label: String,
    checked: Boolean,
    onClick: () -> Unit
) {
    val colors = bookDetailColors()
    val foreground = if (checked) colors.accent else colors.secondary
    Box(
        Modifier.widthIn(min = 48.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(6.dp))
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onClick() }),
        contentAlignment = Alignment.Center
    ) {
        Row(
            Modifier.clip(RoundedCornerShape(5.dp))
                .background(if (checked) appColors.accentSoft else Color.Transparent)
                .padding(horizontal = 7.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(painterResource(icon), null, Modifier.size(12.dp), tint = foreground)
            Text(label, color = foreground, fontSize = 10.sp, lineHeight = 14.sp, maxLines = 1)
        }
    }
}

@Composable
private fun OutlineAction(@DrawableRes icon: Int, description: String, onClick: () -> Unit, tint: Color) {
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp)) {
        Icon(painterResource(icon), description, Modifier.size(15.dp), tint = tint)
    }
}
