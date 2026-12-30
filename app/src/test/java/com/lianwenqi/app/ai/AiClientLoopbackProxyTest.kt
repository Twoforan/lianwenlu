package com.lianwenqi.app.ai

import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.ServerSocket
import java.net.SocketAddress
import java.net.URI
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** 使用虚拟系统代理和进程内 HTTP 服务，不请求真实供应商。 */
class AiClientLoopbackProxyTest {
    private class SystemProxy(
        val route: List<Proxy> = listOf(Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", 0)))
    ) : ProxySelector() {
        val selected = mutableListOf<URI>()
        var failedUri: URI? = null
        var failedAddress: SocketAddress? = null
        var failed: IOException? = null

        override fun select(uri: URI): List<Proxy> {
            selected += uri
            return route
        }

        override fun connectFailed(uri: URI, sa: SocketAddress, ioe: IOException) {
            failedUri = uri
            failedAddress = sa
            failed = ioe
        }
    }

    // JUnit 默认串行执行；每次创建默认客户端后立即恢复全局 selector，避免污染其他用例。
    private fun clientUsing(selector: ProxySelector?) = run {
        val previous = ProxySelector.getDefault()
        try {
            ProxySelector.setDefault(selector)
            AiClient.defaultClient().newBuilder()
                .connectTimeout(1, TimeUnit.SECONDS)
                .readTimeout(1, TimeUnit.SECONDS)
                .callTimeout(3, TimeUnit.SECONDS)
                .retryOnConnectionFailure(false)
                .build()
        } finally {
            ProxySelector.setDefault(previous)
        }
    }

    @Test
    fun localApiAddressesAlwaysConnectDirectly() {
        val system = SystemProxy()
        val selector = clientUsing(system).proxySelector
        listOf(
            "http://127.0.0.1:8888/v1/models",
            "https://127.0.0.1/v1/models",
            "http://localhost:8888/v1/models",
            "http://LOCALHOST:8888/v1/models",
            "http://[::1]:8888/v1/models"
        ).forEach { address ->
            assertEquals(address, listOf(Proxy.NO_PROXY), selector.select(URI(address)))
        }
        assertTrue(system.selected.isEmpty())
    }

    @Test
    fun okhttpNormalizesExpandedIpv6LoopbackBeforeProxySelection() {
        val system = SystemProxy()
        val selector = clientUsing(system).proxySelector
        val address = "http://[0:0:0:0:0:0:0:1]:8888/v1/models".toHttpUrl().toUri()

        assertEquals("::1", address.host.removeSurrounding("[", "]"))
        assertEquals(listOf(Proxy.NO_PROXY), selector.select(address))
        assertTrue(system.selected.isEmpty())
    }

    @Test
    fun remoteAndLookalikeAddressesKeepTheSystemProxy() {
        val system = SystemProxy()
        val selector = clientUsing(system).proxySelector
        val addresses = listOf(
            "https://provider.invalid/v1/models",
            "http://192.168.1.2:8888/v1/models",
            "http://127.0.0.1.provider.invalid/v1/models",
            "http://localhost.provider.invalid/v1/models",
            "http://api.localhost/v1/models",
            "http://[::2]:8888/v1/models",
            "http://127.0.0.2:8888/v1/models",
            "http://127.0.0.1@provider.invalid/v1/models"
        ).map(::URI)
        addresses.forEach {
            assertSame(system.route, selector.select(it))
            assertSame(it, system.selected.last())
        }
        assertEquals(addresses, system.selected)
    }

    @Test
    fun remoteProxyOrderAndDirectFallbackAreDelegatedUnchanged() {
        val route = listOf(
            Proxy(Proxy.Type.HTTP, InetSocketAddress.createUnresolved("http-proxy.invalid", 8080)),
            Proxy(Proxy.Type.SOCKS, InetSocketAddress.createUnresolved("socks-proxy.invalid", 1080)),
            Proxy.NO_PROXY
        )
        val system = SystemProxy(route)
        val address = URI("https://provider.invalid/v1/models")
        val actual = clientUsing(system).proxySelector.select(address)

        assertSame(route, actual)
        route.indices.forEach { index -> assertSame(route[index], actual[index]) }
        assertSame(address, system.selected.single())
    }

    @Test
    fun absentSystemSelectorStillUsesDirectConnections() {
        val selector = clientUsing(null).proxySelector
        assertEquals(listOf(Proxy.NO_PROXY), selector.select(URI("http://127.0.0.1:8888/v1/models")))
        assertEquals(listOf(Proxy.NO_PROXY), selector.select(URI("https://provider.invalid/v1/models")))
    }

    @Test
    fun proxyFailureNotificationsStillReachTheSystemSelector() {
        val system = SystemProxy()
        val cause = IOException("fixture-only")
        val address = URI("https://provider.invalid/v1/models")
        val proxyAddress = InetSocketAddress("127.0.0.1", 0)
        clientUsing(system).proxySelector.connectFailed(address, proxyAddress, cause)

        assertSame(address, system.failedUri)
        assertSame(proxyAddress, system.failedAddress)
        assertSame(cause, system.failed)
    }

    @Test
    fun absentSystemSelectorIgnoresProxyFailureNotifications() {
        clientUsing(null).proxySelector.connectFailed(
            URI("https://provider.invalid/v1/models"),
            InetSocketAddress("127.0.0.1", 0),
            IOException("fixture-only")
        )
    }

    @Test
    fun readsLocalModelsEvenWhenTheSystemProxyCannotConnect() = runBlocking {
        val executor = Executors.newSingleThreadExecutor { task ->
            Thread(task, "pg-proxy-fixture").apply { isDaemon = true }
        }
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        server.soTimeout = 5_000
        try {
            val received = executor.submit(Callable {
                server.accept().use { socket ->
                    socket.soTimeout = 5_000
                    val reader = socket.getInputStream().bufferedReader(Charsets.US_ASCII)
                    val requestLine = reader.readLine()
                    while (!reader.readLine().isNullOrEmpty()) {
                        // Consume the fixture request headers.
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
            val system = SystemProxy()
            val result = AiClient(clientUsing(system)).listModels(
                "http://127.0.0.1:${server.localPort}/v1", "fixture-only-key"
            )
            assertTrue("Local model read failed: ${result.exceptionOrNull()?.message}", result.isSuccess)
            assertEquals(listOf("pg-proxy-fixture"), result.getOrThrow())
            assertEquals("GET /v1/models HTTP/1.1", received.get(5, TimeUnit.SECONDS))
            assertTrue(system.selected.isEmpty())
        } finally {
            server.close()
            executor.shutdownNow()
            assertTrue("Local HTTP fixture worker did not stop", executor.awaitTermination(5, TimeUnit.SECONDS))
        }
    }
}
