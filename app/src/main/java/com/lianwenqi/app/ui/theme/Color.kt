package com.lianwenqi.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp
import com.lianwenqi.theme.UiPalette

private data class Accent(val ink: Int, val onInk: Int, val soft: Int) {
    constructor(rgb: UiPalette) : this(rgb.accent, rgb.onAccent, rgb.accentSoft)
}

/** 日夜共用一个稳定的偏好 ID。紫藤直接使用两端共用的默认色。 */
internal enum class ThemeAccent(
    val id: String, val title: String, val verse: String,
    day: Accent, night: Accent
) {
    WISTERIA("wisteria", "紫藤", "一庭花影落书笺",
        Accent(UiPalette.forNight(false)), Accent(UiPalette.forNight(true))),
    CLOUD("cloud", "闲云", "半卷闲云过远山",
        Accent(0x2369B4, 0xFFFFFF, 0xEEF6FF), Accent(0x87C1FF, 0x0A2C52, 0x202E42)),
    PINE("pine", "苍松", "松风入墨满山青",
        Accent(0x13745B, 0xFFFFFF, 0xEAF8F2), Accent(0x73D6B1, 0x0C382E, 0x1D332E)),
    HEARTH("hearth", "烘炉", "一炉星火暖寒窗",
        Accent(0xB7471D, 0xFFFFFF, 0xFFF2E9), Accent(0xFF9F73, 0x481D0A, 0x3D2822)),
    OSMANTHUS("osmanthus", "金桂", "桂香浮动满庭秋",
        Accent(0x92600B, 0xFFFFFF, 0xFFF6DE), Accent(0xF2C268, 0x402B08, 0x382F21)),
    BEGONIA("begonia", "海棠", "雨过海棠红半枝",
        Accent(0xB33967, 0xFFFFFF, 0xFFF0F5), Accent(0xFF98B9, 0x4D142D, 0x3B2432));

    private val light = AppPalette(false, day.ink, day.onInk, day.soft)
    private val dark = AppPalette(true, night.ink, night.onInk, night.soft)
    private val glassLight = AppPalette(false, day.ink, day.onInk, day.soft, frosted = true)
    private val glassDark = AppPalette(true, night.ink, night.onInk, night.soft, frosted = true)
    fun palette(night: Boolean, frosted: Boolean = false) = when {
        frosted -> if (night) glassDark else glassLight
        else -> if (night) dark else light
    }

    companion object {
        fun fromId(id: String?) = entries.firstOrNull { it.id == id } ?: WISTERIA
    }
}

internal val LocalShelfTransparency = compositionLocalOf { 50 }
internal val LocalNavigationTransparency = compositionLocalOf { 50 }
internal val LocalPagePalette = compositionLocalOf<AppPalette?> { null }

// 中点保留原有日夜主题各层的相对明暗。
internal fun glassAlpha(base: Float, percent: Int): Float =
    if (percent <= 50) 1f - (1f - base) * (percent / 50f) else base * ((100 - percent) / 50f)

internal class AppPalette(
    val night: Boolean, private val ink: Int, private val onInk: Int, private val soft: Int,
    val frosted: Boolean = false, private val transparency: Int = 50, wallpaperOnly: Boolean = false
) {
    fun adjusted(percent: Int, wallpaperOnly: Boolean) =
        AppPalette(night, ink, onInk, soft, frosted, percent, wallpaperOnly)

    private val rgb = UiPalette.forNight(night)
    private fun opaque(value: Int) = Color(value or 0xFF000000.toInt())

    val accent = opaque(ink)
    val onAccent = opaque(onInk)
    private fun glass(color: Color, dayAlpha: Float, nightAlpha: Float) =
        if (frosted) color.copy(alpha = glassAlpha(if (night) nightAlpha else dayAlpha, transparency)) else color

    val accentSoft = glass(opaque(soft), 0.62f, 0.72f)
    val page = if (wallpaperOnly) opaque(rgb.page).copy(alpha = 0.18f) else glass(opaque(rgb.page), 0.34f, 0.45f)
    fun surfaceAt(percent: Int): Color = if (frosted)
        opaque(rgb.surface).copy(alpha = glassAlpha(if (night) 0.70f else 0.58f, percent))
    else opaque(rgb.surface)
    val surface = surfaceAt(transparency)
    // 关闭时固定使用实色，避免磨砂背景改变轨道和滑块的颜色。
    val switchOffTrack = Color(0xFFC6C9D2)
    val switchOffThumb = Color.White
    val overlay = if (frosted) opaque(rgb.surface).copy(alpha = if (night) 0.94f else 0.93f) else surface
    fun overlayColor(normal: Color): Color = if (frosted) overlay else normal
    val text = opaque(rgb.text)
    val muted = if (frosted) lerp(opaque(rgb.muted), text, 0.38f) else opaque(rgb.muted)
    val divider = if (frosted) opaque(rgb.divider).copy(alpha = if (night) 0.82f else 0.64f) else opaque(rgb.divider)
    val rim = if (frosted) Color.White.copy(alpha = if (night) 0.21f else 0.76f) else divider
    val reply = if (frosted) lerp(opaque(soft), accent, if (night) 0.16f else 0.12f)
        .copy(alpha = glassAlpha(if (night) 0.76f else 0.63f, transparency)) else accentSoft
    val success = opaque(rgb.success)
    val warning = opaque(rgb.warning)
    val danger = opaque(rgb.danger)
    val info = opaque(rgb.info)
}

internal val LocalFrostedGlass = compositionLocalOf { false }
internal val LocalFrostedSurfaces = compositionLocalOf { false }
internal val LocalThemeAccent = compositionLocalOf { ThemeAccent.WISTERIA }

@Composable
@ReadOnlyComposable
internal fun appPalette(night: Boolean) = LocalPagePalette.current?.takeIf { it.night == night }
    ?: LocalThemeAccent.current.palette(night, LocalFrostedSurfaces.current)

internal val appColors: AppPalette
    @Composable @ReadOnlyComposable get() = appPalette(MaterialTheme.colorScheme.background.luminance() < 0.5f)

// Dialogs, menus and floating panels keep a readable tint at any page transparency.
@Composable
@ReadOnlyComposable
internal fun overlayColor(normal: Color): Color = appColors.overlayColor(normal)
