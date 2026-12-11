package com.lianwenqi.app.creativepersona.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.creativepersona.service.CreativePersonaWritingPersona
import com.lianwenqi.app.creativepersona.service.PERSONA_RUNNING_STATES
import com.lianwenqi.app.creativepersona.service.PersonaWritingPersona
import com.lianwenqi.app.creativepersona.text.CreativePersonaTextParser
import com.lianwenqi.app.data.AppDatabase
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

@RunWith(AndroidJUnit4::class)
class CreativePersonaRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var dao: CreativePersonaDao
    private lateinit var repository: CreativePersonaRepository
    private lateinit var sourceDir: File
    private val source = "第一章 初遇\n她选择保护朋友🌙。\n第二章 代价\n朋友最终归来。"

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        dao = db.creativePersonaDao()
        sourceDir = File(context.filesDir, "creative-persona-test-${UUID.randomUUID()}")
        repository = CreativePersonaRepository(db, sourceDir)
    }

    @After
    fun tearDown() {
        db.close()
        sourceDir.deleteRecursively()
    }

    @Test
    fun importStoresOneNormalizedFileAndExactOffsetsAndDeleteEmitsEmptyDetails() = runBlocking {
        val raw = "\uFEFF" + source.replace("\n", "\r\n")
        val id = repository.createProfile(" 档案 ", " 作品 ", "NOVEL", "作品.txt", raw)
        assertEquals(source, repository.readSource(id))
        val profile = requireNotNull(dao.getProfile(id))
        assertEquals("档案", profile.name)
        assertEquals("作品", profile.workTitle)
        assertEquals(2, profile.chapterCount)
        assertEquals(CreativePersonaTextParser.countContent(source), profile.wordCount)
        assertEquals(0L, profile.generation)
        val sourceFile = File(sourceDir, requireNotNull(profile.sourceContentRef))
        assertEquals(source, sourceFile.readText(Charsets.UTF_8))
        assertFalse(profile.sourceContentRef!!.contains(File.separator))
        val details = repository.observeDetails(id).first()
        assertEquals(listOf(0, 1), details.chapters.map { it.chapterIndex })
        assertEquals(source, details.scenes.joinToString("") { source.substring(it.startOffset, it.endOffset) })
        assertEquals(profile, repository.observeProfiles().first().single())

        dao.updateProfile(profile.copy(generation = 8, progress = 42, status = CreativePersonaStatus.ANALYZING_SCENES))
        repository.renameProfile(id, "新名称")
        val renamed = requireNotNull(repository.observeProfile(id).first())
        assertEquals("新名称", renamed.name)
        assertEquals(8L, renamed.generation)
        assertEquals(42, renamed.progress)
        repository.deleteProfile(id)
        assertNull(repository.observeDetails(id).first().profile)
        assertTrue(repository.observeProfiles().first().isEmpty())
        assertFalse(sourceFile.exists())
    }

    @Test
    fun failedSourceDeleteLeavesDurablePendingAndCanBeRetriedAfterRepositoryRestart() = runBlocking {
        val id = createProfile()
        val profile = requireNotNull(dao.getProfile(id))
        val original = File(sourceDir, requireNotNull(profile.sourceContentRef))
        // A non-empty directory fails File.delete independently of device ACLs.
        assertTrue(original.delete())
        assertTrue(original.mkdir())
        val blocker = File(original, "blocker").apply { writeText("fixture") }
        assertTrue(runCatching { repository.deleteProfile(id) }.isFailure)
        assertNull(dao.getProfile(id))
        val marker = requireNotNull(sourceDir.listFiles()).single { it.name != original.name }
        assertEquals(original.name, marker.readText(Charsets.UTF_8))
        assertTrue(original.exists())

        assertTrue(blocker.delete())
        val restarted = CreativePersonaRepository(db, sourceDir)
        restarted.cleanupPendingSourceDeletes()
        assertFalse(original.exists())
        assertFalse(marker.exists())
        restarted.deleteProfile(id)
        assertTrue(requireNotNull(sourceDir.listFiles()).isEmpty())
    }

    @Test
    fun pendingDeletionFromRolledBackDatabaseDeleteKeepsTheLiveSource() = runBlocking {
        val id = createProfile()
        val original = File(sourceDir, requireNotNull(dao.getProfile(id)?.sourceContentRef))
        db.openHelper.writableDatabase.execSQL("""
            CREATE TRIGGER reject_persona_delete BEFORE DELETE ON creative_persona_profile
            BEGIN SELECT RAISE(ABORT, 'fixture rollback'); END
        """.trimIndent())
        assertTrue(runCatching { repository.deleteProfile(id) }.isFailure)
        val marker = requireNotNull(sourceDir.listFiles()).single { it.name != original.name }
        val restarted = CreativePersonaRepository(db, sourceDir)
        restarted.cleanupPendingSourceDeletes()
        assertNotNull(dao.getProfile(id))
        assertEquals(source, restarted.readSource(id))
        assertTrue(original.exists())
        assertTrue(marker.exists())

        db.openHelper.writableDatabase.execSQL("DROP TRIGGER reject_persona_delete")
        restarted.deleteProfile(id)
        assertFalse(original.exists())
        assertFalse(marker.exists())
    }

    @Test
    fun profileDeleteCascadesLegacyChildrenHistoryAndCheckpoints() = runBlocking {
        val id = createProfile()
        val graph = publishLegacy(id, "旧")
        dao.upsertCheckpoint(CreativePersonaCheckpoint(id, "v2:work", "旧摘要"))
        val historyId = repository.archiveCurrent(id)
        dao.deleteProfile(id)
        assertNull(dao.getProfile(id))
        assertNull(dao.getChapter(graph.chapter.id))
        assertNull(dao.getScene(graph.scene.id))
        assertNull(dao.getAnalysis(id))
        assertTrue(dao.getTraits(id).isEmpty())
        assertTrue(dao.getRules(id).isEmpty())
        assertTrue(dao.getEvidence(id).isEmpty())
        assertTrue(dao.getCharacters(id).isEmpty())
        assertTrue(dao.getCheckpoints(id).isEmpty())
        assertNull(repository.getHistory(historyId))
    }

    @Test
    fun legacyChapterAndItemDeletesCascadeEvidenceWithoutDeletingReport() = runBlocking {
        val id = createProfile()
        val graph = publishLegacy(id, "旧")
        dao.deleteChapter(graph.chapter.id)
        assertNull(dao.getScene(graph.scene.id))
        assertTrue(dao.getEvidence(id).isEmpty())
        assertNotNull(dao.getAnalysis(id))
        assertNotNull(dao.getRule(graph.rule.id))
        assertNotNull(dao.getTrait(graph.trait.id))

        val traitEvidence = dao.insertEvidence(evidence(id, traitId = graph.trait.id))
        val ruleEvidence = dao.insertEvidence(evidence(id, ruleId = graph.rule.id))
        dao.deleteTrait(graph.trait.id)
        assertNull(dao.getEvidenceById(traitEvidence))
        assertNotNull(dao.getEvidenceById(ruleEvidence))
        dao.deleteRule(graph.rule.id)
        assertNull(dao.getEvidenceById(ruleEvidence))
        assertNotNull(dao.getAnalysis(id))
    }

    @Test
    fun analysisIsUniqueAndCheckpointUpsertIsUniqueAndScopedByProfile() = runBlocking {
        val id = createProfile()
        val other = createProfile()
        val analysisId = dao.insertAnalysis(personaTestAnalysis(id, "唯一报告"))
        assertTrue(runCatching { dao.insertAnalysis(personaTestAnalysis(id, "不可并存")) }.isFailure)
        assertEquals(analysisId, dao.getAnalysis(id)!!.id)
        dao.upsertCheckpoint(CreativePersonaCheckpoint(id, "v3:work", "first"))
        dao.upsertCheckpoint(CreativePersonaCheckpoint(id, "v3:work", "second"))
        dao.upsertCheckpoint(CreativePersonaCheckpoint(other, "v3:work", "other"))
        assertEquals("second", dao.getCheckpoint(id, "v3:work")!!.contentJson)
        assertEquals(1, dao.getCheckpoints(id).size)
        dao.clearCheckpoints(id)
        assertTrue(dao.getCheckpoints(id).isEmpty())
        assertEquals("other", dao.getCheckpoint(other, "v3:work")!!.contentJson)
    }

    @Test
    fun resetProcessingKeepsStableSceneIdsLegacyReportAndChildren() = runBlocking {
        val id = createProfile()
        val graph = publishLegacy(id, "旧")
        dao.updateChapter(graph.chapter.copy(summary = "章节摘要", status = "COMPLETED"))
        dao.updateScene(graph.scene.copy(
            summary = "场景摘要", charactersJson = "[1]", eventsJson = "[2]", conflictsJson = "[3]",
            emotionsJson = "[4]", relationshipsJson = "[5]", isTurningPoint = true,
            status = "FAILED", analysisJson = "旧协议结果", errorMessage = "临时失败"
        ))
        dao.upsertCheckpoint(CreativePersonaCheckpoint(id, "v2:work", "旧检查点"))
        val oldAnalysis = dao.getAnalysis(id)
        val oldEvidence = dao.getEvidence(id)
        val oldCharacters = dao.getCharacters(id)
        dao.resetProcessing(id)
        assertEquals(graph.scene, dao.getScene(graph.scene.id))
        assertEquals(graph.chapter, dao.getChapter(graph.chapter.id))
        assertEquals(oldAnalysis, dao.getAnalysis(id))
        assertEquals(oldEvidence, dao.getEvidence(id))
        assertEquals(oldCharacters, dao.getCharacters(id))
        assertNotNull(dao.getTrait(graph.trait.id))
        assertNotNull(dao.getRule(graph.rule.id))
        assertNotNull(dao.getCheckpoint(id, "v2:work"))
    }

    @Test
    fun writingEditsAndRestoreOnlyChangeEditedTextAndArchiveEachPreviousBody() = runBlocking {
        val id = createProfile()
        publishLegacy(id, "旧")
        val ai = PersonaWritingPersona(text = "AI创作人格\n保留原稿。", material = "自然中文素材\n人物选择及其后果。")
        val raw = CreativePersonaWritingPersona.put("{\"legacy_note\":\"保留字段\"}", ai)
        dao.updateAnalysis(dao.getAnalysis(id)!!.copy(rawResultJson = raw, resultVersion = 3))
        val before = requireNotNull(dao.getDetails(id))

        repository.editWritingPersona(id, "  人工正文一  ", raw)
        val first = requireNotNull(dao.getAnalysis(id))
        assertEquals(ai.copy(editedText = "人工正文一"), CreativePersonaWritingPersona.read(first.rawResultJson))
        assertEquals(before.analysis, first.copy(rawResultJson = raw))
        assertEquals("保留字段", Json.parseToJsonElement(first.rawResultJson).jsonObject.getValue("legacy_note").jsonPrimitive.content)
        assertEquals("人工正文一", CreativePersonaRuleRetriever(db).getWritingPersona(id))

        repository.editWritingPersona(id, "人工正文二", first.rawResultJson)
        val second = requireNotNull(dao.getAnalysis(id))
        assertEquals(ai.copy(editedText = "人工正文二"), CreativePersonaWritingPersona.read(second.rawResultJson))
        repository.restoreWritingPersona(id, second.rawResultJson)
        val restored = requireNotNull(dao.getAnalysis(id))
        assertEquals(ai, CreativePersonaWritingPersona.read(restored.rawResultJson))
        assertEquals(ai.text, CreativePersonaRuleRetriever(db).getWritingPersona(id))
        assertEquals(before, dao.getDetails(id))
        assertEquals(source, repository.readSource(id))

        val histories = dao.getHistoryForProfile(id)
        assertEquals(3, histories.size)
        assertTrue(histories.all { it.version == 3 && it.payloadJson.isEmpty() })
        val archivedBodies = histories.map { archivedAnalysisRaw(it.id) }
            .map { CreativePersonaWritingPersona.text(requireNotNull(CreativePersonaWritingPersona.read(it))) }.toSet()
        assertEquals(setOf(ai.text, "人工正文一", "人工正文二"), archivedBodies)
        repository.restoreWritingPersona(id, restored.rawResultJson)
        assertEquals(histories, dao.getHistoryForProfile(id))
    }

    @Test
    fun writingEditsRejectBlankStaleWindowsAndRunningTasksWithoutArchiving() = runBlocking {
        val id = createProfile()
        val ai = PersonaWritingPersona(text = "AI原稿", editedText = "已有人工正文", material = "保留素材")
        dao.insertAnalysis(personaTestAnalysis(id, "旧字段").copy(resultVersion = 3,
            rawResultJson = CreativePersonaWritingPersona.put("{}", ai)))
        val initial = requireNotNull(dao.getAnalysis(id))
        assertTrue(runCatching { repository.editWritingPersona(id, " \n ", initial.rawResultJson) }.isFailure)
        assertTrue(runCatching { repository.editWritingPersona(id, "新正文", "过期raw") }.isFailure)
        assertTrue(runCatching { repository.restoreWritingPersona(id, "过期raw") }.isFailure)
        for (status in PERSONA_RUNNING_STATES) {
            dao.updateProfile(dao.getProfile(id)!!.copy(status = status))
            assertTrue("$status edit", runCatching { repository.editWritingPersona(id, "运行中修改", initial.rawResultJson) }.isFailure)
            assertTrue("$status restore", runCatching { repository.restoreWritingPersona(id, initial.rawResultJson) }.isFailure)
        }
        assertEquals(initial, dao.getAnalysis(id))
        assertTrue(dao.getHistoryForProfile(id).isEmpty())

        dao.updateProfile(dao.getProfile(id)!!.copy(status = "PAUSED"))
        repository.editWritingPersona(id, "暂停后可修改", initial.rawResultJson)
        val edited = dao.getAnalysis(id)
        val history = dao.getHistoryForProfile(id)
        assertTrue(runCatching { repository.editWritingPersona(id, "旧窗口覆盖", initial.rawResultJson) }.isFailure)
        assertTrue(runCatching { repository.restoreWritingPersona(id, initial.rawResultJson) }.isFailure)
        assertEquals(edited, dao.getAnalysis(id))
        assertEquals(history, dao.getHistoryForProfile(id))
    }

    @Test
    fun retrieverUsesStoredBodyWithoutConfidenceVersionOrEvidenceGatesAndDoesNotInventLegacyPersona() = runBlocking {
        val id = createProfile()
        val retriever = CreativePersonaRuleRetriever(db)
        assertNull(retriever.getWritingPersona(id))
        dao.insertAnalysis(personaTestAnalysis(id, "有内容的旧报告"))
        assertNull(retriever.getWritingPersona(id))
        assertTrue(runCatching { repository.editWritingPersona(id, "不能冒充人格", "{}") }.isFailure)
        assertTrue(runCatching { repository.restoreWritingPersona(id, "{}") }.isFailure)
        assertTrue(dao.getHistoryForProfile(id).isEmpty())

        val value = PersonaWritingPersona(text = "自由中文人格", editedText = "人工修订优先", material = "素材")
        for (version in listOf(1, 2, 3)) {
            dao.updateAnalysis(dao.getAnalysis(id)!!.copy(resultVersion = version, confidence = 0f,
                dimensionsJson = "{}", rawResultJson = CreativePersonaWritingPersona.put("{}", value)))
            assertEquals("人工修订优先", retriever.getWritingPersona(id))
        }
        assertTrue(dao.getTraits(id).isEmpty())
        assertTrue(dao.getRules(id).isEmpty())
        assertTrue(dao.getEvidence(id).isEmpty())
    }

    @Test
    fun failedBodyUpdateRollsBackTheArchiveAndPreservesCurrentPersona() = runBlocking {
        val id = createProfile()
        val value = PersonaWritingPersona(text = "AI原稿", editedText = "当前人工正文", material = "当前素材")
        dao.insertAnalysis(personaTestAnalysis(id, "旧字段").copy(resultVersion = 3,
            rawResultJson = CreativePersonaWritingPersona.put("{}", value)))
        val before = requireNotNull(dao.getAnalysis(id))
        val sqlite = db.openHelper.writableDatabase
        sqlite.execSQL("""
            CREATE TRIGGER reject_persona_edit BEFORE UPDATE ON creative_persona_analysis
            BEGIN SELECT RAISE(ABORT, 'fixture edit failure'); END
        """.trimIndent())
        try {
            assertTrue(runCatching { repository.editWritingPersona(id, "不能部分保存", before.rawResultJson) }.isFailure)
            assertTrue(runCatching { repository.restoreWritingPersona(id, before.rawResultJson) }.isFailure)
        } finally {
            sqlite.execSQL("DROP TRIGGER reject_persona_edit")
        }
        assertEquals(before, dao.getAnalysis(id))
        assertTrue(dao.getHistoryForProfile(id).isEmpty())
        assertEquals(source, repository.readSource(id))
    }

    @Test
    fun archiveUsesReportVersionOrProfileFallbackAndKeepsHistoryScoped() = runBlocking {
        val id = createProfile()
        val other = createProfile()
        dao.updateProfile(dao.getProfile(id)!!.copy(promptVersion = 7))
        val emptyHistory = repository.archiveCurrent(id)
        assertEquals(7, repository.getHistory(emptyHistory)!!.version)
        dao.insertAnalysis(personaTestAnalysis(id, "历史内容").copy(resultVersion = 2))
        val reportHistory = repository.archiveCurrent(id)
        assertEquals(2, repository.getHistory(reportHistory)!!.version)
        assertEquals(listOf(reportHistory, emptyHistory), repository.observeDetails(id).first().history.map { it.id })
        assertTrue(repository.observeHistory(other).first().isEmpty())
        assertEquals(source, repository.readSource(id))
    }

    @Test
    fun runtimeArchivePreservesLargeTextNulsAndSupplementaryUnicodeWithoutLoadingWholeAnalysisRow() = runBlocking {
        val id = createProfile()
        val raw = "旧正文🌙\u0000".repeat(260_000)
        val checkpoint = "自然素材🧭\u0000".repeat(230_000)
        dao.insertAnalysis(personaTestAnalysis(id, "大字段历史").copy(rawResultJson = raw))
        dao.upsertCheckpoint(CreativePersonaCheckpoint(id, "v2:work", checkpoint))
        val historyId = repository.archiveCurrent(id)
        assertEquals(2, dao.getHistoryForProfile(id).single().version)
        val payload = Json.parseToJsonElement(repository.getHistory(historyId)!!.payloadJson).jsonObject
        assertEquals(raw, payload.getValue("creative_persona_analysis").jsonArray.single().jsonObject.getValue("rawResultJson").jsonPrimitive.content)
        assertEquals(checkpoint, payload.getValue("creative_persona_checkpoint").jsonArray.single().jsonObject.getValue("contentJson").jsonPrimitive.content)
        assertEquals(source, repository.readSource(id))
    }

    private suspend fun createProfile(): Long =
        repository.createProfile("档案", "作品", "NOVEL", "source.txt", source)

    private suspend fun archivedAnalysisRaw(historyId: Long): String =
        Json.parseToJsonElement(repository.getHistory(historyId)!!.payloadJson).jsonObject
            .getValue("creative_persona_analysis").jsonArray.single().jsonObject.getValue("rawResultJson").jsonPrimitive.content

    private suspend fun publishLegacy(id: Long, prefix: String): Graph {
        val chapter = dao.getChapters(id).first()
        val scene = dao.getScenes(id).first()
        dao.insertAnalysis(personaTestAnalysis(id, "${prefix}报告"))
        val traitId = dao.insertTrait(CreativePersonaTrait(
            profileId = id, dimensionId = "INTIMACY_BELIEF", name = "${prefix}特征", hypothesis = "旧假设",
            basisJson = "[]", alternativeExplanationsJson = "[]", testablePredictionsJson = "[]", scope = "UNCERTAIN"
        ))
        val ruleId = dao.insertRule(CreativePersonaRule(
            profileId = id, dimensionId = "INTIMACY_BELIEF", name = "${prefix}规则", triggerCondition = "旧触发",
            decisionLogic = "旧决策", narrativeConsequence = "旧后果", applicability = "旧范围", limitations = "旧限制"
        ))
        dao.insertEvidence(evidence(id, traitId, ruleId, scene.id))
        dao.insertCharacter(CreativePersonaCharacter(profileId = id, name = "${prefix}人物"))
        return Graph(chapter, scene, dao.getTrait(traitId)!!, dao.getRule(ruleId)!!)
    }

    private fun evidence(id: Long, traitId: Long? = null, ruleId: Long? = null, sceneId: Long? = null): CreativePersonaEvidence {
        val quote = "她选择保护朋友🌙。"
        val start = source.indexOf(quote)
        return CreativePersonaEvidence(
            profileId = id, traitId = traitId, ruleId = ruleId, sceneId = sceneId, evidenceType = "SUPPORT",
            originalText = quote, explanation = "历史记录", startOffset = start, endOffset = start + quote.length
        )
    }

    private data class Graph(
        val chapter: CreativePersonaChapter, val scene: CreativePersonaScene,
        val trait: CreativePersonaTrait, val rule: CreativePersonaRule
    )
}
