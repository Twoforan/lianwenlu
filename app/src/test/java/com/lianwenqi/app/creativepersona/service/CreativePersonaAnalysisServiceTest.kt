package com.lianwenqi.app.creativepersona.service

import com.lianwenqi.app.creativepersona.prompt.CreativePersonaScenePrompt
import com.lianwenqi.app.creativepersona.prompt.CreativePersonaWorkPrompt
import com.lianwenqi.app.creativepersona.prompt.CreativePersonaWritingPrompt
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class CreativePersonaAnalysisServiceTest {
    @Test fun `natural language pipeline publishes without any evidence or six dimension object`() = runBlocking {
        val store = MemoryPersonaStore(); val fake = PersonaFakeModel()
        CreativePersonaAnalysisService(store, fake.service) { "写作模型" }.run(1, 1)
        assertEquals("COMPLETED", store.profile.status)
        assertEquals(PersonaFixtures.persona, store.value?.text)
        assertEquals(3, fake.count(CreativePersonaScenePrompt.SYSTEM))
        assertEquals(2, fake.count(CreativePersonaWorkPrompt.DIGEST))
        assertEquals(1, fake.count(CreativePersonaWritingPrompt.SYSTEM))
        assertTrue(store.scenes.all { it.status == "COMPLETED" && it.analysisJson.isEmpty() })
        assertEquals("{}", store.analysis?.dimensionsJson)
        assertEquals(3, store.analysis?.resultVersion)
        assertFalse(store.stages.contains("VERIFYING"))
        assertFalse(store.stages.contains("EXTRACTING_RULES"))
        assertEquals(PersonaFixtures.source, store.sourceText)
    }

    @Test fun `failed scene retains subsequent successes and resume only requests missing notes`() = runBlocking {
        val store = MemoryPersonaStore(); val fake = PersonaFakeModel().apply { failedScene = 0 }
        val service = CreativePersonaAnalysisService(store, fake.service)
        service.run(1, 1)
        assertEquals("FAILED", store.profile.status)
        assertEquals(listOf("FAILED", "COMPLETED", "COMPLETED"), store.scenes.map { it.status })
        assertEquals("旧报告保留", store.analysis?.profileSummary)
        assertEquals(0, fake.count(CreativePersonaWritingPrompt.SYSTEM))
        val goodCalls = fake.calls.count { it.first == CreativePersonaScenePrompt.SYSTEM && !it.second.contains(PersonaFixtures.pieces[0]) }
        fake.failedScene = -1; store.resume(); service.run(1, store.profile.generation)
        assertEquals("COMPLETED", store.profile.status)
        assertEquals(goodCalls, fake.calls.count { it.first == CreativePersonaScenePrompt.SYSTEM && !it.second.contains(PersonaFixtures.pieces[0]) })
    }

    @Test fun `a saved final response resumes after publication failure without repeated model calls`() = runBlocking {
        val store = MemoryPersonaStore().apply { failPublication = true }; val fake = PersonaFakeModel()
        val service = CreativePersonaAnalysisService(store, fake.service)
        service.run(1, 1)
        assertEquals("FAILED", store.profile.status)
        assertEquals("旧报告保留", store.analysis?.profileSummary)
        assertTrue(store.checkpoints.containsKey("writing:v2"))
        val count = fake.calls.size
        store.failPublication = false; store.resume(); service.run(1, store.profile.generation)
        assertEquals("COMPLETED", store.profile.status)
        assertEquals(count, fake.calls.size)
        assertEquals(PersonaFixtures.persona, store.value?.text)
    }

    @Test fun `failed synthesis resumes from chapter notes and leaves current report visible`() = runBlocking {
        val store = MemoryPersonaStore(); val fake = PersonaFakeModel().apply { failWriting = true }
        val service = CreativePersonaAnalysisService(store, fake.service)
        service.run(1, 1)
        assertEquals("FAILED", store.profile.status)
        assertEquals("旧报告保留", store.analysis?.profileSummary)
        val prepared = fake.count(CreativePersonaScenePrompt.SYSTEM) to fake.count(CreativePersonaWorkPrompt.DIGEST)
        fake.failWriting = false; store.resume(); service.run(1, store.profile.generation)
        assertEquals("COMPLETED", store.profile.status)
        assertEquals(prepared, fake.count(CreativePersonaScenePrompt.SYSTEM) to fake.count(CreativePersonaWorkPrompt.DIGEST))
    }

    @Test fun `late writing response after pause cannot save or publish`() = runBlocking {
        val store = MemoryPersonaStore(); val fake = PersonaFakeModel().apply {
            beforeWriting = { store.profile = store.profile.copy(status = "PAUSED", generation = 2) }
        }
        assertTrue(runCatching { CreativePersonaAnalysisService(store, fake.service).run(1, 1) }.exceptionOrNull() is PersonaRunSuperseded)
        assertEquals("旧报告保留", store.analysis?.profileSummary)
        assertFalse(store.checkpoints.containsKey("writing:v2"))
        assertNull(store.value)
    }

    @Test fun `old analysis can be converted without confidence gates or another source request`() = runBlocking {
        val store = MemoryPersonaStore().apply {
            checkpoints[PERSONA_WRITING_TASK_KEY] = "compose-existing"
            profile = profile.copy(status = "COMPOSING_PERSONA", sceneAnalysisModelId = null)
            sourceText = ""; scenes.clear(); chapters.clear()
        }
        val fake = PersonaFakeModel()
        CreativePersonaAnalysisService(store, fake.service).run(1, 1)
        assertEquals("COMPLETED", store.profile.status)
        assertEquals(1, fake.calls.size)
        assertTrue(fake.calls.single().second.contains("旧报告保留"))
        assertFalse(store.checkpoints.containsKey(PERSONA_WRITING_TASK_KEY))
        assertEquals(PersonaFixtures.persona, store.value?.text)
    }

    @Test fun `nonshrinking complete summary larger than the old character limit remains usable`() = runBlocking {
        val store = MemoryPersonaStore(); val fake = PersonaFakeModel().apply { summaryReply = { "创作素材".repeat(3000) } }
        CreativePersonaAnalysisService(store, fake.service).run(1, 1)
        assertEquals("COMPLETED", store.profile.status)
        assertTrue(store.value!!.material.length > 12_000)
        assertEquals(2, fake.count(CreativePersonaWorkPrompt.DIGEST))
    }

    @Test fun `overwindow notes are partitioned without losing any source text and can resume`() = runBlocking {
        val store = MemoryPersonaStore().apply { failPublication = true }
        store.scenes.indices.forEach { index ->
            store.scenes[index] = store.scenes[index].copy(status = "COMPLETED", summary = "素材$index：" + "甲😀乙".repeat(2200))
        }
        val originals = store.scenes.map { it.summary }
        val fake = PersonaFakeModel().apply {
            endpoint = endpoint.copy(contextWindow = 4096)
            summaryReply = { "人物用隐瞒暂时维持关系，代价逐步累积，坦诚之后需要承担损失。" }
        }
        val service = CreativePersonaAnalysisService(store, fake.service)
        service.run(1, 1)
        assertEquals("FAILED", store.profile.status)
        assertTrue(store.profile.errorMessage.contains("模拟保存中断"))
        val requests = fake.calls.filter { it.first == CreativePersonaWorkPrompt.DIGEST }.map { it.second }
        originals.forEach { text ->
            val fragments = requests.map { it.substringAfter("以下素材按作品顺序排列，请整合创作偏向及条件：\n\n") }
                .filter { it.startsWith("素材") || it.contains("甲😀乙") }
            assertTrue(fragments.joinToString("").contains(text))
        }
        val count = fake.calls.size
        store.failPublication = false; store.resume(); service.run(1, store.profile.generation)
        assertEquals("COMPLETED", store.profile.status)
        assertEquals(count, fake.calls.size)
    }

    @Test fun `changing model configuration invalidates derived text checkpoints`() = runBlocking {
        val store = MemoryPersonaStore().apply { failPublication = true }; val fake = PersonaFakeModel()
        val service = CreativePersonaAnalysisService(store, fake.service)
        service.run(1, 1)
        val before = fake.count(CreativePersonaWorkPrompt.DIGEST)
        fake.endpoint = fake.endpoint.copy(modelName = "replacement")
        store.failPublication = false; store.resume(); service.run(1, store.profile.generation)
        assertEquals("COMPLETED", store.profile.status)
        assertTrue(fake.count(CreativePersonaWorkPrompt.DIGEST) > before)
        assertEquals(3, fake.count(CreativePersonaScenePrompt.SYSTEM))
    }
}
