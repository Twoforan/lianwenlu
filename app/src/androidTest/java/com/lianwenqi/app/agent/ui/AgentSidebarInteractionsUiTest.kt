package com.lianwenqi.app.agent.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AgentSidebarInteractionsUiTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun clickingBlankAreaClosesRenameWithoutSavingEdits() {
        var saves = 0
        rule.setContent {
            MaterialTheme {
                var open by remember { mutableStateOf(true) }
                var title by remember { mutableStateOf("新任务") }
                Box(Modifier.fillMaxSize()) {
                    if (open) AgentRenameSessionDialog(title, { title = it }, { open = false }, { saves++ })
                }
            }
        }
        rule.onNodeWithContentDescription("任务标题").performTextReplacement("尚未保存")
        rule.onNodeWithText("保存").assertIsDisplayed()
        rule.onNodeWithTag("history-dialog-card").performTouchInput { click(Offset(width / 2f, 2f)) }
        rule.onNodeWithText("保存").assertIsDisplayed()
        rule.onNodeWithTag("history-dialog-overlay").performTouchInput { click(Offset(2f, 2f)) }
        rule.onNodeWithText("修改任务标题").assertDoesNotExist()
        rule.runOnIdle { assertEquals(0, saves) }
    }

    @Test
    fun renameSaveStillInvokesOriginalConfirmation() {
        var confirmed = ""
        rule.setContent {
            MaterialTheme {
                var title by remember { mutableStateOf("新任务") }
                AgentRenameSessionDialog(title, { title = it }, {}, { confirmed = title })
            }
        }
        rule.onNodeWithContentDescription("任务标题").performTextReplacement("新的创作任务")
        rule.onNodeWithText("保存").performClick()
        rule.runOnIdle { assertEquals("新的创作任务", confirmed) }
    }
}
