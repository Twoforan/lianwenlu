package com.lianwenqi.sync

import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress

/** Only literal, private IPv4 addresses. Never resolve a hostname supplied through the pairing form. */
object LanAddress {
    fun endpoint(input: String): InetSocketAddress {
        val parts = input.trim().split(':')
        require(parts.size == 2) { "请按电脑显示填写 IPv4 地址和端口" }
        val octets = parts.first().split('.')
        require(octets.size == 4 && octets.all {
            it.length in 1..3 && it.all { ch -> ch in '0'..'9' } && it.toInt() <= 255
        }) { "请填写有效的局域网 IPv4 地址" }
        val address = InetAddress.getByAddress(octets.map { it.toInt().toByte() }.toByteArray())
        require(allowed(address)) { "只能连接局域网内的电脑" }
        val port = parts.last().toIntOrNull()
        require(port != null && port in 1..65535) { "请检查端口号" }
        return InetSocketAddress(address, port)
    }

    fun allowed(address: InetAddress) = address is Inet4Address &&
        (address.isSiteLocalAddress || address.isLinkLocalAddress || address.isLoopbackAddress)
}
