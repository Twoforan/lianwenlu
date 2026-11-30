package ptq.mpga.ptqbookpageview.widget

import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.view.FrameMetrics
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Uses the Android frame clock, without Compose's virtual test clock. */
@RunWith(AndroidJUnit4::class)
class PageCurlRealtimeVerificationTest {
    @Test fun continuousRequestsInBothDirectionsHaveNoOneSecondRecoveryPause() {
        val handler = Handler(Looper.getMainLooper())
        val warmed = CountDownLatch(1)
        val finished = CountDownLatch(1)
        val probed = CountDownLatch(1)
        var probeAt = 0L
        var probeLatency = -1L
        val inputTimes = Collections.synchronizedList(mutableListOf<Long>())
        val commits = Collections.synchronizedList(mutableListOf<JSONObject>())
        val frames = Collections.synchronizedList(mutableListOf<Long>())
        val frameThread = HandlerThread("page-turn-verification-frames").apply { start() }
        val listener = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
            frames.add(metrics.getMetric(FrameMetrics.TOTAL_DURATION))
        }
        var page by mutableIntStateOf(40)
        val request = PTQBookPageViewRequest()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var phase = "warmup"
        val started = SystemClock.uptimeMillis()
        try {
            ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.window.addOnFrameMetricsAvailableListener(listener, Handler(frameThread.looper))
                    activity.setContent {
                        PTQBookPageView(
                            modifier = Modifier.fillMaxSize(),
                            state = PTQBookPageViewState(128, page),
                            request = request
                        ) {
                            onTurnPageRequest { current, next, success ->
                                if (success) {
                                    page = current + if (next) 1 else -1
                                    commits.add(JSONObject().put("atMs", SystemClock.uptimeMillis() - started)
                                        .put("page", page).put("next", next).put("phase", phase))
                                    warmed.countDown()
                                    if (phase == "probe") {
                                        probeLatency = SystemClock.uptimeMillis() - probeAt
                                        probed.countDown()
                                    }
                                }
                            }
                            contents { index, refresh ->
                                Box(Modifier.fillMaxSize().background(Color(0xFFF7F1E5))) {
                                    Text("Page $index\n" + "The reader must remain responsive during rapid consecutive page turns.\n".repeat(25))
                                }
                                refresh()
                            }
                        }
                    }
                    handler.postDelayed({ request.next() }, 700)
                }
                assertTrue("Reader warmup must finish", warmed.await(8, TimeUnit.SECONDS))
                scenario.onActivity {
                    frames.clear()
                    for (index in 0 until 100) {
                        handler.postDelayed({
                            inputTimes.add(SystemClock.uptimeMillis() - started)
                            phase = if (index < 50) "forward" else "reverse"
                            if (index < 50) request.next() else request.previous()
                        }, 300L + index * 100L)
                    }
                    handler.postDelayed({ finished.countDown() }, 11000)
                }
                assertTrue("The realtime burst must finish", finished.await(16, TimeUnit.SECONDS))
                scenario.onActivity {
                    phase = "probe"
                    probeAt = SystemClock.uptimeMillis()
                    request.next()
                }
                assertTrue("A fresh turn after the burst must finish in 800ms", probed.await(800, TimeUnit.MILLISECONDS))
                scenario.onActivity { activity ->
                    activity.window.removeOnFrameMetricsAvailableListener(listener)
                }
            }
            val allCommits = synchronized(commits) { commits.toList() }
            val measured = allCommits.filter { it.getString("phase") == "forward" || it.getString("phase") == "reverse" }
            val gaps = measured.zipWithNext { a, b -> b.getLong("atMs") - a.getLong("atMs") }
            val durations = synchronized(frames) { frames.map { it / 1_000_000.0 }.sorted() }
            fun percentile(fraction: Double): Double = if (durations.isEmpty()) 0.0 else durations[((durations.size - 1) * fraction).toInt()]
            val result = JSONObject()
                .put("device", android.os.Build.MODEL)
                .put("sdk", android.os.Build.VERSION.SDK_INT)
                .put("requestCount", 100)
                .put("requestIntervalMs", 100)
                .put("actualInputTimesMs", JSONArray(inputTimes))
                .put("afterBurstProbeLatencyMs", probeLatency)
                .put("forwardCommits", measured.count { it.getBoolean("next") })
                .put("reverseCommits", measured.count { !it.getBoolean("next") })
                .put("maxCommitGapMs", gaps.maxOrNull() ?: 0)
                .put("commitGapMs", JSONArray(gaps))
                .put("frameCount", durations.size)
                .put("frameP50Ms", percentile(0.5))
                .put("frameP95Ms", percentile(0.95))
                .put("frameMaxMs", durations.maxOrNull() ?: 0)
                .put("framesOver700Ms", durations.count { it > 700 })
                .put("commits", JSONArray(allCommits))
            File(context.getExternalFilesDir(null), "page-turn-realtime-verification.json").writeText(result.toString(2))
            assertTrue("Window frame timings must be collected", durations.isNotEmpty())
            assertTrue("Both directions must complete many turns: $result", measured.count { it.getBoolean("next") } >= 10 && measured.count { !it.getBoolean("next") } >= 10)
            assertTrue("Consecutive turns must not wait for the one-second watchdog: $gaps", gaps.all { it < 1000 })
        } finally {
            handler.removeCallbacksAndMessages(null)
            frameThread.quitSafely()
        }
    }
}
