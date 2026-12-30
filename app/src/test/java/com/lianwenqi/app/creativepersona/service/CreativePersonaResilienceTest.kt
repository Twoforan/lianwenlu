package com.lianwenqi.app.creativepersona.service

import com.lianwenqi.app.ai.AiError
import com.lianwenqi.app.ai.AiResult
import com.lianwenqi.app.ai.ResponseStopKind
import com.lianwenqi.app.creativepersona.prompt.CreativePersonaExplorationPrompt
import com.lianwenqi.app.creativepersona.prompt.CreativePersonaScenePrompt
import com.lianwenqi.app.creativepersona.prompt.CreativePersonaWorkPrompt
import com.lianwenqi.app.creativepersona.prompt.CreativePersonaWritingPrompt
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Safe synthetic material only: no supplier requests and no original restricted text. */
class CreativePersonaResilienceTest {
    @Test fun `one failed scene no longer blocks the other scenes chapter report or role`() = runBlocking {
        val store = MemoryPersonaStore()
        val fake = PersonaFakeModel().apply { failedScene = 0 }
        CreativePersonaAnalysisService(store, fake.service).run(1, 1)
        assertEquals("COMPLETED", store.profile.status)
        assertEquals(listOf("FAILED", "COMPLETED", "COMPLETED"), store.scenes.map { it.status })
        val document = requireNotNull(PersonaDocuments.read(store.analysis!!.rawResultJson))
        assertEquals(2, document.coverage.usable)
        assertEquals(1, document.coverage.failed)
        assertTrue(document.coverage.hasGaps)
        assertEquals(1, fake.count(CreativePersonaExplorationPrompt.SYSTEM))
        assertEquals(1, fake.count(CreativePersonaWritingPrompt.SYSTEM))
    }

    @Test fun `a restricted middle fragment preserves both neighbors and is never resent on resume`() = runBlocking {
        val store = MemoryPersonaStore()
        val text = (1..24).joinToString("\n") { "安全事件$it：人物权衡承诺与职位。".repeat(12) }
        store.sourceText = text
        store.scenes.clear()
        store.scenes += PersonaFixtures.scenes.first().copy(startOffset = 0, endOffset = text.length)
        val fake = PersonaFakeModel().apply {
            endpoint = endpoint.copy(contextWindow = 2048)
            sceneResult = { content -> if (content.contains("安全事件10："))
                AiResult.fail(AiError.ResponseStopped(ResponseStopKind.REFUSAL))
                else AiResult.ok("人物在压力下选择承担代价。") }
        }
        val service = CreativePersonaAnalysisService(store, fake.service)
        service.run(1, 1)
        assertEquals("PARTIAL", store.scenes.single().status)
        assertEquals(1, PersonaDocuments.read(store.analysis!!.rawResultJson)!!.coverage.partial)
        val scenesBefore = fake.count(CreativePersonaScenePrompt.SYSTEM)
        store.resume()
        service.run(1, store.profile.generation)
        assertEquals(scenesBefore, fake.count(CreativePersonaScenePrompt.SYSTEM))
    }

    @Test fun `all unavailable scenes preserve the existing edited role and never invent a report`() = runBlocking {
        val store = MemoryPersonaStore()
        val old = CreativePersonaWritingPersona.put(store.analysis!!.rawResultJson,
            PersonaWritingPersona("旧AI正文", editedText = "旧人工正文"))
        store.analysis = store.analysis!!.copy(rawResultJson = old)
        val before = store.analysis
        val fake = PersonaFakeModel().apply { sceneResult = { AiResult.fail(AiError.ResponseStopped(ResponseStopKind.REFUSAL)) } }
        CreativePersonaAnalysisService(store, fake.service).run(1, 1)
        assertEquals(before, store.analysis)
        assertNull(store.value)
        assertEquals(0, fake.count(CreativePersonaExplorationPrompt.SYSTEM))
        assertEquals(0, fake.count(CreativePersonaWritingPrompt.SYSTEM))
        assertTrue(store.scenes.all { it.status == "RESTRICTED" })
    }

    @Test fun `chapter merge failure falls back to safe ordered scene notes`() = runBlocking {
        val store = MemoryPersonaStore()
        val fake = PersonaFakeModel().apply { summaryResult = { AiResult.fail("synthetic merge failure") } }
        CreativePersonaAnalysisService(store, fake.service).run(1, 1)
        assertEquals("COMPLETED", store.profile.status)
        assertTrue(store.chapters.all { it.status == "PARTIAL" })
        val exploration = fake.calls.single { it.first == CreativePersonaExplorationPrompt.SYSTEM }.second
        assertTrue(exploration.contains("S1"))
        assertTrue(exploration.contains("S2"))
        assertTrue(exploration.contains("S3"))
    }

    @Test fun `report is committed before role compile and survives its failure with old edited role`() = runBlocking {
        val store = MemoryPersonaStore()
        store.analysis = store.analysis!!.copy(rawResultJson = CreativePersonaWritingPersona.put(
            store.analysis!!.rawResultJson, PersonaWritingPersona("旧AI", editedText = "旧人工")))
        val fake = PersonaFakeModel().apply { failWriting = true }
        CreativePersonaAnalysisService(store, fake.service).run(1, 1)
        val raw = store.analysis!!.rawResultJson
        val document = requireNotNull(PersonaDocuments.read(raw))
        assertEquals(PersonaFixtures.report, document.originalReport)
        assertTrue(document.roleInvalidated)
        assertTrue(document.roleError.isNotBlank())
        assertEquals("旧人工", CreativePersonaWritingPersona.read(raw)!!.editedText)
        assertNull(CreativePersonaWritingPersona.currentText(raw))
        assertEquals(1, store.reportSaves)
        val sceneCalls = fake.count(CreativePersonaScenePrompt.SYSTEM)
        val exploreCalls = fake.count(CreativePersonaExplorationPrompt.SYSTEM)
        fake.failWriting = false
        store.resume()
        CreativePersonaAnalysisService(store, fake.service).run(1, store.profile.generation)
        assertEquals(sceneCalls, fake.count(CreativePersonaScenePrompt.SYSTEM))
        assertEquals(exploreCalls, fake.count(CreativePersonaExplorationPrompt.SYSTEM))
        assertEquals("COMPLETED", store.profile.status)
    }

    @Test fun `auto abstract omits a flagged paragraph from first attempt all retries summaries and role`() = runBlocking {
        val store = MemoryPersonaStore()
        val sentinel = "OMITTED_PARAGRAPH_UNIQUE"
        val source = "人物守住承诺。\n【需抽象】$sentinel\n人物承担失职的后果。"
        store.sourceText = source
        store.scenes.clear()
        store.scenes += PersonaFixtures.scenes.first().copy(startOffset = 0, endOffset = source.length)
        val fake = PersonaFakeModel()
        var attempt = 0
        fake.sceneResult = { if (++attempt == 1) AiResult.fail(AiError.Network(IOException(sentinel))) else AiResult.ok("人物守住承诺并承担后果。") }
        CreativePersonaAnalysisService(store, fake.service).run(1, 1)
        assertEquals("COMPLETED", store.profile.status)
        assertFalse(fake.calls.any { it.second.contains(sentinel) })
        assertFalse(store.profile.errorMessage.contains(sentinel))
        assertFalse(store.scenes.any { it.summary.contains(sentinel) || it.errorMessage.contains(sentinel) })
    }

    @Test fun `confirmed summaries exclude source metadata legacy notes and unconfirmed scenes`() = runBlocking {
        val store = MemoryPersonaStore()
        store.profile = store.profile.copy(workTitle = "TITLE_SECRET", sourceFileName = "FILENAME_SECRET.txt")
        store.sourceText = "SOURCE_SECRET".repeat(100)
        store.scenes[0] = store.scenes[0].copy(status = "COMPLETED", summary = "LEGACY_NOTE_SECRET")
        store.checkpoints[PersonaAnalysisInputs.KEY] = PersonaAnalysisInputs.encode(PersonaAnalysisInputSettings(
            mode = PersonaAnalysisInputMode.CONFIRMED_SUMMARY, confirmedSummaries = mapOf(1L to "已确认：甲信守约定。")))
        val fake = PersonaFakeModel()
        CreativePersonaAnalysisService(store, fake.service).run(1, 1)
        assertEquals(listOf("COMPLETED", "WAITING_INPUT", "WAITING_INPUT"), store.scenes.map { it.status })
        assertEquals(1, fake.count(CreativePersonaScenePrompt.SYSTEM))
        fake.calls.forEach { (_, content) ->
            listOf("TITLE_SECRET", "FILENAME_SECRET", "SOURCE_SECRET", "LEGACY_NOTE_SECRET").forEach { assertFalse(content.contains(it)) }
        }
    }

    @Test fun `configuration and rate limits pause before visiting the remaining scenes`() = runBlocking {
        for (error in listOf(AiError.Unauthorized(), AiError.Server(429, "PRIVATE_SERVER_BODY"))) {
            val store = MemoryPersonaStore()
            val fake = PersonaFakeModel().apply { sceneResult = { AiResult.fail(error) } }
            CreativePersonaAnalysisService(store, fake.service).run(1, 1)
            assertEquals("PAUSED", store.profile.status)
            assertEquals(1, fake.count(CreativePersonaScenePrompt.SYSTEM))
            assertEquals(2, store.scenes.count { it.status == "PENDING" })
            assertFalse(store.profile.errorMessage.contains("PRIVATE_SERVER_BODY"))
        }
    }

    @Test fun `unchanged refused material is not sent again when model configuration changes`() = runBlocking {
        val store = MemoryPersonaStore()
        val fake = PersonaFakeModel().apply { sceneResult = { content ->
            if (content.contains(PersonaFixtures.pieces.first())) AiResult.fail(AiError.ResponseStopped(ResponseStopKind.REFUSAL))
            else AiResult.ok("安全场景笔记。") } }
        val service = CreativePersonaAnalysisService(store, fake.service)
        service.run(1, 1)
        val refusedCalls = fake.calls.count { it.first == CreativePersonaScenePrompt.SYSTEM && it.second.contains(PersonaFixtures.pieces.first()) }
        assertEquals(1, refusedCalls)
        fake.endpoint = fake.endpoint.copy(modelName = "same-source-new-config")
        store.resume(); service.run(1, store.profile.generation)
        assertEquals(refusedCalls, fake.calls.count { it.first == CreativePersonaScenePrompt.SYSTEM && it.second.contains(PersonaFixtures.pieces.first()) })
        assertEquals("RESTRICTED", store.scenes.first().status)
    }

    @Test fun `generic text checkpoint keeps refusal across model config changes until actual input changes`() = runBlocking {
        val store = MemoryPersonaStore()
        val fake = PersonaFakeModel()
        val key = "generic-summary"
        val material = "同一份已许可的安全材料。"
        val refusalIdentity = PersonaDocuments.hash(material)
        val firstFingerprint = fake.service.checkpointFingerprint(2, "固定阶段提示", key, listOf(material))
        fake.endpoint = fake.endpoint.copy(modelName = "other-config")
        val secondFingerprint = fake.service.checkpointFingerprint(2, "固定阶段提示", key, listOf(material))
        assertNotEquals(firstFingerprint, secondFingerprint)
        var calls = 0
        for (fingerprint in listOf(firstFingerprint, secondFingerprint)) {
            val failure = runCatching {
                personaTextCheckpoint(store, 1, 1, key, fingerprint, refusalIdentity = refusalIdentity) {
                    calls++
                    throw PersonaModelFailure(PersonaModelErrorKind.RESTRICTED,
                        originalError = AiError.Server(400, "PRIVATE_SERVER_BODY"))
                }
            }.exceptionOrNull() as PersonaModelFailure
            assertEquals(PersonaModelErrorKind.RESTRICTED, failure.kind)
        }
        assertEquals(1, calls)
        assertFalse(store.checkpoints.values.any { it.contains("PRIVATE_SERVER_BODY") })
        val changed = "用户新增的非露骨安全概要。"
        val changedFingerprint = fake.service.checkpointFingerprint(2, "固定阶段提示", key, listOf(changed))
        assertEquals("新安全分析。", personaTextCheckpoint(store, 1, 1, key, changedFingerprint,
            refusalIdentity = PersonaDocuments.hash(changed)) { calls++; "新安全分析。" })
        assertEquals(2, calls)
    }

    @Test fun `only explicit context failure enables bounded smaller fragment requests`() = runBlocking {
        val store = MemoryPersonaStore()
        val source = "安全人物选择承担后果。".repeat(60)
        store.sourceText = source; store.scenes.clear()
        store.scenes += PersonaFixtures.scenes.first().copy(startOffset = 0, endOffset = source.length)
        val fake = PersonaFakeModel().apply { sceneResult = { content ->
            if (content.length > 250) AiResult.fail(AiError.Server(400, "context_length_exceeded"))
            else AiResult.ok("人物选择并承担后果。") } }
        CreativePersonaAnalysisService(store, fake.service).run(1, 1)
        assertEquals("COMPLETED", store.scenes.single().status)
        assertEquals(7, fake.count(CreativePersonaScenePrompt.SYSTEM))
        assertEquals("COMPLETED", store.profile.status)
    }

    @Test fun `confirmed mode refuses legacy report recompilation without approved provenance`() = runBlocking {
        val store = MemoryPersonaStore()
        store.checkpoints[PERSONA_WRITING_TASK_KEY] = "compose-existing"
        store.checkpoints[PersonaAnalysisInputs.KEY] = PersonaAnalysisInputs.encode(PersonaAnalysisInputSettings(
            mode = PersonaAnalysisInputMode.CONFIRMED_SUMMARY, confirmedSummaries = mapOf(1L to "安全概要。")))
        val before = store.analysis
        val fake = PersonaFakeModel()
        CreativePersonaAnalysisService(store, fake.service).run(1, 1)
        assertEquals("PAUSED", store.profile.status); assertEquals(before, store.analysis)
        assertTrue(fake.calls.isEmpty())
    }

    @Test fun `repeated network failures pause rather than traversing the book`() = runBlocking {
        val store = MemoryPersonaStore()
        val fake = PersonaFakeModel().apply { sceneResult = { AiResult.fail(AiError.Timeout()) } }
        CreativePersonaAnalysisService(store, fake.service).run(1, 1)
        assertEquals("PAUSED", store.profile.status)
        assertTrue(fake.count(CreativePersonaScenePrompt.SYSTEM) <= 4)
        assertEquals("PENDING", store.scenes.last().status)
    }
}
