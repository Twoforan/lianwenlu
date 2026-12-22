package com.lianwenqi.app.util

import org.junit.Assert.assertEquals
import org.junit.Test

class ReaderTapGridTest {
    @Test fun defaultNineCellsAndEdges() {
        val grid = ReaderTapGrid.Default
        val samples = listOf(32f, 33f, 66f)
        val actions = samples.flatMap { y -> samples.map { x -> grid.actionAt(x, y, 100, 100) } }
        assertEquals("221201211", actions.map { it.code }.joinToString(""))
        assertEquals(TapAction.NEXT, grid.actionAt(100f, 100f, 100, 100))
        assertEquals(TapAction.NONE, grid.actionAt(-1f, 10f, 100, 100))
        assertEquals(TapAction.NONE, grid.actionAt(0f, 10f, 0, 100))
    }

    @Test fun menuCanMoveButCannotDisappear() {
        val original = ReaderTapGrid.Default
        assertEquals(original, original.assign(4, TapAction.NONE))
        val edited = original.assign(0, TapAction.MENU).assign(4, TapAction.NONE)
        assertEquals(TapAction.NONE, edited[4])
        assertEquals(TapAction.MENU, edited[0])
        assertEquals(edited, ReaderTapGrid.restore(edited.encoded))
        listOf(null, "221", "111111111", "00000000?").forEach {
            assertEquals(original, ReaderTapGrid.restore(it))
        }
    }
}
