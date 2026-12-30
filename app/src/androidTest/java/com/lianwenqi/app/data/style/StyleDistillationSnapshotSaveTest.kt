package com.lianwenqi.app.data.style

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.data.AppDatabase
import com.lianwenqi.app.data.BookRepository
import com.lianwenqi.app.data.StyleRepository
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.StyleProfile
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Real Room/checkpoint round trips with injected results; never calls a provider or changes user preferences. */
@RunWith(AndroidJUnit4::class)
class StyleDistillationSnapshotSaveTest {
    private lateinit var db: AppDatabase
    private lateinit var styles: StyleRepository
    private lateinit var directory: File
    private val scopes = mutableListOf<CoroutineScope>()
    private val input = listOf(StyleSampleInput("阶段样本.txt", StyleSampleFormat.TXT, 1, 250, "甲".repeat(250)))
    private val model = AiModel(id = 7L, providerId = 1L, name = "fixture", alias = "阶段保存测试模型")
    private var batchCalls = 0
    private var finalCalls = 0
    private var batch: suspend (StyleDistillationBatch) -> StyleDistillationOutcome = {
        StyleDistillationOutcome.Success(analysis("第 ${it.index} 批累计得到的有效文风结果"))
    }
    private var finalize: suspend () -> StyleDistillationOutcome = {
        StyleDistillationOutcome.Success(analysis("最终整理后的有效文风结果"))
    }

    @Before fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        styles = StyleRepository(db)
        directory = File(context.cacheDir, "distillation-snapshot-${System.nanoTime()}").apply { check(mkdirs()) }
    }

    @After fun cleanup() = runBlocking {
        scopes.forEach { it.coroutineContext[Job]?.cancelAndJoin() }
        db.close()
        check(directory.name.startsWith("distillation-snapshot-") && directory.parentFile != null)
        directory.deleteRecursively()
        Unit
    }

    @Test fun runningSnapshotSkipRestoreAndFinalUpdateKeepBookBindingAndCoverage() = runBlocking {
        val secondStarted = CompletableDeferred<Unit>()
        val releaseSecond = CompletableDeferred<Unit>()
        batch = { item ->
            if (item.index == 2) {
                secondStarted.complete(Unit)
                releaseSecond.await()
                StyleDistillationOutcome.Failed("确定性失败，允许手动跳过")
            } else StyleDistillationOutcome.Success(analysis("第 ${item.index} 批累计得到的有效文风结果"))
        }
        finalize = { StyleDistillationOutcome.Failed("最终整理暂不可用") }
        val manager = manager()
        manager.start(model.id, input).join()
        val original = requireNotNull(manager.state.value.task)
        val running = scopes.last().launch { manager.run(original.id, original.generation) }
        withTimeout(10_000) { secondStarted.await() }
        val firstSnapshot = requireNotNull(manager.state.value.task)
        assertEquals(1, firstSnapshot.successfulBatches)
        manager.saveSnapshot(original.id, "阶段文风", snapshot = firstSnapshot).join()
        val stage = requireNotNull(styles.findByName("阶段文风"))
        assertEquals(StyleDistillationTaskStatus.RUNNING, manager.state.value.task?.status)
        assertEquals(2, batchCalls)
        assertEquals(0, finalCalls)
        assertTrue(File(directory, "sources-${original.id}.json").exists())
        assertEquals(100, StyleProfileSummaryReader.read(stage).includedChars)
        val book = BookRepository(db).createBook("阶段文风绑定验证", "", null, 0, "第%n卷", "第%n章")
        styles.bindBook(book, stage.id)
        releaseSecond.complete(Unit)
        withTimeout(10_000) { running.join() }
        val failed = requireNotNull(manager.state.value.task)
        assertTrue(failed.canSkipBatch)
        manager.skip(failed.id, failed.generation).join()
        val continuing = requireNotNull(manager.state.value.task)
        withTimeout(10_000) { manager.run(continuing.id, continuing.generation) }
        val partial = requireNotNull(manager.state.value.task)
        assertEquals(StyleDistillationTaskStatus.FAILED, partial.status)
        assertEquals(3, partial.processedBatches)
        assertEquals(2, partial.successfulBatches)
        assertEquals(listOf(2), partial.skippedBatches.map { it.index })
        assertEquals(150, partial.completedChars)
        assertEquals(250, partial.processedChars)
        assertEquals(1, finalCalls)
        assertFalse(partial.canSkipBatch)
        val restored = manager()
        restored.awaitReady()
        assertEquals(partial.skippedBatches, restored.state.value.task?.skippedBatches)
        assertEquals(stage.id, restored.state.value.task?.lastSavedProfileId)
        restored.saveSnapshot(original.id, "阶段文风", updateExisting = true).join()
        val updated = requireNotNull(styles.getProfile(stage.id))
        assertEquals(1, styles.allProfiles().size)
        assertEquals(150, StyleProfileSummaryReader.read(updated).includedChars)
        assertEquals(stage.id, db.bookDao().getById(book)?.styleId)
        val constraint = StyleConstraintLoader(styleIdOf = { stage.id }, profileOf = styles::getProfile).apply(book)
        assertTrue(constraint.snapshot is BookStyleSnapshot.Loaded)
        finalize = { StyleDistillationOutcome.Success(analysis("最终整理后的有效文风结果")) }
        restored.resume(original.id).join()
        val finalTask = requireNotNull(restored.state.value.task)
        withTimeout(10_000) { restored.run(finalTask.id, finalTask.generation) }
        restored.saveSnapshot(original.id, "阶段文风", updateExisting = true).join()
        assertEquals(StyleDistillationTaskStatus.SAVED, restored.state.value.task?.status)
        assertFalse(File(directory, "sources-${original.id}.json").exists())
        assertEquals(stage.id, db.bookDao().getById(book)?.styleId)
        assertEquals(3, batchCalls)
        assertEquals(2, finalCalls)
    }

    @Test fun frozenSnapshotCanBeSavedWhileMoreBatchesFinishAndManualEditsRequireSaveAs() = runBlocking {
        val secondStarted = CompletableDeferred<Unit>()
        val releaseSecond = CompletableDeferred<Unit>()
        val thirdStarted = CompletableDeferred<Unit>()
        val releaseThird = CompletableDeferred<Unit>()
        batch = { item ->
            if (item.index == 2) { secondStarted.complete(Unit); releaseSecond.await() }
            if (item.index == 3) { thirdStarted.complete(Unit); releaseThird.await() }
            StyleDistillationOutcome.Success(analysis("第 ${item.index} 批累计得到的有效文风结果"))
        }
        val manager = manager()
        manager.start(model.id, input).join()
        val task = requireNotNull(manager.state.value.task)
        val run = scopes.last().launch { manager.run(task.id, task.generation) }
        withTimeout(10_000) { secondStarted.await() }
        val frozen = requireNotNull(manager.state.value.task)
        releaseSecond.complete(Unit)
        withTimeout(10_000) { thirdStarted.await() }
        assertEquals(2, manager.state.value.task?.successfulBatches)
        manager.saveSnapshot(task.id, "冻结的第一批文风", snapshot = frozen).join()
        val saved = requireNotNull(styles.findByName("冻结的第一批文风"))
        assertEquals(StyleAnalysisCodec.encode(requireNotNull(frozen.accumulated)), saved.analysisJson)
        assertEquals(100, StyleProfileSummaryReader.read(saved).includedChars)
        assertEquals(2, manager.state.value.task?.successfulBatches)
        assertEquals(StyleDistillationTaskStatus.RUNNING, manager.state.value.task?.status)
        val manual = saved.copy(analysisJson = StyleAnalysisCodec.encode(analysis("用户后来在档案页主动编辑后的有效结果")))
        styles.updateProfile(manual)
        val edited = requireNotNull(styles.getProfile(saved.id))
        manager.saveSnapshot(task.id, saved.name, updateExisting = true).join()
        assertEquals(edited, styles.getProfile(saved.id))
        assertNotNull(manager.state.value.task?.saveError ?: manager.state.value.error ?: manager.state.value.task?.error)
        manager.saveSnapshot(task.id, "另存的第二批文风", updateExisting = false).join()
        assertEquals(2, styles.allProfiles().size)
        val another = requireNotNull(styles.findByName("另存的第二批文风"))
        assertTrue(another.id != saved.id)
        assertEquals(200, StyleProfileSummaryReader.read(another).includedChars)
        assertEquals(edited, styles.getProfile(saved.id))
        releaseThird.complete(Unit)
        withTimeout(10_000) { run.join() }
    }

    @Test fun renamingStageArchivePreventsAutomaticOverwriteAndAllowsSaveAs() = runBlocking {
        batch = { item ->
            if (item.index == 2) StyleDistillationOutcome.Failed("测试暂停于第二批")
            else StyleDistillationOutcome.Success(analysis("已成功保存第一批累计文风"))
        }
        val manager = manager()
        manager.start(model.id, input).join()
        val task = requireNotNull(manager.state.value.task)
        withTimeout(10_000) { manager.run(task.id, task.generation) }
        manager.saveSnapshot(task.id, "阶段原名").join()
        val initial = requireNotNull(styles.findByName("阶段原名"))
        styles.updateProfile(initial.copy(name = "用户后来改名"))
        val renamed = requireNotNull(styles.getProfile(initial.id))
        val callsBefore = batchCalls
        manager.saveSnapshot(task.id, "阶段原名", updateExisting = true).join()
        assertEquals(renamed, styles.getProfile(initial.id))
        assertEquals(1, styles.allProfiles().size)
        assertNotNull(manager.state.value.task?.saveError ?: manager.state.value.error ?: manager.state.value.task?.error)
        manager.saveSnapshot(task.id, "另存的阶段结果").join()
        assertEquals(2, styles.allProfiles().size)
        assertEquals(renamed, styles.getProfile(initial.id))
        assertEquals(callsBefore, batchCalls)
        assertEquals(0, finalCalls)
        assertEquals(StyleDistillationTaskStatus.FAILED, manager.state.value.task?.status)
        assertTrue(File(directory, "sources-${task.id}.json").exists())
    }

    @Test fun editBetweenManagerValidationAndRoomUpdateIsKeptAndCanBeSavedSeparately() = runBlocking {
        batch = { item ->
            if (item.index == 2) StyleDistillationOutcome.Failed("测试停于第二批")
            else StyleDistillationOutcome.Success(analysis("第一批可保存的有效文风结果"))
        }
        var interleavedEdit = false
        val manager = manager(beforeUpdate = { expected ->
            interleavedEdit = true
            styles.updateProfile(expected.copy(name = "更新提交前用户改名"))
        })
        manager.start(model.id, input).join()
        val task = requireNotNull(manager.state.value.task)
        withTimeout(10_000) { manager.run(task.id, task.generation) }
        manager.saveSnapshot(task.id, "并发保护阶段").join()
        val saved = requireNotNull(styles.findByName("并发保护阶段"))
        val book = BookRepository(db).createBook("并发更新绑定验证", "", null, 0, "第%n卷", "第%n章")
        styles.bindBook(book, saved.id)
        manager.saveSnapshot(task.id, "更新后的阶段", updateExisting = true).join()
        assertTrue(interleavedEdit)
        assertEquals("更新提交前用户改名", styles.getProfile(saved.id)?.name)
        assertNotNull(manager.state.value.task?.saveError)
        assertEquals(1, styles.allProfiles().size)
        assertEquals(saved.id, db.bookDao().getById(book)?.styleId)
        manager.saveSnapshot(task.id, "并发失败后另存").join()
        assertEquals(2, styles.allProfiles().size)
        assertEquals("更新提交前用户改名", styles.getProfile(saved.id)?.name)
        assertEquals(saved.id, db.bookDao().getById(book)?.styleId)
        assertEquals(2, batchCalls)
        assertEquals(0, finalCalls)
    }

    private suspend fun manager(
        beforeUpdate: suspend (StyleProfile) -> Unit = {}
    ): StyleDistillationTaskManager {
        val saver = StyleProfileSaver(styles)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO).also { scopes += it }
        return StyleDistillationTaskManager(
            repository = StyleDistillationTaskRepository(FileStyleDistillationTaskStore(directory)),
            scheduler = object : StyleDistillationScheduler {
                override suspend fun enqueue(taskId: String, generation: Long) = Unit
                override suspend fun cancel(taskId: String, generation: Long) = Unit
            },
            scope = scope, loadModel = { model },
            distill = { _, item, _, _ -> batchCalls++; batch(item) },
            finalize = { _, _, _ -> finalCalls++; finalize() },
            saveProfile = saver::save, findProfile = styles::findByName,
            batchChars = 100,
            updateProfile = { expected, name, draft ->
                beforeUpdate(expected)
                saver.updateSnapshot(expected, name, draft)
            }, getProfileById = styles::getProfile,
            findSavedOperation = styles::findDistillationSave
        ).also { it.awaitReady() }
    }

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
                StyleEvidence(dimension = dimension, feature = feature,
                    confidenceInterval = StyleConfidenceInterval(60, 85), evidenceQuality = "moderate",
                    sampleCoverage = "partial", evidence = "测试夹具中的明确证据", limitations = "仅用于确定性结构测试")
            },
            guidelineConfidence = rules.map { rule -> StyleGuidelineConfidence(
                rule = rule, confidenceInterval = StyleConfidenceInterval(60, 85), evidenceQuality = "moderate",
                sampleCoverage = "partial", evidence = "测试夹具中的动作证据", limitations = "仅用于确定性结构测试"
            ) }
        ).also { assertEquals(null, StyleAnalysisCodec.validate(it)) }
    }
}
