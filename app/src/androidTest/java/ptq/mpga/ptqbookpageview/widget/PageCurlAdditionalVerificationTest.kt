package ptq.mpga.ptqbookpageview.widget

import android.graphics.Bitmap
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
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/** Verification of asynchronous AndroidView captures, cancellation and content refresh. */
@RunWith(AndroidJUnit4::class)
class PageCurlAdditionalVerificationTest {
    @get:Rule val compose = createComposeRule()
    private var page by mutableIntStateOf(10)
    private var generation by mutableIntStateOf(0)
    private val request = PTQBookPageViewRequest()
    private val commits = mutableListOf<Pair<Int, Long>>()

    @Test fun foldedBackUsesCapturedBackgroundInsteadOfFallbackColor() {
        val paper = PaperTexture(Color.Red)
        compose.setContent {
            PTQBookPageView(
                modifier = Modifier.fillMaxSize().testTag(TAG),
                config = PTQBookPageViewConfig(pageColor = Color.Red, paper = paper, inkPercent = 20),
                state = PTQBookPageViewState(128, page),
                request = request
            ) {
                contents { _, refresh ->
                    Box(Modifier.fillMaxSize()) {
                        Box(paper.capture.fillMaxSize().background(Color.Green))
                        Text("Ink on the front only".repeat(80), color = Color.Black)
                    }
                    refresh()
                }
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        pump(320)
        compose.runOnUiThread {
            assertEquals(android.graphics.Color.GREEN, requireNotNull(paper.bitmap).getPixel(5, 5))
            request.next()
        }
        pump(144)
        val frame = screenshot()
        save("folded-paper", frame)
        var redPixels = 0
        for (y in 0 until frame.height step 4) {
            for (x in 0 until frame.width step 4) {
                val pixel = frame.getPixel(x, y)
                if (android.graphics.Color.red(pixel) > android.graphics.Color.green(pixel) + 80) redPixels++
            }
        }
        assertTrue("Unexpected fallback paper pixels: $redPixels", redPixels < frame.width * frame.height / 1600)
        pump(320)
    }

    @Test fun queuedBurstCompletesAfterAndroidViewCaptureAndDoesNotReplayLater() {
        showReader()
        compose.runOnUiThread { request.next() }
        pump(64)
        compose.runOnUiThread { repeat(20) { request.next() } }
        pump(640)
        assertEquals("Current and one pending turn must both commit", 12, page)
        pump(1280)
        assertEquals("No stale backlog after the burst", 12, page)
    }

    @Test fun mostRecentReverseRequestReplacesQueuedForwardRequests() {
        showReader()
        compose.runOnUiThread { request.next() }
        pump(64)
        compose.runOnUiThread {
            repeat(20) { request.next() }
            request.previous()
        }
        pump(640)
        assertEquals("The latest queued direction must win", 10, page)
        assertEquals(listOf(11, 10), commits.map { it.first })
        pump(1280)
        assertEquals(10, page)
    }

    @Test fun sixtyRapidTouchTapsDoNotNeedTheOneSecondWatchdog() {
        showReader()
        repeat(60) {
            compose.onNodeWithTag(TAG).performTouchInput {
                click(Offset(width * 0.85f, height * 0.6f))
            }
            pump(48)
        }
        pump(640)
        assertTrue("Repeated touches must produce many completed turns", commits.size >= 10)
        val gaps = commits.zipWithNext { a, b -> b.second - a.second }
        assertTrue("A continuous burst must not wait for 1s recovery: $gaps", gaps.all { it < 800 })
        val settledPage = page
        pump(1280)
        assertEquals("A completed burst must stop turning", settledPage, page)
    }

    @Test fun actualCancelDuringEnterAnimationAllowsAnotherTurnBeforeWatchdog() {
        verifyCancellation(32)
    }

    @Test fun actualCancelWhileDraggingAllowsAnotherTurnBeforeWatchdog() {
        verifyCancellation(160)
    }

    @Test fun refreshAfterSamePageCountContentChangeDoesNotAnimateOldContent() {
        showReader()
        compose.runOnUiThread {
            generation = 1
            request.refresh()
        }
        pump(160)
        save("refresh-new-content-idle", screenshot())
        compose.runOnUiThread { request.next() }
        pump(80)
        val animation = screenshot()
        save("refresh-after-content-change-animation", animation)
        pump(320)
        assertEquals("The screenshot must come from a real committed turn", 11, page)
        var oldPixels = 0
        var newPixels = 0
        for (y in 0 until animation.height step 4) {
            for (x in 0 until animation.width step 4) {
                val pixel = animation.getPixel(x, y)
                val red = android.graphics.Color.red(pixel)
                val blue = android.graphics.Color.blue(pixel)
                val green = android.graphics.Color.green(pixel)
                if (red > blue + 80 && red > green + 80) oldPixels++
                if (blue > red + 80 && blue > green + 80) newPixels++
            }
        }
        assertTrue("After refresh animation must use new blue pages; oldRed=$oldPixels newBlue=$newPixels", oldPixels == 0 && newPixels > 100)
    }

    private fun verifyCancellation(holdMillis: Long) {
        showReader()
        compose.onNodeWithTag(TAG).performTouchInput {
            down(Offset(width * 0.85f, height * 0.72f))
            moveTo(Offset(width * 0.7f, height * 0.68f), 16)
        }
        pump(16)
        compose.onNodeWithTag(TAG).performTouchInput {
            moveTo(Offset(width * 0.25f, height * 0.6f), 16)
        }
        pump(holdMillis)
        compose.onNodeWithTag(TAG).performTouchInput { cancel() }
        pump(320)
        assertEquals("Cancellation must settle the already committed drag", 11, page)
        compose.runOnUiThread { request.next() }
        pump(320)
        assertEquals("Next turn must finish without waiting for 1s watchdog", 12, page)
    }

    private fun showReader() {
        compose.setContent {
            PTQBookPageView(
                modifier = Modifier.fillMaxSize().testTag(TAG),
                state = PTQBookPageViewState(128, page),
                request = request
            ) {
                onTurnPageRequest { current, next, success ->
                    if (success) {
                        page = current + if (next) 1 else -1
                        commits.add(page to compose.mainClock.currentTime)
                    }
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
                    Box(Modifier.fillMaxSize().background(if (generation == 0) Color.Red else Color.Blue)) {
                        Text("Page $index generation $generation\n" + "Continuous page-turn verification.\n".repeat(25))
                    }
                    refresh()
                }
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        pump(320)
    }

    /** Alternate virtual frames with actual Android View traversal and bitmap capture. */
    private fun pump(millis: Long) {
        var remaining = millis
        while (remaining > 0) {
            val step = minOf(32L, remaining)
            compose.mainClock.advanceTimeBy(step)
            compose.waitForIdle()
            remaining -= step
        }
    }

    private fun screenshot() = compose.onNodeWithTag(TAG).captureToImage().asAndroidBitmap()
    private fun save(name: String, bitmap: Bitmap) {
        val directory = InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null)!!
        File(directory, "$name.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    companion object { private const val TAG = "additional-curl-reader" }
}
