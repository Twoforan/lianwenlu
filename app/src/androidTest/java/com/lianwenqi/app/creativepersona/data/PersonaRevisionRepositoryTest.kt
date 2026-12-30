package com.lianwenqi.app.creativepersona.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.creativepersona.service.*
import com.lianwenqi.app.data.AppDatabase
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.Provider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class PersonaRevisionRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var repository: CreativePersonaRepository
    private lateinit var directory: File
    private val dao get() = db.creativePersonaDao()
    @Before fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        directory = File(context.cacheDir, "persona-revisions-${UUID.randomUUID()}")
        repository = CreativePersonaRepository(db, directory)
    }
    @After fun cleanup() { db.close(); directory.deleteRecursively() }
    private suspend fun create(): Long = repository.createProfile("合成人格", "安全作品", "NOVEL", "fixture.txt", "第一章\n甲主动远行，乙选择独立成长。😀")
    private suspend fun report(id: Long): String {
        val document = PersonaAnalysisDocument(originalReport = "保留与停用", insights = listOf(
            PersonaInsight("keep", title = "成长", originalText = "关注独立选择"),
            PersonaInsight("drop", title = "待停用", originalText = "停用唯一哨兵")))
        val raw = PersonaDocuments.put(CreativePersonaWritingPersona.put("{\"unknown\":true}",
            PersonaWritingPersona("旧AI正文", editedText = "人工当前稿", material = "停用唯一哨兵")), document)
        dao.insertAnalysis(personaTestAnalysis(id, "安全报告").copy(rawResultJson = raw))
        return raw
    }

    @Test fun disableInvalidatesImmediatelyAndCompilationDoesNotRecoverDisabledMaterial() = runBlocking {
        val id = create(); val raw = report(id)
        repository.editInsight(id, "drop", enabled = false, expectedRawResult = raw)
        val current = requireNotNull(repository.readAnalysis(id))
        assertNull(CreativePersonaWritingPersona.currentText(current.rawResultJson))
        val details = requireNotNull(repository.snapshot(id))
        val material = CreativePersonaWritingPersona.material(details)
        assertTrue(material.contains("独立选择"))
        assertFalse(material.contains("停用唯一哨兵"))
        assertFalse(material.contains("旧AI正文"))
        assertTrue(runCatching { repository.editInsight(id, "drop", enabled = true, expectedRawResult = raw) }.isFailure)
        assertTrue(current.rawResultJson.contains("unknown"))
        assertEquals(1, repository.observeHistory(id).first().size)
    }

    @Test fun roleConflictKeepsManualVersionAndAllowsExplicitCandidateChoice() = runBlocking {
        val id = create(); val raw = report(id)
        val doc = requireNotNull(PersonaDocuments.read(raw)).copy(roleCandidate = "新候选正文")
        dao.updateAnalysis(requireNotNull(repository.readAnalysis(id)).copy(rawResultJson = PersonaDocuments.put(raw, doc)))
        val candidateRaw = requireNotNull(repository.readAnalysis(id)).rawResultJson
        repository.resolveRoleCandidate(id, candidateRaw, false)
        assertEquals("人工当前稿", CreativePersonaWritingPersona.currentText(repository.readAnalysis(id)!!.rawResultJson))
        val current = repository.readAnalysis(id)!!
        dao.updateAnalysis(current.copy(rawResultJson = PersonaDocuments.put(current.rawResultJson, doc)))
        repository.resolveRoleCandidate(id, repository.readAnalysis(id)!!.rawResultJson, true)
        assertEquals("新候选正文", CreativePersonaWritingPersona.currentText(repository.readAnalysis(id)!!.rawResultJson))
        assertNull(PersonaDocuments.read(repository.readAnalysis(id)!!.rawResultJson)!!.roleCandidate)
    }

    @Test fun incompleteCandidateCannotReplacePublishedRoleAndCanBeDiscarded() = runBlocking {
        val id = create(); val raw = report(id)
        val document = requireNotNull(PersonaDocuments.read(raw)).copy(roleCandidate = "尚未完成的安全草稿。", roleCandidateIsDraft = true)
        val pending = PersonaDocuments.put(raw, document)
        dao.updateAnalysis(requireNotNull(repository.readAnalysis(id)).copy(rawResultJson = pending))
        val historyCount = repository.observeHistory(id).first().size
        assertTrue(runCatching { repository.resolveRoleCandidate(id, pending, true) }.isFailure)
        assertEquals(pending, repository.readAnalysis(id)!!.rawResultJson)
        assertEquals(historyCount, repository.observeHistory(id).first().size)
        repository.resolveRoleCandidate(id, pending, false)
        val kept = repository.readAnalysis(id)!!.rawResultJson
        assertEquals("人工当前稿", CreativePersonaWritingPersona.currentText(kept))
        assertNull(PersonaDocuments.read(kept)!!.roleCandidate)
    }

    @Test fun reverseBindingAndDeletionOnlyChangePersonaAssociation() = runBlocking {
        val first = create(); val other = create()
        val provider = db.providerDao().insert(Provider(name = "假供应商", baseUrl = "https://fixture.invalid"))
        val model = AiModel(providerId = provider, name = "假模型", systemPrompt = "保留预设", temperature = .65f,
            creativePersonaProfileId = other)
        val modelId = db.aiModelDao().insert(model)
        repository.bindModels(first, setOf(modelId))
        assertEquals(model.copy(id = modelId, creativePersonaProfileId = first), db.aiModelDao().getById(modelId))
        repository.deleteProfile(first)
        assertEquals(model.copy(id = modelId, creativePersonaProfileId = null), db.aiModelDao().getById(modelId))
        assertNotNull(dao.getProfile(other))
    }

    @Test fun productionDetailAndMetadataQueriesHandleLargeUnicodeWithoutCursorWindowOverflow() = runBlocking {
        val id = create()
        val text = "中文😀\u0000".repeat(250_000)
        val raw = CreativePersonaWritingPersona.put("{}", PersonaWritingPersona(text))
        dao.insertAnalysis(personaTestAnalysis(id, text).copy(rawResultJson = raw, dimensionsJson = text))
        val details = repository.observeDetails(id).first()
        assertEquals(text, details.analysis!!.profileSummary)
        assertEquals(raw, details.analysis!!.rawResultJson)
        assertEquals(text, repository.snapshot(id)!!.analysis!!.dimensionsJson)
        val projected = dao.observePromptProfiles().first().single()
        assertTrue(projected.hasCurrentPersona)
        val historyId = repository.archiveCurrent(id)
        assertTrue(repository.getHistory(historyId)!!.payloadJson.contains("writing_persona"))
    }

    @Test fun partiallyAnalyzedWorkCanPublishDisableRecompileAndBindWithRealRoom() = runBlocking {
        val id = repository.createProfile("合成全流程", "安全作品", "NOVEL", "fixture.txt",
            "第一章\n甲选择独立远行。\n第二章\n乙拒绝同行。\n第三章\n丙承担分离的后果。")
        var sourceRequests = 0
        val compileInputs = mutableListOf<String>()
        val fake = CreativePersonaModelService(
            { com.lianwenqi.app.ai.ModelEndpoint(Provider(name = "隔离假模型", baseUrl = "https://fixture.invalid"), modelName = "fixture", contextWindow = 131072) },
            { endpoint, turns ->
                val content = turns.single().content
                when (endpoint.systemPrompt) {
                    com.lianwenqi.app.creativepersona.prompt.CreativePersonaScenePrompt.SYSTEM -> {
                        sourceRequests++
                        if (content.contains("乙拒绝同行")) com.lianwenqi.app.ai.AiResult.fail(com.lianwenqi.app.ai.AiError.ResponseStopped(com.lianwenqi.app.ai.ResponseStopKind.CONTENT_FILTER))
                        else com.lianwenqi.app.ai.AiResult.ok("人物选择独立发展，并为离别承担后果。")
                    }
                    com.lianwenqi.app.creativepersona.prompt.CreativePersonaWorkPrompt.DIGEST -> com.lianwenqi.app.ai.AiResult.ok("已提供场景关注独立选择和关系的后果。")
                    com.lianwenqi.app.creativepersona.prompt.CreativePersonaExplorationPrompt.SYSTEM -> com.lianwenqi.app.ai.AiResult.ok("## 人格核心\n关注人物自主选择及其后果。\n## 创作本能\n待停用唯一哨兵。")
                    com.lianwenqi.app.creativepersona.prompt.CreativePersonaWritingPrompt.SYSTEM -> {
                        compileInputs += content
                        com.lianwenqi.app.ai.AiResult.ok("你关注独立成长，并让选择的代价延续。")
                    }
                    else -> error("未知合成阶段")
                }
            }, retryDelayMillis = 0)
        val scheduler = object : com.lianwenqi.app.creativepersona.background.CreativePersonaScheduler {
            override suspend fun enqueue(profileId: Long, generation: Long) {}
            override suspend fun cancel(profileId: Long, generation: Long) {}
        }
        val tasks = com.lianwenqi.app.creativepersona.background.CreativePersonaTaskController(db, repository, scheduler, fake)
        val service = CreativePersonaAnalysisService(RoomCreativePersonaProcessingStore(db, repository), fake)
        tasks.start(id, 1, 2)
        service.run(id, dao.getProfile(id)!!.generation)
        val initial = requireNotNull(repository.snapshot(id))
        val initialRaw = initial.analysis!!.rawResultJson
        val document = requireNotNull(PersonaDocuments.read(initialRaw))
        assertEquals("COMPLETED", initial.profile!!.status)
        assertEquals(3, document.coverage.total)
        assertEquals(2, document.coverage.complete)
        assertEquals(1, document.coverage.restricted)
        assertNotNull(CreativePersonaWritingPersona.currentText(initialRaw))
        assertEquals(3, sourceRequests)
        assertEquals(1, compileInputs.size)
        val disabled = document.insights.single { it.text.contains("待停用唯一哨兵") }
        repository.editInsight(id, disabled.id, enabled = false, expectedRawResult = initialRaw)
        assertNull(CreativePersonaWritingPersona.currentText(repository.readAnalysis(id)!!.rawResultJson))
        tasks.composePersona(id, 2)
        service.run(id, dao.getProfile(id)!!.generation)
        val currentRaw = repository.readAnalysis(id)!!.rawResultJson
        assertEquals("COMPLETED", dao.getProfile(id)!!.status)
        assertNotNull(CreativePersonaWritingPersona.currentText(currentRaw))
        assertEquals(document.report, PersonaDocuments.read(currentRaw)!!.report)
        assertFalse(compileInputs.last().contains("待停用唯一哨兵"))
        assertEquals(2, compileInputs.size)
        assertEquals(3, sourceRequests)
        val provider = db.providerDao().insert(Provider(name = "隔离模型配置", baseUrl = "https://fixture.invalid"))
        val modelId = db.aiModelDao().insert(AiModel(providerId = provider, name = "绑定测试", systemPrompt = "保留基础预设"))
        repository.bindModels(id, setOf(modelId))
        assertEquals(id, db.aiModelDao().getById(modelId)!!.creativePersonaProfileId)
        assertEquals("保留基础预设", db.aiModelDao().getById(modelId)!!.systemPrompt)
        assertTrue(repository.observeHistory(id).first().isNotEmpty())
    }

    @Test fun historyRestoresOnlyReportAndFencesRunningGeneration() = runBlocking {
        val id = create(); val raw = report(id)
        val source = repository.readSource(id)
        val sceneIds = dao.getScenes(id).map { it.id }
        val historyId = repository.archiveCurrent(id)
        repository.editWritingPersona(id, "后来人工修订", raw)
        dao.updateProfile(dao.getProfile(id)!!.copy(status = "COMPOSING_PERSONA", generation = 17))
        repository.restoreHistory(id, historyId, repository.readAnalysis(id)!!.rawResultJson)
        assertEquals("人工当前稿", CreativePersonaWritingPersona.currentText(repository.readAnalysis(id)!!.rawResultJson))
        assertEquals(18L, dao.getProfile(id)!!.generation)
        assertEquals("COMPLETED", dao.getProfile(id)!!.status)
        assertEquals(sceneIds, dao.getScenes(id).map { it.id })
        assertEquals(source, repository.readSource(id))
    }
}
