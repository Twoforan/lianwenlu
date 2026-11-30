package com.lianwenqi.app.ui.screens

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.AppContainer
import com.lianwenqi.app.LianWenQiApplication
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Exercise the real detail screen inside a navigation stack using only owned test data. */
@RunWith(AndroidJUnit4::class)
class BookDetailBackNavigationTest {
    @get:Rule val compose = createComposeRule()

    private lateinit var container: AppContainer
    private lateinit var backDispatcher: OnBackPressedDispatcher
    private var bookId: Long? = null

    @Before
    fun setUp() = runBlocking {
        container = ApplicationProvider.getApplicationContext<LianWenQiApplication>().container
        bookId = container.bookRepository.createBook(
            title = BOOK_TITLE,
            intro = "",
            coverPath = null,
            coverColor = 0,
            volumePrefix = "Test volume %n",
            chapterPrefix = "Test chapter %n"
        )
    }

    @After
    fun tearDown() {
        runBlocking { bookId?.let { container.bookRepository.deleteBook(it) } }
    }

    @Test
    fun systemBackFromBatchManagementReturnsToDetailBeforeBookshelf() {
        openDetail()
        openBatchManagement()
        compose.onNodeWithText("Test chapter 1").performClick()
        compose.onNodeWithText("批量管理(1)").assertIsDisplayed()

        pressSystemBack()
        assertDetail()
        // Re-entering also verifies that the former handler and selection are gone.
        openBatchManagement()
        compose.onNodeWithText("批量管理(0)").assertIsDisplayed()
        pressSystemBack()
        assertDetail()
        pressSystemBack()
        compose.onNodeWithText("测试书架").assertIsDisplayed()
    }

    @Test
    fun systemBackFromVolumeSortingReturnsToDetailAndReleasesBackHandler() {
        openDetail()
        compose.onNodeWithContentDescription("排序分卷").performClick()
        compose.onNodeWithText("排序分卷").assertIsDisplayed()

        pressSystemBack()
        assertDetail()
        pressSystemBack()
        compose.onNodeWithText("测试书架").assertIsDisplayed()
    }

    @Test
    fun toolbarBackAndSortDoneStillReturnToDetail() {
        openDetail()
        openBatchManagement()
        compose.onNodeWithContentDescription("返回").performClick()
        assertDetail()
        compose.onNodeWithContentDescription("排序分卷").performClick()
        compose.onNodeWithContentDescription("返回").performClick()
        assertDetail()
        compose.onNodeWithContentDescription("排序分卷").performClick()
        compose.onNodeWithText("完成").performClick()
        assertDetail()
    }

    private fun openDetail() {
        val id = requireNotNull(bookId)
        compose.setContent {
            val dispatcher = checkNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
            SideEffect { backDispatcher = dispatcher }
            MaterialTheme {
                val navigation = rememberNavController()
                NavHost(navigation, startDestination = "shelf") {
                    composable("shelf") {
                        TextButton(onClick = { navigation.navigate("book") }) { Text("测试书架") }
                    }
                    composable("book") {
                        BookDetailScreen(
                            bookId = id,
                            onBack = { navigation.popBackStack() },
                            onOpenChapter = {}
                        )
                    }
                }
            }
        }
        compose.onNodeWithText("测试书架").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Test chapter 1").fetchSemanticsNodes().isNotEmpty()
        }
        assertDetail()
    }

    private fun openBatchManagement() {
        compose.onNodeWithText("Test chapter 1").performTouchInput { longClick() }
        compose.onNodeWithText("批量管理").performClick()
        compose.onNodeWithText("批量管理(0)").assertIsDisplayed()
    }

    private fun pressSystemBack() {
        compose.runOnUiThread { backDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    private fun assertDetail() {
        compose.onAllNodesWithText(BOOK_TITLE)[0].assertIsDisplayed()
        compose.onNodeWithText("目录").assertIsDisplayed()
        compose.onNodeWithText("Test chapter 1").assertIsDisplayed()
        compose.onNodeWithText("测试书架").assertDoesNotExist()
    }

    private companion object {
        const val BOOK_TITLE = "Back navigation regression book"
    }
}
