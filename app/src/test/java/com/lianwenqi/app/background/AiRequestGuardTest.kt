package com.lianwenqi.app.background

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class AiRequestGuardTest {
    @Test
    fun duplicateAndOutOfOrderEndsCannotReleaseOtherRequests() {
        val requests = ActiveAiRequests()
        val first = requests.begin()
        val second = requests.begin()
        assertEquals(2, requests.count)
        assertTrue(requests.end(second))
        assertFalse(requests.end(second))
        assertFalse(requests.end(Long.MIN_VALUE))
        assertEquals(1, requests.count)
        assertTrue(requests.end(first))
        assertEquals(0, requests.count)
    }

    @Test
    fun normalFailureAndCancellationAlwaysBalanceTokens() = runTest {
        val guard = RecordingGuard()
        assertEquals("ok", guard.withRequest { "ok" })
        try {
            guard.withRequest { error("provider failure") }
        } catch (_: IllegalStateException) {
            // Expected; cleanup must preserve the original failure.
        }
        val entered = CompletableDeferred<Unit>()
        val request = launch {
            guard.withRequest {
                entered.complete(Unit)
                awaitCancellation()
            }
        }
        entered.await()
        request.cancelAndJoin()
        assertEquals(3, guard.begun)
        assertEquals(3, guard.ended)
        assertEquals(0, guard.requests.count)
    }

    @Test
    fun cancellationWhileBeginSuspendsDoesNotLoseTheToken() = runTest {
        val guard = RecordingGuard(beginDelay = 1_000)
        var blockRan = false
        val request = launch {
            guard.withRequest { blockRan = true }
        }
        runCurrent()
        request.cancel()
        advanceTimeBy(1_000)
        runCurrent()
        request.join()
        assertFalse(blockRan)
        assertEquals(1, guard.ended)
        assertEquals(0, guard.requests.count)
    }

    @Test
    fun oneRequestFinishingDoesNotEndAnotherConcurrentRequest() = runTest {
        val guard = RecordingGuard()
        val finish = CompletableDeferred<Unit>()
        val longRequest = async { guard.withRequest { finish.await() } }
        runCurrent()
        guard.withRequest { Unit }
        assertEquals(1, guard.requests.count)
        finish.complete(Unit)
        longRequest.await()
        assertEquals(0, guard.requests.count)
    }

    private class RecordingGuard(private val beginDelay: Long = 0) : AiRequestGuard {
        val requests = ActiveAiRequests()
        var begun = 0
        var ended = 0

        override suspend fun begin(): Long {
            val token = requests.begin()
            begun++
            delay(beginDelay)
            return token
        }

        override suspend fun end(token: Long) {
            delay(1) // Cleanup must also finish in a cancelled caller's coroutine.
            if (requests.end(token)) ended++
        }
    }
}
