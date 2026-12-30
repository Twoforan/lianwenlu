package com.lianwenqi.app.data.storage

import android.content.Context
import android.content.ContextWrapper
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabase.CursorFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.data.AppDatabase
import com.lianwenqi.app.data.AttachmentStore
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.ChatMessage
import com.lianwenqi.app.data.entity.ChatRole
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.file.Files
import java.util.UUID

/** Device-side contract checks for SQLite accounting and fail-closed attachment reclamation. */
@RunWith(AndroidJUnit4::class)
class StorageRepositoryTest {
    private lateinit var root: File
    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var repository: StorageRepository

    @Before
    fun setUp() {
        root = Files.createTempDirectory("storage-repository-test").toFile()
        context = IsolatedContext(ApplicationProvider.getApplicationContext(), root)
        database = Room.databaseBuilder(context, AppDatabase::class.java, "storage-test.db")
            .allowMainThreadQueries()
            .build()
        repository = StorageRepository(context, database)
    }

    @After
    fun tearDown() {
        database.close()
        root.deleteRecursively()
    }

    @Test
    fun scanSeparatesDatabasePhysicalBytesFromUtf8LogicalTextEstimates() = runBlocking {
        val bookId = database.bookDao().insert(Book(title = "Storage test"))
        val marker = "长正文logical-bytes-测试"
        database.chapterDao().insert(Chapter(bookId = bookId, title = "Chapter", content = marker))

        val snapshot = repository.scan()

        assertTrue(snapshot.databasePhysicalBytes != null && snapshot.databasePhysicalBytes!! > 0L)
        assertTrue(snapshot.totalPhysicalBytes != null && snapshot.totalPhysicalBytes!! >= snapshot.databasePhysicalBytes!!)
        val creationLogical = snapshot.categories.single {
            it.category == StorageCategory.CREATION_DATA
        }.logicalBytes
        assertTrue("SQLite UTF-8 byte estimate should include chapter content", creationLogical != null && creationLogical >= marker.toByteArray(Charsets.UTF_8).size)
        assertEquals(6, snapshot.categories.size)
    }

    @Test
    fun freshTemporaryFilesCanBePreviewedAndDeletedImmediately() = runBlocking {
        val candidates = listOf(
            storedFile(context.cacheDir, "exports/book.txt"),
            storedFile(context.cacheDir, "exports/shared-page.pdf"),
            storedFile(context.cacheDir, "exports/backup.zip"),
            storedFile(context.cacheDir, "style_samples/sample.txt"),
            storedFile(context.cacheDir, "processing.tmp"),
            storedFile(context.filesDir, "updates/download.part")
        )
        // A clock adjustment must not reintroduce a waiting period for temporary files.
        check(candidates.last().setLastModified(System.currentTimeMillis() + 60_000L))
        val preserved = listOf(
            storedFile(context.cacheDir, "saved-backup.zip"),
            storedFile(context.cacheDir, "style_distillation/task.txt"),
            storedFile(context.filesDir, "updates/ready-update.apk"),
            storedFile(context.filesDir, "attachments/fresh.txt"),
            storedFile(context.filesDir, "chapter.tmp"),
            storedFile(context.noBackupFilesDir, "style_distillation/source.tmp")
        )
        val expectedBytes = candidates.sumOf { it.length() }

        val preview = repository.previewTemporaryCleanup()
        assertTrue(preview.isPreview)
        assertEquals(candidates.size, preview.candidateCount)
        assertEquals(expectedBytes, preview.candidateBytes)
        assertTrue("Preview must leave all files intact", (candidates + preserved).all { it.exists() })

        val result = repository.cleanTemporaryFiles()
        assertFalse(result.isPreview)
        assertEquals(candidates.size, result.deletedCount)
        assertEquals(expectedBytes, result.freedBytes)
        assertEquals(0, result.failedCount)
        assertTrue("Fresh temporary files must be removed immediately", candidates.none { it.exists() })
        assertTrue("User data and completed APKs must remain intact", preserved.all { it.exists() })
    }

    @Test
    fun temporaryCleanupRetainsProcessProtectedFiles() = runBlocking {
        val retained = storedFile(context.cacheDir, "retained.tmp")
        val heldDirectory = File(context.cacheDir, "exports/in-use").apply { mkdirs() }
        val retainedExport = storedFile(heldDirectory, "book.txt")
        StorageFileSafety.retainForProcess(retained)
        StorageFileSafety.retainDirectoryForProcess(heldDirectory)
        val removable = storedFile(context.cacheDir, "removable.part")

        val preview = repository.previewTemporaryCleanup()
        assertEquals(1, preview.candidateCount)
        val result = repository.cleanTemporaryFiles()
        assertEquals(1, result.deletedCount)
        assertFalse(removable.exists())
        assertTrue(retained.exists())
        assertTrue(retainedExport.exists())
    }

    @Test
    fun installedApkCopiesCountAsTemporaryAndCanBeCleanedFromBothDownloadLocations() = runBlocking {
        val installedApk = File(context.applicationInfo.sourceDir)
        val copies = listOf(
            copyApk(installedApk, context.filesDir, "updates/current.apk"),
            copyApk(installedApk, context.cacheDir, "exports/legacy.apk")
        )
        check(copies.first().setLastModified(System.currentTimeMillis() + 60_000L))
        val corrupt = storedFile(context.filesDir, "updates/unreadable.apk")
        val foreign = copyApk(
            File(InstrumentationRegistry.getInstrumentation().context.applicationInfo.sourceDir),
            context.filesDir, "updates/other-application.apk"
        )
        val unrelated = copyApk(installedApk, context.filesDir, "attachments/keep.apk")
        val expectedBytes = copies.sumOf { it.length() }
        val temporaryBefore = repository.scan().categories.single {
            it.category == StorageCategory.TEMPORARY_FILES
        }.physicalBytes
        assertEquals(expectedBytes + corrupt.length() + foreign.length(), temporaryBefore)

        val preview = repository.previewTemporaryCleanup()
        assertEquals(2, preview.candidateCount)
        assertEquals(expectedBytes, preview.candidateBytes)
        assertTrue(copies.all { it.exists() })

        val result = repository.cleanTemporaryFiles()
        assertEquals(2, result.deletedCount)
        assertEquals(expectedBytes, result.freedBytes)
        assertEquals(0, result.failedCount)
        assertTrue(copies.none { it.exists() })
        assertTrue(listOf(corrupt, foreign, unrelated, installedApk).all { it.exists() })
        val temporaryAfter = repository.scan().categories.single {
            it.category == StorageCategory.TEMPORARY_FILES
        }.physicalBytes
        assertEquals(temporaryBefore!! - expectedBytes, temporaryAfter)
    }

    @Test
    fun activeCompleteApkIsKeptUntilTheSuspendingDownloadHandoffFinishes() = runBlocking {
        val apk = copyApk(File(context.applicationInfo.sourceDir), context.filesDir, "updates/in-use.apk")
        StorageFileSafety.withProtectedFileSuspending(apk) {
            kotlinx.coroutines.yield()
            assertEquals(0, repository.previewTemporaryCleanup().candidateCount)
            assertEquals(0, repository.cleanTemporaryFiles().deletedCount)
            assertTrue(apk.exists())
        }
        assertEquals(1, repository.previewTemporaryCleanup().candidateCount)
        assertEquals(1, repository.cleanTemporaryFiles().deletedCount)
        assertFalse(apk.exists())
    }

    @Test
    fun apkOutsideTheDownloadLocationsAndLinkedFilesRemainIntact() = runBlocking {
        val installedApk = File(context.applicationInfo.sourceDir)
        val preserved = listOf(
            copyApk(installedApk, context.cacheDir, "other.apk"),
            copyApk(installedApk, context.cacheDir, "exports/nested/other.apk"),
            copyApk(installedApk, context.filesDir, "updates-elsewhere/other.apk")
        )
        val link = File(context.filesDir, "updates/link.apk").apply { parentFile!!.mkdirs() }
        Files.createSymbolicLink(link.toPath(), preserved.first().toPath())
        assertEquals(0, repository.previewTemporaryCleanup().candidateCount)
        assertEquals(0, repository.cleanTemporaryFiles().deletedCount)
        assertTrue(preserved.all { it.exists() })
        assertTrue(Files.isSymbolicLink(link.toPath()))
    }

    @Test
    fun cleanupDeletesOnlyOldUnreferencedAttachmentAndReportsActualBytes() = runBlocking {
        val file = staleAttachment("orphan-${UUID.randomUUID()}.txt", "orphan attachment bytes")
        val fresh = storedFile(context.filesDir, "attachments/fresh.txt")
        val preview = repository.previewOrphanAttachmentCleanup()
        assertTrue(preview.isPreview)
        assertTrue(preview.candidateCount >= 1)
        assertTrue(preview.candidateBytes >= file.length())

        val result = repository.cleanOrphanAttachments()

        assertFalse(result.isPreview)
        assertTrue(result.deletedCount >= 1)
        assertTrue(result.freedBytes >= "orphan attachment bytes".toByteArray().size)
        assertFalse(file.exists())
        assertTrue("The attachment retention period must remain unchanged", fresh.exists())
    }

    @Test
    fun referencedAndMalformedAttachmentRowsAreNeverReclaimed() = runBlocking {
        val referenced = staleAttachment("引用-${UUID.randomUUID()}.txt", "referenced")
        val encoded = AttachmentStore(context).encode(
            listOf(com.lianwenqi.app.data.ChatAttachment(type = "file", name = "kept", path = referenced.absolutePath))
        )
        database.chatDao().insertMessage(
            ChatMessage(sessionId = 1L, role = ChatRole.USER, content = "has attachment", attachments = unicodeEscapeJson(encoded))
        )

        val referencedResult = repository.cleanOrphanAttachments()
        assertTrue(referenced.exists())
        assertEquals(0, referencedResult.deletedCount)

        val malformed = staleAttachment("malformed-${UUID.randomUUID()}.txt", "keep on parse failure")
        database.chatDao().insertMessage(
            ChatMessage(sessionId = 2L, role = ChatRole.USER, content = "invalid attachment json", attachments = "not-json")
        )
        val failClosed = repository.cleanOrphanAttachments()
        assertTrue(malformed.exists())
        assertEquals(0, failClosed.deletedCount)
        assertTrue(failClosed.warnings.isNotEmpty())
    }

    private fun copyApk(source: File, directory: File, relativePath: String): File =
        File(directory, relativePath).apply {
            check(parentFile?.isDirectory == true || parentFile?.mkdirs() == true)
            source.copyTo(this)
        }

    private fun storedFile(directory: File, relativePath: String): File =
        File(directory, relativePath).apply {
            check(parentFile?.isDirectory == true || parentFile?.mkdirs() == true)
            writeText("fixture:$relativePath")
        }

    private fun staleAttachment(name: String, content: String): File {
        val directory = File(context.filesDir, StorageRepository.ATTACHMENTS_DIRECTORY).apply { mkdirs() }
        return File(directory, name).apply {
            writeText(content)
            check(setLastModified(System.currentTimeMillis() - 2L * 24 * 60 * 60 * 1000))
        }
    }

    private fun unicodeEscapeJson(json: String): String = buildString {
        json.forEach { char ->
            if (char.code > 0x7f) {
                append("\\u").append(char.code.toString(16).padStart(4, '0'))
            } else {
                append(char)
            }
        }
    }

    private class IsolatedContext(base: Context, private val root: File) : ContextWrapper(base) {
        override fun getApplicationContext(): Context = this
        override fun getFilesDir(): File = directory("files")
        override fun getNoBackupFilesDir(): File = directory("no-backup")
        override fun getCacheDir(): File = directory("cache")
        override fun getCodeCacheDir(): File = directory("code-cache")
        override fun getExternalCacheDir(): File = directory("external-cache")
        override fun getExternalFilesDir(type: String?): File = directory("external-files")
        override fun getDatabasePath(name: String): File = File(directory("databases"), name)

        override fun openOrCreateDatabase(name: String, mode: Int, factory: CursorFactory?): SQLiteDatabase =
            openOrCreateDatabase(name, mode, factory, null)

        override fun openOrCreateDatabase(
            name: String,
            mode: Int,
            factory: CursorFactory?,
            errorHandler: DatabaseErrorHandler?
        ): SQLiteDatabase {
            val path = getDatabasePath(name)
            path.parentFile?.mkdirs()
            return SQLiteDatabase.openDatabase(
                path.absolutePath,
                factory,
                mode or SQLiteDatabase.CREATE_IF_NECESSARY,
                errorHandler
            )
        }

        private fun directory(name: String): File = File(root, name).apply { mkdirs() }
    }
}
