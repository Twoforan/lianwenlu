package com.lianwenqi.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.creativepersona.data.removePersonaTablesForPre41Fixture
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.Provider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Room regression tests for the per-book AI-model binding. */
@RunWith(AndroidJUnit4::class)
class BookAiModelBindingTest {
    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var bookRepository: BookRepository
    private lateinit var configRepository: ConfigRepository
    private lateinit var prefs: Prefs
    private var previousActiveModelId = 0L
    private val migrationDbName = "book-ai-model-migration-37-38.db"

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        prefs = Prefs(context)
        previousActiveModelId = prefs.activeModelId.first()
        // The real ConfigRepository clears the selected global model when its id is deleted.
        prefs.setActiveModelId(0L)
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        bookRepository = BookRepository(db)
        configRepository = ConfigRepository(db, prefs = prefs)
    }

    @After
    fun tearDown(): Unit = runBlocking {
        db.close()
        prefs.setActiveModelId(previousActiveModelId)
        context.deleteDatabase(migrationDbName)
    }

    @Test
    fun createAndUpdatePersistRebindAndUnbindInRoom() = runBlocking {
        val firstModel = createModel("binding-first")
        val secondModel = createModel("binding-second")
        val bookId = createBook("bound-book", firstModel)

        assertEquals(firstModel, bookRepository.getBook(bookId)!!.aiModelId)
        val before = bookRepository.getBook(bookId)!!
        assertTrue(bookRepository.updateBook(before.copy(aiModelId = secondModel)))
        assertEquals(secondModel, bookRepository.getBook(bookId)!!.aiModelId)

        val rebound = bookRepository.getBook(bookId)!!
        assertTrue(bookRepository.updateBook(rebound.copy(aiModelId = 0L)))
        val unbound = bookRepository.getBook(bookId)!!
        assertEquals(0L, unbound.aiModelId)
        assertEquals("bound-book", unbound.title)
    }

    @Test
    fun zeroIsThePersistedUnboundDefaultAndMissingModelsAreRejectedAtomically() = runBlocking {
        val bookId = createBook("unbound-book")
        assertEquals(0L, bookRepository.getBook(bookId)!!.aiModelId)

        val countBefore = bookRepository.allBooks().size
        try {
            createBook("invalid-new-book", aiModelId = 9_999_991L)
            fail("Creating a book bound to a missing model must fail")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message.orEmpty().contains("模型"))
        }
        assertEquals(countBefore, bookRepository.allBooks().size)
        assertNull(bookRepository.allBooks().firstOrNull { it.title == "invalid-new-book" })

        val current = bookRepository.getBook(bookId)!!
        try {
            bookRepository.updateBook(current.copy(aiModelId = 9_999_991L))
            fail("Updating a book to a missing model must fail")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message.orEmpty().contains("模型"))
        }
        assertEquals(0L, bookRepository.getBook(bookId)!!.aiModelId)
    }

    @Test
    fun deletingAModelClearsEveryBookBinding() = runBlocking {
        val modelId = createModel("binding-to-delete")
        val firstBook = createBook("delete-bound-a", modelId)
        val secondBook = createBook("delete-bound-b", modelId)

        configRepository.deleteModel(modelId)

        assertNull(db.aiModelDao().getById(modelId))
        assertEquals(0L, bookRepository.getBook(firstBook)!!.aiModelId)
        assertEquals(0L, bookRepository.getBook(secondBook)!!.aiModelId)
    }

    @Test
    fun migration37To38KeepsLegacyBookAndDefaultsNewBindingToZero() = runBlocking {
        context.deleteDatabase(migrationDbName)
        var current = Room.databaseBuilder(context, AppDatabase::class.java, migrationDbName)
            .allowMainThreadQueries()
            .build()
        val bookId = BookRepository(current).createBook(
            title = "legacy-book",
            intro = "legacy-intro",
            coverPath = null,
            coverColor = 0xFF3F51B5.toInt(),
            volumePrefix = "Volume %n",
            chapterPrefix = "Chapter %n"
        )
        current.close()

        // Rebuild only the book table into its v37 shape while leaving the rest of this real
        // Room-created database intact. Opening it through Room then exercises MIGRATION_37_38
        // and Room's post-migration schema validation rather than calling the SQL lambda directly.
        val file = context.getDatabasePath(migrationDbName)
        val raw = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE)
        try {
            raw.execSQL("DROP TABLE IF EXISTS reader_note")
            raw.execSQL("DROP TABLE IF EXISTS reader_bookmark")
            removePersonaTablesForPre41Fixture(raw)
            AgentMigrationFixture.removeModelRequestResponseColumns(raw)
            AgentMigrationFixture.removePreferenceRuleNameColumn(raw)
            val currentBookSql = raw.rawQuery(
                "SELECT sql FROM sqlite_master WHERE type = 'table' AND name = 'book'", null
            ).use { cursor ->
                check(cursor.moveToFirst()) { "Room book table is missing" }
                cursor.getString(0)
            }
            val legacyBookSql = currentBookSql
                .replace("`book`", "`book_v37`")
                .replace(
                    ", `aiModelId` INTEGER NOT NULL DEFAULT 0",
                    ""
                )
            check(legacyBookSql != currentBookSql) { "Could not construct the v37 book table schema" }
            check(legacyBookSql.contains("`book_v37`")) { "The temporary v37 book table must have a distinct name" }
            check(!legacyBookSql.contains("aiModelId")) { "The v37 book table must not contain aiModelId" }
            raw.execSQL(legacyBookSql)
            val legacyColumns = listOf(
                "id", "title", "intro", "coverPath", "coverColor", "volumePrefix", "chapterPrefix",
                "pinned", "groupId", "createdAt", "updatedAt", "lastChapterId", "lastChapterTitle",
                "styleId", "coverGlyph", "coverEnglish", "coverTitleMode"
            ).joinToString(", ") { "`$it`" }
            raw.execSQL(
                "INSERT INTO `book_v37` ($legacyColumns) SELECT $legacyColumns FROM `book`"
            )
            raw.execSQL("DROP TABLE `book`")
            raw.execSQL("ALTER TABLE `book_v37` RENAME TO `book`")
            AgentMigrationFixture.removeAiModelCreativePersonaColumn(raw)
            raw.version = 37
        } finally {
            raw.close()
        }

        current = Room.databaseBuilder(context, AppDatabase::class.java, migrationDbName)
            .addMigrations(AppDatabase.MIGRATION_37_38, AppDatabase.MIGRATION_38_39, AppDatabase.MIGRATION_39_40, AppDatabase.MIGRATION_40_41, AppDatabase.MIGRATION_41_42, AppDatabase.MIGRATION_42_43, AppDatabase.MIGRATION_43_44, AppDatabase.MIGRATION_44_45, AppDatabase.MIGRATION_45_46, AppDatabase.MIGRATION_46_47, AppDatabase.MIGRATION_47_48, AppDatabase.MIGRATION_48_49)
            .allowMainThreadQueries()
            .build()
        try {
            assertEquals(49, current.openHelper.writableDatabase.version)
            val migrated = current.bookDao().getById(bookId)
            assertNotNull(migrated)
            assertEquals("legacy-book", migrated!!.title)
            assertEquals("legacy-intro", migrated.intro)
            assertEquals(0L, migrated.aiModelId)
            val repository = BookRepository(current)
            assertFalse(repository.allBooks().isEmpty())
        } finally {
            current.close()
        }
    }

    private suspend fun createModel(name: String): Long {
        val providerId = db.providerDao().insert(
            Provider(name = "provider-$name", baseUrl = "https://example.invalid")
        )
        return db.aiModelDao().insert(AiModel(providerId = providerId, name = name))
    }

    private suspend fun createBook(title: String, aiModelId: Long = 0L): Long =
        bookRepository.createBook(
            title = title,
            intro = "intro-$title",
            coverPath = null,
            coverColor = 0xFF3F51B5.toInt(),
            volumePrefix = "Volume %n",
            chapterPrefix = "Chapter %n",
            aiModelId = aiModelId
        )
}
