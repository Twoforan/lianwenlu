package com.lianwenqi.app.creativepersona.background

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.ai.AiResult
import com.lianwenqi.app.ai.ModelEndpoint
import com.lianwenqi.app.creativepersona.data.CreativePersonaAnalysis
import com.lianwenqi.app.creativepersona.data.CreativePersonaCheckpoint
import com.lianwenqi.app.creativepersona.data.CreativePersonaRepository
import com.lianwenqi.app.creativepersona.prompt.CreativePersonaWritingPrompt
import com.lianwenqi.app.creativepersona.service.*
import com.lianwenqi.app.data.AppDatabase
import com.lianwenqi.app.data.entity.Provider
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Real Room transactions and task recovery; suppliers and scheduling are local fakes. */
@RunWith(AndroidJUnit4::class)
class PersonaRecoveryStorageTest {
    private lateinit var db: AppDatabase
    private lateinit var repository: CreativePersonaRepository
    private lateinit var sourceDir: File
    private lateinit var tasks: CreativePersonaTaskController
    private lateinit var model: CreativePersonaModelService
    private lateinit var scheduler: CreativePersonaScheduler
    private val scheduled = mutableListOf<Pair<Long, Long>>()
    private val requests = mutableListOf<Pair<String, String>>()
    private val dao get() = db.creativePersonaDao()
    private val store get() = RoomCreativePersonaProcessingStore(db, repository)

    @Before fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        sourceDir = File(context.cacheDir, "persona-recovery-${UUID.randomUUID()}")
        repository = CreativePersonaRepository(db, sourceDir)
        scheduler = object : CreativePersonaScheduler {
            override suspend fun enqueue(profileId: Long, generation: Long) { scheduled += profileId to generation }
            override suspend fun cancel(profileId: Long, generation: Long) {}
        }
        model = CreativePersonaModelService(
            { ModelEndpoint(Provider(name = "恢复假模型", baseUrl = "https://example.invalid"), modelName = "recovery-fixture", contextWindow = 131_072) },
            { endpoint, turns ->
                requests += endpoint.systemPrompt to turns.single().content
                AiResult.ok(COMPLETE_ROLE)
            }, retryDelayMillis = 0)
        tasks = CreativePersonaTaskController(db, repository, scheduler, model)
    }

    @After fun cleanup() { db.close(); sourceDir.deleteRecursively() }

    @Test fun reportAndPermissionStampRollBackTogetherWhenFinalProfileUpdateFails() = runBlocking {
        val (id, previous) = completedReport()
        tasks.composePersona(id, 2)
        val generation = dao.getProfile(id)!!.generation
        val settings = PersonaAnalysisInputSettings(mode = PersonaAnalysisInputMode.CONFIRMED_SUMMARY,
            confirmedSummaries = mapOf(dao.getScenes(id).first().id to "已确认的安全概要。"))
        dao.upsertCheckpoint(CreativePersonaCheckpoint(id, PersonaAnalysisInputs.KEY, PersonaAnalysisInputs.encode(settings)))
        store.saveCheckpoint(id, generation, PersonaAnalysisInputs.REPORT_STAMP_KEY, "previous-approved-stamp")
        store.saveCheckpoint(id, generation, PERSONA_REBUILD_TASK_KEY, "rebuild-safe-notes")
        val before = repository.snapshot(id)
        val beforeCheckpoints = dao.getCheckpoints(id)
        val beforeHistory = dao.getHistoryForProfile(id)
        val next = document(2, "这份新报告与许可必须一起提交。")
        val stamp = reportStamp(settings, next.originalReport)
        val sql = db.openHelper.writableDatabase
        sql.execSQL("""
            CREATE TRIGGER reject_recovery_report_commit BEFORE UPDATE ON creative_persona_profile
            WHEN NEW.id = $id AND NEW.progress = 96
            BEGIN SELECT RAISE(ABORT, 'fixture final report commit failure'); END
        """.trimIndent())
        val failure = try {
            runCatching { store.saveReport(id, generation, next, previous.rawResultJson, reportStamp = stamp) }.exceptionOrNull()
        } finally { sql.execSQL("DROP TRIGGER reject_recovery_report_commit") }
        assertTrue(failure is SQLiteConstraintException)
        assertTrue(failure?.message.orEmpty().contains("fixture final report commit failure"))
        assertEquals(before, repository.snapshot(id))
        assertEquals(beforeCheckpoints, dao.getCheckpoints(id))
        assertEquals(beforeHistory, dao.getHistoryForProfile(id))
        assertEquals("previous-approved-stamp", store.checkpoint(id, PersonaAnalysisInputs.REPORT_STAMP_KEY))
        val raw = store.saveReport(id, generation, next, previous.rawResultJson, reportStamp = stamp)
        assertEquals(next.originalReport, PersonaDocuments.read(raw)!!.originalReport)
        assertEquals(stamp, store.checkpoint(id, PersonaAnalysisInputs.REPORT_STAMP_KEY))
        assertEquals("compose-report", store.checkpoint(id, PERSONA_WRITING_TASK_KEY))
        assertNull(store.checkpoint(id, PERSONA_REBUILD_TASK_KEY))
        assertEquals(beforeHistory.size + 1, dao.getHistoryForProfile(id).size)
        assertTrue(requests.isEmpty())
    }

    @Test fun lowCoverageCommitIsTerminalBeforeRecoveryAndKeepsTheActiveEditedRole() = runBlocking {
        val (id, previous) = completedReport()
        val source = repository.readSource(id)
        val previousRole = CreativePersonaWritingPersona.read(previous.rawResultJson)
        tasks.composePersona(id, 2)
        val generation = dao.getProfile(id)!!.generation
        store.saveCheckpoint(id, generation, PERSONA_REBUILD_TASK_KEY, "rebuild-safe-notes")
        val next = document(2, "只有少量材料支持的局部画像。").copy(
            coverage = PersonaCoverage(total = 4, complete = 1, restricted = 3))
        val raw = store.saveReport(id, generation, next, previous.rawResultJson)
        val committed = repository.readAnalysis(id)!!
        val saved = PersonaDocuments.read(raw)!!
        assertEquals("COMPLETED", dao.getProfile(id)!!.status)
        assertEquals(100, dao.getProfile(id)!!.progress)
        assertEquals(2L, saved.revision)
        assertEquals(next.coverage, saved.coverage)
        assertFalse(saved.roleInvalidated)
        assertEquals(previousRole, CreativePersonaWritingPersona.read(raw))
        assertEquals("当前人工正文", CreativePersonaWritingPersona.currentText(raw))
        assertNull(store.checkpoint(id, PERSONA_WRITING_TASK_KEY))
        assertNull(store.checkpoint(id, PERSONA_REBUILD_TASK_KEY))
        scheduled.clear()
        val restarted = CreativePersonaTaskController(db, repository, scheduler, model)
        restarted.recover()
        assertTrue(scheduled.isEmpty())
        assertTrue(runCatching { CreativePersonaAnalysisService(store, model).run(id, generation) }.exceptionOrNull() is PersonaRunSuperseded)
        assertEquals(committed, repository.readAnalysis(id))
        assertEquals(source, repository.readSource(id))
        assertTrue(requests.isEmpty())
    }

    @Test fun historyRestoreClearsCurrentAndLegacyPermissionStampsAndBothTaskMarkers() = runBlocking {
        val (id, previous) = completedReport()
        val source = repository.readSource(id)
        val sceneIds = dao.getScenes(id).map { it.id }
        val settings = PersonaAnalysisInputSettings(mode = PersonaAnalysisInputMode.CONFIRMED_SUMMARY,
            confirmedSummaries = mapOf(sceneIds.first() to "仍保留的用户许可概要。"))
        val settingsRaw = PersonaAnalysisInputs.encode(settings)
        dao.upsertCheckpoint(CreativePersonaCheckpoint(id, PersonaAnalysisInputs.KEY, settingsRaw))
        val clearedKeys = listOf(stampKey(), PersonaAnalysisInputs.REPORT_STAMP_KEY, PERSONA_WRITING_TASK_KEY, PERSONA_REBUILD_TASK_KEY)
        clearedKeys.forEach { dao.upsertCheckpoint(CreativePersonaCheckpoint(id, it, "historical-marker")) }
        val history = repository.archiveCurrent(id)
        val later = PersonaDocuments.put(previous.rawResultJson, document(2, "恢复前的当前报告。"))
        dao.updateAnalysis(previous.copy(rawResultJson = later))
        clearedKeys.forEach { dao.upsertCheckpoint(CreativePersonaCheckpoint(id, it, "current-marker")) }
        val unrelated = CreativePersonaCheckpoint(id, "v$PERSONA_PROMPT_VERSION:chapter:kept", "独立章节素材。")
        dao.upsertCheckpoint(unrelated)
        dao.updateProfile(dao.getProfile(id)!!.copy(status = "COMPOSING_PERSONA", generation = 17))
        repository.restoreHistory(id, history, later)
        val restored = repository.readAnalysis(id)!!
        assertEquals(previous.rawResultJson, restored.rawResultJson)
        assertEquals("COMPLETED", dao.getProfile(id)!!.status)
        assertEquals(18L, dao.getProfile(id)!!.generation)
        clearedKeys.forEach { assertNull("restored history must not retain $it", repository.readCheckpoint(id, it)) }
        assertEquals(settingsRaw, repository.readCheckpoint(id, PersonaAnalysisInputs.KEY))
        assertEquals(unrelated, dao.getCheckpoint(id, unrelated.key))
        assertEquals(sceneIds, dao.getScenes(id).map { it.id })
        assertEquals(source, repository.readSource(id))
        tasks.composePersona(id, 2)
        CreativePersonaAnalysisService(store, model).run(id, dao.getProfile(id)!!.generation)
        assertEquals("PAUSED", dao.getProfile(id)!!.status)
        assertTrue(requests.isEmpty())
    }

    @Test fun explicitCompileClearsFailedPartialOutcomeAndPreservesRefusedInputExclusions() = runBlocking {
        val (id, previous) = completedReport()
        tasks.composePersona(id, 2)
        val generation = dao.getProfile(id)!!.generation
        store.saveCheckpoint(id, generation, writingKey(), "obsolete-success-marker\n旧缓存正文。")
        store.saveCheckpoint(id, generation, "${writingKey()}:outcome",
            """{"fingerprint":"partial-fixture","text":"待补全安全句子。","status":"PARTIAL","errorKind":"OUTPUT_LIMIT","retryable":false,"attempts":2}""")
        val refusalKey = "${writingKey()}:refused-input:stable-refused-hash"
        store.saveCheckpoint(id, generation, refusalKey, "stable-refused-hash")
        store.saveCheckpoint(id, generation, "chapter:kept", "已成功章节笔记。")
        store.stage(id, generation, "FAILED", "创作人格提炼未完成，可单独重新编译", 99)
        tasks.composePersona(id, 2)
        assertEquals("COMPOSING_PERSONA", dao.getProfile(id)!!.status)
        assertTrue(dao.getProfile(id)!!.generation > generation)
        assertNull(store.checkpoint(id, writingKey()))
        assertNull(store.checkpoint(id, "${writingKey()}:outcome"))
        assertEquals("stable-refused-hash", store.checkpoint(id, refusalKey))
        assertEquals("已成功章节笔记。", store.checkpoint(id, "chapter:kept"))
        assertEquals("compose-existing", store.checkpoint(id, PERSONA_WRITING_TASK_KEY))
        assertEquals(previous, repository.readAnalysis(id))
        assertTrue(requests.isEmpty())
    }

    @Test fun resumeReusesACompleteSavedRoleAfterPublicationFailureWithoutAnotherModelCall() = runBlocking {
        val (id, previous) = completedReport()
        tasks.composePersona(id, 2)
        val generation = dao.getProfile(id)!!.generation
        val sql = db.openHelper.writableDatabase
        sql.execSQL("""
            CREATE TRIGGER reject_recovery_role_publish BEFORE UPDATE ON creative_persona_analysis
            WHEN NEW.profileId = $id AND instr(NEW.rawResultJson, 'RECOVERY_COMPLETE_ROLE') > 0
            BEGIN SELECT RAISE(ABORT, 'fixture role publication failure'); END
        """.trimIndent())
        try { CreativePersonaAnalysisService(store, model).run(id, generation) }
        finally { sql.execSQL("DROP TRIGGER reject_recovery_role_publish") }
        assertEquals("FAILED", dao.getProfile(id)!!.status)
        assertEquals(1, requests.size)
        assertEquals(CreativePersonaWritingPrompt.SYSTEM, requests.single().first)
        val savedText = requireNotNull(store.checkpoint(id, writingKey()))
        val savedOutcome = requireNotNull(store.checkpoint(id, "${writingKey()}:outcome"))
        assertTrue(savedText.contains(COMPLETE_ROLE))
        assertEquals(CreativePersonaWritingPersona.read(previous.rawResultJson),
            CreativePersonaWritingPersona.read(repository.readAnalysis(id)!!.rawResultJson))
        val restarted = CreativePersonaTaskController(db, repository, scheduler, model)
        restarted.resume(id)
        assertEquals(savedText, store.checkpoint(id, writingKey()))
        assertEquals(savedOutcome, store.checkpoint(id, "${writingKey()}:outcome"))
        assertEquals(1, requests.size)
        CreativePersonaAnalysisService(store, model).run(id, dao.getProfile(id)!!.generation)
        assertEquals("COMPLETED", dao.getProfile(id)!!.status)
        assertEquals(COMPLETE_ROLE, CreativePersonaWritingPersona.currentText(repository.readAnalysis(id)!!.rawResultJson))
        assertEquals(1, requests.size)
        assertNull(store.checkpoint(id, PERSONA_WRITING_TASK_KEY))
    }

    private suspend fun completedReport(): Pair<Long, CreativePersonaAnalysis> {
        val id = repository.createProfile("恢复边界档案", "边界安全作品", "NOVEL", "fixture.txt", "第一章\n人物选择独立成长。😀")
        val initial = document(1, "关注人物独立选择与承诺的代价。")
        val value = PersonaWritingPersona("保留的AI正文", editedText = "当前人工正文", sourceRevision = initial.revision,
            enabledFingerprint = initial.enabledFingerprint())
        val raw = PersonaDocuments.put(CreativePersonaWritingPersona.put("{\"unknown_root\":true}", value), initial)
        dao.insertAnalysis(CreativePersonaAnalysis(profileId = id, profileSummary = initial.report, dimensionsJson = "{}",
            motifsJson = "[]", contradictionsJson = "[]", emotionalTone = "", rawResultJson = raw, resultVersion = PERSONA_PROMPT_VERSION))
        dao.updateProfile(dao.getProfile(id)!!.copy(status = "COMPLETED", progress = 100,
            analysisStage = "探索报告与扮演正文已完成", generation = 4, analysisModelId = 2,
            sceneAnalysisModelId = 1, promptVersion = PERSONA_PROMPT_VERSION))
        return id to repository.readAnalysis(id)!!
    }

    private fun document(revision: Long, report: String) = PersonaAnalysisDocument(revision = revision, originalReport = report,
        insights = listOf(PersonaInsight("claim", title = "创作判断", originalText = "让独立选择留下持续后果。")),
        coverage = PersonaCoverage(total = 3, complete = 3), roleSourceRevision = revision)
    private fun reportStamp(settings: PersonaAnalysisInputSettings, report: String) =
        "${settings.mode.name}\n${PersonaAnalysisInputs.settingsHash(settings)}\n${PersonaDocuments.hash(report)}"
    private fun stampKey() = "v$PERSONA_PROMPT_VERSION:${PersonaAnalysisInputs.REPORT_STAMP_KEY}"
    private fun writingKey() = "writing:v${CreativePersonaWritingPersona.VERSION}"

    companion object { private const val COMPLETE_ROLE = "RECOVERY_COMPLETE_ROLE：你关注独立选择，并让承担后果改变关系。" }
}
