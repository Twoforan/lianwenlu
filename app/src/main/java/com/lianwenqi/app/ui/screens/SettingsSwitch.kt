package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.lianwenqi.app.R

/** 设置项统一开关：关闭态使用指定的 SVG 图形，开启态延续应用强调色。 */
@Composable
internal fun SettingsSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    label: String? = null,
    checkedTrackColor: Color = Color(0xFF7967D8)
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
        if (!checked) {
            Image(
                painter = painterResource(R.drawable.ic_switch_off),
                contentDescription = null,
                modifier = Modifier.size(width = 40.dp, height = 25.dp)
            )
        } else {
            Canvas(Modifier.size(width = 40.dp, height = 25.dp)) {
                val trackColor = if (enabled) checkedTrackColor else checkedTrackColor.copy(alpha = 0.38f)
                drawRoundRect(
                    color = trackColor,
                    cornerRadius = CornerRadius(size.height / 2f)
                )
                drawCircle(
                    color = Color.White,
                    radius = 8.5.dp.toPx(),
                    center = Offset(28.5.dp.toPx(), size.height / 2f)
                )
            }
        }
    }
}
