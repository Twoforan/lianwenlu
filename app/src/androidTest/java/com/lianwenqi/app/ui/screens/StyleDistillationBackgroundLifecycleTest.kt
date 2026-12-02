package com.lianwenqi.app.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.appContainer
import com.lianwenqi.app.data.AppDatabase
import com.lianwenqi.app.data.StyleRepository
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.style.*
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Real ViewModel destruction/recreation with an application-owned task and isolated persistent files/Room. */
@RunWith(AndroidJUnit4::class)
class StyleDistillationBackgroundLifecycleTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val scopes = mutableListOf<CoroutineScope>()
    private val stores = mutableListOf<ViewModelStore>()
    private val folders = mutableListOf<File>()
    private val databases = mutableListOf<AppDatabase>()
    private val gates = mutableListOf<CompletableDeferred<Unit>>()
    private val analysis = fixtureAnalysis()

    @After
    fun cleanup() {
        instrumentation.runOnMainSync { stores.forEach { it.clear() } }
        scopes.forEach { it.cancel() }
        gates.forEach { it.complete(Unit) }
        runBlocking { scopes.forEach { it.coroutineContext[Job]?.cancelAndJoin() } }
        databases.forEach { it.close() }
        folders.forEach { it.deleteRecursively() }
    }

    @Test
    fun leavingPageDestroysViewModelButTaskCompletesAndNewPageLoadsDraft() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val fixture = Fixture(batchGate = gate)
        fixture.start()
        withTimeout(5_000) { fixture.blockedBatchEntered.await() }
        val (store, vm) = newViewModel(fixture.manager)
        withTimeout(5_000) { vm.analysisPhase.first { it is StyleAnalysisPhase.Distilling } }
        instrumentation.runOnMainSync { store.clear() }
        gate.complete(Unit)
        withTimeout(5_000) { fixture.manager.state.first { it.task?.status == StyleDistillationTaskStatus.READY_TO_SAVE } }
        val (_, reopened) = newViewModel(fixture.manager)
        withTimeout(5_000) { reopened.analysisPhase.first { it == StyleAnalysisPhase.ReadyToSave } }
        assertNotNull(reopened.analysisDraft.value)
        assertEquals(3, reopened.distillationProgress.value.completedBatches)
        assertEquals(listOf(1, 2, 3), fixture.calls.toList())
        assertEquals(1, fixture.finalCalls)
        assertEquals(StyleAnalysisMode.DISTILLATION, reopened.creationMode.value)
    }

    @Test
    fun pausedTaskCanBeReopenedAndResumedWithoutRepeatingSuccessfulBatches() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val fixture = Fixture(batchGate = gate)
        fixture.start()
        withTimeout(5_000) { fixture.blockedBatchEntered.await() }
        val (store, vm) = newViewModel(fixture.manager)
        withTimeout(5_000) { vm.analysisPhase.first { it is StyleAnalysisPhase.Distilling } }
        instrumentation.runOnMainSync { vm.cancelAnalysis() }
        withTimeout(5_000) { fixture.manager.state.first { it.task?.status == StyleDistillationTaskStatus.PAUSED } }
        instrumentation.runOnMainSync { store.clear() }
        val (_, reopened) = newViewModel(fixture.manager)
        withTimeout(5_000) { reopened.analysisPhase.first { it is StyleAnalysisPhase.DistillationPaused } }
        instrumentation.runOnMainSync { reopened.startDistillation() }
        gate.complete(Unit)
        withTimeout(5_000) { fixture.manager.state.first { it.task?.status == StyleDistillationTaskStatus.READY_TO_SAVE } }
        assertEquals(listOf(1, 2, 2, 3), fixture.calls.toList())
        assertEquals(1, fixture.finalCalls)
        assertEquals(250, fixture.manager.state.value.task!!.completedChars)
    }

    @Test
    fun completedDraftLoadsAfterManagerRecreationAndSaveSurvivesPageDestruction() = runBlocking {
        val first = Fixture()
        first.start()
        withTimeout(5_000) { first.manager.state.first { it.task?.status == StyleDistillationTaskStatus.READY_TO_SAVE } }
        val taskId = first.manager.state.value.task!!.id
        first.manager.rename(taskId, "重开后保存的档案").join()
        val saveGate = CompletableDeferred<Unit>()
        val restored = Fixture(directory = first.directory, saveGate = saveGate)
        restored.manager.awaitReady()
        val (store, vm) = newViewModel(restored.manager)
        withTimeout(5_000) { vm.analysisPhase.first { it == StyleAnalysisPhase.ReadyToSave } }
        assertEquals("重开后保存的档案", vm.profileName.value)
        instrumentation.runOnMainSync { vm.saveProfile() }
        withTimeout(5_000) { restored.manager.state.first { it.task?.status == StyleDistillationTaskStatus.SAVING } }
        instrumentation.runOnMainSync { store.clear() }
        saveGate.complete(Unit)
        withTimeout(5_000) { restored.manager.state.first { it.task?.status == StyleDistillationTaskStatus.SAVED } }
        assertEquals(1, restored.profiles.allProfiles().size)
        assertEquals("重开后保存的档案", restored.profiles.allProfiles().single().name)
        assertTrue(restored.calls.isEmpty())
        assertTrue(restored.manager.state.value.samples.isEmpty())
        assertTrue(!File(first.directory, "sources-$taskId.json").exists())
    }

    @Test
    fun finalizationContinuesAfterPageDestructionAndEditedNameRestoresOnReopen() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val fixture = Fixture(finalGate = gate)
        fixture.start()
        withTimeout(5_000) { fixture.finalizationEntered.await() }
        val (store, vm) = newViewModel(fixture.manager)
        withTimeout(5_000) { vm.analysisPhase.first { it == StyleAnalysisPhase.FinalizingDistillation } }
        withTimeout(5_000) { vm.distillationProgress.first { it.completedBatches == 3 } }
        assertNotNull(vm.distillationPreview.value)
        instrumentation.runOnMainSync { store.clear() }
        gate.complete(Unit)
        withTimeout(5_000) { fixture.manager.state.first { it.task?.status == StyleDistillationTaskStatus.READY_TO_SAVE } }
        val (secondStore, reopened) = newViewModel(fixture.manager)
        withTimeout(5_000) { reopened.analysisDraft.first { it != null } }
        instrumentation.runOnMainSync { reopened.updateProfileName("页面重开后保留的名称") }
        withTimeout(5_000) { fixture.manager.state.first { it.task?.profileName == "页面重开后保留的名称" } }
        instrumentation.runOnMainSync { secondStore.clear() }
        val (_, third) = newViewModel(fixture.manager)
        withTimeout(5_000) { third.profileName.first { it == "页面重开后保留的名称" } }
        assertEquals(7L, third.selectedModelId.value)
        assertEquals(250, third.samples.value.single().charCount)
        assertEquals(listOf(1, 2, 3), fixture.calls.toList())
        assertEquals(1, fixture.finalCalls)
    }

    private fun newViewModel(manager: StyleDistillationTaskManager): Pair<ViewModelStore, StyleImportViewModel> {
        val store = ViewModelStore().also { stores += it }
        lateinit var vm: StyleImportViewModel
        instrumentation.runOnMainSync {
            vm = ViewModelProvider(store, object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    StyleImportViewModel(context.appContainer, manager) as T
            })[StyleImportViewModel::class.java]
        }
        return store to vm
    }

    private inner class Fixture(
        val directory: File = File(context.cacheDir, "style-background-test-${UUID.randomUUID()}").also {
            check(it.mkdirs()); folders += it
        },
        batchGate: CompletableDeferred<Unit>? = null,
        saveGate: CompletableDeferred<Unit>? = null,
        finalGate: CompletableDeferred<Unit>? = null
    ) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default).also { scopes += it }
        val calls = java.util.concurrent.CopyOnWriteArrayList<Int>()
        @Volatile var finalCalls = 0
        private val jobs = java.util.concurrent.ConcurrentHashMap<Pair<String, Long>, Job>()
        private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build().also { databases += it }
        val profiles = StyleRepository(db)
        val manager: StyleDistillationTaskManager
        val blockedBatchEntered = CompletableDeferred<Unit>()
        val finalizationEntered = CompletableDeferred<Unit>()
        init {
            batchGate?.let { gates += it }
            saveGate?.let { gates += it }
            finalGate?.let { gates += it }
            manager = StyleDistillationTaskManager(
                repository = StyleDistillationTaskRepository(FileStyleDistillationTaskStore(directory)),
                scheduler = object : StyleDistillationScheduler {
                    override suspend fun enqueue(taskId: String, generation: Long) {
                        jobs[taskId to generation] = scope.launch { manager.run(taskId, generation) }
                    }
                    override suspend fun cancel(taskId: String, generation: Long) { jobs[taskId to generation]?.cancel() }
                }, scope = scope,
                loadModel = { AiModel(id = 7, providerId = 1, name = "fixture", alias = "后台测试模型") },
                distill = { _, batch, _, _ ->
                    calls += batch.index
                    if (batch.index == 2 && batchGate != null) {
                        blockedBatchEntered.complete(Unit)
                        withContext(NonCancellable) { batchGate.await() }
                    }
                    StyleDistillationOutcome.Success(analysis)
                },
                finalize = { _, _, _ ->
                    finalCalls++
                    finalizationEntered.complete(Unit)
                    finalGate?.await()
                    StyleDistillationOutcome.Success(analysis)
                },
                saveProfile = { name, draft -> saveGate?.await(); StyleProfileSaver(profiles).save(name, draft) },
                findProfile = profiles::findByName, batchChars = 100
            )
        }
        suspend fun start() {
            manager.awaitReady()
            manager.start(7, listOf(StyleSampleInput("样本.txt", StyleSampleFormat.TXT, 1, 250, "甲".repeat(250)))).join()
        }
    }

    private fun fixtureAnalysis(): StyleAnalysis {
        val rules = listOf("先写人物动作，再呈现情绪", "切换场景时用具体声音作为落点")
        return StyleAnalysis(
            overview = "后台测试夹具使用完整的文风协议以验证生命周期",
            narration = listOf("第三人称限制视角"), sentenceRhythm = listOf("关键动作使用短句"),
            diction = listOf("使用具体动词"), description = listOf("从声音描写环境"),
            paragraphStructure = listOf("每段围绕一个动作"), dialogue = listOf("证据不足：对话太少"),
            emotion = listOf("通过动作表现情绪"), transition = listOf("用时间标记衔接场景"),
            writingGuidelines = rules, avoidances = listOf("避免抽象情绪标签"),
            evidenceAndConfidence = listOf("narration" to "第三人称限制视角", "diction" to "使用具体动词", "sentenceRhythm" to "关键动作使用短句").map {
                StyleEvidence(dimension = it.first, feature = it.second, evidence = "夹具中明确的行为证据",
                    confidenceInterval = StyleConfidenceInterval(60, 85), evidenceQuality = "moderate", sampleCoverage = "partial")
            },
            guidelineConfidence = rules.map { StyleGuidelineConfidence(rule = it, evidence = "夹具中的动作证据",
                confidenceInterval = StyleConfidenceInterval(60, 85), evidenceQuality = "moderate", sampleCoverage = "partial") }
        ).also { assertEquals(null, StyleAnalysisCodec.validate(it)) }
    }
}
