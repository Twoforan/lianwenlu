package com.lianwenqi.app.ui.screens

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.data.OutlineVersionInfo
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OutlineVersionListUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun onlyHistoryIsCountedAndEachSavedVersionHasItsOwnDeleteAction() {
        val original = OutlineVersionInfo(1, 42, true, null, "原始大纲", 1000, 1)
        val first = OutlineVersionInfo(2, 42, false, 11, "第一卷", 2000, 2)
        val last = first.copy(id = 3, createdAt = 4000)
        var opened: OutlineVersionInfo? = null
        var deleted: OutlineVersionInfo? = null
        compose.setContent {
            MaterialTheme {
                VersionListDialog("山海之间", listOf(original, last, first), false, {}, { opened = it }, {}, {}, { deleted = it })
            }
        }
        fun deletes() = compose.onAllNodesWithContentDescription("删除版本", substring = true)
        deletes().assertCountEquals(0)
        compose.onNodeWithText("2 个版本").performClick()
        deletes().assertCountEquals(2)
        compose.onAllNodesWithText("卷压缩 ·", substring = true)[0].performClick()
        deletes()[1].performClick()
        compose.runOnIdle {
            assertEquals(last, opened)
            assertEquals(first, deleted)
        }
        compose.onNodeWithText("2 个版本").performClick()
        deletes().assertCountEquals(0)
    }
}
