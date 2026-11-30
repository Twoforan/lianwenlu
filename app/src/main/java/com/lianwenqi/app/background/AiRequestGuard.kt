package com.lianwenqi.app.background

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** One token covers an entire public chat call, including streaming and fallback attempts. */
interface AiRequestGuard {
    suspend fun begin(): Long
    suspend fun end(token: Long)

    object Noop : AiRequestGuard {
        override suspend fun begin(): Long = 0L
        override suspend fun end(token: Long) = Unit
    }
}

/** Assign the token before cancellation can be delivered, and always balance it. */
suspend fun <T> AiRequestGuard.withRequest(block: suspend () -> T): T {
    var token: Long? = null
    try {
        withContext(NonCancellable) { token = begin() }
        currentCoroutineContext().ensureActive()
        return block()
    } finally {
        withContext(NonCancellable) { token?.let { end(it) } }
    }
}

/** Tokens make repeated/stale completion harmless; no decrement can underflow the count. */
internal class ActiveAiRequests {
    private var sequence = 0L
    private val tokens = mutableSetOf<Long>()

    @Synchronized
    fun begin(): Long = (++sequence).also { tokens.add(it) }

    @Synchronized
    fun end(token: Long): Boolean = tokens.remove(token)

    val count: Int
        @Synchronized get() = tokens.size
}
