package com.lianwenqi.app.ui.screens

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.AppContainer
import com.lianwenqi.app.LianWenQiApplication
import com.lianwenqi.app.data.GroupFilterPage
import com.lianwenqi.app.data.SortMode
import com.lianwenqi.app.ui.theme.LianWenQiTheme
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Real shelf UI and Room data; all mutations are limited to owned rows and restored preferences. */
@RunWith(AndroidJUnit4::class)
class BookshelfInteractionTest {
    @get:Rule val compose = createComposeRule()

    private lateinit var container: AppContainer
    private lateinit var vm: BookshelfViewModel
    private val store = ViewModelStore()
    private val owner = object : ViewModelStoreOwner {
        override val viewModelStore: ViewModelStore = store
    }
    private val ownedBooks = mutableListOf<FixtureBook>()
    private val ownedGroups = mutableListOf<Long>()
    private var groupId = 0L
    private var savedPreferences: SavedPreferences? = null
    private var renderShelf by mutableStateOf(true)
    private var contentStarted = false
    private val openedDetails = CopyOnWriteArrayList<Long>()
    private val openedPreviews = CopyOnWriteArrayList<Pair<Long, Long>>()

    @Before
    fun setUp() = runBlocking {
        container = ApplicationProvider.getApplicationContext<LianWenQiApplication>().container
        val prefs = container.prefs
        savedPreferences = SavedPreferences(
            sortMode = prefs.sortMode.first(),
            sortAsc = prefs.sortAsc.first(),
            listMode = prefs.listMode.first(),
            previewMode = prefs.shelfPreviewMode.first(),
            nightMode = prefs.nightMode.first(),
            groupFilter = prefs.groupFilter(GroupFilterPage.BOOKSHELF, container.appScope)
                .selection.filterNotNull().first().groupId
        )
        prefs.setSortMode(SortMode.TIME.name)
        prefs.setSortAsc(false)
        prefs.setListMode(true)
        prefs.setShelfPreviewMode(false)
        prefs.setNightMode(false)

        container.database.withTransaction {
            // A short label exercises the chip's minimum width, where start alignment used to show.
            groupId = container.bookRepository.createGroup(GROUP_NAME).also { ownedGroups += it }
            repeat(BOOK_COUNT) { index ->
                val title = String.format(Locale.ROOT, "Shelf regression %02d", index)
                val id = container.bookRepository.createBook(
                    title = title,
                    intro = "Owned shelf interaction fixture",
                    coverPath = null,
                    coverColor = 0,
                    volumePrefix = "Fixture volume %n",
                    chapterPrefix = "Fixture chapter %n",
                    groupId = groupId
                )
                val time = FIXTURE_EPOCH + ((index * 7 + 5) % BOOK_COUNT) * 60_000L
                val book = checkNotNull(container.bookRepository.getBook(id))
                // Do not use updateBook: it deliberately replaces updatedAt with wall-clock time.
                container.database.bookDao().update(book.copy(updatedAt = time))
                ownedBooks += FixtureBook(id, title, time)
            }
        }
        vm = withContext(Dispatchers.Main) {
            ViewModelProvider(owner, object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    BookshelfViewModel(container) as T
            })[BookshelfViewModel::class.java].also { it.setGroupFilter(groupId) }
        }
    }

    @After
    fun tearDown() {
        try {
            if (contentStarted) {
                compose.runOnUiThread { renderShelf = false }
                compose.waitForIdle()
            }
        } finally {
            runBlocking {
                withContext(Dispatchers.Main) { store.clear() }
                if (::container.isInitialized) {
                    try {
                        ownedBooks.forEach { container.bookRepository.deleteBook(it.id) }
                    } finally {
                        try {
                            ownedGroups.forEach { container.bookRepository.deleteGroup(it) }
                        } finally {
                            savedPreferences?.let { saved ->
                                container.prefs.setSortMode(saved.sortMode)
                                container.prefs.setSortAsc(saved.sortAsc)
                                container.prefs.setListMode(saved.listMode)
                                container.prefs.setShelfPreviewMode(saved.previewMode)
                                container.prefs.setNightMode(saved.nightMode)
                                container.prefs.groupFilter(GroupFilterPage.BOOKSHELF, container.appScope)
                                    .select(saved.groupFilter).join()
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    fun listSortChangesReturnToTopAndDoNotReanchorAfterTheQuery() {
        exerciseSortChanges(listMode = true)
    }

    @Test
    fun gridSortChangesReturnToTopAndDoNotReanchorAfterTheQuery() {
        exerciseSortChanges(listMode = false)
    }

    @Test
    fun editPreviewAndDetailsMenuDispatchCorrectlyInBothLayoutsAndBatchModeStillSelects() {
        openShelf(listMode = true)
        val target = expectedBooks(SortMode.TIME, false).first()
        val firstChapterId = runBlocking {
            container.bookRepository.getChapters(target.id).first().id
        }

        for (listMode in listOf(true, false)) {
            switchLayout(listMode)
            val tag = layoutTag(listMode)
            openedDetails.clear()
            openedPreviews.clear()

            bookNode(target, tag).performClick()
            assertEquals(listOf(target.id), openedDetails.toList())
            assertTrue(openedPreviews.isEmpty())

            togglePreview(enabled = true)
            bookNode(target, tag).performClick()
            compose.waitUntil(TIMEOUT_MS) { openedPreviews.size == 1 }
            assertEquals(listOf(target.id to firstChapterId), openedPreviews.toList())
            assertEquals(listOf(target.id), openedDetails.toList())

            bookNode(target, tag).performTouchInput { longClick() }
            compose.onNodeWithText("预览本书").assertDoesNotExist()
            compose.onNodeWithText("进入详情").performClick()
            compose.waitForIdle()
            assertEquals(listOf(target.id, target.id), openedDetails.toList())
            assertEquals(listOf(target.id to firstChapterId), openedPreviews.toList())
            togglePreview(enabled = false)
        }

        // Preview mode must not bypass the existing batch selection handler.
        togglePreview(enabled = true)
        val detailsBeforeSelection = openedDetails.toList()
        val previewsBeforeSelection = openedPreviews.toList()
        toolbarMore().performClick()
        compose.onNodeWithText("批量管理").performClick()
        bookNode(target, GRID_TAG).performClick()
        compose.onAllNodesWithText("已选 1 本")[0].assertIsDisplayed()
        assertEquals(detailsBeforeSelection, openedDetails.toList())
        assertEquals(previewsBeforeSelection, openedPreviews.toList())
    }

    @Test
    fun shortAndDefaultGroupLabelsAreCenteredAndModeButtonRemains31Dp() {
        openShelf(listMode = true)
        assertGroupLabelCentered(GROUP_NAME)
        compose.runOnUiThread { vm.setGroupFilter(null) }
        compose.waitForIdle()
        assertGroupLabelCentered("全部分组")

        val mode = compose.onNodeWithContentDescription("切换到预览模式")
        mode.assertIsDisplayed().assertWidthIsEqualTo(31.dp).assertHeightIsEqualTo(31.dp)
        val modeBounds = mode.fetchSemanticsNode().boundsInRoot
        val sortBounds = compose.onNodeWithContentDescription("排序方式").fetchSemanticsNode().boundsInRoot
        assertTrue("The mode switch stays to the right of sorting", modeBounds.left >= sortBounds.right)
    }

    private fun exerciseSortChanges(listMode: Boolean) {
        openShelf(listMode)
        // Give the inactive layout a stale position too; a sort must reset both states.
        switchLayout(!listMode)
        scrollAway(layoutTag(!listMode))
        switchLayout(listMode)
        val tag = layoutTag(listMode)
        val steps = listOf(
            SortStep("按名称", SortMode.NAME, false),
            SortStep("正序", SortMode.NAME, true),
            SortStep("按时间", SortMode.TIME, true),
            SortStep("倒序", SortMode.TIME, false)
        )
        for (step in steps) {
            scrollAway(tag)
            compose.onNodeWithContentDescription("排序方式").performClick()
            compose.onNodeWithText(step.menuText).performClick()
            awaitAppliedSort(step.mode, step.asc)
            assertStaysAtTop(tag, expectedBooks(step.mode, step.asc).first())
        }

        switchLayout(!listMode)
        assertStaysAtTop(layoutTag(!listMode), expectedBooks(SortMode.TIME, false).first())
        switchLayout(listMode)
        scrollAway(tag)
        val beforeRefresh = scrollPosition(tag)
        val changedBook = ownedBooks.last()
        val marker = "Owned fixture refresh: $listMode"
        runBlocking {
            val book = checkNotNull(container.bookRepository.getBook(changedBook.id))
            container.database.bookDao().update(book.copy(intro = marker))
        }
        compose.waitUntil(TIMEOUT_MS) {
            vm.shelfBooks.value?.books?.any { it.book.id == changedBook.id && it.book.intro == marker } == true
        }
        compose.waitForIdle()
        repeat(4) {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            assertEquals("An ordinary data refresh preserves the scroll position", beforeRefresh, scrollPosition(tag), 0.001f)
        }
    }

    private fun openShelf(listMode: Boolean) {
        runBlocking { container.prefs.setListMode(listMode) }
        contentStarted = true
        compose.setContent {
            if (renderShelf) {
                CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                    LianWenQiTheme(darkTheme = false) {
                        BookshelfScreen(
                            onOpenBook = { openedDetails += it },
                            onPreviewBook = { bookId, chapterId -> openedPreviews += bookId to chapterId },
                            onOpenAi = {}
                        )
                    }
                }
            }
        }
        awaitAppliedSort(SortMode.TIME, false)
        compose.waitUntil(TIMEOUT_MS) { vm.listMode.value == listMode && !vm.previewMode.value }
        compose.onNodeWithText("共${BOOK_COUNT}本").assertIsDisplayed()
        compose.onNodeWithTag(layoutTag(listMode)).assertIsDisplayed()
    }

    private fun awaitAppliedSort(mode: SortMode, asc: Boolean) {
        val expectedIds = expectedBooks(mode, asc).map { it.id }
        compose.waitUntil(TIMEOUT_MS) {
            val state = vm.shelfBooks.value
            state != null && state.sortMode == mode && state.sortAsc == asc &&
                state.books.filter { it.book.groupId == groupId }.map { it.book.id } == expectedIds
        }
        compose.waitForIdle()
    }

    private fun switchLayout(listMode: Boolean) {
        if (vm.listMode.value != listMode) {
            toolbarMore().performClick()
            compose.onNodeWithText(if (listMode) "列表模式" else "图墙模式").performClick()
            compose.waitUntil(TIMEOUT_MS) { vm.listMode.value == listMode }
        }
        compose.waitForIdle()
        compose.onNodeWithTag(layoutTag(listMode)).assertIsDisplayed()
    }

    private fun togglePreview(enabled: Boolean) {
        val description = if (enabled) "切换到预览模式" else "切换到编辑模式"
        compose.onNodeWithContentDescription(description).performClick()
        compose.waitUntil(TIMEOUT_MS) { vm.previewMode.value == enabled }
        compose.waitForIdle()
        compose.onNodeWithContentDescription(if (enabled) "切换到编辑模式" else "切换到预览模式").assertIsDisplayed()
    }

    private fun scrollAway(tag: String) {
        compose.onNodeWithTag(tag).performScrollToIndex(12)
            .performSemanticsAction(SemanticsActions.ScrollBy) { scroll -> scroll(0f, 37f) }
        compose.waitForIdle()
        assertTrue("The fixture must really be scrolled before changing sort", scrollPosition(tag) > 0f)
    }

    private fun assertStaysAtTop(tag: String, firstBook: FixtureBook) {
        repeat(6) {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            // Lazy list/grid semantics expose zero only when index and item offset are both zero.
            assertEquals("The applied sort must stay at the top on subsequent frames", 0f, scrollPosition(tag), 0.0001f)
            bookNode(firstBook, tag).assertIsDisplayed()
        }
    }

    private fun scrollPosition(tag: String): Float =
        compose.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()

    private fun bookNode(book: FixtureBook, tag: String): SemanticsNodeInteraction = compose.onNode(
        hasText(book.title) and hasClickAction() and hasAnyAncestor(hasTestTag(tag))
    )

    private fun toolbarMore(): SemanticsNodeInteraction = compose.onNode(
        hasContentDescription("更多") and !hasAnyAncestor(hasTestTag(LIST_TAG) or hasTestTag(GRID_TAG))
    )

    private fun assertGroupLabelCentered(label: String) {
        val chip = compose.onNodeWithTag(GROUP_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val text = compose.onNode(
            hasText(label) and hasAnyAncestor(hasTestTag(GROUP_TAG)),
            useUnmergedTree = true
        ).fetchSemanticsNode().boundsInRoot
        assertEquals("$label: horizontally centered", chip.center.x, text.center.x, 1.5f)
        assertEquals("$label: vertically centered", chip.center.y, text.center.y, 1.5f)
    }

    private fun expectedBooks(mode: SortMode, asc: Boolean): List<FixtureBook> {
        val ordered = when (mode) {
            SortMode.TIME -> ownedBooks.sortedBy { it.updatedAt }
            SortMode.NAME -> ownedBooks.sortedBy { it.title }
        }
        return if (asc) ordered else ordered.reversed()
    }

    private fun layoutTag(listMode: Boolean) = if (listMode) LIST_TAG else GRID_TAG

    private data class FixtureBook(val id: Long, val title: String, val updatedAt: Long)
    private data class SortStep(val menuText: String, val mode: SortMode, val asc: Boolean)
    private data class SavedPreferences(
        val sortMode: String,
        val sortAsc: Boolean,
        val listMode: Boolean,
        val previewMode: Boolean,
        val nightMode: Boolean,
        val groupFilter: Long?
    )

    private companion object {
        const val BOOK_COUNT = 24
        const val GROUP_NAME = "组"
        const val FIXTURE_EPOCH = 1_700_000_000_000L
        const val TIMEOUT_MS = 20_000L
        const val LIST_TAG = "bookshelf-list"
        const val GRID_TAG = "bookshelf-grid"
        const val GROUP_TAG = "bookshelf-group-filter"
    }
}
