package com.lianwenqi.desktop

import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.security.MessageDigest
import java.time.Duration
import java.time.Instant
import java.util.HexFormat
import java.util.concurrent.CancellationException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopUpdateDownloadTest {
    @get:Rule val temp = TemporaryFolder()
    private val dir get() = temp.root.toPath()
    private val bytes = ByteArray(128 * 1024 + 7) { it.toByte() }
    private val name = "Lianwenlu-1.2.3-Windows.exe"
    private val base = "https://github.com/Twoforan/lianwenlu/releases/download/"
    private val asset = WindowsAsset(name = name, version = "1.2.3", url = URI.create(base + "v5.2.0/" + name),
        size = bytes.size.toLong(), sha256 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)))
    private val download = DesktopUpdateDownload

    @Test fun onlyOfficialPackageNamesWithCompleteMetadataAreDownloadable() {
        val zip = name.replace(".exe", ".zip")
        assertTrue(download.canDownload(asset.copy(name = zip, url = URI.create(base + "v5.2.0/" + zip))))
        val urls = listOf(base + name, base + "../" + name, base + "v1/sub/" + name, base + "v1/other.exe",
            base + "v1/" + name + "?x=1", asset.url.toString().replace("https:", "http:"),
            asset.url.toString().replace("Twoforan", "other"), asset.url.toString().replace("github.com", "github.com.example"))
        val invalid = urls.map { asset.copy(url = URI.create(it)) } + listOf(asset.copy(name = "../" + name),
            asset.copy(version = "1.2.2"), asset.copy(sha256 = null), asset.copy(sha256 = "g".repeat(64)),
            asset.copy(sha256 = "a".repeat(63)), asset.copy(size = 0), asset.copy(size = Long.MAX_VALUE))
        for (item in invalid) {
            assertFalse(download.canDownload(item))
            assertThrows(IllegalArgumentException::class.java) { download.downloadFrom(item, dir, { _, _ -> }) { error("network") } }
        }
        assertTrue(temp.root.listFiles()!!.isEmpty())
    }

    @Test fun redirectsOnlyAllowHttpsGitHubAssetHosts() {
        val url = "https://release-assets.githubusercontent.com/github-production-release-asset/123?sig=example"
        assertEquals(URI.create(url), download.redirect(url))
        for (invalid in listOf("", "file:///local", url.replace("https:", "http:"), url.replace(".com/", ".com.evil/"),
            url.replace(".com/", ".com:444/"), url.replace(".com/", ".com@example.org/"))) {
            assertThrows(IllegalArgumentException::class.java) { download.redirect(invalid) }
        }
    }

    @Test fun downloadedPackageIsVerifiedBeforeReuseAndBeforeOpening() {
        val seen = mutableListOf<Long>()
        val file = download.downloadFrom(asset, dir, { count, total ->
            assertEquals(asset.size, total)
            assertFalse(Files.exists(dir.resolve(name)))
            seen += count
        }) { bytes.inputStream() }
        assertEquals(0L, seen.first())
        assertEquals(asset.size, seen.last())
        assertEquals(seen.sorted(), seen)
        assertArrayEquals(bytes, Files.readAllBytes(file))
        assertEquals(file, download.downloadFrom(asset, dir, { _, _ -> }) { error("cache missed") })
        download.verify(asset, file)
        Files.write(file, ByteArray(bytes.size))
        assertThrows(IOException::class.java) { download.verify(asset, file) }
        assertEquals(file, download.downloadFrom(asset, dir, { _, _ -> }) { bytes.inputStream() })
        download.verify(asset, file)
        assertEquals(name, temp.root.listFiles()!!.single().name)
    }

    @Test fun partialOversizedOrWrongDigestLeavesNoPackage() {
        for (body in listOf(bytes.copyOf(bytes.size - 1), bytes + 1.toByte(), ByteArray(bytes.size))) {
            assertThrows(IOException::class.java) {
                download.downloadFrom(asset, dir, { _, _ -> }) { body.inputStream() }
            }
            assertTrue(temp.root.listFiles()!!.isEmpty())
        }
    }

    @Test fun cancellingDuringProgressCleansThePartialFile() {
        assertThrows(CancellationException::class.java) {
            download.downloadFrom(asset, dir, { count, _ -> if (count > 0) throw CancellationException() }) { bytes.inputStream() }
        }
        assertTrue(temp.root.listFiles()!!.isEmpty())
    }

    @Test fun beforeDownloadOnlyExpiredOwnedPartialsAndOlderWindowsPackagesAreRemoved() {
        val cache = Files.createDirectory(dir.resolve("updates"))
        val now = Instant.now()
        fun aged(file: Path, age: Duration = Duration.ofDays(31)): Path =
            Files.setLastModifiedTime(Files.createFile(file), FileTime.from(now.minus(age)))
        val expired = listOf(
            aged(cache.resolve(".update-18883456789012345678.part"), Duration.ofHours(25)),
            aged(cache.resolve("Lianwenlu-0.0.1-Windows.zip")),
            aged(cache.resolve("Lianwenlu-0.0.2-Windows.exe"))
        )
        val current = DesktopUpdates.current
        val keep = listOf(
            aged(cache.resolve(".update-333.part"), Duration.ofHours(23)),
            aged(cache.resolve("Lianwenlu-0.0.3-Windows.exe"), Duration.ofDays(29)),
            aged(cache.resolve("Lianwenlu-$current-Windows.exe")),
            aged(cache.resolve("Lianwenlu-999999999.0.0-Windows.zip")),
            aged(cache.resolve("Lianwenlu-0.0.1-Windows.zip.sha256")),
            aged(cache.resolve("Lianwenlu-0.0.1-Android.apk")),
            aged(cache.resolve(".update-backup.part")),
            aged(cache.resolve(".update-45.part.bak")),
            aged(dir.resolve(".update-123.part")),
            aged(Files.createDirectory(cache.resolve("nested")).resolve(".update-555.part")),
            Files.setLastModifiedTime(Files.createDirectory(cache.resolve(".update-999.part")),
                FileTime.from(now.minus(Duration.ofDays(31))))
        )
        // Windows may not allow unprivileged symlink creation.
        val link = runCatching { Files.createSymbolicLink(cache.resolve(".update-77.part"), dir.resolve(".update-123.part")) }
            .getOrNull()
        val file = download.downloadFrom(asset, cache, { _, _ -> }) {
            expired.forEach { assertTrue(it.toString(), Files.notExists(it)) }
            bytes.inputStream()
        }
        download.verify(asset, file)
        keep.forEach { assertTrue(it.toString(), Files.exists(it)) }
        if (link != null) assertTrue(Files.isSymbolicLink(link))
    }

    @Test fun interruptClosesEvenAStalledHttpStream() {
        val started = CountDownLatch(1)
        val closed = CountDownLatch(1)
        val input = object : InputStream() {
            override fun read(): Int {
                started.countDown()
                while (true) {
                    try { if (closed.await(5, TimeUnit.SECONDS)) return -1 else error("Stalled") }
                    catch (_: InterruptedException) { /* Simulate the JDK 17 HTTP stream. */ }
                }
            }
            override fun close() { closed.countDown() }
        }
        val worker = Thread { runCatching { download.downloadFrom(asset, dir, { _, _ -> }) { input } } }
        worker.start()
        try {
            assertTrue(started.await(5, TimeUnit.SECONDS))
            worker.interrupt()
            worker.join(3000)
            assertFalse(worker.isAlive)
            assertEquals(0L, closed.count)
            assertTrue(temp.root.listFiles()!!.isEmpty())
        } finally {
            input.close()
            worker.join(2000)
        }
    }
}
