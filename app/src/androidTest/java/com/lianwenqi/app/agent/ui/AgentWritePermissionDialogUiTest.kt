package com.lianwenqi.app.agent.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.agent.data.entity.AgentWritePermissionPolicy
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AgentWritePermissionDialogUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun permissionDialogUsesAgentCardAndSelectsPolicy() {
        var policy by mutableStateOf(AgentWritePermissionPolicy.ASK_EVERY_TIME)
        var visible by mutableStateOf(true)
        compose.setContent {
            MaterialTheme {
                if (visible) {
                    AgentWritePolicyDialog(
                        current = policy,
                        onSelect = { policy = it; visible = false },
                        onDismiss = { visible = false }
                    )
                }
            }
        }

        compose.onNodeWithTag("history-dialog-card").assertIsDisplayed()
        compose.onNodeWithText("写入权限").assertIsDisplayed()
        compose.onNodeWithText("通用 → AI 工具 → 写入设置", substring = true).assertIsDisplayed()
        compose.onNodeWithText("即使选择「每次操作都询问」，也会直接替换整章正文", substring = true)
            .assertIsDisplayed()
        compose.onNodeWithText("用「写入章节正文」工具覆盖正文，都需逐项确认", substring = true)
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("每次操作都询问").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("一般写入自动执行").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("一般写入批量确认").performScrollTo().assertIsDisplayed().performClick()

        compose.runOnIdle {
            assertEquals(AgentWritePermissionPolicy.BATCH_CONFIRM, policy)
            assertEquals(false, visible)
        }
        compose.onNodeWithTag("history-dialog-card").assertDoesNotExist()
    }

    @Test
    fun completeButtonDismissesWithoutChangingPolicy() {
        var policy by mutableStateOf(AgentWritePermissionPolicy.ASK_EVERY_TIME)
        var visible by mutableStateOf(true)
        compose.setContent {
            MaterialTheme {
                if (visible) {
                    AgentWritePolicyDialog(
                        current = policy,
                        onSelect = { policy = it },
                        onDismiss = { visible = false }
                    )
                }
            }
        }

        compose.onNodeWithText("完成").performClick()
        compose.runOnIdle {
            assertEquals(AgentWritePermissionPolicy.ASK_EVERY_TIME, policy)
            assertEquals(false, visible)
        }
    }
}
