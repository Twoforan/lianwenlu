package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.data.OUTLINE_HEAD_LABEL
import com.lianwenqi.app.data.encodeOutlineFields
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.OutlineItem
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** 在隔离的 Compose 页面里验证大纲分类/条目交互，不读写书籍数据库。 */
@RunWith(AndroidJUnit4::class)
class BookDetailOutlinePageUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun categorySwitchingAndMovingPreserveTheItemAndRenderNewIcons() {
        compose.setContent {
            MaterialTheme {
                var entries by remember {
                    mutableStateOf(
                        listOf(
                            OutlineItem(
                                id = 1, bookId = 1, category = "STORY", title = "第一卷 · 初入江湖",
                                content = encodeOutlineFields(listOf(
                                    OUTLINE_HEAD_LABEL to "第一卷 · 初入江湖",
                                    "梗概" to "山城少年循着一封旧信离开故乡，在渡口结识同伴，也第一次发现家族往事的线索。",
                                    "主线" to "寻找失踪的师父，逐步揭开旧信背后的秘密。"
                                )), pinned = true, updatable = true
                            )
                        )
                    )
                }
                Column(Modifier.width(440.dp).height(720.dp).background(bookDetailColors().page).testTag("outline-preview")) {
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
                                onToggleCategoryPinned = {}, onToggleCategoryUpdatable = {},
                                onSave = {}, onDelete = {},
                                onMove = { item, category -> entries = entries.map { if (it.id == item.id) it.copy(category = category) else it } },
                                onToggleUpdatable = { item -> entries = entries.map { if (it.id == item.id) it.copy(updatable = !it.updatable) else it } },
                                onTogglePinned = { item -> entries = entries.map { if (it.id == item.id) it.copy(pinned = !it.pinned) else it } }
                            )
                        }
                    )
                }
            }
        }
        compose.onNodeWithText("第一卷 · 初入江湖").assertIsDisplayed()
        compose.onNodeWithContentDescription("编辑大纲条目").assertIsDisplayed()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        File(context.getExternalFilesDir(null), "book-outline-preview.png").outputStream().use {
            compose.onNodeWithTag("outline-preview").captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        compose.onNodeWithContentDescription("移动到其他分类").performClick()
        // 弹窗内的分类项与页签同名，选择最晚弹出的那一项。
        compose.onAllNodesWithText("世界观").onLast().performClick()
        compose.onNodeWithText("世界观").performClick().assertIsSelected()
        compose.onNodeWithText("第一卷 · 初入江湖").assertIsDisplayed()
        compose.onNodeWithText("常驻化").assertIsOn().performClick()
        compose.onNodeWithText("常驻化").assertIsOff().performClick()
        compose.onNodeWithText("常驻化").assertIsOn()
        compose.onNodeWithText("可更新").assertIsOn().performClick()
        compose.onNodeWithText("可更新").assertIsOff().performClick()
        compose.onNodeWithText("可更新").assertIsOn()
    }
}
