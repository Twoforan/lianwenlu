package com.lianwenqi.app.agent.preview

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.agent.data.AgentSessionRepository
import com.lianwenqi.app.agent.data.AgentTaskRepository
import com.lianwenqi.app.agent.data.AgentToolExecutionRepository
import com.lianwenqi.app.agent.data.entity.AgentToolStatus
import com.lianwenqi.app.agent.model.AgentToolCallInfo
import com.lianwenqi.app.agent.tool.AgentExecutionContext
import com.lianwenqi.app.agent.tool.AgentGenerationTools
import com.lianwenqi.app.agent.tool.AgentToolExecutor
import com.lianwenqi.app.agent.tool.AgentToolRegistry
import com.lianwenqi.app.agent.tool.AgentToolValidator
import com.lianwenqi.app.ai.AiResult
import com.lianwenqi.app.ai.ChapterGenerationService
import com.lianwenqi.app.data.AppDatabase
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.Chapter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AgentGenerationCancellationTraceTest {
    @Test fun cancellationAfterGenerationPreservesTheCompleteToolResultWithoutWritingChapter() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        try {
            val bookId = db.bookDao().insert(Book(title = "取消隔离测试"))
            val chapterId = db.chapterDao().insert(Chapter(bookId = bookId, title = "第一章", content = "原正文", summary = "本章梗概"))
            val chapter = requireNotNull(db.chapterDao().getById(chapterId))
            val sessions = AgentSessionRepository(db)
            val tasks = AgentTaskRepository(db)
            val traces = AgentToolExecutionRepository(db)
            val sessionId = sessions.createSession(bookId = bookId)
            val taskId = tasks.createTask(sessionId, "生成正文")
            val text = "完整生成正文。".repeat(10_000) + "不可丢失的末尾"
            var requests = 0
            val generation = AgentGenerationTools(
                bookOf = { db.bookDao().getById(it) }, chapterOf = { db.chapterDao().getById(it) },
                chaptersOf = { db.chapterDao().getByBook(it) }, outlineOf = { emptyList() },
                volumesOf = { emptyList() }, volumeSummariesOf = { emptyList() },
                styleBlockOf = { "" }, memoryRetrieve = { _, _, _ -> emptyList() }, modelIdOfTask = { 7 },
                summaryWordRange = { 1..200_000 }, contentWordRange = { 1..200_000 },
                generationService = ChapterGenerationService { _, _, _ -> requests++; AiResult.ok(text) },
                toolExecutions = traces,
                saveGeneratedContentPreview = { _, _, _ -> throw CancellationException("用户暂停") }
            ).create()
            val registry = AgentToolRegistry().apply { registerAll(generation) }
            val executor = AgentToolExecutor(registry, AgentToolValidator(), traces, tasks)
            val call = AgentToolCallInfo("generate-once", "generate_chapter_content", buildJsonObject { put("chapterId", chapterId) }.toString())
            val execution = AgentExecutionContext(sessionId = sessionId, taskId = taskId, runId = 1, bookId = bookId)
            try {
                executor.execute(execution, call, nodeId = null)
                fail("Cancellation must propagate")
            } catch (expected: CancellationException) {
                assertEquals("用户暂停", expected.message)
            }
            val trace = traces.executionsOfTask(taskId).single()
            assertEquals(AgentToolStatus.CANCELLED, trace.status)
            val stored = Json.parseToJsonElement(trace.resultJson).jsonObject
            assertEquals(text, stored.getValue("text").jsonPrimitive.content)
            assertFalse(stored.getValue("written").jsonPrimitive.boolean)
            assertFalse(stored.getValue("previewSaved").jsonPrimitive.boolean)
            assertEquals(chapter, db.chapterDao().getById(chapterId))
            assertTrue(sessions.getMessages(sessionId).isEmpty())
            val repeated = executor.execute(execution, call, nodeId = null)
            assertFalse(repeated.success)
            assertEquals(1, requests)
        } finally {
            db.close()
        }
    }
}
