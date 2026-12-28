package com.lianwenqi.desktop

import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import kotlinx.serialization.json.*

internal data class WindowsAsset(
    val version: String, val name: String, val url: URI, val size: Long, val sha256: String?
) {
    val portable get() = name.endsWith(".zip")
    val format get() = if (portable) "便携版 ZIP" else "安装版 EXE"
}

internal data class WindowsRelease(val version: String, val notes: String, val assets: List<WindowsAsset>) {
    val downloadable get() = assets.filter(DesktopUpdateDownload::canDownload)
    fun preferred(portable: Boolean) = downloadable.firstOrNull { it.portable == portable }
}

internal object DesktopUpdates {
    private fun resource(name: String) = requireNotNull(javaClass.getResourceAsStream(name))
        .bufferedReader().use { it.readText().trim() }
    val current = resource("/desktop-version.txt")
    val announcement by lazy { resource("/desktop-announcement.txt") }
    val page: URI = URI.create("https://github.com/Twoforan/lianwenlu/releases")
    private val assetName = Regex("""Lianwenlu-(\d{1,9}\.\d{1,9}\.\d{1,9})-Windows\.(zip|exe)""")
    private val windowsBullet = Regex("""^[-*]\s+(?:\*\*)?Windows\s*[·：:]\s*(.*)""", RegexOption.IGNORE_CASE)
    private val client by lazy { HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build() }

    // The installer omits the image metadata included in the portable ZIP.
    fun isPortable(launcher: String? = System.getProperty("jpackage.app-path")): Boolean {
        val root = launcher?.let { Path.of(it).parent } ?: return true
        return Files.isRegularFile(root.resolve("app/.jpackage.xml")) || Files.isRegularFile(root.resolve("使用说明.txt"))
    }

    private fun parts(version: String) = version.split('.').map(String::toInt)
    private val order = compareBy<String>({ parts(it)[0] }, { parts(it)[1] }, { parts(it)[2] })
    fun newer(remote: String, local: String = current) = order.compare(remote, local) > 0
    fun latest(body: String) = parse(body).version
    fun parse(body: String) = release(Json.parseToJsonElement(body).jsonObject) ?: error("没有找到 Windows 安装包")

    private fun JsonObject.field(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull

    // Combined releases use Android tags. Keep only the highest Windows version and its own assets.
    private fun release(json: JsonObject): WindowsRelease? {
        if (json.field("draft") == "true" || json.field("prerelease") == "true") return null
        val assets = (json["assets"] as? JsonArray)?.mapNotNull { entry ->
            val data = entry as? JsonObject ?: return@mapNotNull null
            val name = data.field("name") ?: return@mapNotNull null
            val version = assetName.matchEntire(name)?.groupValues?.get(1) ?: return@mapNotNull null
            val url = runCatching { URI.create(data.field("browser_download_url").orEmpty()) }.getOrNull()
            val digest = data.field("digest")?.takeIf { it.startsWith("sha256:") }?.substringAfter(':')
            WindowsAsset(version, name, url ?: URI.create(""), data.field("size")?.toLongOrNull() ?: 0, digest)
        }.orEmpty()
        val version = assets.maxOfWithOrNull(order) { it.version } ?: return null
        val body = json.field("body").orEmpty().trim()
        val bullets = body.lineSequence().mapNotNull { windowsBullet.matchEntire(it.trim())?.groupValues?.get(1) }
            .joinToString("\n\n") { "• $it" }
        val notes = bullets.ifBlank { body }.replace("**", "").replace("\u0060", "")
            .ifBlank { "此版本暂未提供更新说明，详情请查看 GitHub 发布页。" }
        return WindowsRelease(version, notes, assets.filter { it.version == version })
    }

    fun fetch(request: (String) -> String = ::request): WindowsRelease {
        val latest = Json.parseToJsonElement(request("/latest")).jsonObject
        // An Android-only release can temporarily occupy /latest.
        return release(latest) ?: Json.parseToJsonElement(request("?per_page=20")).jsonArray
            .mapNotNull { release(it.jsonObject) }.maxWithOrNull(compareBy(order) { it.version })
            ?: error("最近的正式发布中没有 Windows 安装包。")
    }

    private fun request(suffix: String): String {
        val uri = URI.create("https://api.github.com/repos/Twoforan/lianwenlu/releases$suffix")
        val request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(15))
            .header("User-Agent", "Lianwenlu-Windows/$current").header("Accept", "application/vnd.github+json").build()
        val response = client.send(request, HttpResponse.BodyHandlers.ofString(Charsets.UTF_8))
        if (response.statusCode() != 200) throw IOException("GitHub HTTP ${response.statusCode()}")
        return response.body()
    }
}
