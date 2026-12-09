package com.lianwenqi.app.data.style

import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.StyleProfile
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Checkpoint/save commands only: all model and profile callbacks are local fakes. */
@OptIn(ExperimentalCoroutinesApi::class)
class StyleDistillationPartialTaskTest {
    @get:Rule val temporary = TemporaryFolder()
    private val analysis = (StyleAnalysisCodec.parse(StyleAnalysisFixtures.validV2Json()) as StyleAnalysisParseResult.Success).analysis
    private val model = AiModel(id = 7L, providerId = 1L, name = "fixture", alias = "固定模型")
    private val input = listOf(StyleSampleInput("本地样本.txt", StyleSampleFormat.TXT, 1, 250, "甲".repeat(250)))

    @Test fun `failed middle batch skips with new generation and finalizes only successful evidence`() = runTest {
        val fixture = Fixture(this)
        fixture.batch = { _, batch, _, previous ->
            if (batch.index > 1) assertEquals(analysis, previous)
            if (batch.index == 2) StyleDistillationOutcome.Failed("测试失败") else StyleDistillationOutcome.Success(analysis)
        }
        fixture.start()
        val original = fixture.task
        fixture.run()
        val failed = fixture.task
        assertTrue(failed.canSkipBatch)
        fixture.manager.skip(failed.id, failed.generation).join()
        val skipped = fixture.task
        assertTrue(skipped.generation > failed.generation)
        assertEquals(2, skipped.processedBatches)
        assertEquals(1, skipped.successfulBatches)
        assertEquals(100, skipped.completedChars)
        assertEquals(200, skipped.processedChars)
        assertEquals(StyleDistillationSkippedBatch(2, 100, "测试失败"), skipped.skippedBatches.single())
        assertTrue(fixture.cancelled.contains(original.id to original.generation))
        fixture.manager.skip(failed.id, failed.generation).join()
        assertEquals(skipped, fixture.task)
        fixture.run()
        assertEquals(listOf(1, 2, 3), fixture.calls)
        assertEquals(listOf(2), fixture.finalCounts)
        assertEquals(150, fixture.task.completedChars)
        assertEquals(250, fixture.task.processedChars)
        assertEquals(StyleDistillationTaskStatus.READY_TO_SAVE, fixture.task.status)
        val restored = Fixture(this, fixture.directory)
        restored.manager.awaitReady()
        assertEquals(fixture.task.skippedBatches, restored.task.skippedBatches)
        assertEquals(2, restored.task.successfulBatches)
    }

    @Test fun `first batch failure can be skipped and later first success receives no fabricated accumulator`() = runTest {
        val fixture = Fixture(this)
        fixture.batch = { _, batch, _, previous ->
            when (batch.index) {
                1 -> StyleDistillationOutcome.InvalidResult("格式错误")
                2 -> { assertNull(previous); StyleDistillationOutcome.Success(analysis) }
                else -> { assertEquals(analysis, previous); StyleDistillationOutcome.Success(analysis) }
            }
        }
        fixture.start()
        fixture.run()
        assertFalse(fixture.task.canSaveCurrent)
        fixture.manager.skip(fixture.task.id, fixture.task.generation).join()
        fixture.run()
        assertEquals(2, fixture.task.successfulBatches)
        assertEquals(listOf(2), fixture.finalCounts)
    }

    @Test fun `all skipped task never finalizes or saves and explains empty result`() = runTest {
        val fixture = Fixture(this)
        fixture.batch = { _, _, _, _ -> StyleDistillationOutcome.Failed("本批失败") }
        fixture.start()
        repeat(3) {
            fixture.run()
            val failed = fixture.task
            fixture.manager.skip(failed.id, failed.generation).join()
            fixture.manager.skip(failed.id, failed.generation).join()
        }
        assertEquals(3, fixture.task.processedBatches)
        assertEquals(0, fixture.task.successfulBatches)
        assertEquals(0, fixture.task.completedChars)
        assertEquals(250, fixture.task.processedChars)
        assertFalse(fixture.task.canSaveCurrent)
        assertFalse(fixture.task.canSkipBatch)
        assertTrue(fixture.task.error!!.contains("所有批次"))
        val scheduled = fixture.scheduled.size
        fixture.manager.resume(fixture.task.id).join()
        fixture.manager.saveSnapshot(fixture.task.id, "没有结果").join()
        assertEquals(scheduled, fixture.scheduled.size)
        assertTrue(fixture.finalCounts.isEmpty())
        assertEquals(0, fixture.saveCalls)
    }

    @Test fun `partial save stays frozen while worker reaches final result and keeps sources`() = runTest {
        val fixture = Fixture(this)
        val batchGate = CompletableDeferred<Unit>()
        val saveGate = CompletableDeferred<Unit>()
        fixture.batch = { _, batch, _, _ ->
            if (batch.index == 2) batchGate.await()
            StyleDistillationOutcome.Success(analysis.copy(overview = "成功批次${batch.index}的累计文风分析结果"))
        }
        fixture.start()
        val running = launch { fixture.run() }
        runCurrent()
        val frozen = fixture.task
        assertEquals(1, frozen.successfulBatches)
        fixture.saver = { name, draft -> saveGate.await(); fixture.commit(name, draft) }
        val saving = fixture.manager.saveSnapshot(frozen.id, "阶段结果", snapshot = frozen)
        runCurrent()
        assertNotNull(fixture.task.pendingSave)
        assertEquals(StyleDistillationTaskStatus.RUNNING, fixture.task.status)
        batchGate.complete(Unit)
        running.join()
        assertEquals(3, fixture.task.successfulBatches)
        assertEquals(StyleDistillationTaskStatus.READY_TO_SAVE, fixture.task.status)
        saveGate.complete(Unit)
        saving.join()
        val saved = fixture.profiles.values.single()
        val source = Json.parseToJsonElement(saved.sourceMeta) as JsonObject
        assertEquals(JsonPrimitive(100), source["includedChars"])
        assertEquals(JsonPrimitive(1), source["successfulBatches"])
        assertEquals(JsonPrimitive(false), source["finalized"])
        assertEquals(StyleAnalysisCodec.encode(frozen.accumulated!!), saved.analysisJson)
        assertEquals(3, fixture.task.successfulBatches)
        assertEquals(StyleDistillationTaskStatus.READY_TO_SAVE, fixture.task.status)
        assertNull(fixture.task.pendingSave)
        assertEquals(saved.id, fixture.task.lastSavedProfileId)
        assertTrue(fixture.repository.state.value.samples.isNotEmpty())
        assertTrue(File(fixture.directory, "sources-${frozen.id}.json").isFile)
    }

    @Test fun `repeated same snapshot is idempotent and final update preserves profile identity`() = runTest {
        val fixture = Fixture(this)
        fixture.start()
        fixture.repository.change(fixture.task.id) {
            it.copy(status = StyleDistillationTaskStatus.PAUSED, completedBatches = 1, completedChars = 100, accumulated = analysis)
        }
        val frozen = fixture.task
        fixture.manager.saveSnapshot(frozen.id, "可用文风", snapshot = frozen).join()
        fixture.manager.saveSnapshot(frozen.id, "可用文风", snapshot = frozen).join()
        assertEquals(1, fixture.saveCalls)
        assertEquals(1, fixture.profiles.size)
        val profileId = fixture.task.lastSavedProfileId
        fixture.manager.resume(frozen.id).join()
        fixture.run()
        fixture.manager.saveSnapshot(frozen.id, "完成文风", updateExisting = true).join()
        assertEquals(1, fixture.updateCalls)
        assertEquals(1, fixture.profiles.size)
        assertEquals(profileId, fixture.task.savedProfileId)
        assertEquals(StyleDistillationTaskStatus.SAVED, fixture.task.status)
        assertTrue(fixture.repository.state.value.samples.isEmpty())
        assertFalse(File(fixture.directory, "sources-${frozen.id}.json").exists())
        val source = Json.parseToJsonElement(fixture.profiles.getValue(profileId).sourceMeta) as JsonObject
        assertEquals(JsonPrimitive(250), source["includedChars"])
        assertEquals(JsonPrimitive(true), source["finalized"])
    }

    @Test fun `finalization failure can save accumulator without another model call or ending task`() = runTest {
        val fixture = Fixture(this)
        fixture.finalize = { _, _, _ -> StyleDistillationOutcome.Failed("最终整理离线") }
        fixture.start()
        fixture.run()
        val failed = fixture.task
        assertEquals(StyleDistillationTaskStage.FINALIZING, failed.stage)
        assertTrue(failed.canSaveCurrent)
        assertFalse(failed.canSkipBatch)
        fixture.manager.saveSnapshot(failed.id, "保留累计结果").join()
        assertEquals(3, fixture.calls.size)
        assertEquals(1, fixture.finalCounts.size)
        assertEquals(StyleDistillationTaskStatus.FAILED, fixture.task.status)
        assertEquals("最终整理离线", fixture.task.error)
        assertTrue(fixture.repository.state.value.samples.isNotEmpty())
        val source = Json.parseToJsonElement(fixture.profiles.values.single().sourceMeta) as JsonObject
        assertEquals(JsonPrimitive("FULL"), source["coverage"])
        assertEquals(JsonPrimitive(false), source["finalized"])
    }

    @Test fun `Room committed snapshot survives receipt disk failure and restart without duplicate write`() = runTest {
        val directory = temporary.newFolder()
        val delegate = FileStyleDistillationTaskStore(directory)
        var rejectReceipt = true
        val store = object : StyleDistillationTaskStore by delegate {
            override fun writeTask(task: StyleDistillationTask) {
                if (rejectReceipt && task.saveReceipt != null) error("收据写盘失败")
                delegate.writeTask(task)
            }
        }
        val profiles = mutableMapOf<Long, StyleProfile>()
        val first = Fixture(this, directory, profiles, store)
        first.start()
        first.repository.change(first.task.id) {
            it.copy(status = StyleDistillationTaskStatus.PAUSED, completedBatches = 1, completedChars = 100, accumulated = analysis)
        }
        val task = first.task
        first.manager.saveSnapshot(task.id, "中断后可恢复").join()
        assertEquals(1, profiles.size)
        assertNotNull(delegate.read()!!.first.pendingSave)
        assertNotNull(first.task.saveReceipt)
        rejectReceipt = false
        val restored = Fixture(this, directory, profiles)
        restored.manager.awaitReady()
        assertNull(restored.task.pendingSave)
        assertNotNull(restored.task.saveReceipt)
        assertEquals(StyleDistillationTaskStatus.PAUSED, restored.task.status)
        assertEquals(profiles.keys.single(), restored.task.lastSavedProfileId)
        restored.manager.saveSnapshot(task.id, "中断后可恢复").join()
        assertEquals(0, restored.saveCalls)
        assertEquals(1, profiles.size)
        assertTrue(File(directory, "sources-${task.id}.json").isFile)
    }

    @Test fun `save callback cancellation after commit leaves intent for restart reconciliation`() = runTest {
        val profiles = mutableMapOf<Long, StyleProfile>()
        val fixture = Fixture(this, profiles = profiles)
        fixture.start()
        fixture.repository.change(fixture.task.id) {
            it.copy(status = StyleDistillationTaskStatus.PAUSED, completedBatches = 1, completedChars = 100, accumulated = analysis)
        }
        fixture.saver = { name, draft ->
            fixture.commit(name, draft)
            throw CancellationException("进程停止前Room已提交")
        }
        fixture.manager.saveSnapshot(fixture.task.id, "提交后中断").join()
        assertNotNull(fixture.task.pendingSave)
        val restored = Fixture(this, fixture.directory, profiles)
        restored.manager.awaitReady()
        assertEquals(1, profiles.size)
        assertEquals(0, restored.saveCalls)
        assertNull(restored.task.pendingSave)
        assertNotNull(restored.task.saveReceipt)
    }

    @Test fun `rename or content edits to a saved stage prevent a later update`() = runTest {
        for (renameOnly in listOf(true, false)) {
            val fixture = Fixture(this)
            fixture.start()
            fixture.repository.change(fixture.task.id) {
                it.copy(status = StyleDistillationTaskStatus.PAUSED, completedBatches = 1, completedChars = 100, accumulated = analysis)
            }
            fixture.manager.saveSnapshot(fixture.task.id, "保存阶段").join()
            val id = fixture.task.lastSavedProfileId
            val saved = fixture.profiles.getValue(id)
            val changed = if (renameOnly) saved.copy(name = "用户改名", updatedAt = saved.updatedAt + 1)
                else saved.copy(analysisJson = "{}", updatedAt = saved.updatedAt + 1)
            fixture.profiles[id] = changed
            fixture.manager.saveSnapshot(fixture.task.id, "更新阶段", updateExisting = true).join()
            assertEquals(0, fixture.updateCalls)
            assertEquals(changed, fixture.profiles[id])
            assertNotNull(fixture.task.saveError)
        }
    }

    @Test fun `late old reply after failed-batch skip cannot replace newer result`() = runTest {
        val fixture = Fixture(this)
        val oldGate = CompletableDeferred<Unit>()
        fixture.batch = { _, batch, _, _ ->
            if (batch.index == 1) withContext(NonCancellable) { oldGate.await() }
            StyleDistillationOutcome.Success(analysis.copy(overview = "旧代不允许写入的累计文风结果"))
        }
        fixture.start()
        val old = fixture.task
        val running = launch { fixture.run() }
        runCurrent()
        fixture.repository.change(old.id, old.generation) {
            it.copy(status = StyleDistillationTaskStatus.FAILED, error = "请求失败", batchRequestFailed = true)
        }
        fixture.manager.skip(old.id, old.generation).join()
        fixture.batch = { _, _, _, _ -> StyleDistillationOutcome.Success(analysis) }
        fixture.run()
        oldGate.complete(Unit)
        running.join()
        assertEquals(analysis, fixture.task.finalAnalysis)
        assertEquals(1, fixture.task.skippedBatches.size)
        assertEquals(2, fixture.task.successfulBatches)
    }

    @Test fun `uncommitted interrupted snapshot does not automatically repeat save or alter execution checkpoint`() = runTest {
        val fixture = Fixture(this)
        fixture.start()
        fixture.repository.change(fixture.task.id) {
            it.copy(status = StyleDistillationTaskStatus.PAUSED, completedBatches = 1, completedChars = 100, accumulated = analysis)
        }
        fixture.saver = { _, _ -> throw CancellationException("Room提交前中断") }
        fixture.manager.saveSnapshot(fixture.task.id, "尚未提交").join()
        val restored = Fixture(this, fixture.directory)
        restored.manager.awaitReady()
        assertEquals(0, restored.saveCalls)
        assertTrue(restored.profiles.isEmpty())
        assertNull(restored.task.pendingSave)
        assertEquals(1, restored.task.successfulBatches)
        assertEquals(StyleDistillationTaskStatus.PAUSED, restored.task.status)
        assertNotNull(restored.task.saveError)
    }

    @Test fun `old release SAVING metadata reconciles after upgrade without a duplicate profile`() = runTest {
        val profiles = mutableMapOf<Long, StyleProfile>()
        val fixture = Fixture(this, profiles = profiles)
        fixture.start()
        fixture.run()
        val legacyMeta = """{"schemaVersion":2,"mode":"DISTILLATION","coverage":"FULL","totalChars":250,"includedChars":250,"batchChars":100,"batchCount":3,"totalSamples":1,"model":{"id":7,"identifier":"fixture","displayName":"固定模型"},"samples":[{"name":"本地样本.txt","format":"TXT","chars":250,"mode":"FULL"}]}"""
        profiles[77L] = StyleProfile(id = 77L, name = "旧版提交收据", sourceType = "CHAPTERS",
            sourceMeta = legacyMeta, analysisJson = StyleAnalysisCodec.encode(analysis),
            analysisVersion = analysis.schemaVersion, modelName = model.displayName)
        fixture.repository.change(fixture.task.id) {
            it.copy(status = StyleDistillationTaskStatus.SAVING, profileName = "旧版提交收据")
        }
        val restored = Fixture(this, fixture.directory, profiles)
        restored.manager.awaitReady()
        assertEquals(StyleDistillationTaskStatus.SAVED, restored.task.status)
        assertEquals(77L, restored.task.savedProfileId)
        assertEquals(0, restored.saveCalls)
        assertTrue(restored.repository.state.value.samples.isEmpty())
        assertFalse(File(fixture.directory, "sources-${fixture.task.id}.json").exists())
    }

    @Test fun `renamed committed archive before receipt recovery requires save as and remains unchanged`() = runTest {
        val profiles = mutableMapOf<Long, StyleProfile>()
        val fixture = Fixture(this, profiles = profiles)
        fixture.start()
        fixture.repository.change(fixture.task.id) {
            it.copy(status = StyleDistillationTaskStatus.PAUSED, completedBatches = 1, completedChars = 100, accumulated = analysis)
        }
        fixture.saver = { name, draft ->
            fixture.commit(name, draft)
            throw CancellationException("提交后停止，尚未写回保存记录")
        }
        fixture.manager.saveSnapshot(fixture.task.id, "提交时名称").join()
        val committed = profiles.values.single()
        val renamed = committed.copy(name = "恢复前用户改名", updatedAt = committed.updatedAt + 1)
        profiles[renamed.id] = renamed
        val restored = Fixture(this, fixture.directory, profiles)
        restored.manager.awaitReady()
        assertNull(restored.task.pendingSave)
        assertNull(restored.task.saveReceipt)
        assertNotNull(restored.task.saveError)
        assertEquals(renamed, profiles.getValue(renamed.id))
        restored.manager.saveSnapshot(restored.task.id, "阶段另存").join()
        assertEquals(2, profiles.size)
        assertEquals(renamed, profiles.getValue(renamed.id))
        assertEquals(1, restored.saveCalls)
        assertEquals(0, restored.updateCalls)
    }

    private inner class Fixture(
        scope: TestScope,
        val directory: File = temporary.newFolder(),
        val profiles: MutableMap<Long, StyleProfile> = mutableMapOf(),
        storeOverride: StyleDistillationTaskStore? = null
    ) {
        val calls = mutableListOf<Int>()
        val finalCounts = mutableListOf<Int>()
        val scheduled = mutableListOf<Pair<String, Long>>()
        val cancelled = mutableListOf<Pair<String, Long>>()
        var saveCalls = 0
        var updateCalls = 0
        var batch: suspend (Long, StyleDistillationBatch, Int, StyleAnalysis?) -> StyleDistillationOutcome =
            { _, _, _, _ -> StyleDistillationOutcome.Success(analysis) }
        var finalize: suspend (Long, StyleAnalysis, Int) -> StyleDistillationOutcome =
            { _, _, _ -> StyleDistillationOutcome.Success(analysis) }
        var saver: suspend (String, StyleAnalysisDraft) -> StyleSaveResult = { name, draft -> commit(name, draft) }
        val repository = StyleDistillationTaskRepository(storeOverride ?: FileStyleDistillationTaskStore(directory),
            StandardTestDispatcher(scope.testScheduler))
        val manager = StyleDistillationTaskManager(
            repository, object : StyleDistillationScheduler {
                override suspend fun enqueue(taskId: String, generation: Long) { scheduled += taskId to generation }
                override suspend fun cancel(taskId: String, generation: Long) { cancelled += taskId to generation }
            }, scope, loadModel = { model },
            distill = { id, batch, count, previous -> calls += batch.index; this.batch(id, batch, count, previous) },
            finalize = { id, previous, count -> finalCounts += count; this.finalize(id, previous, count) },
            saveProfile = { name, draft -> saveCalls++; saver(name, draft) },
            findProfile = { name -> profiles.values.firstOrNull { it.name == name } }, batchChars = 100,
            getProfileById = { profiles[it] },
            findSavedOperation = { operation -> profiles.values.firstOrNull {
                (Json.parseToJsonElement(it.sourceMeta) as? JsonObject)?.get("distillationSaveId") == JsonPrimitive(operation)
            } },
            updateProfile = { expected, name, draft ->
                updateCalls++
                if (profiles[expected.id] != expected) StyleSaveResult.Failure("并发编辑，未覆盖") else {
                    val changed = expected.copy(name = name, sourceType = draft.sourceType.name,
                        analysisJson = draft.analysisJson, sourceMeta = draft.sourceMeta,
                        modelName = draft.modelName, analysisVersion = draft.analysis.schemaVersion,
                        updatedAt = expected.updatedAt + 1)
                    profiles[expected.id] = changed
                    StyleSaveResult.Success(changed)
                }
            }
        )
        val task get() = requireNotNull(manager.state.value.task)
        fun commit(name: String, draft: StyleAnalysisDraft): StyleSaveResult.Success {
            val id = (profiles.keys.maxOrNull() ?: 0L) + 1
            val profile = StyleProfile(id = id, name = name, sourceType = draft.sourceType.name,
                sourceMeta = draft.sourceMeta, analysisJson = draft.analysisJson,
                analysisVersion = draft.analysis.schemaVersion, modelName = draft.modelName)
            profiles[id] = profile
            return StyleSaveResult.Success(profile)
        }
        suspend fun start() { manager.awaitReady(); manager.start(model.id, input).join() }
        suspend fun run() { val current = task; manager.run(current.id, current.generation) }
    }
}
