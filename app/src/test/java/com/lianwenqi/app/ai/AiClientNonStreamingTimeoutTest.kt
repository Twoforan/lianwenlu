package com.lianwenqi.app.ai

import com.lianwenqi.app.background.AiRequestGuard
import com.lianwenqi.app.data.entity.ApiType
import com.lianwenqi.app.data.entity.ChatRole
import com.lianwenqi.app.data.entity.Provider
import com.lianwenqi.app.data.style.requestStyleJson
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Local HTTP only. Small injected limits make the old failure reproducible without a three-minute unit test. */
class AiClientNonStreamingTimeoutTest {
    private val turns = listOf(ChatTurn(ChatRole.USER, "fixture"))

    @Test
    fun longStyleRequestOutlivesOrdinaryReadLimitButStillCancelsAtItsDeadline() = runBlocking {
        val client = AiClient(shortTimeoutClient())
        val longTurns = listOf(ChatTurn(ChatRole.USER, "雨".repeat(49_981)))
        DelayedReply(ApiType.CHAT_COMPLETIONS, delayBeforeHeaders = true).use { server ->
            val result = client.requestStyleJson(server.endpoint, longTurns, timeoutMs = 5_000)
            assertEquals("ok", result.content)
            server.assertSingleNonStreamingRequest()
        }
        DelayedReply(ApiType.CHAT_COMPLETIONS, delayBeforeHeaders = false, waitForDisconnect = true).use { server ->
            val result = client.requestStyleJson(server.endpoint, longTurns, timeoutMs = 1_000)
            assertTrue(result.error is AiError.Timeout)
            assertTrue(server.disconnected.await(2, TimeUnit.SECONDS))
            server.assertSingleNonStreamingRequest()
        }
    }

    @Test
    fun nonStreamingWaitsPastReadAndCallLimitsBeforeHeadersForEveryApi() = runBlocking {
        ApiType.entries.forEach { api ->
            DelayedReply(api, delayBeforeHeaders = true).use { server ->
                val observations = CopyOnWriteArrayList<List<Long>>()
                val http = shortTimeoutClient().newBuilder().addInterceptor { chain ->
                    observations += listOf(chain.connectTimeoutMillis().toLong(), chain.readTimeoutMillis().toLong(),
                        chain.writeTimeoutMillis().toLong(), chain.call().timeout().timeoutNanos())
                    chain.proceed(chain.request())
                }.build()
                val deltas = AtomicInteger()
                val client = AiClient(http, optionsProvider = { AiGenerationOptions(nonStreaming = true) })
                val result = withTimeout(5_000) { client.chat(server.endpoint, turns, onDelta = { _, _ -> deltas.incrementAndGet() }) }
                assertTrue("$api: ${result.error}", result.success)
                assertEquals("ok", result.content)
                assertEquals(0, deltas.get())
                assertEquals(listOf(listOf(1_000L, 0L, 5_000L, 0L)), observations.toList())
                assertEquals(150, http.readTimeoutMillis)
                assertEquals(250, http.callTimeoutMillis)
                server.assertSingleNonStreamingRequest()
            }
        }
    }

    @Test
    fun nonStreamingAlsoWaitsForDelayedBodyForEveryApi() = runBlocking {
        ApiType.entries.forEach { api ->
            DelayedReply(api, delayBeforeHeaders = false).use { server ->
                val client = AiClient(shortTimeoutClient(), optionsProvider = { AiGenerationOptions(nonStreaming = true) })
                val result = withTimeout(5_000) { client.chat(server.endpoint, turns) }
                assertTrue("$api: ${result.error}", result.success)
                assertEquals("ok", result.content)
                server.assertSingleNonStreamingRequest()
            }
        }
    }

    @Test
    fun stopBeforeHeadersCancelsEveryApiAndBalancesTheRequestGuard() = runBlocking {
        ApiType.entries.forEach { api ->
            DelayedReply(api, delayBeforeHeaders = true, waitForDisconnect = true).use { server ->
                val guard = CountingGuard()
                val client = AiClient(noTimeoutClient(), guard, optionsProvider = { AiGenerationOptions(nonStreaming = true) })
                val request = async(Dispatchers.Default) { client.chat(server.endpoint, turns) }
                try {
                    assertTrue(server.requestReceived.await(3, TimeUnit.SECONDS))
                    withTimeout(3_000) { request.cancelAndJoin() }
                    assertTrue(server.disconnected.await(3, TimeUnit.SECONDS))
                    assertEquals(1, guard.begun.get())
                    assertEquals(1, guard.ended.get())
                    server.assertSingleNonStreamingRequest()
                } finally {
                    server.close()
                    request.cancelAndJoin()
                }
            }
        }
    }

    @Test
    fun stopDuringBodyCancelsEveryApiAndBalancesTheRequestGuard() = runBlocking {
        ApiType.entries.forEach { api ->
            DelayedReply(api, delayBeforeHeaders = false, waitForDisconnect = true).use { server ->
                val bodyReading = CountDownLatch(1)
                val http = noTimeoutClient().newBuilder().eventListener(object : okhttp3.EventListener() {
                    override fun responseBodyStart(call: okhttp3.Call) { bodyReading.countDown() }
                }).build()
                val guard = CountingGuard()
                val client = AiClient(http, guard, optionsProvider = { AiGenerationOptions(nonStreaming = true) })
                val request = async(Dispatchers.Default) { client.chat(server.endpoint, turns) }
                try {
                    assertTrue(bodyReading.await(3, TimeUnit.SECONDS))
                    withTimeout(3_000) { request.cancelAndJoin() }
                    assertTrue(server.disconnected.await(3, TimeUnit.SECONDS))
                    assertEquals(1, guard.ended.get())
                    server.assertSingleNonStreamingRequest()
                } finally {
                    server.close()
                    request.cancelAndJoin()
                }
            }
        }
    }

    @Test
    fun testChatTimesOutDuringBodyEvenWhenNonStreamingIsEnabled() = runBlocking {
        DelayedReply(ApiType.CHAT_COMPLETIONS, delayBeforeHeaders = false, waitForDisconnect = true).use { server ->
            val bodyStarted = AtomicBoolean()
            val http = noTimeoutClient().newBuilder().eventListener(object : okhttp3.EventListener() {
                override fun responseBodyStart(call: okhttp3.Call) { bodyStarted.set(true) }
            }).build()
            val guard = CountingGuard()
            val client = AiClient(http, guard, optionsProvider = { AiGenerationOptions(nonStreaming = true) })
            val result = withTimeout(3_000) { client.testChat(server.endpoint, timeoutMs = 1_000L) }
            assertTrue(bodyStarted.get())
            assertFalse(result.success)
            assertTrue(result.error is AiError.Timeout)
            assertTrue(server.disconnected.await(1, TimeUnit.SECONDS))
            assertEquals(1, guard.begun.get())
            assertEquals(1, guard.ended.get())
            server.assertSingleNonStreamingRequest()
        }
    }

    @Test
    fun testChatFinishesAtSseDoneWithoutWaitingForEofOrRetrying() = runBlocking {
        val events = ": keep-alive\n\n" +
            "data: {\"choices\":[{\"delta\":{\"content\":\"OK\"}}]}\n\n" +
            "data: [DONE]\n\n"
        DelayedReply(ApiType.CHAT_COMPLETIONS, delayBeforeHeaders = false, sseBeforeDisconnect = events).use { server ->
            val calls = AtomicInteger()
            val http = noTimeoutClient().newBuilder().addInterceptor { chain ->
                calls.incrementAndGet()
                chain.proceed(chain.request())
            }.build()
            val client = AiClient(http, optionsProvider = { AiGenerationOptions(nonStreaming = true) })
            val result = withTimeout(4_000) { client.testChat(server.endpoint, timeoutMs = 2_000L) }
            assertTrue("Unexpected error: ${result.error}", result.success)
            assertEquals("OK", result.content)
            assertTrue(server.disconnected.await(1, TimeUnit.SECONDS))
            assertEquals(1, calls.get())
            server.assertSingleNonStreamingRequest()
        }
    }

    @Test
    fun streamingRetainsItsReadTimeoutForEveryApi() = runBlocking {
        ApiType.entries.forEach { api ->
            DelayedReply(api, delayBeforeHeaders = true).use { server ->
                val client = AiClient(shortTimeoutClient())
                val result = withTimeout(3_000) { client.chat(server.endpoint, turns, onDelta = { _, _ -> }) }
                assertFalse("$api should keep its finite timeout", result.success)
                assertTrue(result.error is AiError.Timeout)
                assertTrue(server.requestBody().getValue("stream").jsonPrimitive.booleanOrNull == true)
                assertEquals(1, server.requests.get())
            }
        }
    }

    @Test
    fun disablingNonStreamingRestoresFiniteWaitOnTheNextRequest() = runBlocking {
        val enabled = AtomicBoolean(true)
        val http = shortTimeoutClient()
        val client = AiClient(http, optionsProvider = { AiGenerationOptions(nonStreaming = enabled.get()) })
        DelayedReply(ApiType.CHAT_COMPLETIONS, delayBeforeHeaders = true).use { server ->
            assertTrue(withTimeout(5_000) { client.chat(server.endpoint, turns) }.success)
        }
        enabled.set(false)
        DelayedReply(ApiType.CHAT_COMPLETIONS, delayBeforeHeaders = true).use { server ->
            val result = withTimeout(3_000) { client.chat(server.endpoint, turns) }
            assertFalse(result.success)
            assertTrue(result.error is AiError.Timeout)
        }
        assertEquals(150, http.readTimeoutMillis)
    }

    @Test
    fun modelListingKeepsItsTimeoutEvenWhenNonStreamingIsEnabled() = runBlocking {
        DelayedReply(ApiType.CHAT_COMPLETIONS, delayBeforeHeaders = true).use { server ->
            val client = AiClient(shortTimeoutClient(), optionsProvider = { AiGenerationOptions(nonStreaming = true) })
            val result = withTimeout(3_000) { client.listModels(server.endpoint.provider.baseUrl, "fixture-key") }
            assertTrue(result.isFailure)
            assertTrue((result.exceptionOrNull() as AiException).error is AiError.Timeout)
        }
    }

    private fun shortTimeoutClient() = AiClient.defaultClient().newBuilder().proxy(Proxy.NO_PROXY)
        .connectTimeout(1, TimeUnit.SECONDS).writeTimeout(5, TimeUnit.SECONDS)
        .readTimeout(150, TimeUnit.MILLISECONDS).callTimeout(250, TimeUnit.MILLISECONDS).build()

    private fun noTimeoutClient() = shortTimeoutClient().newBuilder()
        .readTimeout(0, TimeUnit.MILLISECONDS).callTimeout(0, TimeUnit.MILLISECONDS).build()

    private class CountingGuard : AiRequestGuard {
        val begun = AtomicInteger()
        val ended = AtomicInteger()
        override suspend fun begin(): Long = begun.incrementAndGet().toLong()
        override suspend fun end(token: Long) { ended.incrementAndGet() }
    }
}

private class DelayedReply(
    api: ApiType,
    delayBeforeHeaders: Boolean,
    waitForDisconnect: Boolean = false,
    sseBeforeDisconnect: String? = null
) : AutoCloseable {
    private val awaitDisconnect = waitForDisconnect || sseBeforeDisconnect != null
    private val server = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).apply { soTimeout = 5_000 }
    private val executor = Executors.newSingleThreadExecutor()
    private val closed = CountDownLatch(1)
    @Volatile private var socket: Socket? = null
    @Volatile private var body = ""
    val requests = AtomicInteger()
    val requestReceived = CountDownLatch(1)
    val disconnected = CountDownLatch(1)
    val endpoint = ModelEndpoint(
        provider = Provider(id = 1, name = "fixture", baseUrl = "http://127.0.0.1:${server.localPort}/v1"),
        apiKey = "fixture-key", modelName = "fixture", apiType = api
    )
    private val task = executor.submit {
        try {
            server.accept().use { accepted ->
                socket = accepted
                accepted.soTimeout = 5_000
                val input = accepted.getInputStream().buffered()
                readLine(input)
                val headers = mutableMapOf<String, String>()
                while (true) {
                    val line = readLine(input)
                    if (line.isEmpty()) break
                    headers[line.substringBefore(':').lowercase()] = line.substringAfter(':').trim()
                }
                val bytes = ByteArray(headers["content-length"]?.toInt() ?: 0)
                var offset = 0
                while (offset < bytes.size) {
                    val count = input.read(bytes, offset, bytes.size - offset)
                    check(count > 0)
                    offset += count
                }
                body = bytes.toString(Charsets.UTF_8)
                requests.incrementAndGet()
                requestReceived.countDown()
                val reply = when (api) {
                    ApiType.CHAT_COMPLETIONS -> """{"choices":[{"message":{"role":"assistant","content":"ok"},"finish_reason":"stop"}]}"""
                    ApiType.RESPONSES -> """{"output_text":"ok","output":[],"status":"completed"}"""
                    ApiType.ANTHROPIC_MESSAGES -> """{"content":[{"type":"text","text":"ok"}],"stop_reason":"end_turn"}"""
                }.toByteArray(Charsets.UTF_8)
                val output = accepted.getOutputStream()
                fun startBody() {
                    val head = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${reply.size}\r\nConnection: close\r\n\r\n"
                    output.write(head.toByteArray(Charsets.US_ASCII))
                    output.write(reply, 0, 1)
                    output.flush()
                }
                if (sseBeforeDisconnect != null) {
                    // A close-delimited body without EOF forces the client to honor the SSE terminator.
                    val head = "HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nConnection: close\r\n\r\n"
                    output.write((head + sseBeforeDisconnect).toByteArray(Charsets.UTF_8))
                    output.flush()
                } else if (!delayBeforeHeaders) startBody()
                if (awaitDisconnect) {
                    check(input.read() == -1) { "Expected client disconnect" }
                    disconnected.countDown()
                } else {
                    closed.await(600, TimeUnit.MILLISECONDS)
                    if (delayBeforeHeaders) startBody()
                    output.write(reply, 1, reply.size - 1)
                    output.flush()
                }
            }
        } catch (e: java.io.IOException) {
            if (awaitDisconnect) disconnected.countDown()
        }
    }

    fun requestBody() = Json.parseToJsonElement(body).jsonObject
    fun assertSingleNonStreamingRequest() {
        assertEquals(1, requests.get())
        assertFalse(requestBody()["stream"]?.jsonPrimitive?.booleanOrNull == true)
    }

    override fun close() {
        closed.countDown()
        socket?.close()
        server.close()
        task.get(3, TimeUnit.SECONDS)
        executor.shutdownNow()
    }

    private fun readLine(input: InputStream): String {
        val out = ByteArrayOutputStream()
        while (true) {
            val value = input.read()
            check(value >= 0 && out.size() < 16_384)
            if (value == 10) return out.toString("US-ASCII").trimEnd('\r')
            out.write(value)
        }
    }
}
