package com.lianwenqi.app.data.storage

import android.content.Context
import android.content.ContextWrapper
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabase.CursorFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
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
    fun cleanupDeletesOnlyOldUnreferencedAttachmentAndReportsActualBytes() = runBlocking {
        val file = staleAttachment("orphan-${UUID.randomUUID()}.txt", "orphan attachment bytes")
        val preview = repository.previewOrphanAttachmentCleanup()
        assertTrue(preview.isPreview)
        assertTrue(preview.candidateCount >= 1)
        assertTrue(preview.candidateBytes >= file.length())

        val result = repository.cleanOrphanAttachments()

        assertFalse(result.isPreview)
        assertTrue(result.deletedCount >= 1)
        assertTrue(result.freedBytes >= "orphan attachment bytes".toByteArray().size)
        assertFalse(file.exists())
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
