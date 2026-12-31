package com.lianwenqi.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.ai.AiClient
import com.lianwenqi.app.creativepersona.data.removePersonaTablesForPre41Fixture
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.ApiType
import com.lianwenqi.app.data.entity.Provider
import com.lianwenqi.app.data.entity.ProviderKey
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** 只使用测试库和虚构凭证；不发送请求，也不访问设备上的应用数据库。 */
@RunWith(AndroidJUnit4::class)
class ProviderKeyApiTypeTest {
    private lateinit var context: Context
    private val dbName = "provider-key-api-type-v36-v37.db"

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(dbName)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(dbName)
    }

    @Test
    fun v36MigrationPreservesEachProvidersProtocolForAllExistingKeys() = runBlocking {
        createV36Fixture()
        val db = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(
                AppDatabase.MIGRATION_36_37,
                AppDatabase.MIGRATION_37_38,
                AppDatabase.MIGRATION_38_39,
                AppDatabase.MIGRATION_39_40,
                AppDatabase.MIGRATION_40_41,
                AppDatabase.MIGRATION_41_42,
                AppDatabase.MIGRATION_42_43,
                AppDatabase.MIGRATION_43_44,
                AppDatabase.MIGRATION_44_45,
                AppDatabase.MIGRATION_45_46,
                AppDatabase.MIGRATION_46_47,
                AppDatabase.MIGRATION_47_48, AppDatabase.MIGRATION_48_49
            )
            .allowMainThreadQueries()
            .build()
        try {
            assertEquals(49, db.openHelper.writableDatabase.version)
            ApiType.entries.forEachIndexed { index, apiType ->
                val providerId = index.toLong() + 1
                val keys = db.providerKeyDao().getByProvider(providerId)
                assertEquals(2, keys.size)
                assertEquals(apiType, db.providerDao().getById(providerId)!!.apiType)
                keys.forEachIndexed { keyIndex, key ->
                    assertEquals(apiType, key.apiType)
                    assertEquals("历史密钥-$providerId-$keyIndex", key.name)
                    assertEquals("fixture-only-$providerId-$keyIndex", key.apiKey)
                    assertEquals(keyIndex == 0, key.enabled)
                    assertEquals(101L + keyIndex, key.createdAt)
                    assertEquals(201L + keyIndex, key.updatedAt)
                }
            }

            // 迁移后的 SQL 缺省值必须与新建实体缺省值一致，而不是继续继承供应商协议。
            val responsesProviderId = ApiType.entries.indexOf(ApiType.RESPONSES).toLong() + 1
            db.openHelper.writableDatabase.execSQL(
                "INSERT INTO provider_key " +
                    "(providerId, name, apiKey, enabled, createdAt, updatedAt) " +
                    "VALUES (?, ?, ?, 1, 301, 401)",
                arrayOf<Any>(responsesProviderId, "SQL默认接口", "fixture-only-sql-default")
            )
            val defaultKey = db.providerKeyDao().getByProvider(responsesProviderId).last()
            assertEquals(ApiType.CHAT_COMPLETIONS, defaultKey.apiType)
        } finally {
            db.close()
        }
    }

    @Test
    fun newKeysDefaultToChatAndProtocolEditsPersistIndependently() = runBlocking {
        val db = newInMemoryDatabase()
        try {
            val providerId = db.providerDao().insert(
                Provider(
                    name = "测试供应商",
                    baseUrl = "https://provider.invalid/v1",
                    apiType = ApiType.ANTHROPIC_MESSAGES
                )
            )
            val initial = ProviderKey(
                providerId = providerId,
                name = "新建默认接口",
                apiKey = "fixture-only-new-key"
            )
            assertEquals(ApiType.CHAT_COMPLETIONS, initial.apiType)
            val keyId = db.providerKeyDao().insert(initial)
            assertEquals(ApiType.CHAT_COMPLETIONS, db.providerKeyDao().getById(keyId)!!.apiType)

            val saved = db.providerKeyDao().getById(keyId)!!
            db.providerKeyDao().update(saved.copy(apiType = ApiType.RESPONSES))
            assertEquals(ApiType.RESPONSES, db.providerKeyDao().getById(keyId)!!.apiType)
            assertEquals(
                ApiType.ANTHROPIC_MESSAGES,
                db.providerDao().getById(providerId)!!.apiType
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun endpointForRoutesModelsByTheirOwnKeyProtocolUnderOneProvider() = runBlocking {
        val db = newInMemoryDatabase()
        try {
            val providerId = db.providerDao().insert(
                Provider(
                    name = "共用供应商",
                    baseUrl = "https://provider.invalid/v1",
                    apiType = ApiType.CHAT_COMPLETIONS
                )
            )
            val repository = ConfigRepository(db = db, prefs = Prefs(context))
            val client = AiClient()
            val expectedSuffixes = mapOf(
                ApiType.CHAT_COMPLETIONS to "/chat/completions",
                ApiType.RESPONSES to "/responses",
                ApiType.ANTHROPIC_MESSAGES to "/messages"
            )
            ApiType.entries.forEach { apiType ->
                val keyId = repository.saveProviderKey(
                    ProviderKey(
                        providerId = providerId,
                        name = "接口-${apiType.name}",
                        apiKey = "fixture-only-${apiType.name}",
                        apiType = apiType
                    )
                )
                val modelId = repository.saveModel(
                    AiModel(
                        providerId = providerId,
                        providerKeyId = keyId,
                        name = "同名模型"
                    )
                )
                val endpoint = repository.endpointFor(modelId)!!
                assertEquals(apiType, endpoint.apiType)
                assertEquals(ApiType.CHAT_COMPLETIONS, endpoint.provider.apiType)
                assertEquals("fixture-only-${apiType.name}", endpoint.apiKey)
                assertNull(endpoint.blockedReason)
                assertEquals(
                    "https://provider.invalid/v1${expectedSuffixes.getValue(apiType)}",
                    client.chatUrl(endpoint.provider.baseUrl, endpoint.apiType)
                )
            }
        } finally {
            db.close()
        }
    }

    private fun newInMemoryDatabase(): AppDatabase =
        Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

    /**
     * 由 Room 创建完整结构后还原 provider_key 的 v36 定义及后续版本新增的字段 / 表。
     * 旧密钥结构明确定义于此，不从当前 ProviderKey 反射生成，再由完整迁移链校验当前结构。
     */
    private fun createV36Fixture() {
        val seed = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .build()
        try {
            seed.openHelper.writableDatabase
        } finally {
            seed.close()
        }
        SQLiteDatabase.openDatabase(
            context.getDatabasePath(dbName).absolutePath,
            null,
            SQLiteDatabase.OPEN_READWRITE
        ).use { db ->
            db.execSQL("DROP TABLE IF EXISTS reader_note")
            db.execSQL("DROP TABLE IF EXISTS reader_bookmark")
            removePersonaTablesForPre41Fixture(db)
            AgentMigrationFixture.removeModelRequestResponseColumns(db)
            db.execSQL("DROP TABLE agent_preference_rule")
            // This seed has no books. Restore the pre-v38 table before replaying its ALTER TABLE.
            val currentBookSql = db.rawQuery(
                "SELECT sql FROM sqlite_master WHERE type = 'table' AND name = 'book'", null
            ).use { cursor -> check(cursor.moveToFirst()); cursor.getString(0) }
            val legacyBookSql = currentBookSql.replace(
                ", `aiModelId` INTEGER NOT NULL DEFAULT 0", ""
            )
            check(!legacyBookSql.contains("aiModelId"))
            db.execSQL("DROP TABLE book")
            db.execSQL(legacyBookSql)
            db.beginTransaction()
            try {
                db.execSQL("DROP TABLE provider_key")
                db.execSQL(
                    "CREATE TABLE provider_key (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "providerId INTEGER NOT NULL, " +
                        "name TEXT NOT NULL, " +
                        "apiKey TEXT NOT NULL, " +
                        "enabled INTEGER NOT NULL, " +
                        "createdAt INTEGER NOT NULL, " +
                        "updatedAt INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE INDEX index_provider_key_providerId ON provider_key (providerId)"
                )
                ApiType.entries.forEachIndexed { index, apiType ->
                    val providerId = index.toLong() + 1
                    db.execSQL(
                        "INSERT INTO provider (id, name, baseUrl, apiType, apiKey, createdAt) " +
                            "VALUES (?, ?, ?, ?, '', 1)",
                        arrayOf<Any>(
                            providerId,
                            "历史供应商-${apiType.name}",
                            "https://provider.invalid/v1",
                            apiType.name
                        )
                    )
                    repeat(2) { keyIndex ->
                        db.execSQL(
                            "INSERT INTO provider_key " +
                                "(providerId, name, apiKey, enabled, createdAt, updatedAt) " +
                                "VALUES (?, ?, ?, ?, ?, ?)",
                            arrayOf<Any>(
                                providerId,
                                "历史密钥-$providerId-$keyIndex",
                                "fixture-only-$providerId-$keyIndex",
                                if (keyIndex == 0) 1 else 0,
                                101L + keyIndex,
                                201L + keyIndex
                            )
                        )
                    }
                }
                AgentMigrationFixture.removeAiModelCreativePersonaColumn(db)
                db.version = 36
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }
}
