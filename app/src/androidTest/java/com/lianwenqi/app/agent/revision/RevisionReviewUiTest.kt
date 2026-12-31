package com.lianwenqi.app.agent.revision

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.agent.data.AgentSessionRepository
import com.lianwenqi.app.agent.data.entity.AgentTaskStatus
import com.lianwenqi.app.agent.ui.RevisionReviewDialog
import com.lianwenqi.app.ai.AiClient
import com.lianwenqi.app.ai.ModelEndpoint
import com.lianwenqi.app.data.AppDatabase
import com.lianwenqi.app.data.AttachmentStore
import com.lianwenqi.app.data.Prefs
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.app.data.entity.Provider
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RevisionReviewUiTest {
    @get:Rule val compose = createComposeRule()

    private fun awaitText(text: String) {
        compose.waitUntil(10000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun archiveRequiresGroupAndFinalConsentAndCanBeUndoneInReview() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val http = OkHttpClient.Builder().addInterceptor { error("审核不得联网") }.build()
            val service = RevisionService(db, Prefs(context), AttachmentStore(context), AiClient(http)) {
                ModelEndpoint(Provider(name = "fake", baseUrl = "https://invalid.example"), apiKey = "fake", modelName = "fake")
            }
            val (task, row) = runBlocking {
                val book = db.bookDao().insert(Book(title = "审核"))
                val row = db.outlineDao().insert(OutlineItem(bookId = book, title = "旧线索", content = "曾在南山出现"))
                val session = AgentSessionRepository(db).createSession(book, 42)
                val input = service.prepare(RevisionScope(book), "移入回收站", 42, emptyList())
                val task = service.create(session, input, "")
                val change = Change("ARCHIVE", row, reason = "作者要求", evidence = listOf("o$row"))
                val review = RevisionEdits.review(input, listOf(RevisionResponse(1, listOf(change), emptyList())), input.items)
                service.dao.save(task, "review", review)
                service.tasks.updateStatus(task, AgentTaskStatus.COMPLETED)
                task to row
            }
            compose.setContent { MaterialTheme { RevisionReviewDialog(service, task) {} } }
            val choice = "移入回收站（可恢复） · 旧线索（单独确认）"
            awaitText(choice)
            compose.onNodeWithText("证据 o$row").performScrollTo().performClick()
            compose.waitUntil(10000) {
                compose.onAllNodesWithText("大纲 · ", substring = true).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("返回").performClick()
            compose.onNodeWithText(choice).performScrollTo()
            compose.onNodeWithText("请选择要写入的建议").assertIsNotEnabled()
            compose.onNodeWithText(choice).performClick()
            compose.onNodeWithText("取消").performClick()
            compose.onNodeWithText("请选择要写入的建议").assertIsNotEnabled()
            compose.onNodeWithText(choice).performClick()
            compose.onNodeWithText("确认").performClick()
            val button = "确认写入 1 条 · 归档 1 条"
            awaitText(button)
            compose.onNodeWithText(button).performClick()
            assertNotNull(runBlocking { db.outlineDao().getById(row) })
            compose.onNodeWithText("确认").performClick()
            awaitText("撤销本次更新")
            assertNull(runBlocking { db.outlineDao().getById(row) })
            compose.onNodeWithText("撤销本次更新").performClick()
            compose.onNodeWithText("确认").performClick()
            awaitText("本批已撤销")
            assertEquals("曾在南山出现", runBlocking { db.outlineDao().getById(row)!!.content })
            compose.waitForIdle()
        } finally { db.close() }
    }
}
