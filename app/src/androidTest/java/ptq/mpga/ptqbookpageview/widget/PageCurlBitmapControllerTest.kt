package ptq.mpga.ptqbookpageview.widget

import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PageCurlBitmapControllerTest {
    @Test fun interiorTurnsReuseTheSameThreeAllocationsInBothDirections() {
        val controller = PTQBookPageBitmapController(12)
        try {
            controller.forceNeedBitmapAt(3)
            assertEquals(listOf(2, 3, 4), capture(controller))
            val original = (0..2).map(controller::getBitmapCurrent)
            for (page in listOf(4, 5, 6, 5, 4, 3, 2)) {
                val previous = controller.currentPage
                controller.forceNeedBitmapAt(page)
                assertEquals(listOf(if (page > previous) page + 1 else page - 1), capture(controller))
                for (slot in 0..2) {
                    val bitmap = controller.getBitmapCurrent(slot)
                    assertTrue("A turn must rotate existing allocations", original.any { it === bitmap })
                    assertEquals(color(page + slot - 1), bitmap.getPixel(0, 0))
                }
                assertEquals(3, (0..2).map(controller::getBitmapCurrent).distinct().size)
            }
            controller.forceNeedBitmapAt(controller.currentPage)
            assertTrue(capture(controller).isEmpty())
        } finally {
            controller.destroy()
        }
    }

    @Test fun boundariesAndChangingPageCountKeepTheCorrectVisibleContent() {
        val controller = PTQBookPageBitmapController(5)
        try {
            for (page in listOf(0, 1, 2, 3, 4, 3, 2, 1, 0)) {
                controller.forceNeedBitmapAt(page)
                capture(controller)
                assertEquals(color(page), controller.getBitmapCurrent(1).getPixel(0, 0))
                if (page > 0) assertEquals(color(page - 1), controller.getBitmapCurrent(0).getPixel(0, 0))
                if (page < 4) assertEquals(color(page + 1), controller.getBitmapCurrent(2).getPixel(0, 0))
            }
            controller.totalPage = 1
            controller.forceNeedBitmapAt(4)
            assertEquals(listOf(0), capture(controller))
            assertEquals(0, controller.currentPage)
            assertEquals(color(0), controller.getBitmapCurrent(1).getPixel(0, 0))
            controller.totalPage = 7
            controller.forceNeedBitmapAt(6)
            assertEquals(listOf(5, 6), capture(controller))
            assertEquals(color(6), controller.getBitmapCurrent(1).getPixel(0, 0))
        } finally {
            controller.destroy()
        }
    }

    @Test fun reusedSpareDoesNotRetainPixelsOutsidePartialPageContent() {
        val controller = PTQBookPageBitmapController(8)
        try {
            controller.forceNeedBitmapAt(3)
            capture(controller)
            controller.forceNeedBitmapAt(4)
            assertEquals(5, controller.getNeedPage())
            controller.renderThenSave(120, 240) { canvas ->
                canvas.drawRect(0f, 0f, 10f, 10f, android.graphics.Paint().apply { color = Color.RED })
            }
            assertEquals(Color.RED, controller.getBitmapCurrent(2).getPixel(0, 0))
            assertEquals(Color.BLACK, controller.getBitmapCurrent(2).getPixel(100, 200))
        } finally {
            controller.destroy()
        }
    }

    @Test fun firstAndLastPageTransitionsOnlyCaptureMissingPages() {
        val controller = PTQBookPageBitmapController(5)
        try {
            controller.forceNeedBitmapAt(0)
            assertEquals(listOf(0, 1), capture(controller))
            controller.forceNeedBitmapAt(1)
            assertEquals("Leaving the first page should only capture the new neighbour", listOf(2), capture(controller))
            controller.forceNeedBitmapAt(0)
            assertTrue(capture(controller).isEmpty())
            controller.forceNeedBitmapAt(1)
            assertTrue(capture(controller).isEmpty())
            controller.forceNeedBitmapAt(2)
            assertEquals(listOf(3), capture(controller))
            controller.forceNeedBitmapAt(3)
            assertEquals(listOf(4), capture(controller))
            controller.forceNeedBitmapAt(4)
            assertTrue(capture(controller).isEmpty())
            controller.forceNeedBitmapAt(3)
            assertTrue(capture(controller).isEmpty())
        } finally {
            controller.destroy()
        }
    }

    @Test fun idleRefreshesDoNotRecaptureOrReplaceBitmaps() {
        val controller = PTQBookPageBitmapController(5)
        try {
            controller.forceNeedBitmapAt(2)
            capture(controller)
            val visible = controller.getBitmapCurrent(1)
            repeat(20) {
                controller.refresh()
                assertEquals(2, controller.getNeedPage())
                assertTrue(capture(controller).isEmpty())
                assertSame(visible, controller.getBitmapCurrent(1))
            }
        } finally {
            controller.destroy()
        }
    }

    private fun capture(controller: PTQBookPageBitmapController): List<Int> = buildList {
        while (!controller.isRenderOk()) {
            assertTrue("Capture queue must finish", size < 4)
            val page = controller.getNeedPage()
            controller.renderThenSave(120, 240) { it.drawColor(color(page)) }
            add(page)
        }
    }

    private fun color(page: Int): Int = intArrayOf(Color.RED, Color.GREEN, Color.BLUE, Color.CYAN, Color.MAGENTA, Color.YELLOW)[page % 6]
}
