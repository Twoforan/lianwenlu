package com.lianwenqi.app.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.AppContainer
import com.lianwenqi.app.LianWenQiApplication
import com.lianwenqi.app.data.entity.ChatMessage
import com.lianwenqi.app.data.entity.ChatRole
import com.lianwenqi.app.data.entity.ChatSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Uses real Room sessions and the same ViewModel as the normal AI chat page. */
@RunWith(AndroidJUnit4::class)
class AiChatBookSwitchTest {
    private lateinit var container: AppContainer
    private lateinit var vm: AiChatViewModel
    private val store = ViewModelStore()
    private val ownedSessions = mutableSetOf<Long>()
    private val ownedBooks = mutableListOf<Long>()
    private var bookA = 0L
    private var bookB = 0L
    private var chapterA = 0L
    private var historyId = 0L
    private var messageId = 0L

    @Before
    fun setUp() = runBlocking {
        container = ApplicationProvider.getApplicationContext<LianWenQiApplication>().container
        bookA = createBook("Book switch A")
        bookB = createBook("Book switch B")
        chapterA = container.bookRepository.getChapters(bookA).first().id
        historyId = container.database.chatDao().insertSession(
            ChatSession(
                title = "Book switch history",
                bookId = bookA,
                chapterId = chapterA,
                prefix = "{\"initialized\":true}"
            )
        ).also { ownedSessions += it }
        messageId = container.database.chatDao().insertMessage(
            ChatMessage(
                sessionId = historyId,
                role = ChatRole.USER,
                content = "A historical chapter conversation",
                chapterId = chapterA
            )
        )
        val owner = object : ViewModelStoreOwner {
            override val viewModelStore = store
        }
        vm = withContext(Dispatchers.Main) {
            ViewModelProvider(owner, object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    AiChatViewModel(container) as T
            })[AiChatViewModel::class.java]
        }
    }

    @After
    fun tearDown() = runBlocking {
        withContext(Dispatchers.Main) { store.clear() }
        ownedSessions.forEach { container.chatRepository.deleteSession(it) }
        ownedBooks.forEach { container.bookRepository.deleteBook(it) }
    }

    @Test
    fun switchingBookAfterOpeningHistoryShowsANewEmptyConversationAndKeepsHistory() = runBlocking {
        openHistory()
        val originalSession = container.chatRepository.getSession(historyId)
        val originalMessages = container.chatRepository.getMessages(historyId)
        withContext(Dispatchers.Main) {
            vm.editingUserMessageId.value = messageId
            vm.beginPendingReply(messageId)
            vm.streamingContent.value = "old streaming response"
            vm.selectBook(bookB)
        }

        val newId = awaitNewSession(historyId)
        withTimeout(10_000) { vm.messages.first { it.isEmpty() } }
        withTimeout(10_000) { vm.chapters.first { it.isNotEmpty() && it.all { c -> c.bookId == bookB } } }
        assertEquals(setOf(bookB), vm.selectedBookIds.value)
        assertEquals(0L, vm.editingUserMessageId.value)
        assertEquals(0L, vm.pendingReplyToId.value)
        assertEquals(0L, vm.replyToReveal.value)
        assertEquals("", vm.streamingContent.value)
        assertEquals(originalSession, container.chatRepository.getSession(historyId))
        assertEquals(originalMessages, container.chatRepository.getMessages(historyId))
        assertNotNull(container.bookRepository.getChapter(chapterA))
        val newSession = requireNotNull(container.chatRepository.getSession(newId))
        assertNull(newSession.bookId)
        assertNull(newSession.chapterId)
        assertEquals("", newSession.prefix)

        // The original history remains reopenable with its original chapter and messages.
        openHistory()
        assertEquals(historyId, vm.sessionId.value)
    }

    @Test
    fun choosingTheHistorysOwnBookDoesNotReplaceIt() = runBlocking {
        openHistory()
        withContext(Dispatchers.Main) { vm.selectBook(bookA) }
        assertSessionUnchanged(historyId)
        assertEquals(listOf(messageId), container.chatRepository.getMessages(historyId).map { it.id })
    }

    @Test
    fun unboundConversationIsKeptForTheSameBookButReplacedForAnotherBook() = runBlocking {
        withContext(Dispatchers.Main) {
            vm.selectBook(bookA)
            vm.newSession()
        }
        val firstId = awaitNewSession(null)
        withContext(Dispatchers.Main) { vm.selectBook(bookA) }
        assertSessionUnchanged(firstId)

        withContext(Dispatchers.Main) { vm.selectBook(bookB) }
        val secondId = awaitNewSession(firstId)
        assertTrue(container.chatRepository.getMessages(secondId).isEmpty())
        assertNotNull(container.chatRepository.getSession(firstId))
    }

    @Test
    fun rapidBookSelectionDiscardsTheSupersededSwitch() = runBlocking {
        openHistory()
        withContext(Dispatchers.Main) {
            vm.selectBook(bookB)
            vm.selectBook(bookA)
        }
        assertSessionUnchanged(historyId)
        assertEquals(setOf(bookA), vm.selectedBookIds.value)
    }

    private suspend fun createBook(title: String): Long = container.bookRepository.createBook(
        title, "", null, 0, "Volume %n", "Chapter %n"
    ).also { ownedBooks += it }

    private suspend fun openHistory() {
        withContext(Dispatchers.Main) { vm.openSession(historyId) }
        withTimeout(10_000) { vm.messages.first { messages -> messages.any { it.id == messageId } } }
    }

    private suspend fun awaitNewSession(previousId: Long?): Long = withTimeout(10_000) {
        requireNotNull(vm.sessionId.first { it != null && it != previousId })
    }.also { ownedSessions += it }

    private suspend fun assertSessionUnchanged(expectedId: Long) {
        val changed = withTimeoutOrNull(1_000) { vm.sessionId.first { it != expectedId } }
        assertNull("Selecting the same book must keep the current session", changed)
        assertEquals(expectedId, vm.sessionId.value)
    }
}
