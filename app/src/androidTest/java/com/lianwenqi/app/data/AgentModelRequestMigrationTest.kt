package com.lianwenqi.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.creativepersona.data.removePersonaTablesForPre41Fixture
import com.lianwenqi.app.agent.data.AgentModelRequestRepository
import com.lianwenqi.app.agent.data.entity.AgentModelRequest
import com.lianwenqi.app.agent.data.entity.AgentModelRequestStatus
import com.lianwenqi.app.agent.execution.AgentFailureKind
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class AgentModelRequestMigrationTest {
    private lateinit var context: Context
    private lateinit var dbName: String

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        dbName = "agent-request-migration-${UUID.randomUUID()}.db"
    }

    @After
    fun tearDown() {
        context.deleteDatabase(dbName)
    }

    @Test
    fun migration39To40PreservesRequestsAndRetainsFailedFragmentsAfterReopen() = runBlocking {
        val legacy = AgentModelRequest(
            id = 7,
            taskId = 1,
            nodeId = 10,
            runId = "legacy",
            requestKey = "legacy:10:0:1",
            status = AgentModelRequestStatus.FAILED,
            modelId = 2,
            modelName = "legacy-model",
            startedAt = 100,
            completedAt = 130,
            latencyMs = 30,
            failureKind = AgentFailureKind.NETWORK,
            errorMessage = "旧失败原因",
            createdAt = 100,
            updatedAt = 130
        )
        val initial = openDatabase()
        try {
            initial.agentTaskDao().insertModelRequest(legacy)
        } finally {
            initial.close()
        }

        // 保留其它真实 Room 表，只还原请求表的 v39 结构，再由 Room 验证完整迁移结果。
        val raw = SQLiteDatabase.openDatabase(
            context.getDatabasePath(dbName).path, null, SQLiteDatabase.OPEN_READWRITE
        )
        try {
            raw.execSQL("DROP TABLE IF EXISTS reader_bookmark")
            removePersonaTablesForPre41Fixture(raw)
            AgentMigrationFixture.removeModelRequestResponseColumns(raw)
            AgentMigrationFixture.removePreferenceRuleNameColumn(raw)
            AgentMigrationFixture.removeAiModelCreativePersonaColumn(raw)
            raw.execSQL("DROP TABLE IF EXISTS reader_note")
            raw.version = 39
        } finally {
            raw.close()
        }

        val partial = "完整保存的失败正文".repeat(3_000)
        val reasoning = "完整保存的失败思考".repeat(3_000)
        val migrated = openDatabase()
        val failedId: Long
        try {
            assertEquals(49, migrated.openHelper.writableDatabase.version)
            assertEquals(legacy, migrated.agentTaskDao().getModelRequest(legacy.id))
            val repository = AgentModelRequestRepository(migrated)
            val next = repository.begin(
                taskId = 1, nodeId = 10, runId = "new", round = 0, modelId = 2
            )
            failedId = next.id
            repository.fail(
                id = failedId,
                failureKind = AgentFailureKind.NETWORK,
                errorMessage = "断流",
                latencyMs = 20,
                partialContent = partial,
                reasoning = reasoning
            )
            // 生命周期清理只处理未完成的请求，不能覆盖已保存的失败片段。
            repository.cancelStarted(1)
            assertEquals(0, repository.markInterruptedUnknown(1))
            assertEquals(0, repository.markUnappliedSucceededUnknown(1))
        } finally {
            migrated.close()
        }

        val reopened = openDatabase()
        try {
            val repository = AgentModelRequestRepository(reopened)
            val requests = repository.requestsOfTask(1)
            assertEquals(2, requests.size)
            assertEquals(legacy, requests.single { it.id == legacy.id })
            val failed = requests.single { it.id == failedId }
            assertEquals(AgentModelRequestStatus.FAILED, failed.status)
            assertEquals(AgentFailureKind.NETWORK, failed.failureKind)
            assertEquals("断流", failed.errorMessage)
            assertEquals(partial, failed.partialContent)
            assertEquals(reasoning, failed.reasoning)
            assertEquals(partial.length, failed.responseChars)
            assertEquals(0, failed.toolCallCount)
            assertFalse(failed.applied)
            assertTrue(repository.startedOfTask(1).isEmpty())
        } finally {
            reopened.close()
        }
    }

    private fun openDatabase(): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(AppDatabase.MIGRATION_39_40, AppDatabase.MIGRATION_40_41, AppDatabase.MIGRATION_41_42, AppDatabase.MIGRATION_42_43, AppDatabase.MIGRATION_43_44, AppDatabase.MIGRATION_44_45, AppDatabase.MIGRATION_45_46, AppDatabase.MIGRATION_46_47, AppDatabase.MIGRATION_47_48, AppDatabase.MIGRATION_48_49)
            .allowMainThreadQueries()
            .build()
}
