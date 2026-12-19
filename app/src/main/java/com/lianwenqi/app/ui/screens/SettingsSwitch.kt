package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.lianwenqi.app.ui.theme.appColors

/** 设置项统一开关：开关轨道和滑块均跟随日夜主题。 */
@Composable
internal fun SettingsSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    label: String? = null,
    checkedTrackColor: Color = appColors.accent
) {
    Box(
        modifier = modifier
            .size(48.dp)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange
            )
            .semantics { label?.let { contentDescription = it } },
        contentAlignment = Alignment.Center
    ) {
        SwitchIndicator(checked, enabled, checkedTrackColor)
    }
}

@Composable
internal fun SwitchIndicator(checked: Boolean, enabled: Boolean = true, accent: Color = appColors.accent) {
    val thumb = if (checked) appColors.onAccent else appColors.surface
    val track = if (checked) accent else appColors.muted
    Canvas(Modifier.size(width = 40.dp, height = 25.dp)) {
        drawRoundRect(
            color = if (enabled) track else track.copy(alpha = 0.38f),
            cornerRadius = CornerRadius(size.height / 2f)
        )
        drawCircle(
            color = thumb,
            radius = 8.5.dp.toPx(),
            center = Offset((if (checked) 28.5.dp else 11.5.dp).toPx(), size.height / 2f)
        )
    }
}
