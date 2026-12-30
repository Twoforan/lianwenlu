package com.lianwenqi.app.creativepersona.background

import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.ai.AiResult
import com.lianwenqi.app.ai.ModelEndpoint
import com.lianwenqi.app.creativepersona.data.*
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

@RunWith(AndroidJUnit4::class)
class CreativePersonaTaskControllerTest {
    private lateinit var db: AppDatabase
    private lateinit var repository: CreativePersonaRepository
    private lateinit var sourceDir: File
    private lateinit var tasks: CreativePersonaTaskController
    private lateinit var model: CreativePersonaModelService
    private val scheduled = mutableListOf<Pair<Long, Long>>()
    private val cancelled = mutableListOf<Pair<Long, Long>>()
    private var cancelFailure: Exception? = null
    private var networkCalls = 0
    private val dao get() = db.creativePersonaDao()

    @Before fun setup() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        sourceDir = File(context.cacheDir, "persona-controller-${UUID.randomUUID()}")
        repository = CreativePersonaRepository(db, sourceDir)
        val scheduler = object : CreativePersonaScheduler {
            override suspend fun enqueue(profileId: Long, generation: Long) { scheduled += profileId to generation }
            override suspend fun cancel(profileId: Long, generation: Long) {
                cancelled += profileId to generation
                cancelFailure?.let { throw it }
            }
        }
        model = CreativePersonaModelService(
            { ModelEndpoint(Provider(name = "fixture", baseUrl = "https://example.invalid"), modelName = "fixture") },
            { _, _ -> networkCalls++; AiResult.fail("测试禁止联网") }
        )
        tasks = CreativePersonaTaskController(db, repository, scheduler, model)
    }
    @After fun teardown() { db.close(); sourceDir.deleteRecursively() }
    private suspend fun create() = repository.createProfile("测试", "作品", "NOVEL", "source.txt", "第一章\n人物选择隐瞒。\n第二章\n信任因此破裂。")
    private fun store() = RoomCreativePersonaProcessingStore(db, repository)

    @Test fun commandsPersistBeforeSchedulingAndPauseFencesOldGeneration() = runBlocking {
        val id = create()
        tasks.start(id, 1, 2)
        val initial = requireNotNull(dao.getProfile(id))
        assertEquals("ANALYZING_SCENES", initial.status)
        assertEquals(PERSONA_PROMPT_VERSION, initial.promptVersion)
        assertEquals(listOf(id to initial.generation), scheduled)
        tasks.pause(id)
        val paused = requireNotNull(dao.getProfile(id))
        assertEquals("PAUSED", paused.status)
        assertEquals(initial.generation + 1, paused.generation)
        assertEquals(listOf(id to initial.generation), cancelled)
        tasks.resume(id)
        assertTrue(requireNotNull(dao.getProfile(id)).generation > paused.generation)
        assertEquals(0, networkCalls)
    }

    @Test fun legacyInputChangesOnlyOnNewAutomaticAnalysis() = runBlocking {
        val id = create()
        val restricted = PersonaAnalysisInputSettings(mode = PersonaAnalysisInputMode.CONFIRMED_SUMMARY)
        tasks.configureInput(id, restricted)
        tasks.start(id, 1, 2)
        tasks.pause(id)
        tasks.resume(id)
        assertEquals(restricted, tasks.inputSettings(id))
        tasks.pause(id)
        tasks.start(id, 3, 4, useAutomaticInput = true)
        assertEquals(PersonaAnalysisInputMode.AUTO_ABSTRACT, tasks.inputSettings(id).mode)
        val profile = requireNotNull(dao.getProfile(id))
        assertEquals(3L, profile.sceneAnalysisModelId)
        assertEquals(4L, profile.analysisModelId)
        assertEquals(0, networkCalls)
    }

    @Test fun repeatedStartIsRejectedWhileRunning() = runBlocking {
        val id = create()
        tasks.start(id, 1, 2)
        assertTrue(runCatching { tasks.start(id, 1, 2) }.exceptionOrNull() is IllegalArgumentException)
        assertEquals(1, scheduled.size)
    }

    @Test fun reanalysisArchivesOldProcessingButRetainsSourceIdentityAndCurrentReport() = runBlocking {
        val id = create()
        val first = dao.getScenes(id).first()
        dao.updateScene(first.copy(status = "COMPLETED", summary = "旧场景", analysisJson = "{\"legacy\":true}"))
        dao.insertAnalysis(personaTestAnalysis(id, "当前有效报告"))
        dao.upsertCheckpoint(CreativePersonaCheckpoint(id, "v2:work", "旧草稿"))
        dao.updateProfile(dao.getProfile(id)!!.copy(status = "COMPLETED"))
        tasks.start(id, 1, 2, reanalyze = true)
        assertEquals(first.id, dao.getScenes(id).first().id)
        assertEquals("PENDING", dao.getScenes(id).first().status)
        assertEquals("", dao.getScenes(id).first().analysisJson)
        assertNull(dao.getCheckpoint(id, "v2:work"))
        assertEquals("当前有效报告", dao.getAnalysis(id)?.profileSummary)
        val archived = repository.getHistory(dao.getHistoryForProfile(id).single().id)!!
        assertEquals(2, archived.version)
        assertTrue(archived.payloadJson.contains("旧场景"))
        assertTrue(archived.payloadJson.contains("旧草稿"))
        assertTrue(archived.payloadJson.contains("当前有效报告"))
        assertTrue(repository.readSource(id).contains("人物选择"))
    }

    @Test fun changedWorkModelKeepsSuccessfulSceneNotesAndUnfinishedScenePartCheckpoints() = runBlocking {
        val id = create()
        tasks.start(id, 1, 2)
        tasks.pause(id)
        val scenes = dao.getScenes(id)
        val scene = scenes.first()
        val unfinished = scenes.last()
        dao.updateScene(scene.copy(status = "COMPLETED", summary = "自然中文素材", analysisJson = ""))
        dao.updateScene(unfinished.copy(status = "FAILED", errorMessage = "后半段暂时失败"))
        val partKey = "v$PERSONA_PROMPT_VERSION:scene:${unfinished.id}:part:0"
        dao.upsertCheckpoint(CreativePersonaCheckpoint(id, "v$PERSONA_PROMPT_VERSION:work", "旧模型草稿及指纹"))
        dao.upsertCheckpoint(CreativePersonaCheckpoint(id, partKey, "成功的原文前半段素材"))
        tasks.start(id, 1, 3)
        assertEquals("自然中文素材", dao.getScenes(id).first().summary)
        assertEquals("COMPLETED", dao.getScenes(id).first().status)
        assertEquals("FAILED", dao.getScene(unfinished.id)?.status)
        assertEquals("旧模型草稿及指纹", dao.getCheckpoint(id, "v$PERSONA_PROMPT_VERSION:work")?.contentJson)
        assertEquals("成功的原文前半段素材", dao.getCheckpoint(id, partKey)?.contentJson)
        assertEquals(3L, dao.getProfile(id)?.analysisModelId)
    }

    @Test fun pausedRunCannotPublishLateResponse() = runBlocking {
        val id = create()
        tasks.start(id, 1, 2)
        val generation = dao.getProfile(id)!!.generation
        val current = insertWritingReport(id)
        tasks.pause(id)
        assertTrue(runCatching {
            store().publish(id, generation, PersonaWritingPersona("迟到结果"), "test", current.rawResultJson)
        }.exceptionOrNull() is PersonaRunSuperseded)
        assertEquals(current, dao.getAnalysis(id))
    }

    @Test fun failedPublicationRollsBackCurrentBodyLegacyRowsHistoryAndMarker() = runBlocking {
        val id = create()
        val current = completedReport(id)
        seedLegacyChildren(id)
        tasks.composePersona(id, 2)
        val generation = dao.getProfile(id)!!.generation
        val before = dao.getDetails(id)
        val histories = dao.getHistoryForProfile(id)
        val checkpoints = dao.getCheckpoints(id)
        val sqlite = db.openHelper.writableDatabase
        sqlite.execSQL("""
            CREATE TRIGGER fail_persona_publish BEFORE UPDATE ON creative_persona_analysis
            WHEN NEW.profileId = $id BEGIN SELECT RAISE(ABORT, 'fixture publication failure'); END
        """.trimIndent())
        try {
            val failure = runCatching {
                store().publish(id, generation, PersonaWritingPersona("不能部分生效", material = "新素材"), "test", current.rawResultJson)
            }.exceptionOrNull()
            assertTrue(failure is SQLiteConstraintException)
            assertTrue(failure?.message.orEmpty().contains("fixture publication failure"))
        } finally {
            sqlite.execSQL("DROP TRIGGER fail_persona_publish")
        }
        assertEquals(before, dao.getDetails(id))
        assertEquals(histories, dao.getHistoryForProfile(id))
        assertEquals(checkpoints, dao.getCheckpoints(id))
        assertEquals("COMPOSING_PERSONA", dao.getProfile(id)?.status)
    }

    @Test fun firstPublicationUsesNullableRawCasAndSavesPlainPersonaWithoutSixDimensionResults() = runBlocking {
        val id = create()
        tasks.start(id, 1, 2)
        val generation = dao.getProfile(id)!!.generation
        val scenes = dao.getScenes(id)
        val source = repository.readSource(id)
        val value = PersonaWritingPersona("自由中文人格\n没有固定六维。", material = "可供重新提炼的自然中文素材")
        store().publish(id, generation, value, "test-model", null)
        val published = dao.getAnalysis(id)!!
        assertEquals(PERSONA_PROMPT_VERSION, published.resultVersion)
        assertEquals(value, CreativePersonaWritingPersona.read(published.rawResultJson))
        assertEquals(value.text, CreativePersonaRuleRetriever(db).getWritingPersona(id))
        assertEquals("{}", published.dimensionsJson)
        assertEquals("[]", published.motifsJson)
        assertEquals("[]", published.contradictionsJson)
        assertEquals("test-model", published.modelName)
        assertTrue(dao.getTraits(id).isEmpty())
        assertTrue(dao.getRules(id).isEmpty())
        assertTrue(dao.getEvidence(id).isEmpty())
        assertTrue(dao.getCharacters(id).isEmpty())
        assertEquals("COMPLETED", dao.getProfile(id)?.status)
        assertEquals(generation, dao.getProfile(id)?.generation)
        assertEquals(scenes, dao.getScenes(id))
        assertEquals(source, repository.readSource(id))
        val histories = dao.getHistoryForProfile(id)
        assertTrue(runCatching {
            store().publish(id, generation, PersonaWritingPersona("重复发布"), "test", null)
        }.exceptionOrNull() is PersonaRunSuperseded)
        assertEquals(published, dao.getAnalysis(id))
        assertEquals(histories, dao.getHistoryForProfile(id))
    }

    @Test fun deleteCancelsRunAndCascadesWithoutTouchingOtherProfile() = runBlocking {
        val first = create()
        val other = create()
        tasks.start(first, 1, 2)
        tasks.delete(first)
        assertNull(dao.getProfile(first))
        assertTrue(dao.getScenes(first).isEmpty())
        assertNotNull(dao.getProfile(other))
        assertEquals(1, cancelled.size)
        assertTrue(repository.readSource(other).isNotBlank())
    }

    @Test fun deleteStillCleansProfileAndSourceWhenSchedulerCancellationFails() = runBlocking {
        val id = create()
        val other = create()
        tasks.start(id, 1, 2)
        val profile = dao.getProfile(id)!!
        val sourceFile = File(sourceDir, requireNotNull(profile.sourceContentRef))
        insertWritingReport(id)
        dao.upsertCheckpoint(CreativePersonaCheckpoint(id, "v$PERSONA_PROMPT_VERSION:work", "旧检查点"))
        cancelFailure = java.io.IOException("fixture scheduler failure")
        tasks.delete(id)
        assertEquals(listOf(id to profile.generation), cancelled)
        assertNull(dao.getProfile(id))
        assertTrue(dao.getChapters(id).isEmpty())
        assertTrue(dao.getScenes(id).isEmpty())
        assertNull(dao.getAnalysis(id))
        assertTrue(dao.getCheckpoints(id).isEmpty())
        assertFalse(sourceFile.exists())
        assertNotNull(dao.getProfile(other))
        assertTrue(repository.readSource(other).isNotBlank())
        assertEquals(0, networkCalls)
    }

    @Test fun deleteDoesNotRemoveDataWhenPersistingFenceFails() = runBlocking {
        val id = create()
        tasks.start(id, 1, 2)
        val before = dao.getDetails(id)
        val source = repository.readSource(id)
        val sqlite = db.openHelper.writableDatabase
        sqlite.execSQL("""
            CREATE TRIGGER fail_persona_delete_fence BEFORE UPDATE ON creative_persona_profile
            WHEN NEW.id = $id AND NEW.status = 'CANCELLED'
            BEGIN SELECT RAISE(ABORT, 'fixture fence failure'); END
        """.trimIndent())
        try {
            val failure = runCatching { tasks.delete(id) }.exceptionOrNull()
            assertTrue(failure is SQLiteConstraintException)
            assertTrue(failure?.message.orEmpty().contains("fixture fence failure"))
        } finally {
            sqlite.execSQL("DROP TRIGGER fail_persona_delete_fence")
        }
        assertEquals(before, dao.getDetails(id))
        assertEquals(source, repository.readSource(id))
        assertTrue(cancelled.isEmpty())
    }

    @Test fun oldPromptRunIsFencedBeforeStartupRecoveryAndCannotPublish() = runBlocking {
        val id = create()
        tasks.start(id, 1, 2)
        val profile = dao.getProfile(id)!!
        dao.updateProfile(profile.copy(promptVersion = PERSONA_PROMPT_VERSION - 1))
        val current = insertWritingReport(id)
        val before = dao.getDetails(id)
        assertTrue(runCatching {
            CreativePersonaAnalysisService(store(), model).run(id, profile.generation)
        }.exceptionOrNull() is PersonaRunSuperseded)
        assertTrue(runCatching {
            store().publish(id, profile.generation, PersonaWritingPersona("过期协议结果"), "test", current.rawResultJson)
        }.exceptionOrNull() is PersonaRunSuperseded)
        assertEquals(before, dao.getDetails(id))
        assertEquals(0, networkCalls)
    }

    @Test fun oldPromptRecoveryWaitsForManualResumeThenReparsesLegacySceneJson() = runBlocking {
        val id = create()
        tasks.start(id, 1, 2)
        val profile = dao.getProfile(id)!!
        val scene = dao.getScenes(id).first()
        dao.updateScene(scene.copy(status = "COMPLETED", summary = "旧协议场景", analysisJson = "{\"legacy\":true}"))
        dao.upsertCheckpoint(CreativePersonaCheckpoint(id, "v2:work", "旧协议检查点"))
        dao.insertAnalysis(personaTestAnalysis(id, "旧有效报告"))
        dao.updateProfile(profile.copy(promptVersion = 2))
        scheduled.clear()
        tasks.recover()
        val stopped = dao.getProfile(id)!!
        assertEquals("FAILED", stopped.status)
        assertTrue(stopped.analysisStage.contains("手动继续"))
        assertEquals(profile.generation, stopped.generation)
        assertEquals(2, stopped.promptVersion)
        assertEquals("COMPLETED", dao.getScene(scene.id)?.status)
        assertEquals("旧协议检查点", dao.getCheckpoint(id, "v2:work")?.contentJson)
        assertTrue(scheduled.isEmpty())

        tasks.resume(id)
        val resumed = dao.getProfile(id)!!
        assertEquals("ANALYZING_SCENES", resumed.status)
        assertEquals(PERSONA_PROMPT_VERSION, resumed.promptVersion)
        assertTrue(resumed.generation > stopped.generation)
        assertEquals("PENDING", dao.getScene(scene.id)?.status)
        assertEquals("", dao.getScene(scene.id)?.analysisJson)
        assertNull(dao.getCheckpoint(id, "v2:work"))
        assertEquals("旧有效报告", dao.getAnalysis(id)?.profileSummary)
        assertEquals(listOf(id to resumed.generation), scheduled)
        assertEquals(0, networkCalls)
    }

    @Test fun checkpointNamespaceAndTaskMarkerKeepStaleWritesOut() = runBlocking {
        val id = create()
        tasks.start(id, 1, 2)
        val generation = dao.getProfile(id)!!.generation
        val store = store()
        dao.upsertCheckpoint(CreativePersonaCheckpoint(id, "v2:work", "旧协议缓存"))
        assertNull(store.checkpoint(id, "work"))
        store.saveCheckpoint(id, generation, "work", "新版中文素材")
        store.saveCheckpoint(id, generation, PERSONA_WRITING_TASK_KEY, "compose-existing")
        assertEquals("新版中文素材", store.checkpoint(id, "work"))
        assertEquals("旧协议缓存", dao.getCheckpoint(id, "v2:work")!!.contentJson)
        assertEquals("新版中文素材", dao.getCheckpoint(id, "v$PERSONA_PROMPT_VERSION:work")!!.contentJson)
        assertNotNull(dao.getCheckpoint(id, PERSONA_WRITING_TASK_KEY))
        assertNull(dao.getCheckpoint(id, "v$PERSONA_PROMPT_VERSION:$PERSONA_WRITING_TASK_KEY"))
        tasks.pause(id)
        assertTrue(runCatching { store.saveCheckpoint(id, generation, "work", "迟到缓存") }.exceptionOrNull() is PersonaRunSuperseded)
        assertEquals("新版中文素材", dao.getCheckpoint(id, "v$PERSONA_PROMPT_VERSION:work")!!.contentJson)
        dao.updateProfile(dao.getProfile(id)!!.copy(promptVersion = 2))
        assertNull(store.checkpoint(id, "work"))
        assertEquals(0, networkCalls)
    }

    @Test fun archiveFailureStopsReanalysisBeforeResetOrScheduling() = runBlocking {
        val id = create()
        val scene = dao.getScenes(id).first()
        dao.updateScene(scene.copy(status = "COMPLETED", summary = "旧场景", analysisJson = "旧结果"))
        dao.insertAnalysis(personaTestAnalysis(id, "当前报告"))
        dao.upsertCheckpoint(CreativePersonaCheckpoint(id, "v2:work", "不能删除的检查点"))
        dao.updateProfile(dao.getProfile(id)!!.copy(status = "COMPLETED", generation = 7))
        val before = dao.getDetails(id)
        val checkpoints = dao.getCheckpoints(id)
        val sqlite = db.openHelper.writableDatabase
        sqlite.execSQL("CREATE TRIGGER reject_runtime_history BEFORE INSERT ON creative_persona_history BEGIN SELECT RAISE(ABORT, 'archive failed'); END")
        try {
            assertTrue(runCatching { tasks.start(id, 1, 2, reanalyze = true) }.isFailure)
        } finally { sqlite.execSQL("DROP TRIGGER reject_runtime_history") }
        assertEquals(before, dao.getDetails(id))
        assertEquals(checkpoints, dao.getCheckpoints(id))
        assertTrue(dao.getHistoryForProfile(id).isEmpty())
        assertTrue(scheduled.isEmpty())
        assertEquals(0, networkCalls)
    }

    @Test fun standaloneCanStartFromEveryLegacyReportWithoutDimensionsConfidenceOrEvidence() = runBlocking {
        for (version in listOf(1, 2)) {
            val id = create()
            completedReport(id, legacyVersion = version)
            val before = dao.getAnalysis(id)
            tasks.composePersona(id, 2)
            val profile = dao.getProfile(id)!!
            assertEquals("COMPOSING_PERSONA", profile.status)
            assertEquals(PERSONA_PROMPT_VERSION, profile.promptVersion)
            assertEquals(before, dao.getAnalysis(id))
            assertNotNull(dao.getCheckpoint(id, PERSONA_WRITING_TASK_KEY))
            assertTrue(dao.getTraits(id).isEmpty())
            assertTrue(dao.getRules(id).isEmpty())
            assertTrue(dao.getEvidence(id).isEmpty())
            assertEquals(version, dao.getHistoryForProfile(id).single().version)
        }
        assertEquals(2, scheduled.size)
        assertEquals(0, networkCalls)
    }

    @Test fun freshPersonaCompositionClearsOnlyItsCacheAndArchivesPreviousBody() = runBlocking {
        val id = create()
        val analysis = completedReport(id)
        val scenes = dao.getScenes(id)
        val retained = listOf(
            CreativePersonaCheckpoint(id, "v$PERSONA_PROMPT_VERSION:work", "成功章节素材"),
            CreativePersonaCheckpoint(id, "v2:work", "旧协议资料"),
            CreativePersonaCheckpoint(id, "edit:v2:dimension-original:INTIMACY_BELIEF", "历史人工备份")
        )
        dao.upsertCheckpoint(CreativePersonaCheckpoint(id, writingCacheKey(), "旧人格缓存"))
        retained.forEach { dao.upsertCheckpoint(it) }
        val generation = dao.getProfile(id)!!.generation
        tasks.composePersona(id, 2)
        val composing = dao.getProfile(id)!!
        assertEquals("COMPOSING_PERSONA", composing.status)
        assertTrue(composing.generation > generation)
        assertEquals(listOf(id to composing.generation), scheduled)
        assertNotNull(dao.getCheckpoint(id, PERSONA_WRITING_TASK_KEY))
        assertNull(dao.getCheckpoint(id, writingCacheKey()))
        retained.forEach { assertEquals(it, dao.getCheckpoint(id, it.key)) }
        assertEquals(scenes, dao.getScenes(id))
        assertEquals(analysis, dao.getAnalysis(id))
        val archived = repository.getHistory(dao.getHistoryForProfile(id).single().id)!!
        assertTrue(archived.payloadJson.contains("旧人格缓存"))
        assertTrue(archived.payloadJson.contains("旧人格正文"))
        assertEquals(0, networkCalls)
    }

    @Test fun standalonePauseResumeAndModelChangeKeepSuccessfulOutputAndSceneCheckpoints() = runBlocking {
        val id = create()
        val analysis = completedReport(id)
        val scenes = dao.getScenes(id)
        tasks.composePersona(id, 2)
        val initial = dao.getProfile(id)!!
        val store = store()
        val writingKey = "writing:v${CreativePersonaWritingPersona.VERSION}"
        val scenePartKey = "scene:${scenes.first().id}:part:0"
        // A successful compiler checkpoint includes both fingerprinted prose and its typed outcome.
        val retainedCheckpoints = listOf(
            writingKey to "writing-success-fixture\n成功人格响应",
            "$writingKey:outcome" to """{"fingerprint":"writing-success-fixture","text":"成功人格响应","status":"COMPLETED","errorKind":"","retryable":false,"attempts":1}""",
            "work" to "成功章节素材",
            "$scenePartKey:outcome" to """{"fingerprint":"scene-success-fixture","text":"成功场景分片素材","status":"COMPLETED","errorKind":"","retryable":false,"attempts":1}"""
        )
        retainedCheckpoints.forEach { (key, text) -> store.saveCheckpoint(id, initial.generation, key, text) }
        tasks.pause(id)
        val paused = dao.getProfile(id)!!
        assertEquals("PAUSED", paused.status)
        assertTrue(paused.analysisStage.startsWith("创作人格提炼"))
        assertEquals(listOf(id to initial.generation), cancelled)
        assertTrue(runCatching {
            store.publish(id, initial.generation, PersonaWritingPersona("迟到正文"), "test", analysis.rawResultJson)
        }.exceptionOrNull() is PersonaRunSuperseded)
        assertEquals(analysis, dao.getAnalysis(id))

        tasks.resume(id)
        val resumed = dao.getProfile(id)!!
        assertEquals("COMPOSING_PERSONA", resumed.status)
        assertTrue(resumed.generation > paused.generation)
        retainedCheckpoints.forEach { (key, text) -> assertEquals(text, store.checkpoint(id, key)) }
        assertEquals(scenes, dao.getScenes(id))
        tasks.pause(id)
        tasks.composePersona(id, 3)
        val changed = dao.getProfile(id)!!
        assertEquals(3L, changed.analysisModelId)
        assertEquals(1L, changed.sceneAnalysisModelId)
        assertEquals("COMPOSING_PERSONA", changed.status)
        retainedCheckpoints.forEach { (key, text) -> assertEquals(text, store.checkpoint(id, key)) }
        assertEquals(analysis, dao.getAnalysis(id))
        scheduled.clear()
        tasks.recover()
        assertEquals(listOf(id to changed.generation), scheduled)
        retainedCheckpoints.forEach { (key, text) -> assertEquals(text, store.checkpoint(id, key)) }
        assertEquals(scenes, dao.getScenes(id))
        assertEquals(0, networkCalls)
    }

    @Test fun standaloneResumeKeepsPartialOutcomeUntilExplicitCompileRetry() = runBlocking {
        val id = create()
        val analysis = completedReport(id)
        val scenes = dao.getScenes(id)
        tasks.composePersona(id, 2)
        val generation = dao.getProfile(id)!!.generation
        val store = store()
        val writingKey = "writing:v${CreativePersonaWritingPersona.VERSION}"
        val partialKey = "$writingKey:outcome"
        val partial = """{"fingerprint":"writing-partial-fixture","text":"待补全的安全句子。","status":"PARTIAL","errorKind":"OUTPUT_LIMIT","retryable":true,"attempts":2}"""
        val refusalKey = "$writingKey:refused-input:earlier-refused-hash"
        val scenePartKey = "scene:${scenes.first().id}:part:0:outcome"
        val scenePart = """{"fingerprint":"scene-success-fixture","text":"成功场景分片素材","status":"COMPLETED","errorKind":"","retryable":false,"attempts":1}"""
        store.saveCheckpoint(id, generation, partialKey, partial)
        store.saveCheckpoint(id, generation, refusalKey, "earlier-refused-hash")
        store.saveCheckpoint(id, generation, scenePartKey, scenePart)
        tasks.pause(id)

        tasks.resume(id)
        val resumed = dao.getProfile(id)!!
        assertEquals("COMPOSING_PERSONA", resumed.status)
        assertTrue(resumed.generation > generation)
        assertEquals(partial, store.checkpoint(id, partialKey))
        assertEquals("earlier-refused-hash", store.checkpoint(id, refusalKey))
        assertEquals(scenePart, store.checkpoint(id, scenePartKey))
        assertEquals(analysis, dao.getAnalysis(id))
        tasks.pause(id)

        tasks.composePersona(id, 2)
        val retried = dao.getProfile(id)!!
        assertEquals("COMPOSING_PERSONA", retried.status)
        assertTrue(retried.generation > resumed.generation)
        assertNull(store.checkpoint(id, partialKey))
        assertNull(store.checkpoint(id, writingKey))
        assertEquals("earlier-refused-hash", store.checkpoint(id, refusalKey))
        assertEquals(scenePart, store.checkpoint(id, scenePartKey))
        assertNotNull(store.checkpoint(id, PERSONA_WRITING_TASK_KEY))
        assertEquals(scenes, dao.getScenes(id))
        assertEquals(analysis, dao.getAnalysis(id))
        assertEquals(0, networkCalls)
    }

    @Test fun unfinishedFullAnalysisCannotBeReplacedByStandaloneComposition() = runBlocking {
        val id = create()
        completedReport(id)
        dao.upsertCheckpoint(CreativePersonaCheckpoint(id, writingCacheKey(), "旧人格缓存"))
        dao.upsertCheckpoint(CreativePersonaCheckpoint(id, "v$PERSONA_PROMPT_VERSION:work", "暂停中的全书素材"))
        for (status in listOf("PAUSED", "FAILED", "CANCELLED")) {
            dao.updateProfile(dao.getProfile(id)!!.copy(status = status, analysisStage = "章节整理中断", progress = 74))
            val before = dao.getDetails(id)
            val checkpoints = dao.getCheckpoints(id)
            val histories = dao.getHistoryForProfile(id)
            assertTrue(runCatching { tasks.composePersona(id, 3) }.exceptionOrNull() is IllegalArgumentException)
            assertEquals(before, dao.getDetails(id))
            assertEquals(checkpoints, dao.getCheckpoints(id))
            assertEquals(histories, dao.getHistoryForProfile(id))
            assertNull(dao.getCheckpoint(id, PERSONA_WRITING_TASK_KEY))
        }
        assertTrue(scheduled.isEmpty())
        assertEquals(0, networkCalls)
    }

    @Test fun publicationCasPreservesNewBodyThenAtomicallyArchivesLegacyRowsOnSuccess() = runBlocking {
        val id = create()
        val analysis = completedReport(id)
        seedLegacyChildren(id)
        val scenes = dao.getScenes(id)
        tasks.composePersona(id, 2)
        val generation = dao.getProfile(id)!!.generation
        val histories = dao.getHistoryForProfile(id)
        val oldValue = requireNotNull(CreativePersonaWritingPersona.read(analysis.rawResultJson))
        val concurrent = analysis.copy(rawResultJson = CreativePersonaWritingPersona.put(
            analysis.rawResultJson, oldValue.copy(editedText = "并发保存的人工正文")))
        dao.updateAnalysis(concurrent)
        val before = dao.getDetails(id)
        val value = PersonaWritingPersona("新提炼正文", material = "重新提炼保留的自然中文素材")
        for (staleRaw in listOf(null, analysis.rawResultJson)) {
            assertTrue(runCatching { store().publish(id, generation, value, "test", staleRaw) }.exceptionOrNull() is IllegalArgumentException)
            assertEquals(before, dao.getDetails(id))
            assertEquals(histories, dao.getHistoryForProfile(id))
            assertNotNull(dao.getCheckpoint(id, PERSONA_WRITING_TASK_KEY))
        }
        store().publish(id, generation, value, "new-model", concurrent.rawResultJson)
        val published = dao.getAnalysis(id)!!
        assertEquals(value, CreativePersonaWritingPersona.read(published.rawResultJson))
        assertEquals(PERSONA_PROMPT_VERSION, published.resultVersion)
        assertEquals(value.text, CreativePersonaRuleRetriever(db).getWritingPersona(id))
        assertEquals("COMPLETED", dao.getProfile(id)?.status)
        assertEquals(generation, dao.getProfile(id)?.generation)
        assertNull(dao.getCheckpoint(id, PERSONA_WRITING_TASK_KEY))
        assertEquals(1, dao.getTraits(id).size)
        assertEquals(1, dao.getRules(id).size)
        assertEquals(1, dao.getEvidence(id).size)
        assertEquals(1, dao.getCharacters(id).size)
        assertEquals(scenes, dao.getScenes(id))
        val afterHistory = dao.getHistoryForProfile(id)
        assertEquals(histories.size + 1, afterHistory.size)
        val archived = repository.getHistory(afterHistory.first().id)!!
        assertTrue(archived.payloadJson.contains("并发保存的人工正文"))
        assertTrue(archived.payloadJson.contains("旧规则"))
        assertTrue(archived.payloadJson.contains("旧人物"))
        assertTrue(archived.payloadJson.contains(PERSONA_WRITING_TASK_KEY))
        assertTrue(histories.all { old -> afterHistory.any { it.id == old.id } })
        assertEquals(0, networkCalls)
    }

    @Test fun oldStandaloneRecoveryKeepsTaskMarkerAndResumesWithoutSceneModel() = runBlocking {
        val id = create()
        val analysis = completedReport(id, legacyVersion = 2)
        tasks.composePersona(id, 2)
        val running = dao.getProfile(id)!!
        dao.updateProfile(running.copy(promptVersion = 2, sceneAnalysisModelId = null))
        val scenes = dao.getScenes(id)
        val marker = requireNotNull(dao.getCheckpoint(id, PERSONA_WRITING_TASK_KEY))
        dao.upsertCheckpoint(CreativePersonaCheckpoint(id, "v2:writing:v1", "旧提炼中间结果"))
        scheduled.clear()

        tasks.recover()

        val stopped = dao.getProfile(id)!!
        assertEquals("FAILED", stopped.status)
        assertEquals("创作人格提炼：处理方式已更新，请手动继续", stopped.analysisStage)
        assertEquals(running.generation, stopped.generation)
        assertEquals(2, stopped.promptVersion)
        assertNull(stopped.sceneAnalysisModelId)
        assertEquals(marker, dao.getCheckpoint(id, PERSONA_WRITING_TASK_KEY))
        assertTrue(scheduled.isEmpty())
        assertEquals(analysis, dao.getAnalysis(id))

        tasks.resume(id)

        val resumed = dao.getProfile(id)!!
        assertEquals("COMPOSING_PERSONA", resumed.status)
        assertEquals(PERSONA_PROMPT_VERSION, resumed.promptVersion)
        assertTrue(resumed.generation > stopped.generation)
        assertNull(resumed.sceneAnalysisModelId)
        assertEquals(marker, dao.getCheckpoint(id, PERSONA_WRITING_TASK_KEY))
        assertEquals("旧提炼中间结果", dao.getCheckpoint(id, "v2:writing:v1")?.contentJson)
        assertEquals(scenes, dao.getScenes(id))
        assertEquals(analysis, dao.getAnalysis(id))
        assertEquals(listOf(id to resumed.generation), scheduled)
        assertEquals(0, networkCalls)
    }

    @Test fun recoverySchedulesOnlyActiveProfilesUsingPersistedGeneration() = runBlocking {
        val running = create()
        val paused = create()
        val completed = create()
        tasks.start(running, 1, 2)
        tasks.start(paused, 1, 2)
        tasks.pause(paused)
        dao.updateProfile(dao.getProfile(completed)!!.copy(status = "COMPLETED"))
        scheduled.clear()
        tasks.recover()
        assertEquals(listOf(running to dao.getProfile(running)!!.generation), scheduled)
        assertEquals(0, networkCalls)
    }

    @Test fun confirmedInputPersistsAndInvalidatesOnlyAffectedSceneAndChapter() = runBlocking {
        val id = create()
        completedReport(id)
        val scenes = dao.getScenes(id)
        assertTrue(scenes.size >= 2)
        val first = scenes.first()
        val other = scenes.last()
        val untouchedChapter = dao.getChapter(other.chapterId)
        val settings = PersonaAnalysisInputSettings(supplements = mapOf(first.id to "甲决定承担选择的后果。"))
        tasks.configureInput(id, settings)
        assertEquals(settings, tasks.inputSettings(id))
        assertEquals("PENDING", dao.getScene(first.id)?.status)
        assertEquals("", dao.getScene(first.id)?.summary)
        assertEquals(other, dao.getScene(other.id))
        assertEquals(untouchedChapter, dao.getChapter(other.chapterId))
        val confirmed = settings.copy(mode = PersonaAnalysisInputMode.CONFIRMED_SUMMARY,
            confirmedSummaries = mapOf(first.id to "只允许发送的已确认概要。"))
        tasks.configureInput(id, confirmed)
        val previews = tasks.inputPreview(id)
        assertTrue(previews.first { it.sceneId == first.id }.text.contains("只允许发送的已确认概要"))
        assertTrue(previews.first { it.sceneId == other.id }.waitingForSummary)
        assertTrue(dao.getScenes(id).all { it.status == "PENDING" })
        tasks.start(id, 1, 2, reanalyze = true)
        assertEquals(confirmed, tasks.inputSettings(id))
        assertEquals(0, networkCalls)
    }

    @Test fun rejectedInputSafetyMarkerSurvivesExplicitReanalysisWithoutPromptNamespace() = runBlocking {
        val id = create()
        tasks.start(id, 1, 2)
        val generation = dao.getProfile(id)!!.generation
        val key = "scene:${dao.getScenes(id).first().id}:part:0:refused-input"
        store().saveCheckpoint(id, generation, key, "stable-safe-input-hash")
        assertNotNull(dao.getCheckpoint(id, key))
        assertNull(dao.getCheckpoint(id, "v$PERSONA_PROMPT_VERSION:$key"))
        tasks.pause(id)
        tasks.start(id, 1, 3, reanalyze = true)
        assertEquals("stable-safe-input-hash", store().checkpoint(id, key))
        assertEquals(0, networkCalls)
    }

    @Test fun reportCommitPreservesOldEditedRoleUnknownFieldsAndLegacyRowsThenPublishKeepsReport() = runBlocking {
        val id = create()
        val previous = completedReport(id)
        seedLegacyChildren(id)
        val oldRole = PersonaWritingPersona("旧AI正文", editedText = "旧人工正文")
        val rawBefore = CreativePersonaWritingPersona.put("{\"future_root\":{\"keep\":true}}", oldRole)
        dao.updateAnalysis(previous.copy(rawResultJson = rawBefore))
        tasks.composePersona(id, 2)
        val generation = dao.getProfile(id)!!.generation
        val document = PersonaAnalysisDocument(revision = 1, originalReport = "新探索报告", insights = listOf(
            PersonaInsight("enabled", title = "启用观点", originalText = "关注承诺的代价。")),
            coverage = PersonaCoverage(total = 2, complete = 2))
        val raw = store().saveReport(id, generation, document, rawBefore)
        assertEquals("新探索报告", repository.readAnalysis(id)!!.profileSummary)
        assertEquals(oldRole, CreativePersonaWritingPersona.read(raw))
        assertNull(CreativePersonaWritingPersona.currentText(raw))
        assertTrue(raw.contains("future_root"))
        assertNotNull(dao.getCheckpoint(id, PERSONA_WRITING_TASK_KEY))
        assertEquals(1, dao.getTraits(id).size)
        store().publish(id, generation, PersonaWritingPersona("新完整正文", sourceRevision = 1,
            enabledFingerprint = document.enabledFingerprint()), "fake", raw)
        val published = repository.readAnalysis(id)!!
        val saved = PersonaDocuments.read(published.rawResultJson)!!
        assertEquals("新探索报告", saved.originalReport)
        assertEquals(document.insights, saved.insights)
        assertEquals(1L, saved.roleSourceRevision)
        assertFalse(saved.roleInvalidated)
        assertEquals("新完整正文", CreativePersonaWritingPersona.currentText(published.rawResultJson))
        assertTrue(published.rawResultJson.contains("future_root"))
        assertEquals(1, dao.getTraits(id).size); assertEquals(1, dao.getRules(id).size)
        assertEquals(1, dao.getEvidence(id).size); assertEquals(1, dao.getCharacters(id).size)
        assertTrue(dao.getHistoryForProfile(id).size >= 3)
    }

    @Test fun reportArchiveFailureRollsBackNewRevisionAndTaskMarker() = runBlocking {
        val id = create()
        val previous = completedReport(id)
        tasks.composePersona(id, 2)
        val generation = dao.getProfile(id)!!.generation
        val before = dao.getDetails(id)
        val checkpoints = dao.getCheckpoints(id)
        val histories = dao.getHistoryForProfile(id)
        val sqlite = db.openHelper.writableDatabase
        sqlite.execSQL("CREATE TRIGGER reject_new_report_archive BEFORE INSERT ON creative_persona_history BEGIN SELECT RAISE(ABORT, 'fixture archive failure'); END")
        try {
            assertTrue(runCatching { store().saveReport(id, generation,
                PersonaAnalysisDocument(originalReport = "不能部分提交的新报告"), previous.rawResultJson) }.isFailure)
        } finally { sqlite.execSQL("DROP TRIGGER reject_new_report_archive") }
        assertEquals(before, dao.getDetails(id)); assertEquals(checkpoints, dao.getCheckpoints(id))
        assertEquals(histories, dao.getHistoryForProfile(id))
    }

    @Test fun pausedGenerationCannotCommitReportOrPartialRoleCandidate() = runBlocking {
        val id = create()
        val previous = completedReport(id)
        tasks.composePersona(id, 2)
        val generation = dao.getProfile(id)!!.generation
        tasks.pause(id)
        assertTrue(runCatching { store().saveReport(id, generation,
            PersonaAnalysisDocument(originalReport = "迟到报告"), previous.rawResultJson) }.exceptionOrNull() is PersonaRunSuperseded)
        assertTrue(runCatching { store().recordRoleFailure(id, generation, previous.rawResultJson,
            "截断", "迟到候选。") }.exceptionOrNull() is PersonaRunSuperseded)
        assertEquals(previous, repository.readAnalysis(id))
    }

    @Test fun manualRevisionDuringCompileKeepsCurrentBodyAndStoresCompleteCandidateOnly() = runBlocking {
        val id = create()
        val previous = completedReport(id)
        tasks.composePersona(id, 2)
        val generation = dao.getProfile(id)!!.generation
        val firstDocument = PersonaAnalysisDocument(originalReport = "报告原稿", insights = listOf(
            PersonaInsight("claim", title = "判断", originalText = "旧判断")))
        val expectedRaw = store().saveReport(id, generation, firstDocument, previous.rawResultJson)
        val editedRole = PersonaWritingPersona("旧AI正文", editedText = "生成期间保存的人工正文")
        val latest = firstDocument.copy(revision = 2, editedReport = "人工修改报告", roleInvalidated = false,
            insights = listOf(firstDocument.insights.single().copy(editedText = "人工新判断")))
        val editedRaw = PersonaDocuments.put(CreativePersonaWritingPersona.put(expectedRaw, editedRole), latest)
        dao.updateAnalysis(repository.readAnalysis(id)!!.copy(rawResultJson = editedRaw))
        store().publish(id, generation, PersonaWritingPersona("旧响应的完整候选", sourceRevision = 1), "fake", expectedRaw)
        val after = repository.readAnalysis(id)!!.rawResultJson
        val document = PersonaDocuments.read(after)!!
        assertEquals(2L, document.revision); assertEquals("人工修改报告", document.report)
        assertEquals("旧响应的完整候选", document.roleCandidate); assertFalse(document.roleCandidateIsDraft)
        assertEquals("生成期间保存的人工正文", CreativePersonaWritingPersona.currentText(after))
        assertEquals("COMPLETED", dao.getProfile(id)?.status)
        assertNull(dao.getCheckpoint(id, PERSONA_WRITING_TASK_KEY))
    }

    @Test fun partialRoleFailureIsDraftAndNeverOverwritesOldRole() = runBlocking {
        val id = create()
        val previous = completedReport(id)
        tasks.composePersona(id, 2)
        val generation = dao.getProfile(id)!!.generation
        val raw = store().saveReport(id, generation, PersonaAnalysisDocument(originalReport = "新报告"), previous.rawResultJson)
        store().recordRoleFailure(id, generation, raw, "长度截断", "仍需补完的安全句子。")
        val after = repository.readAnalysis(id)!!.rawResultJson
        val document = PersonaDocuments.read(after)!!
        assertTrue(document.roleCandidateIsDraft)
        assertEquals("仍需补完的安全句子。", document.roleCandidate)
        assertEquals(CreativePersonaWritingPersona.read(previous.rawResultJson), CreativePersonaWritingPersona.read(after))
        assertNull(CreativePersonaWritingPersona.currentText(after))
    }

    private fun writingCacheKey() = "v$PERSONA_PROMPT_VERSION:writing:v${CreativePersonaWritingPersona.VERSION}"

    private suspend fun insertWritingReport(id: Long): CreativePersonaAnalysis {
        val value = PersonaWritingPersona("旧人格正文", material = "自然中文旧素材")
        dao.insertAnalysis(personaTestAnalysis(id, "旧字段").copy(resultVersion = 3,
            rawResultJson = CreativePersonaWritingPersona.put("{}", value)))
        return dao.getAnalysis(id)!!
    }

    private suspend fun completedReport(id: Long, legacyVersion: Int? = null): CreativePersonaAnalysis {
        if (legacyVersion == null) insertWritingReport(id)
        else dao.insertAnalysis(personaTestAnalysis(id, "旧作品自然中文分析").copy(resultVersion = legacyVersion,
            dimensionsJson = "{}", confidence = 0f))
        dao.getScenes(id).forEach { dao.updateScene(it.copy(status = "COMPLETED", summary = "成功场景素材", analysisJson = "")) }
        dao.getChapters(id).forEach { dao.updateChapter(it.copy(status = "COMPLETED", summary = "成功章节素材")) }
        dao.updateProfile(dao.getProfile(id)!!.copy(status = "COMPLETED", progress = 100,
            analysisStage = "分析完成", analysisModelId = 2, sceneAnalysisModelId = 1, generation = 4,
            promptVersion = legacyVersion ?: PERSONA_PROMPT_VERSION))
        return dao.getAnalysis(id)!!
    }

    private suspend fun seedLegacyChildren(id: Long) {
        val traitId = dao.insertTrait(CreativePersonaTrait(profileId = id, dimensionId = "INTIMACY_BELIEF", name = "旧假设",
            hypothesis = "旧内容", basisJson = "[]", alternativeExplanationsJson = "[]", testablePredictionsJson = "[]", scope = "UNCERTAIN"))
        val ruleId = dao.insertRule(CreativePersonaRule(profileId = id, dimensionId = "INTIMACY_BELIEF", name = "旧规则",
            triggerCondition = "旧触发", decisionLogic = "旧选择", narrativeConsequence = "旧后果", applicability = "旧范围", limitations = "旧限制"))
        dao.insertEvidence(CreativePersonaEvidence(profileId = id, sceneId = dao.getScenes(id).first().id,
            traitId = traitId, ruleId = ruleId, evidenceType = "SUPPORT", originalText = "人物", explanation = "历史数据",
            startOffset = 4, endOffset = 6))
        dao.insertCharacter(CreativePersonaCharacter(profileId = id, name = "旧人物"))
    }
}
