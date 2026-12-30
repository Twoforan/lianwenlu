package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.data.OUTLINE_HEAD_LABEL
import com.lianwenqi.app.data.encodeOutlineFields
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.app.ui.theme.AppTypography
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 在隔离页面上长按真实分类标签，截图包含原生 Popup，不访问用户数据库。 */
@RunWith(AndroidJUnit4::class)
class BookDetailOutlineCategoryMenuUiTest {
    @get:Rule val compose = createComposeRule()
    private var pinnedCategory: String? = null
    private var updatableCategory: String? = null

    @Test
    fun lightMenuMatchesShelfAndKeepsAllFourActions() {
        showPage(dark = false)
        openMenu()
        assertMenu()
        saveScreenshot("outline-category-menu-light.png")
        menuItem("常驻化").performClick()
        compose.runOnIdle { assertEquals("STORY", pinnedCategory) }
        compose.onNodeWithTag("outline-category-menu").assertDoesNotExist()
        openMenu()
        menuItem("取消常驻化").assertIsDisplayed()
        menuItem("可更新").performClick()
        compose.runOnIdle { assertEquals("STORY", updatableCategory) }
        openMenu()
        menuItem("取消可更新").assertIsDisplayed()
        menuItem("编辑名称").performClick()
        compose.onNodeWithText("编辑标签名称").assertIsDisplayed()
        compose.onNodeWithText("取消").performClick()
        openMenu()
        menuItem("删除").performClick()
        compose.onNodeWithText("该标签下的 1 条内容也会被一并删除。").assertIsDisplayed()
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithTag("outline-category-STORY").assertIsDisplayed()
    }

    @Test
    fun darkMenuShowsEnabledStateAndDismissesOnBack() {
        showPage(dark = true)
        openMenu()
        assertMenu()
        menuItem("取消常驻化").assertIsDisplayed()
        menuItem("取消可更新").assertIsDisplayed()
        saveScreenshot("outline-category-menu-dark.png")
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithTag("outline-category-menu").fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithTag("outline-category-menu").assertDoesNotExist()
        compose.onNodeWithTag("outline-category-STORY").assertIsDisplayed()
    }

    private fun showPage(dark: Boolean) {
        compose.setContent {
            MaterialTheme(
                colorScheme = if (dark) darkColorScheme() else lightColorScheme(),
                typography = AppTypography
            ) {
                var entries by remember {
                    mutableStateOf(listOf(OutlineItem(
                        id = 1, bookId = 1, category = "STORY", title = "第一卷 · 初入江湖",
                        content = encodeOutlineFields(listOf(
                            OUTLINE_HEAD_LABEL to "第一卷 · 初入江湖",
                            "梗概" to "山城少年循着一封旧信离开故乡，在渡口结识同伴，也第一次发现家族往事的线索。",
                            "主线" to "寻找失踪的师父，逐步揭开旧信背后的秘密。"
                        )), pinned = dark, updatable = dark
                    )))
                }
                Column(Modifier.fillMaxSize().background(bookDetailColors().page)) {
                    BookDetailHeader(onBack = {}, descending = false, onSort = {}, onToggleOrder = {})
                    BookDetailSummary(
                        book = Book(title = "山海来信", coverColor = 0xFF395664.toInt()),
                        chapterCount = 11, wordCount = 114514, canContinue = true,
                        onEdit = {}, onNewChapter = {}, onNewVolume = {}, onContinue = {}
                    )
                    BookDetailTabs(
                        modifier = Modifier.weight(1f),
                        pagerState = rememberPagerState(initialPage = 1, pageCount = { 2 }),
                        catalogContent = {},
                        outlineContent = {
                            OutlineTab(
                                bookId = 1, outline = entries,
                                categories = listOf("STORY", "CHARACTER", "WORLD", "INSPIRATION"),
                                loadFields = { defaultOutlineFields(it) }, onSaveFields = { _, _ -> },
                                onAddCategory = {}, onDeleteCategory = {}, onRenameCategory = { _, _ -> },
                                onToggleCategoryPinned = { category ->
                                    pinnedCategory = category
                                    entries = entries.map { it.copy(pinned = !it.pinned) }
                                },
                                onToggleCategoryUpdatable = { category ->
                                    updatableCategory = category
                                    entries = entries.map { it.copy(updatable = !it.updatable) }
                                },
                                onSave = {}, onDelete = {}, onMove = { _, _ -> },
                                onToggleUpdatable = {}, onTogglePinned = {}
                            )
                        }
                    )
                }
            }
        }
    }

    private fun openMenu() {
        compose.onNodeWithTag("outline-category-STORY").performTouchInput { longClick() }
        compose.waitForIdle()
    }

    private fun menuItem(text: String) = compose.onNode(
        hasText(text) and hasAnyAncestor(hasTestTag("outline-category-menu"))
    )

    private fun assertMenu() {
        compose.onNodeWithTag("outline-category-menu").assertIsDisplayed().assertWidthIsEqualTo(131.dp)
        menuItem("编辑名称").assertIsDisplayed().assertHeightIsEqualTo(34.dp)
        menuItem("删除").assertIsDisplayed()
    }

    private fun saveScreenshot(name: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.waitForIdleSync()
        val image = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        val directory = requireNotNull(instrumentation.targetContext.getExternalFilesDir("ui-test-screenshots"))
        check(directory.isDirectory || directory.mkdirs())
        File(directory, name).outputStream().use {
            assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
        image.recycle()
    }
}
