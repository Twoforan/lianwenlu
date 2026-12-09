package com.lianwenqi.app.ai

import java.io.IOException
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI

/** 同机 API 始终直连，避免系统 HTTP/SOCKS 代理把回环地址转发到其他设备。 */
internal class LoopbackProxySelector(private val delegate: ProxySelector?) : ProxySelector() {
    override fun select(uri: URI): List<Proxy> {
        // URI 的 IPv6 host 可能包含方括号；只精确匹配，不做 DNS 解析或后缀放行。
        val host = uri.host?.removeSurrounding("[", "]")
        return if (host == "127.0.0.1" || host == "::1" || host.equals("localhost", ignoreCase = true)) {
            listOf(Proxy.NO_PROXY)
        } else {
            delegate?.select(uri) ?: listOf(Proxy.NO_PROXY)
        }
    }

    override fun connectFailed(uri: URI, sa: SocketAddress, ioe: IOException) {
        delegate?.connectFailed(uri, sa, ioe)
    }
}
