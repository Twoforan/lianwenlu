package com.lianwenqi.app.agent.rules

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.data.AgentMigrationFixture
import com.lianwenqi.app.data.AppDatabase
import com.lianwenqi.app.data.entity.Book
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** 在独立数据库验证 v43 升级、旧规则完整保留、自定义名称落盘和再次打开。 */
@RunWith(AndroidJUnit4::class)
class AgentPreferenceRuleNameMigrationTest {
    private lateinit var context: Context
    private lateinit var databaseName: String

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        databaseName = "preference-rule-name-${UUID.randomUUID()}.db"
    }

    @After
    fun tearDown() {
        context.deleteDatabase(databaseName)
    }

    @Test
    fun version43RulesKeepEveryFieldAndCanBeRenamedAfterUpgradeAndReopen() = runBlocking {
        val legacy = listOf(
            AgentPreferenceRule(id = 3, content = "原规则第一行\n第二行🌙", enabled = true, createdAt = 11, updatedAt = 22),
            AgentPreferenceRule(id = 8, content = "关闭的规则保持关闭", enabled = false, createdAt = 33, updatedAt = 44)
        )
        val book = Book(id = 7, title = "独立书籍", intro = "书籍数据不受规则升级影响")
        withDatabase { db ->
            db.bookDao().insert(book)
            legacy.forEach { db.agentPreferenceRuleDao().insert(it) }
            db.openHelper.writableDatabase.execSQL("UPDATE sqlite_sequence SET seq = 20 WHERE name = 'agent_preference_rule'")
        }
        SQLiteDatabase.openDatabase(context.getDatabasePath(databaseName).path, null, SQLiteDatabase.OPEN_READWRITE).use {
            AgentMigrationFixture.removePreferenceRuleNameColumn(it)
            AgentMigrationFixture.removeAiModelCreativePersonaColumn(it)
            it.execSQL("DROP TABLE IF EXISTS reader_note")
            it.version = 43
        }

        var addedId = 0L
        withDatabase { db ->
            assertEquals(49, db.openHelper.writableDatabase.version)
            val repository = AgentPreferenceRuleRepository(db)
            assertEquals(legacy, repository.all())
            assertEquals("规则 #3", repository.get(3)!!.displayName)
            assertEquals(book, db.bookDao().getById(book.id))
            repository.update(3, legacy.first().content, name = "人设规则")
            val renamed = repository.get(3)!!
            assertEquals("人设规则", renamed.name)
            assertEquals(legacy.first().content, renamed.content)
            assertTrue(renamed.enabled)
            assertEquals(legacy.first().createdAt, renamed.createdAt)
            assertTrue(renamed.updatedAt > legacy.first().updatedAt)
            addedId = repository.create("迁移后新增的规则", name = "叙事规则")
            assertTrue(addedId > 20)
            assertFalse(repository.get(addedId)!!.enabled)
            db.openHelper.readableDatabase.query("PRAGMA foreign_key_check").use { assertFalse(it.moveToFirst()) }
        }
        withDatabase { db ->
            val repository = AgentPreferenceRuleRepository(db)
            assertEquals("人设规则", repository.get(3)!!.displayName)
            assertEquals(legacy.last(), repository.get(8))
            assertEquals("叙事规则", repository.get(addedId)!!.name)
            assertEquals(book, db.bookDao().getById(book.id))
        }
    }

    private suspend fun withDatabase(block: suspend (AppDatabase) -> Unit) {
        val db = Room.databaseBuilder(context, AppDatabase::class.java, databaseName)
            .addMigrations(AppDatabase.MIGRATION_43_44, AppDatabase.MIGRATION_44_45, AppDatabase.MIGRATION_45_46, AppDatabase.MIGRATION_46_47, AppDatabase.MIGRATION_47_48, AppDatabase.MIGRATION_48_49).build()
        try { block(db) } finally { db.close() }
    }
}
