package com.lianwenqi.app.agent.novel

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.agent.data.AgentEventRepository
import com.lianwenqi.app.agent.data.AgentExecutionNodeRepository
import com.lianwenqi.app.agent.data.AgentPlanSaveRequest
import com.lianwenqi.app.agent.data.AgentSessionRepository
import com.lianwenqi.app.agent.data.AgentTaskRepository
import com.lianwenqi.app.agent.data.AgentToolExecutionRepository
import com.lianwenqi.app.agent.data.AgentWriteOperationRepository
import com.lianwenqi.app.agent.data.entity.AgentTaskStatus
import com.lianwenqi.app.agent.data.entity.AgentWriteOperationStatus
import com.lianwenqi.app.agent.data.entity.AgentWriteOperationType
import com.lianwenqi.app.agent.data.entity.AgentWritePermissionPolicy
import com.lianwenqi.app.agent.execution.AgentExecutionEngine
import com.lianwenqi.app.agent.execution.AgentExecutionOptions
import com.lianwenqi.app.agent.execution.AgentExecutionResult
import com.lianwenqi.app.agent.model.AgentPlan
import com.lianwenqi.app.agent.planning.AgentModelClient
import com.lianwenqi.app.agent.planning.AgentPlanParser
import com.lianwenqi.app.agent.planning.AgentPlanValidator
import com.lianwenqi.app.agent.rules.AgentPreferenceRule
import com.lianwenqi.app.agent.tool.AgentToolExecutor
import com.lianwenqi.app.agent.tool.AgentToolRegistry
import com.lianwenqi.app.agent.tool.AgentToolValidator
import com.lianwenqi.app.agent.write.AgentWriteConfirmationGate
import com.lianwenqi.app.agent.write.AgentWriteExecutionService
import com.lianwenqi.app.agent.write.AgentWriteTools
import com.lianwenqi.app.agent.write.RoomAgentWriteBusinessWriter
import com.lianwenqi.app.agent.write.RoomAgentWriteTransactionRunner
import com.lianwenqi.app.ai.AiResult
import com.lianwenqi.app.ai.ChatTurn
import com.lianwenqi.app.ai.ModelEndpoint
import com.lianwenqi.app.data.AppDatabase
import com.lianwenqi.app.data.AttachmentStore
import com.lianwenqi.app.data.BookRepository
import com.lianwenqi.app.data.ChatAttachment
import com.lianwenqi.app.data.OUTLINE_HEAD_LABEL
import com.lianwenqi.app.data.OutlineRepository
import com.lianwenqi.app.data.decodeOutlineFields
import com.lianwenqi.app.data.encodeOutlineFields
import com.lianwenqi.app.data.entity.ApiType
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.OutlineCategory
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.app.data.entity.Provider
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Real attachment files, generated plans, Room writes, processor, and engine; only the model is fake. */
@RunWith(AndroidJUnit4::class)
class AgentNovelExtractionFlowTest {
    private lateinit var db: AppDatabase
    private lateinit var sessions: AgentSessionRepository
    private lateinit var tasks: AgentTaskRepository
    private lateinit var nodes: AgentExecutionNodeRepository
    private lateinit var tools: AgentToolExecutionRepository
    private lateinit var events: AgentEventRepository
    private lateinit var operations: AgentWriteOperationRepository
    private lateinit var books: BookRepository
    private lateinit var outlines: OutlineRepository
    private lateinit var writer: RoomAgentWriteBusinessWriter
    private lateinit var writeService: AgentWriteExecutionService
    private lateinit var attachments: AttachmentStore
    private lateinit var originalChapters: List<Chapter>
    private lateinit var originalOutlines: List<OutlineItem>
    private val ownedAttachments = mutableListOf<ChatAttachment>()
    private val modelCalls = mutableListOf<List<ChatTurn>>()
    private var responseTargets = setOf(AgentNovelTarget.CHARACTERS, AgentNovelTarget.WORLD)
    private var beforeModelResponse: suspend (Int) -> Unit = {}
    private var modelResponseOverride: String? = null
    private var dynamicModelResponse: (suspend (List<ChatTurn>, Int) -> String)? = null
    private var globalRules: suspend () -> List<AgentPreferenceRule> = { emptyList() }
    private val registeredCategories = mutableListOf<Pair<Long, String>>()
    private var bookId = 0L
    private var characterId = 0L
    private var worldId = 0L
    private var policy = AgentWritePermissionPolicy.AUTO_ALLOW_NORMAL

    private val endpoint = ModelEndpoint(
        provider = Provider(
            id = 1L,
            name = "拆书测试供应商",
            baseUrl = "https://example.invalid",
            apiType = ApiType.CHAT_COMPLETIONS,
            apiKey = "fixture-only"
        ),
        modelName = "fake-novel-model",
        maxTokens = 4096
    )

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries().build()
        sessions = AgentSessionRepository(db)
        tasks = AgentTaskRepository(db)
        nodes = AgentExecutionNodeRepository(db)
        tools = AgentToolExecutionRepository(db)
        events = AgentEventRepository(db)
        operations = AgentWriteOperationRepository(db)
        books = BookRepository(db)
        outlines = OutlineRepository(db)
        attachments = AttachmentStore(context)
        writer = RoomAgentWriteBusinessWriter(db, books, outlines)
        writeService = AgentWriteExecutionService(
            operations = operations,
            writer = writer,
            policyProvider = { policy },
            transactionRunner = RoomAgentWriteTransactionRunner(db),
            outlineCategories = { id ->
                listOf(OutlineCategory.CHARACTER.name, OutlineCategory.WORLD.name, OutlineCategory.STORY.name) +
                    registeredCategories.filter { it.first == id }.map { it.second }
            },
            outlineItemCount = { id, category -> outlines.getOutline(id).count { it.category == category } },
            addOutlineCategory = { id, category -> registeredCategories += id to category },
            validateNovelRules = AgentNovelRuleApprovalGuard(tasks, nodes, AgentPlanParser(),
                preferenceRules = { globalRules() }, attachments = attachments)::allows
        )
        bookId = createBook("拆书回归测试书")
        val chapterId = books.createChapter(bookId, null)
        books.updateChapterContent(chapterId, "用户已有正文，不能被拆书覆盖。")
        books.updateChapterSynopsis(chapterId, "用户已有梗概，必须保留。")
        characterId = outlines.insertOutline(
            OutlineItem(
                bookId = bookId,
                category = OutlineCategory.CHARACTER.name,
                title = "沈砚",
                content = encodeOutlineFields(listOf(
                    OUTLINE_HEAD_LABEL to "沈砚", "背景" to "用户已有的人物背景", "经历" to "人物既有经历"
                )),
                sortOrder = 0,
                pinned = true,
                updatable = true
            )
        )
        worldId = outlines.insertOutline(
            OutlineItem(
                bookId = bookId,
                category = OutlineCategory.WORLD.name,
                title = "长安城",
                content = encodeOutlineFields(listOf(
                    OUTLINE_HEAD_LABEL to "长安城", "起源" to "用户已有的世界起源", "规则" to "世界既有规则"
                )),
                sortOrder = 1,
                pinned = true
            )
        )
        outlines.insertOutline(
            OutlineItem(bookId = bookId, category = OutlineCategory.STORY.name,
                title = "用户剧情", content = "未选择的剧情资料不能改动。", sortOrder = 2)
        )
        originalChapters = db.chapterDao().getByBook(bookId)
        originalOutlines = outlines.getOutline(bookId)
    }

    @After
    fun tearDown() {
        if (::attachments.isInitialized) attachments.deleteFiles(ownedAttachments)
        if (::db.isInitialized) db.close()
    }

    @Test
    fun overOneHundredThousandCharactersReachTheModelOncePerBoundedBatchAndMergeBothCategories() = runBlocking {
        val source = markedSource(108_037)
        val fixture = confirmedTask(source, setOf(AgentNovelTarget.CHARACTERS, AgentNovelTarget.WORLD))
        assertTrue(AgentNovelExtractionPlans.plainCharCount(source) > 100_000L)
        assertTrue("108,037字应拆分为至少三个不超过五万字的批次", fixture.plan.steps.size >= 3)
        assertEquals(source, attachments.fullTextContent(fixture.attachment.path))

        assertCompleted(fixture, execute(fixture))

        assertFullModelCoverage(fixture)
        assertBothCategoriesMerged(modelCalls.size)
        if (modelCalls.size > 1) {
            val secondPrompt = modelCalls[1].joinToString("\\n") { it.content }
            assertTrue("后续批次应读取前批写入的人物字段", secondPrompt.contains("人物线索_1") && secondPrompt.contains("第1批人物事实"))
            assertTrue("后续批次应读取前批写入的世界观字段", secondPrompt.contains("世界线索_1") && secondPrompt.contains("第1批世界事实"))
        }
        assertEquals(originalChapters, db.chapterDao().getByBook(bookId))
        assertEquals(originalOutlines.single { it.category == OutlineCategory.STORY.name },
            outlines.getOutline(bookId).single { it.category == OutlineCategory.STORY.name })
        assertTrue(operations.ofTask(fixture.taskId).all {
            it.executionStatus == AgentWriteOperationStatus.SUCCEEDED
        })
    }

    @Test
    fun laterBatchReplacesChangedFullFieldsWithoutDuplicatesAndPreservesUntouchedFields() = runBlocking {
        val longOldValue = "旧背景资料" + "甲".repeat(7_000) + "长字段末尾完整标记"
        val character = outlines.getOutline(bookId).single { it.id == characterId }
        outlines.updateOutline(character.copy(content = encodeOutlineFields(listOf(
            OUTLINE_HEAD_LABEL to "沈砚",
            "身份" to "客卿",
            "经历" to "旧经历：沈砚暂居旧城。",
            "作者备注" to "这条未返回字段必须保留。",
            "长背景" to longOldValue
        ))))
        modelResponseOverride = buildJsonObject {
            put("items", buildJsonArray {
                add(buildJsonObject {
                    put("category", "CHARACTER")
                    put("title", "沈砚")
                    put("fields", buildJsonArray {
                        add(buildJsonObject { put("name", "身份"); put("value", "城主") })
                        add(buildJsonObject {
                            put("name", "经历")
                            put("value", "旧经历：沈砚暂居旧城；新剧情已证实他迁居新城。")
                        })
                    })
                })
            })
        }.toString()
        val fixture = confirmedTask(markedSource(50_001), setOf(AgentNovelTarget.CHARACTERS))

        assertCompleted(fixture, execute(fixture))

        assertEquals("50,001字应由完整的五万字首批和末批分别请求", 2, modelCalls.size)
        assertTrue("较长旧字段必须完整进入模型上下文", modelCalls.first().joinToString("\\n") {
            it.content
        }.contains("长字段末尾完整标记"))
        val fields = decodeOutlineFields(outlines.getOutline(bookId).single { it.id == characterId }.content).toMap()
        assertEquals("城主", fields["身份"])
        assertEquals("旧经历：沈砚暂居旧城；新剧情已证实他迁居新城。", fields["经历"])
        assertEquals("这条未返回字段必须保留。", fields["作者备注"])
        assertEquals(longOldValue, fields["长背景"])
        assertEquals("同一更新值在后续批次再次出现时不得产生无变化写入", 1,
            operations.ofTask(fixture.taskId).count { it.operationType == AgentWriteOperationType.UPDATE_OUTLINE_NODE })
        assertTrue("第二批应以已更新的身份/经历为完整基准", modelCalls[1].joinToString("\\n") {
            it.content
        }.contains("城主") && modelCalls[1].joinToString("\\n") { it.content }.contains("迁居新城"))
    }

    @Test
    fun contentOnlyImportsEveryOriginalCharacterIntoNewChaptersWithoutAnyModelRequest() = runBlocking {
        val source = buildString {
            append("  前言保留缩进。\r\n\t原文中的表情😀和空行。\r\n\r\n")
            for (chapter in 1..3) {
                append("第${chapter}章 雨夜\n")
                append("  沈砚走过长安城，风吹过屋檐。😀\r\n".repeat(700))
                append("\t章末空白也保留。  \r\n\n")
            }
            append("\n  全文结尾。\t\n")
        }
        val fixture = confirmedTask(source, setOf(AgentNovelTarget.CONTENT))
        for (chapter in 1..3) {
            assertTrue("原文章节标题必须用于导入分章", fixture.plan.steps.any { step ->
                contentSegments(step.novelBatch!!).any { it.title.startsWith("第${chapter}章 雨夜") }
            })
        }
        val result = execute(fixture)
        approveUntilCompleted(fixture, result)

        assertTrue("正文导入不应请求模型", modelCalls.isEmpty())
        assertImportedContentIsExact(fixture)
        assertEquals(originalOutlines, outlines.getOutline(bookId))
        assertEquals(fixture.plan.steps.sumOf { contentSegments(it.novelBatch!!).size }, operations.ofTask(fixture.taskId).count {
            it.operationType == AgentWriteOperationType.CREATE_CHAPTER
        })
    }

    @Test
    fun charactersOnlyChangesCharactersAndLeavesWorldStoryAndChaptersUntouched() = runBlocking {
        val fixture = confirmedTask(markedSource(12_031), setOf(AgentNovelTarget.CHARACTERS))
        assertCompleted(fixture, execute(fixture))

        assertFullModelCoverage(fixture)
        assertCharacterMerged(modelCalls.size)
        assertEquals(originalOutlines.filter { it.category != OutlineCategory.CHARACTER.name },
            outlines.getOutline(bookId).filter { it.category != OutlineCategory.CHARACTER.name })
        assertEquals(originalChapters, db.chapterDao().getByBook(bookId))
        assertTrue(operations.ofTask(fixture.taskId).all { it.targetId == characterId })
    }

    @Test
    fun worldOnlyChangesWorldAndLeavesCharactersStoryAndChaptersUntouched() = runBlocking {
        val fixture = confirmedTask(markedSource(12_031), setOf(AgentNovelTarget.WORLD))
        assertCompleted(fixture, execute(fixture))

        assertFullModelCoverage(fixture)
        assertWorldMerged(modelCalls.size)
        assertEquals(originalOutlines.filter { it.category != OutlineCategory.WORLD.name },
            outlines.getOutline(bookId).filter { it.category != OutlineCategory.WORLD.name })
        assertEquals(originalChapters, db.chapterDao().getByBook(bookId))
        assertTrue(operations.ofTask(fixture.taskId).all { it.targetId == worldId })
    }

    @Test
    fun modelCannotExpandACharactersOnlyTaskIntoAnUnselectedCategory() = runBlocking {
        val fixture = confirmedTask(markedSource(97), setOf(AgentNovelTarget.CHARACTERS))
        responseTargets = setOf(AgentNovelTarget.CHARACTERS, AgentNovelTarget.WORLD)

        val result = execute(fixture)

        assertTrue("未选择的模型分类必须拒绝：$result", result is AgentExecutionResult.Failed)
        assertEquals(1, modelCalls.size)
        assertTrue(operations.ofTask(fixture.taskId).isEmpty())
        assertBusinessDataUnchanged()
    }

    @Test
    fun askEveryTimeSurvivesMoreThanFiveConfirmationRoundsUsingPersistedCheckpointsWithoutRepeatingModels() = runBlocking {
        policy = AgentWritePermissionPolicy.ASK_EVERY_TIME
        val fixture = confirmedTask(markedSource(108_037), AgentNovelTarget.all)
        val first = execute(fixture)
        assertTrue(first is AgentExecutionResult.WaitingConfirmation)
        assertEquals(1, modelCalls.size)
        assertBusinessDataUnchanged()
        assertTrue("模型结果必须在等待写入前持久化", nodes.nodesOfTask(fixture.taskId).any {
            it.outputJson.isNotBlank() && it.outputJson != "{}"
        })

        // Every execute creates a new engine and processor; no in-memory cache can satisfy this test.
        val confirmationRounds = approveUntilCompleted(fixture, first)

        assertTrue("应跨越五轮以上写入确认", confirmationRounds > 5)
        assertFullModelCoverage(fixture)
        assertBothCategoriesMerged(modelCalls.size)
        assertImportedContentIsExact(fixture)
        assertFalse(operations.hasUnresolved(fixture.taskId))
        val savedOperations = operations.ofTask(fixture.taskId)
        assertEquals("恢复执行不得重复提议人物或世界观写入", fixture.plan.steps.size * 2, savedOperations.count {
            it.operationType == AgentWriteOperationType.UPDATE_OUTLINE_NODE
        })
        assertEquals(fixture.plan.steps.size, savedOperations.count {
            it.operationType == AgentWriteOperationType.CREATE_CHAPTER
        })
    }

    @Test
    fun rejectingWritesResumesFromTheCheckpointWithoutRepeatingModelsOrChangingBusinessData() = runBlocking {
        policy = AgentWritePermissionPolicy.ASK_EVERY_TIME
        val fixture = confirmedTask(markedSource(12_031), AgentNovelTarget.all)
        var result = execute(fixture)
        assertTrue(result is AgentExecutionResult.WaitingConfirmation)
        assertEquals(1, modelCalls.size)

        val unresolvedRetry = execute(fixture)
        assertTrue(unresolvedRetry is AgentExecutionResult.Blocked)
        assertEquals("未处理确认不得重复请求模型", 1, modelCalls.size)
        val rejectedIds = mutableSetOf<Long>()
        var rounds = 0
        while (result is AgentExecutionResult.WaitingConfirmation && rounds < fixture.plan.steps.size * 6 + 6) {
            val pending = operations.unresolvedOfTask(fixture.taskId)
            assertFalse(pending.isEmpty())
            for (operation in pending) {
                assertTrue("已拒绝操作不应再次提议", rejectedIds.add(operation.id))
                assertEquals(AgentWriteOperationStatus.REJECTED, writeService.reject(operation.id).executionStatus)
            }
            assertBusinessDataUnchanged()
            result = execute(fixture)
            rounds++
        }

        assertCompleted(fixture, result)
        assertFullModelCoverage(fixture)
        assertBusinessDataUnchanged()
        assertFalse(rejectedIds.isEmpty())
        assertTrue(operations.ofTask(fixture.taskId).all {
            it.executionStatus == AgentWriteOperationStatus.REJECTED
        })
    }

    @Test
    fun changedBookBindingBlocksExecutionBeforeRequestingModelsOrWritingEitherBook() = runBlocking {
        val fixture = confirmedTask(markedSource(97), AgentNovelTarget.all)
        val otherBookId = createBook("另一本书")
        val otherChaptersBefore = db.chapterDao().getByBook(otherBookId)
        sessions.bindBook(fixture.sessionId, otherBookId)

        val result = execute(fixture)

        assertTrue(result is AgentExecutionResult.Blocked)
        assertTrue((result as AgentExecutionResult.Blocked).message.contains("绑定书籍"))
        assertTrue(modelCalls.isEmpty())
        assertTrue(operations.ofTask(fixture.taskId).isEmpty())
        assertBusinessDataUnchanged()
        assertTrue(outlines.getOutline(otherBookId).isEmpty())
        assertEquals(otherChaptersBefore, db.chapterDao().getByBook(otherBookId))
    }

    @Test
    fun bindingChangedDuringTheModelRequestIsCheckedAgainBeforeAnyProposal() = runBlocking {
        val fixture = confirmedTask(markedSource(97), setOf(AgentNovelTarget.CHARACTERS, AgentNovelTarget.WORLD))
        val otherBookId = createBook("请求期间切换的书")
        val otherChaptersBefore = db.chapterDao().getByBook(otherBookId)
        beforeModelResponse = { sessions.bindBook(fixture.sessionId, otherBookId) }

        val result = execute(fixture)

        assertTrue("请求结束后必须再次检查绑定：$result", result is AgentExecutionResult.Failed)
        assertTrue((result as AgentExecutionResult.Failed).message.contains("绑定书籍"))
        assertEquals(1, modelCalls.size)
        assertTrue(operations.ofTask(fixture.taskId).isEmpty())
        assertBusinessDataUnchanged()
        assertTrue(outlines.getOutline(otherBookId).isEmpty())
        assertEquals(otherChaptersBefore, db.chapterDao().getByBook(otherBookId))
    }

    @Test
    fun manualEditDuringModelGenerationChangesTargetFingerprintAndRefusesOverwrite() = runBlocking {
        val fixture = confirmedTask(markedSource(97), setOf(AgentNovelTarget.CHARACTERS))
        var savedManualContent: String? = null
        beforeModelResponse = {
            val target = outlines.getOutline(bookId).single { it.id == characterId }
            val manuallyEditedFields = decodeOutlineFields(target.content).map { (name, value) ->
                if (name == "背景") name to "模型生成期间人工补充的新背景" else name to value
            }
            savedManualContent = encodeOutlineFields(manuallyEditedFields)
            outlines.updateOutline(target.copy(content = savedManualContent!!))
        }

        val result = execute(fixture)

        assertTrue("提取期间目标条目指纹变化必须拒绝覆盖：$result", result is AgentExecutionResult.Failed)
        assertTrue((result as AgentExecutionResult.Failed).message.contains("人工修改"))
        assertEquals(1, modelCalls.size)
        assertTrue("拒绝覆盖前不得创建任何写入提议", operations.ofTask(fixture.taskId).isEmpty())
        val current = outlines.getOutline(bookId)
        assertEquals(savedManualContent, current.single { it.id == characterId }.content)
        assertEquals(originalChapters, db.chapterDao().getByBook(bookId))
        assertEquals(originalOutlines.filterNot { it.id == characterId }, current.filterNot { it.id == characterId })
    }

    @Test
    fun missingAttachmentStopsBeforeModelCallsAndBusinessWrites() = runBlocking {
        val fixture = confirmedTask(markedSource(97), AgentNovelTarget.all)
        attachments.deleteFiles(listOf(fixture.attachment))

        val result = execute(fixture)

        assertTrue(result is AgentExecutionResult.Failed)
        assertTrue((result as AgentExecutionResult.Failed).message.contains("原文附件"))
        assertTrue(modelCalls.isEmpty())
        assertTrue(operations.ofTask(fixture.taskId).isEmpty())
        assertBusinessDataUnchanged()
    }

    @Test
    fun sourceNotAttachedToThisTaskIsBlockedEvenWhenItsFileExists() = runBlocking {
        val fixture = confirmedTask(markedSource(97), AgentNovelTarget.all, attachToTask = false)
        assertEquals(fixture.source, attachments.fullTextContent(fixture.attachment.path))

        val result = execute(fixture)

        assertTrue(result is AgentExecutionResult.Blocked)
        assertTrue((result as AgentExecutionResult.Blocked).message.contains("原文未附加"))
        assertTrue(modelCalls.isEmpty())
        assertTrue(operations.ofTask(fixture.taskId).isEmpty())
        assertBusinessDataUnchanged()
    }

    @Test
    fun changedAttachmentWithTheSameLengthFailsItsFingerprintBeforeAnyModelOrWrite() = runBlocking {
        val fixture = confirmedTask(markedSource(97), AgentNovelTarget.all)
        val changed = (if (fixture.source.first() == '\uE001') '\uE002' else '\uE001') + fixture.source.drop(1)
        assertEquals(fixture.source.length, changed.length)
        File(fixture.attachment.path).writeText(changed, Charsets.UTF_8)

        val result = execute(fixture)

        assertTrue(result is AgentExecutionResult.Failed)
        assertTrue((result as AgentExecutionResult.Failed).message.contains("原文附件已变化"))
        assertTrue(modelCalls.isEmpty())
        assertTrue(operations.ofTask(fixture.taskId).isEmpty())
        assertBusinessDataUnchanged()
    }

    @Test
    fun bindingChangedWhileWaitingForApprovalCannotWriteToEitherBook() = runBlocking {
        policy = AgentWritePermissionPolicy.ASK_EVERY_TIME
        val fixture = confirmedTask(markedSource(97), setOf(AgentNovelTarget.CONTENT))
        assertTrue(execute(fixture) is AgentExecutionResult.WaitingConfirmation)
        val pending = operations.unresolvedOfTask(fixture.taskId).single()
        val otherBookId = createBook("确认期间切换的书")
        val otherChaptersBefore = db.chapterDao().getByBook(otherBookId)
        sessions.bindBook(fixture.sessionId, otherBookId)

        val executed = writeService.approveAndExecute(pending.id)

        assertEquals(AgentWriteOperationStatus.CONFLICT, executed.executionStatus)
        assertTrue(executed.errorMessage.contains("绑定书籍"))
        assertBusinessDataUnchanged()
        assertEquals(otherChaptersBefore, db.chapterDao().getByBook(otherBookId))
        assertTrue(modelCalls.isEmpty())
    }

    @Test
    fun manualEditsAfterOneApprovedItemSurviveLaterConfirmationAndRejection() = runBlocking {
        policy = AgentWritePermissionPolicy.ASK_EVERY_TIME
        val fixture = confirmedTask(markedSource(97), setOf(AgentNovelTarget.CHARACTERS, AgentNovelTarget.WORLD))
        assertTrue(execute(fixture) is AgentExecutionResult.WaitingConfirmation)
        val first = operations.unresolvedOfTask(fixture.taskId).single()
        assertEquals(characterId, first.targetId)
        assertEquals(AgentWriteOperationStatus.SUCCEEDED, writeService.approveAndExecute(first.id).executionStatus)
        val current = outlines.getOutline(bookId).single { it.id == characterId }
        val manuallyEdited = current.copy(content = encodeOutlineFields(listOf(OUTLINE_HEAD_LABEL to "沈砚", "作者修订" to "保留这次修改")))
        outlines.updateOutline(manuallyEdited)
        val savedManualContent = outlines.getOutline(bookId).single { it.id == characterId }.content

        assertTrue(execute(fixture) is AgentExecutionResult.WaitingConfirmation)
        val second = operations.unresolvedOfTask(fixture.taskId).single()
        assertEquals(worldId, second.targetId)
        writeService.reject(second.id)
        assertCompleted(fixture, execute(fixture))

        assertEquals(1, modelCalls.size)
        assertEquals(savedManualContent, outlines.getOutline(bookId).single { it.id == characterId }.content)
        assertEquals(originalOutlines.single { it.id == worldId }, outlines.getOutline(bookId).single { it.id == worldId })
        assertEquals(2, operations.ofTask(fixture.taskId).size)
    }

    @Test
    fun ruleCompilationUsesOnlyEnabledGlobalRulesAndNeverNovelText() = runBlocking {
        val globalText = "全局规则独有标记：将地理和功法作为独立分类"
        val disabledText = "已关闭规则独有标记：不得进入编译请求"
        val source = "小说正文独有标记：临江城位于河畔，照夜诀使人夜间视物。"
        globalRules = {
            listOf(preferenceRule(globalText), preferenceRule(disabledText).copy(id = 2L, enabled = false))
        }
        val profile = customRuleProfile()
        useRuleModel(profile, customRuleExtraction())
        val fixture = confirmedTask(source, setOf(AgentNovelTarget.WORLD),
            rulesVersion = AgentNovelExtractionPlans.GLOBAL_RULES_VERSION)

        assertCompleted(fixture, execute(fixture))

        assertEquals("规则编译一次、提取一次", 2, modelCalls.size)
        val compilation = modelCalls.single { isRuleCompilation(it) }.joinToString("\n") { it.content }
        val globalStart = compilation.indexOf("【实时已启用全局规则】")
        val defaultStart = compilation.indexOf("【应用默认兜底】")
        assertTrue(globalStart >= 0 && defaultStart > globalStart)
        assertTrue(compilation.substring(globalStart, defaultStart).contains(globalText))
        assertFalse("已关闭的全局规则不能进入请求", compilation.contains(disabledText))
        assertFalse("小说正文不能进入规则编译请求", compilation.contains("小说正文独有标记"))
        assertFalse("小说文件名不能当作规则来源", compilation.contains("完整原文.txt"))
        assertFalse("已停用的规则来源不再出现", compilation.contains("【本次用户明确要求】") ||
            compilation.contains("【显式规则文件】"))
        assertTrue(modelCalls.single { !isRuleCompilation(it) }.any { it.content.contains(source) })
        assertEquals(profile, frozenRuleProfile(fixture))
    }

    @Test
    fun customRequirementsCompileWithoutGlobalRulesAndReachEveryPersistedBatch() = runBlocking {
        val requirements = "本次专属要求：仅用地理和功法分类，临江城必填位置，照夜诀必填效果。"
        useRuleModel(customRuleProfile(), customRuleExtraction())
        val fixture = confirmedTask(
            markedSource(60_001), setOf(AgentNovelTarget.WORLD),
            rulesVersion = AgentNovelExtractionPlans.GLOBAL_RULES_VERSION,
            customRequirements = "  $requirements  "
        )

        assertCompleted(fixture, execute(fixture))

        assertEquals(requirements, fixture.plan.novelExtraction!!.customRequirements)
        val compilation = modelCalls.single { isRuleCompilation(it) }.joinToString("\n") { it.content }
        assertTrue(compilation.contains(requirements))
        assertTrue(compilation.contains("本次用户明确要求 > 已启用全局规则 > 应用默认"))
        val batches = modelCalls.filterNot { isRuleCompilation(it) }
        assertEquals(fixture.plan.steps.size, batches.size)
        assertTrue(batches.size > 1)
        assertTrue("每批请求都必须带本次要求", batches.all { turns -> turns.any { it.content.contains(requirements) } })
        assertEquals(customRuleProfile(), frozenRuleProfile(fixture))
        assertEquals(setOf("地理", "功法"), outlines.getOutline(bookId)
            .filter { item -> originalOutlines.none { it.id == item.id } }.map { it.category }.toSet())
        assertEquals(originalChapters, db.chapterDao().getByBook(bookId))
    }

    @Test
    fun customRequirementsOverrideGlobalConflictsAndSurviveApprovalRecoveryWithoutRecompiling() = runBlocking {
        policy = AgentWritePermissionPolicy.ASK_EVERY_TIME
        val requirements = "本次只用地理和功法分类，不使用默认世界观分类。"
        val globalText = "全局只用默认世界观分类，不得新建地理和功法分类。"
        globalRules = { listOf(preferenceRule(globalText)) }
        useRuleModel(customRuleProfile(), customRuleExtraction())
        val fixture = confirmedTask(
            "临江城位于河畔。照夜诀能够夜间视物。", setOf(AgentNovelTarget.WORLD),
            rulesVersion = AgentNovelExtractionPlans.GLOBAL_RULES_VERSION,
            customRequirements = requirements
        )
        val first = execute(fixture)
        assertTrue(first is AgentExecutionResult.WaitingConfirmation)
        assertEquals(2, modelCalls.size)
        val compilation = modelCalls.single { isRuleCompilation(it) }.joinToString("\n") { it.content }
        assertTrue(compilation.contains(requirements))
        assertTrue(compilation.contains(globalText))
        assertTrue(compilation.contains("本次用户明确要求 > 已启用全局规则 > 应用默认"))
        val savedRules = frozenRules(fixture)
        assertBusinessDataUnchanged()

        approveUntilCompleted(fixture, first)

        assertEquals("审批恢复不可重复编译或提取", 2, modelCalls.size)
        assertEquals(savedRules, frozenRules(fixture))
        assertEquals(customRuleProfile(), frozenRuleProfile(fixture))
        val created = outlines.getOutline(bookId).filter { item -> originalOutlines.none { it.id == item.id } }
        assertEquals(setOf("地理", "功法"), created.map { it.category }.toSet())
        assertEquals(setOf("临江城", "照夜诀"), created.map { it.title }.toSet())
    }

    @Test
    fun compiledCustomCategoriesWhitelistAndRequiredFieldsReachRoomWithoutDefaultCategoryWrites() = runBlocking {
        globalRules = { listOf(preferenceRule("仅使用地理和功法分类，临江城的位置和照夜诀的效果必填")) }
        val profile = customRuleProfile()
        useRuleModel(profile, customRuleExtraction())
        val fixture = confirmedTask("临江城位于河畔。照夜诀能够夜间视物。", setOf(AgentNovelTarget.WORLD), rulesVersion = AgentNovelExtractionPlans.GLOBAL_RULES_VERSION)

        assertCompleted(fixture, execute(fixture))

        val current = outlines.getOutline(bookId)
        val created = current.filter { it.id !in originalOutlines.map(OutlineItem::id).toSet() }
        assertEquals(setOf("地理", "功法"), created.map { it.category }.toSet())
        assertEquals(setOf("临江城", "照夜诀"), created.map { it.title }.toSet())
        assertEquals(mapOf(OUTLINE_HEAD_LABEL to "临江城", "位置" to "河畔"),
            decodeOutlineFields(created.single { it.category == "地理" }.content).toMap())
        assertEquals(mapOf(OUTLINE_HEAD_LABEL to "照夜诀", "效果" to "夜间视物"),
            decodeOutlineFields(created.single { it.category == "功法" }.content).toMap())
        assertEquals(setOf(bookId to "地理", bookId to "功法"), registeredCategories.toSet())
        assertEquals("默认世界观及已有人工条目不得混入结果", originalOutlines,
            current.filter { it.id in originalOutlines.map(OutlineItem::id).toSet() })
        assertEquals(originalChapters, db.chapterDao().getByBook(bookId))
        val writes = operations.ofTask(fixture.taskId)
        assertEquals(2, writes.size)
        assertTrue(writes.all { it.operationType == AgentWriteOperationType.CREATE_OUTLINE_NODE &&
            it.executionStatus == AgentWriteOperationStatus.SUCCEEDED })
        assertEquals(2, modelCalls.size)
        assertEquals(profile, frozenRuleProfile(fixture))
    }

    @Test
    fun rulesRejectUnlistedTitlesAndMissingRequiredFieldsBeforeAnyBusinessWrite() = runBlocking {
        globalRules = { listOf(preferenceRule("仅使用指定条目与必需字段")) }
        val invalidItems = listOf(
            ruleItem("地理", "名单外城池", "位置" to "河畔"),
            ruleItem("地理", "临江城", "地貌" to "平原")
        )
        for (invalid in invalidItems) {
            // Put a valid item first so a partial write would be visible if whole-result validation regresses.
            useRuleModel(customRuleProfile(), ruleExtraction(ruleItem("功法", "照夜诀", "效果" to "夜间视物"), invalid))
            val fixture = confirmedTask("临江城位于河畔。照夜诀能够夜间视物。", setOf(AgentNovelTarget.WORLD), rulesVersion = AgentNovelExtractionPlans.GLOBAL_RULES_VERSION)
            val callsBefore = modelCalls.size

            val result = execute(fixture)

            assertTrue("规则不符必须失败，实际为 $result", result is AgentExecutionResult.Failed)
            assertEquals(callsBefore + 2, modelCalls.size)
            assertTrue("整批验证失败前不得创建任何写入提议", operations.ofTask(fixture.taskId).isEmpty())
            assertTrue("验证失败不得登记分类", registeredCategories.isEmpty())
            assertBusinessDataUnchanged()
        }
    }

    @Test
    fun changedRulesWhileWaitingForApprovalPreventOldPreviewWrite() = runBlocking {
        policy = AgentWritePermissionPolicy.ASK_EVERY_TIME
        var current = listOf(preferenceRule("按指定地理功法字段拆书"))
        globalRules = { current }
        useRuleModel(customRuleProfile(), customRuleExtraction())
        val fixture = confirmedTask("临江城位于河畔。照夜诀能够夜间视物。", setOf(AgentNovelTarget.WORLD), rulesVersion = AgentNovelExtractionPlans.GLOBAL_RULES_VERSION)
        assertTrue(execute(fixture) is AgentExecutionResult.WaitingConfirmation)
        val pending = operations.unresolvedOfTask(fixture.taskId).single()
        current = current.map { it.copy(content = "只保留另一组字段", updatedAt = it.updatedAt + 1) }
        val result = writeService.approveAndExecute(pending.id)
        assertEquals(AgentWriteOperationStatus.CONFLICT, result.executionStatus)
        assertEquals(2, modelCalls.size)
        assertBusinessDataUnchanged()
    }

    @Test
    fun largeValidRuleProfileStillAcceptsAFullSourceBatch() = runBlocking {
        val profile = AgentNovelRuleProfile((1..5).map {
            AgentNovelCategoryRule("分类$it", instruction = "规".repeat(4000))
        })
        globalRules = { listOf(preferenceRule("按五个分类拆解")) }
        useRuleModel(profile, "{\"items\":[]}")
        val fixture = confirmedTask("甲".repeat(50_000), setOf(AgentNovelTarget.WORLD), rulesVersion = AgentNovelExtractionPlans.GLOBAL_RULES_VERSION)
        assertCompleted(fixture, execute(fixture))
        assertEquals(2, modelCalls.size)
        assertTrue(modelCalls.last().any { it.content.contains("甲".repeat(50_000)) })
        assertBusinessDataUnchanged()
    }

    @Test
    fun chapterBoundRulesRejectUnprovenExistingFactsBeforeExtractionOrWrites() = runBlocking {
        val profile = AgentNovelRuleProfile(listOf(AgentNovelCategoryRule("CHARACTER")),
            statePolicy = AgentNovelRules.THROUGH_CHAPTER, throughChapter = 1)
        globalRules = { listOf(preferenceRule("仅记录第一章公开的人物信息")) }
        useRuleModel(profile, ruleExtraction(ruleItem("CHARACTER", "沈砚", "身份" to "客卿")))
        val fixture = confirmedTask("第一章 初见\n沈砚是客卿。\n第二章 结局\n沈砚阵亡。",
            setOf(AgentNovelTarget.CHARACTERS), rulesVersion = AgentNovelExtractionPlans.GLOBAL_RULES_VERSION)
        val result = execute(fixture)
        assertTrue(result is AgentExecutionResult.Failed)
        assertEquals(1, modelCalls.size)
        assertTrue(operations.ofTask(fixture.taskId).isEmpty())
        assertBusinessDataUnchanged()
    }

    @Test
    fun changedGlobalRulesStopCheckpointRecoveryWithoutNewModelCallsOrWrites() = runBlocking {
        policy = AgentWritePermissionPolicy.ASK_EVERY_TIME
        var currentRules = listOf(preferenceRule("按指定地理功法字段拆书"))
        globalRules = { currentRules }
        useRuleModel(customRuleProfile(), customRuleExtraction())
        val fixture = confirmedTask("临江城位于河畔。照夜诀能够夜间视物。", setOf(AgentNovelTarget.WORLD), rulesVersion = AgentNovelExtractionPlans.GLOBAL_RULES_VERSION)
        assertTrue(execute(fixture) is AgentExecutionResult.WaitingConfirmation)
        val savedRules = frozenRules(fixture)
        val pending = operations.unresolvedOfTask(fixture.taskId).single()
        assertEquals(AgentWriteOperationStatus.REJECTED, writeService.reject(pending.id).executionStatus)
        val writesBefore = operations.ofTask(fixture.taskId)
        val callsBefore = modelCalls.size
        currentRules = currentRules.map { it.copy(content = "改用另一套字段", updatedAt = it.updatedAt + 1) }

        val result = execute(fixture)

        assertTrue("规则来源变化应阻断恢复：$result", result is AgentExecutionResult.Failed)
        assertTrue((result as AgentExecutionResult.Failed).message.contains("规则"))
        assertEquals("不能重新调用模型解释新规则", callsBefore, modelCalls.size)
        assertEquals(writesBefore, operations.ofTask(fixture.taskId))
        assertEquals("不能覆盖已冻结配置", savedRules, frozenRules(fixture))
        assertTrue(registeredCategories.isEmpty())
        assertBusinessDataUnchanged()
    }

    @Test
    fun confirmedRuleBoundTaskResumesFromPersistedProfileAndExtractionWithoutRepeatingModels() = runBlocking {
        policy = AgentWritePermissionPolicy.ASK_EVERY_TIME
        globalRules = { listOf(preferenceRule("按指定地理功法分类拆书")) }
        useRuleModel(customRuleProfile(), customRuleExtraction())
        val fixture = confirmedTask("临江城位于河畔。照夜诀能够夜间视物。", setOf(AgentNovelTarget.WORLD), rulesVersion = AgentNovelExtractionPlans.GLOBAL_RULES_VERSION)
        val first = execute(fixture)
        assertTrue(first is AgentExecutionResult.WaitingConfirmation)
        assertEquals(2, modelCalls.size)
        val savedRules = frozenRules(fixture)
        assertBusinessDataUnchanged()
        assertTrue(execute(fixture) is AgentExecutionResult.Blocked)
        assertEquals(AgentTaskStatus.WAITING_CONFIRMATION, tasks.getTask(fixture.taskId)!!.status)
        assertEquals(2, modelCalls.size)

        val rounds = approveUntilCompleted(fixture, first)

        assertEquals("每个新条目各确认一次", 2, rounds)
        assertEquals("恢复执行不能重编译或重提取", 2, modelCalls.size)
        assertEquals(1, modelCalls.count { isRuleCompilation(it) })
        assertEquals(savedRules, frozenRules(fixture))
        val writes = operations.ofTask(fixture.taskId)
        assertEquals(2, writes.size)
        assertTrue(writes.all { it.executionStatus == AgentWriteOperationStatus.SUCCEEDED })
        assertEquals(setOf(bookId to "地理", bookId to "功法"), registeredCategories.toSet())
        assertEquals(2, outlines.getOutline(bookId).count { it.category in setOf("地理", "功法") })
    }

    @Test
    fun ruleVersionOneContentOnlyWithoutRuleSourcesImportsVerbatimWithoutAnyModelCall() = runBlocking {
        dynamicModelResponse = { _, _ -> error("无规则的正文导入不得编译或请求提取模型") }
        val source = "  前言保留。\n\t第一章 初见\n沈砚来到临江城。😀\n　第二章 再会\n保留所有原文字句。\n"
        val fixture = confirmedTask(source, setOf(AgentNovelTarget.CONTENT), rulesVersion = 1)

        assertCompleted(fixture, execute(fixture))

        assertTrue(modelCalls.isEmpty())
        assertImportedContentIsExact(fixture)
        assertEquals(originalOutlines, outlines.getOutline(bookId))
        assertTrue(registeredCategories.isEmpty())
        assertTrue(frozenRuleProfile(fixture).categories.isEmpty())
        assertTrue(operations.ofTask(fixture.taskId).all { it.operationType == AgentWriteOperationType.CREATE_CHAPTER })
    }

    @Test
    fun obsoleteTaskRuleSourcesAreBlockedBeforeRuleCompilationOrAnyModelRequest() = runBlocking {
        useRuleModel(customRuleProfile(), customRuleExtraction())
        val fixture = confirmedTask("临江城位于河畔。", setOf(AgentNovelTarget.WORLD), rulesVersion = 1,
            legacySpec = { it.copy(request = "旧任务的要求") })

        val result = execute(fixture)

        assertTrue("已停用的规则来源必须在编译前阻断：$result", result is AgentExecutionResult.Blocked)
        assertTrue((result as AgentExecutionResult.Blocked).message.contains("旧版拆书"))
        assertTrue(modelCalls.isEmpty())
        assertTrue(operations.ofTask(fixture.taskId).isEmpty())
        assertTrue(registeredCategories.isEmpty())
        assertBusinessDataUnchanged()
    }

    @Test
    fun duplicateCustomTitleCreatedWhileWaitingForApprovalConflictsWithoutCreatingAnotherItem() = runBlocking {
        policy = AgentWritePermissionPolicy.ASK_EVERY_TIME
        globalRules = { listOf(preferenceRule("按指定地理功法分类拆书")) }
        useRuleModel(customRuleProfile(), customRuleExtraction())
        val fixture = confirmedTask("临江城位于河畔。照夜诀能够夜间视物。", setOf(AgentNovelTarget.WORLD), rulesVersion = AgentNovelExtractionPlans.GLOBAL_RULES_VERSION)
        assertTrue(execute(fixture) is AgentExecutionResult.WaitingConfirmation)
        val pending = operations.unresolvedOfTask(fixture.taskId).single()
        assertEquals(AgentWriteOperationType.CREATE_OUTLINE_NODE, pending.operationType)
        assertEquals("临江城", pending.targetTitleSnapshot)
        outlines.insertOutline(OutlineItem(bookId = bookId, category = "地理", title = "临江城",
            content = encodeOutlineFields(listOf(OUTLINE_HEAD_LABEL to "临江城", "作者备注" to "确认期间人工创建")), sortOrder = 3))
        val beforeApproval = outlines.getOutline(bookId)

        val result = writeService.approveAndExecute(pending.id)

        assertEquals(AgentWriteOperationStatus.CONFLICT, result.executionStatus)
        assertEquals(beforeApproval, outlines.getOutline(bookId))
        assertEquals(1, outlines.getOutline(bookId).count { it.category == "地理" && it.title == "临江城" })
        assertEquals(originalChapters, db.chapterDao().getByBook(bookId))
        assertEquals(1, operations.ofTask(fixture.taskId).size)
        assertTrue(registeredCategories.isEmpty())
        assertEquals(2, modelCalls.size)
    }

    private data class Fixture(
        val taskId: Long,
        val sessionId: Long,
        val plan: AgentPlan,
        val source: String,
        val attachment: ChatAttachment
    )

    private suspend fun createBook(title: String): Long = books.createBook(
        title = title, intro = "", coverPath = null, coverColor = 0,
        volumePrefix = "第%n卷", chapterPrefix = "第%n章"
    )

    private suspend fun confirmedTask(
        source: String,
        targets: Set<String>,
        attachToTask: Boolean = true,
        rulesVersion: Int = 0,
        customRequirements: String = "",
        /** Only used to persist a task saved by an earlier version so its obsolete rule sources are rejected. */
        legacySpec: (AgentNovelExtractionSpec) -> AgentNovelExtractionSpec = { it }
    ): Fixture {
        val attachment = attachments.saveAgentText(source, "完整原文.txt")
        ownedAttachments += attachment
        val storedSource = attachments.fullTextContent(attachment.path)
        assertEquals("附件保存与完整读取不得改动原文", source, storedSource)
        val plan = AgentNovelExtractionPlans.build(
            bookId, targets, listOf(AgentNovelInput(attachment.path, attachment.name, storedSource)),
            rulesVersion = rulesVersion,
            customRequirements = customRequirements
        ).let { built -> built.copy(novelExtraction = built.novelExtraction?.let(legacySpec)) }
        responseTargets = targets - AgentNovelTarget.CONTENT
        val sessionId = sessions.createSession(bookId = bookId, modelId = 1L)
        val taskId = tasks.createTaskWithUserMessage(
            sessionId = sessionId,
            userGoal = "按选择的范围完整拆书并逐批保存",
            modelId = 1L,
            attachmentsJson = attachments.encode(if (attachToTask) listOf(attachment) else emptyList())
        ).first
        tasks.updateStatus(taskId, AgentTaskStatus.PLANNING)
        tasks.savePlanAndWaitConfirmation(
            taskId,
            AgentPlanSaveRequest(
                planJson = AgentPlanParser().encode(plan), taskTitle = plan.taskTitle,
                goalSummary = plan.goalSummary, stepCount = plan.steps.size,
                thinkingSummary = plan.thinkingSummary, assistantContent = "完整拆书计划"
            )
        )
        assertTrue(tasks.markPlanConfirmed(taskId))
        return Fixture(taskId, sessionId, plan, storedSource, attachment)
    }

    private fun engine(): AgentExecutionEngine {
        val registry = AgentToolRegistry().apply {
            registerAll(AgentWriteTools(
                bookOf = books::getBook, chapterMetaOf = writer::chapterMeta,
                chapterContentOf = writer::chapterContent, outlineOf = writer::outline,
                volumeOf = writer::volume, writeService = writeService
            ).create())
        }
        val modelClient = AgentModelClient(
            endpointFor = { endpoint },
            invoke = { _, turns -> modelResponse(turns) },
            invokeWithTools = { _, turns, specs ->
                assertTrue("拆书提取不应开放模型工具调用", specs.isEmpty())
                modelResponse(turns)
            }
        )
        return AgentExecutionEngine(
            tasks = tasks, nodes = nodes, toolExecutions = tools, events = events,
            sessions = sessions, modelClient = modelClient, registry = registry,
            toolExecutor = AgentToolExecutor(registry = registry, validator = AgentToolValidator(),
                tools = tools, tasks = tasks, writeOperations = operations),
            planParser = AgentPlanParser(), planValidator = AgentPlanValidator(),
            writeOperations = operations, writeService = writeService,
            writeGate = AgentWriteConfirmationGate(), attachmentStore = attachments,
            preferenceRulesProvider = { globalRules() },
            novelExtractionProcessor = AgentNovelExtractionProcessor(
                operations = operations, writeService = writeService, writer = writer,
                outlinesOf = { id -> outlines.getOutline(id).map { checkNotNull(writer.outline(it.id)) } }
            )
        )
    }

    private suspend fun execute(fixture: Fixture): AgentExecutionResult = engine().execute(
        taskId = fixture.taskId,
        sessionId = fixture.sessionId,
        options = AgentExecutionOptions(waitForWriteConfirmation = false,
            recovery = tasks.getTask(fixture.taskId)?.executionRunId?.isNotBlank() == true)
    )

    private suspend fun modelResponse(turns: List<ChatTurn>): AiResult {
        modelCalls += turns.toList()
        val round = modelCalls.size
        beforeModelResponse(round)
        dynamicModelResponse?.let { return AiResult.ok(it(turns, round)) }
        modelResponseOverride?.let { return AiResult.ok(it) }
        return AiResult.ok(buildJsonObject {
            put("items", buildJsonArray {
                if (AgentNovelTarget.CHARACTERS in responseTargets) add(extractedItem(
                    "CHARACTER", "沈砚", "经历",
                    "人物既有经历" + (1..round).joinToString("") { "\n新增人物经历 $it" },
                    "人物线索_$round", "第${round}批人物事实"
                ))
                if (AgentNovelTarget.WORLD in responseTargets) add(extractedItem(
                    "WORLD", "长安城", "规则",
                    "世界既有规则" + (1..round).joinToString("") { "\n新增世界规则 $it" },
                    "世界线索_$round", "第${round}批世界事实"
                ))
            })
        }.toString())
    }

    private fun extractedItem(
        category: String, title: String, field: String, value: String, extraField: String, extraValue: String
    ) = buildJsonObject {
        put("category", category)
        put("title", title)
        put("fields", buildJsonArray {
            add(buildJsonObject { put("name", field); put("value", value) })
            add(buildJsonObject { put("name", extraField); put("value", extraValue) })
        })
    }

    private suspend fun approveUntilCompleted(fixture: Fixture, first: AgentExecutionResult): Int {
        var result = first
        var rounds = 0
        val approvedIds = mutableSetOf<Long>()
        while (result is AgentExecutionResult.WaitingConfirmation && rounds < fixture.plan.steps.size * 6 + 6) {
            assertEquals(AgentTaskStatus.WAITING_CONFIRMATION, tasks.getTask(fixture.taskId)!!.status)
            val pending = operations.unresolvedOfTask(fixture.taskId)
            assertFalse(pending.isEmpty())
            assertEquals(result.pendingCount, pending.size)
            for (operation in pending) {
                assertTrue("已处理的操作不得重新等待确认", approvedIds.add(operation.id))
                val executed = writeService.approveAndExecute(operation.id)
                assertEquals("写入失败：${executed.errorMessage}", AgentWriteOperationStatus.SUCCEEDED, executed.executionStatus)
            }
            result = execute(fixture)
            rounds++
        }
        assertCompleted(fixture, result)
        return rounds
    }

    private suspend fun assertCompleted(fixture: Fixture, result: AgentExecutionResult) {
        assertTrue("拆书应完成，实际为 $result", result is AgentExecutionResult.Completed)
        assertEquals(AgentTaskStatus.COMPLETED, tasks.getTask(fixture.taskId)!!.status)
        assertEquals(fixture.plan.steps.size, tasks.getTask(fixture.taskId)!!.executionCursor)
        assertFalse(operations.hasUnresolved(fixture.taskId))
    }

    private fun assertFullModelCoverage(fixture: Fixture) {
        val expected = fixture.plan.steps.map { step ->
            val batch = checkNotNull(step.novelBatch)
            fixture.source.substring(batch.start, batch.end)
        }
        // Only original text contains private-use characters. Any leaked attachment
        // prefix, history, or adjacent batch also appears in this exact comparison.
        val actual = modelCalls.map { turns ->
            turns.joinToString("") { it.content }.filter { it.code in 0xE000..0xF8FF }
        }
        assertEquals("每批只能有一次真实模型请求", expected.size, modelCalls.size)
        assertTrue("单次模型请求原文不得超过 ${AgentNovelExtractionPlans.BATCH_CHARS} 字", actual.all { it.isNotEmpty() && it.length <= AgentNovelExtractionPlans.BATCH_CHARS })
        assertEquals("每次模型请求只能包含当前批的完整原文", expected, actual)
        assertEquals("全量原文不能遗漏、重复或仅处理附件前缀", fixture.source, actual.joinToString(""))
    }

    private fun contentSegments(batch: AgentNovelBatch): List<AgentNovelContentSegment> =
        batch.contentSegments.ifEmpty { listOf(AgentNovelContentSegment(batch.start, batch.end, batch.title)) }

    private suspend fun assertImportedContentIsExact(fixture: Fixture) {
        val originalIds = originalChapters.map(Chapter::id).toSet()
        val current = db.chapterDao().getByBook(bookId)
        val imported = current.filter { it.id !in originalIds }
        val expectedSegments = fixture.plan.steps.flatMap { step -> contentSegments(checkNotNull(step.novelBatch)) }
        val expected = expectedSegments.map { segment -> fixture.source.substring(segment.start, segment.end) }
        assertEquals(expected, imported.map { it.content })
        assertEquals(expectedSegments.map { it.title }, imported.map { it.title })
        assertEquals(fixture.source, imported.joinToString("") { it.content })
        assertEquals(originalChapters, current.filter { it.id in originalIds })
        assertTrue(imported.all { it.id > 0 && it.bookId == bookId })
    }

    private suspend fun assertBothCategoriesMerged(batches: Int) {
        assertCharacterMerged(batches)
        assertWorldMerged(batches)
        assertEquals(originalOutlines.size, outlines.getOutline(bookId).size)
    }

    private suspend fun assertCharacterMerged(batches: Int) {
        val character = outlines.getOutline(bookId).single { it.category == OutlineCategory.CHARACTER.name }
        assertEquals(characterId, character.id)
        assertTrue(character.pinned)
        assertTrue(character.updatable)
        val fields = decodeOutlineFields(character.content).toMap()
        assertEquals("用户已有的人物背景", fields["背景"])
        assertTrue(fields["经历"].orEmpty().contains("人物既有经历"))
        for (round in 1..batches) {
            assertTrue("人物第 $round 批的同字段补充不能丢失", fields["经历"].orEmpty().contains("新增人物经历 $round"))
            assertEquals("第${round}批人物事实", fields["人物线索_$round"])
        }
    }

    private suspend fun assertWorldMerged(batches: Int) {
        val world = outlines.getOutline(bookId).single { it.category == OutlineCategory.WORLD.name }
        assertEquals(worldId, world.id)
        assertTrue(world.pinned)
        val fields = decodeOutlineFields(world.content).toMap()
        assertEquals("用户已有的世界起源", fields["起源"])
        assertTrue(fields["规则"].orEmpty().contains("世界既有规则"))
        for (round in 1..batches) {
            assertTrue("世界观第 $round 批的同字段补充不能丢失", fields["规则"].orEmpty().contains("新增世界规则 $round"))
            assertEquals("第${round}批世界事实", fields["世界线索_$round"])
        }
    }

    private suspend fun assertBusinessDataUnchanged() {
        assertEquals(originalChapters, db.chapterDao().getByBook(bookId))
        assertEquals(originalOutlines, outlines.getOutline(bookId))
    }

    private fun preferenceRule(content: String) = AgentPreferenceRule(
        id = 1L, content = content, enabled = true, createdAt = 1L, updatedAt = 1L
    )

    private fun customRuleProfile() = AgentNovelRuleProfile(categories = listOf(
        AgentNovelCategoryRule("地理", fields = listOf("位置", "地貌"), requiredFields = listOf("位置"),
            allowedTitles = listOf("临江城"), allowAdditionalFields = false),
        AgentNovelCategoryRule("功法", fields = listOf("效果"), requiredFields = listOf("效果"),
            allowedTitles = listOf("照夜诀"), allowAdditionalFields = false)
    ))

    private fun isRuleCompilation(turns: List<ChatTurn>): Boolean =
        turns.any { it.content.contains("将下列拆书规则编译成") }

    private fun useRuleModel(profile: AgentNovelRuleProfile, extraction: String) {
        dynamicModelResponse = { turns, _ ->
            if (isRuleCompilation(turns)) Json.encodeToString(AgentNovelRuleProfile.serializer(), profile)
            else extraction
        }
    }

    private fun customRuleExtraction(): String = ruleExtraction(
        ruleItem("地理", "临江城", "位置" to "河畔"),
        ruleItem("功法", "照夜诀", "效果" to "夜间视物")
    )

    private fun ruleItem(category: String, title: String, vararg fields: Pair<String, String>): JsonObject = buildJsonObject {
        put("category", category)
        put("title", title)
        put("fields", buildJsonArray {
            fields.forEach { (name, value) -> add(buildJsonObject { put("name", name); put("value", value) }) }
        })
    }

    private fun ruleExtraction(vararg items: JsonObject): String = buildJsonObject {
        put("items", buildJsonArray { items.forEach { add(it) } })
    }.toString()

    private suspend fun frozenRules(fixture: Fixture): String {
        val saved = nodes.nodesOfTask(fixture.taskId).mapNotNull { node ->
            Json.parseToJsonElement(node.inputJson).jsonObject["novelRules"]?.jsonPrimitive?.content
        }
        assertEquals("仅第一执行节点保存冻结规则", 1, saved.size)
        assertTrue(saved.single().isNotBlank())
        return saved.single()
    }

    private suspend fun frozenRuleProfile(fixture: Fixture): AgentNovelRuleProfile {
        val saved = Json.parseToJsonElement(frozenRules(fixture)).jsonObject
        return Json.decodeFromString(AgentNovelRuleProfile.serializer(), saved.getValue("profile").toString())
    }

    private fun markedSource(length: Int): String = buildString(length) {
        repeat(length) { index -> append((0xE000 + (index + index / 6_000) % 0x1900).toChar()) }
    }
}
