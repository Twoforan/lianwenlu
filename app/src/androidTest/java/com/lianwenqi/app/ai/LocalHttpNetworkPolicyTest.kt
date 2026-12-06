package com.lianwenqi.app.ai

import android.security.NetworkSecurityPolicy
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** 只访问测试进程内的回环 HTTP 服务，不访问真实供应商或设备上的 PG Proxy。 */
@RunWith(AndroidJUnit4::class)
class LocalHttpNetworkPolicyTest {
    @Test
    fun loopbackHttpIsAllowedByTheInstalledAppPolicy() {
        val policy = NetworkSecurityPolicy.getInstance()
        listOf("127.0.0.1", "localhost", "::1").forEach { host ->
            assertTrue("本机 HTTP 应允许：$host", policy.isCleartextTrafficPermitted(host))
        }
    }

    @Test
    fun remoteAndLookalikeHostsStillRequireHttps() {
        val policy = NetworkSecurityPolicy.getInstance()
        listOf("example.com", "192.168.1.1", "api.localhost", "localhost.example.com", "127.0.0.1.example.com")
            .forEach { host ->
                assertFalse("远程 HTTP 不应放行：$host", policy.isCleartextTrafficPermitted(host))
            }
    }

    @Test
    fun aiClientReadsModelsFromALocalHttpProxy() = runBlocking {
        val executor = Executors.newSingleThreadExecutor()
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        server.soTimeout = 10_000
        try {
            val receivedRequest = executor.submit(Callable {
                server.accept().use { socket ->
                    socket.soTimeout = 10_000
                    val reader = socket.getInputStream().bufferedReader(Charsets.US_ASCII)
                    val requestLine = reader.readLine()
                    while (!reader.readLine().isNullOrEmpty()) {
                        // Consume request headers before sending the fixture response.
                    }
                    val body = """{"data":[{"id":"pg-proxy-fixture"}]}""".toByteArray(Charsets.UTF_8)
                    val headers = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n" +
                        "Content-Length: ${body.size}\r\nConnection: close\r\n\r\n"
                    socket.getOutputStream().apply {
                        write(headers.toByteArray(Charsets.US_ASCII))
                        write(body)
                        flush()
                    }
                    requestLine
                }
            })
            val result = AiClient().listModels("http://127.0.0.1:${server.localPort}/v1", "fixture-only-key")
            assertEquals(listOf("pg-proxy-fixture"), result.getOrThrow())
            assertEquals("GET /v1/models HTTP/1.1", receivedRequest.get(10, TimeUnit.SECONDS))
        } finally {
            server.close()
            executor.shutdownNow()
        }
    }
}
