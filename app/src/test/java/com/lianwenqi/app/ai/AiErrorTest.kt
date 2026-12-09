package com.lianwenqi.app.ai

import java.io.EOFException
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.ProtocolException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.net.UnknownServiceException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AiErrorTest {
    @Test
    fun cleartextPolicyFailureExplainsLocalProxyAddressesWithoutLeakingDetails() {
        val cause = UnknownServiceException(
            "CLEARTEXT communication to provider.invalid?key=fixture-secret not permitted by network security policy"
        )
        val error = AiError.fromThrowable(cause)

        assertTrue(error is AiError.Network)
        assertSame(cause, (error as AiError.Network).cause)
        assertTrue(error.userMessage.contains("HTTP 明文连接被安全策略阻止"))
        listOf("127.0.0.1", "localhost", "[::1]", "HTTPS").forEach {
            assertTrue(error.userMessage.contains(it))
        }
        assertFalse(error.userMessage.contains("fixture-secret"))
        assertFalse(error.userMessage.contains("provider.invalid"))
    }

    @Test
    fun wrappedCleartextFailureKeepsItsSpecificHint() {
        val cause = IOException(
            "request failed",
            UnknownServiceException("CLEARTEXT communication to 127.0.0.1 not permitted by network security policy")
        )
        assertTrue(AiError.fromThrowable(cause).userMessage.contains("HTTP 明文连接被安全策略阻止"))
    }

    @Test
    fun clientWithCleartextDisabledAlsoExplainsTheFailure() {
        val error = AiError.fromThrowable(UnknownServiceException("CLEARTEXT communication not enabled for client"))
        assertTrue(error.userMessage.contains("HTTP 明文连接被安全策略阻止"))
    }

    @Test
    fun classifiedNetworkFailuresExplainTheirCategoryWithoutLeakingDetails() {
        listOf(
            UnknownHostException("provider.invalid?key=fixture-secret") to "地址解析失败",
            SSLHandshakeException("provider.invalid certificate verify failed") to "HTTPS 握手或证书校验失败",
            IOException("unexpected end of stream during CLEARTEXT response from provider.invalid") to "响应提前结束",
            NoRouteToHostException("provider.invalid?key=fixture-secret") to "目标不可达",
            ConnectException("provider.invalid?key=fixture-secret") to "无法建立连接",
            SSLPeerUnverifiedException("provider.invalid?key=fixture-secret") to "HTTPS 握手或证书校验失败",
            ProtocolException("provider.invalid?key=fixture-secret") to "HTTP 响应格式异常",
            EOFException("provider.invalid?key=fixture-secret") to "响应提前结束",
            SocketException("Connection reset: provider.invalid?key=fixture-secret") to "连接中断"
        ).forEach { (cause, category) ->
            listOf(cause, IOException("provider.invalid?key=fixture-secret", cause)).forEach { failure ->
                val error = AiError.fromThrowable(failure)
                assertTrue(error is AiError.Network)
                assertSame(failure, (error as AiError.Network).cause)
                assertTrue("Expected $category for ${cause.javaClass.simpleName}", error.userMessage.contains(category))
                assertFalse(error.userMessage.contains("provider.invalid"))
                assertFalse(error.userMessage.contains("fixture-secret"))
            }
        }
    }

    @Test
    fun permissionFailuresInsideConnectExceptionsTakePriorityOverConnectionHints() {
        listOf("EACCES", "EPERM", "permission denied", "operation not permitted").forEach { reason ->
            val cause = ConnectException("provider.invalid?key=fixture-secret").apply {
                initCause(IOException("$reason: provider.invalid?key=fixture-secret"))
            }
            val error = AiError.fromThrowable(cause)
            assertTrue(error is AiError.Network)
            assertSame(cause, (error as AiError.Network).cause)
            assertTrue("Expected a permission hint for $reason", error.userMessage.contains("连接被系统拒绝"))
            assertFalse(error.userMessage.contains("无法建立连接"))
            assertFalse(error.userMessage.contains("provider.invalid"))
            assertFalse(error.userMessage.contains("fixture-secret"))
        }
    }

    @Test
    fun securityExceptionsUseNetworkPermissionHintsWithoutLeakingDetails() {
        val cause = SecurityException("provider.invalid?key=fixture-secret")
        listOf(cause, IOException("request failed", cause)).forEach { failure ->
            val error = AiError.fromThrowable(failure)
            assertTrue(error is AiError.Network)
            assertSame(failure, (error as AiError.Network).cause)
            assertTrue(error.userMessage.contains("连接被系统拒绝"))
            assertFalse(error.userMessage.contains("provider.invalid"))
            assertFalse(error.userMessage.contains("fixture-secret"))
        }
    }

    @Test
    fun unrelatedNetworkFailuresKeepExistingMessage() {
        listOf(
            IOException(),
            IOException("连接被拒绝")
        ).forEach {
            assertEquals("网络连接失败", AiError.fromThrowable(it).userMessage)
        }
    }

    @Test
    fun timeoutAndConfigurationErrorsKeepTheirExistingTypes() {
        assertTrue(AiError.fromThrowable(SocketTimeoutException()) is AiError.Timeout)
        assertTrue(AiError.fromThrowable(IllegalArgumentException("invalid URL")) is AiError.InvalidConfig)
    }
}
