package com.lianwenqi.app.update

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.ZipFile

/** Only complete, verified downloads are published with an .apk extension. */
internal object UpdateDownloadFiles {
    fun requestKey(info: UpdateInfo): String = sha256(
        "${info.versionName}\n${info.apkUrl}\n${info.apkSizeBytes}\n${info.apkSha256.orEmpty()}"
            .toByteArray(Charsets.UTF_8)
    )

    fun safeApkName(name: String): String {
        val stem = name.replace(Regex("(?i)\\.apk$"), "")
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .trim('.', '_', '-')
            .take(64)
            .trimEnd('.', '_', '-')
            .ifBlank { "lianwenlu-update" }
        return "$stem.apk"
    }

    fun apkFileName(info: UpdateInfo): String =
        "${safeApkName(info.apkName).removeSuffix(".apk")}-${requestKey(info).take(16)}.apk"

    /** The caller owns [input]. [checkActive] must throw when its download has been cancelled. */
    fun writeVerified(
        directory: File,
        fileName: String,
        input: InputStream,
        responseLength: Long,
        expectedLength: Long,
        expectedSha256: String?,
        checkActive: () -> Unit,
        onProgress: (Long, Long) -> Unit,
        verifyPackage: (File) -> Unit
    ): File {
        if (fileName != File(fileName).name || !fileName.endsWith(".apk") ||
            fileName.contains('/') || fileName.contains('\\')
        ) throw IOException("安装包文件名无效")
        if (expectedLength < 0L) throw IOException("安装包大小无效")
        val checksum = expectedSha256?.lowercase()?.also {
            if (!it.matches(Regex("[0-9a-f]{64}"))) throw IOException("安装包校验信息无效")
        }
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("无法创建更新目录")
        val target = File(directory, fileName)
        if (target.canonicalFile.parentFile != directory.canonicalFile) {
            throw IOException("安装包文件路径无效")
        }
        return com.lianwenqi.app.data.storage.StorageFileSafety.withProtectedFile(target) {
            // A failed replacement must never leave an older file under this download's final name.
            if (target.exists() && !target.delete()) throw IOException("无法替换旧安装包")
            // Register protection before the .part file appears so cleanup cannot race creation.
            val temporary = File(directory, ".update-${java.util.UUID.randomUUID()}.part")
            com.lianwenqi.app.data.storage.StorageFileSafety.withProtectedFile(temporary) {
                var published = false
                try {
                    checkActive()
                    if (responseLength == 0L) throw IOException("下载失败：安装包为空")
                    if (responseLength > 0L && expectedLength > 0L && responseLength != expectedLength) {
                        throw IOException("下载失败：安装包大小与发布信息不符")
                    }
                    val total = expectedLength.takeIf { it > 0L } ?: responseLength.coerceAtLeast(0L)
                    val digest = MessageDigest.getInstance("SHA-256")
                    var downloaded = 0L
                    onProgress(0L, total)
                    FileOutputStream(temporary).use { output ->
                        val buffer = ByteArray(32 * 1024)
                        while (true) {
                            checkActive()
                            val count = input.read(buffer)
                            checkActive()
                            if (count < 0) break
                            if (count == 0) continue
                            downloaded += count
                            if ((responseLength > 0L && downloaded > responseLength) ||
                                (expectedLength > 0L && downloaded > expectedLength)
                            ) throw IOException("下载失败：安装包大小异常")
                            output.write(buffer, 0, count)
                            digest.update(buffer, 0, count)
                            onProgress(downloaded, total)
                        }
                        output.flush()
                        output.fd.sync()
                    }
                    if (downloaded == 0L ||
                        (responseLength > 0L && downloaded != responseLength) ||
                        (expectedLength > 0L && downloaded != expectedLength)
                    ) throw IOException("下载未完成，请重试")
                    if (checksum != null && digest.digest().toHex() != checksum) {
                        throw IOException("安装包 SHA-256 校验失败，请重试")
                    }
                    verifyZip(temporary, checkActive)
                    verifyPackage(temporary)
                    checkActive()
                    if (!temporary.renameTo(target)) throw IOException("无法保存完整安装包")
                    checkActive()
                    published = true
                    target
                } finally {
                    temporary.delete()
                    if (!published) target.delete()
                }
            }
        }
    }

    private fun verifyZip(file: File, checkActive: () -> Unit) {
        // Reading every entry also detects CRC errors, including chunked/truncated HTTP bodies.
        ZipFile(file).use { zip ->
            val manifest = zip.getEntry("AndroidManifest.xml")
            if (manifest == null || manifest.isDirectory || manifest.size <= 0L) {
                throw IOException("下载内容不是有效的 Android 安装包")
            }
            val entries = zip.entries()
            val buffer = ByteArray(32 * 1024)
            var expandedBytes = 0L
            while (entries.hasMoreElements()) {
                checkActive()
                val entry = entries.nextElement()
                if (entry.isDirectory) continue
                val crc = CRC32()
                var size = 0L
                zip.getInputStream(entry).use { stream ->
                    while (true) {
                        checkActive()
                        val count = stream.read(buffer)
                        if (count < 0) break
                        if (count == 0) continue
                        size += count
                        expandedBytes += count
                        // Do not spend unbounded CPU/disk time validating a malicious zip bomb.
                        if (expandedBytes > 4L * 1024 * 1024 * 1024) {
                            throw IOException("安装包解压大小异常")
                        }
                        crc.update(buffer, 0, count)
                    }
                }
                if (size != entry.size || crc.value != entry.crc) {
                    throw IOException("安装包内容校验失败，请重试")
                }
            }
        }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).toHex()

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it.toInt() and 0xff) }
}
