package com.lianwenqi.app.agent.preview

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.agent.data.AgentSessionRepository
import com.lianwenqi.app.agent.data.AgentTaskRepository
import com.lianwenqi.app.agent.tool.AgentExecutionContext
import com.lianwenqi.app.data.AppDatabase
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.OutlineItem
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** 独立测试库验证草稿编辑隔离，以及用户确认后的书籍大纲写入和事务回滚。 */
@RunWith(AndroidJUnit4::class)
class AgentOutlinePreviewRepositoryTest {
    @Test
    fun movedFlagsAndAllDeletionsPersistWithoutChangingBookOutline() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val databaseName = "outline-preview-actions-${UUID.randomUUID()}.db"
        var db = Room.databaseBuilder(context, AppDatabase::class.java, databaseName).build()
        try {
            val bookId = db.bookDao().insert(Book(title = "大纲预览回归"))
            db.outlineDao().insert(OutlineItem(bookId = bookId, title = "原有书籍条目", content = "保持原样"))
            val originalOutline = db.outlineDao().getByBook(bookId)
            val sessionId = AgentSessionRepository(db).createSession(bookId = bookId, title = "测试会话")
            val taskId = AgentTaskRepository(db).createTask(sessionId, "生成大纲")
            val execution = AgentExecutionContext(sessionId = sessionId, taskId = taskId, runId = 1L, bookId = bookId)
            val initial = AgentContentPreview(AgentContentPreviewType.OUTLINE, "本次大纲", outlineItems = listOf(
                AgentPreviewOutlineItem("CHARACTER", "主角", "旧城药师"),
                AgentPreviewOutlineItem("WORLD", "旧城", "随潮汐移动的石阶")
            ))
            val messageId = AgentPreviewRepository(db).create(execution, initial)
            val edited = initial.copy(outlineItems = listOf(initial.outlineItems.first().copy(
                category = "自定义支线", pinned = true, updatable = true
            )))
            AgentPreviewRepository(db).update(sessionId, messageId, edited)
            db.close()
            db = Room.databaseBuilder(context, AppDatabase::class.java, databaseName).build()
            assertEquals(edited, AgentContentPreviewCodec.decode(requireNotNull(db.agentDao().getMessage(messageId)).content))
            assertEquals(originalOutline, db.outlineDao().getByBook(bookId))

            val empty = edited.copy(outlineItems = emptyList())
            AgentPreviewRepository(db).update(sessionId, messageId, empty)
            db.close()
            db = Room.databaseBuilder(context, AppDatabase::class.java, databaseName).build()
            assertEquals(empty, AgentContentPreviewCodec.decode(requireNotNull(db.agentDao().getMessage(messageId)).content))
            assertEquals(originalOutline, db.outlineDao().getByBook(bookId))
            assertTrue(runCatching { AgentPreviewRepository(db).create(execution, empty) }.isFailure)
        } finally {
            db.close()
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun confirmationAppendsOnlyRemainingEditsAndRepeatedConfirmationDoesNotDuplicate() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val databaseName = "outline-preview-write-${UUID.randomUUID()}.db"
        var db = Room.databaseBuilder(context, AppDatabase::class.java, databaseName).build()
        try {
            val bookId = db.bookDao().insert(Book(title = "确认写入回归"))
            db.outlineDao().insert(OutlineItem(
                bookId = bookId, category = "自定义支线", title = "主角", content = "原有同名条目", sortOrder = 7
            ))
            val originalOutline = db.outlineDao().getByBook(bookId)
            val (sessionId, messageId) = createOutlinePreview(db, bookId)
            val moved = draft().outlineItems.first().copy(
                category = "自定义支线", content = "用户确认后的药师身份", pinned = true, updatable = true
            )
            val added = AgentPreviewOutlineItem("WORLD", "新港", "相邻港口的潮声")
            // 删除旧城，保留移动且编辑后的主角；同批重复项也只能写入一次。
            val edited = draft().copy(outlineItems = listOf(moved, added, moved))
            assertEquals(originalOutline, db.outlineDao().getByBook(bookId))
            AgentPreviewRepository(db).writeBookOutline(sessionId, messageId, edited)
            db.close()
            db = Room.databaseBuilder(context, AppDatabase::class.java, databaseName).build()
            val written = db.outlineDao().getByBook(bookId)
            assertEquals(originalOutline, written.take(1))
            assertEquals(listOf(moved, added), written.drop(1).map {
                AgentPreviewOutlineItem(it.category, it.title, it.content, it.pinned, it.updatable)
            })
            assertEquals(listOf(7, 8, 9), written.map { it.sortOrder })
            assertTrue(written.none { it.title == "旧城" })
            assertEquals(edited, AgentContentPreviewCodec.decode(requireNotNull(db.agentDao().getMessage(messageId)).content))
            AgentPreviewRepository(db).writeBookOutline(sessionId, messageId, edited)
            assertEquals(written, db.outlineDao().getByBook(bookId))
        } finally {
            db.close()
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun switchingSessionAtAnyCheckpointRollsBackBothOutlineAndPreview() = runBlocking {
        withTestDatabase { db ->
            val bookId = db.bookDao().insert(Book(title = "事务回滚回归"))
            val (sessionId, messageId) = createOutlinePreview(db, bookId)
            val originalMessage = db.agentDao().getMessage(messageId)
            val originalSession = db.agentDao().getSession(sessionId)
            val edited = draft().copy(outlineItems = listOf(draft().outlineItems.first().copy(content = "尚未提交")))
            for (acceptedChecks in 0..2) {
                var checks = 0
                assertTrue(runCatching {
                    AgentPreviewRepository(db).writeBookOutline(sessionId, messageId, edited) {
                        checks++ < acceptedChecks
                    }
                }.isFailure)
                assertTrue(db.outlineDao().getByBook(bookId).isEmpty())
                assertEquals(originalMessage, db.agentDao().getMessage(messageId))
                assertEquals(originalSession, db.agentDao().getSession(sessionId))
            }
        }
    }

    @Test
    fun invalidSessionUnboundBookWrongPreviewTypeAndEmptyWriteLeaveDataUntouched() = runBlocking {
        withTestDatabase { db ->
            val bookId = db.bookDao().insert(Book(title = "写入归属校验"))
            val (sessionId, messageId) = createOutlinePreview(db, bookId)
            val (unboundSessionId, unboundMessageId) = createOutlinePreview(db, null)
            val originalMessage = db.agentDao().getMessage(messageId)
            val previews = AgentPreviewRepository(db)
            assertTrue(runCatching { previews.writeBookOutline(unboundSessionId, messageId, draft()) }.isFailure)
            assertTrue(runCatching { previews.writeBookOutline(unboundSessionId, unboundMessageId, draft()) }.isFailure)
            assertTrue(runCatching {
                previews.writeBookOutline(sessionId, messageId, AgentContentPreview(AgentContentPreviewType.SYNOPSIS, "梗概", text = "不应写入"))
            }.isFailure)
            assertTrue(runCatching {
                previews.writeBookOutline(sessionId, messageId, draft().copy(outlineItems = emptyList()))
            }.isFailure)
            assertTrue(db.outlineDao().getByBook(bookId).isEmpty())
            assertEquals(originalMessage, db.agentDao().getMessage(messageId))
            db.bookDao().deleteById(bookId)
            assertTrue(runCatching { previews.writeBookOutline(sessionId, messageId, draft()) }.isFailure)
            assertTrue(db.outlineDao().getByBook(bookId).isEmpty())
            assertEquals(originalMessage, db.agentDao().getMessage(messageId))
        }
    }

    private fun draft() = AgentContentPreview(
        AgentContentPreviewType.OUTLINE, "本次大纲", outlineItems = listOf(
            AgentPreviewOutlineItem("CHARACTER", "主角", "旧城药师"),
            AgentPreviewOutlineItem("WORLD", "旧城", "随潮汐移动的石阶")
        )
    )

    private suspend fun createOutlinePreview(db: AppDatabase, bookId: Long?): Pair<Long, Long> {
        val sessionId = AgentSessionRepository(db).createSession(bookId = bookId, title = "测试会话")
        val taskId = AgentTaskRepository(db).createTask(sessionId, "生成大纲")
        val messageId = AgentPreviewRepository(db).create(
            AgentExecutionContext(sessionId = sessionId, taskId = taskId, runId = 1L, bookId = bookId), draft()
        )
        return sessionId to messageId
    }

    private suspend fun withTestDatabase(block: suspend (AppDatabase) -> Unit) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            block(db)
        } finally {
            db.close()
        }
    }
}
