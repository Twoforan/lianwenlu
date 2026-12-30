package com.lianwenqi.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

internal fun themeColors(night: Boolean, theme: ThemeAccent) = with(theme.palette(night)) {
    val base = if (night) darkColorScheme() else lightColorScheme()
    base.copy(
        primary = accent, onPrimary = onAccent, primaryContainer = accentSoft, onPrimaryContainer = accent,
        secondary = accent, onSecondary = onAccent, secondaryContainer = accentSoft, onSecondaryContainer = accent,
        tertiary = accent, onTertiary = onAccent, tertiaryContainer = accentSoft, onTertiaryContainer = accent,
        background = page, onBackground = text, surface = surface, onSurface = text,
        surfaceVariant = page, onSurfaceVariant = muted, surfaceTint = androidx.compose.ui.graphics.Color.Transparent,
        surfaceContainerLowest = surface, surfaceContainerLow = surface, surfaceContainer = surface,
        surfaceContainerHigh = surface, surfaceContainerHighest = surface, surfaceBright = surface, surfaceDim = page,
        outline = muted, outlineVariant = divider,
        error = danger, onError = if (night) page else surface,
        errorContainer = danger.copy(alpha = 0.12f), onErrorContainer = danger,
        inverseSurface = text, inverseOnSurface = page, inversePrimary = theme.palette(!night).accent
    )
}

@Suppress("DEPRECATION")
@Composable
internal fun LianWenQiTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    theme: ThemeAccent = ThemeAccent.WISTERIA,
    frosted: Boolean = false,
    content: @Composable () -> Unit
) {
    val colors = remember(darkTheme, theme) { themeColors(darkTheme, theme) }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            // 旧系统直接设置背景，边到边模式下通过图标明暗同步三键导航栏。
            window.statusBarColor = colors.background.toArgb()
            window.navigationBarColor = colors.background.toArgb()
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }
    CompositionLocalProvider(LocalThemeAccent provides theme, LocalFrostedGlass provides frosted) {
        MaterialTheme(colorScheme = colors, typography = AppTypography, content = content)
    }
}
