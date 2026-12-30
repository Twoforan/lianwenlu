package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.AppContainer
import com.lianwenqi.app.LianWenQiApplication
import com.lianwenqi.app.agent.ui.AgentChatMode
import com.lianwenqi.app.data.entity.ChatMessage
import com.lianwenqi.app.data.entity.ChatRole
import com.lianwenqi.app.data.entity.ChatSession
import com.lianwenqi.app.ui.appViewModel
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Exercise the main chat and editor drawer with Room and the existing collapse preferences. */
@RunWith(AndroidJUnit4::class)
class AiChatCollapseStateUiTest {
    @get:Rule
    val compose = createComposeRule()

    private lateinit var container: AppContainer
    private val stores = mutableListOf<ViewModelStore>()
    private val ownedBooks = mutableListOf<Long>()
    private val ownedSessions = mutableListOf<Long>()
    private val groupKeys = mutableSetOf<String>()
    private var originalModelId = 0L
    private var drawerVisible by mutableStateOf(true)
    private var owner by mutableStateOf<ViewModelStoreOwner?>(null)

    @Before
    fun setUp() = runBlocking {
        container = ApplicationProvider.getApplicationContext<LianWenQiApplication>().container
        originalModelId = container.prefs.activeModelId.first()
        owner = newOwner()
    }

    @After
    fun tearDown() = runBlocking {
        compose.runOnIdle {
            drawerVisible = false
            stores.forEach { it.clear() }
        }
        val sessions = ownedSessions + container.chatRepository.observeSessions().first()
            .filter { it.bookId in ownedBooks }.map { it.id }
        sessions.distinct().forEach { container.chatRepository.deleteSession(it) }
        groupKeys.forEach { container.prefs.setChatGroupExpanded(it, false) }
        ownedBooks.forEach { container.bookRepository.deleteBook(it) }
        container.prefs.setActiveModelId(originalModelId)
    }

    private fun showMainChat(target: Long): AiChatViewModel {
        runBlocking { groupKeys.forEach { container.prefs.setChatGroupExpanded(it, false) } }
        lateinit var vm: AiChatViewModel
        compose.setContent {
            CompositionLocalProvider(LocalViewModelStoreOwner provides requireNotNull(owner)) {
                MaterialTheme {
                    vm = appViewModel(key = "ai-main") { AiChatViewModel(it) }
                    NormalAiChatScreen(null, AgentChatMode.NORMAL, {}, vm)
                }
            }
        }
        compose.runOnIdle { vm.openSession(ownedSessions.single()) }
        compose.waitUntil(10_000) { vm.messages.value.any { it.id == target } }
        return vm
    }

    @Test
    fun readingOlderRoundsWhileWaitingDoesNotJumpBackWhenTheFirstTextArrives() {
        val target = history(rounds = 12, bindChapter = false).userIds.last()
        val vm = showMainChat(target)
        compose.runOnIdle { vm.beginPendingReply(target) }
        compose.waitUntil(10_000) { "r:$target" in vm.expandedChatGroups.value }
        val list = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollToIndex), useUnmergedTree = true)
        list.performTouchInput { swipeDown() }
        list.performScrollToIndex(0)
        compose.onNodeWithText("第1轮对话", useUnmergedTree = true).assertIsDisplayed()
        compose.runOnIdle { vm.streamingContent.value = "迟到的回复" }
        compose.onNodeWithText("第1轮对话", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun mainChatRevealsOnlyThePendingRoundAndRespectsManualCollapse() {
        val fixture = history(rounds = 2, bindChapter = false)
        val target = fixture.userIds.last()
        val key = "r:$target"
        val vm = showMainChat(target)
        compose.runOnIdle {
            assertEquals(emptySet<String>(), vm.expandedChatGroups.value.intersect(groupKeys))
            // Drive the live UI without making a provider request.
            vm.beginPendingReply(target)
            vm.streamingContent.value = "本轮正在生成"
        }
        compose.waitUntil(10_000) { key in vm.expandedChatGroups.value }
        // The main screen's clickable background merges text above the scrollable list.
        compose.onNodeWithText("本轮正在生成", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(setOf(key), vm.expandedChatGroups.value.intersect(groupKeys))
        compose.onNodeWithText("第2轮对话", useUnmergedTree = true).performScrollTo().assertIsDisplayed().performClick()
        compose.waitUntil(10_000) { key !in vm.expandedChatGroups.value }
        compose.runOnIdle { vm.streamingContent.value = "后续增量" }
        runBlocking { container.chatRepository.updateMessageContent(fixture.replyIds.last(), "已落库回复") }
        compose.waitUntil(10_000) { vm.messages.value.any { it.content == "已落库回复" } }
        compose.onNodeWithText("后续增量", useUnmergedTree = true).assertDoesNotExist()
        assertEquals(emptySet<String>(), vm.expandedChatGroups.value.intersect(groupKeys))
        compose.runOnIdle { vm.pendingReplyToId.value = 0L }
        // A fast non-streaming reply can finish before Compose observes the in-progress state.
        compose.runOnIdle {
            vm.beginPendingReply(target)
            vm.pendingReplyToId.value = 0L
        }
        compose.waitUntil(10_000) { key in vm.expandedChatGroups.value }
        assertEquals(0L, vm.replyToReveal.value)
        compose.onNodeWithText("已落库回复", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun editingOlderReplyPreservesComposerDraftAndReadingPosition() {
        val fixture = history(rounds = 12, bindChapter = false)
        val reply = fixture.replyIds.first()
        val vm = showMainChat(reply)
        compose.runOnIdle {
            vm.input.value = "尚未发送的提问"
            vm.setChatGroupExpanded("r:${fixture.userIds.first()}", true)
        }
        conversationList().performScrollToIndex(0)
        waitForActions("编辑", 2)
        compose.onAllNodesWithContentDescription("编辑").onLast().performScrollTo().performClick()
        compose.onAllNodes(hasSetTextAction() and hasAnyAncestor(isDialog())).assertCountEquals(1)
        compose.onNodeWithText("保存并发送").assertIsDisplayed()
        compose.onNodeWithContentDescription("AI 回复正文").assertIsFocused().performTextReplacement("改过的第一条回复")
        compose.onNodeWithText("保存").performClick()
        compose.waitUntil(5_000) { vm.messages.value.any { it.id == reply && it.content == "改过的第一条回复" } }
        compose.onNode(isDialog()).assertDoesNotExist()
        compose.onNodeWithText("改过的第一条回复", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("尚未发送的提问").assertIsDisplayed()
    }

    @Test
    fun drawerReplyScrollAndCancelLeaveTheOriginalIntact() {
        val fixture = history()
        val id = fixture.replyIds.single()
        val original = "雨停时，渡口只剩下一盏灯。\n".repeat(100)
        runBlocking { container.chatRepository.updateMessageContent(id, original) }
        showDrawer(fixture)
        compose.onAllNodesWithContentDescription("编辑").onLast().performScrollTo().performClick()
        val field = compose.onNodeWithContentDescription("AI 回复正文")
        field.assertIsDisplayed().assertIsFocused().assertTextEquals(original)
        field.performTouchInput { swipeUp() }
        compose.onNodeWithText("保存").assertIsDisplayed()
        field.performTextReplacement("不保存这段修改")
        compose.onNodeWithText("取消").assertIsDisplayed().performClick()
        compose.onNode(isDialog()).assertDoesNotExist()
        compose.onNodeWithText("说点什么吧……").assertIsDisplayed()
        assertEquals(original, runBlocking { container.chatRepository.getMessage(id)?.content })
    }

    @Test
    fun lastReplyStaysCollapsedAfterScrollingAwayAndBack() {
        val fixture = history(rounds = 24, bindChapter = false)
        showDrawer(fixture)
        val list = conversationList()
        list.performScrollToIndex(23)
        collapseReply()

        // Evict the last group from the LazyColumn composition, then revisit it.
        list.performScrollToIndex(0)
        compose.onNodeWithText(fixture.prompts.first()).assertIsDisplayed()
        compose.onAllNodesWithContentDescription("展开AI回复").assertCountEquals(0)
        list.performScrollToIndex(23)
        compose.onAllNodesWithContentDescription("展开AI回复").onLast().assertIsDisplayed()
        assertStoredCollapse(fixture.replyIds.last(), true)
        saveScreenshot("last-reply-after-scroll")
    }

    @Test
    fun reopeningGroupKeepsUserAndReplyCollapseIndependent() {
        val fixture = history()
        showDrawer(fixture)
        collapseReply()
        // The remaining plain "收起" action belongs to the user bubble.
        compose.onAllNodesWithContentDescription("收起").onFirst()
            .performScrollTo().performClick()
        waitForActions("展开", 2)
        reopenGroup(fixture)
        compose.onAllNodesWithContentDescription("展开AI回复").onFirst().assertIsDisplayed()
        compose.onAllNodesWithContentDescription("展开").assertCountEquals(2)
        compose.onAllNodesWithText("model:", substring = true).assertCountEquals(0)
        assertStoredCollapse(fixture.userIds.single(), true)
        assertStoredCollapse(fixture.replyIds.single(), true)

        // Expanding the user must leave the answer collapsed, including after another group toggle.
        compose.onAllNodesWithContentDescription("展开").onFirst().performScrollTo().performClick()
        waitForActions("展开", 1)
        reopenGroup(fixture)
        compose.onAllNodesWithContentDescription("展开AI回复").onFirst().assertIsDisplayed()
        assertStoredCollapse(fixture.userIds.single(), false)
        assertStoredCollapse(fixture.replyIds.single(), true)
        saveScreenshot("group-reopened-with-collapsed-reply")
    }

    @Test
    fun drawerAndViewModelRecreationRestoreBothCollapsedAndExpandedChoices() {
        val fixture = history()
        showDrawer(fixture)
        collapseReply()
        closeAndReopenDrawer()
        compose.onAllNodesWithContentDescription("展开AI回复").onFirst().assertIsDisplayed()
        recreateViewModel()
        compose.onAllNodesWithContentDescription("展开AI回复").onFirst().assertIsDisplayed()
        assertStoredCollapse(fixture.replyIds.single(), true)

        compose.onAllNodesWithContentDescription("展开AI回复").onFirst().performClick()
        waitForActions("收起AI回复", 1)
        compose.onAllNodesWithContentDescription("收起AI回复").onFirst().assertIsDisplayed()
        recreateViewModel()
        compose.onAllNodesWithContentDescription("收起AI回复").onFirst().assertIsDisplayed()
        compose.onAllNodesWithText("model:", substring = true).assertCountEquals(1)
        assertStoredCollapse(fixture.replyIds.single(), false)
        saveScreenshot("drawer-recreated-expanded")
    }

    @Test
    fun replyVersionsKeepTheirOwnCollapseChoice() {
        val fixture = history(variants = 2, cachedByReply = listOf(16_000, 24_000))
        showDrawer(fixture)
        collapseReply()
        compose.onNodeWithText("2/2").assertIsDisplayed()
        assertCollapsedUsage()
        saveScreenshot("collapsed-reply-usage")
        compose.onAllNodesWithContentDescription("上一个版本").onFirst().performScrollTo().performClick()
        waitForText("1/2")
        compose.onAllNodesWithContentDescription("收起AI回复").onFirst().assertIsDisplayed()
        compose.onNodeWithText("缓存命中率：50%", substring = true).assertExists()
        compose.onNodeWithText("命中率 75%").assertDoesNotExist()
        compose.onAllNodesWithContentDescription("下一个版本").onFirst().performClick()
        waitForText("2/2")
        compose.onAllNodesWithContentDescription("展开AI回复").onFirst().assertIsDisplayed()
        assertCollapsedUsage()
        compose.onAllNodesWithContentDescription("上一个版本").onFirst().performClick()
        waitForText("1/2")
        compose.onAllNodesWithContentDescription("收起AI回复").onFirst().assertIsDisplayed()
        assertStoredCollapse(fixture.replyIds.first(), false)
        assertStoredCollapse(fixture.replyIds.last(), true)
    }

    @Test
    fun collapsedChapterShowsOnlyTheSelectedVersionOfTheLastRound() {
        val fixture = history(rounds = 2, variants = 2, cachedByReply = listOf(8_000, 12_000, 24_000, 16_000))
        showDrawer(fixture)
        compose.onAllNodesWithContentDescription("上一个版本").onLast().performScrollTo().performClick()
        waitForText("1/2")
        compose.onAllNodesWithContentDescription("收起会话").onLast().performScrollTo().performClick()
        waitForText("命中率 75%")
        compose.onNodeWithText("末轮", useUnmergedTree = true).assertIsDisplayed()
        assertCollapsedUsage()
        saveScreenshot("collapsed-chapter-usage")
    }

    @Test
    fun standaloneAssistantRestoresCollapseAfterGroupAndDrawerRecreation() {
        val fixture = history(standalone = true, cachedByReply = listOf(24_000))
        showDrawer(fixture)
        compose.onAllNodesWithContentDescription("收起").onLast().performScrollTo().performClick()
        waitForActions("展开", 1)
        reopenGroup(fixture)
        compose.onAllNodesWithContentDescription("展开").assertCountEquals(1)
        recreateViewModel()
        compose.onAllNodesWithContentDescription("展开").assertCountEquals(1)
        assertCollapsedUsage()
        assertStoredCollapse(fixture.replyIds.single(), true)
    }

    private data class History(
        val bookId: Long,
        val chapterId: Long,
        val chapterTitle: String,
        val prompts: List<String>,
        val userIds: List<Long>,
        val replyIds: List<Long>
    )

    private fun history(
        rounds: Int = 1,
        bindChapter: Boolean = true,
        variants: Int = 1,
        standalone: Boolean = false,
        cachedByReply: List<Int> = emptyList()
    ): History = runBlocking {
        val bookId = container.bookRepository.createBook(
            title = "Collapse UI regression ${System.nanoTime()}", intro = "", coverPath = null,
            coverColor = 0, volumePrefix = "第%n卷", chapterPrefix = "第%n章"
        ).also { ownedBooks += it }
        val chapter = container.bookRepository.getChapters(bookId).first()
        val sessionId = container.database.chatDao().insertSession(
            ChatSession(title = "Collapse regression", bookId = bookId)
        ).also { ownedSessions += it }
        val prompts = mutableListOf<String>()
        val userIds = mutableListOf<Long>()
        val replyIds = mutableListOf<Long>()
        repeat(rounds) { round ->
            val messageChapterId = if (bindChapter) chapter.id else 0L
            val prompt = if (round == 0) "生成正文" else "续写第${round + 1}段"
            prompts += prompt
            val userId = if (standalone) 0L else container.database.chatDao().insertMessage(
                ChatMessage(sessionId = sessionId, role = ChatRole.USER, content = prompt, chapterId = messageChapterId)
            ).also { userIds += it }
            repeat(variants) { variant ->
                val cached = cachedByReply.getOrNull(replyIds.size)
                replyIds += container.database.chatDao().insertMessage(
                    ChatMessage(
                        sessionId = sessionId, role = ChatRole.ASSISTANT,
                        content = "雨停时，渡口只剩下一盏灯。细看才发现，提灯人一直站在水面上。\n第${round + 1}轮，第${variant + 1}版。",
                        replyToId = userId, variantIndex = variant, active = variant == variants - 1,
                        promptTokens = if (cached == null) 0 else 32_000,
                        completionTokens = if (cached == null) 0 else 1_800,
                        cachedTokens = cached ?: 0,
                        chapterId = messageChapterId
                    )
                )
            }
            val anchor = if (standalone) replyIds.last() else userId
            val key = if (bindChapter) "c:${chapter.id}:$anchor" else "r:$anchor"
            groupKeys += key
            container.prefs.setChatGroupExpanded(key, true)
        }
        History(bookId, chapter.id, chapter.title, prompts, userIds, replyIds)
    }

    private fun showDrawer(fixture: History) {
        compose.setContent {
            CompositionLocalProvider(LocalViewModelStoreOwner provides requireNotNull(owner)) {
                MaterialTheme {
                    Box(Modifier.width(400.dp).fillMaxSize()) {
                        AiAssistantDrawer(
                            visible = drawerVisible, bookId = fixture.bookId, chapterId = fixture.chapterId,
                            onDismiss = { drawerVisible = false }, onWriteToChapter = {}, onGeneratedSummary = {},
                            onPrevChapter = {}, onNextChapter = {}, onPreview = {}, onChapterRenamed = { _, _ -> }
                        )
                    }
                }
            }
        }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithContentDescription("收起会话").fetchSemanticsNodes().isNotEmpty() &&
                (fixture.userIds.isEmpty() || compose.onAllNodesWithText(fixture.prompts.last()).fetchSemanticsNodes().isNotEmpty())
        }
        compose.waitForIdle()
    }

    private fun conversationList() = compose.onNode(
        SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollToIndex)
    )

    private fun collapseReply() {
        compose.onAllNodesWithContentDescription("收起AI回复").onLast().performScrollTo().performClick()
        waitForActions("展开AI回复", 1)
        compose.onAllNodesWithContentDescription("展开AI回复").onLast().assertIsDisplayed()
    }

    // The group preference and message flags are observed asynchronously from DataStore and Room.
    private fun reopenGroup(fixture: History) {
        val header = compose.onAllNodesWithText(fixture.chapterTitle).onLast()
        header.performScrollTo().performClick()
        waitForActions("展开会话", 1)
        compose.onAllNodesWithContentDescription("展开AI回复").assertCountEquals(0)
        header.performClick()
        waitForActions("展开会话", 0)
    }

    private fun waitForActions(description: String, count: Int) {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes().size == count
        }
    }

    private fun waitForText(text: String) {
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(text).assertIsDisplayed()
    }

    private fun assertCollapsedUsage() {
        listOf("输入 32000", "输出 1800", "缓存读取 24000", "命中率 75%").forEach {
            compose.onNodeWithText(it, useUnmergedTree = true).assertIsDisplayed()
        }
        compose.onAllNodesWithText("model:", substring = true).assertCountEquals(0)
    }

    private fun closeAndReopenDrawer() {
        compose.runOnIdle { drawerVisible = false }
        compose.waitForIdle()
        compose.onAllNodesWithContentDescription("展开AI回复").assertCountEquals(0)
        compose.runOnIdle { drawerVisible = true }
        compose.waitForIdle()
    }

    private fun recreateViewModel() {
        compose.runOnIdle { drawerVisible = false }
        compose.waitForIdle()
        compose.runOnIdle {
            requireNotNull(owner).viewModelStore.clear()
            owner = newOwner()
            drawerVisible = true
        }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithContentDescription("收起会话").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
    }

    private fun assertStoredCollapse(messageId: Long, collapsed: Boolean) = runBlocking {
        withTimeout(5_000) {
            val message = requireNotNull(container.chatRepository.getMessage(messageId))
            container.chatRepository.observeMessages(message.sessionId).first { messages ->
                messages.any { it.id == messageId && it.contentCollapsed == collapsed }
            }
        }
        assertEquals(collapsed, container.chatRepository.getMessage(messageId)?.contentCollapsed)
    }

    private fun newOwner(): ViewModelStoreOwner {
        val store = ViewModelStore().also { stores += it }
        return object : ViewModelStoreOwner {
            override val viewModelStore = store
        }
    }

    private fun saveScreenshot(name: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val folder = requireNotNull(context.getExternalFilesDir("chat-collapse-regression")).apply { mkdirs() }
        File(folder, "$name.png").outputStream().use { stream ->
            compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
    }
}
