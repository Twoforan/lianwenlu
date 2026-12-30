package com.lianwenqi.app.data.style

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.ai.AiResult
import com.lianwenqi.app.ai.ModelEndpoint
import com.lianwenqi.app.data.AppDatabase
import com.lianwenqi.app.data.BackupRepository
import com.lianwenqi.app.data.BackupSections
import com.lianwenqi.app.data.BookRepository
import com.lianwenqi.app.data.Prefs
import com.lianwenqi.app.data.StyleRepository
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.Provider
import com.lianwenqi.app.ui.screens.StyleAnalysisPhase
import com.lianwenqi.app.ui.screens.StyleDistillationRunner
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** 真实服务、执行器、Room、写作约束和 ZIP 往返；模型响应使用确定性夹具。 */
@RunWith(AndroidJUnit4::class)
class StyleDistillationSaveTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val databases = mutableListOf<AppDatabase>()
    private val temporaryFiles = mutableListOf<File>()
    private val model = AiModel(id = 7L, providerId = 1L, name = "fixture", alias = "蒸馏测试模型")

    @After
    fun tearDown() {
        databases.forEach { it.close() }
        temporaryFiles.forEach { it.delete() }
    }

    @Test
    fun allBatchesAndFinalizationSaveV2ProfileThatCanGuideWriting() = runBlocking {
        val db = newDatabase()
        val repository = StyleRepository(db)
        val samples = listOf(sample("原文标记。".repeat(24_000)))
        val plan = StyleDistillationPlanner.plan(samples)
        assertTrue(plan.totalBatches > 1)
        val responses = mutableListOf<String>()
        val phases = mutableListOf<StyleAnalysisPhase>()
        var calls = 0
        val service = StyleDistillationService(
            modelLoader = { model },
            endpointLoader = {
                ModelEndpoint(provider = Provider(id = 1L, name = "fixture", baseUrl = "https://example.invalid"),
                    modelName = "fixture")
            },
            chat = { endpoint, turns ->
                calls++
                if (calls <= plan.totalBatches) {
                    assertEquals(StyleDistillationPrompt.SYSTEM, endpoint.systemPrompt)
                    assertTrue(turns.single().content.contains("第 $calls / ${plan.totalBatches} 批"))
                    if (calls > 1) assertTrue(turns.single().content.contains(responses.last()))
                } else {
                    assertEquals(StyleDistillationPrompt.FINAL_SYSTEM, endpoint.systemPrompt)
                    assertFalse(turns.single().content.contains("原文标记"))
                    assertTrue(turns.single().content.contains(responses.last()))
                }
                val response = StyleAnalysisCodec.encode(analysis("第 $calls 次模型整理的有效测试结论"))
                responses += response
                AiResult.ok(response)
            }
        )
        val ready = CompletableDeferred<StyleAnalysisDraft>()
        val runner = StyleDistillationRunner(
            scope = this, loadModel = { model }, distill = service::distillBatch,
            finalize = service::finalize, onPhase = { phases += it }, onProgress = {},
            onPreview = {}, onDraft = { ready.complete(it) }
        )
        runner.start(model.id, samples)
        val draft = withTimeout(10_000) { ready.await() }
        assertEquals(plan.totalBatches + 1, calls)
        assertEquals(StyleAnalysisPhase.ReadyToSave, phases.last())
        assertEquals(StyleAnalysisMode.DISTILLATION, draft.mode)
        assertEquals(plan.totalChars, draft.sampling.includedChars)
        assertTrue(repository.allProfiles().isEmpty())

        val saved = StyleProfileSaver(repository).save("完整蒸馏档案", draft)
        assertTrue(saved is StyleSaveResult.Success)
        val profile = repository.getProfile((saved as StyleSaveResult.Success).profile.id)!!
        assertEquals(responses.last(), profile.analysisJson)
        assertEquals(draft.sourceMeta, profile.sourceMeta)
        assertEquals(STYLE_ANALYSIS_SCHEMA_VERSION, profile.analysisVersion)
        val summary = StyleProfileSummaryReader.read(profile)
        assertTrue(summary.recognizable)
        assertTrue(summary.sourceLabel.contains("文风蒸馏"))
        assertEquals("全量分批蒸馏（${plan.totalBatches}批）", summary.strategyLabel)
        assertEquals(plan.totalChars, summary.includedChars)

        val book = BookRepository(db).createBook("文风绑定测试", "", null, 0, "第%n卷", "第%n章")
        repository.bindBook(book, profile.id)
        val application = StyleConstraintLoader(
            styleIdOf = { db.bookDao().getById(it)?.styleId }, profileOf = repository::getProfile
        ).apply(book)
        assertTrue(application.snapshot is BookStyleSnapshot.Loaded)
        assertTrue(application.block.contains("先写人物动作，再呈现情绪"))
        assertEquals(null, application.notice)
    }

    @Test
    fun backupRoundTripKeepsDistillationCoverageConfidenceAndBookBinding() = runBlocking {
        val original = newDatabase()
        val repository = StyleRepository(original)
        val draft = StyleDistillationDraftFactory.create(
            analysis("最终文风档案用于验证备份后保持完整"), listOf(sample("样本正文。".repeat(100))),
            model, batchCount = 3
        )
        val saved = StyleProfileSaver(repository).save("备份蒸馏档案", draft) as StyleSaveResult.Success
        val book = BookRepository(original).createBook("备份绑定测试", "", null, 0, "第%n卷", "第%n章")
        repository.bindBook(book, saved.profile.id)
        val prefs = Prefs(context)
        val backup = BackupRepository(original, context, prefs)
        // 使用独立缓存路径，避免覆盖用户或其他测试在同一分钟生成的备份。
        val file = File.createTempFile("style-distillation-", ".zip", context.cacheDir)
        temporaryFiles += file
        backup.writeBackupTo(Uri.fromFile(file), setOf(BackupSections.BOOKS))
        val payload = backup.readBackup(Uri.fromFile(file))

        val restoredDb = newDatabase()
        // 提前占用 id，确保断言覆盖恢复时的绑定重映射。
        restoredDb.styleProfileDao().insert(saved.profile.copy(id = 0, name = "已有档案"))
        // 仅验证文风与绑定的往返，不把内存库书籍 id 的大纲偏好写入真实 DataStore。
        val stylePayload = payload.copy(books = payload.books.map {
            it.copy(outlineCategories = emptyList(), outlineFields = emptyMap())
        })
        val result = BackupRepository(restoredDb, context, prefs).restore(stylePayload, overwrite = false)
        assertEquals(1, result.created)
        val restored = StyleRepository(restoredDb).findByName("备份蒸馏档案")!!
        assertTrue(restored.id != saved.profile.id)
        assertEquals(draft.analysisJson, restored.analysisJson)
        assertEquals(draft.sourceMeta, restored.sourceMeta)
        assertEquals(STYLE_ANALYSIS_SCHEMA_VERSION, restored.analysisVersion)
        assertEquals(restored.id, restoredDb.bookDao().getAll().single().styleId)
        assertEquals(StyleProfileSummaryReader.read(saved.profile), StyleProfileSummaryReader.read(restored))
        val parsed = StyleAnalysisCodec.parse(restored.analysisJson) as StyleAnalysisParseResult.Success
        assertEquals(draft.analysis.evidenceAndConfidence, parsed.analysis.evidenceAndConfidence)
        assertEquals(draft.analysis.guidelineConfidence, parsed.analysis.guidelineConfidence)
    }

    private fun newDatabase(): AppDatabase = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
        .allowMainThreadQueries().build().also { databases += it }

    private fun sample(text: String) = StyleSampleInput(
        fileName = "蒸馏样本.txt", format = StyleSampleFormat.TXT, order = 1,
        charCount = text.length, text = text
    )

    private fun analysis(overview: String): StyleAnalysis {
        val rules = listOf("先写人物动作，再呈现情绪", "切换场景时用具体声音作为落点")
        return StyleAnalysis(
            overview = overview,
            narration = listOf("第三人称限制视角"), sentenceRhythm = listOf("关键动作使用短句"),
            diction = listOf("使用具体动词"), description = listOf("从声音描写环境"),
            paragraphStructure = listOf("每段围绕一个动作"), dialogue = listOf("证据不足：对话太少"),
            emotion = listOf("通过动作表现情绪"), transition = listOf("用时间标记衔接场景"),
            writingGuidelines = rules, avoidances = listOf("避免抽象情绪标签"),
            evidenceAndConfidence = listOf(
                "narration" to "第三人称限制视角", "diction" to "使用具体动词",
                "sentenceRhythm" to "关键动作使用短句"
            ).map { (dimension, feature) ->
                StyleEvidence(
                    dimension = dimension, feature = feature, confidenceInterval = StyleConfidenceInterval(60, 85),
                    evidenceQuality = "moderate", sampleCoverage = "partial", evidence = "测试夹具中的明确证据",
                    limitations = "仅用于确定性结构测试"
                )
            },
            guidelineConfidence = rules.map { rule -> StyleGuidelineConfidence(
                rule = rule, confidenceInterval = StyleConfidenceInterval(60, 85),
                evidenceQuality = "moderate", sampleCoverage = "partial", evidence = "测试夹具中的动作证据",
                limitations = "仅用于确定性结构测试"
            ) }
        ).also { assertEquals("蒸馏夹具应符合 v2 协议", null, StyleAnalysisCodec.validate(it)) }
    }
}
