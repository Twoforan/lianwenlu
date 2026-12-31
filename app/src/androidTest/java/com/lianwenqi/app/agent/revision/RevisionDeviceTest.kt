package com.lianwenqi.app.agent.revision

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.agent.data.*
import com.lianwenqi.app.agent.execution.AgentExecutionEngine
import com.lianwenqi.app.agent.execution.AgentExecutionResult
import com.lianwenqi.app.agent.planning.*
import com.lianwenqi.app.agent.tool.*
import com.lianwenqi.app.agent.data.entity.*
import com.lianwenqi.app.ai.AiClient
import com.lianwenqi.app.ai.ModelEndpoint
import com.lianwenqi.app.data.*
import com.lianwenqi.app.data.entity.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import okio.Buffer
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class RevisionDeviceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val files = AttachmentStore(context)
    private fun service(db: AppDatabase, window: Int = 0, requests: MutableList<String>? = null,
                        rejectFirst: Boolean = false, response: () -> String): RevisionService {
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            if (requests != null) {
                val buffer = Buffer()
                chain.request().body!!.writeTo(buffer)
                val json = Json.parseToJsonElement(buffer.readUtf8()).jsonObject
                requests += json.getValue("messages").jsonArray.last().jsonObject.getValue("content").jsonPrimitive.content
                if (rejectFirst && requests.size == 1) {
                    return@addInterceptor Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                        .message("context").code(400).body("maximum context length is 6,000 tokens".toResponseBody()).build()
                }
            }
            val body = Json.encodeToString(response())
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).message("ok").code(200)
                .body("""{"choices":[{"message":{"content":$body},"finish_reason":"stop"}],"usage":{"prompt_tokens":88,"completion_tokens":33}}""".toResponseBody()).build()
        }.build()
        return RevisionService(db, Prefs(context), files, AiClient(http)) {
            ModelEndpoint(Provider(name = "fake", baseUrl = "https://invalid.example"), apiKey = "fake", modelName = "fake", contextWindow = window)
        }
    }

    @Test fun confirmedAnalysisBypassesPlannerRegistryAndHistoryAndCompletesLocally() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val file = files.saveAgentText("正文".repeat(150000), "原文.txt")
        try {
            val book = db.bookDao().insert(Book(title = "初始大纲"))
            val sessions = AgentSessionRepository(db)
            val session = sessions.createSession(book, 42, revisionMode = true)
            var calls = 0
            val service = service(db) {
                calls++
                """{"version":1,"changes":[{"op":"ADD","reason":"原文提及","category":"CHARACTER","title":"林玄","fields":[{"name":"身份","value":"剑客"}],"evidence":["s1.p0"]}],"conflicts":[]}"""
            }
            val tasks = service.tasks
            val input = service.prepare(RevisionScope(book), "更新大纲", 42, listOf(file))
            val id = service.create(session, input, files.encode(listOf(file)))
            db.agentDao().setRevisionMode(session, false)
            tasks.updateStatus(id, AgentTaskStatus.PLANNING)
            tasks.savePlanAndWaitConfirmation(id, AgentPlanSaveRequest("""{"local":true}""", "大纲", "分析", 1, "", assistantContent = ""), false)
            tasks.markPlanConfirmed(id)
            val tools = AgentToolExecutionRepository(db)
            val registry = AgentToolRegistry()
            val engine = AgentExecutionEngine(tasks, AgentExecutionNodeRepository(db), tools, AgentEventRepository(db), sessions,
                AgentModelClient({ error("通用模型不应被调用") }, { _, _ -> error("禁止通用规划") }), registry,
                AgentToolExecutor(registry, AgentToolValidator(), tools, tasks), AgentPlanParser(), AgentPlanValidator(), revisions = service)
            val answer = engine.execute(id, session)
            assertTrue(answer.toString(), answer is AgentExecutionResult.Completed)
            assertEquals(1, calls)
            assertEquals(1, sessions.getMessages(session).count { it.kind == AgentMessageKind.FINAL_ANSWER })
            assertTrue(db.outlineDao().getByBook(book).isEmpty())
            val review = service.page(id).review
            service.apply(id, Approval(review, setOf(0), setOf(0)))
            assertEquals("林玄", db.outlineDao().getByBook(book).single().title)
            service.undo(book, service.page(id).review.commits.single())
            assertTrue(db.outlineDao().getByBook(book).isEmpty())
            assertEquals(1, calls)
        } finally { db.close(); files.deleteFiles(listOf(file)) }
    }

    @Test fun approvalRollbackArchiveRestoreUndoAndSessionDeletion() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val book = db.bookDao().insert(Book(title = "计划测试"))
            val dao = db.outlineDao()
            val a = dao.insert(OutlineItem(bookId = book, title = "林玄", content = "起点"))
            val b = dao.insert(OutlineItem(bookId = book, title = "剑客", content = "青衣", pinned = true))
            val other = dao.insert(OutlineItem(bookId = book, title = "不相关"))
            val sessions = AgentSessionRepository(db)
            val session = sessions.createSession(book, 42, revisionMode = true)
            val initial = dao.getByBook(book)
            var calls = 0
            val service = service(db) {
                calls++
                """{"version":1,"changes":[{"op":"MERGE","reason":"身份揭露","targetId":$a,"sourceIds":[$b],"evidence":["o$a","o$b"]},{"op":"ADD","reason":"原文提及","category":"STORY","title":"新角色","fields":[{"name":"内容","value":"帮助林玄"}],"evidence":["o$a"]}],"conflicts":[]}"""
            }
            val snapshot = service.prepare(RevisionScope(book), "合并", 42, emptyList())
            val id = service.create(session, snapshot, "")
            val task = service.tasks.getTask(id)!!
            assertEquals(AgentTaskKind.OUTLINE_REVISION, task.taskKind)
            assertTrue(sessions.getSession(session)!!.revisionMode)
            service.tasks.updateStatus(id, AgentTaskStatus.RUNNING)
            service.analyze(task, "r$id") {}
            service.analyze(task, "r$id") {}
            assertEquals(initial, dao.getByBook(book))
            service.tasks.updateStatus(id, AgentTaskStatus.COMPLETED)
            val review = service.page(id).review
            assertEquals(2, review.proposals.size)
            val selection = Selection(review.revision, setOf(0), setOf(0))
            service.rememberSelection(id, selection)
            assertEquals(selection, service.page(id).selection)
            val approval = Approval(review, setOf(0, 1), setOf(0, 1))
            assertTrue(runCatching { service.apply(id, approval.copy(explicit = emptySet())) }.isFailure)
            dao.setPinned(b, false)
            assertTrue(runCatching { service.apply(id, approval) }.isFailure)
            dao.setPinned(b, true)
            db.openHelper.writableDatabase.execSQL("CREATE TRIGGER inject_failure BEFORE INSERT ON outline_item BEGIN SELECT RAISE(ABORT, 'injected'); END")
            assertTrue(runCatching { service.apply(id, approval) }.isFailure)
            assertEquals(initial, dao.getByBook(book))
            assertTrue(OutlineVersionRepository(db).list(book).isEmpty())
            db.openHelper.writableDatabase.execSQL("DROP TRIGGER inject_failure")
            val preview = service.preview(snapshot, approval)
            assertEquals(service.apply(id, approval, preview), service.apply(id, approval, preview))
            assertNull(service.page(id).selection)
            assertEquals(1, OutlineVersionRepository(db).list(book).size)
            assertEquals(3, dao.getByBook(book).size)
            assertEquals(a, dao.archived(book).single().archivedTo)
            assertTrue(dao.getById(a)!!.content.contains("青衣"))
            OutlineRepository(db).saveOutline(initial.single { it.id == b }.copy(title = "过期编辑"))
            assertNull(dao.getById(b))
            assertEquals("剑客", dao.archived(book).single().title)
            val saved = requireNotNull(db.revisionDao().journal(book, service.page(id).review.commits.single()))
            val entry = Json.decodeFromString<Commit>(joinParts(saved.map { it.payload }))
            for (row in entry.after) assertEquals(row, (dao.getByBook(book) + dao.archived(book)).single { it.id == row.id })
            val failure = runCatching { LanBookStore(db).snapshot(book, UUID.randomUUID().toString()) }.exceptionOrNull()
            assertTrue(failure?.message.orEmpty(), failure?.message?.contains("回收站") == true)
            val key = service.page(id).review.commits.single()
            sessions.deleteSession(session)
            dao.setPinned(other, true)
            dao.setPinned(a, true)
            assertTrue(runCatching { service.undo(book, key) }.isFailure)
            dao.setPinned(a, false)
            assertEquals(service.undo(book, key), service.undo(book, key))
            assertEquals(initial.map { if (it.id == other) it.copy(pinned = true) else it }, dao.getByBook(book))
            assertEquals(1, calls)
        } finally { db.close() }
    }

    @Test fun persistedInflightPermitRequiresConsentAndFinishedResultsNeverResend() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val book = db.bookDao().insert(Book(title = "进程恢复"))
            db.outlineDao().insert(OutlineItem(bookId = book, title = "林玄"))
            val session = AgentSessionRepository(db).createSession(book, 42)
            var calls = 0
            val service = service(db) { calls++; """{"version":1,"changes":[],"conflicts":[]}""" }
            val input = service.prepare(RevisionScope(book), "整理", 42, emptyList())
            val id = service.create(session, input, "")
            val task = service.tasks.getTask(id)!!
            service.tasks.updateStatus(id, AgentTaskStatus.RUNNING)
            val p = Progress("整体分析 · 预计 200 Token", inflight = "unknown", attempts = 1)
            service.dao.save(id, "progress", p)
            assertTrue(runCatching { service.analyze(task, "r$id") {} }.exceptionOrNull() is RevisionPending)
            assertEquals(0, calls)
            service.tasks.updateStatus(id, AgentTaskStatus.PAUSED)
            service.allowRetry(id, p)
            service.tasks.requestResume(id)
            service.analyze(task, "r$id") {}
            assertEquals(1, calls)
            val done = service.progress(id).first()!!
            assertEquals(2, done.attempts)
            assertNull(done.prompt)
            service.dao.clear(id, "review")
            service.analyze(task, "r$id") {}
            assertEquals(1, calls)
            service.dao.clear(id, "review")
            service.dao.clear(id, done.completed.single())
            assertTrue(runCatching { service.analyze(task, "r$id") {} }.isFailure)
            assertEquals(1, calls)
        } finally { db.close() }
    }

    @Test fun twoBatchesJoinAliasesUsingFactsOnly() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val novel = "剑客出现" + "甲".repeat(7200) + "剑客就是林玄"
        val file = files.saveAgentText(novel, "原文.txt")
        try {
            val book = db.bookDao().insert(Book(title = "化名"))
            val target = db.outlineDao().insert(OutlineItem(bookId = book, title = "林玄"))
            val session = AgentSessionRepository(db).createSession(book, 42)
            val requests = mutableListOf<String>()
            val evidence = mutableListOf<String>()
            val service = service(db, 10000, requests) {
                if (requests.size <= 2) {
                    val key = requests.last().lineSequence().first { it.startsWith("s1.p") }.substringBefore(' ')
                    evidence += key
                    val fact = if (requests.size == 1) Fact("剑客", "初次出场", listOf(key))
                        else Fact("林玄", "身份揭露", listOf(key), listOf("剑客"))
                    Json.encodeToString(Facts(1, listOf(fact)))
                } else {
                    val update = Change("UPDATE", targetId = target, aliases = listOf("剑客"), reason = "身份揭露", evidence = evidence)
                    Json.encodeToString(RevisionResponse(1, listOf(update), emptyList()))
                }
            }
            val input = service.prepare(RevisionScope(book), "更新", 42, listOf(file))
            val id = service.create(session, input, files.encode(listOf(file)))
            service.tasks.updateStatus(id, AgentTaskStatus.RUNNING)
            val answer = service.analyze(service.tasks.getTask(id)!!, "r$id") {}
            assertEquals(3, requests.size)
            assertTrue(answer.content.contains("提取事实 2 批 · 统一整合 1 次"))
            assertEquals(novel, requests.take(2).flatMap { it.lines() }.filter { it.startsWith("s1.p") }
                .joinToString("") { Json.decodeFromString<String>(it.substringAfter(' ')) })
            val last = requests.last()
            assertFalse(last.contains('甲'))
            assertTrue(last.contains("初次出场") && last.contains("身份揭露") && last.contains("旧大纲"))
            val change = service.page(id).review.proposals.single()
            assertEquals(evidence, change.evidence)
            assertTrue("剑客" in change.result.aliases())
            assertEquals("", db.outlineDao().getById(target)!!.content)
        } finally { db.close(); files.deleteFiles(listOf(file)) }
    }

    @Test fun reliableContextRefusalReplansOnceWithoutReplayingOriginalBody() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val file = files.saveAgentText("甲".repeat(6500), "整卷.txt")
        try {
            val book = db.bookDao().insert(Book(title = "窗口拒绝"))
            val session = AgentSessionRepository(db).createSession(book, 42)
            val requests = mutableListOf<String>()
            val service = service(db, requests = requests, rejectFirst = true) {
                if (requests.last().contains("s1.p")) """{"version":1,"facts":[]}"""
                else """{"version":1,"changes":[],"conflicts":[]}"""
            }
            val input = service.prepare(RevisionScope(book), "更新", 42, listOf(file))
            val id = service.create(session, input, files.encode(listOf(file)))
            service.tasks.updateStatus(id, AgentTaskStatus.RUNNING)
            service.analyze(service.tasks.getTask(id)!!, "r$id") {}
            val p = service.progress(id).first()!!
            assertEquals(6000, p.smaller)
            assertEquals(5, p.attempts)
            assertEquals(5, requests.size)
            assertEquals(6500, requests.first().count { it == '甲' })
            assertEquals(6500, requests.drop(1).sumOf { body -> body.count { it == '甲' } })
            assertTrue(requests.drop(1).all { body -> body.count { it == '甲' } < 3000 })
        } finally { db.close(); files.deleteFiles(listOf(file)) }
    }

    @Test fun extraComparisonsWaitForConsentAndReuseExtractedFacts() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val file = files.saveAgentText("甲".repeat(7200), "整卷.txt")
        try {
            val book = db.bookDao().insert(Book(title = "追加请求"))
            val session = AgentSessionRepository(db).createSession(book, 42)
            val requests = mutableListOf<String>()
            val service = service(db, 10000, requests) {
                if (requests.size <= 2) {
                    val key = requests.last().lineSequence().first { it.startsWith("s1.p") }.substringBefore(' ')
                    val fact = Fact("角色${requests.size}", "乙".repeat(2800), listOf(key))
                    Json.encodeToString(Facts(1, listOf(fact)))
                } else """{"version":1,"changes":[],"conflicts":[]}"""
            }
            val input = service.prepare(RevisionScope(book), "更新", 42, listOf(file))
            val id = service.create(session, input, files.encode(listOf(file)))
            val task = service.tasks.getTask(id)!!
            service.tasks.updateStatus(id, AgentTaskStatus.RUNNING)
            assertTrue(runCatching { service.analyze(task, "r$id") {} }.exceptionOrNull() is RevisionPending)
            val pause = service.progress(id).first()!!
            assertEquals(1, pause.extra)
            assertEquals(2, requests.size)
            service.tasks.updateStatus(id, AgentTaskStatus.PAUSED)
            service.allowRetry(id, pause)
            service.tasks.requestResume(id)
            service.analyze(task, "r$id") {}
            assertEquals(4, requests.size)
            assertTrue(requests.drop(2).all { it.contains('乙') && !it.contains('甲') })
            assertEquals(4, service.progress(id).first()!!.expected)
        } finally { db.close(); files.deleteFiles(listOf(file)) }
    }

    @Test fun staleAuthorizedRowsStopBeforeNetwork() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val book = db.bookDao().insert(Book(title = "范围变化"))
            val row = db.outlineDao().insert(OutlineItem(bookId = book, title = "林玄"))
            val session = AgentSessionRepository(db).createSession(book, 42)
            var calls = 0
            val service = service(db) { calls++; """{"version":1,"changes":[],"conflicts":[]}""" }
            val input = service.prepare(RevisionScope(book), "整理", 42, emptyList())
            val id = service.create(session, input, "")
            service.tasks.updateStatus(id, AgentTaskStatus.RUNNING)
            db.outlineDao().update(input.items.single().copy(archivedTo = 0))
            assertNull(db.outlineDao().getById(row))
            assertTrue(runCatching { service.analyze(service.tasks.getTask(id)!!, "r$id") {} }.isFailure)
            assertEquals(0, calls)
            assertEquals(0, service.progress(id).first()!!.attempts)
        } finally { db.close() }
    }

    @Test fun failedSecondBatchNeedsExplicitRetryAndDoesNotReplayFirst() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val file = files.saveAgentText("甲".repeat(7200), "原文.txt")
        try {
            val book = db.bookDao().insert(Book(title = "空纲"))
            val session = AgentSessionRepository(db).createSession(book, 42)
            var calls = 0
            val service = service(db, 10000) {
                when (++calls) {
                    1, 3 -> """{"version":1,"facts":[]}"""
                    2 -> "{"
                    else -> """{"version":1,"changes":[],"conflicts":[]}"""
                }
            }
            val input = service.prepare(RevisionScope(book), "更新", 42, listOf(file))
            val id = service.create(session, input, files.encode(listOf(file)))
            val task = service.tasks.getTask(id)!!
            service.tasks.updateStatus(id, AgentTaskStatus.RUNNING)
            repeat(2) { assertTrue(runCatching { service.analyze(task, "r$id") {} }.exceptionOrNull() is RevisionPending) }
            assertEquals(2, calls)
            service.tasks.updateStatus(id, AgentTaskStatus.PAUSED)
            service.allowRetry(id, service.progress(id).first()!!)
            service.tasks.requestResume(id)
            val answer = service.analyze(task, "r$id") {}
            assertTrue(answer.content.contains("无需更新"))
            assertEquals(4, calls)
            assertEquals(4, service.progress(id).first()!!.attempts)
            assertEquals(352, answer.promptTokens)
            assertTrue(db.outlineDao().getByBook(book).isEmpty())
        } finally { db.close(); files.deleteFiles(listOf(file)) }
    }
}
