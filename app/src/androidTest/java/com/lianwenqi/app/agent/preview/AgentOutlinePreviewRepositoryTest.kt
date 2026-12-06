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

/** 独立测试库验证大纲草稿修改重启后持久化，不修改书籍的大纲。 */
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
}
