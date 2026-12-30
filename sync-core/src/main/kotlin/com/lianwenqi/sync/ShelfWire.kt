package com.lianwenqi.sync

import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.Socket
import java.security.*
import java.security.spec.*
import java.util.Base64
import javax.crypto.*
import javax.crypto.spec.*
import kotlinx.serialization.*
import kotlinx.serialization.json.Json

private fun ByteArray.base64() = Base64.getEncoder().encodeToString(this)
private fun String.bytes() = Base64.getDecoder().decode(this)
private fun keyPair() = KeyPairGenerator.getInstance("EC").apply {
    initialize(ECGenParameterSpec("secp256r1"))
}.generateKeyPair()
private fun publicKey(text: String) = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(text.bytes()))

class DeviceKeys private constructor(internal val pair: KeyPair) {
    fun encode() = pair.public.encoded.base64() + "." + pair.private.encoded.base64()
    companion object {
        fun load(saved: String?) = DeviceKeys(if (saved == null) keyPair() else KeyPair(
            publicKey(saved.substringBefore('.')),
            KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(saved.substringAfter('.').bytes()))
        ))
    }
}

@Serializable
internal data class Hello(val name: String, val phone: Boolean, val id: String, val identity: String, val ephemeral: String)

// Bind both identities, names, roles and fresh ECDH keys to the same signed transcript.
internal class ShelfWire(socket: Socket, keys: DeviceKeys, name: String, phone: Boolean, id: String, server: Boolean) {
    private val input = DataInputStream(socket.getInputStream().buffered())
    private val output = DataOutputStream(socket.getOutputStream().buffered())
    private val key: SecretKeySpec
    private var tx = if (server) 0L else 1L
    private var rx = if (server) 1L else 0L
    val peer: Hello
    val fingerprint: String
    val checkWords: String

    init {
        val fresh = keyPair()
        val me = Json.encodeToString(Hello(name, phone, id, keys.pair.public.encoded.base64(), fresh.public.encoded.base64()))
        output.writeUTF(me)
        output.flush()
        val other = input.readUTF()
        peer = Json.decodeFromString(other)
        require(peer.phone != phone && LanDiscovery.validName(peer.name)) { "请连接另一端的炼文炉" }
        requireId(peer.id)
        val transcript = ("LWL/3\n" + if (server) "$me\n$other" else "$other\n$me").toByteArray()
        val signature = Signature.getInstance("SHA256withECDSA")
        signature.initSign(keys.pair.private)
        signature.update(transcript)
        output.writeUTF(signature.sign().base64())
        output.flush()
        val identity = publicKey(peer.identity)
        signature.initVerify(identity)
        signature.update(transcript)
        require(signature.verify(input.readUTF().bytes())) { "设备身份验证失败" }
        val digest = MessageDigest.getInstance("SHA-256")
        fingerprint = digest.digest(identity.encoded).base64()
        checkWords = digest.digest(transcript).take(5).joinToString("") { "%02X".format(it) }
        val agreement = KeyAgreement.getInstance("ECDH")
        agreement.init(fresh.private)
        agreement.doPhase(publicKey(peer.ephemeral), true)
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(digest.digest(transcript), "HmacSHA256"))
        key = SecretKeySpec(mac.doFinal(agreement.generateSecret()), "AES")
    }

    private fun cipher(mode: Int, counter: Long) = Cipher.getInstance("AES/GCM/NoPadding").apply {
        init(mode, key, GCMParameterSpec(128, java.nio.ByteBuffer.allocate(12).putInt(2).putLong(counter).array()))
    }
    fun send(text: String) {
        val bytes = text.toByteArray()
        require(bytes.size <= 32 * 1024 * 1024) { "单本书或 AI 记录超过 32 MiB" }
        val encrypted = cipher(Cipher.ENCRYPT_MODE, tx).doFinal(bytes)
        tx += 2
        output.writeInt(encrypted.size)
        output.write(encrypted)
        output.flush()
    }
    fun read(): String {
        val n = input.readInt()
        require(n in 16..(32 * 1024 * 1024 + 16))
        val bytes = cipher(Cipher.DECRYPT_MODE, rx).doFinal(ByteArray(n).also(input::readFully))
        rx += 2
        return bytes.decodeToString(throwOnInvalidSequence = true)
    }
    inline fun <reified T> put(value: T) = send(Json.encodeToString(value))
    inline fun <reified T> get(): T = Json.decodeFromString(read())
}
