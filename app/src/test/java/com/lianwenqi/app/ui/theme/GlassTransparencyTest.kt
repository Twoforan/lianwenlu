package com.lianwenqi.app.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassTransparencyTest {
    @Test
    fun transparencyPreservesOriginalMidpointAndFadesMonotonically() {
        for (base in listOf(0.34f, 0.58f, 0.70f, 1f)) {
            assertEquals(1f, glassAlpha(base, 0), 0.0001f)
            assertEquals(base, glassAlpha(base, 50), 0.0001f)
            assertEquals(0f, glassAlpha(base, 100), 0.0001f)
            for (percent in 1..100) {
                assertTrue(glassAlpha(base, percent) <= glassAlpha(base, percent - 1))
            }
        }
    }

    @Test
    fun shelfDoesNotInheritNavigationTransparency() {
        for (night in listOf(false, true)) {
            val original = ThemeAccent.WISTERIA.palette(night, true)
            for (navigation in listOf(0, 100)) {
                val adjusted = original.adjusted(navigation, false)
                assertEquals(original.surface, adjusted.surfaceAt(50))
                assertEquals(original.text, adjusted.text)
                assertEquals(1f - navigation / 100f, adjusted.surface.alpha, 0.001f)
            }
            val solid = ThemeAccent.WISTERIA.palette(night)
            assertEquals(solid.surface, solid.surfaceAt(100))
        }
    }

    @Test
    fun overlaysKeepTheirTintWhilePageSurfacesFade() {
        for (night in listOf(false, true)) {
            val glass = ThemeAccent.WISTERIA.palette(night, true)
            for (percent in listOf(0, 50, 100)) {
                val page = glass.adjusted(percent, false)
                assertEquals(glass.overlay, page.overlayColor(page.page))
                assertEquals(glass.overlay, page.overlayColor(page.surface))
                assertTrue(page.overlay.alpha > 0.9f)
            }
            val solid = ThemeAccent.WISTERIA.palette(night)
            assertEquals(solid.page, solid.overlayColor(solid.page))
        }
    }
}
