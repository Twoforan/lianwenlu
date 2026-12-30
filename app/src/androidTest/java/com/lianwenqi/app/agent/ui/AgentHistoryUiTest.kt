package com.lianwenqi.app.agent.ui

import android.content.ContentValues
import android.graphics.Bitmap
import android.os.Build
import android.provider.MediaStore
import android.view.KeyEvent
import android.view.WindowInsets
import android.view.inspector.WindowInspector
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.agent.data.entity.AgentSession
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.BookGroup
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AgentHistoryUiTest {
    @get:Rule val compose = createComposeRule()

    private val books = listOf(Book(id = 1, title = "长安夜行录", groupId = 10), Book(id = 2, title = "星海来信"))
    private val sessions = listOf(
        AgentSession(id = 1, title = "梳理第一卷的剧情与人物关系", bookId = 1),
        AgentSession(id = 2, title = "补充角色小传", bookId = 1),
        AgentSession(id = 3, title = "检查开篇的节奏", bookId = 2)
    )

    private fun chooseFilter(description: String, label: String) {
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasContentDescription(description))
        compose.onNodeWithContentDescription(description).performScrollTo().performClick()
        compose.onNode(hasText(label) and hasAnyAncestor(isPopup())).performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(isPopup()).fetchSemanticsNodes().isEmpty() }
        compose.onNode(hasContentDescription(description) and hasText(label)).assertExists()
    }

    @Test
    fun historyIsCenteredAndDismissesToTheCurrentChat() {
        var visible by mutableStateOf(true)
        var dismissed = 0
        compose.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    Text("保留的 Agent 对话")
                    if (visible) {
                        AgentHistoryScreen(
                            sessions, books, emptyList(), "", {}, 1, {}, {}, { _, _ -> }, {},
                            onDismiss = { visible = false; dismissed++ }
                        )
                    }
                }
            }
        }
        val overlay = compose.onNodeWithTag("history-dialog-overlay").fetchSemanticsNode().boundsInRoot
        val card = compose.onNodeWithTag("history-dialog-card").fetchSemanticsNode().boundsInRoot
        assertTrue("历史卡片四周应有留白", card.left > overlay.left && card.right < overlay.right && card.top > overlay.top && card.bottom < overlay.bottom)
        assertEquals(overlay.center.x, card.center.x, 1f)
        assertEquals(overlay.center.y, card.center.y, 1f)
        // 点击标题的非交互区域不应透传给遮罩。
        compose.onNodeWithText("Agent 历史").performTouchInput { click() }
        compose.runOnIdle { assertEquals(0, dismissed) }
        compose.onNodeWithTag("history-dialog-overlay").performTouchInput { click(Offset(1f, 1f)) }
        compose.onNodeWithText("保留的 Agent 对话").assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, dismissed); visible = true }
        compose.onNodeWithText("Agent 历史").assertIsDisplayed()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitUntil(5_000) { dismissed == 2 }
        compose.onNodeWithText("保留的 Agent 对话").assertIsDisplayed()
        compose.runOnIdle { visible = true }
        compose.onNodeWithContentDescription("关闭").performClick()
        compose.runOnIdle { assertEquals(3, dismissed) }
    }

    @Test
    fun mainHistoryRemainsScrollableWithLargerTextAndKeyboard() {
        var search by mutableStateOf("")
        var created = false
        val many = (1L..30L).map { AgentSession(id = it, title = "第 $it 次任务：检查叙事结构与角色成长", bookId = 1) }
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, 1.3f)) {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    AgentHistoryScreen(many, books, emptyList(), search, { search = it }, 1,
                        { created = true }, {}, { _, _ -> }, {}, {})
                }
            }
        }
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(many.last().title))
        compose.onNodeWithText(many.last().title).assertIsDisplayed()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasContentDescription("搜索 Agent 会话标题"))
        compose.onNodeWithContentDescription("搜索 Agent 会话标题").performClick()
        waitForKeyboard()
        compose.onNodeWithContentDescription("搜索 Agent 会话标题").performTextReplacement("不存在的关键词")
        compose.onNodeWithText("没有找到匹配的会话").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("关闭").assertIsDisplayed()
        screenshot("agent-history-main-dark-keyboard")
        compose.onNodeWithText("新建会话").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(true, created) }
    }

    @Test
    fun historyFiltersByGroupThenBookAndSessionTitle() {
        var search by mutableStateOf("")
        var opened = 0L
        val otherBook = Book(id = 3, title = "江南旧事", groupId = 10)
        val otherSession = AgentSession(id = 4, title = "校对人物小传", bookId = otherBook.id)
        compose.setContent {
            MaterialTheme {
                AgentHistoryScreen(
                    sessions + otherSession, books + otherBook, listOf(BookGroup(id = 10, name = "连载作品")),
                    search, { search = it }, 1,
                    onNew = {}, onOpen = { opened = it }, onRename = { _, _ -> }, onDelete = {}, onDismiss = {}
                )
            }
        }
        compose.onNodeWithText("当前会话").assertIsDisplayed()
        screenshot("agent-history-page")
        chooseFilter("筛选分组", "连载作品")
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(otherSession.title))
        compose.onNodeWithText(otherSession.title).assertIsDisplayed()
        compose.onNodeWithText("检查开篇的节奏").assertDoesNotExist()
        chooseFilter("筛选书籍", books[0].title)
        compose.onNodeWithContentDescription("搜索 Agent 会话标题").performTextReplacement("小传")
        compose.onNodeWithText("梳理第一卷的剧情与人物关系").assertDoesNotExist()
        compose.onNodeWithText(otherSession.title).assertDoesNotExist()
        compose.onNodeWithText("补充角色小传").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(2L, opened) }
    }

    @Test
    fun unboundSessionIsSeparateFromBooksWithoutAGroup() {
        val unbound = AgentSession(id = 4, title = "随手记下的想法")
        val deleted = AgentSession(id = 5, title = "已删除书籍的旧任务", bookId = 99)
        compose.setContent {
            MaterialTheme {
                AgentHistoryScreen(
                    listOf(deleted, unbound, sessions[2]), books, listOf(BookGroup(id = 10, name = "连载作品")), "", {}, null,
                    onNew = {}, onOpen = {}, onRename = { _, _ -> }, onDelete = {}, onDismiss = {}
                )
            }
        }
        compose.onNodeWithText("原书已删除 · 1").assertIsDisplayed()
        compose.onNodeWithText("原书已删除").assertIsDisplayed()
        chooseFilter("筛选书籍", "未绑定书籍")
        compose.onNodeWithText(unbound.title).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(deleted.title).assertDoesNotExist()
        compose.onNodeWithText(sessions[2].title).assertDoesNotExist()
        chooseFilter("筛选分组", "未分组")
        compose.onNodeWithText("全部书籍").assertIsDisplayed()
        compose.onNodeWithText(sessions[2].title).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(unbound.title).assertDoesNotExist()
        compose.onNodeWithText(deleted.title).assertDoesNotExist()
    }

    @Test
    fun fixedBookHidesFiltersAndExcludesOtherBooks() {
        compose.setContent {
            MaterialTheme {
                AgentHistoryScreen(
                    sessions, books, emptyList(), "", {}, null, onNew = {}, onOpen = {}, onRename = { _, _ -> },
                    onDelete = {}, onDismiss = {}, fixedBookId = books[1].id
                )
            }
        }
        compose.onNodeWithContentDescription("筛选分组").assertDoesNotExist()
        compose.onNodeWithContentDescription("筛选书籍").assertDoesNotExist()
        compose.onNodeWithText(sessions[2].title).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(sessions[0].title).assertDoesNotExist()
    }

    @OptIn(InternalComposeUiApi::class)
    @Test
    fun moreMenuUsesCenteredDialogAndPreservesOpenAndDismissBehavior() {
        var visible by mutableStateOf(true)
        var opened = 0
        var dismissed = 0
        compose.setContent {
            MaterialTheme {
                if (visible) {
                    AgentHistoryScreen(
                        sessions.take(1), books, emptyList(), "", {}, 1,
                        onNew = {}, onOpen = { assertEquals(1L, it); opened++ },
                        onRename = { _, _ -> }, onDelete = {},
                        onDismiss = { visible = false; dismissed++ }
                    )
                }
            }
        }
        val more = compose.onNodeWithContentDescription("会话操作：${sessions[0].title}")
        more.performClick()
        compose.onAllNodes(isPopup()).assertCountEquals(0)
        listOf("打开", "改名", "删除").forEach { label ->
            compose.onNode(hasText(label) and hasAnyAncestor(hasTestTag("agent-history-actions")))
                .performScrollTo().assertIsDisplayed()
        }
        val overlay = compose.onNode(
            hasTestTag("history-dialog-overlay") and hasAnyDescendant(hasTestTag("agent-history-actions"))
        )
        val card = compose.onNode(
            hasTestTag("history-dialog-card") and hasAnyDescendant(hasTestTag("agent-history-actions"))
        ).fetchSemanticsNode().boundsInRoot
        val bounds = overlay.fetchSemanticsNode().boundsInRoot
        assertTrue("操作卡片四周应有留白", card.left > bounds.left && card.right < bounds.right && card.top > bounds.top && card.bottom < bounds.bottom)
        assertEquals(bounds.center.x, card.center.x, 1f)
        assertEquals(bounds.center.y, card.center.y, 1f)
        compose.runOnIdle { assertEquals(0, opened); assertEquals(0, dismissed) }
        screenshot("agent-history-actions-light")
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithTag("agent-history-actions").assertDoesNotExist()
        compose.onNodeWithText("Agent 历史").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, opened); assertEquals(0, dismissed) }

        more.performClick()
        overlay.performTouchInput { click(Offset(1f, 1f)) }
        compose.onNodeWithTag("agent-history-actions").assertDoesNotExist()
        compose.onNodeWithText("Agent 历史").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, opened); assertEquals(0, dismissed) }

        more.performClick()
        // 等操作弹窗接管按键，避免返回键投递到下层历史页。
        val actionsRoot = compose.onNodeWithTag("agent-history-actions").fetchSemanticsNode().root as ViewRootForTest
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        compose.waitUntil(5_000) {
            var focused = false
            instrumentation.runOnMainSync { focused = actionsRoot.view.hasWindowFocus() }
            focused
        }
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasTestTag("agent-history-actions")).fetchSemanticsNodes().isEmpty()
        }
        compose.waitUntil(5_000) { compose.onNodeWithText("Agent 历史").isDisplayed() }
        compose.onNodeWithText("Agent 历史").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, opened); assertEquals(0, dismissed) }

        more.performClick()
        compose.onNode(hasText("打开") and hasAnyAncestor(hasTestTag("agent-history-actions"))).performClick()
        compose.onNodeWithTag("agent-history-actions").assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, opened); assertEquals(0, dismissed) }
        compose.onNodeWithText(sessions[0].title).performClick()
        compose.runOnIdle { assertEquals(2, opened) }
    }

    @Test
    fun moreMenuRemainsReachableInDarkThemeWithLargerText() {
        val session = sessions[0].copy(title = "检查叙事结构与角色成长的长会话标题".repeat(4))
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, 1.3f)) {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    AgentHistoryScreen(
                        listOf(session), books, emptyList(), "", {}, session.id,
                        onNew = {}, onOpen = {}, onRename = { _, _ -> }, onDelete = {}, onDismiss = {}
                    )
                }
            }
        }
        compose.onNodeWithContentDescription("会话操作：${session.title}").performClick()
        compose.onAllNodes(isPopup()).assertCountEquals(0)
        listOf("打开", "改名", "删除").forEach { label ->
            compose.onNode(hasText(label) and hasAnyAncestor(hasTestTag("agent-history-actions")))
                .performScrollTo().assertIsDisplayed()
        }
        compose.onNodeWithText("取消").assertIsDisplayed()
        screenshot("agent-history-actions-dark")
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithTag("agent-history-actions").assertDoesNotExist()
        compose.onNodeWithText("Agent 历史").assertIsDisplayed()
    }

    @Test
    fun selectionModeHidesMoreMenuAndOnlyTogglesSelection() {
        var selected by mutableStateOf(emptySet<Long>())
        var opened = 0
        compose.setContent {
            MaterialTheme {
                AgentHistoryScreen(
                    sessions.take(1), books, emptyList(), "", {}, null,
                    onNew = {}, onOpen = { opened++ }, onRename = { _, _ -> }, onDelete = {}, onDismiss = {},
                    selectionEnabled = true, selectedIds = selected,
                    onToggleSelect = { id -> selected = if (id in selected) selected - id else selected + id }
                )
            }
        }
        compose.onNodeWithContentDescription("会话操作：${sessions[0].title}").assertDoesNotExist()
        compose.onNodeWithText(sessions[0].title).assertIsOff().performClick().assertIsOn()
        compose.runOnIdle { assertEquals(setOf(1L), selected); assertEquals(0, opened) }
        compose.onNodeWithText(sessions[0].title).performClick().assertIsOff()
        compose.runOnIdle { assertEquals(emptySet<Long>(), selected); assertEquals(0, opened) }
        compose.onNodeWithTag("agent-history-actions").assertDoesNotExist()
    }

    @Test
    fun renameAndDeleteNeedExplicitConfirmation() {
        var renamed: Pair<Long, String>? = null
        var deleted = 0L
        compose.setContent {
            MaterialTheme {
                AgentHistoryScreen(
                    sessions.take(1), books, emptyList(), "", {}, 1,
                    onNew = {}, onOpen = {}, onRename = { id, title -> renamed = id to title },
                    onDelete = { deleted = it }, onDismiss = {}
                )
            }
        }
        compose.onNodeWithContentDescription("会话操作：${sessions[0].title}").performClick()
        compose.onNodeWithText("改名").performClick()
        compose.onNodeWithTag("agent-history-actions").assertDoesNotExist()
        compose.onNodeWithContentDescription("会话标题").performTextReplacement("   ")
        compose.onNodeWithText("保存").assertIsNotEnabled()
        compose.runOnIdle { assertEquals(null, renamed) }
        compose.onNodeWithContentDescription("会话标题").performTextReplacement("  新的剧情计划  ")
        compose.runOnIdle { assertEquals(null, renamed) }
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle { assertEquals(1L to "新的剧情计划", renamed) }
        compose.onNodeWithContentDescription("会话操作：${sessions[0].title}").performClick()
        compose.onNodeWithText("删除").performClick()
        compose.onNodeWithTag("agent-history-actions").assertDoesNotExist()
        compose.onNodeWithText("删除 Agent 会话").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0L, deleted) }
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithText("Agent 历史").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0L, deleted) }
        compose.onNodeWithContentDescription("会话操作：${sessions[0].title}").performClick()
        compose.onNodeWithText("删除").performClick()
        compose.onNodeWithTag("agent-history-actions").assertDoesNotExist()
        compose.onNodeWithText("删除").performClick()
        compose.runOnIdle { assertEquals(1L, deleted) }
    }

    @Test
    fun taskPickerSelectsOnlySearchResultsAndSavesExplicitly() {
        var selected by mutableStateOf(setOf(1L))
        var saved = 0
        var dismissed = 0
        compose.setContent {
            MaterialTheme {
                AgentHistorySelectDialog(
                    sessions = sessions.take(2), selectedIds = selected,
                    onToggle = { selected = if (it in selected) selected - it else selected + it },
                    onSelectAll = { ids -> selected = if (ids.all { it in selected }) selected - ids else selected + ids },
                    onSave = { saved++ }, onDismiss = { dismissed++ }, bookTitle = books[0].title, currentSessionId = 1
                )
            }
        }
        compose.onNodeWithText("保存（1）").assertIsDisplayed()
        screenshot("agent-history-picker")
        compose.onNodeWithContentDescription("搜索历史会话标题").performTextReplacement("小传")
        compose.onNodeWithText("全选当前结果").performClick()
        compose.runOnIdle { assertEquals(setOf(1L, 2L), selected); assertEquals(0, saved) }
        compose.onNodeWithText("全选当前结果").performClick()
        compose.runOnIdle { assertEquals(setOf(1L), selected) }
        compose.onNodeWithText("保存（1）").performClick()
        compose.runOnIdle { assertEquals(1, saved); assertEquals(1, dismissed) }
    }

    @Test
    fun longListKeepsFooterVisibleInDarkThemeAndLargerText() {
        val many = (1L..30L).map { AgentSession(id = it, title = "第 $it 次创作：检查整卷叙事结构与角色成长", bookId = 1) }
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, 1.3f)) {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    AgentHistorySelectDialog(many, emptySet(), {}, {}, {}, {}, bookTitle = books[0].title)
                }
            }
        }
        compose.onNodeWithText("保存（0）").assertIsDisplayed()
        compose.onNodeWithText("取消").assertIsDisplayed()
        screenshot("agent-history-picker-dark")
        compose.onNodeWithContentDescription("搜索历史会话标题").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("保存（0）").assertIsDisplayed()
        screenshot("agent-history-picker-keyboard")
        compose.onNodeWithContentDescription("搜索历史会话标题").performTextReplacement("不存在的关键词")
        compose.onNodeWithText("没有找到匹配的会话").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("保存（0）").assertIsDisplayed()
    }

    @Test
    fun emptyHistoryStillOffersNewSession() {
        var created = false
        compose.setContent {
            MaterialTheme {
                AgentHistoryScreen(emptyList(), emptyList(), emptyList(), "", {}, null, { created = true }, {}, { _, _ -> }, {}, {})
            }
        }
        compose.onNodeWithText("暂无 Agent 会话").assertIsDisplayed()
        compose.onNodeWithText("新建会话").performClick()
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
        val context = instrumentation.targetContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // UTP 清理测试应用后仍保留截图，便于检查真实 Dialog 的排版。
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "$name.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/agent-history-ui")
            }
            val uri = requireNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
            requireNotNull(resolver.openOutputStream(uri)).use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } else {
            val directory = File(context.getExternalFilesDir(null), "agent-history-ui")
            directory.mkdirs()
            File(directory, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        image.recycle()
    }
}
