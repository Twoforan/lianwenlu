package com.lianwenqi.app.creativepersona.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.data.AgentMigrationFixture
import com.lianwenqi.app.data.AppDatabase
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.StyleProfile
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Reopens real legacy databases through Room's complete current schema validation. */
@RunWith(AndroidJUnit4::class)
class CreativePersonaMigrationTest {
    private lateinit var context: Context
    private lateinit var databaseName: String
    private lateinit var sourceDir: File

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        databaseName = "creative-persona-migration-${UUID.randomUUID()}.db"
        sourceDir = File(context.filesDir, "creative-persona-migration-source-${UUID.randomUUID()}")
    }
    @After fun tearDown() { context.deleteDatabase(databaseName); sourceDir.deleteRecursively() }

    @Test fun migration40To42PreservesExistingBookAndStyleAndNewDataSurvivesReopen() = runBlocking {
        val originalBook = Book(id = 31, title = "迁移前作品", intro = "既有书籍正文保持独立", aiModelId = 7)
        val originalStyle = StyleProfile(id = 12, name = "旧文风", analysisJson = "{\"diction\":[]}")
        withDatabase { initial -> initial.bookDao().insert(originalBook); initial.styleProfileDao().insert(originalStyle) }
        SQLiteDatabase.openDatabase(context.getDatabasePath(databaseName).path, null, SQLiteDatabase.OPEN_READWRITE).use { legacy ->
            legacy.execSQL("DROP TABLE IF EXISTS reader_bookmark")
            AgentMigrationFixture.removePreferenceRuleNameColumn(legacy)
            PERSONA_TABLES.forEach { legacy.execSQL("DROP TABLE $it") }
            AgentMigrationFixture.removeAiModelCreativePersonaColumn(legacy)
            legacy.execSQL("DROP TABLE IF EXISTS reader_note")
            legacy.version = 40
        }
        val (id, sceneId) = withDatabase { migrated ->
            assertEquals(49, migrated.openHelper.writableDatabase.version)
            assertEquals(originalBook, migrated.bookDao().getById(originalBook.id))
            assertEquals(originalStyle, migrated.styleProfileDao().getById(originalStyle.id))
            val dao = migrated.creativePersonaDao()
            assertTrue(dao.getProfiles().isEmpty())
            val repository = CreativePersonaRepository(migrated, sourceDir)
            val id = repository.createProfile("迁移后档案", "作品", "NOVEL", "作品.txt", "第一章 初遇\r\n她看见月亮🌙。")
            assertEquals(3, dao.getProfile(id)!!.promptVersion)
            val sceneId = dao.getScenes(id).single().id
            dao.upsertCheckpoint(CreativePersonaCheckpoint(id, "v2:work", "中间摘要"))
            assertTrue(dao.getHistoryForProfile(id).isEmpty())
            assertForeignKeys(migrated)
            id to sceneId
        }
        withDatabase { reopened ->
            val repository = CreativePersonaRepository(reopened, sourceDir)
            assertEquals("第一章 初遇\n她看见月亮🌙。", repository.readSource(id))
            val dao = reopened.creativePersonaDao()
            assertEquals(sceneId, dao.getScenes(id).single().id)
            assertEquals("中间摘要", dao.getCheckpoint(id, "v2:work")!!.contentJson)
            repository.archiveCurrent(id)
            dao.deleteProfile(id)
            assertTrue(dao.getScenes(id).isEmpty())
            assertTrue(dao.getCheckpoints(id).isEmpty())
            assertTrue(dao.getHistoryForProfile(id).isEmpty())
            assertEquals(originalBook, reopened.bookDao().getById(originalBook.id))
        }
    }

    @Test fun migration41To42ArchivesEveryLegacyTableAndLargeEditedPayloadWithoutReusingOldResults() = runBlocking {
        val longScene = "旧场景🌙\u0000".repeat(260_000)
        val longCheckpoint = "检查点🧭".repeat(240_000)
        val aiBackup = "{\"category\":\"VALUE_SYSTEM\",\"name\":\"AI初稿🌙\"}"
        val book = Book(id = 31, title = "独立书籍", intro = "保持原样")
        withDatabase { current ->
            current.bookDao().insert(book)
            installLegacy41(current.openHelper.writableDatabase, longScene, longCheckpoint, aiBackup)
        }
        val historyId = withDatabase { migrated ->
            val dao = migrated.creativePersonaDao()
            val repository = CreativePersonaRepository(migrated, sourceDir)
            val profile = requireNotNull(dao.getProfile(91))
            assertEquals(49, migrated.openHelper.writableDatabase.version)
            assertEquals(8L, profile.generation)
            assertEquals(1, profile.promptVersion)
            assertEquals("PAUSED", profile.status)
            assertTrue(profile.analysisStage.contains("待手动重新分析"))
            assertEquals("legacy-source.txt", profile.sourceContentRef)
            assertEquals("第一章\n她保护朋友🌙。", repository.readSource(91))
            assertEquals(101L, dao.getChapters(91).single().id)
            assertEquals(201L, dao.getScenes(91).single().id)
            assertEquals(0, dao.getScenes(91).single().startOffset)
            assertEquals("PENDING", dao.getScenes(91).single().status)
            assertEquals("", dao.getScenes(91).single().analysisJson)
            assertNull(dao.getChapters(91).single().summary)
            assertNull(dao.getAnalysis(91))
            assertTrue(dao.getTraits(91).isEmpty())
            assertTrue(dao.getRules(91).isEmpty())
            assertTrue(dao.getEvidence(91).isEmpty())
            assertTrue(dao.getCharacters(91).isEmpty())
            assertTrue(dao.getCheckpoints(91).isEmpty())
            assertNull(CreativePersonaRuleRetriever(migrated).getWritingPersona(91))
            val metadata = repository.observeDetails(91).first().history.single()
            assertEquals(1, metadata.version)
            val otherHistory = dao.getHistoryForProfile(92).single()
            assertEquals(1, otherHistory.version)
            assertFalse(repository.getHistory(otherHistory.id)!!.payloadJson.contains("人工修改后的假设"))
            assertEquals("", metadata.payloadJson)
            val payload = Json.parseToJsonElement(repository.getHistory(metadata.id)!!.payloadJson).jsonObject
            assertEquals(PERSONA_TABLES.filterNot { it == "creative_persona_history" }.toSet(), payload.keys)
            fun row(table: String) = payload.getValue("creative_persona_$table").jsonArray.single().jsonObject
            assertEquals("ANALYZING_WORK", row("profile").getValue("status").jsonPrimitive.content)
            assertEquals("7", row("profile").getValue("generation").jsonPrimitive.content)
            assertEquals("旧协议章节摘要", row("chapter").getValue("summary").jsonPrimitive.content)
            assertEquals(longScene, row("scene").getValue("analysisJson").jsonPrimitive.content)
            assertEquals("旧整作报告", row("analysis").getValue("profileSummary").jsonPrimitive.content)
            assertEquals("人工修改后的假设", row("trait").getValue("name").jsonPrimitive.content)
            assertEquals(aiBackup, row("trait").getValue("originalJson").jsonPrimitive.content)
            assertEquals(aiBackup, row("rule").getValue("originalJson").jsonPrimitive.content)
            assertEquals("她保护朋友🌙。", row("evidence").getValue("originalText").jsonPrimitive.content)
            assertEquals("旧人物", row("character").getValue("name").jsonPrimitive.content)
            assertEquals(longCheckpoint, row("checkpoint").getValue("contentJson").jsonPrimitive.content)
            assertEquals(book, migrated.bookDao().getById(book.id))
            assertForeignKeys(migrated)
            metadata.id
        }
        withDatabase { reopened ->
            val repository = CreativePersonaRepository(reopened, sourceDir)
            assertTrue(repository.getHistory(historyId)!!.payloadJson.length > 2_000_000)
            repository.deleteProfile(91)
            assertNull(repository.getHistory(historyId))
            assertTrue(reopened.creativePersonaDao().getHistoryForProfile(91).isEmpty())
            assertFalse(File(sourceDir, "legacy-source.txt").exists())
        }
    }

    @Test fun archiveFailureRollsBackLegacyMigrationBeforeAnyReportOrCheckpointIsRemoved() = runBlocking {
        withDatabase { current ->
            val sqlite = current.openHelper.writableDatabase
            installLegacy41(sqlite, "旧场景", "旧检查点", "旧AI备份")
            sqlite.execSQL("""
                CREATE TABLE creative_persona_history (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, profileId INTEGER NOT NULL,
                    version INTEGER NOT NULL, payloadJson TEXT NOT NULL, createdAt INTEGER NOT NULL,
                    FOREIGN KEY(profileId) REFERENCES creative_persona_profile(id) ON DELETE CASCADE
                )
            """.trimIndent())
            sqlite.execSQL("CREATE TRIGGER reject_history BEFORE INSERT ON creative_persona_history BEGIN SELECT RAISE(ABORT, 'archive failed'); END")
        }
        val failure = runCatching { withDatabase { it.openHelper.writableDatabase } }
        assertTrue(failure.isFailure)
        SQLiteDatabase.openDatabase(context.getDatabasePath(databaseName).path, null, SQLiteDatabase.OPEN_READWRITE).use { legacy ->
            assertEquals(41, legacy.version)
            legacy.rawQuery("SELECT profileSummary FROM creative_persona_analysis WHERE profileId = 91", null).use {
                assertTrue(it.moveToFirst()); assertEquals("旧整作报告", it.getString(0))
            }
            legacy.rawQuery("SELECT contentJson FROM creative_persona_checkpoint WHERE profileId = 91", null).use {
                assertTrue(it.moveToFirst()); assertEquals("旧检查点", it.getString(0))
            }
            legacy.execSQL("DROP TRIGGER reject_history")
        }
        withDatabase { migrated -> assertEquals(49, migrated.openHelper.writableDatabase.version); assertForeignKeys(migrated) }
    }

    private fun installLegacy41(sqlite: SupportSQLiteDatabase, sceneJson: String, checkpoint: String, backup: String) {
        sqlite.execSQL("DROP TABLE IF EXISTS reader_bookmark")
        AgentMigrationFixture.removePreferenceRuleNameColumn(sqlite)
        PERSONA_TABLES.forEach { sqlite.execSQL("DROP TABLE $it") }
        CreativePersonaMigration40To41.migrate(sqlite)
        sourceDir.mkdirs()
        val source = "第一章\n她保护朋友🌙。"
        File(sourceDir, "legacy-source.txt").writeText(source, Charsets.UTF_8)
        insertLegacy(sqlite, "profile", mapOf("id" to 91L, "name" to "旧档案", "workTitle" to "作品", "workType" to "NOVEL",
            "sourceContentRef" to "legacy-source.txt", "status" to "ANALYZING_WORK", "generation" to 7L, "promptVersion" to 1,
            "analysisModelId" to 2L, "sceneAnalysisModelId" to 1L, "createdAt" to 123L, "updatedAt" to 456L))
        insertLegacy(sqlite, "profile", mapOf("id" to 92L, "name" to "另一个档案", "workTitle" to "独立作品",
            "workType" to "NOVEL", "status" to "CREATED", "promptVersion" to 1))
        insertLegacy(sqlite, "chapter", mapOf("id" to 101L, "profileId" to 91L, "chapterIndex" to 0,
            "title" to "第一章", "startOffset" to 0, "endOffset" to source.length, "summary" to "旧协议章节摘要", "status" to "COMPLETED"))
        insertLegacy(sqlite, "scene", mapOf("id" to 201L, "profileId" to 91L, "chapterId" to 101L,
            "startOffset" to 0, "endOffset" to source.length, "status" to "COMPLETED", "analysisJson" to sceneJson))
        insertLegacy(sqlite, "analysis", mapOf("id" to 301L, "profileId" to 91L, "profileSummary" to "旧整作报告", "rawResultJson" to "{\"legacy\":true}"))
        insertLegacy(sqlite, "trait", mapOf("id" to 401L, "profileId" to 91L, "category" to "VALUE_SYSTEM",
            "name" to "人工修改后的假设", "status" to "ACTIVE", "scope" to "CONDITIONAL", "originalJson" to backup))
        insertLegacy(sqlite, "rule", mapOf("id" to 501L, "profileId" to 91L, "category" to "VALUE_SYSTEM",
            "name" to "人工修改后的规则", "status" to "UNCONFIRMED", "originalJson" to backup))
        insertLegacy(sqlite, "evidence", mapOf("id" to 601L, "profileId" to 91L, "sceneId" to 201L,
            "traitId" to 401L, "ruleId" to 501L, "evidenceType" to "SUPPORT", "originalText" to "她保护朋友🌙。",
            "startOffset" to 4, "endOffset" to source.length))
        insertLegacy(sqlite, "character", mapOf("id" to 701L, "profileId" to 91L, "name" to "旧人物"))
        insertLegacy(sqlite, "checkpoint", mapOf("profileId" to 91L, "key" to "work", "contentJson" to checkpoint))
        AgentMigrationFixture.removeAiModelCreativePersonaColumn(sqlite)
        sqlite.execSQL("DROP TABLE IF EXISTS reader_note")
        sqlite.version = 41
    }

    private fun insertLegacy(sqlite: SupportSQLiteDatabase, suffix: String, overrides: Map<String, Any?>) {
        val table = "creative_persona_$suffix"
        val values = sqlite.query("PRAGMA table_info(`$table`)").use { cursor ->
            linkedMapOf<String, Any?>().apply {
                while (cursor.moveToNext()) {
                    val name = cursor.getString(cursor.getColumnIndexOrThrow("name"))
                    val type = cursor.getString(cursor.getColumnIndexOrThrow("type"))
                    val required = cursor.getInt(cursor.getColumnIndexOrThrow("notnull")) != 0
                    put(name, if (!required) null else when (type) { "INTEGER" -> 0L; "REAL" -> 0.0; else -> "" })
                }
            }
        }.apply { putAll(overrides) }
        sqlite.execSQL("INSERT INTO `$table` (${values.keys.joinToString(",") { "`$it`" }}) VALUES (${values.keys.joinToString(",") { "?" }})", values.values.toTypedArray())
    }

    private fun assertForeignKeys(db: AppDatabase) {
        assertTrue(db.openHelper.writableDatabase.query("PRAGMA foreign_key_check").use { !it.moveToFirst() })
    }
    private suspend fun <T> withDatabase(block: suspend (AppDatabase) -> T): T {
        val db = openDatabase()
        return try { block(db) } finally { db.close() }
    }
    private fun openDatabase(): AppDatabase = Room.databaseBuilder(context, AppDatabase::class.java, databaseName)
        .addMigrations(AppDatabase.MIGRATION_40_41, AppDatabase.MIGRATION_41_42, AppDatabase.MIGRATION_42_43, AppDatabase.MIGRATION_43_44, AppDatabase.MIGRATION_44_45, AppDatabase.MIGRATION_45_46, AppDatabase.MIGRATION_46_47, AppDatabase.MIGRATION_47_48, AppDatabase.MIGRATION_48_49).allowMainThreadQueries().build()

    companion object {
        private val PERSONA_TABLES = listOf(
            "creative_persona_history", "creative_persona_evidence", "creative_persona_scene", "creative_persona_chapter",
            "creative_persona_analysis", "creative_persona_trait", "creative_persona_rule",
            "creative_persona_character", "creative_persona_checkpoint", "creative_persona_profile"
        )
    }
}
