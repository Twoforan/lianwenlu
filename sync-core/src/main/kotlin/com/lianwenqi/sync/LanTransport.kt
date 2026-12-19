package com.lianwenqi.sync

import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Timer
import java.util.TimerTask
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private const val VERSION = 0x4c574c01 // LWL, protocol 1
private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
private const val CODE_LENGTH = 20
private const val MAX_FRAME = 12 * 1024 * 1024
private const val SESSION_MS = 10 * 60_000
private const val TRANSFER_MS = 60_000
private val random = SecureRandom()
private val deadlines = Timer("lan-expiry", true)
private val wire = Json { encodeDefaults = true }

private fun expire(action: () -> Unit) = object : TimerTask() {
    override fun run() { runCatching(action) }
}.also { deadlines.schedule(it, SESSION_MS.toLong()) }

private fun normalize(code: String): String = code.uppercase().filterNot { it == '-' || it.isWhitespace() }.also {
    require(it.length == CODE_LENGTH && it.all { ch -> ch in ALPHABET }) { "请检查电脑显示的 20 位配对码" }
}

/** Each directional record has one fixed slot and is sent at most once per connection. Both
 * peers supply fresh random bytes so even a repeated challenge cannot reuse a key/nonce pair. */
private class Channel(socket: Socket, code: String, host: Boolean) {
    private val input = DataInputStream(socket.getInputStream().buffered())
    private val output = DataOutputStream(socket.getOutputStream().buffered())
    private val key: SecretKeySpec
    private var slot = 0

    init {
        fun sendRandom(): ByteArray = ByteArray(32).also {
            random.nextBytes(it)
            output.writeInt(VERSION)
            output.write(it)
            output.flush()
        }
        fun readRandom(): ByteArray {
            if (input.readInt() != VERSION) throw IOException("同步协议版本不匹配")
            return ByteArray(32).also { input.readFully(it) }
        }
        val server = if (host) sendRandom() else readRandom()
        val client = if (host) readRandom() else sendRandom()
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(normalize(code).toByteArray(), "HmacSHA256"))
        mac.update("lianwenlu/lan/v1".toByteArray())
        mac.update(server)
        key = SecretKeySpec(mac.doFinal(client), "AES")
    }

    private fun crypt(mode: Int, bytes: ByteArray): ByteArray {
        check(slot in 0..4) { "本次连接已经结束" }
        val nonce = ByteArray(12).apply { this[11] = (slot++).toByte() }
        return Cipher.getInstance("AES/GCM/NoPadding").run {
            init(mode, key, GCMParameterSpec(128, nonce))
            doFinal(bytes)
        }
    }

    fun send(message: String) {
        val payload = message.toByteArray()
        require(payload.size <= MAX_FRAME) { "书稿超过单次同步上限 12 MiB，请先拆分书籍" }
        val data = crypt(Cipher.ENCRYPT_MODE, payload)
        output.writeInt(data.size)
        output.write(data)
        output.flush()
    }

    fun receive(max: Int = MAX_FRAME): String {
        val length = input.readInt()
        if (length !in 16..(max + 16)) throw IOException("同步数据长度无效")
        val bytes = ByteArray(length).also { input.readFully(it) }
        return crypt(Cipher.DECRYPT_MODE, bytes).decodeToString(throwOnInvalidSequence = true)
    }
}

@Serializable
data class LanOffer(val desktopId: String, val draft: BookDraft?)

/** Single-use phone endpoint. Call from an IO dispatcher and close on cancellation. */
class LanConnection : Closeable {
    private val socket = Socket()
    private val timeout = expire { socket.close() }
    private lateinit var channel: Channel
    private lateinit var offer: LanOffer
    private var submitted = false

    fun preview(address: String, code: String, phoneName: String? = null): LanOffer {
        check(!socket.isConnected)
        val pairing = normalize(code)
        socket.connect(LanAddress.endpoint(address), 6_000)
        socket.soTimeout = TRANSFER_MS
        channel = Channel(socket, pairing, host = false)
        channel.send(if (phoneName == null) "preview" else "preview $phoneName")
        val response = wire.decodeFromString<LanOffer>(channel.receive())
        requireId(response.desktopId)
        response.draft?.validated()
        offer = response
        return response
    }

    /** Wait for the durable desktop write before updating the phone baseline. */
    fun submit(merged: BookDraft) {
        check(!submitted) { "本次预览已使用，请重新连接" }
        submitted = true
        merged.validated()
        offer.draft?.let { require(merged.containsAllOf(it)) { "同步结果缺少电脑上的条目" } }
        channel.send(wire.encodeToString(merged))
        check(channel.receive(128) == "stored") { "电脑未保存，请在电脑上查看原因后重新同步" }
    }

    fun acknowledge() {
        check(submitted)
        channel.send("applied")
    }

    override fun close() {
        timeout.cancel()
        socket.close()
    }
}

/** Bind only the chosen local interface. The dialog owns this listener and closes it on dismissal. */
class LanHost(address: InetAddress) : Closeable {
    init { require(LanAddress.allowed(address)) { "请选择局域网地址" } }
    private val server = ServerSocket(0, 4, address)
    @Volatile private var active: Socket? = null
    private val timeout = expire { close() }
    var phoneName = "手机"
        private set
    val endpoint = "${address.hostAddress}:${server.localPort}"
    val code = List(CODE_LENGTH) { ALPHABET[random.nextInt(ALPHABET.length)] }.joinToString("").chunked(5).joinToString("-")

    /** Returns false if the desktop saved successfully but the phone's final receipt was lost. */
    fun serve(desktopId: String, draft: BookDraft?, onPaired: () -> Unit = {}, save: (BookDraft) -> Unit): Boolean {
        val data = wire.encodeToString(LanOffer(requireId(desktopId), draft?.validated()))
        require(data.toByteArray().size <= MAX_FRAME) { "单本书同步数据超过 12 MiB" }
        repeat(5) {
            server.accept().use { socket ->
                active = socket
                if (server.isClosed || !LanAddress.allowed(socket.inetAddress)) return@use
                socket.soTimeout = 6_000
                val channel = try {
                    Channel(socket, code, host = true).also {
                        val request = it.receive(128)
                        if (request != "preview") {
                            if (!request.startsWith("preview ")) return@use
                            phoneName = request.substringAfter(' ').takeIf(LanDiscovery::validName) ?: return@use
                        }
                    }
                } catch (_: IOException) {
                    return@use
                } catch (_: GeneralSecurityException) {
                    return@use
                }
                server.close() // The first authenticated phone consumes this code.
                onPaired()
                socket.soTimeout = SESSION_MS
                channel.send(data)
                val merged = wire.decodeFromString<BookDraft>(channel.receive()).validated().canonical()
                try {
                    require(draft == null || merged.containsAllOf(draft)) { "收到的书稿不匹配或缺少本机条目" }
                    save(merged)
                } catch (e: Exception) {
                    runCatching { channel.send("rejected") }
                    throw e
                }
                socket.soTimeout = TRANSFER_MS
                return runCatching {
                    channel.send("stored")
                    channel.receive(128) == "applied"
                }.getOrDefault(false)
            }
        }
        throw IOException("配对失败次数已达上限，请重新开启同步")
    }

    override fun close() {
        timeout.cancel()
        try { server.close() } finally { active?.close() }
    }
}

fun lanMessage(error: Exception): String = when (error) {
    is SocketTimeoutException -> "连接超时，请检查网络、地址和电脑防火墙后重新配对"
    is GeneralSecurityException, is java.io.EOFException -> "配对码有误或对端已断开，请重新配对"
    is kotlinx.serialization.SerializationException -> "书稿格式不兼容，请确认两端版本"
    is IllegalArgumentException, is IllegalStateException -> error.message ?: "请核对书籍和连接信息"
    is IOException -> "连接已关闭或电脑不可达，请核对网络、地址和配对码"
    else -> "同步未完成，请检查本机存储空间后重试"
}
