package com.lianwenqi.app.data.style

import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.StyleProfile
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class StyleDistillationTaskTest {
    @get:Rule val temporary = TemporaryFolder()
    private val analysis = (StyleAnalysisCodec.parse(StyleAnalysisFixtures.validV2Json()) as StyleAnalysisParseResult.Success).analysis
    private val model = AiModel(id = 7L, providerId = 1L, name = "fixture", alias = "蒸馏后台夹具")
    private val input = listOf(StyleSampleInput("样本.txt", StyleSampleFormat.TXT, 1, 250, "甲".repeat(250)))

    @Test
    fun `first failed batch can be reduced without reimport or losing coverage across restart`() = runTest {
        val directory = temporary.newFolder()
        val fixture = Fixture(this, directory, batchChars = 50_000)
        fixture.manager.awaitReady()
        val samples = input.map { it.copy(text = "甲".repeat(49_981), charCount = 49_981) }
        fixture.manager.start(7, samples).join()
        val original = fixture.manager.state.value.task!!
        assertEquals(50_000, original.batchChars)
        assertEquals(1, original.totalBatches)
        assertFalse(original.canRetrySmaller)
        fixture.batch = { _, _, _, _ -> StyleDistillationOutcome.Failed("请求过大") }
        fixture.manager.run(original.id, original.generation)
        assertTrue(fixture.manager.state.value.task!!.canRetrySmaller)
        fixture.manager.resume(original.id, original.generation, smallBatches = true).join()
        fixture.manager.resume(original.id, original.generation, smallBatches = true).join()
        assertEquals(2, fixture.scheduled.size)
        val restored = Fixture(this, directory)
        restored.manager.awaitReady()
        val checkpoint = restored.manager.state.value.task!!
        assertEquals(12_000, checkpoint.batchChars)
        assertEquals(5, checkpoint.totalBatches)
        assertFalse(checkpoint.copy(status = StyleDistillationTaskStatus.FAILED, batchRequestFailed = true).canRetrySmaller)
        assertEquals(samples, restored.manager.state.value.samples)
        restored.manager.run(original.id, original.generation)
        assertTrue(restored.calls.isEmpty())
        restored.manager.resume(checkpoint.id, checkpoint.generation).join()
        restored.manager.run(checkpoint.id, restored.manager.state.value.task!!.generation)
        assertEquals((1..5).toList(), restored.calls)
        assertEquals(49_981, restored.manager.state.value.task!!.completedChars)
        assertEquals(49_981, restored.manager.draft(restored.manager.state.value)!!.includedChars)
    }

    @Test
    fun `small context does not shrink new jobs or normal retries and only failed requests allow smaller batches`() = runTest {
        val fixture = Fixture(this, batchChars = StyleDistillationPlanner.DEFAULT_BATCH_CHARS,
            selectedModel = model.copy(contextWindow = 8_192))
        val manager = fixture.manager
        val samples = input.map { it.copy(text = "甲".repeat(100_001), charCount = 100_001) }
        manager.start(7, samples).join()
        val initial = manager.state.value.task!!
        assertEquals(50_000, initial.batchChars)
        assertEquals(3, initial.totalBatches)
        manager.pause(initial.id).join()
        val paused = manager.state.value.task!!
        manager.resume(paused.id, paused.generation, smallBatches = true).join()
        assertEquals(paused, manager.state.value.task)
        manager.resume(paused.id).join()
        val sizes = mutableListOf<Int>()
        fixture.batch = { _, batch, _, _ ->
            sizes += batch.charCount
            if (sizes.size == 1) StyleDistillationOutcome.Failed("超时") else StyleDistillationOutcome.Success(analysis)
        }
        manager.run(initial.id, manager.state.value.task!!.generation)
        val failed = manager.state.value.task!!
        assertEquals(listOf(50_000), sizes)
        assertTrue(failed.canRetrySmaller)
        assertFalse(failed.copy(batchRequestFailed = false).canRetrySmaller)
        assertFalse(failed.copy(stage = StyleDistillationTaskStage.FINALIZING).canRetrySmaller)
        assertFalse(failed.copy(totalBatches = 1, totalChars = 12_000).canRetrySmaller)
        assertTrue(failed.copy(totalBatches = 1, totalChars = 12_001).canRetrySmaller)
        assertFalse(failed.copy(batchChars = 4_000).canRetrySmaller)
        assertFalse(failed.copy(completedBatches = 2, completedChars = 100_000).canRetrySmaller)
        manager.resume(failed.id, failed.generation).join()
        manager.run(initial.id, manager.state.value.task!!.generation)
        assertEquals(listOf(50_000, 50_000, 50_000, 1), sizes)
        assertEquals(1, fixture.finalCalls)
    }

    @Test
    fun `shrinking after success and skip keeps natural boundaries across restart and save`() = runTest {
        val directory = temporary.newFolder()
        val fixture = Fixture(this, directory, batchChars = 50_000)
        val kept = "甲".repeat(39_999) + "。"
        val skipped = "乙".repeat(50_000)
        val tail = "丙".repeat(25_001)
        val text = kept + skipped + tail
        val samples = input.map { it.copy(text = text, charCount = text.length) }
        fixture.batch = { _, batch, _, _ ->
            if (batch.index == 1) StyleDistillationOutcome.Success(analysis) else StyleDistillationOutcome.Failed("请求过大")
        }
        val manager = fixture.manager
        manager.start(7, samples).join()
        val initial = manager.state.value.task!!
        manager.run(initial.id, initial.generation)
        manager.skip(initial.id, initial.generation).join()
        manager.run(initial.id, manager.state.value.task!!.generation)
        val failed = manager.state.value.task!!
        assertEquals(90_000, failed.processedChars)
        assertTrue(failed.canRetrySmaller)
        manager.resume(failed.id, initial.generation, smallBatches = true).join()
        assertEquals(failed, manager.state.value.task)
        manager.resume(failed.id, failed.generation, smallBatches = true).join()

        val restored = Fixture(this, directory)
        restored.manager.awaitReady()
        val checkpoint = restored.manager.state.value.task!!
        assertEquals(5, checkpoint.totalBatches)
        assertEquals(12_000, checkpoint.batchChars)
        assertEquals(failed.skippedBatches, checkpoint.skippedBatches)
        assertEquals(kept.length, checkpoint.completedChars)
        restored.manager.saveSnapshot(checkpoint.id, "阶段文风").join()
        assertTrue(restored.saved!!.sourceMeta.contains("1-40000"))
        val sent = mutableListOf<String>()
        restored.batch = { _, batch, _, previous ->
            assertEquals(analysis, previous)
            sent += batch.segments.single().text
            StyleDistillationOutcome.Success(analysis)
        }
        restored.manager.resume(checkpoint.id).join()
        restored.manager.run(checkpoint.id, restored.manager.state.value.task!!.generation)
        assertEquals(listOf(3, 4, 5), restored.calls)
        assertEquals(tail.chunked(12_000), sent)
        val draft = restored.manager.draft(restored.manager.state.value)!!
        assertEquals(kept + tail, draft.sampling.blocks.single().text)
        assertTrue(draft.sourceMeta.contains("1-40000,90001-102000,102001-114000,114001-115001"))
    }

    @Test
    fun `completed batch checkpoint survives a new process without repeating successful work`() = runTest {
        val directory = temporary.newFolder()
        val first = Fixture(this, directory)
        first.batch = { _, batch, _, _ ->
            if (batch.index == 2) StyleDistillationOutcome.Failed("离线")
            else StyleDistillationOutcome.Success(analysis)
        }
        first.start()
        val task = first.manager.state.value.task!!
        first.manager.run(task.id, task.generation)
        assertEquals(listOf(1, 2), first.calls)
        assertEquals(1, first.manager.state.value.task!!.completedBatches)
        assertEquals(StyleDistillationTaskStatus.FAILED, first.manager.state.value.task!!.status)
        val second = Fixture(this, directory)
        second.manager.awaitReady()
        assertEquals(1, second.manager.state.value.task!!.completedBatches)
        assertEquals(input, second.manager.state.value.samples)
        second.manager.resume(task.id).join()
        val resumed = second.manager.state.value.task!!
        second.manager.run(resumed.id, resumed.generation)
        assertEquals(listOf(2, 3), second.calls)
        assertEquals(1, second.finalCalls)
        assertEquals(StyleDistillationTaskStatus.READY_TO_SAVE, second.manager.state.value.task!!.status)
    }

    @Test
    fun `interrupted running task restores paused and only resumes after user command`() = runTest {
        val directory = temporary.newFolder()
        val fixture = Fixture(this, directory)
        fixture.start()
        val queued = fixture.manager.state.value.task!!
        fixture.repository.change(queued.id) { it.copy(status = StyleDistillationTaskStatus.RUNNING) }
        val restored = Fixture(this, directory)
        restored.manager.awaitReady()
        val checkpoint = restored.manager.state.value.task!!
        assertEquals(StyleDistillationTaskStatus.PAUSED, checkpoint.status)
        assertTrue(checkpoint.generation > queued.generation)
        assertTrue(restored.scheduled.isEmpty())
        restored.manager.run(queued.id, queued.generation)
        assertTrue(restored.calls.isEmpty())
        restored.manager.resume(queued.id).join()
        assertEquals(1, restored.scheduled.size)
    }

    @Test
    fun `late old batch cannot overwrite replacement task and old notification actions are harmless`() = runTest {
        val fixture = Fixture(this)
        val gate = CompletableDeferred<Unit>()
        fixture.batch = { _, _, _, _ ->
            withContext(NonCancellable) { gate.await() }
            StyleDistillationOutcome.Success(analysis.copy(overview = "旧请求内容不能覆盖新任务的最终分析结果"))
        }
        fixture.start()
        val old = fixture.manager.state.value.task!!
        val oldRun = launch { fixture.manager.run(old.id, old.generation) }
        runCurrent()
        fixture.manager.pause(old.id).join()
        fixture.manager.discard(old.id).join()
        fixture.batch = { _, _, _, _ -> StyleDistillationOutcome.Success(analysis) }
        fixture.manager.start(7, input.take(1).map { it.copy(text = "乙".repeat(50), charCount = 50) }).join()
        val newer = fixture.manager.state.value.task!!
        fixture.manager.pause(newer.id, old.generation + 100).join()
        assertEquals(StyleDistillationTaskStatus.QUEUED, fixture.manager.state.value.task!!.status)
        val newRun = launch { fixture.manager.run(newer.id, newer.generation) }
        gate.complete(Unit)
        oldRun.join()
        newRun.join()
        assertEquals(newer.id, fixture.manager.state.value.task!!.id)
        assertEquals(analysis, fixture.manager.state.value.task!!.finalAnalysis)
        assertEquals(50, fixture.manager.state.value.task!!.completedChars)
        fixture.manager.pause(old.id).join()
        assertEquals(StyleDistillationTaskStatus.READY_TO_SAVE, fixture.manager.state.value.task!!.status)
    }

    @Test
    fun `pause during finalization preserves all batches and retry invokes finalization only`() = runTest {
        val fixture = Fixture(this)
        val gate = CompletableDeferred<Unit>()
        fixture.finalize = { _, _, _ -> gate.await(); StyleDistillationOutcome.Success(analysis) }
        fixture.start()
        val task = fixture.manager.state.value.task!!
        val run = launch { fixture.manager.run(task.id, task.generation) }
        runCurrent()
        assertEquals(StyleDistillationTaskStage.FINALIZING, fixture.manager.state.value.task!!.stage)
        fixture.manager.pause(task.id).join()
        run.cancel()
        run.join()
        assertEquals(3, fixture.manager.state.value.task!!.completedBatches)
        fixture.finalize = { _, _, _ -> StyleDistillationOutcome.Success(analysis) }
        fixture.manager.resume(task.id).join()
        val resumed = fixture.manager.state.value.task!!
        fixture.manager.run(task.id, resumed.generation)
        assertEquals(listOf(1, 2, 3), fixture.calls)
        assertEquals(2, fixture.finalCalls)
        assertEquals(StyleDistillationTaskStatus.READY_TO_SAVE, fixture.manager.state.value.task!!.status)
    }

    @Test
    fun `one task and one worker generation cannot generate duplicate requests`() = runTest {
        val fixture = Fixture(this)
        fixture.start()
        val task = fixture.manager.state.value.task!!
        fixture.manager.start(7, input).join()
        assertEquals(task.id, fixture.manager.state.value.task!!.id)
        assertEquals(1, fixture.scheduled.size)
        val first = async { fixture.manager.run(task.id, task.generation) }
        val second = async { fixture.manager.run(task.id, task.generation) }
        first.await()
        second.await()
        assertEquals(listOf(1, 2, 3), fixture.calls)
        assertEquals(1, fixture.finalCalls)
    }

    @Test
    fun `ready draft and name survive restart and source text is deleted only after confirmed save`() = runTest {
        val directory = temporary.newFolder()
        val fixture = Fixture(this, directory)
        fixture.start()
        val task = fixture.manager.state.value.task!!
        fixture.manager.run(task.id, task.generation)
        fixture.manager.rename(task.id, "保留的档案名称").join()
        val restored = Fixture(this, directory)
        restored.manager.awaitReady()
        assertEquals("保留的档案名称", restored.manager.state.value.task!!.profileName)
        assertEquals(StyleAnalysisMode.DISTILLATION, restored.manager.draft(restored.manager.state.value)!!.mode)
        assertTrue(File(directory, "sources-${task.id}.json").isFile)
        restored.manager.save(task.id, "保留的档案名称").join()
        assertEquals(StyleDistillationTaskStatus.SAVED, restored.manager.state.value.task!!.status)
        assertFalse(File(directory, "sources-${task.id}.json").exists())
        assertTrue(restored.manager.state.value.samples.isEmpty())
        assertNotNull(restored.saved)
        val savedAgain = Fixture(this, directory)
        savedAgain.manager.awaitReady()
        assertEquals(StyleDistillationTaskStatus.SAVED, savedAgain.manager.state.value.task!!.status)
        assertTrue(savedAgain.calls.isEmpty())
    }

    @Test
    fun `save failure retains final draft and restart reconciles a committed save`() = runTest {
        val directory = temporary.newFolder()
        val fixture = Fixture(this, directory)
        fixture.start()
        val task = fixture.manager.state.value.task!!
        fixture.manager.run(task.id, task.generation)
        fixture.saver = { _, _ -> StyleSaveResult.Failure("磁盘暂不可写") }
        fixture.manager.save(task.id, "待保存档案").join()
        assertEquals(StyleDistillationTaskStatus.READY_TO_SAVE, fixture.manager.state.value.task!!.status)
        assertEquals("磁盘暂不可写", fixture.manager.state.value.task!!.error)
        val draft = fixture.manager.draft(fixture.manager.state.value)!!
        val alreadyCommitted = StyleProfile(id = 77L, name = "待保存档案", sourceMeta = draft.sourceMeta,
            analysisJson = draft.analysisJson, analysisVersion = draft.analysis.schemaVersion, modelName = draft.modelName)
        fixture.repository.change(task.id) { it.copy(status = StyleDistillationTaskStatus.SAVING, profileName = alreadyCommitted.name) }
        val restored = Fixture(this, directory, existingProfile = alreadyCommitted)
        restored.manager.awaitReady()
        assertEquals(StyleDistillationTaskStatus.SAVED, restored.manager.state.value.task!!.status)
        assertEquals(77L, restored.manager.state.value.task!!.savedProfileId)
        assertFalse(File(directory, "sources-${task.id}.json").exists())
        assertNull(restored.saved)
    }

    @Test
    fun `durable storage failure never advances the committed checkpoint`() = runTest {
        val delegate = FileStyleDistillationTaskStore(temporary.newFolder())
        var rejectWrite = false
        val store = object : StyleDistillationTaskStore by delegate {
            override fun writeTask(task: StyleDistillationTask) {
                if (rejectWrite && task.completedBatches > 0) error("磁盘已满")
                delegate.writeTask(task)
            }
        }
        val fixture = Fixture(this, storeOverride = store)
        fixture.batch = { _, _, _, _ -> rejectWrite = true; StyleDistillationOutcome.Success(analysis) }
        fixture.start()
        val task = fixture.manager.state.value.task!!
        fixture.manager.run(task.id, task.generation)
        assertEquals(0, fixture.manager.state.value.task!!.completedBatches)
        assertEquals(0, delegate.read()!!.first.completedBatches)
        assertEquals(listOf(1), fixture.calls)
        assertEquals(StyleDistillationTaskStatus.FAILED, fixture.manager.state.value.task!!.status)
    }

    @Test
    fun `full disk stops further requests and still allows an in memory pause`() = runTest {
        val delegate = FileStyleDistillationTaskStore(temporary.newFolder())
        var full = false
        val store = object : StyleDistillationTaskStore by delegate {
            override fun writeTask(task: StyleDistillationTask) {
                if (full) error("磁盘已满")
                delegate.writeTask(task)
            }
        }
        val fixture = Fixture(this, storeOverride = store)
        fixture.batch = { _, _, _, _ -> full = true; StyleDistillationOutcome.Success(analysis) }
        fixture.start()
        val task = fixture.manager.state.value.task!!
        fixture.manager.run(task.id, task.generation)
        assertEquals(StyleDistillationTaskStatus.PAUSED, fixture.manager.state.value.task!!.status)
        assertTrue(fixture.manager.state.value.error!!.contains("未能保存"))
        assertEquals(0, delegate.read()!!.first.completedBatches)
        assertEquals(listOf(1), fixture.calls)
        fixture.manager.resume(task.id).join()
        assertEquals(StyleDistillationTaskStatus.PAUSED, fixture.manager.state.value.task!!.status)
        assertEquals(1, fixture.scheduled.size)
    }

    @Test
    fun `committed save checkpoint failure retries only the checkpoint`() = runTest {
        val directory = temporary.newFolder()
        val delegate = FileStyleDistillationTaskStore(directory)
        var rejectSaved = true
        val store = object : StyleDistillationTaskStore by delegate {
            override fun writeTask(task: StyleDistillationTask) {
                if (rejectSaved && task.status == StyleDistillationTaskStatus.SAVED) error("磁盘已满")
                delegate.writeTask(task)
            }
        }
        val fixture = Fixture(this, directory, storeOverride = store)
        fixture.start()
        val task = fixture.manager.state.value.task!!
        fixture.manager.run(task.id, task.generation)
        fixture.manager.save(task.id, "已经落库的档案").join()
        assertEquals(1, fixture.saveCalls)
        assertEquals(77L, fixture.manager.state.value.task!!.savedProfileId)
        assertEquals(StyleDistillationTaskStatus.READY_TO_SAVE, fixture.manager.state.value.task!!.status)
        assertEquals(StyleDistillationTaskStatus.SAVING, delegate.read()!!.first.status)
        assertTrue(File(directory, "sources-${task.id}.json").exists())
        fixture.manager.rename(task.id, "不能修改已保存的收据").join()
        assertEquals("已经落库的档案", fixture.manager.state.value.task!!.profileName)
        rejectSaved = false
        fixture.manager.save(task.id, "不得重复保存的新名字").join()
        assertEquals(1, fixture.saveCalls)
        assertEquals(StyleDistillationTaskStatus.SAVED, fixture.manager.state.value.task!!.status)
        assertEquals("已经落库的档案", fixture.manager.state.value.task!!.profileName)
        assertFalse(File(directory, "sources-${task.id}.json").exists())
        assertTrue(fixture.cancelled.contains(task.id to task.generation))
    }

    @Test
    fun `save error after archive commit is reconciled in the same process`() = runTest {
        val fixture = Fixture(this)
        fixture.start()
        val task = fixture.manager.state.value.task!!
        fixture.manager.run(task.id, task.generation)
        fixture.saver = { name, draft ->
            fixture.saved = StyleProfile(id = 77L, name = name, sourceMeta = draft.sourceMeta,
                analysisJson = draft.analysisJson, analysisVersion = draft.analysis.schemaVersion, modelName = draft.modelName)
            StyleSaveResult.Failure("落库后读回失败")
        }
        fixture.manager.save(task.id, "需要对账的档案").join()
        assertEquals(1, fixture.saveCalls)
        assertEquals(StyleDistillationTaskStatus.SAVED, fixture.manager.state.value.task!!.status)
        assertEquals(77L, fixture.manager.state.value.task!!.savedProfileId)
        assertTrue(fixture.manager.state.value.samples.isEmpty())
    }

    @Test
    fun `committed save checkpoint failure reconciles after process restart`() = runTest {
        val directory = temporary.newFolder()
        val delegate = FileStyleDistillationTaskStore(directory)
        val store = object : StyleDistillationTaskStore by delegate {
            override fun writeTask(task: StyleDistillationTask) {
                if (task.status == StyleDistillationTaskStatus.SAVED) error("磁盘已满")
                delegate.writeTask(task)
            }
        }
        val first = Fixture(this, directory, storeOverride = store)
        first.start()
        val task = first.manager.state.value.task!!
        first.manager.run(task.id, task.generation)
        first.manager.save(task.id, "重启对账的档案").join()
        val restored = Fixture(this, directory, existingProfile = first.saved)
        restored.manager.awaitReady()
        assertEquals(StyleDistillationTaskStatus.SAVED, restored.manager.state.value.task!!.status)
        assertEquals(77L, restored.manager.state.value.task!!.savedProfileId)
        assertEquals(0, restored.saveCalls)
        assertFalse(File(directory, "sources-${task.id}.json").exists())
    }

    @Test
    fun `saved cleanup failure remains visible and retries on startup`() = runTest {
        val directory = temporary.newFolder()
        val delegate = FileStyleDistillationTaskStore(directory)
        var rejectCleanup = true
        val store = object : StyleDistillationTaskStore by delegate {
            override fun removeSources(taskId: String) {
                if (rejectCleanup) error("无法删除临时样本")
                delegate.removeSources(taskId)
            }
        }
        val first = Fixture(this, directory, storeOverride = store)
        first.start()
        val task = first.manager.state.value.task!!
        first.manager.run(task.id, task.generation)
        first.manager.save(task.id, "清理可重试档案").join()
        assertEquals(StyleDistillationTaskStatus.SAVED, first.manager.state.value.task!!.status)
        assertNotNull(first.manager.state.value.error)
        val restored = Fixture(this, directory, storeOverride = store)
        restored.manager.awaitReady()
        assertEquals(StyleDistillationTaskStatus.SAVED, restored.manager.state.value.task!!.status)
        assertFalse(restored.manager.state.value.recoveryFailed)
        assertTrue(File(directory, "sources-${task.id}.json").exists())
        rejectCleanup = false
        val retried = Fixture(this, directory, storeOverride = store)
        retried.manager.awaitReady()
        assertEquals(StyleDistillationTaskStatus.SAVED, retried.manager.state.value.task!!.status)
        assertFalse(File(directory, "sources-${task.id}.json").exists())
    }

    @Test
    fun `restart pause write failure retains the loaded checkpoint`() = runTest {
        val directory = temporary.newFolder()
        val first = Fixture(this, directory)
        first.start()
        val task = first.manager.state.value.task!!
        val delegate = FileStyleDistillationTaskStore(directory)
        val store = object : StyleDistillationTaskStore by delegate {
            override fun writeTask(task: StyleDistillationTask) = error("磁盘已满")
        }
        val restored = Fixture(this, directory, storeOverride = store)
        restored.manager.awaitReady()
        assertEquals(task.id, restored.manager.state.value.task!!.id)
        assertEquals(StyleDistillationTaskStatus.PAUSED, restored.manager.state.value.task!!.status)
        assertEquals(input, restored.manager.state.value.samples)
        assertFalse(restored.manager.state.value.recoveryFailed)
        assertNotNull(restored.manager.state.value.error)
        restored.manager.run(task.id, task.generation)
        assertTrue(restored.calls.isEmpty())
    }

    @Test
    fun `failed recovery cannot overwrite the task and can be retried`() = runTest {
        val directory = temporary.newFolder()
        val first = Fixture(this, directory)
        first.start()
        val task = first.manager.state.value.task!!
        val delegate = FileStyleDistillationTaskStore(directory)
        var rejectRead = true
        val store = object : StyleDistillationTaskStore by delegate {
            override fun read(): Pair<StyleDistillationTask, List<StyleSampleInput>>? {
                if (rejectRead) error("暂不可读")
                return delegate.read()
            }
        }
        val restored = Fixture(this, directory, storeOverride = store)
        restored.manager.awaitReady()
        assertTrue(restored.manager.state.value.recoveryFailed)
        restored.manager.start(7L, input).join()
        assertEquals(task.id, delegate.read()!!.first.id)
        assertTrue(restored.scheduled.isEmpty())
        rejectRead = false
        restored.manager.retryRecovery().join()
        assertFalse(restored.manager.state.value.recoveryFailed)
        assertEquals(task.id, restored.manager.state.value.task!!.id)
        assertEquals(StyleDistillationTaskStatus.PAUSED, restored.manager.state.value.task!!.status)
    }

    @Test
    fun `unreadable checkpoint requires explicit discard before replacement`() = runTest {
        val directory = temporary.newFolder()
        val first = Fixture(this, directory)
        first.start()
        val task = first.manager.state.value.task!!
        File(directory, "task.json").writeText("corrupt checkpoint")
        val restored = Fixture(this, directory)
        restored.manager.awaitReady()
        assertTrue(restored.manager.state.value.recoveryFailed)
        assertTrue(File(directory, "sources-${task.id}.json").exists())
        restored.manager.discardUnreadable().join()
        assertFalse(restored.manager.state.value.recoveryFailed)
        assertNull(restored.manager.state.value.task)
        assertFalse(File(directory, "sources-${task.id}.json").exists())
        restored.manager.start(7L, input).join()
        assertEquals(StyleDistillationTaskStatus.QUEUED, restored.manager.state.value.task!!.status)
    }

    @Test
    fun `discard fences late responses even when checkpoint deletion fails`() = runTest {
        val delegate = FileStyleDistillationTaskStore(temporary.newFolder())
        var rejectClear = true
        val store = object : StyleDistillationTaskStore by delegate {
            override fun clear(taskId: String) {
                if (rejectClear) error("无法删除检查点")
                delegate.clear(taskId)
            }
        }
        val fixture = Fixture(this, storeOverride = store)
        val gate = CompletableDeferred<Unit>()
        fixture.batch = { _, _, _, _ ->
            withContext(NonCancellable) { gate.await() }
            StyleDistillationOutcome.Success(analysis)
        }
        fixture.start()
        val task = fixture.manager.state.value.task!!
        val running = launch { fixture.manager.run(task.id, task.generation) }
        runCurrent()
        fixture.manager.discard(task.id).join()
        assertEquals(StyleDistillationTaskStatus.PAUSED, fixture.manager.state.value.task!!.status)
        assertTrue(fixture.cancelled.contains(task.id to task.generation))
        gate.complete(Unit)
        running.join()
        assertEquals(0, fixture.manager.state.value.task!!.completedBatches)
        assertEquals(listOf(1), fixture.calls)
        rejectClear = false
        fixture.manager.discard(task.id).join()
        assertNull(fixture.manager.state.value.task)
    }

    @Test
    fun `discard source cleanup failure leaves no active task and startup removes the orphan`() = runTest {
        val directory = temporary.newFolder()
        val delegate = FileStyleDistillationTaskStore(directory)
        val store = object : StyleDistillationTaskStore by delegate {
            override fun removeSources(taskId: String) = error("无法删除样本")
        }
        val fixture = Fixture(this, directory, storeOverride = store)
        fixture.start()
        val task = fixture.manager.state.value.task!!
        fixture.manager.discard(task.id).join()
        assertNull(fixture.manager.state.value.task)
        assertNull(delegate.read())
        assertNotNull(fixture.manager.state.value.error)
        assertTrue(File(directory, "sources-${task.id}.json").exists())
        val interruptedSource = File(directory, "sources-interrupted-write.json.tmp")
        interruptedSource.writeText("上次进程中断时尚未提交的临时原文")
        val restored = Fixture(this, directory)
        restored.manager.awaitReady()
        assertNull(restored.manager.state.value.task)
        assertFalse(File(directory, "sources-${task.id}.json").exists())
        assertFalse(interruptedSource.exists())
    }

    @Test
    fun `non cooperative old generation cannot block the resumed generation`() = runTest {
        val fixture = Fixture(this)
        val gate = CompletableDeferred<Unit>()
        fixture.batch = { _, _, _, _ ->
            withContext(NonCancellable) { gate.await() }
            StyleDistillationOutcome.Success(analysis.copy(overview = "旧代响应不能覆盖已经恢复的新一代分析结果"))
        }
        fixture.start()
        val task = fixture.manager.state.value.task!!
        val oldRun = launch { fixture.manager.run(task.id, task.generation) }
        runCurrent()
        try {
            fixture.manager.pause(task.id).join()
            fixture.batch = { _, _, _, _ -> StyleDistillationOutcome.Success(analysis) }
            fixture.manager.resume(task.id).join()
            val resumed = fixture.manager.state.value.task!!
            val newRun = launch { fixture.manager.run(task.id, resumed.generation) }
            runCurrent()
            assertTrue(newRun.isCompleted)
            assertFalse(oldRun.isCompleted)
            assertEquals(StyleDistillationTaskStatus.READY_TO_SAVE, fixture.manager.state.value.task!!.status)
        } finally {
            gate.complete(Unit)
            oldRun.join()
        }
        assertEquals(analysis, fixture.manager.state.value.task!!.finalAnalysis)
        assertEquals(1, fixture.finalCalls)
    }

    private inner class Fixture(
        scope: TestScope,
        directory: File = temporary.newFolder(),
        existingProfile: StyleProfile? = null,
        storeOverride: StyleDistillationTaskStore? = null,
        batchChars: Int = 100,
        selectedModel: AiModel = model
    ) {
        val calls = mutableListOf<Int>()
        var finalCalls = 0
        val scheduled = mutableListOf<Pair<String, Long>>()
        val cancelled = mutableListOf<Pair<String, Long>>()
        var cancelWork: suspend (String, Long) -> Unit = { _, _ -> }
        var saveCalls = 0
        var saved: StyleProfile? = null
        var batch: suspend (Long, StyleDistillationBatch, Int, StyleAnalysis?) -> StyleDistillationOutcome =
            { _, _, _, _ -> StyleDistillationOutcome.Success(analysis) }
        var finalize: suspend (Long, StyleAnalysis, Int) -> StyleDistillationOutcome =
            { _, _, _ -> StyleDistillationOutcome.Success(analysis) }
        var saver: suspend (String, StyleAnalysisDraft) -> StyleSaveResult = { name, draft ->
            val profile = StyleProfile(id = 77L, name = name, sourceMeta = draft.sourceMeta,
                analysisJson = draft.analysisJson, analysisVersion = draft.analysis.schemaVersion, modelName = draft.modelName)
            saved = profile
            StyleSaveResult.Success(profile)
        }
        val repository = StyleDistillationTaskRepository(
            storeOverride ?: FileStyleDistillationTaskStore(directory), StandardTestDispatcher(scope.testScheduler)
        )
        val manager = StyleDistillationTaskManager(
            repository = repository, scope = scope,
            scheduler = object : StyleDistillationScheduler {
                override suspend fun enqueue(taskId: String, generation: Long) { scheduled += taskId to generation }
                override suspend fun cancel(taskId: String, generation: Long) {
                    cancelled += taskId to generation
                    cancelWork(taskId, generation)
                }
            },
            loadModel = { selectedModel },
            distill = { id, value, total, previous -> calls += value.index; batch(id, value, total, previous) },
            finalize = { id, previous, total -> finalCalls++; finalize(id, previous, total) },
            saveProfile = { name, draft -> saveCalls++; saver(name, draft) },
            findProfile = { name -> (existingProfile ?: saved)?.takeIf { it.name == name } }, batchChars = batchChars
        )
        suspend fun start() { manager.awaitReady(); manager.start(7, input).join() }
    }
}
