package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.data.entity.OutlineItem
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 只在隔离的 Compose 页面上操作，避免设备用户的书籍数据被更改。 */
@RunWith(AndroidJUnit4::class)
class BookDetailOutlineSelectionUiTest {
    @get:Rule val compose = createComposeRule()
    private val entries = listOf(
        OutlineItem(id = 1, bookId = 1, category = "CHARACTER", title = "主角", content = "人设一"),
        OutlineItem(id = 2, bookId = 1, category = "CHARACTER", title = "同伴", content = "人设二"),
        OutlineItem(id = 3, bookId = 1, category = "WORLD", title = "世界规则", content = "世界观")
    )

    private fun showPage(
        delete: suspend (List<Long>) -> Unit = {},
        move: suspend (List<Long>, String) -> Unit = { _, _ -> }
    ) {
        compose.setContent {
            MaterialTheme {
                var current by remember { mutableStateOf(entries) }
                Box(Modifier.width(440.dp).height(760.dp)) {
                    OutlineTab(
                        bookId = 1, outline = current, categories = listOf("CHARACTER", "WORLD"),
                        loadFields = { defaultOutlineFields(it) }, onSaveFields = { _, _ -> },
                        onAddCategory = {}, onDeleteCategory = {}, onRenameCategory = { _, _ -> },
                        onToggleCategoryPinned = {}, onToggleCategoryUpdatable = {},
                        onSave = {}, onDelete = {}, onMove = { _, _ -> },
                        onToggleUpdatable = {}, onTogglePinned = {},
                        onDeleteSelected = { ids ->
                            delete(ids)
                            current = current.filterNot { it.id in ids }
                        },
                        onMoveSelected = { ids, category ->
                            move(ids, category)
                            current = current.map { if (it.id in ids) it.copy(category = category) else it }
                        }
                    )
                }
            }
        }
    }

    private fun enterSelection() {
        compose.onNodeWithTag("outline-footer").performTouchInput {
            longClick(Offset(32f, height / 2f))
        }
    }

    @Test
    fun allLabelSelectsAllButChangingLabelClearsSelection() {
        showPage()
        enterSelection()
        compose.onNodeWithText("删除大纲").assertIsNotEnabled()
        compose.onNodeWithText("移动大纲").assertIsNotEnabled()
        compose.onNodeWithText("全选当前分类").performClick()
        compose.onNodeWithText("已选择3条大纲").assertIsDisplayed()
        compose.onNodeWithTag("outline-category-CHARACTER").performClick()
        compose.onNodeWithText("退出多选").assertDoesNotExist()
        compose.onNodeWithTag("outline-item-3").assertDoesNotExist()
        enterSelection()
        compose.onNodeWithText("全选当前分类").performClick()
        compose.onNodeWithTag("outline-item-1").assertIsOn()
        compose.onNodeWithTag("outline-item-2").assertIsOn()
        compose.onNodeWithText("已选择2条大纲").assertIsDisplayed()
        compose.onNodeWithText("取消全选").performClick()
        compose.onNodeWithTag("outline-item-1").assertIsOff()
        compose.onNodeWithText("删除大纲").assertIsNotEnabled()
    }

    @Test
    fun deletingRequiresConfirmationAndOnlyDeletesCurrentLabel() {
        var deleted = emptyList<Long>()
        showPage(delete = { deleted = it })
        compose.onNodeWithText("人设").performClick()
        enterSelection()
        compose.onNodeWithText("全选当前分类").performClick()
        compose.onNodeWithText("删除大纲").performClick()
        compose.onNodeWithText("确定删除 选中的 2 条大纲 吗？").assertIsDisplayed()
        compose.runOnIdle { assertEquals(emptyList<Long>(), deleted) }
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle { assertEquals(emptyList<Long>(), deleted) }
        compose.onNodeWithText("删除大纲").performClick()
        compose.onNodeWithText("删除").performClick()
        compose.runOnIdle { assertEquals(listOf(1L, 2L), deleted) }
        compose.onNodeWithText("全部").performClick()
        compose.onNodeWithTag("outline-item-3").assertIsDisplayed()
        compose.onNodeWithTag("outline-item-1").assertDoesNotExist()
    }

    @Test
    fun movingOnlyUsesSelectedItemsAndFailureKeepsSelectionForRetry() {
        var attempts = 0
        var moved = emptyList<Long>()
        showPage(move = { ids, destination ->
            attempts++
            if (attempts == 1) throw IllegalStateException("测试失败，请重试")
            assertEquals("WORLD", destination)
            moved = ids
        })
        compose.onNodeWithText("人设").performClick()
        enterSelection()
        compose.onNodeWithTag("outline-item-1").performClick()
        compose.onNodeWithText("移动大纲").performClick()
        compose.onAllNodesWithText("世界观").onLast().performClick()
        compose.onNodeWithTag("outline-item-1").assertIsOn()
        compose.onNodeWithTag("outline-item-2").assertIsOff()
        compose.onNodeWithText("移动大纲").performClick()
        compose.onAllNodesWithText("世界观").onLast().performClick()
        compose.runOnIdle { assertEquals(listOf(1L), moved) }
        compose.onNodeWithText("退出多选").assertDoesNotExist()
        compose.onNodeWithTag("outline-item-2").assertIsDisplayed()
        compose.onNodeWithTag("outline-item-1").assertDoesNotExist()
        compose.onNodeWithText("世界观").performClick()
        compose.onNodeWithTag("outline-item-1").assertIsDisplayed()
    }
}
