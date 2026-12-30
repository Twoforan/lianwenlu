package com.lianwenqi.app.ai

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.LianWenQiApplication
import com.lianwenqi.app.data.entity.ApiType
import com.lianwenqi.app.data.entity.ChatRole
import com.lianwenqi.app.data.entity.Provider
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Callable
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Dedicated application only. Real 200-second loopback response delays; no provider or book data. */
@RunWith(AndroidJUnit4::class)
class NonStreamingLongWaitTest {
    @Test
    fun productionClientWaitsBeyond180SecondsForEveryProtocol() = runBlocking {
        withNonStreamingClient { client ->
            val started = System.nanoTime()
            val deltas = AtomicInteger()
            val results = coroutineScope {
                ApiType.entries.map { api ->
                    async(Dispatchers.Default) {
                        WaitFixture(api, holdBody = api == ApiType.RESPONSES, waitMs = 200_000).use { server ->
                            val result = withTimeout(230_000) {
                                client.chat(server.endpoint, turns, onDelta = { _, _ -> deltas.incrementAndGet() })
                            }
                            assertTrue("$api: ${result.error?.userMessage}", result.success)
                            assertEquals("fixture-ok", result.content)
                            server.verify()
                            result.content
                        }
                    }
                }.awaitAll()
            }
            val elapsedMs = (System.nanoTime() - started) / 1_000_000
            assertTrue("Expected an actual wait beyond 180 seconds: $elapsedMs", elapsedMs >= 200_000)
            assertEquals(3, results.size)
            assertEquals(0, deltas.get())
            println("NON_STREAMING_LONG_WAIT elapsedMs=$elapsedMs protocols=${results.size} requests=3")
        }
    }

    @Test
    fun stoppingBeforeHeadersAndDuringBodyDisconnectsEveryProtocol() = runBlocking {
        withNonStreamingClient { client ->
            for (api in ApiType.entries) for (holdBody in listOf(false, true)) {
                WaitFixture(api, holdBody, waitMs = null).use { server ->
                    val request = async(Dispatchers.Default) { client.chat(server.endpoint, turns) }
                    try {
                        assertTrue(server.ready.await(5, TimeUnit.SECONDS))
                        val stopStarted = System.nanoTime()
                        withTimeout(3_000) { request.cancelAndJoin() }
                        assertTrue(server.disconnected.await(3, TimeUnit.SECONDS))
                        assertTrue((System.nanoTime() - stopStarted) / 1_000_000 < 3_000)
                        server.verify()
                    } finally {
                        server.close()
                        request.cancelAndJoin()
                    }
                }
            }
        }
    }

    private suspend fun withNonStreamingClient(block: suspend (AiClient) -> Unit) {
        val app = ApplicationProvider.getApplicationContext<LianWenQiApplication>()
        check(app.packageName == "com.lianwenqi.app.nonstreamwaittest") { "Use the dedicated test application" }
        val prefs = app.container.prefs
        val previousMode = prefs.generationNonStreaming.first()
        val previousContinuation = prefs.generationAntiTruncation.first()
        try {
            prefs.setGenerationNonStreaming(true)
            prefs.setGenerationAntiTruncation(false)
            block(app.container.aiClient)
        } finally {
            prefs.setGenerationNonStreaming(previousMode)
            prefs.setGenerationAntiTruncation(previousContinuation)
        }
    }

    private val turns = listOf(ChatTurn(ChatRole.USER, "local-fixture"))
}

private class WaitFixture(api: ApiType, holdBody: Boolean, waitMs: Long?) : AutoCloseable {
    private val server = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).apply { soTimeout = 10_000 }
    private val executor = Executors.newSingleThreadExecutor()
    private val closed = CountDownLatch(1)
    @Volatile private var socket: Socket? = null
    private var body = ""
    val ready = CountDownLatch(1)
    val disconnected = CountDownLatch(1)
    val endpoint = ModelEndpoint(
        provider = Provider(id = 1, name = "loopback-fixture", baseUrl = "http://127.0.0.1:${server.localPort}/v1"),
        apiKey = "fixture-only-key", modelName = "fixture", apiType = api
    )
    private val task = executor.submit(Callable {
        server.accept().use { connection ->
            socket = connection
            connection.soTimeout = 10_000
            val input = connection.getInputStream().buffered()
            readLine(input)
            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = readLine(input)
                if (line.isEmpty()) break
                headers[line.substringBefore(':').lowercase()] = line.substringAfter(':').trim()
            }
            val bytes = ByteArray(headers.getValue("content-length").toInt())
            var offset = 0
            while (offset < bytes.size) {
                val count = input.read(bytes, offset, bytes.size - offset)
                check(count > 0)
                offset += count
            }
            body = bytes.toString(Charsets.UTF_8)
            val reply = when (api) {
                ApiType.CHAT_COMPLETIONS -> """{"choices":[{"message":{"role":"assistant","content":"fixture-ok"},"finish_reason":"stop"}]}"""
                ApiType.RESPONSES -> """{"output_text":"fixture-ok","output":[],"status":"completed"}"""
                ApiType.ANTHROPIC_MESSAGES -> """{"content":[{"type":"text","text":"fixture-ok"}],"stop_reason":"end_turn"}"""
            }.toByteArray(Charsets.UTF_8)
            val output = connection.getOutputStream()
            fun startBody() {
                val head = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${reply.size}\r\nConnection: close\r\n\r\n"
                output.write(head.toByteArray(Charsets.US_ASCII))
                output.write(reply, 0, 1)
                output.flush()
            }
            if (holdBody) startBody()
            ready.countDown()
            if (waitMs == null) {
                try {
                    check(input.read() == -1)
                } catch (_: java.net.SocketException) {
                    // A reset also proves that cancelling closed the network call.
                }
                disconnected.countDown()
            } else {
                check(!closed.await(waitMs, TimeUnit.MILLISECONDS)) { "Fixture closed before reply" }
                if (!holdBody) startBody()
                output.write(reply, 1, reply.size - 1)
                output.flush()
            }
        }
        true
    })

    fun verify() {
        assertTrue(task.get(5, TimeUnit.SECONDS))
        assertTrue(Json.parseToJsonElement(body).jsonObject["stream"]?.jsonPrimitive?.booleanOrNull != true)
    }

    override fun close() {
        closed.countDown()
        socket?.close()
        server.close()
        executor.shutdownNow()
        check(executor.awaitTermination(5, TimeUnit.SECONDS))
    }

    private fun readLine(input: InputStream): String {
        val bytes = ByteArrayOutputStream()
        while (true) {
            val value = input.read()
            check(value >= 0 && bytes.size() < 16_384)
            if (value == 10) return bytes.toString("US-ASCII").trimEnd('\r')
            bytes.write(value)
        }
    }
}
