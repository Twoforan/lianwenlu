package com.lianwenqi.app.agent.preview

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.agent.data.AgentSessionRepository
import com.lianwenqi.app.agent.data.AgentTaskRepository
import com.lianwenqi.app.agent.data.entity.AgentMessageKind
import com.lianwenqi.app.agent.data.entity.AgentMessageRole
import com.lianwenqi.app.agent.data.entity.AgentTaskStatus
import com.lianwenqi.app.agent.tool.AgentExecutionContext
import com.lianwenqi.app.data.AppDatabase
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.Chapter
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** 使用独立磁盘数据库验证预览事务；不访问应用的正式数据库。 */
@RunWith(AndroidJUnit4::class)
class AgentPreviewRepositoryTest {
    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var sessions: AgentSessionRepository
    private lateinit var tasks: AgentTaskRepository
    private lateinit var previews: AgentPreviewRepository
    private val databaseName = "agent-preview-repository-${UUID.randomUUID()}.db"

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        openDatabase()
    }

    @After
    fun tearDown() {
        if (::db.isInitialized) db.close()
        if (::context.isInitialized) context.deleteDatabase(databaseName)
    }

    private fun openDatabase() {
        db = Room.databaseBuilder(context, AppDatabase::class.java, databaseName)
            .allowMainThreadQueries()
            .build()
        sessions = AgentSessionRepository(db)
        tasks = AgentTaskRepository(db)
        previews = AgentPreviewRepository(db)
    }

    private fun reopenDatabase() {
        db.close()
        openDatabase()
    }

    private suspend fun newContext(sessionId: Long): AgentExecutionContext = AgentExecutionContext(
        sessionId = sessionId,
        taskId = tasks.createTask(sessionId, "生成独立草稿"),
        runId = 1L,
        bookId = null
    )

    private data class GeneratedFixture(
        val bookId: Long,
        val chapter: Chapter,
        val sessionId: Long,
        val taskId: Long,
        val execution: AgentExecutionContext
    )

    private suspend fun generatedFixture(
        title: String = "原章节标题",
        summary: String = "既有梗概",
        content: String = "旧正文",
        lastCursor: Int = 27
    ): GeneratedFixture {
        val bookId = db.bookDao().insert(Book(title = "正文事务测试书"))
        val chapterId = db.chapterDao().insert(
            Chapter(
                bookId = bookId,
                title = title,
                summary = summary,
                content = content,
                lastCursor = lastCursor
            )
        )
        val chapter = requireNotNull(db.chapterDao().getById(chapterId))
        val sessionId = sessions.createSession(bookId = bookId, title = "正文事务测试会话")
        val taskId = tasks.createTask(sessionId, "保存生成正文")
        db.agentTaskDao().updateTask(
            requireNotNull(db.agentTaskDao().getTask(taskId)).copy(status = AgentTaskStatus.RUNNING)
        )
        return GeneratedFixture(
            bookId = bookId,
            chapter = chapter,
            sessionId = sessionId,
            taskId = taskId,
            execution = AgentExecutionContext(
                sessionId = sessionId,
                taskId = taskId,
                runId = 1L,
                bookId = bookId
            )
        )
    }

    private suspend fun updateTask(
        taskId: Long,
        status: String = AgentTaskStatus.RUNNING,
        pauseRequested: Boolean = false,
        cancelRequested: Boolean = false,
        currentNodeId: Long? = null
    ) {
        db.agentTaskDao().updateTask(
            requireNotNull(db.agentTaskDao().getTask(taskId)).copy(
                status = status,
                pauseRequested = pauseRequested,
                cancelRequested = cancelRequested,
                currentNodeId = currentNodeId
            )
        )
    }

    private suspend fun expectRejected(action: suspend () -> Unit) {
        try {
            action()
            fail("非法预览操作应抛出 IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
            // require 校验应在事务提交前拒绝操作。
        }
    }

    @Test
    fun 同任务重复保存幂等且磁盘重开保留完整预览和任务关联() = runBlocking {
        val sessionId = sessions.createSession()
        val execution = newContext(sessionId)
        val generated = AgentContentPreview(
            type = AgentContentPreviewType.CONTENT,
            title = "第三章：雨夜",
            text = "  雨落在旧城。\n\n第二段保留缩进、引号\"与末尾空格。  ",
            chapterId = 17L
        )
        val messageId = previews.create(execution, generated)
        assertEquals(messageId, previews.create(execution, generated))
        assertEquals(messageId, previews.create(execution.copy(runId = 2L), generated))
        val before = sessions.getMessages(sessionId).single()
        assertEquals(AgentMessageKind.CONTENT_PREVIEW, before.kind)
        assertEquals(AgentMessageRole.ASSISTANT, before.role)
        assertEquals(execution.taskId, before.taskId)
        assertEquals(generated, AgentContentPreviewCodec.decode(before.content))
        assertTrue(sessions.getSession(sessionId)!!.lastMessageAt > 0L)

        reopenDatabase()

        assertEquals(listOf(before), sessions.getMessages(sessionId))
        assertEquals(messageId, previews.create(execution.copy(runId = 3L), generated))
        val nextTask = newContext(sessionId)
        val nextId = previews.create(nextTask, generated)
        assertNotEquals(messageId, nextId)
        val messages = sessions.getMessages(sessionId)
        assertEquals(listOf(execution.taskId, nextTask.taskId), messages.map { it.taskId })
        assertEquals(listOf(0L, 1L), messages.map { it.sequence })
    }

    @Test
    fun 跨会话创建和编辑均拒绝且双方消息保持原样() = runBlocking {
        val firstSession = sessions.createSession()
        val secondSession = sessions.createSession()
        val execution = newContext(firstSession)
        val generated = AgentContentPreview(AgentContentPreviewType.SYNOPSIS, "梗概草稿", "原始梗概")
        val messageId = previews.create(execution, generated)
        val firstBefore = sessions.getMessages(firstSession)
        val secondBefore = sessions.getMessages(secondSession)

        expectRejected {
            previews.create(execution.copy(sessionId = secondSession), generated)
        }
        expectRejected {
            previews.update(secondSession, messageId, generated.copy(text = "越权修改"))
        }

        assertEquals(firstBefore, sessions.getMessages(firstSession))
        assertEquals(secondBefore, sessions.getMessages(secondSession))
        assertEquals(generated, AgentContentPreviewCodec.decode(db.agentDao().getMessage(messageId)!!.content))
    }

    @Test
    fun 编辑重开可重读且不能把普通回复或预览类型改成其他类型() = runBlocking {
        val sessionId = sessions.createSession()
        val execution = newContext(sessionId)
        val generated = AgentContentPreview(AgentContentPreviewType.CONTENT, "正文草稿", "生成时正文")
        val messageId = previews.create(execution, generated)
        val replyId = sessions.addMessage(
            sessionId = sessionId,
            role = AgentMessageRole.ASSISTANT,
            kind = AgentMessageKind.FINAL_ANSWER,
            content = "草稿已准备好。",
            taskId = execution.taskId
        )
        val originalReply = db.agentDao().getMessage(replyId)
        val originalMessage = db.agentDao().getMessage(messageId)!!
        val lastMessageAt = sessions.getSession(sessionId)!!.lastMessageAt
        val edited = generated.copy(title = "修改后的标题", text = "手动修改第一段。\n第二段完整保留。")

        previews.update(sessionId, messageId, edited)
        expectRejected { previews.update(sessionId, replyId, edited) }
        expectRejected {
            previews.update(sessionId, messageId, edited.copy(type = AgentContentPreviewType.SYNOPSIS))
        }
        reopenDatabase()

        val reloaded = db.agentDao().getMessage(messageId)!!
        assertEquals(originalMessage.copy(content = AgentContentPreviewCodec.encode(edited)), reloaded)
        assertEquals(edited, AgentContentPreviewCodec.decode(reloaded.content))
        assertEquals(originalReply, db.agentDao().getMessage(replyId))
        assertEquals(lastMessageAt, sessions.getSession(sessionId)!!.lastMessageAt)
        assertEquals(2, sessions.getMessages(sessionId).size)
    }

    @Test
    fun 生成成功时完整正文与CONTENT_PREVIEW同事务写入且保留标题梗概光标() = runBlocking {
        val fixture = generatedFixture()
        val generatedText = "  生成正文第一段。\n\n第二段保留完整换行和引号\"。  "
        val result = previews.saveGeneratedContent(fixture.execution, fixture.chapter, generatedText)

        assertTrue(result.written)
        assertNotNull(result.previewMessageId)
        val saved = requireNotNull(db.chapterDao().getById(fixture.chapter.id))
        assertEquals(generatedText, saved.content)
        assertEquals(fixture.chapter.title, saved.title)
        assertEquals(fixture.chapter.summary, saved.summary)
        assertEquals(fixture.chapter.lastCursor, saved.lastCursor)
        val message = requireNotNull(db.agentDao().getMessage(result.previewMessageId!!))
        assertEquals(AgentMessageKind.CONTENT_PREVIEW, message.kind)
        assertEquals(fixture.taskId, message.taskId)
        assertEquals(
            AgentContentPreview(
                type = AgentContentPreviewType.CONTENT,
                title = fixture.chapter.title,
                text = generatedText,
                chapterId = fixture.chapter.id
            ),
            AgentContentPreviewCodec.decode(message.content)
        )
    }

    @Test
    fun 生成期间正文变更不覆盖且不创建预览() = runBlocking {
        val fixture = generatedFixture()
        val edited = fixture.chapter.copy(content = "作者在生成期间编辑的新正文")
        db.chapterDao().update(edited)

        val result = previews.saveGeneratedContent(fixture.execution, fixture.chapter, "模型返回的旧正文")

        assertFalse(result.written)
        assertTrue(result.conflict)
        assertEquals(edited, db.chapterDao().getById(fixture.chapter.id))
        assertTrue(sessions.getMessages(fixture.sessionId).isEmpty())
    }

    @Test
    fun 取消暂停跨书跨会话和节点归属变化均拒绝正文写入() = runBlocking {
        val fixture = generatedFixture()
        val originalChapter = fixture.chapter
        val generated = "不应写入的正文"

        updateTask(fixture.taskId, cancelRequested = true)
        var result = previews.saveGeneratedContent(fixture.execution, originalChapter, generated)
        assertFalse(result.written)
        updateTask(fixture.taskId, pauseRequested = true)
        result = previews.saveGeneratedContent(fixture.execution, originalChapter, generated)
        assertFalse(result.written)
        updateTask(fixture.taskId, status = AgentTaskStatus.PAUSED)
        result = previews.saveGeneratedContent(fixture.execution, originalChapter, generated)
        assertFalse(result.written)
        updateTask(fixture.taskId, currentNodeId = 7L)
        result = previews.saveGeneratedContent(fixture.execution.copy(nodeId = 8L), originalChapter, generated)
        assertFalse(result.written)

        updateTask(fixture.taskId)
        val otherBookId = db.bookDao().insert(Book(title = "另一本文本"))
        val otherChapterId = db.chapterDao().insert(
            Chapter(bookId = otherBookId, title = "另一章", content = originalChapter.content)
        )
        result = previews.saveGeneratedContent(
            fixture.execution,
            requireNotNull(db.chapterDao().getById(otherChapterId)),
            generated
        )
        assertFalse(result.written)
        result = previews.saveGeneratedContent(
            fixture.execution.copy(bookId = otherBookId),
            originalChapter,
            generated
        )
        assertFalse(result.written)
        val otherSessionId = sessions.createSession(bookId = fixture.bookId)
        result = previews.saveGeneratedContent(
            fixture.execution.copy(sessionId = otherSessionId),
            originalChapter,
            generated
        )
        assertFalse(result.written)

        assertEquals(originalChapter, db.chapterDao().getById(originalChapter.id))
        assertTrue(sessions.getMessages(fixture.sessionId).isEmpty())
    }

    @Test
    fun 预览超长或非法时正文和消息事务回滚() = runBlocking {
        val fixture = generatedFixture()
        val before = fixture.chapter
        expectRejected {
            previews.saveGeneratedContent(
                fixture.execution,
                before,
                "x".repeat(AgentContentPreviewCodec.MAX_TEXT_CHARS + 1)
            )
        }
        assertEquals(before, db.chapterDao().getById(before.id))
        assertTrue(sessions.getMessages(fixture.sessionId).isEmpty())

        val invalid = before.copy(title = "")
        db.chapterDao().update(invalid)
        expectRejected {
            previews.saveGeneratedContent(fixture.execution, before, "有效正文")
        }
        assertEquals(invalid, db.chapterDao().getById(before.id))
        assertTrue(sessions.getMessages(fixture.sessionId).isEmpty())
    }

    @Test
    fun readerTarget正常且旧无chapterId不同book正文不一致均拒绝并且无写入() = runBlocking {
        val fixture = generatedFixture(content = "正文快照")
        val valid = AgentContentPreview(
            AgentContentPreviewType.CONTENT,
            "已保存正文",
            "正文快照",
            fixture.chapter.id
        )
        val validMessageId = previews.create(fixture.execution, valid)
        val chapterBefore = requireNotNull(db.chapterDao().getById(fixture.chapter.id))
        val messagesBefore = sessions.getMessages(fixture.sessionId)

        assertEquals(
            AgentPreviewReaderTarget(fixture.bookId, fixture.chapter.id),
            previews.readerTarget(fixture.sessionId, validMessageId)
        )
        assertEquals(chapterBefore, db.chapterDao().getById(fixture.chapter.id))
        assertEquals(messagesBefore, sessions.getMessages(fixture.sessionId))

        val legacyId = previews.create(
            fixture.execution,
            valid.copy(title = "旧历史草稿", chapterId = null)
        )
        expectRejected { previews.readerTarget(fixture.sessionId, legacyId) }
        assertEquals(chapterBefore, db.chapterDao().getById(fixture.chapter.id))

        val otherBookId = db.bookDao().insert(Book(title = "不属于会话的书"))
        val otherChapterId = db.chapterDao().insert(
            Chapter(bookId = otherBookId, title = "另一章", content = "正文快照")
        )
        val otherBookIdMessage = previews.create(
            fixture.execution,
            valid.copy(title = "跨书正文", chapterId = otherChapterId)
        )
        expectRejected { previews.readerTarget(fixture.sessionId, otherBookIdMessage) }
        assertEquals(chapterBefore, db.chapterDao().getById(fixture.chapter.id))

        db.chapterDao().updateContent(fixture.chapter.id, "章节已被修改", System.currentTimeMillis())
        expectRejected { previews.readerTarget(fixture.sessionId, validMessageId) }
        assertEquals("章节已被修改", db.chapterDao().getById(fixture.chapter.id)!!.content)
        assertEquals(messagesBefore.size + 2, sessions.getMessages(fixture.sessionId).size)
    }
}
