package com.lianwenqi.app.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.BookGroup
import com.lianwenqi.app.ui.theme.AppTypography
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BookFormDefaultGroupUiTest {
    @get:Rule val compose = createComposeRule()
    private val groups = listOf(BookGroup(id = 11L, name = "当前筛选组"), BookGroup(id = 22L, name = "其他分组"))
    private var submitted: BookFormResult? = null

    private fun show(defaultGroupId: Long?, initial: Book? = null) {
        compose.setContent {
            MaterialTheme(typography = AppTypography) {
                BookFormDialog(
                    dialogTitle = "分组测试", initial = initial, groups = groups,
                    defaultGroupId = defaultGroupId,
                    onPickCover = { _, callback -> callback(null) }, onCreateGroup = { 0L },
                    onConfirm = { submitted = it }, onDismiss = {}
                )
            }
        }
        if (initial == null) compose.onAllNodes(hasSetTextAction(), useUnmergedTree = true)[0]
            .performScrollTo().performTextReplacement("新书")
    }

    private fun submit(edit: Boolean = false) {
        compose.onNodeWithText(if (edit) "保存" else "添加书籍").performClick()
    }

    @Test fun selectedFilterIsPreselectedAndSubmitted() {
        show(11L)
        compose.onNodeWithText("当前筛选组").performScrollTo().assertIsDisplayed()
        submit()
        compose.runOnIdle { assertEquals(11L, submitted?.groupId) }
    }

    @Test fun userCanChangeDefaultToAnotherGroup() {
        show(11L)
        compose.onNodeWithText("当前筛选组").performScrollTo().performClick()
        compose.onNodeWithText("其他分组").performClick()
        submit()
        compose.runOnIdle { assertEquals(22L, submitted?.groupId) }
    }

    @Test fun userCanClearThePreselectedGroup() {
        show(11L)
        compose.onNodeWithText("当前筛选组").performScrollTo().performClick()
        compose.onNodeWithText("不分组").performClick()
        submit()
        compose.runOnIdle { assertEquals(null, submitted?.groupId) }
    }

    @Test fun ungroupedFilterDoesNotBecomeARealGroupId() {
        show(-1L)
        submit()
        compose.runOnIdle { assertEquals(null, submitted?.groupId) }
    }

    @Test fun editingUngroupedBookDoesNotInheritTheFilter() {
        show(11L, Book(id = 7L, title = "原书", groupId = null))
        submit(edit = true)
        compose.runOnIdle { assertEquals(null, submitted?.groupId) }
    }
}
