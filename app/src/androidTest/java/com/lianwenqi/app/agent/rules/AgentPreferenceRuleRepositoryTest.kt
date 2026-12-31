package com.lianwenqi.app.agent.rules

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.creativepersona.data.removePersonaTablesForPre41Fixture
import com.lianwenqi.app.data.AgentMigrationFixture
import com.lianwenqi.app.data.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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

@RunWith(AndroidJUnit4::class)
class AgentPreferenceRuleRepositoryTest {
    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repository: AgentPreferenceRuleRepository
    private val migrationDbName = "agent-preference-rules-migration-38-39.db"

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        repository = AgentPreferenceRuleRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(migrationDbName)
    }

    @Test
    fun createDefaultsOffAndAllQueriesUseIdOrder() = runBlocking {
        val first = repository.create("  保持人物语气  ")
        val second = repository.create("不要省略转场", enabled = true)
        assertTrue(second > first)
        assertEquals(listOf(first, second), repository.all().map { it.id })
        assertEquals(repository.all(), repository.observeAll().first())
        assertEquals(listOf(second), repository.enabled().map { it.id })
        assertEquals("保持人物语气", repository.get(first)!!.content)
        assertFalse(repository.get(first)!!.enabled)
        assertNull(repository.get(Long.MAX_VALUE))
    }

    @Test
    fun customNameIsNormalizedAndRenamePreservesContentEnabledAndCreationTime() = runBlocking {
        val id = repository.create("保持人物语气", enabled = true, name = "  人设规则  ")
        val before = repository.get(id)!!
        assertEquals("人设规则", before.name)
        assertEquals("人设规则", before.displayName)
        assertEquals(before, repository.observeAll().first().single())

        repository.update(id, before.content, name = "  角色对话  ")
        val renamed = repository.get(id)!!
        assertEquals("角色对话", renamed.name)
        assertEquals(before.content, renamed.content)
        assertEquals(before.enabled, renamed.enabled)
        assertEquals(before.createdAt, renamed.createdAt)
        assertTrue(renamed.updatedAt > before.updatedAt)
        // Agent 仍使用只传正文的入口，不能覆盖用户自定义名称。
        repository.update(id, "保持人物语气并补全转场")
        assertEquals("角色对话", repository.get(id)!!.name)
        repository.setEnabled(listOf(id), false)
        assertEquals("角色对话", repository.get(id)!!.name)
    }

    @Test
    fun invalidExplicitNamesFailBeforeAnyPartOfCreateOrUpdateIsSaved() = runBlocking {
        val id = repository.create("保留原规则", enabled = true, name = "原名称")
        val before = repository.all()
        val invalidNames = listOf("", " \t ", "规".repeat(AgentPreferenceRuleLimits.MAX_NAME_CHARS + 1), "第一行\n第二行", "隐藏\u0000字符")
        invalidNames.forEach { name ->
            expectInvalid { repository.create("新的规则内容", name = name) }
            expectInvalid { repository.update(id, "不应保存的正文", name = name) }
        }
        assertEquals(before, repository.all())
        val maxName = "名".repeat(AgentPreferenceRuleLimits.MAX_NAME_CHARS)
        val newId = repository.create("名称长度边界", name = maxName)
        assertEquals(maxName, repository.get(newId)!!.name)
    }

    @Test
    fun legacyUnnamedRuleRemainsEditableAndCanBeGivenANameWithoutChangingContent() = runBlocking {
        val id = repository.create("旧规则内容")
        assertEquals("", repository.get(id)!!.name)
        assertEquals("规则 #$id", repository.get(id)!!.displayName)
        repository.update(id, "旧规则内容", name = "用户命名的旧规则")
        assertEquals("用户命名的旧规则", repository.get(id)!!.displayName)
        assertFalse(repository.get(id)!!.enabled)
    }

    @Test
    fun blankOverlongAndDuplicateContentFailWithoutChangingRows() = runBlocking {
        val id = repository.create("已有规则", enabled = true)
        val before = repository.all()
        expectInvalid { repository.create(" \r\n\t ") }
        expectInvalid { repository.create("字".repeat(AgentPreferenceRuleLimits.MAX_CONTENT_CHARS + 1)) }
        expectInvalid { repository.create(" 已有规则 ") }
        expectInvalid { repository.update(id, "") }
        expectInvalid { repository.update(id, "字".repeat(AgentPreferenceRuleLimits.MAX_CONTENT_CHARS + 1)) }
        assertEquals(before, repository.all())
        val maxLength = "界".repeat(AgentPreferenceRuleLimits.MAX_CONTENT_CHARS)
        assertEquals(maxLength, repository.get(repository.create(maxLength))!!.content)
    }

    @Test
    fun updateCannotDuplicateAnotherRuleAndLeavesBothUnchanged() = runBlocking {
        val first = repository.create("保留人物语气", enabled = true)
        val second = repository.create("补全因果转场")
        val before = repository.all()
        expectInvalid { repository.update(second, " 保留人物语气 ") }
        assertEquals(before, repository.all())
        repository.update(first, " 保留人物语气 ")
        assertEquals("保留人物语气", repository.get(first)!!.content)
        assertTrue(repository.get(first)!!.enabled)
        assertEquals("补全因果转场", repository.get(second)!!.content)
    }

    @Test
    fun updateRetainsEnabledAndCreatedAtAndTimestampsIncreaseEvenAheadOfClock() = runBlocking {
        val future = System.currentTimeMillis() + 100_000L
        val id = db.agentPreferenceRuleDao().insert(
            AgentPreferenceRule(content = "原规则", enabled = true, createdAt = 7L, updatedAt = future)
        )
        repository.update(id, "修改后的规则")
        val updated = repository.get(id)!!
        assertEquals("修改后的规则", updated.content)
        assertTrue(updated.enabled)
        assertEquals(7L, updated.createdAt)
        assertTrue(updated.updatedAt > future)
        repository.setEnabled(listOf(id), false)
        val disabled = repository.get(id)!!
        assertFalse(disabled.enabled)
        assertEquals(updated.content, disabled.content)
        assertTrue(disabled.updatedAt > updated.updatedAt)
        repository.setEnabled(listOf(id), false)
        assertTrue(repository.get(id)!!.updatedAt > disabled.updatedAt)
    }

    @Test
    fun batchEnableAndDeleteAreAtomicAndMissingTargetsFail() = runBlocking {
        val first = repository.create("第一条")
        val second = repository.create("第二条")
        val before = repository.all()
        expectInvalid { repository.update(Long.MAX_VALUE, "不存在的规则") }
        expectInvalid { repository.setEnabled(listOf(first, Long.MAX_VALUE), true) }
        assertEquals(before, repository.all())
        expectInvalid { repository.delete(listOf(first, Long.MAX_VALUE)) }
        assertEquals(before, repository.all())

        repository.setEnabled(listOf(second, first, first), true)
        val enabled = repository.all()
        assertEquals(listOf(first, second), repository.enabled().map { it.id })
        assertTrue(enabled.all { it.enabled })
        assertTrue(enabled.zip(before).all { (after, previous) -> after.updatedAt > previous.updatedAt })
        repository.delete(listOf(second, first, first))
        assertTrue(repository.observeAll().first().isEmpty())
    }

    @Test
    fun concurrentCreateCannotExceedLimitAcrossRepositoryInstances() = runBlocking {
        repeat(AgentPreferenceRuleLimits.MAX_RULES - 1) { repository.create("初始规则 $it") }
        val otherRepository = AgentPreferenceRuleRepository(db)
        val results = coroutineScope {
            (1..8).map { number ->
                async(Dispatchers.Default) {
                    runCatching { otherRepository.create("并发规则 $number") }
                }
            }.awaitAll()
        }
        assertEquals(1, results.count { it.isSuccess })
        assertTrue(results.filter { it.isFailure }.all { it.exceptionOrNull() is IllegalArgumentException })
        assertEquals(AgentPreferenceRuleLimits.MAX_RULES, repository.all().size)
    }

    @Test
    fun concurrentDuplicateCreateOnlyInsertsOnceRegardlessOfEnabledState() = runBlocking {
        val results = coroutineScope {
            (1..8).map { number ->
                async(Dispatchers.Default) {
                    runCatching { AgentPreferenceRuleRepository(db).create("同一条规则", enabled = number % 2 == 0) }
                }
            }.awaitAll()
        }
        assertEquals(1, results.count { it.isSuccess })
        assertEquals(1, repository.all().size)
    }

    @Test
    fun migration38To39PreservesExistingDataAndCreatesRoomValidatedRuleTable() = runBlocking {
        context.deleteDatabase(migrationDbName)
        val current = Room.databaseBuilder(context, AppDatabase::class.java, migrationDbName).build()
        try {
            current.openHelper.writableDatabase.execSQL("CREATE TABLE migration_probe (content TEXT NOT NULL)")
            current.openHelper.writableDatabase.execSQL("INSERT INTO migration_probe VALUES ('keep-existing-data')")
        } finally {
            current.close()
        }
        val raw = SQLiteDatabase.openDatabase(context.getDatabasePath(migrationDbName).path, null, SQLiteDatabase.OPEN_READWRITE)
        try {
            raw.execSQL("DROP TABLE IF EXISTS reader_bookmark")
            removePersonaTablesForPre41Fixture(raw)
            AgentMigrationFixture.removeModelRequestResponseColumns(raw)
            raw.execSQL("DROP TABLE agent_preference_rule")
            AgentMigrationFixture.removeAiModelCreativePersonaColumn(raw)
            raw.execSQL("DROP TABLE IF EXISTS reader_note")
            raw.version = 38
        } finally {
            raw.close()
        }
        val migrated = Room.databaseBuilder(context, AppDatabase::class.java, migrationDbName)
            .addMigrations(AppDatabase.MIGRATION_38_39, AppDatabase.MIGRATION_39_40, AppDatabase.MIGRATION_40_41, AppDatabase.MIGRATION_41_42, AppDatabase.MIGRATION_42_43, AppDatabase.MIGRATION_43_44, AppDatabase.MIGRATION_44_45, AppDatabase.MIGRATION_45_46, AppDatabase.MIGRATION_46_47, AppDatabase.MIGRATION_47_48, AppDatabase.MIGRATION_48_49).build()
        try {
            assertEquals(49, migrated.openHelper.writableDatabase.version)
            migrated.openHelper.writableDatabase.query("SELECT content FROM migration_probe").use {
                assertTrue(it.moveToFirst())
                assertEquals("keep-existing-data", it.getString(0))
            }
            val rules = AgentPreferenceRuleRepository(migrated)
            assertTrue(rules.all().isEmpty())
            val id = rules.create("迁移后新增")
            assertTrue(id > 0)
            assertFalse(rules.get(id)!!.enabled)
        } finally {
            migrated.close()
        }
    }

    private suspend fun expectInvalid(action: suspend () -> Unit) {
        try {
            action()
            throw AssertionError("Expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
            // Validation must fail before any part of the transaction is committed.
        }
    }
}
