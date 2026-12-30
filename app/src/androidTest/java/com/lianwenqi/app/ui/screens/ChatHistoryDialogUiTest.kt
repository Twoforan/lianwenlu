package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import android.os.Build
import android.view.WindowInsets
import android.view.inspector.WindowInspector
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.BookGroup
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.ChatSession
import com.lianwenqi.app.data.entity.Volume
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 只用内存会话验证筛选联动和操作回调，不读写用户聊天记录。 */
@RunWith(AndroidJUnit4::class)
class ChatHistoryDialogUiTest {
    @get:Rule val compose = createComposeRule()
    private val books = listOf(
        Book(id = 1, title = "长安夜行录", groupId = 10),
        Book(id = 2, title = "城市来信", groupId = 20),
        Book(id = 3, title = "灵感手记")
    )
    private val groups = listOf(BookGroup(id = 10, name = "奇幻"), BookGroup(id = 20, name = "都市"))
    private val sessions = listOf(
        ChatSession(id = 1, title = "梳理第一卷的剧情与人物关系", bookId = 1, chapterId = 100, updatedAt = 1795964400000),
        ChatSession(id = 2, title = "补充角色小传", bookId = 1, chapterId = 101, updatedAt = 1795960800000),
        ChatSession(id = 3, title = "调整都市故事的开篇", bookId = 2, updatedAt = 1795957200000),
        ChatSession(id = 4, title = "记下一个新的灵感", updatedAt = 1795953600000),
        ChatSession(id = 5, title = "整理手记", bookId = 3, updatedAt = 1795950000000)
    )
    private var opened = 0L
    private var loaded: Long? = null
    private var renamed: Pair<Long, String>? = null
    private var deleted = 0L
    private var rebound: ChatSession? = null
    private var rebindChoice: Pair<Boolean, Boolean>? = null
    private var created = false

    @Composable
    private fun History(rows: List<ChatSession> = sessions, library: List<Book> = books) {
        ChatHistoryDialog(
            sessions = rows, books = library, groups = groups, currentSessionId = 1,
            filterVolumes = listOf(Volume(id = 11, bookId = 1, title = "第一卷"), Volume(id = 12, bookId = 1, title = "第二卷")),
            filterChapters = listOf(
                Chapter(id = 100, bookId = 1, volumeId = 11, title = "开篇"),
                Chapter(id = 101, bookId = 1, volumeId = 12, title = "远行")
            ),
            onLoadFilterContext = { loaded = it }, onNew = { created = true }, onOpen = { opened = it },
            onRename = { id, title -> renamed = id to title },
            onRebind = { id, bookId, keepHistory, keepPreset ->
                rebound = rows.firstOrNull { it.id == id }?.copy(bookId = bookId, chapterId = null)
                rebindChoice = keepHistory to keepPreset
            },
            onDelete = { deleted = it }, onDismiss = {}
        )
    }

    private fun menuItem(label: String) = compose.onNode(hasText(label) and hasAnyAncestor(isPopup()))

    private fun chooseFilter(description: String, label: String, beforeSelection: () -> Unit = {}) {
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasContentDescription(description))
        compose.onNodeWithContentDescription(description).performScrollTo().performClick()
        beforeSelection()
        menuItem(label).performScrollTo().assertIsDisplayed().performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(isPopup()).fetchSemanticsNodes().isEmpty() }
        compose.onNode(hasContentDescription(description) and hasText(label)).assertExists()
    }

    private fun choosePill(description: String, label: String) {
        compose.onNode(hasText(label) and hasAnyAncestor(hasContentDescription(description)))
            .performScrollTo().performClick().assertIsSelected()
        compose.onAllNodes(isPopup()).assertCountEquals(0)
    }

    @Test
    fun bookDropdownAndChapterPillsKeepChapterScope() {
        compose.setContent { MaterialTheme { History() } }
        val overlay = compose.onNodeWithTag("history-dialog-overlay").fetchSemanticsNode().boundsInRoot
        val card = compose.onNodeWithTag("history-dialog-card").fetchSemanticsNode().boundsInRoot
        assertTrue("历史卡片四周应有留白", card.left > overlay.left && card.right < overlay.right && card.top > overlay.top && card.bottom < overlay.bottom)
        assertEquals(overlay.center.x, card.center.x, 1f)
        assertEquals(overlay.center.y, card.center.y, 1f)
        compose.onNodeWithText("当前会话").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("未分组 · 1").assertDoesNotExist()
        compose.onNodeWithText("长按会话或点击 ··· 可改名、换绑书籍").assertDoesNotExist()
        screenshot("chat-history-light")
        chooseFilter("筛选书籍", "长安夜行录")
        compose.runOnIdle { assertEquals(1L, loaded) }
        choosePill("筛选分卷", "第一卷")
        choosePill("筛选章节", "开篇")
        compose.onNodeWithText(sessions[0].title).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(sessions[1].title).assertDoesNotExist()
        choosePill("筛选分卷", "全部分卷")
        compose.onNodeWithText("全部章节").assertIsSelected()
        compose.onNodeWithText(sessions[1].title).performScrollTo().assertIsDisplayed()
        choosePill("筛选分卷", "第二卷")
        choosePill("筛选章节", "远行")
        compose.onNodeWithText(sessions[0].title).assertDoesNotExist()
        chooseFilter("筛选书籍", "城市来信")
        compose.runOnIdle { assertEquals(2L, loaded) }
        compose.onNodeWithText("第一卷").assertDoesNotExist()
        compose.onNodeWithText("远行").assertDoesNotExist()
        compose.onNodeWithText("全部分卷").assertIsSelected()
        compose.onNodeWithText("全部章节").assertIsSelected()
        compose.onNodeWithText(sessions[2].title).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(3L, opened) }
    }

    @Test
    fun groupNarrowsLongBookMenuAndClearsBookVolumeAndChapterOnChange() {
        val series = (4L..18L).map { Book(id = it, title = "山海拾遗 第 $it 册", groupId = 10) }
        val extra = ChatSession(id = 6, title = "设计结尾", bookId = series.last().id)
        compose.setContent { MaterialTheme { History(sessions + extra, books + series) } }
        chooseFilter("筛选分组", "奇幻")
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(extra.title))
        compose.onNodeWithText(extra.title).assertIsDisplayed()
        compose.onNodeWithText(sessions[2].title).assertDoesNotExist()

        chooseFilter("筛选书籍", series.last().title) {
            menuItem("全部书籍").assertIsSelected()
            menuItem("未绑定书籍").assertDoesNotExist()
            menuItem("城市来信").assertDoesNotExist()
            screenshot("chat-history-group-books")
        }
        compose.runOnIdle { assertEquals(series.last().id, loaded) }
        compose.onNodeWithText(sessions[0].title).assertDoesNotExist()
        compose.onNodeWithText(extra.title).performScrollTo().assertIsDisplayed()

        chooseFilter("筛选书籍", "长安夜行录")
        choosePill("筛选分卷", "第二卷")
        choosePill("筛选章节", "远行")
        chooseFilter("筛选分组", "都市")
        compose.runOnIdle { assertEquals(null, loaded) }
        compose.onNodeWithText("全部书籍").assertIsDisplayed()
        compose.onNodeWithContentDescription("筛选分卷").assertDoesNotExist()
        compose.onNodeWithContentDescription("筛选章节").assertDoesNotExist()
        compose.onNodeWithText(sessions[2].title).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun sessionActionsUseDialogSupportRenameRebindDeleteAndLongPress() {
        val session = sessions[0]
        compose.setContent { MaterialTheme { History(sessions.take(1)) } }

        compose.onNodeWithContentDescription("会话操作：${session.title}").performScrollTo().performClick()
        compose.onNodeWithText("修改名称").assertIsDisplayed()
        compose.onNodeWithText("切换绑定书籍").assertIsDisplayed()
        compose.onNodeWithText("删除").assertIsDisplayed()
        compose.onAllNodes(isPopup()).assertCountEquals(0)
        compose.onNodeWithText("修改名称").performClick()
        compose.onNodeWithContentDescription("会话名称").performTextReplacement("  新的会话名称  ")
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle { assertEquals(1L to "新的会话名称", renamed) }

        compose.onNodeWithContentDescription("会话操作：${session.title}").performClick()
        compose.onNodeWithText("切换绑定书籍").performClick()
        compose.onNodeWithTag("chat-history-bind-book-2").performClick()
        compose.runOnIdle {
            assertEquals(2L, rebound?.bookId)
            assertEquals(null, rebound?.chapterId)
            assertEquals(true to false, rebindChoice)
        }

        compose.onNodeWithText(session.title).performTouchInput { longClick() }
        compose.onNodeWithText("会话操作").assertIsDisplayed()
        compose.onNodeWithText("删除").performClick()
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle { assertEquals(0L, deleted) }

        compose.onNodeWithContentDescription("会话操作：${session.title}").performClick()
        compose.onNodeWithText("删除").performClick()
        compose.onNodeWithText("删除").performClick()
        compose.runOnIdle { assertEquals(1L, deleted) }
    }

    @Test
    fun unboundSearchAndEmptyHistoryRemainUsable() {
        compose.setContent { MaterialTheme { History() } }
        chooseFilter("筛选分组", "未分组")
        compose.onNodeWithText(sessions[4].title).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(sessions[3].title).assertDoesNotExist()
        chooseFilter("筛选分组", "全部分组")
        chooseFilter("筛选书籍", "未绑定书籍")
        compose.onNodeWithText(sessions[3].title).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(sessions[4].title).assertDoesNotExist()
        compose.onNodeWithText(sessions[0].title).assertDoesNotExist()
        compose.onNodeWithContentDescription("搜索会话标题").performScrollTo().performTextReplacement("不存在的关键词")
        compose.onNodeWithText("没有找到匹配的会话").performScrollTo().assertIsDisplayed()
        screenshot("chat-history-empty-search")
        compose.onNodeWithContentDescription("清空搜索").performScrollTo().performClick()
        compose.onNodeWithText(sessions[3].title).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("新建会话").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(true, created) }
    }

    @Test
    fun darkLargerTextAndKeyboardKeepControlsReachable() {
        val many = (1L..30L).map { ChatSession(id = it, title = "第 $it 次对话：检查整卷叙事结构与角色成长", bookId = 1) }
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, 1.3f)) {
                MaterialTheme(colorScheme = darkColorScheme()) { History(many) }
            }
        }
        screenshot("chat-history-dark")
        compose.onNodeWithContentDescription("搜索会话标题").performClick()
        waitForKeyboard()
        compose.onNodeWithContentDescription("搜索会话标题").performTextReplacement("不存在的关键词")
        compose.onNodeWithText("没有找到匹配的会话").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("关闭").assertIsDisplayed()
        compose.onNodeWithText("新建会话").performScrollTo().assertIsDisplayed()
        screenshot("chat-history-keyboard")
    }

    @Test
    fun emptyHistoryOffersNewConversation() {
        compose.setContent { MaterialTheme { History(emptyList()) } }
        compose.onNodeWithText("暂无聊天会话").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("新建会话").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(true, created) }
    }

    private fun waitForKeyboard() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        compose.waitUntil(5_000) {
            var visible = false
            compose.runOnIdle {
                visible = WindowInspector.getGlobalWindowViews().any { view ->
                    view.rootWindowInsets?.isVisible(WindowInsets.Type.ime()) == true
                }
            }
            visible
        }
    }

    private fun screenshot(name: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val image = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        val directory = File(instrumentation.targetContext.getExternalFilesDir(null), "chat-history-ui")
        directory.mkdirs()
        File(directory, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        image.recycle()
    }
}
