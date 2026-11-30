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
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Regression coverage for external chapter renames reaching existing AI chat view models. */
@RunWith(AndroidJUnit4::class)
class AiChatChapterRenameTest {
    private lateinit var container: AppContainer
    private val viewModelStores = mutableListOf<ViewModelStore>()
    private val ownedBooks = mutableSetOf<Long>()
    private val ownedSessions = mutableSetOf<Long>()

    @Before
    fun setUp() {
        container = ApplicationProvider.getApplicationContext<LianWenQiApplication>().container
    }

    @After
    fun tearDown() = runBlocking {
        viewModelStores.forEach { store ->
            withContext(Dispatchers.Main) { store.clear() }
        }
        ownedSessions.forEach { container.chatRepository.deleteSession(it) }
        ownedBooks.forEach { container.bookRepository.deleteBook(it) }
    }

    @Test
    fun detailAndEditorRenamesRefreshRegularAndChapterChatViewModels() = runBlocking {
        val bookId = createBook("Rename sources")
        val chapter = container.bookRepository.getChapters(bookId).first()
        val (sessionId, messageId) = createHistory(bookId, chapter.id)
        val regularVm = newChatViewModel()
        val chapterSideVm = newChatViewModel(defaultBookId = bookId, fixedChapterId = chapter.id)

        withContext(Dispatchers.Main) { regularVm.openSession(sessionId) }
        withTimeout(10_000) {
            regularVm.messages.first { messages -> messages.any { it.id == messageId } }
        }
        awaitChapter(regularVm, chapter.id)
        awaitChapter(chapterSideVm, chapter.id)

        val detailVm = newBookDetailViewModel(bookId)
        val detailTitle = "detail-renamed-${chapter.id}"
        withContext(Dispatchers.Main) { detailVm.renameChapter(chapter, detailTitle) }.join()
        awaitChapterTitle(regularVm, chapter.id, detailTitle)
        awaitChapterTitle(chapterSideVm, chapter.id, detailTitle)

        val afterDetailRename = requireNotNull(container.bookRepository.getChapter(chapter.id))
        val editorVm = newChapterEditorViewModel(bookId, chapter.id)
        val editorTitle = "editor-renamed-${chapter.id}"
        withContext(Dispatchers.Main) {
            editorVm.saveNow(
                title = editorTitle,
                summary = afterDetailRename.summary,
                content = afterDetailRename.content,
                cursor = afterDetailRename.lastCursor
            )
        }.join()
        awaitChapterTitle(regularVm, chapter.id, editorTitle)
        awaitChapterTitle(chapterSideVm, chapter.id, editorTitle)

        assertEquals(sessionId, regularVm.sessionId.value)
        assertEquals(listOf(messageId), container.chatRepository.getMessages(sessionId).map { it.id })
        assertEquals(sessionId, container.chatRepository.getSession(sessionId)?.id)
    }

    @Test
    fun renamingOldBookAfterSwitchDoesNotMixItsChaptersIntoCurrentBookOrDeleteHistory() = runBlocking {
        val bookA = createBook("Switch source A")
        val bookB = createBook("Switch source B")
        val chapterA = container.bookRepository.getChapters(bookA).first()
        val chapterB = container.bookRepository.getChapters(bookB).first()
        val (historyId, messageId) = createHistory(bookA, chapterA.id)
        val originalSession = container.chatRepository.getSession(historyId)
        val originalMessages = container.chatRepository.getMessages(historyId)
        val vm = newChatViewModel(defaultBookId = bookA)

        withContext(Dispatchers.Main) { vm.openSession(historyId) }
        withTimeout(10_000) {
            vm.chapters.first { chapters -> chapters.any { it.id == chapterA.id } }
        }
        withTimeout(10_000) {
            vm.messages.first { messages -> messages.any { it.id == messageId } }
        }

        withContext(Dispatchers.Main) { vm.selectBook(bookB) }
        withTimeout(10_000) { vm.selectedBookIds.first { it == setOf(bookB) } }
        val replacementSessionId = requireNotNull(withTimeout(10_000) {
            vm.sessionId.first { it != null && it != historyId }
        })
        ownedSessions += replacementSessionId
        withTimeout(10_000) {
            vm.chapters.first { chapters ->
                chapters.isNotEmpty() && chapters.all { it.bookId == bookB } && chapters.any { it.id == chapterB.id }
            }
        }

        val unexpectedOldBookChapter = async {
            withTimeoutOrNull(1_500) {
                vm.chapters.first { chapters -> chapters.any { it.id == chapterA.id } }
            }
        }
        val detailVm = newBookDetailViewModel(bookA)
        val oldBookTitle = "old-book-renamed-${chapterA.id}"
        withContext(Dispatchers.Main) { detailVm.renameChapter(chapterA, oldBookTitle) }.join()
        withTimeout(10_000) {
            container.bookRepository.observeChapters(bookA).first { chapters ->
                chapters.any { it.id == chapterA.id && it.title == oldBookTitle }
            }
        }

        assertNull("A chapter from the old book must not re-enter the selected book context", unexpectedOldBookChapter.await())
        assertTrue(vm.chapters.value.isNotEmpty())
        assertTrue(vm.chapters.value.all { it.bookId == bookB })
        assertEquals(originalSession, container.chatRepository.getSession(historyId))
        assertEquals(originalMessages, container.chatRepository.getMessages(historyId))
    }

    private suspend fun createBook(label: String): Long = container.bookRepository.createBook(
        title = "AiChat chapter rename $label",
        intro = "",
        coverPath = null,
        coverColor = 0,
        volumePrefix = "Volume %n",
        chapterPrefix = "Chapter %n"
    ).also { ownedBooks += it }

    private suspend fun createHistory(bookId: Long, chapterId: Long): Pair<Long, Long> {
        val sessionId = container.database.chatDao().insertSession(
            ChatSession(
                title = "Chapter rename history $bookId",
                bookId = bookId,
                chapterId = chapterId,
                prefix = "{\"initialized\":true}"
            )
        ).also { ownedSessions += it }
        val messageId = container.database.chatDao().insertMessage(
            ChatMessage(
                sessionId = sessionId,
                role = ChatRole.USER,
                content = "History stays intact after chapter rename",
                chapterId = chapterId
            )
        )
        return sessionId to messageId
    }

    private suspend fun newChatViewModel(
        defaultBookId: Long? = null,
        fixedChapterId: Long? = null
    ): AiChatViewModel = newViewModel(AiChatViewModel::class.java) {
        AiChatViewModel(
            container = container,
            defaultBookId = defaultBookId,
            fixedChapterId = fixedChapterId,
            enableAiTools = false
        )
    }

    private suspend fun newBookDetailViewModel(bookId: Long): BookDetailViewModel =
        newViewModel(BookDetailViewModel::class.java) { BookDetailViewModel(container, bookId) }

    private suspend fun newChapterEditorViewModel(bookId: Long, chapterId: Long): ChapterEditorViewModel =
        newViewModel(ChapterEditorViewModel::class.java) {
            ChapterEditorViewModel(container, bookId, chapterId)
        }

    private suspend fun <T : ViewModel> newViewModel(
        modelClass: Class<T>,
        create: () -> T
    ): T {
        val store = ViewModelStore().also { viewModelStores += it }
        return withContext(Dispatchers.Main) {
            val owner = object : ViewModelStoreOwner {
                override val viewModelStore: ViewModelStore = store
            }
            ViewModelProvider(owner, object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <VM : ViewModel> create(requestedClass: Class<VM>): VM = create() as VM
            })[modelClass]
        }
    }

    private suspend fun awaitChapter(vm: AiChatViewModel, chapterId: Long) {
        withTimeout(10_000) { vm.chapters.first { chapters -> chapters.any { it.id == chapterId } } }
    }

    private suspend fun awaitChapterTitle(vm: AiChatViewModel, chapterId: Long, title: String) {
        withTimeout(10_000) {
            vm.chapters.first { chapters -> chapters.any { it.id == chapterId && it.title == title } }
        }
    }
}
