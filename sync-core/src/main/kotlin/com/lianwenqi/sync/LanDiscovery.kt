package com.lianwenqi.sync

import java.io.Closeable
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.util.UUID
import kotlin.concurrent.thread

data class LanPeer(val name: String, val endpoint: String, val phone: Boolean = false)

object LanDiscovery {
    private const val PORT = 41836
    private val query = Regex("LWL-FIND/3 [0-9a-f-]{36}")

    fun validName(name: String) = name.length in 1..24 && name.isNotBlank() &&
        name.none { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() }

    private fun DatagramSocket.sendText(text: String, target: InetAddress, port: Int) {
        val bytes = text.toByteArray()
        send(DatagramPacket(bytes, bytes.size, target, port))
    }

    // Only this adapter's subnet may discover the ephemeral TCP endpoint.
    fun advertise(address: InetAddress, port: Int, name: String, phone: Boolean = false): Closeable {
        require(validName(name) && LanAddress.allowed(address) && port in 1..65535)
        val prefix = NetworkInterface.getByInetAddress(address).interfaceAddresses
            .first { it.address == address }.networkPrefixLength.toInt()
        require(prefix in 1..32)
        val socket = DatagramSocket(PORT)
        thread(name = "lan-discovery", isDaemon = true) {
            socket.use {
                val packet = DatagramPacket(ByteArray(64), 64)
                while (!socket.isClosed) {
                    try {
                        packet.length = 64
                        socket.receive(packet)
                        val source = packet.address
                        if (!LanAddress.allowed(source)) continue
                        val diff = source.address.indices.fold(0) { bits, i ->
                            (bits shl 8) or ((source.address[i].toInt() xor address.address[i].toInt()) and 255)
                        }
                        if (diff ushr (32 - prefix) != 0) continue
                        val request = String(packet.data, 0, packet.length, Charsets.UTF_8)
                        if (!query.matches(request)) continue
                        DatagramSocket(0, address).use { reply ->
                            reply.sendText("LWL-HERE/3 ${request.substringAfter(' ')} $port ${if (phone) "M" else "D"}$name", source, packet.port)
                        }
                    } catch (_: IOException) {
                        if (socket.isClosed) break
                    }
                }
            }
        }
        return socket
    }

    internal fun parse(text: String, nonce: String, source: InetAddress): LanPeer? {
        if (!LanAddress.allowed(source)) return null
        val parts = text.split(' ', limit = 4)
        if (parts.size != 4 || parts[0] != "LWL-HERE/3" || parts[1] != nonce || parts[3].firstOrNull() !in listOf('M','D') || !validName(parts[3].drop(1))) return null
        val port = parts[2].toIntOrNull() ?: return null
        if (port !in 1..65535) return null
        return LanPeer(parts[3].drop(1), "${source.hostAddress}:$port", parts[3].startsWith("M"))
    }

    fun search(): List<LanPeer> = search(InetAddress.getByName("255.255.255.255"))

    internal fun search(target: InetAddress): List<LanPeer> = DatagramSocket().use { socket ->
        socket.broadcast = true
        val nonce = UUID.randomUUID().toString()
        val found = linkedMapOf<String, LanPeer>()
        repeat(3) {
            socket.sendText("LWL-FIND/3 $nonce", target, PORT)
            val end = System.nanoTime() + 550_000_000L
            while (found.size < 32) {
                val left = (end - System.nanoTime()) / 1_000_000
                if (left <= 0) break
                socket.soTimeout = left.toInt()
                val packet = DatagramPacket(ByteArray(256), 256)
                try { socket.receive(packet) } catch (_: SocketTimeoutException) { break }
                val text = String(packet.data, 0, packet.length, Charsets.UTF_8)
                parse(text, nonce, packet.address)?.let { found[it.endpoint] = it }
            }
        }
        found.values.toList()
    }
}
