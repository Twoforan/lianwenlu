package com.lianwenqi.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.creativepersona.data.CreativePersonaProfile
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.ApiType
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.Provider
import com.lianwenqi.app.data.entity.ProviderKey
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Only isolated test databases are opened; no model requests or app preferences are used. */
@RunWith(AndroidJUnit4::class)
class AiModelCreativePersonaMigrationTest {
    private lateinit var context: Context
    private lateinit var databaseName: String

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        databaseName = "ai-model-creative-persona-${UUID.randomUUID()}.db"
    }

    @After
    fun tearDown() {
        context.deleteDatabase(databaseName)
    }

    @Test
    fun migration44To45PreservesModelSettingsAndExistingRowsWithNullBinding() = runBlocking {
        val provider = Provider(id = 3, name = "旧供应商", baseUrl = "https://provider.invalid/v1", createdAt = 11)
        val key = ProviderKey(id = 5, providerId = provider.id, name = "旧密钥", apiKey = "fixture-only",
            enabled = false, createdAt = 12, updatedAt = 13, apiType = ApiType.RESPONSES)
        val model = AiModel(id = 7, providerId = provider.id, providerKeyId = key.id, name = "legacy-model",
            alias = "旧模型🌙", temperature = .35f, maxTokens = 3210, maxContext = 9, contextWindow = 65_536,
            isDefault = true, systemPrompt = "原始预设\n第二行保持原样", reasoningEnabled = false,
            reasoningLevel = "medium", custom = true, webSearchEnabled = true)
        val persona = CreativePersonaProfile(id = 11, name = "已有档案", workTitle = "旧作品", createdAt = 14, updatedAt = 15)
        val book = Book(id = 13, title = "已有书籍", aiModelId = model.id, createdAt = 16, updatedAt = 17)
        withDatabase { db ->
            db.providerDao().insert(provider)
            db.providerKeyDao().insert(key)
            db.aiModelDao().insert(model)
            db.creativePersonaDao().insertProfile(persona)
            db.bookDao().insert(book)
            db.openHelper.writableDatabase.execSQL("UPDATE sqlite_sequence SET seq = 30 WHERE name = 'ai_model'")
        }
        SQLiteDatabase.openDatabase(context.getDatabasePath(databaseName).path, null, SQLiteDatabase.OPEN_READWRITE).use { legacy ->
            AgentMigrationFixture.removeAiModelCreativePersonaColumn(legacy)
            legacy.rawQuery("PRAGMA table_info(ai_model)", null).use { cursor ->
                while (cursor.moveToNext()) {
                    assertFalse(cursor.getString(cursor.getColumnIndexOrThrow("name")) == "creativePersonaProfileId")
                }
            }
            legacy.execSQL("DROP TABLE IF EXISTS reader_note")
            legacy.version = 44
        }

        withDatabase { migrated ->
            assertEquals(49, migrated.openHelper.writableDatabase.version)
            assertEquals(model, migrated.aiModelDao().getById(model.id))
            assertEquals(provider, migrated.providerDao().getById(provider.id))
            assertEquals(key, migrated.providerKeyDao().getById(key.id))
            assertEquals(persona, migrated.creativePersonaDao().getProfile(persona.id))
            assertEquals(book, migrated.bookDao().getById(book.id))
            assertNullablePersonaColumn(migrated)
            // Omit the added column in SQL as an old writer would: the SQL default must also be null.
            migrated.openHelper.writableDatabase.execSQL(
                "INSERT INTO ai_model (providerId, providerKeyId, name, alias, temperature, maxTokens, maxContext, " +
                    "contextWindow, isDefault, systemPrompt, reasoningEnabled, reasoningLevel, custom, webSearchEnabled) " +
                    "VALUES (3, 5, 'new-after-migration', '', 0.8, 8192, 20, 0, 0, '', 1, 'max', 0, 0)"
            )
            val added = migrated.aiModelDao().getAll().single { it.name == "new-after-migration" }
            assertTrue(added.id > 30)
            assertNull(added.creativePersonaProfileId)
            assertTrue(migrated.openHelper.readableDatabase.query("PRAGMA foreign_key_check").use { !it.moveToFirst() })
        }
        withDatabase { reopened ->
            assertEquals(model, reopened.aiModelDao().getById(model.id))
            assertEquals(persona, reopened.creativePersonaDao().getProfile(persona.id))
            assertNull(reopened.aiModelDao().getAll().single { it.name == "new-after-migration" }.creativePersonaProfileId)
        }
    }

    @Test
    fun freshModelsSupportNullAndBoundInsertAndKeepBindingDuringUnrelatedEdits() = runBlocking {
        withDatabase { db ->
            val providerId = db.providerDao().insert(Provider(name = "新供应商", baseUrl = "https://provider.invalid"))
            val personaId = db.creativePersonaDao().insertProfile(CreativePersonaProfile(name = "人格", workTitle = "作品"))
            val emptyId = db.aiModelDao().insert(AiModel(providerId = providerId, name = "unbound"))
            val boundId = db.aiModelDao().insert(AiModel(providerId = providerId, name = "bound",
                systemPrompt = "预设仍独立保存", creativePersonaProfileId = personaId))
            assertNull(db.aiModelDao().getById(emptyId)!!.creativePersonaProfileId)
            val before = db.aiModelDao().getById(boundId)!!
            db.aiModelDao().update(before.copy(alias = "只改显示名"))
            assertEquals(before.copy(alias = "只改显示名"), db.aiModelDao().getById(boundId))
            assertEquals(db.aiModelDao().getAll(), db.aiModelDao().observeAll().first())
            assertNullablePersonaColumn(db)
        }
        withDatabase { reopened ->
            val bound = reopened.aiModelDao().getAll().single { it.name == "bound" }
            assertEquals("只改显示名", bound.alias)
            assertEquals("预设仍独立保存", bound.systemPrompt)
            assertEquals(reopened.creativePersonaDao().getProfiles().single().id, bound.creativePersonaProfileId)
        }
    }

    @Test
    fun bindingRebindingAndUnbindingSurviveReopenWithoutChangingOtherModels() = runBlocking {
        var modelId = 0L
        var otherModelId = 0L
        var firstPersonaId = 0L
        var secondPersonaId = 0L
        withDatabase { db ->
            val providerId = db.providerDao().insert(Provider(name = "供应商", baseUrl = "https://provider.invalid"))
            firstPersonaId = db.creativePersonaDao().insertProfile(CreativePersonaProfile(name = "人格一", workTitle = "作品一"))
            secondPersonaId = db.creativePersonaDao().insertProfile(CreativePersonaProfile(name = "人格二", workTitle = "作品二"))
            modelId = db.aiModelDao().insert(AiModel(providerId = providerId, name = "selected", systemPrompt = "保留预设"))
            otherModelId = db.aiModelDao().insert(AiModel(providerId = providerId, name = "other"))
            db.aiModelDao().update(db.aiModelDao().getById(modelId)!!.copy(creativePersonaProfileId = firstPersonaId))
        }
        withDatabase { db ->
            val model = db.aiModelDao().getById(modelId)!!
            assertEquals(firstPersonaId, model.creativePersonaProfileId)
            assertNull(db.aiModelDao().getById(otherModelId)!!.creativePersonaProfileId)
            db.aiModelDao().update(model.copy(creativePersonaProfileId = secondPersonaId))
        }
        withDatabase { db ->
            val model = db.aiModelDao().getById(modelId)!!
            assertEquals(secondPersonaId, model.creativePersonaProfileId)
            assertEquals("保留预设", model.systemPrompt)
            db.aiModelDao().update(model.copy(creativePersonaProfileId = null))
        }
        withDatabase { db ->
            val model = db.aiModelDao().getById(modelId)!!
            assertNull(model.creativePersonaProfileId)
            assertEquals("保留预设", model.systemPrompt)
            assertNull(db.aiModelDao().getById(otherModelId)!!.creativePersonaProfileId)
            assertEquals(2, db.creativePersonaDao().getProfiles().size)
        }
    }

    private fun assertNullablePersonaColumn(db: AppDatabase) {
        db.openHelper.readableDatabase.query("PRAGMA table_info(ai_model)").use { cursor ->
            var found = false
            while (cursor.moveToNext()) {
                if (cursor.getString(cursor.getColumnIndexOrThrow("name")) != "creativePersonaProfileId") continue
                found = true
                assertEquals("INTEGER", cursor.getString(cursor.getColumnIndexOrThrow("type")))
                assertEquals(0, cursor.getInt(cursor.getColumnIndexOrThrow("notnull")))
                assertEquals("NULL", cursor.getString(cursor.getColumnIndexOrThrow("dflt_value")))
            }
            assertTrue("The nullable creative-persona column must exist", found)
        }
    }

    private suspend fun <T> withDatabase(block: suspend (AppDatabase) -> T): T {
        val db = Room.databaseBuilder(context, AppDatabase::class.java, databaseName)
            .addMigrations(AppDatabase.MIGRATION_44_45, AppDatabase.MIGRATION_45_46, AppDatabase.MIGRATION_46_47, AppDatabase.MIGRATION_47_48, AppDatabase.MIGRATION_48_49).build()
        return try { block(db) } finally { db.close() }
    }
}
