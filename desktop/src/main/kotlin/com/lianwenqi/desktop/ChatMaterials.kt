package com.lianwenqi.desktop

import com.lianwenqi.sync.newId
import com.lianwenqi.sync.requireId
import java.io.StringReader
import java.net.InetAddress
import java.net.URI
import java.net.http.*
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.time.Duration
import java.util.Base64
import javax.swing.text.html.*
import javax.swing.text.html.parser.ParserDelegator
import kotlinx.serialization.Serializable

@Serializable
internal data class ChatAttachment(val name: String, val id: String = "", val mime: String = "", val url: String = "")

internal fun cachePath(root: Path, id: String): Path {
    val folder = root.resolve("assistant-attachments")
    if (Files.notExists(folder, NOFOLLOW_LINKS)) Files.createDirectories(folder)
    require(Files.isDirectory(folder, NOFOLLOW_LINKS)) { "附件缓存目录不可用。" }
    return folder.resolve(requireId(id))
}

internal fun cacheAttachment(root: Path, file: Path): ChatAttachment {
    val name = file.fileName.toString()
    val ext = name.substringAfterLast('.').lowercase()
    val mime = when (ext) {
        "png", "gif", "webp" -> "image/$ext"
        "jpg", "jpeg" -> "image/jpeg"
        in "txt md csv json xml yaml yml toml log html css js ts kt java py rs c cpp h sql ini sh srt".split(" ") -> ""
        else -> error("请选择纯文本、代码文件或 PNG、JPEG、GIF、WebP 图片。")
    }
    require(Files.isRegularFile(file, NOFOLLOW_LINKS)) { "请选择本地文件。" }
    val limit = if (mime.isEmpty()) 32 * 1024 * 1024 else 8 * 1024 * 1024
    require(Files.size(file) in 1..limit.toLong()) { "文件为空或超限，图片上限 8 MB，文本上限 32 MB。" }
    val item = ChatAttachment(name, newId(), mime)
    Files.copy(file, cachePath(root, item.id))
    return item
}

internal fun ChatAttachment.bytes(root: Path, limit: Int): ByteArray {
    val file = cachePath(root, id)
    require(Files.isRegularFile(file, NOFOLLOW_LINKS)) { "附件 $name 已丢失，请重新添加。" }
    return Files.newInputStream(file, NOFOLLOW_LINKS).use { it.readNBytes(limit) }
}

internal fun ByteArray.chatText(): String {
    val bom = size >= 2 && ((this[0].toInt() == -1 && this[1].toInt() == -2) ||
        (this[0].toInt() == -2 && this[1].toInt() == -1))
    return toString(if (bom) Charsets.UTF_16 else Charsets.UTF_8).removePrefix("\uFEFF").also {
        require('\u0000' !in it) { "附件不是可读文本。" }
    }
}

internal fun chatLink(text: String): ChatAttachment {
    val uri = URI.create(text.trim())
    require(uri.scheme in listOf("http", "https") && uri.host != null && uri.userInfo == null) { "请填写完整的网页地址。" }
    return ChatAttachment(uri.host, url = uri.toASCIIString())
}

private fun pageText(client: HttpClient, url: String): String {
    val uri = URI.create(chatLink(url).url)
    require(uri.port in setOf(-1, 80, 443) && InetAddress.getAllByName(uri.host).none {
        it.isAnyLocalAddress || it.isLoopbackAddress || it.isSiteLocalAddress || it.isLinkLocalAddress ||
            it.isMulticastAddress || (it.address.size == 16 && (it.address[0].toInt() and 254) == 252)
    })
    val request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10)).GET().build()
    val response = client.send(request, HttpResponse.BodyHandlers.ofInputStream())
    val raw = response.body().use {
        require(response.statusCode() == 200 && response.headers().firstValue("Content-Type").orElse("").startsWith("text/"))
        it.readNBytes(512 * 1024).toString(Charsets.UTF_8)
    }
    val out = StringBuilder()
    ParserDelegator().parse(StringReader(raw), object : HTMLEditorKit.ParserCallback() {
        override fun handleText(data: CharArray, pos: Int) { out.append(data).append('\n') }
    }, true)
    return out.toString().take(20000)
}

internal data class ChatMaterials(val text: String, val images: List<String>)

internal fun prepareMaterials(client: HttpClient, root: Path?, items: List<ChatAttachment>): ChatMaterials {
    val images = mutableListOf<String>()
    val text = buildString {
        for (item in items) {
            when {
                item.url.isNotBlank() -> {
                    appendLine("参考链接 " + item.url)
                    appendLine(runCatching { pageText(client, item.url) }.getOrDefault("无法读取网页，仅提供链接。"))
                }
                item.mime.isNotBlank() -> {
                    val bytes = item.bytes(requireNotNull(root), 8 * 1024 * 1024)
                    images += "data:" + item.mime + ";base64," + Base64.getEncoder().encodeToString(bytes)
                }
                else -> {
                    appendLine("参考文件 " + item.name)
                    appendLine(item.bytes(requireNotNull(root), 200 * 1024).chatText())
                }
            }
        }
    }
    return ChatMaterials(text, images)
}
