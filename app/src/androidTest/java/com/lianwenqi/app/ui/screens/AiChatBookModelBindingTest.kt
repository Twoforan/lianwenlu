package com.lianwenqi.app.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.AppContainer
import com.lianwenqi.app.LianWenQiApplication
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.ChatSession
import com.lianwenqi.app.data.entity.Provider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Integration tests for model selection across the two ordinary chat entry points. */
@RunWith(AndroidJUnit4::class)
class AiChatBookModelBindingTest {
    private lateinit var container: AppContainer
    private lateinit var prefs: com.lianwenqi.app.data.Prefs
    private val stores = mutableListOf<ViewModelStore>()
    private val viewModels = mutableListOf<AiChatViewModel>()
    private val ownedBooks = mutableSetOf<Long>()
    private val ownedModels = mutableSetOf<Long>()
    private val ownedProviders = mutableSetOf<Long>()
    private val ownedSessions = mutableSetOf<Long>()
    private var previousActiveModelId = 0L

    private var boundModelA = 0L
    private var boundModelB = 0L
    private var manualModel = 0L
    private var fallbackModel = 0L
    private var bookA = 0L
    private var bookB = 0L
    private var unboundBook = 0L
    private var chapterA = 0L

    @Before
    fun setUp() = runBlocking {
        container = ApplicationProvider.getApplicationContext<LianWenQiApplication>().container
        prefs = container.prefs
        previousActiveModelId = prefs.activeModelId.first()
        val providerId = container.database.providerDao().insert(
            Provider(name = "book-model-binding-test", baseUrl = "https://example.invalid")
        ).also { ownedProviders += it }
        boundModelA = createModel(providerId, "book-bound-A")
        boundModelB = createModel(providerId, "book-bound-B")
        manualModel = createModel(providerId, "manual-selection")
        fallbackModel = createModel(providerId, "global-fallback")
        bookA = createBook("model-book-A", boundModelA)
        bookB = createBook("model-book-B", boundModelB)
        unboundBook = createBook("model-book-unbound", 0L)
        chapterA = container.bookRepository.getChapters(bookA).first().id
        prefs.setActiveModelId(fallbackModel)
    }

    @After
    fun tearDown() = runBlocking {
        viewModels.mapNotNull { it.sessionId.value }.forEach { ownedSessions += it }
        withContext(Dispatchers.Main) { stores.forEach(ViewModelStore::clear) }

        val sessionRows = container.database.chatDao().observeSessions().first()
        sessionRows.filter { it.id in ownedSessions || it.bookId in ownedBooks }
            .forEach { container.chatRepository.deleteSession(it.id) }
        ownedBooks.forEach { container.bookRepository.deleteBook(it) }
        ownedModels.forEach { container.configRepository.deleteModel(it) }
        ownedProviders.forEach { container.database.providerDao().deleteById(it) }
        val restoreId = previousActiveModelId.takeIf { container.configRepository.getModel(it) != null } ?: 0L
        prefs.setActiveModelId(restoreId)
    }

    @Test
    fun editorSidePanelUsesTheFixedBooksBindingBeforeCreatingItsBookSession() = runBlocking {
        val vm = createViewModel(defaultBookId = bookA, fixedChapterId = chapterA, enableAiTools = false)

        withTimeout(10_000) { vm.activeModelId.first { it == boundModelA } }
        val sessionId = withTimeout(10_000) { vm.sessionId.first { it != null } }!!
        val session = requireNotNull(container.chatRepository.getSession(sessionId))
        assertEquals(bookA, session.bookId)
        assertEquals(boundModelA, session.modelId)
    }

    @Test
    fun selectingAnotherModelSurvivesSameBookContextRefresh() = runBlocking {
        val vm = createViewModel()
        withContext(Dispatchers.Main) { vm.selectBook(bookA) }
        withTimeout(10_000) { vm.activeModelId.first { it == boundModelA } }

        withContext(Dispatchers.Main) { vm.setModel(manualModel) }
        withTimeout(10_000) { vm.activeModelId.first { it == manualModel } }

        // Force a real context reload and wait for its changed chapter snapshot to arrive.
        val addedChapterId = container.bookRepository.createChapter(bookA)
        withContext(Dispatchers.Main) { vm.loadBookContext(bookA) }
        withTimeout(10_000) {
            vm.chapters.first { chapters -> chapters.any { it.id == addedChapterId } }
        }
        assertEquals(manualModel, vm.activeModelId.value)
        assertEquals(setOf(bookA), vm.selectedBookIds.value)
    }

    @Test
    fun rapidBookSwitchUsesTheLastBooksBinding() = runBlocking {
        val vm = createViewModel()
        withContext(Dispatchers.Main) {
            vm.selectBook(bookB)
            vm.selectBook(bookA)
        }

        withTimeout(10_000) { vm.selectedBookIds.first { it == setOf(bookA) } }
        withTimeout(10_000) { vm.activeModelId.first { it == boundModelA } }
        assertEquals(boundModelA, prefs.activeModelId.first())
    }

    @Test
    fun selectingBookAndCreatingANewChatInTheSameFrameUsesTheSelectedBooksModel() = runBlocking {
        val vm = createViewModel()
        withContext(Dispatchers.Main) {
            vm.selectBook(bookA)
            vm.newSession()
        }

        val sessionId = withTimeout(10_000) { vm.sessionId.first { it != null } }!!
        ownedSessions += sessionId
        withTimeout(10_000) { vm.activeModelId.first { it == boundModelA } }
        val created = requireNotNull(container.chatRepository.getSession(sessionId))
        // Navigation AI sessions remain unbound; the selected book still supplies their initial model.
        assertEquals(null, created.bookId)
        assertEquals(boundModelA, created.modelId)
    }

    @Test
    fun openingHistoryFromAnotherBookUsesThatBooksBindingWithoutRewritingHistoryModel() = runBlocking {
        val historyId = container.database.chatDao().insertSession(
            ChatSession(
                title = "cross-book-history",
                bookId = bookB,
                modelId = boundModelA
            )
        ).also { ownedSessions += it }
        val vm = createViewModel()

        withContext(Dispatchers.Main) { vm.openSession(historyId) }

        withTimeout(10_000) { vm.activeModelId.first { it == boundModelB } }
        assertEquals(historyId, vm.sessionId.value)
        val reopened = requireNotNull(container.chatRepository.getSession(historyId))
        assertEquals(bookB, reopened.bookId)
        // Binding chooses the active model, but must not mutate the saved conversation snapshot.
        assertEquals(boundModelA, reopened.modelId)
        assertNotNull(container.bookRepository.getBook(unboundBook))
        assertTrue(container.bookRepository.getBook(bookB)!!.aiModelId == boundModelB)
    }

    @Test
    fun switchingToABookSessionInAiChatPageMakesTheSidePanelBindIt() = runBlocking {
        val now = System.currentTimeMillis()
        val session2 = container.database.chatDao().insertSession(
            ChatSession(title = "会话2", bookId = bookA, updatedAt = now - 60_000)
        ).also { ownedSessions += it }
        val session1 = container.database.chatDao().insertSession(
            ChatSession(title = "会话1", bookId = bookA, updatedAt = now - 120_000)
        ).also { ownedSessions += it }
        val pageVm = createViewModel()

        withContext(Dispatchers.Main) { pageVm.openSession(session1) }
        withTimeout(10_000) {
            while (container.chatRepository.getBookSession(bookA)?.id != session1) delay(20)
        }

        val sideVm = createViewModel(defaultBookId = bookA, fixedChapterId = chapterA, enableAiTools = false)
        val boundId = withTimeout(10_000) { sideVm.sessionId.first { it != null } }
        assertEquals(session1, boundId)
        assertEquals(session1, container.chatRepository.getBookSession(bookA)?.id)
        assertTrue(container.chatRepository.getSession(session2) != null)
    }

    private suspend fun createModel(providerId: Long, name: String): Long =
        container.database.aiModelDao().insert(
            AiModel(providerId = providerId, name = name, alias = name)
        ).also { ownedModels += it }

    private suspend fun createBook(title: String, modelId: Long): Long =
        container.bookRepository.createBook(
            title = title,
            intro = "intro-$title",
            coverPath = null,
            coverColor = 0xFF3F51B5.toInt(),
            volumePrefix = "Volume %n",
            chapterPrefix = "Chapter %n",
            aiModelId = modelId
        ).also { ownedBooks += it }

    private suspend fun createViewModel(
        defaultBookId: Long? = null,
        fixedChapterId: Long? = null,
        enableAiTools: Boolean = true
    ): AiChatViewModel = withContext(Dispatchers.Main) {
        val store = ViewModelStore().also { stores += it }
        val owner = object : ViewModelStoreOwner {
            override val viewModelStore: ViewModelStore = store
        }
        ViewModelProvider(owner, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                AiChatViewModel(
                    container = container,
                    defaultBookId = defaultBookId,
                    fixedChapterId = fixedChapterId,
                    enableAiTools = enableAiTools
                ) as T
        })[AiChatViewModel::class.java].also { viewModels += it }
    }
}
