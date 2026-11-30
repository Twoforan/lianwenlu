package ptq.mpga.ptqbookpageview.widget

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class PageCurlInteractionTest {
    @get:Rule val compose = createComposeRule()
    private var page by mutableIntStateOf(3)
    private var pageCount by mutableIntStateOf(8)
    private val request = PTQBookPageViewRequest()
    private val boundaryRequests = mutableListOf<Boolean>()

    @Test fun tapsDragsCancellationAndVolumeKeyRequestsRemainUsable() {
        showReader()
        compose.onNodeWithTag("curl-reader").performTouchInput { click(Offset(width * 0.85f, height * 0.6f)) }
        settle()
        assertEquals(4, page)
        compose.onNodeWithTag("curl-reader").performTouchInput { click(Offset(width * 0.15f, height * 0.6f)) }
        settle()
        assertEquals(3, page)
        compose.runOnUiThread { request.next() }
        settle()
        assertEquals(4, page)
        compose.runOnUiThread { request.previous() }
        settle()
        assertEquals(3, page)
        compose.onNodeWithTag("curl-reader").performTouchInput {
            swipe(Offset(width * 0.85f, height * 0.72f), Offset(width * 0.2f, height * 0.58f), 400)
        }
        settle()
        assertEquals(4, page)
        compose.onNodeWithTag("curl-reader").performTouchInput {
            swipe(Offset(width * 0.85f, height * 0.72f), Offset(width * 0.75f, height * 0.68f), 300)
        }
        settle()
        assertEquals("Short drags must return to the same page", 4, page)
        compose.onNodeWithTag("curl-reader").performTouchInput {
            swipe(Offset(width * 0.15f, height * 0.72f), Offset(width * 0.8f, height * 0.58f), 400)
        }
        settle()
        assertEquals(3, page)
    }

    @Test fun animationDrawsDifferentIntermediateFramesBeforeCommittingThePage() {
        showReader()
        compose.mainClock.autoAdvance = false
        try {
            compose.runOnUiThread { request.next() }
            compose.mainClock.advanceTimeBy(48)
            val first = compose.onNodeWithTag("curl-reader").captureToImage().asAndroidBitmap()
            assertEquals(3, page)
            compose.mainClock.advanceTimeBy(64)
            val second = compose.onNodeWithTag("curl-reader").captureToImage().asAndroidBitmap()
            assertEquals(3, page)
            var changedPixels = 0
            for (y in 0 until first.height step 4) {
                for (x in 0 until first.width step 4) {
                    if (first.getPixel(x, y) != second.getPixel(x, y)) changedPixels++
                }
            }
            org.junit.Assert.assertTrue("Animation must redraw while still on the source page", changedPixels > 100)
            val directory = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null)!!
            for ((name, image) in listOf("curl-frame-48.png" to first, "curl-frame-112.png" to second)) {
                java.io.File(directory, name).outputStream().use { output ->
                    image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output)
                }
            }
        } finally {
            compose.mainClock.autoAdvance = true
        }
        settle()
        assertEquals(4, page)
    }

    @Test fun firstLastAndRepaginatedSinglePageRemainResponsive() {
        showReader()
        compose.runOnUiThread { page = 0 }
        settle()
        compose.runOnUiThread { request.previous() }
        settle()
        assertEquals(listOf(false), boundaryRequests)
        compose.runOnUiThread { request.next() }
        settle()
        assertEquals(1, page)
        compose.runOnUiThread { page = pageCount - 1 }
        settle()
        compose.runOnUiThread { request.next() }
        settle()
        assertEquals(listOf(false, true), boundaryRequests)
        compose.runOnUiThread {
            pageCount = 1
            page = 0
        }
        settle()
        compose.runOnUiThread { request.next() }
        settle()
        assertEquals(0, page)
        assertEquals(listOf(false, true, true), boundaryRequests)
    }

    @Test fun rapidRequestsKeepOnlyOnePendingTurnInsteadOfDroppingItOrBuildingABacklog() {
        showReader()
        compose.mainClock.autoAdvance = false
        try {
            compose.runOnUiThread { request.next() }
            compose.mainClock.advanceTimeBy(64)
            compose.runOnUiThread { repeat(20) { request.next() } }
            compose.mainClock.advanceTimeBy(600)
            compose.waitForIdle()
            assertEquals("Finish the current turn and exactly one queued turn", 5, page)
            compose.mainClock.advanceTimeBy(1200)
            compose.waitForIdle()
            assertEquals("No stale input may keep flipping pages later", 5, page)
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test fun rapidFullReaderTurnsStayResponsiveAcrossTheFirstAndLastPage() {
        showReader()
        compose.runOnUiThread { page = 0 }
        settle()
        compose.mainClock.autoAdvance = false
        try {
            repeat(7) { index ->
                compose.runOnUiThread { request.next() }
                compose.mainClock.advanceTimeBy(288)
                compose.waitForIdle()
                assertEquals("Forward turn ${index + 1} must finish promptly", index + 1, page)
            }
            repeat(7) { index ->
                compose.runOnUiThread { request.previous() }
                compose.mainClock.advanceTimeBy(288)
                compose.waitForIdle()
                assertEquals("Reverse turn ${index + 1} must finish promptly", 6 - index, page)
            }
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test fun nextTurnStartedOnTheCompletionFrameDoesNotWaitForTheWatchdog() {
        val controller = PTQBookPageBitmapController(20)
        var completed = 0
        fun preparePage(index: Int) {
            controller.forceNeedBitmapAt(index)
            while (!controller.isRenderOk()) {
                controller.renderThenSave(120, 240) { it.drawColor(android.graphics.Color.WHITE) }
            }
        }
        preparePage(3)
        val callbacks = PTQBookPageViewScopeImpl().apply {
            contents { _, _ -> Box(Modifier.fillMaxSize().background(Color.White)) }
        }
        try {
            compose.setContent {
                androidx.compose.runtime.CompositionLocalProvider(
                    LocalPTQBookPageViewConfig provides PTQBookPageViewConfig()
                ) {
                    PTQBookPageViewInner(
                        bounds = androidx.compose.ui.geometry.Rect(0f, 0f, 900f, 1600f),
                        controller = controller,
                        callbacks = callbacks,
                        onNext = {
                            completed++
                            preparePage(controller.currentPage + 1)
                            if (completed < 6) callbacks.requestTurn?.invoke(true)
                        }
                    )
                }
            }
            compose.waitForIdle()
            compose.mainClock.autoAdvance = false
            compose.runOnUiThread { callbacks.requestTurn?.invoke(true) }
            compose.mainClock.advanceTimeBy(6 * 240L)
            compose.waitForIdle()
            assertEquals("Every adjacent animation must finish without a one-second recovery pause", 6, completed)
        } finally {
            compose.mainClock.autoAdvance = true
            compose.runOnUiThread { controller.destroy() }
        }
    }

    private fun showReader() {
        compose.setContent {
            PTQBookPageView(
                modifier = Modifier.fillMaxSize().testTag("curl-reader"),
                state = PTQBookPageViewState(pageCount, page),
                request = request
            ) {
                onTurnPageRequest { current, next, success ->
                    if (success) page = current + if (next) 1 else -1
                    else boundaryRequests.add(next)
                }
                dragBehavior { rightDown, initial, last, rightToLeft ->
                    val commit = abs(last.x - initial.x) / rightDown.x.coerceAtLeast(1f) > 0.25f
                    when {
                        commit && rightToLeft -> true to true
                        commit -> false to false
                        rightToLeft -> false to null
                        else -> true to null
                    }
                }
                contents { index, refresh ->
                    Box(Modifier.fillMaxSize().background(Color.White)) {
                        Text("Page $index\n" + "Reader performance regression text.\n".repeat(25))
                    }
                    refresh()
                }
            }
        }
        settle()
    }

    private fun settle() {
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
    }
}
