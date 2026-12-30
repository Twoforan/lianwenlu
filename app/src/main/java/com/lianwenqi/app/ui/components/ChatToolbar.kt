package com.lianwenqi.app.ui.components

import com.lianwenqi.app.ui.theme.frostedBackdrop
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.lianwenqi.app.ui.theme.appColors

@Composable
internal fun ChatToolbar(
    modifier: Modifier = Modifier,
    trailingContent: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable RowScope.() -> Unit
) {
    Row(
        modifier
            .fillMaxWidth()
            .frostedBackdrop()
            .background(appColors.surface)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )
        trailingContent?.invoke(this)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ChatToolbarAction(
    iconRes: Int,
    description: String,
    selected: Boolean = false,
    badge: (@Composable () -> Unit)? = null,
    onLongClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val icon: @Composable () -> Unit = {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = description,
            modifier = Modifier.size(14.dp),
            tint = if (selected) appColors.accent else appColors.muted
        )
    }
    val content: @Composable () -> Unit = {
        if (badge != null) {
            BadgedBox(badge = { badge() }) { icon() }
        } else {
            icon()
        }
    }
    if (onLongClick == null) {
        IconButton(modifier = Modifier.size(48.dp), onClick = onClick) { content() }
    } else {
        Box(
            Modifier.size(48.dp).clip(CircleShape).combinedClickable(
                role = Role.Button, onClick = onClick,
                onLongClickLabel = onLongClickLabel, onLongClick = onLongClick
            ),
            contentAlignment = Alignment.Center
        ) { content() }
    }
}
