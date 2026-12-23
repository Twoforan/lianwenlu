package com.lianwenqi.app.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp

internal val LocalShelfBorder = compositionLocalOf { true }
internal val LocalUiBorder = compositionLocalOf { true }

@Composable
internal fun uiBorderStroke(width: Dp, color: Color): BorderStroke? =
    if (LocalUiBorder.current) BorderStroke(width, color.decorativeBorder()) else null

@Composable
internal fun Modifier.uiBorder(width: Dp, color: Color, shape: Shape = RectangleShape): Modifier =
    if (LocalUiBorder.current) border(width, color.decorativeBorder(), shape) else this

// Keep selection, focus and error indicators visible when decorative borders are hidden.
@Composable
internal fun Color.decorativeBorder(): Color = when {
    !LocalUiBorder.current -> Color.Transparent
    LocalFrostedGlass.current -> copy(alpha = alpha * 0.45f)
    else -> this
}

// A translucent surface exposes its own shadow along the inside edge.
@Composable
internal fun surfaceElevation(normal: Dp): Dp =
    if (LocalFrostedGlass.current) Dp(0f) else normal
