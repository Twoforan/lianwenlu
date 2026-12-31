package com.lianwenqi.app.background.style

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Data
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import com.lianwenqi.app.AcceptedTermsRule
import com.lianwenqi.app.ai.ModelEndpoint
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.Provider
import com.lianwenqi.app.data.entity.StyleSourceType
import com.lianwenqi.app.data.style.FileStyleDistillationTaskStore
import com.lianwenqi.app.data.style.StyleAnalysis
import com.lianwenqi.app.data.style.StyleConfidenceInterval
import com.lianwenqi.app.data.style.StyleDistillationBatch
import com.lianwenqi.app.data.style.StyleDistillationOutcome
import com.lianwenqi.app.data.style.StyleDistillationPlanner
import com.lianwenqi.app.data.style.StyleDistillationSkippedBatch
import com.lianwenqi.app.data.style.StyleDistillationTask
import com.lianwenqi.app.data.style.StyleDistillationTaskManager
import com.lianwenqi.app.data.style.StyleDistillationTaskRepository
import com.lianwenqi.app.data.style.StyleDistillationTaskStatus
import com.lianwenqi.app.data.style.StyleGuidelineConfidence
import com.lianwenqi.app.data.style.StyleSampleFormat
import com.lianwenqi.app.data.style.StyleSampleInput
import com.lianwenqi.app.data.style.StyleEvidence
import com.lianwenqi.app.data.style.StyleSampleCoverage
import com.lianwenqi.app.data.style.StyleEvidenceQuality
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Worker-only regression with deterministic model fixtures; no real network or global WM setup. */
@RunWith(AndroidJUnit4::class)
class StyleDistillationWorkerTest {
    @get:Rule val terms = AcceptedTermsRule()
    private lateinit var context: Context
    private lateinit var directory: File
    private lateinit var scope: CoroutineScope
    private lateinit var manager: StyleDistillationTaskManager
    private lateinit var repository: StyleDistillationTaskRepository
    private var modelCalls = 0
    private var finalCalls = 0
    private val notificationGenerations = mutableSetOf<Long>()

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        directory = File(context.cacheDir, "style-worker-test-${System.nanoTime()}").apply { mkdirs() }
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        repository = StyleDistillationTaskRepository(FileStyleDistillationTaskStore(directory))
        manager = StyleDistillationTaskManager(
            repository = repository,
            scheduler = NoopScheduler,
            scope = scope,
            loadModel = { fixtureModel },
            distill = { _, _, _, _ ->
                modelCalls++
                StyleDistillationOutcome.Success(fixtureAnalysis())
            },
            finalize = { _, _, _ ->
                finalCalls++
                StyleDistillationOutcome.Success(fixtureAnalysis("最终整理后的文风档案"))
            },
            saveProfile = { _, _ -> error("worker test never saves a profile") },
            findProfile = { null },
            batchChars = BATCH_CHARS
        )
        manager.awaitReady()
    }

    @After
    fun tearDown() = runBlocking {
        scope.cancel()
        scope.coroutineContext[Job]?.cancelAndJoin()
        notificationGenerations.forEach { generation ->
            StyleDistillationNotifications.cancel(context, "worker-fixture", generation)
            StyleDistillationNotifications.cancel(context, "worker-fixture", generation + 1L)
        }
        directory.deleteRecursively()
        Unit
    }

    @Test
    fun workerRunsAllBatchesAndFinalizationToReadyToSave() = runBlocking {
        val samples = listOf(sample("甲".repeat(135)))
        val plan = StyleDistillationPlanner.plan(samples, BATCH_CHARS)
        val task = task(plan, generation = 1L)
        repository.create(task, samples)

        val worker = buildWorker(task.id, task.generation)
        val result = withTimeout(10_000) { worker.doWork() }

        assertTrue(result is ListenableWorker.Result.Success)
        val saved = manager.state.value.task
        assertEquals(StyleDistillationTaskStatus.READY_TO_SAVE, saved?.status)
        assertEquals(plan.totalBatches, saved?.completedBatches)
        assertEquals(plan.totalChars, saved?.completedChars)
        assertEquals(plan.totalBatches, modelCalls)
        assertEquals(1, finalCalls)
    }

    @Test
    fun staleGenerationWorkerReturnsWithoutCallingModelOrChangingTask() = runBlocking {
        val samples = listOf(sample("乙".repeat(120)))
        val plan = StyleDistillationPlanner.plan(samples, BATCH_CHARS)
        val task = task(plan, generation = 4L)
        repository.create(task, samples)

        val worker = buildWorker(task.id, generation = 3L)
        val result = worker.doWork()

        assertTrue(result is ListenableWorker.Result.Success)
        assertEquals(0, modelCalls)
        assertEquals(0, finalCalls)
        assertEquals(StyleDistillationTaskStatus.QUEUED, manager.state.value.task?.status)
        assertEquals(4L, manager.state.value.task?.generation)
    }

    @Test
    fun progressNotificationSeparatesProcessedAndSuccessfulBatchesWithoutShowingFailureText() {
        val plan = StyleDistillationPlanner.plan(listOf(sample("甲".repeat(135))), BATCH_CHARS)
        val task = task(plan, generation = 5L).copy(
            status = StyleDistillationTaskStatus.RUNNING,
            completedBatches = 2, completedChars = 50,
            skippedBatches = listOf(StyleDistillationSkippedBatch(2, 50, "private-provider-error"))
        )
        val notification = StyleDistillationNotifications.foregroundInfo(context, task).notification
        assertEquals(74, notification.extras.getInt("android.progress"))
        assertTrue(notification.extras.getCharSequence("android.text").toString().contains("已处理 2/3 批"))
        val detail = notification.extras.getCharSequence("android.bigText").toString()
        assertTrue(detail.contains("成功 1 批 · 跳过 1 批 · 剩余 1 批"))
        assertEquals(2, detail.lines().size)
        assertTrue(!detail.contains("private-provider-error"))
    }

    private fun buildWorker(taskId: String, generation: Long): StyleDistillationWorker =
        TestListenableWorkerBuilder<StyleDistillationWorker>(context)
            .setInputData(
                Data.Builder()
                    .putString(StyleDistillationWorker.KEY_TASK_ID, taskId)
                    .putLong(StyleDistillationWorker.KEY_GENERATION, generation)
                    .build()
            )
            .setWorkerFactory(object : WorkerFactory() {
                override fun createWorker(
                    appContext: Context,
                    workerClassName: String,
                    workerParameters: WorkerParameters
                ): ListenableWorker? =
                    if (workerClassName == StyleDistillationWorker::class.java.name) {
                        StyleDistillationWorker(appContext, workerParameters, manager)
                    } else null
            })
            .build()
            .also { notificationGenerations += generation }

    private fun task(plan: com.lianwenqi.app.data.style.StyleDistillationPlan, generation: Long) =
        StyleDistillationTask(
            id = "worker-fixture",
            generation = generation,
            modelId = fixtureModel.id,
            modelName = fixtureModel.displayName,
            modelIdentifier = fixtureModel.name,
            profileName = "后台测试文风",
            batchChars = BATCH_CHARS,
            totalBatches = plan.totalBatches,
            totalChars = plan.totalChars
        )

    private fun sample(text: String) = StyleSampleInput(
        fileName = "后台样本.txt", format = StyleSampleFormat.TXT, order = 1,
        charCount = text.length, text = text
    )

    private fun fixtureAnalysis(overview: String = "整体偏冷峻克制，测试结果通过后台多批蒸馏得到") = StyleAnalysis(
        overview = overview,
        narration = listOf("第三人称限制视角，叙述距离贴近人物行动"),
        sentenceRhythm = listOf("关键动作处使用连续短句形成停顿"),
        diction = listOf("动词密度高于形容词，优先使用具体动作"),
        description = listOf("环境描写集中在声音与光线的局部变化"),
        paragraphStructure = listOf("每段围绕一个动作或信息点推进"),
        dialogue = listOf("对话样本较少，暂不足以判断固定口吻"),
        emotion = listOf("通过动作和停顿间接呈现情绪"),
        transition = listOf("场景转换依靠时间标记和动作衔接"),
        writingGuidelines = listOf("先写人物动作，再呈现情绪", "切换场景时用具体声音作为落点"),
        avoidances = listOf("避免连续使用抽象情绪形容词收束段落"),
        evidenceAndConfidence = listOf(
            StyleEvidence("narration", feature = "贴近人物行动", confidenceInterval = StyleConfidenceInterval(70, 90), evidenceQuality = StyleEvidenceQuality.MODERATE, sampleCoverage = StyleSampleCoverage.PARTIAL, evidence = "多个片段先写行动再补充感受"),
            StyleEvidence("diction", feature = "具体动作动词较多", confidenceInterval = StyleConfidenceInterval(65, 88), evidenceQuality = StyleEvidenceQuality.MODERATE, sampleCoverage = StyleSampleCoverage.PARTIAL, evidence = "动作动词在样本中反复出现"),
            StyleEvidence("sentenceRhythm", feature = "短句形成动作停顿", confidenceInterval = StyleConfidenceInterval(75, 95), evidenceQuality = StyleEvidenceQuality.STRONG, sampleCoverage = StyleSampleCoverage.BROAD, evidence = "多个关键动作段落均出现短句停顿")
        ),
        guidelineConfidence = listOf(
            StyleGuidelineConfidence("先写人物动作，再呈现情绪", StyleConfidenceInterval(65, 88), StyleEvidenceQuality.MODERATE, StyleSampleCoverage.PARTIAL, "行动先于情绪说明", limitations = "仅为测试夹具"),
            StyleGuidelineConfidence("切换场景时用具体声音作为落点", StyleConfidenceInterval(60, 84), StyleEvidenceQuality.MODERATE, StyleSampleCoverage.PARTIAL, "场景转换处出现声音落点", limitations = "仅为测试夹具")
        )
    )

    private object NoopScheduler : com.lianwenqi.app.data.style.StyleDistillationScheduler {
        override suspend fun enqueue(taskId: String, generation: Long) = Unit
        override suspend fun cancel(taskId: String, generation: Long) = Unit
    }

    private companion object {
        const val BATCH_CHARS = 50
        val fixtureModel = AiModel(
            id = 7L, providerId = 1L, name = "worker-fixture", alias = "后台测试模型"
        )
    }
}
