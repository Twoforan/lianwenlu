package com.lianwenqi.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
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
    fun palette(night: Boolean) = if (night) dark else light

    companion object {
        fun fromId(id: String?) = entries.firstOrNull { it.id == id } ?: WISTERIA
    }
}

internal class AppPalette(val night: Boolean, ink: Int, onInk: Int, soft: Int) {
    private val rgb = UiPalette.forNight(night)
    private fun opaque(value: Int) = Color(value or 0xFF000000.toInt())

    val accent = opaque(ink)
    val onAccent = opaque(onInk)
    val accentSoft = opaque(soft)
    val page = opaque(rgb.page)
    val surface = opaque(rgb.surface)
    val text = opaque(rgb.text)
    val muted = opaque(rgb.muted)
    val divider = opaque(rgb.divider)
    val success = opaque(rgb.success)
    val warning = opaque(rgb.warning)
    val danger = opaque(rgb.danger)
    val info = opaque(rgb.info)
}

internal val LocalThemeAccent = compositionLocalOf { ThemeAccent.WISTERIA }

@Composable
@ReadOnlyComposable
internal fun appPalette(night: Boolean) = LocalThemeAccent.current.palette(night)

internal val appColors: AppPalette
    @Composable @ReadOnlyComposable get() = appPalette(MaterialTheme.colorScheme.background.luminance() < 0.5f)
