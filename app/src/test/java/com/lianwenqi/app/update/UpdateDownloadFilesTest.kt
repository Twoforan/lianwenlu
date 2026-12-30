package com.lianwenqi.app.update

import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class UpdateDownloadFilesTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test fun remoteFileNamesCannotEscapeUpdateDirectory() {
        listOf("../../evil.apk", "..\\..\\evil.apk", "/tmp/evil.apk", ".apk", "\u0000bad.apk", "a".repeat(300)).forEach {
            val name = UpdateDownloadFiles.safeApkName(it)
            assertTrue(name.matches(Regex("[A-Za-z0-9][A-Za-z0-9._-]*\\.apk")))
            assertFalse(name.contains('/'))
            assertFalse(name.contains('\\'))
            assertTrue(name.length <= 68)
        }
    }

    @Test fun differentReleaseRequestsDoNotShareAnArtifactName() {
        val first = info("https://example.com/one.apk")
        val second = info("https://example.com/two.apk")
        assertFalse(UpdateDownloadFiles.apkFileName(first) == UpdateDownloadFiles.apkFileName(second))
        assertEquals(UpdateDownloadFiles.apkFileName(first), UpdateDownloadFiles.apkFileName(first.copy()))
    }

    @Test fun completeDownloadIsVerifiedBeforePublishing() {
        val bytes = apkBytes()
        var verified = false
        val progress = mutableListOf<Pair<Long, Long>>()
        val file = write(bytes, sha256 = sha256(bytes), progress = { read, total -> progress += read to total }) {
            assertTrue(it.name.endsWith(".part"))
            assertFalse(File(temporaryFolder.root, "update.apk").exists())
            verified = true
        }
        assertTrue(verified)
        assertTrue(file.name.endsWith(".apk"))
        assertTrue(file.readBytes().contentEquals(bytes))
        assertEquals(bytes.size.toLong() to bytes.size.toLong(), progress.last())
        assertEquals(listOf("update.apk"), temporaryFolder.root.list()!!.toList())
    }

    @Test fun activeDownloadAndVerificationCannotBeDeletedByStorageCleanup() {
        val temporaryFiles = mutableSetOf<File>()
        var checkedWhileWriting = false
        val bytes = apkBytes()
        val file = write(bytes, progress = { read, _ ->
            val target = File(temporaryFolder.root, "update.apk")
            assertTrue(com.lianwenqi.app.data.storage.StorageFileSafety.isProtectedForProcess(target))
            org.junit.Assert.assertNull(com.lianwenqi.app.data.storage.StorageFileSafety.whileUnprotected(target) { true })
            if (read > 0L) {
                val temporary = temporaryFolder.root.listFiles()!!.single { it.name.endsWith(".part") }
                temporaryFiles += temporary
                assertTrue(temporary.length() > 0L)
                assertTrue(com.lianwenqi.app.data.storage.StorageFileSafety.isProtectedForProcess(temporary))
                org.junit.Assert.assertNull(com.lianwenqi.app.data.storage.StorageFileSafety.whileUnprotected(temporary) {
                    temporary.delete()
                })
                assertTrue(temporary.exists())
                checkedWhileWriting = true
            }
        }) { temporary ->
            val target = File(temporaryFolder.root, "update.apk")
            assertTrue(com.lianwenqi.app.data.storage.StorageFileSafety.isProtectedForProcess(target))
            temporaryFiles += temporary
            assertTrue(com.lianwenqi.app.data.storage.StorageFileSafety.isProtectedForProcess(temporary))
            org.junit.Assert.assertNull(com.lianwenqi.app.data.storage.StorageFileSafety.whileUnprotected(temporary) {
                temporary.delete()
            })
        }
        assertTrue(checkedWhileWriting)
        assertFalse(com.lianwenqi.app.data.storage.StorageFileSafety.isProtectedForProcess(file))
        assertTrue(file.readBytes().contentEquals(bytes))
        temporaryFiles.forEach { temporary ->
            assertFalse(com.lianwenqi.app.data.storage.StorageFileSafety.isProtectedForProcess(temporary))
        }
    }

    @Test fun failedVerificationReleasesTemporaryFileProtection() {
        var inspected: File? = null
        failsCleanly {
            write(apkBytes()) { temporary ->
                inspected = temporary
                assertTrue(com.lianwenqi.app.data.storage.StorageFileSafety.isProtectedForProcess(temporary))
                throw IOException("fixture: verification rejected")
            }
        }
        val temporary = requireNotNull(inspected)
        assertFalse(temporary.exists())
        assertFalse(com.lianwenqi.app.data.storage.StorageFileSafety.isProtectedForProcess(temporary))
        assertFalse(com.lianwenqi.app.data.storage.StorageFileSafety.isProtectedForProcess(
            File(temporaryFolder.root, "update.apk")))
    }

    @Test fun chunkedDownloadStillVerifiesZipAndPackage() {
        val bytes = apkBytes()
        var verified = false
        val file = write(bytes, responseLength = -1L, expectedLength = 0L) { verified = true }
        assertTrue(verified)
        assertEquals(bytes.size.toLong(), file.length())
    }

    @Test fun truncatedBodyNeverLeavesAnApkOrTemporaryFile() {
        val bytes = apkBytes()
        failsCleanly { write(bytes.copyOf(bytes.size - 9), responseLength = bytes.size.toLong()) }
    }

    @Test fun releaseSizeMismatchNeverLeavesAnApk() {
        val bytes = apkBytes()
        failsCleanly { write(bytes, expectedLength = bytes.size + 1L) }
    }

    @Test fun checksumMismatchNeverLeavesAnApk() {
        failsCleanly { write(apkBytes(), sha256 = "0".repeat(64)) }
    }

    @Test fun zipCrcCorruptionIsRejectedWithoutHttpLengthOrDigest() {
        val bytes = apkBytes(stored = true)
        val text = "manifest-payload".toByteArray()
        val at = bytes.indices.first { index ->
            index + text.size <= bytes.size && bytes.copyOfRange(index, index + text.size).contentEquals(text)
        }
        bytes[at] = (bytes[at].toInt() xor 0x20).toByte()
        failsCleanly { write(bytes, responseLength = -1L, expectedLength = 0L) }
    }

    @Test fun htmlErrorPageCannotBecomeAnApk() {
        failsCleanly { write("<html>server error</html>".toByteArray(), responseLength = -1L, expectedLength = 0L) }
    }

    @Test fun zipWithoutAndroidManifestIsRejected() {
        failsCleanly { write(apkBytes(includeManifest = false)) }
    }

    @Test fun packageOrSignatureVerificationFailureRemovesCompleteDownload() {
        failsCleanly { write(apkBytes()) { throw IOException("different package or signer") } }
    }

    @Test fun cancellationCleansPartialDownloadAndDoesNotPublishApk() {
        var cancelled = false
        try {
            write(apkBytes(), checkActive = { if (cancelled) throw CancellationException("cancelled") },
                progress = { read, _ -> if (read > 0L) cancelled = true })
            fail("Expected cancellation")
        } catch (_: CancellationException) {
            assertTrue(temporaryFolder.root.listFiles().orEmpty().isEmpty())
        }
    }

    @Test fun cancellationDuringVerificationDoesNotPublishApk() {
        var cancelled = false
        try {
            write(apkBytes(), checkActive = { if (cancelled) throw CancellationException("cancelled") }) {
                cancelled = true
            }
            fail("Expected cancellation")
        } catch (_: CancellationException) {
            assertTrue(temporaryFolder.root.listFiles().orEmpty().isEmpty())
        }
    }

    @Test fun unsafeDestinationCannotWriteOutsideDirectory() {
        failsCleanly {
            UpdateDownloadFiles.writeVerified(temporaryFolder.root, "../outside.apk", ByteArrayInputStream(apkBytes()),
                -1L, 0L, null, {}, { _, _ -> }, {})
        }
    }

    private fun write(
        bytes: ByteArray,
        responseLength: Long = bytes.size.toLong(),
        expectedLength: Long = 0L,
        sha256: String? = null,
        checkActive: () -> Unit = {},
        progress: (Long, Long) -> Unit = { _, _ -> },
        verify: (File) -> Unit = {}
    ): File = ByteArrayInputStream(bytes).use { input ->
        UpdateDownloadFiles.writeVerified(temporaryFolder.root, "update.apk", input,
            responseLength, expectedLength, sha256, checkActive, progress, verify)
    }

    private fun failsCleanly(block: () -> Unit) {
        try {
            block()
            fail("Expected invalid download to fail")
        } catch (_: IOException) {
            assertTrue("Failed downloads must leave no file", temporaryFolder.root.listFiles().orEmpty().isEmpty())
        }
    }

    private fun info(url: String) = UpdateInfo("9.0", "", "", url, "../../release.apk")

    private fun apkBytes(includeManifest: Boolean = true, stored: Boolean = false): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            val content = "manifest-payload".toByteArray()
            val entry = ZipEntry(if (includeManifest) "AndroidManifest.xml" else "not-a-manifest.txt")
            if (stored) {
                entry.method = ZipEntry.STORED
                entry.size = content.size.toLong()
                entry.crc = java.util.zip.CRC32().apply { update(content) }.value
            }
            zip.putNextEntry(entry)
            zip.write(content)
            zip.closeEntry()
        }
        return output.toByteArray()
    }

    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it.toInt() and 0xff) }
}
