package com.lianwenqi.app.agent.preview

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.agent.data.AgentSessionRepository
import com.lianwenqi.app.agent.data.AgentTaskRepository
import com.lianwenqi.app.agent.data.AgentToolExecutionRepository
import com.lianwenqi.app.agent.model.AgentToolCallInfo
import com.lianwenqi.app.agent.tool.AgentToolExecutor
import com.lianwenqi.app.agent.tool.AgentToolRegistry
import com.lianwenqi.app.agent.tool.AgentToolValidator
import com.lianwenqi.app.agent.data.entity.AgentMessageKind
import com.lianwenqi.app.agent.data.entity.AgentMessageRole
import com.lianwenqi.app.agent.tool.AgentExecutionContext
import com.lianwenqi.app.agent.tool.AgentPreviewTools
import com.lianwenqi.app.agent.tool.AgentTool
import com.lianwenqi.app.agent.tool.AgentToolArgs
import com.lianwenqi.app.agent.ui.agentPreviewsByReply
import com.lianwenqi.app.data.AppDatabase
import com.lianwenqi.app.data.OUTLINE_HEAD_LABEL
import com.lianwenqi.app.data.encodeOutlineFields
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.OutlineItem
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** 真实工具 callback → Room → 会话 Flow；全部数据仅存于本测试的内存数据库。 */
@RunWith(AndroidJUnit4::class)
class AgentContentPreviewFlowTest {
    private lateinit var db: AppDatabase
    private lateinit var sessions: AgentSessionRepository
    private lateinit var tasks: AgentTaskRepository
    private lateinit var previews: AgentPreviewRepository
    private lateinit var tools: Map<String, AgentTool>
    private var bookId = 0L
    private var chapterId = 0L
    private var outlineId = 0L

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        sessions = AgentSessionRepository(db)
        tasks = AgentTaskRepository(db)
        previews = AgentPreviewRepository(db)
        tools = AgentPreviewTools(previews::create).create().associateBy { it.name }
        bookId = db.bookDao().insert(Book(title = "预览隔离测试书"))
        chapterId = db.chapterDao().insert(
            Chapter(bookId = bookId, title = "书内章节", content = "书内原正文", summary = "书内原梗概")
        )
        outlineId = db.outlineDao().insert(
            OutlineItem(bookId = bookId, category = "STORY", title = "书内大纲", content = "书内原大纲")
        )
    }

    @After
    fun tearDown() {
        if (::db.isInitialized) db.close()
    }

    private suspend fun newContext(sessionId: Long): AgentExecutionContext = AgentExecutionContext(
        sessionId = sessionId,
        taskId = tasks.createTask(sessionId, "生成预览但不写入书籍"),
        runId = 1L,
        bookId = bookId,
        bookTitle = "预览隔离测试书"
    )

    private suspend fun generate(
        name: String,
        context: AgentExecutionContext,
        arguments: JsonObject
    ): Long {
        val result = tools.getValue(name).execute(AgentToolArgs(arguments), context)
        assertTrue(result.errorMessage, result.success)
        assertNull(result.writeOperationId)
        assertFalse(result.writeRequiresConfirmation)
        val payload = Json.parseToJsonElement(result.contentJson).jsonObject
        assertFalse(payload.getValue("written").jsonPrimitive.boolean)
        return payload.getValue("messageId").jsonPrimitive.long
    }

    private fun contentHash(text: String): String = MessageDigest.getInstance("SHA-256")
        .digest(text.toByteArray(Charsets.UTF_8))
        .joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

    private fun textArguments(preview: AgentContentPreview): JsonObject = buildJsonObject {
        put("title", preview.title)
        put("text", preview.text)
        preview.chapterId?.let { put("chapterId", it) }
    }

    @Test
    fun 三类生成工具各保存本次完整快照且书内内容变化不会替换预览() = runBlocking {
        val sessionId = sessions.createSession(bookId = bookId)
        val execution = newContext(sessionId)
        val bookBefore = db.bookDao().getById(bookId)
        val chaptersBefore = db.chapterDao().getByBook(bookId)
        val outlinesBefore = db.outlineDao().getByBook(bookId)
        val content = AgentContentPreview(
            AgentContentPreviewType.CONTENT, "生成的正文", "  本次生成正文。\n第二段有\"引号\"，结尾保留空格。  ", chapterId
        )
        val synopsis = AgentContentPreview(
            AgentContentPreviewType.SYNOPSIS, "生成的梗概", "主角拾到铜铃。\n铜铃指向城外旧寺。", chapterId
        )
        val outline = AgentContentPreview(
            type = AgentContentPreviewType.OUTLINE,
            title = "生成的大纲",
            outlineItems = listOf(
                AgentPreviewOutlineItem(
                    category = "伏笔追踪",
                    title = "铜铃线索",
                    content = encodeOutlineFields(
                        listOf(OUTLINE_HEAD_LABEL to "铜铃线索", "内容" to "第三章埋下。\n第九章回收。")
                    )
                )
            )
        )
        val expected = linkedMapOf(
            generate("preview_chapter_content", execution, textArguments(content)) to
                content.copy(sourceContentHash = contentHash("书内原正文")),
            generate("preview_outline", execution, buildJsonObject {
                put("title", outline.title)
                put("itemsJson", Json.encodeToString(ListSerializer(AgentPreviewOutlineItem.serializer()), outline.outlineItems))
            }) to outline,
            generate("preview_synopsis", execution, textArguments(synopsis)) to synopsis
        )

        val saved = sessions.observeMessages(sessionId).first()
        assertEquals(3, saved.size)
        assertEquals(expected, saved.associate { it.id to AgentContentPreviewCodec.decode(it.content) })
        assertTrue(saved.all { it.taskId == execution.taskId && it.kind == AgentMessageKind.CONTENT_PREVIEW })
        assertEquals(bookBefore, db.bookDao().getById(bookId))
        assertEquals(chaptersBefore, db.chapterDao().getByBook(bookId))
        assertEquals(outlinesBefore, db.outlineDao().getByBook(bookId))

        db.chapterDao().update(chaptersBefore.single().copy(content = "之后编辑的书内正文", summary = "之后编辑的书内梗概"))
        db.outlineDao().update(outlinesBefore.single().copy(content = "之后编辑的书内大纲"))
        val reread = AgentSessionRepository(db).observeMessages(sessionId).first()
        assertEquals(expected, reread.associate { it.id to AgentContentPreviewCodec.decode(it.content) })
        assertEquals("伏笔追踪", AgentContentPreviewCodec.decode(reread[1].content)!!.outlineItems.single().category)
    }

    @Test
    fun 同任务重复上游调用ID仍能保存三种预览且原样重试幂等() = runBlocking {
        val sessionId = sessions.createSession(bookId = bookId)
        val context = newContext(sessionId)
        val registry = AgentToolRegistry().apply { registerAll(tools.values.toList()) }
        val executionRecords = AgentToolExecutionRepository(db)
        val executor = AgentToolExecutor(registry, AgentToolValidator(), executionRecords, tasks)
        val bookBefore = db.bookDao().getById(bookId)
        val chaptersBefore = db.chapterDao().getByBook(bookId)
        val outlinesBefore = db.outlineDao().getByBook(bookId)
        val calls = listOf(
            AgentToolCallInfo("call_0", "preview_chapter_content", buildJsonObject {
                put("title", "本次正文")
                put("text", "正文首段。\n正文末段。")
            }.toString()),
            AgentToolCallInfo("call_0", "preview_outline", buildJsonObject {
                put("title", "本次大纲")
                put("itemsJson", Json.encodeToString(ListSerializer(AgentPreviewOutlineItem.serializer()), listOf(
                    AgentPreviewOutlineItem("STORY", "渡口重逢", "内容：主角在渡口找回同伴。")
                )))
            }.toString()),
            AgentToolCallInfo("call_0", "preview_synopsis", buildJsonObject {
                put("title", "本次梗概")
                put("text", "主角循旧信来到渡口，与同伴重逢。")
            }.toString())
        )
        val outcomes = calls.map { call ->
            executor.execute(context, call, nodeId = null).also {
                assertTrue(it.errorMessage, it.success)
                assertFalse(it.reused)
                assertEquals(call.name, it.toolName)
            }
        }
        val messages = sessions.getMessages(sessionId)
        assertEquals(3, messages.size)
        assertEquals(setOf(AgentContentPreviewType.CONTENT, AgentContentPreviewType.OUTLINE, AgentContentPreviewType.SYNOPSIS),
            messages.map { requireNotNull(AgentContentPreviewCodec.decode(it.content)).type }.toSet())
        assertEquals(3, outcomes.map { it.executionId }.distinct().size)
        assertEquals(3, executionRecords.executionsOfTask(context.taskId).size)
        val replyId = sessions.addMessage(sessionId, AgentMessageRole.ASSISTANT,
            AgentMessageKind.FINAL_ANSWER, "三份草稿已生成。", context.taskId)
        val conversation = sessions.getMessages(sessionId)
        assertEquals(messages.map { it.id }, agentPreviewsByReply(conversation,
            conversation.filter { it.kind == AgentMessageKind.FINAL_ANSWER }).getValue(replyId).map { it.messageId })

        val synopsisMessage = messages.single {
            AgentContentPreviewCodec.decode(it.content)?.type == AgentContentPreviewType.SYNOPSIS
        }
        val edited = requireNotNull(AgentContentPreviewCodec.decode(synopsisMessage.content)).copy(text = "用户编辑的梗概。")
        previews.update(sessionId, synopsisMessage.id, edited)
        calls.forEachIndexed { index, call ->
            val retry = executor.execute(context, call, nodeId = null)
            assertTrue(retry.success)
            assertTrue(retry.reused)
            assertEquals(outcomes[index].executionId, retry.executionId)
        }
        assertEquals(3, executionRecords.executionsOfTask(context.taskId).size)
        assertEquals(edited, AgentContentPreviewCodec.decode(requireNotNull(db.agentDao().getMessage(synopsisMessage.id)).content))

        val regenerated = calls.last().copy(arguments = buildJsonObject {
            put("title", "本次梗概")
            put("text", "重新生成的另一份梗概。")
        }.toString())
        val newOutcome = executor.execute(context, regenerated, nodeId = null)
        assertTrue(newOutcome.success)
        assertFalse(newOutcome.reused)
        assertEquals(4, sessions.getMessages(sessionId).count { it.kind == AgentMessageKind.CONTENT_PREVIEW })
        assertEquals(bookBefore, db.bookDao().getById(bookId))
        assertEquals(chaptersBefore, db.chapterDao().getByBook(bookId))
        assertEquals(outlinesBefore, db.outlineDao().getByBook(bookId))
    }

    @Test
    fun 多任务预览挂在各自最后回复且编辑触发Flow并保留其他任务和书籍() = runBlocking {
        val sessionId = sessions.createSession(bookId = bookId)
        val firstTask = newContext(sessionId)
        val generated = AgentContentPreview(AgentContentPreviewType.CONTENT, "独立正文", "生成的正文快照", chapterId,
            sourceContentHash = contentHash("书内原正文"))
        val firstPreviewId = generate("preview_chapter_content", firstTask, textArguments(generated))
        assertEquals(firstPreviewId, generate("preview_chapter_content", firstTask, textArguments(generated)))
        val firstReply = sessions.addMessage(
            sessionId, AgentMessageRole.ASSISTANT, AgentMessageKind.FINAL_ANSWER, "第一份已完成", firstTask.taskId
        )
        val secondChapterId = db.chapterDao().insert(
            Chapter(bookId = bookId, title = "第二章", content = "第二章原正文")
        )
        val secondTask = newContext(sessionId)
        val secondGenerated = generated.copy(title = "独立第二章正文", chapterId = secondChapterId)
        val secondPreviewId = generate(
            "preview_chapter_content", secondTask,
            textArguments(secondGenerated)
        )
        assertNotEquals(firstPreviewId, secondPreviewId)
        assertEquals(secondChapterId, AgentContentPreviewCodec.decode(
            requireNotNull(db.agentDao().getMessage(secondPreviewId)).content
        )!!.chapterId)
        val secondReply = sessions.addMessage(
            sessionId, AgentMessageRole.ASSISTANT, AgentMessageKind.FINAL_ANSWER, "第二份已完成", secondTask.taskId
        )
        val lastFirstReply = sessions.addMessage(
            sessionId, AgentMessageRole.ASSISTANT, AgentMessageKind.FINAL_ANSWER, "第一份补充回复", firstTask.taskId
        )
        val before = sessions.getMessages(sessionId)
        val bookBefore = db.bookDao().getById(bookId)
        val chapterBefore = db.chapterDao().getById(chapterId)
        val outlineBefore = db.outlineDao().getById(outlineId)
        val edited = generated.copy(title = "手动编辑后的正文", text = "重新打开后要看到的编辑文本。\n第二段。")
        val emission = async(start = CoroutineStart.UNDISPATCHED) {
            withTimeout(10_000) {
                sessions.observeMessages(sessionId).first { messages ->
                    messages.any { it.id == firstPreviewId && AgentContentPreviewCodec.decode(it.content) == edited }
                }
            }
        }

        previews.update(sessionId, firstPreviewId, edited)
        val emitted = emission.await()
        val reread = AgentSessionRepository(db).observeMessages(sessionId).first()
        assertEquals(emitted, reread)
        assertEquals(before.filter { it.id != firstPreviewId }, reread.filter { it.id != firstPreviewId })
        assertEquals(edited, AgentContentPreviewCodec.decode(reread.single { it.id == firstPreviewId }.content))
        assertEquals(secondGenerated.copy(sourceContentHash = contentHash("第二章原正文")),
            AgentContentPreviewCodec.decode(reread.single { it.id == secondPreviewId }.content))
        val replies = reread.filter { it.kind == AgentMessageKind.FINAL_ANSWER }
        val placement = agentPreviewsByReply(reread, replies)
        assertFalse(placement.containsKey(firstReply))
        assertEquals(listOf(firstPreviewId), placement.getValue(lastFirstReply).map { it.messageId })
        assertEquals(listOf(secondPreviewId), placement.getValue(secondReply).map { it.messageId })
        assertEquals(edited, placement.getValue(lastFirstReply).single().preview)
        assertEquals(bookBefore, db.bookDao().getById(bookId))
        assertEquals(chapterBefore, db.chapterDao().getById(chapterId))
        assertEquals(outlineBefore, db.outlineDao().getById(outlineId))

        sessions.deleteMessage(firstReply)
        val afterDeletingOldReply = sessions.getMessages(sessionId)
        assertEquals(edited, AgentContentPreviewCodec.decode(afterDeletingOldReply.single { it.id == firstPreviewId }.content))
        assertEquals(listOf(firstPreviewId), agentPreviewsByReply(afterDeletingOldReply,
            afterDeletingOldReply.filter { it.kind == AgentMessageKind.FINAL_ANSWER })
            .getValue(lastFirstReply).map { it.messageId })
        sessions.deleteMessage(lastFirstReply)
        val afterDeletingLastReply = sessions.getMessages(sessionId)
        assertFalse(afterDeletingLastReply.any { it.id == firstPreviewId })
        assertTrue(afterDeletingLastReply.any { it.id == secondPreviewId })
        assertTrue(afterDeletingLastReply.any { it.id == secondReply })
    }
}
