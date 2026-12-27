package com.lianwenqi.app.ui

import androidx.compose.ui.text.AnnotatedString
import com.lianwenqi.app.data.LayoutMode
import com.lianwenqi.app.ui.screens.ReaderPage
import com.lianwenqi.app.ui.screens.asSpreads
import org.junit.Assert.*
import org.junit.Test

class WindowLayoutTest {
    @Test fun automaticModeUsesWindowBreakpoints() {
        fun auto(width: Int) = WindowLayout(LayoutMode.AUTO, width)
        assertFalse(auto(599).rail)
        assertTrue(auto(600).rail)
        assertFalse(auto(839).twoPanes)
        assertTrue(auto(840).twoPanes)
        assertFalse(auto(1199).threePanes)
        assertTrue(auto(1200).threePanes)
        assertFalse(WindowLayout(LayoutMode.PHONE, 1600).rail)
        assertTrue(WindowLayout(LayoutMode.TABLET, 780).twoPanes)
        assertFalse(WindowLayout(LayoutMode.TABLET, 390).rail)
    }

    @Test fun resizingAndDraggingNeverSqueezeOrOverlapTheEditor() {
        for (mode in LayoutMode.entries) for (w in 320..1800) {
            val layout = WindowLayout(mode, w)
            for (request in listOf(-20, 240, 450, 2000)) {
                val both = layout.editorWidths(true, true, request, request)
                assertEquals(layout.threePanes, both.catalog > 0)
                assertEquals(layout.twoPanes, both.assistant > 0)
                assertTrue(w - both.catalog - both.assistant >= minOf(w, 400))
                assertEquals(layout.twoPanes, layout.editorWidths(true, false, request, 0).catalog > 0)
                assertEquals(EditorWidths(0, 0), layout.editorWidths(false, false, request, request))
            }
        }
    }

    @Test fun spreadsKeepBothOffsetsAndNeverDuplicateTheLastPage() {
        val pages = listOf(ReaderPage(0, AnnotatedString("海风")), ReaderPage(2, AnnotatedString("吹过灯塔")),
            ReaderPage(6, AnnotatedString("。")))
        assertSame(pages, pages.asSpreads(false))
        val spreads = pages.asSpreads(true)
        assertEquals(2, spreads.size)
        assertEquals("吹过灯塔", spreads.first().right?.text)
        assertEquals(spreads.last().startChar, spreads.first().endChar)
        assertEquals(7, spreads.last().endChar)
        assertNull(spreads.last().right)
    }
}
