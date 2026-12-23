package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.SwitchDefaults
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

@Composable
internal fun settingsSwitchColors(checkedTrackColor: Color = appColors.accent) = with(appColors) {
    SwitchDefaults.colors(
        checkedThumbColor = onAccent,
        checkedTrackColor = checkedTrackColor,
        uncheckedTrackColor = switchOffTrack,
        uncheckedBorderColor = Color.Transparent,
        uncheckedThumbColor = switchOffThumb,
        disabledUncheckedTrackColor = switchOffTrack,
        disabledUncheckedBorderColor = Color.Transparent,
        disabledUncheckedThumbColor = switchOffThumb
    )
}

/** 开启时跟随主题色，关闭时统一为浅灰底和白色滑块。 */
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
    val thumb = if (checked) appColors.onAccent else appColors.switchOffThumb
    val track = when {
        !checked -> appColors.switchOffTrack
        enabled -> accent
        else -> accent.copy(alpha = 0.38f)
    }
    Canvas(Modifier.size(width = 40.dp, height = 25.dp)) {
        drawRoundRect(
            color = track,
            cornerRadius = CornerRadius(size.height / 2f)
        )
        drawCircle(
            color = thumb,
            radius = 8.5.dp.toPx(),
            center = Offset((if (checked) 28.5.dp else 11.5.dp).toPx(), size.height / 2f)
        )
    }
}
