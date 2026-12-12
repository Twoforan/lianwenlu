package com.lianwenqi.app.creativepersona.service

import com.lianwenqi.app.creativepersona.prompt.CreativePersonaExplorationPrompt
import com.lianwenqi.app.creativepersona.prompt.CreativePersonaScenePrompt
import com.lianwenqi.app.creativepersona.prompt.CreativePersonaWorkPrompt
import com.lianwenqi.app.creativepersona.prompt.CreativePersonaWritingPrompt
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class CreativePersonaAnalysisServiceTest {
    @Test fun `natural language pipeline saves exploration independently without a six dimension protocol`() = runBlocking {
        val store = MemoryPersonaStore(); val fake = PersonaFakeModel()
        CreativePersonaAnalysisService(store, fake.service, modelName = { "写作模型" }).run(1, 1)
        assertEquals("COMPLETED", store.profile.status)
        assertEquals(PersonaFixtures.persona, store.value?.text)
        assertEquals(3, fake.count(CreativePersonaScenePrompt.SYSTEM))
        assertEquals(2, fake.count(CreativePersonaWorkPrompt.DIGEST))
        assertEquals(1, fake.count(CreativePersonaExplorationPrompt.SYSTEM))
        assertEquals(1, fake.count(CreativePersonaWritingPrompt.SYSTEM))
        assertTrue(store.scenes.all { it.status == "COMPLETED" && it.analysisJson.contains("inputHash") })
        assertEquals("{}", store.analysis?.dimensionsJson)
        assertEquals(PERSONA_PROMPT_VERSION, store.analysis?.resultVersion)
        assertEquals(PersonaFixtures.report, PersonaDocuments.read(store.analysis!!.rawResultJson)?.originalReport)
        assertTrue(store.analysis!!.rawResultJson.contains("legacy"))
        assertFalse(store.stages.contains("VERIFYING")); assertFalse(store.stages.contains("EXTRACTING_RULES"))
        assertEquals(PersonaFixtures.source, store.sourceText)
    }

    @Test fun `failed scene no longer blocks publication and missing retry keeps successful requests`() = runBlocking {
        val store = MemoryPersonaStore(); val fake = PersonaFakeModel().apply { failedScene = 0 }
        val service = CreativePersonaAnalysisService(store, fake.service)
        service.run(1, 1)
        assertEquals("COMPLETED", store.profile.status)
        assertEquals(listOf("FAILED", "COMPLETED", "COMPLETED"), store.scenes.map { it.status })
        assertEquals(2, PersonaDocuments.read(store.analysis!!.rawResultJson)!!.coverage.usable)
        val goodCalls = fake.calls.count { it.first == CreativePersonaScenePrompt.SYSTEM && !it.second.contains(PersonaFixtures.pieces[0]) }
        fake.failedScene = -1; store.resume(); service.run(1, store.profile.generation)
        assertEquals("COMPLETED", store.profile.status)
        assertEquals(goodCalls, fake.calls.count { it.first == CreativePersonaScenePrompt.SYSTEM && !it.second.contains(PersonaFixtures.pieces[0]) })
        assertEquals(3, PersonaDocuments.read(store.analysis!!.rawResultJson)!!.coverage.complete)
    }

    @Test fun `saved role resumes after publication failure without repeating any model call`() = runBlocking {
        val store = MemoryPersonaStore().apply { failPublication = true }; val fake = PersonaFakeModel()
        val service = CreativePersonaAnalysisService(store, fake.service)
        service.run(1, 1)
        assertEquals("FAILED", store.profile.status)
        assertEquals(PersonaFixtures.report, PersonaDocuments.read(store.analysis!!.rawResultJson)!!.originalReport)
        assertTrue(store.checkpoints.containsKey("writing:v2"))
        val count = fake.calls.size
        store.failPublication = false; store.resume(); service.run(1, store.profile.generation)
        assertEquals("COMPLETED", store.profile.status); assertEquals(count, fake.calls.size)
        assertEquals(PersonaFixtures.persona, store.value?.text); assertEquals(1, store.reportSaves)
    }

    @Test fun `failed role synthesis resumes without another scene chapter or exploration request`() = runBlocking {
        val store = MemoryPersonaStore(); val fake = PersonaFakeModel().apply { failWriting = true }
        val service = CreativePersonaAnalysisService(store, fake.service)
        service.run(1, 1)
        assertEquals("FAILED", store.profile.status)
        assertEquals(PersonaFixtures.report, PersonaDocuments.read(store.analysis!!.rawResultJson)!!.originalReport)
        val prepared = fake.calls.filter { it.first != CreativePersonaWritingPrompt.SYSTEM }.size
        fake.failWriting = false; store.resume(); service.run(1, store.profile.generation)
        assertEquals("COMPLETED", store.profile.status)
        assertEquals(prepared, fake.calls.filter { it.first != CreativePersonaWritingPrompt.SYSTEM }.size)
    }

    @Test fun `late role response after pause cannot save or publish but already saved report remains`() = runBlocking {
        val store = MemoryPersonaStore(); val fake = PersonaFakeModel().apply {
            beforeWriting = { store.profile = store.profile.copy(status = "PAUSED", generation = 2) }
        }
        assertTrue(runCatching { CreativePersonaAnalysisService(store, fake.service).run(1, 1) }.exceptionOrNull() is PersonaRunSuperseded)
        assertEquals(PersonaFixtures.report, PersonaDocuments.read(store.analysis!!.rawResultJson)!!.originalReport)
        assertFalse(store.checkpoints.containsKey("writing:v2")); assertNull(store.value)
    }

    @Test fun `old report can be converted without another source request in auto mode`() = runBlocking {
        val store = MemoryPersonaStore().apply {
            checkpoints[PERSONA_WRITING_TASK_KEY] = "compose-existing"
            profile = profile.copy(status = "COMPOSING_PERSONA", sceneAnalysisModelId = null)
            sourceText = ""; scenes.clear(); chapters.clear()
        }
        val fake = PersonaFakeModel()
        CreativePersonaAnalysisService(store, fake.service).run(1, 1)
        assertEquals("COMPLETED", store.profile.status); assertEquals(1, fake.calls.size)
        assertTrue(fake.calls.single().second.contains("旧报告保留"))
        assertFalse(store.checkpoints.containsKey(PERSONA_WRITING_TASK_KEY)); assertEquals(PersonaFixtures.persona, store.value?.text)
    }

    @Test fun `nonshrinking complete chapter summary larger than old character limit reaches exploration`() = runBlocking {
        val store = MemoryPersonaStore(); val long = "创作素材".repeat(3000)
        val fake = PersonaFakeModel().apply { summaryReply = { long } }
        CreativePersonaAnalysisService(store, fake.service).run(1, 1)
        assertEquals("COMPLETED", store.profile.status)
        assertTrue(fake.calls.single { it.first == CreativePersonaExplorationPrompt.SYSTEM }.second.contains(long))
        assertEquals(2, fake.count(CreativePersonaWorkPrompt.DIGEST))
    }

    @Test fun `overwindow existing notes are partitioned losslessly and saved report resumes compilation only`() = runBlocking {
        val store = MemoryPersonaStore().apply { failPublication = true; checkpoints[PERSONA_REBUILD_TASK_KEY] = "rebuild-safe-notes" }
        store.scenes.indices.forEach { index ->
            store.scenes[index] = store.scenes[index].copy(status = "COMPLETED", summary = "素材$index：" + "甲😀乙".repeat(2200))
        }
        val fake = PersonaFakeModel().apply {
            endpoint = endpoint.copy(contextWindow = 4096)
            summaryReply = { "人物用隐瞒维持关系，代价逐步累积，坦诚之后需要承担损失。" }
        }
        val service = CreativePersonaAnalysisService(store, fake.service)
        service.run(1, 1)
        assertEquals("FAILED", store.profile.status)
        assertEquals(0, fake.count(CreativePersonaScenePrompt.SYSTEM))
        val requests = fake.calls.filter { it.first == CreativePersonaWorkPrompt.DIGEST }.map { it.second }
        assertTrue(requests.size > 3)
        (0..2).forEach { index -> assertTrue(requests.any { it.contains("素材$index：") }) }
        assertTrue(requests.filter { it.contains("甲😀乙") }.sumOf { it.windowed("甲😀乙".length).count { window -> window == "甲😀乙" } } >= 6600 - requests.size)
        requests.forEach { assertTrue(PersonaContextBudget(4096).fits(CreativePersonaWorkPrompt.DIGEST, it)) }
        val count = fake.calls.size
        store.failPublication = false; store.resume(); service.run(1, store.profile.generation)
        assertEquals("COMPLETED", store.profile.status); assertEquals(count, fake.calls.size)
    }

    @Test fun `changed model configuration invalidates role cache without rerunning saved report`() = runBlocking {
        val store = MemoryPersonaStore().apply { failPublication = true }; val fake = PersonaFakeModel()
        val service = CreativePersonaAnalysisService(store, fake.service)
        service.run(1, 1)
        val before = fake.count(CreativePersonaWritingPrompt.SYSTEM)
        fake.endpoint = fake.endpoint.copy(modelName = "replacement")
        store.failPublication = false; store.resume(); service.run(1, store.profile.generation)
        assertEquals("COMPLETED", store.profile.status)
        assertEquals(before + 1, fake.count(CreativePersonaWritingPrompt.SYSTEM))
        assertEquals(3, fake.count(CreativePersonaScenePrompt.SYSTEM)); assertEquals(1, fake.count(CreativePersonaExplorationPrompt.SYSTEM))
    }
}
