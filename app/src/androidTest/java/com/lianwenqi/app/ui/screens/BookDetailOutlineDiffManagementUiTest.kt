package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.data.entity.VolumeOutlineSuggestion
import com.lianwenqi.app.data.entity.VolumeOutlineUpdate
import com.lianwenqi.app.data.volume.OutlineApplySummary
import com.lianwenqi.app.data.volume.OutlineOperation
import com.lianwenqi.app.data.volume.OutlineSuggestionStatus
import com.lianwenqi.app.data.volume.OutlineUpdateStatus
import com.lianwenqi.app.ui.theme.LianWenQiTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 使用内存建议和假回调，不创建数据库、ViewModel 或网络请求。 */
@RunWith(AndroidJUnit4::class)
class BookDetailOutlineDiffManagementUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun nothingIsSelectedByDefaultAndSelectAllOnlyIncludesSafePendingSuggestions() {
        val appliedBatches = mutableListOf<List<Long>>()
        val suggestions = listOf(
            suggestion(1L, OutlineOperation.ADD),
            suggestion(2L, OutlineOperation.UPDATE),
            suggestion(3L, OutlineOperation.DELETE),
            suggestion(4L, OutlineOperation.UPDATE, OutlineSuggestionStatus.CONFLICT),
            suggestion(5L, OutlineOperation.UPDATE, OutlineSuggestionStatus.INVALID),
            suggestion(6L, OutlineOperation.UPDATE, OutlineSuggestionStatus.LOW_CONFIDENCE),
            suggestion(7L, OutlineOperation.UNKNOWN)
        )
        showDialog(suggestions, appliedBatches)

        val checkboxes = compose.onAllNodes(isToggleable(), useUnmergedTree = true)
        checkboxes.assertCountEquals(suggestions.size)
        suggestions.indices.forEach { checkboxes[it].assertIsOff() }
        checkboxes[3].assertIsNotEnabled()
        checkboxes[4].assertIsNotEnabled()
        compose.onNodeWithText("确认（0）").assertIsNotEnabled()

        compose.onNodeWithText("全选（不含删除）").performScrollTo().performClick()
        checkboxes[0].assertIsOn()
        checkboxes[1].assertIsOn()
        (2..6).forEach { checkboxes[it].assertIsOff() }
        compose.onNodeWithText("确认（2）").assertIsDisplayed()
        saveDialogImage("book-outline-diff-selected")

        compose.onNodeWithText("全部取消").performScrollTo().performClick()
        suggestions.indices.forEach { checkboxes[it].assertIsOff() }
        compose.onNodeWithText("确认（0）").assertIsNotEnabled()
        compose.onNodeWithText("全选（不含删除）").performScrollTo().performClick()
        compose.onNodeWithText("确认（2）").performClick()
        compose.runOnIdle {
            assertEquals(listOf(listOf(1L, 2L)), appliedBatches)
        }
    }

    @Test
    fun deletionRequiresExplicitSecondConfirmationBeforeApplyCallback() {
        val appliedBatches = mutableListOf<List<Long>>()
        showDialog(listOf(suggestion(9L, OutlineOperation.DELETE)), appliedBatches)
        val checkbox = compose.onAllNodes(isToggleable(), useUnmergedTree = true)[0]
        checkbox.assertIsOff().performScrollTo().performClick()
        compose.onNodeWithText("确认（1）").performClick()
        compose.onNodeWithText("确认删除 1 条大纲？").assertIsDisplayed()
        compose.runOnIdle { assertTrue(appliedBatches.isEmpty()) }
        saveDialogImage("book-outline-diff-delete-confirmation")

        // 取消二次确认不会应用，也不会丢失用户的勾选。
        compose.onNodeWithText("取消").performClick()
        checkbox.assertIsOn()
        compose.runOnIdle { assertTrue(appliedBatches.isEmpty()) }
        compose.onNodeWithText("确认（1）").performClick()
        compose.runOnIdle { assertTrue(appliedBatches.isEmpty()) }
        compose.onNodeWithText("确认删除并写入").performClick()
        compose.runOnIdle {
            assertEquals(listOf(listOf(9L)), appliedBatches)
        }
    }

    private fun showDialog(
        suggestions: List<VolumeOutlineSuggestion>,
        appliedBatches: MutableList<List<Long>>
    ) {
        val update = VolumeOutlineUpdate(
            id = 70L,
            sessionId = 80L,
            bookId = 90L,
            volumeId = 100L,
            mode = "ASK",
            status = OutlineUpdateStatus.READY,
            scopeIds = "101,102",
            scopeLabel = "当前卷相关大纲"
        )
        compose.setContent {
            LianWenQiTheme(darkTheme = false) {
                OutlineDiffDialog(
                    sessionId = update.sessionId,
                    update = update,
                    suggestions = suggestions,
                    onApply = { ids ->
                        appliedBatches += ids.toList()
                        OutlineApplySummary(applied = ids.size)
                    },
                    onEditContent = { _, _ -> },
                    onRetry = {},
                    onLater = {},
                    onDiscard = {}
                )
            }
        }
    }

    private fun suggestion(
        id: Long,
        operation: String,
        status: String = OutlineSuggestionStatus.PENDING
    ) = VolumeOutlineSuggestion(
        id = id,
        updateId = 70L,
        sessionId = 80L,
        suggestionIndex = id.toInt(),
        operation = operation,
        targetOutlineItemId = if (operation == OutlineOperation.ADD) null else 100L + id,
        category = "角色",
        title = "差异建议 $id：长标题也应换行展示，保留清晰的操作和状态信息",
        oldContent = if (operation == OutlineOperation.ADD) "" else "这是原始大纲内容。",
        newContent = if (operation == OutlineOperation.DELETE) "" else "这是供作者核对的建议内容。",
        reason = "根据本卷剧情补充大纲，最终由作者选择是否写入。",
        confidence = if (status == OutlineSuggestionStatus.LOW_CONFIDENCE) 0.4 else 0.9,
        status = status
    )

    private fun saveDialogImage(name: String) {
        compose.waitForIdle()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = requireNotNull(context.getExternalFilesDir("ui-test-screenshots"))
        check(directory.isDirectory || directory.mkdirs())
        val bitmap = compose.onAllNodes(isDialog()).onLast().captureToImage().asAndroidBitmap()
        File(directory, "$name.png").outputStream().use { stream ->
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream))
        }
    }
}
