package com.lianwenqi.desktop

import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.ByteBuffer
import java.nio.channels.Channels
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.WRITE
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest
import java.time.Duration
import java.time.Instant
import java.util.HexFormat
import java.util.concurrent.CancellationException
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/** Only verified Windows packages from the official repository may enter the update cache. */
internal object DesktopUpdateDownload {
    private const val REPO = "https://github.com/Twoforan/lianwenlu/releases/download/"
    private val versionPattern = Regex("""[0-9]+[.][0-9]+[.][0-9]+""")
    private val tagPattern = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,127}")
    private val digestPattern = Regex("[0-9a-fA-F]{64}")
    private val partialName = Regex("""\.update-[0-9]+\.part""")
    private val packageName = Regex("""Lianwenlu-([0-9]{1,9}\.[0-9]{1,9}\.[0-9]{1,9})-Windows\.(?:exe|zip)""")
    private val hosts = setOf("release-assets.githubusercontent.com", "objects.githubusercontent.com")
    private val client by lazy {
        HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).followRedirects(HttpClient.Redirect.NEVER).build()
    }
    private val timer by lazy {
        ScheduledThreadPoolExecutor(1) { job -> Thread(job, "lianwenlu-update-timeout").apply { isDaemon = true } }
            .apply { removeOnCancelPolicy = true }
    }

    fun canDownload(asset: WindowsAsset): Boolean {
        val version = asset.version
        val url = asset.url.toASCIIString()
        val tag = url.removePrefix(REPO).substringBefore('/')
        return version.length <= 32 && versionPattern.matches(version) &&
            (asset.name == "Lianwenlu-$version-Windows.exe" || asset.name == "Lianwenlu-$version-Windows.zip") &&
            tagPattern.matches(tag) && url == REPO + tag + "/" + asset.name &&
            asset.size in 1L..(512L * 1024 * 1024) && digestPattern.matches(asset.sha256.orEmpty())
    }

    internal fun redirect(location: String): URI {
        val uri = runCatching { URI.create(location) }.getOrNull()
        require(uri != null && uri.scheme == "https" && uri.rawAuthority in hosts && uri.fragment == null) {
            "下载地址异常，请前往发布页。"
        }
        return uri
    }

    private fun open(asset: WindowsAsset): InputStream {
        var url = asset.url
        repeat(4) {
            checkActive()
            val request = HttpRequest.newBuilder(url).timeout(Duration.ofSeconds(30))
                .header("User-Agent", "Lianwenlu-Windows").build()
            val response = client.send(request, HttpResponse.BodyHandlers.ofInputStream())
            val body = response.body()
            val status = response.statusCode()
            if (status == 200) {
                val length = response.headers().firstValue("Content-Length").orElse(null)
                if (length == null || length.toLongOrNull() == asset.size) return body
                body.close()
                throw IOException("更新包大小与发布信息不符，请重新检查更新。")
            }
            body.close()
            if (status !in listOf(301, 302, 303, 307, 308)) throw IOException("更新包下载失败（HTTP $status）。")
            url = redirect(response.headers().firstValue("Location").orElse(""))
        }
        throw IOException("下载重定向次数过多，请前往发布页。")
    }

    fun download(asset: WindowsAsset, directory: Path, progress: (Long, Long) -> Unit): Path =
        downloadFrom(asset, directory, progress) { open(asset) }

    internal fun downloadFrom(asset: WindowsAsset, directory: Path, progress: (Long, Long) -> Unit,
                              source: () -> InputStream): Path {
        checkActive()
        require(canDownload(asset)) { "缺少有效的更新包地址、大小或 SHA-256，请前往发布页。" }
        Files.createDirectories(directory)
        require(Files.isDirectory(directory, NOFOLLOW_LINKS)) { "更新目录不可用。" }
        cleanCache(directory)
        checkActive()
        val target = directory.resolve(asset.name)
        if (Files.exists(target, NOFOLLOW_LINKS)) {
            require(Files.isRegularFile(target, NOFOLLOW_LINKS)) { "更新包路径已被占用。" }
            if (matches(asset, target)) {
                progress(asset.size, asset.size)
                checkActive()
                return target
            }
        }
        val temp = Files.createTempFile(directory, ".update-", ".part")
        try {
            progress(0L, asset.size)
            checkActive()
            source().use { input -> save(asset, temp, input, progress) }
            if (!matches(asset, temp)) throw IOException("更新包 SHA-256 校验失败，请重新下载。")
            checkActive()
            return Files.move(temp, target, ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temp)
        }
    }

    // Best effort on the download worker. Another instance may be using a cached installer.
    private fun cleanCache(directory: Path) {
        val now = Instant.now()
        val partialCutoff = now.minus(Duration.ofHours(24))
        val packageCutoff = now.minus(Duration.ofDays(30))
        runCatching {
            val root = Files.readAttributes(directory, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
            if (!root.isDirectory || root.isSymbolicLink || root.isOther) return
            Files.newDirectoryStream(directory).use { files ->
                for (file in files) {
                    if (Thread.currentThread().isInterrupted) return
                    val name = file.fileName.toString()
                    val cutoff = if (partialName.matches(name)) partialCutoff else {
                        val version = packageName.matchEntire(name)?.groupValues?.get(1) ?: continue
                        if (!DesktopUpdates.newer(DesktopUpdates.current, version)) continue
                        packageCutoff
                    }
                    runCatching<Unit> {
                        val attrs = Files.readAttributes(file, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
                        if (attrs.isRegularFile && !attrs.isSymbolicLink && !attrs.isOther &&
                            attrs.lastModifiedTime().toInstant().isBefore(cutoff)) {
                            Files.deleteIfExists(file)
                        }
                    }
                }
            }
        }
    }

    private fun save(asset: WindowsAsset, temp: Path, input: InputStream, progress: (Long, Long) -> Unit) {
        // JDK 17's HTTP input stream can swallow interrupts on a stalled read. An interruptible
        // channel closes the stream on cancellation. The request timeout only covers headers.
        val start = System.nanoTime()
        val lastRead = AtomicLong(start)
        val deadline = timer.scheduleWithFixedDelay({
            val now = System.nanoTime()
            if (now - lastRead.get() > TimeUnit.SECONDS.toNanos(45) || now - start > TimeUnit.MINUTES.toNanos(15)) {
                input.close()
            }
        }, 1, 1, TimeUnit.SECONDS)
        try {
            val channel = Channels.newChannel(input)
            val buffer = ByteBuffer.allocate(64 * 1024)
            var received = 0L
            FileChannel.open(temp, WRITE, NOFOLLOW_LINKS).use { output ->
                while (true) {
                    checkActive()
                    val count = channel.read(buffer)
                    if (count < 0) break
                    lastRead.set(System.nanoTime())
                    received += count
                    if (received > asset.size) throw IOException("更新包超过发布大小，下载已停止。")
                    buffer.flip()
                    while (buffer.hasRemaining()) output.write(buffer)
                    buffer.clear()
                    progress(received, asset.size)
                }
                if (received != asset.size) throw IOException("更新包下载不完整，请重试。")
                output.force(true)
            }
        } finally {
            deadline.cancel(false)
        }
    }

    /** Recheck immediately before the user opens an already downloaded file. */
    fun verify(asset: WindowsAsset, file: Path) {
        if (!canDownload(asset) || file.fileName.toString() != asset.name || !matches(asset, file)) {
            throw IOException("更新包已变化或校验失败，请重新下载。")
        }
    }

    private fun matches(asset: WindowsAsset, file: Path): Boolean {
        checkActive()
        if (!Files.isRegularFile(file, NOFOLLOW_LINKS) || Files.size(file) != asset.size) return false
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        var size = 0L
        Files.newInputStream(file, NOFOLLOW_LINKS).use { input ->
            while (true) {
                checkActive()
                val count = input.read(buffer)
                if (count < 0) break
                size += count
                if (size > asset.size) return false
                digest.update(buffer, 0, count)
            }
        }
        return size == asset.size && HexFormat.of().formatHex(digest.digest()).equals(asset.sha256, true)
    }

    private fun checkActive() {
        if (Thread.currentThread().isInterrupted) throw CancellationException("已取消下载。")
    }
}
