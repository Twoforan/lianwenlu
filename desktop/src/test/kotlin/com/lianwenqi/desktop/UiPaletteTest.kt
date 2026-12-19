package com.lianwenqi.desktop

import com.lianwenqi.theme.UiPalette
import java.awt.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class UiPaletteTest {
    @Test
    fun shelfChapterAndAssistantUseSharedColorsInBothModes() {
        for (night in listOf(false, true)) {
            val shared = UiPalette.forNight(night)
            val shelf = ShelfPalette(night)
            val studio = shelf.studio
            fun check(rgb: Int, vararg colors: Color) {
                colors.forEach { assertEquals(Color(rgb), it) }
            }
            check(shared.accent, shelf.accent, shelf.link, studio.accent, studio.hot)
            check(shared.onAccent, shelf.onAccent, studio.onAccent)
            check(shared.accentSoft, shelf.soft, shelf.hover, studio.soft, studio.pale, studio.chip, studio.hover)
            check(shared.page, shelf.page, studio.rail, studio.field, studio.note)
            check(shared.surface, shelf.card, studio.paper, studio.side)
            check(shared.text, shelf.ink, studio.text, studio.ink)
            check(shared.muted, shelf.muted, studio.dim, studio.light)
            check(shared.divider, shelf.edge, shelf.line, studio.line, studio.edge)
            check(shared.success, shelf.success, studio.good)
            check(shared.warning, shelf.warning)
            check(shared.danger, shelf.danger)
            check(shared.info, shelf.info)
        }
    }
}
