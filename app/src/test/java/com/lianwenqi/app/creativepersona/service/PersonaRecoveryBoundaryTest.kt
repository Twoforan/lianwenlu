package com.lianwenqi.app.creativepersona.service

import com.lianwenqi.app.ai.AiError
import com.lianwenqi.app.ai.AiResult
import com.lianwenqi.app.creativepersona.data.CreativePersonaChapter
import com.lianwenqi.app.creativepersona.prompt.CreativePersonaScenePrompt
import java.io.IOException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

/** Recovery regressions use only synthetic prose and in-memory suppliers. */
class PersonaRecoveryBoundaryTest {
    @Test fun `refused A and B remain excluded when returning to A with a new model configuration`() = runBlocking {
        val store = MemoryPersonaStore()
        val fake = PersonaFakeModel()
        val requested = mutableListOf<String>()
        val key = "recovery-refusal"
        val inputA = "安全概要甲：人物选择独立生活。"
        val inputB = "安全概要乙：人物决定履行约定。"
        for ((index, material) in listOf(inputA, inputB, inputA).withIndex()) {
            if (index > 0) store.resume()
            fake.endpoint = fake.endpoint.copy(modelName = "configuration-$index")
            val fingerprint = fake.service.checkpointFingerprint(2, "安全汇总任务", key, listOf(material))
            val failure = runCatching {
                personaTextCheckpoint(store, 1, store.profile.generation, key, fingerprint,
                    refusalIdentity = PersonaDocuments.hash(material)) {
                    requested += material
                    throw PersonaModelFailure(PersonaModelErrorKind.RESTRICTED)
                }
            }.exceptionOrNull()
            assertTrue(failure is PersonaModelFailure)
            assertEquals(PersonaModelErrorKind.RESTRICTED, (failure as PersonaModelFailure).kind)
        }
        assertEquals(listOf(inputA, inputB), requested)
        assertEquals(2, store.checkpoints.keys.count { it.contains(":refused-input:") })
        assertEquals(0, fake.calls.size)
    }

    @Test fun `matching summary settings cannot authorize a different report hash`() = runBlocking {
        val store = MemoryPersonaStore()
        val settings = PersonaAnalysisInputSettings(mode = PersonaAnalysisInputMode.CONFIRMED_SUMMARY,
            confirmedSummaries = mapOf(1L to "本次确认：人物选择独立成长。"))
        val document = PersonaAnalysisDocument(originalReport = "尚未获当前许可的旧报告。", insights = listOf(
            PersonaInsight("old", title = "旧判断", originalText = "OLD_REPORT_MUST_NOT_BE_SENT")))
        val raw = PersonaDocuments.put(CreativePersonaWritingPersona.put(store.analysis!!.rawResultJson,
            PersonaWritingPersona("旧AI正文", editedText = "当前人工正文")), document)
        store.analysis = store.analysis!!.copy(rawResultJson = raw)
        store.profile = store.profile.copy(status = "COMPOSING_PERSONA")
        store.checkpoints[PERSONA_WRITING_TASK_KEY] = "compose-existing"
        store.checkpoints[PersonaAnalysisInputs.KEY] = PersonaAnalysisInputs.encode(settings)
        store.checkpoints[PersonaAnalysisInputs.REPORT_STAMP_KEY] =
            "${settings.mode.name}\n${PersonaAnalysisInputs.settingsHash(settings)}\n${PersonaDocuments.hash("另一个已获许可的报告。")}"
        val fake = PersonaFakeModel()
        CreativePersonaAnalysisService(store, fake.service).run(1, store.profile.generation)
        assertEquals("PAUSED", store.profile.status)
        assertEquals(raw, store.analysis!!.rawResultJson)
        assertEquals("当前人工正文", CreativePersonaWritingPersona.currentText(raw))
        assertTrue(store.profile.analysisStage.contains("已确认摘要"))
        assertTrue(fake.calls.isEmpty())
        assertNull(store.value)
    }

    @Test fun `safe length draft survives a second network result or thrown IO failure`() = runBlocking {
        for (throwsIo in listOf(false, true)) {
            val requests = mutableListOf<String>()
            val model = CreativePersonaModelService({ PersonaFixtures.endpoint }, { _, turns ->
                requests += turns.single().content
                if (requests.size == 1) AiResult.ok("完整安全结论。\n未完成尾句", truncated = true)
                else if (throwsIo) throw IOException("PRIVATE_NETWORK_FAILURE")
                else AiResult.failPartial(AiError.Network(IOException("PRIVATE_NETWORK_FAILURE")), "不能采用的断流内容", truncated = true)
            }, retryDelayMillis = 0)
            val failure = runCatching { model.composeWritingPersona(2, "完整安全材料。") }.exceptionOrNull()
            assertTrue(failure is PersonaModelFailure)
            val typed = failure as PersonaModelFailure
            assertEquals(PersonaModelErrorKind.NETWORK, typed.kind)
            assertEquals("完整安全结论。", typed.partialText)
            assertEquals(2, typed.attempts)
            assertEquals(2, requests.size)
            assertFalse(typed.message.orEmpty().contains("PRIVATE_NETWORK_FAILURE"))
            assertTrue(requests.all { it.startsWith("完整安全材料。") })
            assertFalse(requests.last().contains("完整安全结论"))
            assertFalse(typed.partialText.contains("未完成尾句"))
        }
    }

    @Test fun `safe length draft survives an empty or thinking-only second response`() = runBlocking {
        var calls = 0
        val model = CreativePersonaModelService({ PersonaFixtures.endpoint }, { _, _ ->
            calls++
            if (calls == 1) AiResult.failPartial(AiError.OutputLimit(), "完整安全结论。\n未完成尾句", truncated = true)
            else AiResult.ok(" \n\t ", reasoning = "REASONING_IS_NOT_APPROVED_MATERIAL")
        }, retryDelayMillis = 0)
        val failure = runCatching { model.composeWritingPersona(2, "完整安全材料。") }.exceptionOrNull()
        assertTrue(failure is PersonaModelFailure)
        val typed = failure as PersonaModelFailure
        assertEquals(PersonaModelErrorKind.EMPTY, typed.kind)
        assertEquals("完整安全结论。", typed.partialText)
        assertEquals(2, calls)
        assertEquals(2, typed.attempts)
        assertFalse(typed.partialText.contains("REASONING"))
        assertFalse(typed.partialText.contains("未完成尾句"))
    }

    @Test fun `user supplement never receives an original source offset while unmodified source does`() = runBlocking {
        val original = "人物选择承担后果。😀"
        val source = "页眉\n$original\n尾注"
        val supplement = "补充概要：另一位人物尊重选择并独立成长。"
        for (withSupplement in listOf(false, true)) {
            val store = MemoryPersonaStore()
            val scene = PersonaFixtures.scenes.first().copy(startOffset = source.indexOf(original),
                endOffset = source.indexOf(original) + original.length, wordCount = original.length)
            store.sourceText = source
            store.scenes.clear(); store.scenes += scene
            store.chapters.clear()
            store.chapters += CreativePersonaChapter(id = scene.chapterId, profileId = 1, chapterIndex = 0,
                title = "定位测试章", startOffset = 0, endOffset = source.length, wordCount = original.length)
            val settings = PersonaAnalysisInputSettings(supplements = if (withSupplement) mapOf(scene.id to supplement) else emptyMap())
            store.checkpoints[PersonaAnalysisInputs.KEY] = PersonaAnalysisInputs.encode(settings)
            val preview = PersonaAnalysisInputs.preview(scene, source, settings)
            assertEquals(withSupplement, preview.hasSupplement)
            assertEquals(original, source.substring(preview.spans.single().startOffset, preview.spans.single().endOffset))
            val fake = PersonaFakeModel().apply { sceneReply = { "人物承担选择的后果，并允许对方独立成长。" } }
            CreativePersonaAnalysisService(store, fake.service).run(1, store.profile.generation)
            assertEquals("COMPLETED", store.profile.status)
            val processing = Json.decodeFromString<PersonaSceneProcessing>(store.scenes.single().analysisJson)
            assertTrue(processing.parts.isNotEmpty())
            if (withSupplement) {
                assertTrue(processing.parts.all { it.startOffset == -1 && it.endOffset == -1 })
                assertTrue(fake.calls.single { it.first == CreativePersonaScenePrompt.SYSTEM }.second.contains(supplement))
            } else {
                assertEquals(scene.startOffset, processing.parts.single().startOffset)
                assertEquals(scene.endOffset, processing.parts.single().endOffset)
            }
            assertEquals(source, store.sourceText)
        }
    }
}
