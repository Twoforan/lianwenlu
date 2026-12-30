package com.lianwenqi.app.ui.screens

import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.AppContainer
import com.lianwenqi.app.LianWenQiApplication
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import android.graphics.Bitmap

/** Exercise catalog management with an owned book; existing books are never edited. */
@RunWith(AndroidJUnit4::class)
class BookDetailCatalogManagementUiTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var container: AppContainer
    private var bookId: Long? = null
    private var secondaryBookId: Long? = null
    private var firstVolume = 0L
    private var secondVolume = 0L

    @Before
    fun setUp(): Unit = runBlocking {
        container = ApplicationProvider.getApplicationContext<LianWenQiApplication>().container
        val repo = container.bookRepository
        val id = repo.createBook("管理界面回归测试", "", null, 0, "测试分卷 %n", "测试章节 %n")
        bookId = id
        firstVolume = repo.getVolumes(id).first().id
        repo.createChapter(id, firstVolume)
        secondVolume = repo.createVolume(id)
        repo.createChapterWithSummary(id, secondVolume, "另一卷章节", "")
    }

    @After
    fun tearDown(): Unit = runBlocking {
        secondaryBookId?.let { container.bookRepository.deleteBook(it) }
        bookId?.let { container.bookRepository.deleteBook(it) }
    }

    @Test
    fun reopeningBookRestoresLastEditedChapterAndExpandedVolumeAfterSwitchingBooks() = runBlocking {
        val repo = container.bookRepository
        val aBookId = requireNotNull(bookId)
        val thirdVolume = repo.createVolume(aBookId)
        var targetChapterId = 0L
        repeat(4) { index ->
            val title = if (index == 3) "第三卷第四章" else "第三卷章节 ${index + 1}"
            targetChapterId = repo.createChapterWithSummary(aBookId, thirdVolume, title, "初始梗概")
        }
        val aFirstChapterId = repo.getChapters(aBookId).first { it.volumeId == firstVolume }.id

        val bBookId = repo.createBook("书籍状态恢复测试 B", "", null, 0, "B书分卷 %n", "B书章节 %n")
        secondaryBookId = bBookId
        val bVolume = repo.getVolumes(bBookId).first().id
        val bChapterId = repo.createChapterWithSummary(bBookId, bVolume, "B书第一卷第一章", "")

        // 模拟在A书第三卷第四章编辑并保存梗概，再进入B书第一卷。
        repo.saveChapterContent(targetChapterId, "第三卷第四章", "已编辑梗概", "", 0)
        container.prefs.markDetailOpened(aBookId, aFirstChapterId)
        val activeBookId = mutableLongStateOf(aBookId)
        compose.setContent {
            MaterialTheme {
                BookDetailScreen(activeBookId.longValue, onBack = {}, onOpenChapter = {})
            }
        }
        waitForChapter("测试章节 1")

        container.prefs.markDetailOpened(aBookId, targetChapterId)
        assertEquals(targetChapterId, container.prefs.detailLastChapterId(aBookId).first())
        container.prefs.markDetailOpened(bBookId, bChapterId)
        assertEquals("B书记忆不应覆盖A书的章节记忆", targetChapterId,
            container.prefs.detailLastChapterId(aBookId).first())

        activeBookId.longValue = bBookId
        waitForChapter("B书第一卷第一章")
        activeBookId.longValue = aBookId
        waitForChapter("第三卷第四章")
    }

    @Test
    fun longPressMenusKeepActionsAndBatchMoveOnlyTouchesTheCurrentVolume() {
        openDetail()
        compose.onNodeWithText("测试分卷 1").performTouchInput { longClick() }
        compose.onNodeWithText("排序").assertIsDisplayed()
        compose.onNodeWithText("重命名").assertIsDisplayed()
        compose.onNodeWithText("删除分卷").assertIsDisplayed()
        capture("management-volume-menu.png")
        compose.onNodeWithText("取消").performClick()

        compose.onNodeWithText("测试章节 1").performTouchInput { longClick() }
        compose.onNodeWithText("批量管理").assertIsDisplayed()
        compose.onNodeWithText("重命名").assertIsDisplayed()
        compose.onNodeWithText("删除章节").assertIsDisplayed()
        capture("management-chapter-menu.png")
        compose.onNodeWithText("批量管理").performClick()
        compose.onNodeWithText("另一卷章节").assertDoesNotExist()
        compose.onNodeWithText("移动至").assertIsNotEnabled()
        compose.onNodeWithText("合并为单章").assertIsNotEnabled()
        compose.onNodeWithText("合并生成TXT").assertIsDisplayed()
        compose.onNodeWithText("合并生成WORD").assertIsDisplayed()
        compose.onNodeWithText("章节序号重排").assertIsEnabled()
        compose.onNodeWithText("测试章节 1").performClick()
        compose.onNodeWithText("移动至").assertIsEnabled()
        compose.onNodeWithText("合并为单章").assertIsNotEnabled()
        compose.onNodeWithText("测试章节 2").performClick()
        compose.onNodeWithText("合并为单章").assertIsEnabled()
        capture("management-batch.png")
        compose.onNodeWithText("移动至").performClick()
        compose.onNodeWithText("测试分卷 2").performClick()
        compose.waitUntil(10_000) {
            runBlocking { container.bookRepository.getChapters(requireNotNull(bookId)).count { it.volumeId == firstVolume } == 0 }
        }
        val chapters = runBlocking { container.bookRepository.getChapters(requireNotNull(bookId)) }
        assertEquals(3, chapters.count { it.volumeId == secondVolume })
    }

    @Test
    fun draggingVolumesPersistsTheOrderAndDoneReturnsToDetail() {
        openDetail()
        compose.onNodeWithContentDescription("排序分卷").performClick()
        compose.onNodeWithText("排序分卷").assertIsDisplayed()
        capture("management-volume-sort.png")
        val first = compose.onNodeWithText("测试分卷 1").fetchSemanticsNode().boundsInRoot
        val second = compose.onNodeWithText("测试分卷 2").fetchSemanticsNode().boundsInRoot
        compose.onNodeWithText("测试分卷 1").performTouchInput {
            down(center)
            advanceEventTime(650)
            moveBy(Offset(0f, second.center.y - first.center.y), delayMillis = 400)
            up()
        }
        compose.waitUntil(10_000) {
            runBlocking { container.bookRepository.getVolumes(requireNotNull(bookId)).first().id == secondVolume }
        }
        compose.onNodeWithText("完成").performClick()
        compose.onNodeWithText("目录").assertIsDisplayed()
        assertEquals(listOf(secondVolume, firstVolume), runBlocking {
            container.bookRepository.getVolumes(requireNotNull(bookId)).map { it.id }
        })
    }

    private fun openDetail() {
        compose.setContent {
            MaterialTheme { BookDetailScreen(requireNotNull(bookId), onBack = {}, onOpenChapter = {}) }
        }
        waitForChapter("测试章节 1")
    }

    private fun waitForChapter(title: String) {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val image = instrumentation.uiAutomation.takeScreenshot()
        File(instrumentation.targetContext.getExternalFilesDir(null), name).outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        image.recycle()
    }
}
