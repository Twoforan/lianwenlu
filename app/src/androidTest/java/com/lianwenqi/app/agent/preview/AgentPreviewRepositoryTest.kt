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
import com.lianwenqi.app.data.GeneratedContentWriteMode
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.Volume
import com.lianwenqi.app.util.TextTool
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
    private val emptyContentHash = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"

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
    fun clearSynopsisPreviewEmptiesOnlyTheOwnedChapterSummary() = runBlocking {
        val fixture = generatedFixture(summary = "已有章节梗概", content = "正文必须保留")
        val preview = AgentContentPreview(
            type = AgentContentPreviewType.SYNOPSIS,
            title = "生成的梗概草稿",
            text = "可继续写入的梗概预览",
            chapterId = fixture.chapter.id
        )
        val messageId = previews.create(fixture.execution, preview)

        assertEquals("《正文事务测试书》·原章节标题", previews.synopsisChapterLabel(fixture.sessionId, messageId))
        previews.clearChapterSynopsis(fixture.sessionId, messageId)

        val cleared = requireNotNull(db.chapterDao().getById(fixture.chapter.id))
        assertEquals("", cleared.summary)
        assertEquals("正文必须保留", cleared.content)
        assertEquals(preview, AgentContentPreviewCodec.decode(
            requireNotNull(db.agentDao().getMessage(messageId)).content
        ))
    }

    @Test
    fun writeSynopsisPreviewUpdatesSummaryAndSavesEditedDraftWithoutTouchingBody() = runBlocking {
        val fixture = generatedFixture(summary = "旧梗概", content = "已有正文", lastCursor = 4)
        val preview = AgentContentPreview(
            type = AgentContentPreviewType.SYNOPSIS,
            title = "章节梗概草稿",
            text = "初稿梗概",
            chapterId = fixture.chapter.id
        )
        val messageId = previews.create(fixture.execution, preview)
        val edited = preview.copy(text = "编辑后的梗概")

        previews.writeChapterSynopsis(fixture.sessionId, messageId, edited)

        val saved = requireNotNull(db.chapterDao().getById(fixture.chapter.id))
        assertEquals("编辑后的梗概", saved.summary)
        assertEquals("已有正文", saved.content)
        assertEquals(4, saved.lastCursor)
        assertEquals(edited, AgentContentPreviewCodec.decode(
            requireNotNull(db.agentDao().getMessage(messageId)).content
        ))
    }

    @Test
    fun synopsisDeletionRejectsChapterFromAnotherBook() = runBlocking {
        val fixture = generatedFixture(summary = "自己的梗概")
        val otherBookId = db.bookDao().insert(Book(title = "其他作品"))
        val otherChapterId = db.chapterDao().insert(
            Chapter(bookId = otherBookId, title = "其他章节", summary = "不可清空")
        )
        val foreignPreview = AgentContentPreview(
            type = AgentContentPreviewType.SYNOPSIS,
            title = "外部梗概预览",
            text = "预览文字",
            chapterId = otherChapterId
        )
        val messageId = previews.create(fixture.execution, foreignPreview)

        expectRejected { previews.clearChapterSynopsis(fixture.sessionId, messageId) }
        assertEquals("不可清空", db.chapterDao().getById(otherChapterId)?.summary)
        assertEquals("自己的梗概", db.chapterDao().getById(fixture.chapter.id)?.summary)
    }

    @Test
    fun clearContentPreviewEmptiesOnlyTargetContentAndPreservesDraftSynopsisAndTask() = runBlocking {
        val fixture = generatedFixture(summary = "章节梗概必须保留", content = "最初正文", lastCursor = 9)
        val otherChapterId = db.chapterDao().insert(
            Chapter(bookId = fixture.bookId, title = "同书其他章节", summary = "其他梗概", content = "其他正文")
        )
        val otherBookId = db.bookDao().insert(Book(title = "其他书籍"))
        val foreignChapterId = db.chapterDao().insert(
            Chapter(bookId = otherBookId, title = "其他书章节", summary = "跨书梗概", content = "跨书正文")
        )
        val messageId = previews.createGeneratedContentPreview(fixture.execution, fixture.chapter, "本次生成正文草稿")
        val original = previews.readerTarget(fixture.sessionId, messageId).preview
        val draft = original.copy(title = "用户编辑后的草稿标题", text = "用户保留的正文草稿")
        previews.update(fixture.sessionId, messageId, draft)
        val synopsisId = previews.create(
            fixture.execution,
            AgentContentPreview(AgentContentPreviewType.SYNOPSIS, "梗概草稿", "梗概草稿也必须保留", fixture.chapter.id)
        )
        // 明确删除的是点击时的已保存正文，即使生成基线已过期也允许清空。
        db.chapterDao().updateContent(fixture.chapter.id, "作者在生成之后修改的已保存正文", 1234L)
        val chapterBefore = requireNotNull(db.chapterDao().getById(fixture.chapter.id))
        val otherBefore = db.chapterDao().getById(otherChapterId)
        val foreignBefore = db.chapterDao().getById(foreignChapterId)
        val messageBefore = requireNotNull(db.agentDao().getMessage(messageId))
        val synopsisBefore = db.agentDao().getMessage(synopsisId)
        val taskBefore = db.agentTaskDao().getTask(fixture.taskId)
        val sessionBefore = sessions.getSession(fixture.sessionId)
        val bookBefore = db.bookDao().getById(fixture.bookId)
        val messagesBefore = sessions.getMessages(fixture.sessionId)
        assertTrue(TextTool.countWords(chapterBefore.content) > 0)

        previews.clearChapterContent(fixture.sessionId, messageId)
        reopenDatabase()

        val cleared = requireNotNull(db.chapterDao().getById(fixture.chapter.id))
        assertEquals(chapterBefore.copy(content = "", updatedAt = cleared.updatedAt), cleared)
        assertEquals(0, TextTool.countWords(cleared.content))
        assertEquals(0, cleared.content.length)
        assertEquals(otherBefore, db.chapterDao().getById(otherChapterId))
        assertEquals(foreignBefore, db.chapterDao().getById(foreignChapterId))
        val refreshed = draft.copy(sourceContentHash = emptyContentHash)
        val refreshedMessage = messageBefore.copy(content = AgentContentPreviewCodec.encode(refreshed))
        assertEquals(refreshedMessage, db.agentDao().getMessage(messageId))
        assertEquals(synopsisBefore, db.agentDao().getMessage(synopsisId))
        assertEquals(taskBefore, db.agentTaskDao().getTask(fixture.taskId))
        assertEquals(sessionBefore, sessions.getSession(fixture.sessionId))
        assertEquals(bookBefore, db.bookDao().getById(fixture.bookId))
        assertEquals(messagesBefore.map { if (it.id == messageId) refreshedMessage else it }, sessions.getMessages(fixture.sessionId))

        previews.clearChapterContent(fixture.sessionId, messageId)
        assertEquals(cleared, db.chapterDao().getById(fixture.chapter.id))
        assertEquals(refreshedMessage, db.agentDao().getMessage(messageId))
    }

    @Test
    fun contentDraftCanBeRewrittenAfterClearAndStillRejectsConcurrentChanges() = runBlocking {
        val fixture = generatedFixture()
        val messageId = previews.createGeneratedContentPreview(fixture.execution, fixture.chapter, "可重新写入的正文草稿")
        val generated = previews.readerTarget(fixture.sessionId, messageId).preview
        previews.writeContentDraft(fixture.sessionId, messageId, generated)
        val written = previews.readerTarget(fixture.sessionId, messageId).preview

        previews.clearChapterContent(fixture.sessionId, messageId)
        val refreshed = previews.readerTarget(fixture.sessionId, messageId).preview
        assertEquals(written.copy(sourceContentHash = emptyContentHash), refreshed)
        expectRejected { previews.writeContentDraft(fixture.sessionId, messageId, written) }
        assertEquals("", db.chapterDao().getById(fixture.chapter.id)?.content)
        previews.writeContentDraft(fixture.sessionId, messageId, refreshed)
        val rewritten = requireNotNull(db.chapterDao().getById(fixture.chapter.id))
        assertEquals(generated.text, rewritten.content)
        assertEquals(fixture.chapter.summary, rewritten.summary)
        assertTrue(TextTool.countWords(rewritten.content) > 0)

        previews.clearChapterContent(fixture.sessionId, messageId)
        val retry = previews.readerTarget(fixture.sessionId, messageId).preview
        val messageBefore = db.agentDao().getMessage(messageId)
        db.chapterDao().updateContent(fixture.chapter.id, "清空之后另一编辑器保存的新正文", 2345L)
        val concurrentChapter = db.chapterDao().getById(fixture.chapter.id)
        expectRejected { previews.writeContentDraft(fixture.sessionId, messageId, retry) }
        assertEquals(concurrentChapter, db.chapterDao().getById(fixture.chapter.id))
        assertEquals(messageBefore, db.agentDao().getMessage(messageId))
    }

    @Test
    fun clearContentPreviewAcceptsLegacyDraftAndAlreadyEmptyChapterIdempotently() = runBlocking {
        val fixture = generatedFixture(content = "")
        val messageId = previews.createGeneratedContentPreview(fixture.execution, fixture.chapter, "历史正文草稿")
        val legacy = previews.readerTarget(fixture.sessionId, messageId).preview.copy(sourceContentHash = null)
        db.agentDao().updateMessageContent(messageId, AgentContentPreviewCodec.encode(legacy))
        val taskBefore = db.agentTaskDao().getTask(fixture.taskId)

        previews.clearChapterContent(fixture.sessionId, messageId)
        val refreshedMessage = db.agentDao().getMessage(messageId)
        assertEquals(legacy.copy(sourceContentHash = emptyContentHash), previews.readerTarget(fixture.sessionId, messageId).preview)
        assertEquals(fixture.chapter, db.chapterDao().getById(fixture.chapter.id))
        previews.clearChapterContent(fixture.sessionId, messageId)
        assertEquals(refreshedMessage, db.agentDao().getMessage(messageId))
        assertEquals(fixture.chapter, db.chapterDao().getById(fixture.chapter.id))
        assertEquals(taskBefore, db.agentTaskDao().getTask(fixture.taskId))

        previews.writeContentDraft(fixture.sessionId, messageId, previews.readerTarget(fixture.sessionId, messageId).preview)
        assertEquals(legacy.text, db.chapterDao().getById(fixture.chapter.id)?.content)
    }

    @Test
    fun clearContentPreviewRejectsOtherSessionAndOtherBookWithoutChangingEitherChapter() = runBlocking {
        val fixture = generatedFixture()
        val messageId = previews.createGeneratedContentPreview(fixture.execution, fixture.chapter, "本会话草稿")
        val draft = previews.readerTarget(fixture.sessionId, messageId).preview
        val otherSessionId = sessions.createSession(bookId = fixture.bookId)
        val ownMessage = db.agentDao().getMessage(messageId)
        expectRejected { previews.clearChapterContent(otherSessionId, messageId) }
        assertNull(previews.contentChapterLabel(otherSessionId, messageId))
        assertEquals(ownMessage, db.agentDao().getMessage(messageId))
        assertEquals(fixture.chapter, db.chapterDao().getById(fixture.chapter.id))
        assertTrue(sessions.getMessages(otherSessionId).isEmpty())

        val otherBookId = db.bookDao().insert(Book(title = "其他作品"))
        val otherChapterId = db.chapterDao().insert(
            Chapter(bookId = otherBookId, title = "不可越权清空", summary = "其他梗概", content = "其他正文")
        )
        val otherChapter = db.chapterDao().getById(otherChapterId)
        // 绕过 create 的前置保护，验证清空接口自身在真实事务中拒绝损坏的跨书绑定。
        db.agentDao().updateMessageContent(messageId, AgentContentPreviewCodec.encode(draft.copy(chapterId = otherChapterId)))
        val foreignMessage = db.agentDao().getMessage(messageId)
        expectRejected { previews.clearChapterContent(fixture.sessionId, messageId) }
        assertNull(previews.contentChapterLabel(fixture.sessionId, messageId))
        assertEquals(foreignMessage, db.agentDao().getMessage(messageId))
        assertEquals(otherChapter, db.chapterDao().getById(otherChapterId))
        assertEquals(fixture.chapter, db.chapterDao().getById(fixture.chapter.id))

        db.agentDao().updateMessageContent(messageId, AgentContentPreviewCodec.encode(draft))
        for (bookId in listOf(otherBookId, null, Long.MAX_VALUE)) {
            db.agentDao().bindBook(fixture.sessionId, bookId, 3456L)
            val sessionBefore = sessions.getSession(fixture.sessionId)
            expectRejected { previews.clearChapterContent(fixture.sessionId, messageId) }
            assertEquals(sessionBefore, sessions.getSession(fixture.sessionId))
            assertEquals(fixture.chapter, db.chapterDao().getById(fixture.chapter.id))
            assertEquals(otherChapter, db.chapterDao().getById(otherChapterId))
            assertEquals(ownMessage, db.agentDao().getMessage(messageId))
        }
    }

    @Test
    fun clearContentPreviewRejectsInvalidRoleKindTaskTypeAndChapter() = runBlocking {
        val fixture = generatedFixture()
        val messageId = previews.createGeneratedContentPreview(fixture.execution, fixture.chapter, "原始正文草稿")
        val originalMessage = requireNotNull(db.agentDao().getMessage(messageId))
        val draft = previews.readerTarget(fixture.sessionId, messageId).preview
        val otherSessionId = sessions.createSession(bookId = fixture.bookId)
        val otherTaskId = tasks.createTask(otherSessionId, "其他会话任务")
        val invalidMessages = listOf(
            originalMessage.copy(taskId = null),
            originalMessage.copy(taskId = Long.MAX_VALUE),
            originalMessage.copy(taskId = otherTaskId),
            originalMessage.copy(role = AgentMessageRole.USER),
            originalMessage.copy(kind = AgentMessageKind.FINAL_ANSWER),
            originalMessage.copy(content = AgentContentPreviewCodec.encode(
                draft.copy(type = AgentContentPreviewType.SYNOPSIS, sourceContentHash = null)
            )),
            originalMessage.copy(content = AgentContentPreviewCodec.encode(
                draft.copy(chapterId = null, sourceContentHash = null)
            )),
            originalMessage.copy(content = AgentContentPreviewCodec.encode(draft.copy(chapterId = Long.MAX_VALUE))),
            originalMessage.copy(content = "损坏的预览数据")
        )
        val taskBefore = db.agentTaskDao().getTask(fixture.taskId)
        val otherTaskBefore = db.agentTaskDao().getTask(otherTaskId)
        for (invalid in invalidMessages) {
            val invalidId = db.agentDao().insertMessage(
                invalid.copy(id = 0, sequence = db.agentDao().maxSequence(fixture.sessionId) + 1)
            )
            val messagesBefore = sessions.getMessages(fixture.sessionId)
            expectRejected { previews.clearChapterContent(fixture.sessionId, invalidId) }
            assertEquals(fixture.chapter, db.chapterDao().getById(fixture.chapter.id))
            assertEquals(messagesBefore, sessions.getMessages(fixture.sessionId))
        }
        expectRejected { previews.clearChapterContent(Long.MAX_VALUE, messageId) }
        expectRejected { previews.clearChapterContent(fixture.sessionId, Long.MAX_VALUE) }
        expectRejected { previews.clearChapterContent(0, messageId) }
        assertEquals(originalMessage, db.agentDao().getMessage(messageId))
        assertEquals(taskBefore, db.agentTaskDao().getTask(fixture.taskId))
        assertEquals(otherTaskBefore, db.agentTaskDao().getTask(otherTaskId))
    }

    @Test
    fun clearContentPreviewRollsBackWhenSessionChangesBeforeOrAfterEitherWrite() = runBlocking {
        val fixture = generatedFixture(content = "需要事务回滚的正文", summary = "保留的梗概")
        val messageId = previews.createGeneratedContentPreview(fixture.execution, fixture.chapter, "保留的生成草稿")
        val messagesBefore = sessions.getMessages(fixture.sessionId)
        val taskBefore = db.agentTaskDao().getTask(fixture.taskId)
        val sessionBefore = sessions.getSession(fixture.sessionId)
        for (successfulChecks in 0..2) {
            var checks = 0
            expectRejected {
                previews.clearChapterContent(fixture.sessionId, messageId) { ++checks <= successfulChecks }
            }
            assertEquals(successfulChecks + 1, checks)
            assertEquals(fixture.chapter, db.chapterDao().getById(fixture.chapter.id))
            assertEquals(messagesBefore, sessions.getMessages(fixture.sessionId))
            assertEquals(taskBefore, db.agentTaskDao().getTask(fixture.taskId))
            assertEquals(sessionBefore, sessions.getSession(fixture.sessionId))
        }
        reopenDatabase()
        assertEquals(fixture.chapter, db.chapterDao().getById(fixture.chapter.id))
        assertEquals(messagesBefore, sessions.getMessages(fixture.sessionId))
        assertEquals(taskBefore, db.agentTaskDao().getTask(fixture.taskId))
        assertEquals(sessionBefore, sessions.getSession(fixture.sessionId))
    }

    @Test
    fun contentChapterLabelUsesBookVolumeAndChapterAndKeepsSynopsisInterface() = runBlocking {
        val fixture = generatedFixture(title = "真实章节名")
        val volumeId = db.volumeDao().insert(Volume(bookId = fixture.bookId, title = "真实卷名"))
        val chapter = fixture.chapter.copy(volumeId = volumeId)
        db.chapterDao().update(chapter)
        val messageId = previews.create(
            fixture.execution,
            AgentContentPreview(AgentContentPreviewType.CONTENT, "独立草稿标题", "草稿正文", chapter.id)
        )
        val synopsisId = previews.create(
            fixture.execution,
            AgentContentPreview(AgentContentPreviewType.SYNOPSIS, "梗概标题", "梗概草稿", chapter.id)
        )
        val expected = "《正文事务测试书》·真实卷名·真实章节名"
        assertEquals(expected, previews.contentChapterLabel(fixture.sessionId, messageId))
        assertEquals(expected, previews.synopsisChapterLabel(fixture.sessionId, synopsisId))
        assertNull(previews.contentChapterLabel(fixture.sessionId, synopsisId))
        assertNull(previews.synopsisChapterLabel(fixture.sessionId, messageId))
        assertNull(previews.contentChapterLabel(0, messageId))
        assertNull(previews.contentChapterLabel(fixture.sessionId, Long.MAX_VALUE))
        val legacyId = previews.create(
            fixture.execution,
            AgentContentPreview(AgentContentPreviewType.CONTENT, "未绑定历史草稿", "正文草稿")
        )
        assertNull(previews.contentChapterLabel(fixture.sessionId, legacyId))

        db.chapterDao().update(chapter.copy(volumeId = null))
        assertEquals("《正文事务测试书》·真实章节名", previews.contentChapterLabel(fixture.sessionId, messageId))
        val foreignBookId = db.bookDao().insert(Book(title = "外部书籍"))
        val foreignVolumeId = db.volumeDao().insert(Volume(bookId = foreignBookId, title = "不可串书的卷名"))
        db.chapterDao().update(chapter.copy(volumeId = foreignVolumeId))
        assertEquals("《正文事务测试书》·真实章节名", previews.contentChapterLabel(fixture.sessionId, messageId))
    }

    @Test
    fun readerTargetFromMainThreadPreservesCallerThreadAndChapter() = runBlocking {
        val fixture = generatedFixture()
        val draft = AgentContentPreview(AgentContentPreviewType.CONTENT, "主线程预览测试", "仅草稿正文", fixture.chapter.id)
        val messageId = previews.create(fixture.execution, draft)
        withContext(Dispatchers.Main.immediate) {
            assertEquals(android.os.Looper.getMainLooper(), android.os.Looper.myLooper())
            val target = previews.readerTarget(fixture.sessionId, messageId)
            assertEquals(android.os.Looper.getMainLooper(), android.os.Looper.myLooper())
            assertEquals(fixture.bookId, target.bookId)
            assertEquals(fixture.chapter.id, target.chapterId)
            assertEquals(draft.text, target.preview.text)
        }
        assertEquals(fixture.chapter, db.chapterDao().getById(fixture.chapter.id))
    }

    @Test
    fun 同任务重复保存幂等且磁盘重开保留完整预览和任务关联() = runBlocking {
        val sessionId = sessions.createSession()
        val execution = newContext(sessionId)
        val generated = AgentContentPreview(
            type = AgentContentPreviewType.CONTENT,
            title = "第三章：雨夜",
            text = "  雨落在旧城。\n\n第二段保留缩进、引号\"与末尾空格。  ",
            chapterId = null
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
    fun 生成成功只保存完整草稿且章节标题梗概光标和正文均不变() = runBlocking {
        val fixture = generatedFixture()
        val generatedText = "  生成正文第一段。\n\n第二段保留完整换行和引号\"。  "
        val messageId = previews.createGeneratedContentPreview(fixture.execution, fixture.chapter, generatedText)

        val saved = requireNotNull(db.chapterDao().getById(fixture.chapter.id))
        assertEquals(fixture.chapter, saved)
        val message = requireNotNull(db.agentDao().getMessage(messageId))
        assertEquals(AgentMessageKind.CONTENT_PREVIEW, message.kind)
        assertEquals(fixture.taskId, message.taskId)
        assertEquals(
            AgentContentPreview(
                type = AgentContentPreviewType.CONTENT,
                title = fixture.chapter.title,
                text = generatedText,
                chapterId = fixture.chapter.id
            ),
            AgentContentPreviewCodec.decode(message.content)!!.copy(sourceContentHash = null)
        )
        assertNotNull(AgentContentPreviewCodec.decode(message.content)!!.sourceContentHash)
    }

    @Test
    fun 自动写入空章按设置过滤格式并保存原稿和最新基线() = runBlocking {
        val fixture = generatedFixture(content = "　 \n")
        val generated = "**新正文**"
        val saved = previews.saveGeneratedContent(
            fixture.execution, fixture.chapter, generated, GeneratedContentWriteMode.ASK_IF_NOT_EMPTY
        )
        assertEquals(AgentGenerationAction.WRITTEN, saved.action)
        val draft = previews.readerTarget(fixture.sessionId, saved.messageId).preview
        assertEquals(saved.action, draft.generationAction)
        assertEquals(generated, draft.text)
        val chapter = requireNotNull(db.chapterDao().getById(fixture.chapter.id))
        assertEquals("新正文", chapter.content)
        assertEquals(fixture.chapter.summary, chapter.summary)
        assertEquals(fixture.chapter.lastCursor, chapter.lastCursor)
        previews.writeContentDraft(fixture.sessionId, saved.messageId, draft.copy(text = "修改后"))
        assertEquals("修改后", db.chapterDao().getById(chapter.id)?.content)
    }

    @Test
    fun 自动写入检查未保存的编辑稿并同步后台生成结果() = runBlocking {
        val fixture = generatedFixture(content = "")
        var buffer = "刚输入的内容"
        val editor = com.lianwenqi.app.data.OpenChapterEditor(
            fixture.bookId, fixture.chapter.id, { fixture.chapter.title }, { buffer }, { buffer = it }
        )
        previews.openEditor = { book, chapter -> editor.takeIf { it.bookId == book && it.chapterId == chapter } }
        val ask = previews.saveGeneratedContent(
            fixture.execution, fixture.chapter, "新稿", GeneratedContentWriteMode.ASK_IF_NOT_EMPTY
        )
        assertEquals(AgentGenerationAction.CONFIRM_OVERWRITE, ask.action)
        assertEquals("刚输入的内容", buffer)
        assertEquals("", db.chapterDao().getById(fixture.chapter.id)?.content)
        val saved = previews.saveGeneratedContent(
            fixture.execution, fixture.chapter, "**替换稿**", GeneratedContentWriteMode.OVERWRITE
        )
        assertEquals(AgentGenerationAction.WRITTEN, saved.action)
        assertEquals("替换稿", buffer)
        assertEquals(buffer, db.chapterDao().getById(fixture.chapter.id)?.content)
    }

    @Test
    fun 自动写入已有正文先询问且确认前再次修改时拒绝覆盖() = runBlocking {
        val fixture = generatedFixture(content = "")
        val edited = fixture.chapter.copy(content = "生成期间已有手动修改")
        db.chapterDao().update(edited)
        val saved = previews.saveGeneratedContent(
            fixture.execution, fixture.chapter, "待确认正文", GeneratedContentWriteMode.ASK_IF_NOT_EMPTY
        )
        assertEquals(AgentGenerationAction.CONFIRM_OVERWRITE, saved.action)
        val draft = previews.readerTarget(fixture.sessionId, saved.messageId).preview
        assertEquals(saved.action, draft.generationAction)
        assertEquals(edited, db.chapterDao().getById(edited.id))
        db.chapterDao().update(edited.copy(content = "弹窗期间又有修改"))
        expectRejected { previews.writeContentDraft(fixture.sessionId, saved.messageId, draft) }
        assertEquals("弹窗期间又有修改", db.chapterDao().getById(edited.id)?.content)
    }

    @Test
    fun 待确认草稿重启后仍能处理且取消和写入都会清除请求() = runBlocking {
        val fixture = generatedFixture()
        val session = fixture.sessionId
        val mode = GeneratedContentWriteMode.ASK_IF_NOT_EMPTY
        val first = previews.saveGeneratedContent(fixture.execution, fixture.chapter, "保留这份草稿", mode).messageId
        val second = previews.saveGeneratedContent(fixture.execution, fixture.chapter, "待写入草稿", mode).messageId
        reopenDatabase()
        val pending = previews.readerTarget(session, first).preview
        assertEquals(AgentGenerationAction.CONFIRM_OVERWRITE, pending.generationAction)
        expectRejected { previews.dismissContentOverwrite(session + 1, first) }
        assertEquals(pending, previews.readerTarget(session, first).preview)
        previews.dismissContentOverwrite(session, first)
        previews.dismissContentOverwrite(session, first)
        expectRejected { previews.writeContentDraft(session, first, pending) }
        assertEquals(fixture.chapter, db.chapterDao().getById(fixture.chapter.id))
        val draft = previews.readerTarget(session, second).preview
        assertEquals(AgentGenerationAction.CONFIRM_OVERWRITE, draft.generationAction)
        previews.writeContentDraft(session, second, draft.copy(text = "最终稿"))
        previews.dismissContentOverwrite(session, second)
        reopenDatabase()
        assertEquals(pending.copy(generationAction = AgentGenerationAction.PREVIEW), previews.readerTarget(session, first).preview)
        val written = previews.readerTarget(session, second).preview
        assertEquals(AgentGenerationAction.WRITTEN, written.generationAction)
        assertEquals("最终稿", written.text)
        assertEquals(written.text, db.chapterDao().getById(fixture.chapter.id)?.content)
    }

    @Test
    fun 自动覆盖会替换完整手改正文且拒绝空白暂停和跨书写入() = runBlocking {
        val fixture = generatedFixture()
        db.chapterDao().update(fixture.chapter.copy(content = "生成期间的作者手改正文"))
        val generated = "**替换整章**"
        val mode = GeneratedContentWriteMode.OVERWRITE
        val saved = previews.saveGeneratedContent(fixture.execution, fixture.chapter, generated, mode, filterMarkdown = false)
        assertEquals(AgentGenerationAction.WRITTEN, saved.action)
        assertEquals(generated, db.chapterDao().getById(fixture.chapter.id)?.content)
        expectRejected { previews.saveGeneratedContent(fixture.execution, fixture.chapter, "   ", mode) }
        expectRejected { previews.saveGeneratedContent(fixture.execution.copy(bookId = fixture.bookId + 1), fixture.chapter, "跨书", mode) }
        updateTask(fixture.taskId, pauseRequested = true)
        expectRejected { previews.saveGeneratedContent(fixture.execution, fixture.chapter, "已暂停", mode) }
        updateTask(fixture.taskId, cancelRequested = true)
        expectRejected { previews.saveGeneratedContent(fixture.execution, fixture.chapter, "已取消", mode) }
        assertEquals(generated, db.chapterDao().getById(fixture.chapter.id)?.content)
        assertEquals(1, sessions.getMessages(fixture.sessionId).size)
    }

    @Test
    fun generatedPreviewShortensVeryLongChapterTitleWithoutSplittingSurrogatePairs() = runBlocking {
        val title = "A".repeat(AgentContentPreviewCodec.MAX_TITLE_CHARS - 1) + "😀" + "尾"
        val fixture = generatedFixture(title = title)
        val messageId = previews.createGeneratedContentPreview(fixture.execution, fixture.chapter, "模型正文")

        val preview = previews.readerTarget(fixture.sessionId, messageId).preview
        assertEquals("A".repeat(AgentContentPreviewCodec.MAX_TITLE_CHARS - 1), preview.title)
        assertEquals("模型正文", preview.text)
        assertEquals(title, db.chapterDao().getById(fixture.chapter.id)?.title)
    }

    @Test
    fun 生成期间正文变更仍保留草稿供阅读但写入会冲突() = runBlocking {
        val fixture = generatedFixture()
        val edited = fixture.chapter.copy(content = "作者在生成期间编辑的新正文")
        db.chapterDao().update(edited)

        val messageId = previews.createGeneratedContentPreview(fixture.execution, fixture.chapter, "模型返回的旧正文")
        val draft = previews.readerTarget(fixture.sessionId, messageId).preview
        assertEquals("模型返回的旧正文", draft.text)
        expectRejected { previews.writeContentDraft(fixture.sessionId, messageId, draft) }
        assertEquals(edited, db.chapterDao().getById(fixture.chapter.id))
        assertEquals(1, sessions.getMessages(fixture.sessionId).size)
    }

    @Test
    fun 取消暂停跨书跨会话和节点归属变化均拒绝正文写入() = runBlocking {
        val fixture = generatedFixture()
        val originalChapter = fixture.chapter
        val generated = "不应写入的正文"

        updateTask(fixture.taskId, cancelRequested = true)
        expectRejected { previews.createGeneratedContentPreview(fixture.execution, originalChapter, generated) }
        updateTask(fixture.taskId, pauseRequested = true)
        expectRejected { previews.createGeneratedContentPreview(fixture.execution, originalChapter, generated) }
        updateTask(fixture.taskId, status = AgentTaskStatus.PAUSED)
        expectRejected { previews.createGeneratedContentPreview(fixture.execution, originalChapter, generated) }
        updateTask(fixture.taskId, currentNodeId = 7L)
        expectRejected { previews.createGeneratedContentPreview(fixture.execution.copy(nodeId = 8L), originalChapter, generated) }

        updateTask(fixture.taskId)
        val otherBookId = db.bookDao().insert(Book(title = "另一本文本"))
        val otherChapterId = db.chapterDao().insert(
            Chapter(bookId = otherBookId, title = "另一章", content = originalChapter.content)
        )
        expectRejected {
            previews.createGeneratedContentPreview(fixture.execution,
                requireNotNull(db.chapterDao().getById(otherChapterId)), generated)
        }
        expectRejected {
            previews.createGeneratedContentPreview(fixture.execution.copy(bookId = otherBookId), originalChapter, generated)
        }
        val otherSessionId = sessions.createSession(bookId = fixture.bookId)
        expectRejected {
            previews.createGeneratedContentPreview(fixture.execution.copy(sessionId = otherSessionId), originalChapter, generated)
        }

        assertEquals(originalChapter, db.chapterDao().getById(originalChapter.id))
        assertTrue(sessions.getMessages(fixture.sessionId).isEmpty())
    }

    @Test
    fun 预览超长或非法时正文和消息事务回滚() = runBlocking {
        val fixture = generatedFixture()
        val before = fixture.chapter
        expectRejected {
            previews.createGeneratedContentPreview(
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
            previews.createGeneratedContentPreview(fixture.execution, before, "有效正文")
        }
        assertEquals(invalid, db.chapterDao().getById(before.id))
        assertTrue(sessions.getMessages(fixture.sessionId).isEmpty())
    }

    @Test
    fun 显式写入保存编辑稿且重复写入幂等和再次编辑均可用() = runBlocking {
        val fixture = generatedFixture()
        val messageId = previews.createGeneratedContentPreview(fixture.execution, fixture.chapter, "模型草稿")
        val draft = previews.readerTarget(fixture.sessionId, messageId).preview
        val edited = draft.copy(text = "用户修改后的正文")
        previews.writeContentDraft(fixture.sessionId, messageId, edited)
        val first = requireNotNull(db.chapterDao().getById(fixture.chapter.id))
        assertEquals(edited.text, first.content)
        assertEquals(fixture.chapter.title, first.title)
        assertEquals(fixture.chapter.summary, first.summary)
        assertEquals(fixture.chapter.lastCursor, first.lastCursor)
        previews.writeContentDraft(fixture.sessionId, messageId, edited)
        assertEquals(first, db.chapterDao().getById(fixture.chapter.id))
        val savedDraft = previews.readerTarget(fixture.sessionId, messageId).preview
        assertNotEquals(draft.sourceContentHash, savedDraft.sourceContentHash)
        previews.writeContentDraft(fixture.sessionId, messageId, savedDraft.copy(text = "再次编辑后的正文"))
        assertEquals("再次编辑后的正文", db.chapterDao().getById(fixture.chapter.id)!!.content)
    }

    @Test
    fun 写入期间会话切换回滚正文和草稿且其他章节不能被替换() = runBlocking {
        val fixture = generatedFixture()
        val messageId = previews.createGeneratedContentPreview(fixture.execution, fixture.chapter, "模型草稿")
        val draft = previews.readerTarget(fixture.sessionId, messageId).preview
        val before = sessions.getMessages(fixture.sessionId)
        var checks = 0
        expectRejected {
            previews.writeContentDraft(fixture.sessionId, messageId, draft.copy(text = "不应提交")) { ++checks == 1 }
        }
        val otherChapterId = db.chapterDao().insert(Chapter(bookId = fixture.bookId, title = "另一章", content = "另一章正文"))
        expectRejected { previews.writeContentDraft(fixture.sessionId, messageId, draft.copy(chapterId = otherChapterId)) }
        assertEquals(fixture.chapter, db.chapterDao().getById(fixture.chapter.id))
        assertEquals(before, sessions.getMessages(fixture.sessionId))
        assertEquals("另一章正文", db.chapterDao().getById(otherChapterId)!!.content)
    }

    @Test
    fun 生成结果恰好等于正文也不能在同任务绕过弹窗且写入后仍拦截() = runBlocking {
        val fixture = generatedFixture()
        val messageId = previews.createGeneratedContentPreview(fixture.execution, fixture.chapter, fixture.chapter.content)
        assertTrue(previews.hasUnwrittenContentPreview(fixture.execution, fixture.chapter.id))
        val draft = previews.readerTarget(fixture.sessionId, messageId).preview
        previews.writeContentDraft(fixture.sessionId, messageId, draft)
        assertTrue(previews.hasUnwrittenContentPreview(fixture.execution, fixture.chapter.id))
        val nextTaskId = tasks.createTask(fixture.sessionId, "另一个任务")
        assertFalse(previews.hasUnwrittenContentPreview(fixture.execution.copy(taskId = nextTaskId), fixture.chapter.id))
    }

    @Test
    fun readerTarget正常且旧无chapterId和跨书均拒绝但允许正文不一致的草稿阅读() = runBlocking {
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

        val target = previews.readerTarget(fixture.sessionId, validMessageId)
        assertEquals(fixture.bookId, target.bookId)
        assertEquals(fixture.chapter.id, target.chapterId)
        assertEquals(fixture.sessionId, target.sessionId)
        assertEquals(validMessageId, target.messageId)
        assertEquals(valid, target.preview.copy(sourceContentHash = null))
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
        expectRejected {
            previews.create(fixture.execution, valid.copy(title = "跨书正文", chapterId = otherChapterId))
        }
        assertEquals(chapterBefore, db.chapterDao().getById(fixture.chapter.id))

        db.chapterDao().updateContent(fixture.chapter.id, "章节已被修改", System.currentTimeMillis())
        assertEquals(valid.text, previews.readerTarget(fixture.sessionId, validMessageId).preview.text)
        assertEquals("章节已被修改", db.chapterDao().getById(fixture.chapter.id)!!.content)
        assertEquals(messagesBefore.size + 1, sessions.getMessages(fixture.sessionId).size)
    }
}
