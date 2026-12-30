package com.lianwenqi.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.lianwenqi.theme.UiPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppPaletteTest {
    @Test
    fun offSwitchColorsStayOpaqueAcrossThemesAndGlassSettings() {
        for (theme in ThemeAccent.entries) for (night in listOf(false, true)) {
            val glass = theme.palette(night, frosted = true)
            for (palette in listOf(theme.palette(night), glass.adjusted(72, false), glass.adjusted(100, false))) {
                assertEquals(Color(0xFFC6C9D2), palette.switchOffTrack)
                assertEquals(Color.White, palette.switchOffThumb)
            }
        }
    }

    @Test
    fun savedIdsAreStableAndMissingOrUnknownIdsKeepTheOriginalPalette() {
        assertEquals(ThemeAccent.WISTERIA, ThemeAccent.fromId(null))
        assertEquals(ThemeAccent.WISTERIA, ThemeAccent.fromId("unknown"))
        assertEquals(ThemeAccent.PINE, ThemeAccent.fromId("pine"))
        ThemeAccent.entries.forEach { assertEquals(it, ThemeAccent.fromId(it.id)) }
    }

    @Test
    fun allVariantsOnlyChangeTheThreeAccentRolesAndStayReadable() {
        for (night in listOf(false, true)) {
            val original = ThemeAccent.WISTERIA.palette(night)
            for (theme in ThemeAccent.entries) {
                val palette = theme.palette(night)
                val material = themeColors(night, theme)
                with(palette) {
                    assertEquals(accent, material.primary)
                    assertEquals(onAccent, material.onPrimary)
                    assertEquals(accentSoft, material.primaryContainer)
                    assertEquals(theme.palette(!night).accent, material.inversePrimary)
                    checkContrast(onAccent, accent)
                    checkContrast(accent, accentSoft)
                    checkContrast(accent, page)
                    checkContrast(accent, surface)
                }
                fun AppPalette.fixed() = listOf(page, surface, text, muted, divider, success, warning, danger, info)
                assertEquals(original.fixed(), palette.fixed())
            }
        }
    }

    @Test
    fun bothModesUseSharedRgbAndReadableText() {
        for (night in listOf(false, true)) {
            val rgb = UiPalette.forNight(night)
            val colors = ThemeAccent.WISTERIA.palette(night)
            val expected = with(rgb) {
                listOf(accent, onAccent, accentSoft, page, surface, text, muted, divider, success, warning, danger, info)
            }
            val actual = with(colors) {
                listOf(accent, onAccent, accentSoft, page, surface, text, muted, divider, success, warning, danger, info)
            }
            assertEquals(expected.map { it or 0xFF000000.toInt() }, actual.map { it.toArgb() })
            with(colors) {
                checkContrast(onAccent, accent)
                checkContrast(accent, accentSoft)
                for (background in listOf(surface, page)) {
                    for (foreground in listOf(text, muted, accent, success, warning, danger, info)) {
                        checkContrast(foreground, background)
                    }
                }
            }
        }
    }

    private fun checkContrast(foreground: Color, background: Color) {
        val a = foreground.luminance()
        val b = background.luminance()
        val ratio = (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)
        assertTrue("$foreground on $background has contrast $ratio", ratio >= 4.5f)
    }
}
