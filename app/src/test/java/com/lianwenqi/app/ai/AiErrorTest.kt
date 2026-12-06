package com.lianwenqi.app.ai

import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.net.UnknownServiceException
import javax.net.ssl.SSLHandshakeException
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
    fun unrelatedNetworkFailuresKeepExistingMessage() {
        listOf(
            IOException(),
            IOException("连接被拒绝"),
            UnknownHostException("provider.invalid"),
            SSLHandshakeException("certificate verify failed"),
            IOException("unexpected end of stream during CLEARTEXT response")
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
