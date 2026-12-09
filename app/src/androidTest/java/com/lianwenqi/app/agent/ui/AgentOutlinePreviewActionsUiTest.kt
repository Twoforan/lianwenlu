package com.lianwenqi.app.agent.ui

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.agent.preview.AgentContentPreview
import com.lianwenqi.app.agent.preview.AgentContentPreviewCodec
import com.lianwenqi.app.agent.preview.AgentContentPreviewType
import com.lianwenqi.app.agent.preview.AgentPreviewOutlineItem
import com.lianwenqi.app.data.encodeOutlineFields
import com.lianwenqi.app.ui.theme.AppTypography
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 预览卡片管理操作必须跟随草稿保存/取消，删除后不能串改相邻卡片。 */
@RunWith(AndroidJUnit4::class)
class AgentOutlinePreviewActionsUiTest {
    @get:Rule val compose = createComposeRule()
    private val initial = AgentContentPreview(
        type = AgentContentPreviewType.OUTLINE,
        title = "潮汐旧信 · 大纲",
        outlineItems = listOf(
            AgentPreviewOutlineItem("CHARACTER", "沈知微", encodeOutlineFields(listOf(
                "显示标签" to "沈知微", "身份" to "旧城药师", "性格" to "外冷内热，重情重义"
            ))),
            AgentPreviewOutlineItem("自定义支线", "失踪的旧信", "信封上的印记指向潮汐旧城。")
        )
    )

    @Test
    fun moveAndIndependentFlagsSurviveSaveAndReopen() {
        var saved: AgentContentPreview? = null
        compose.setContent {
            MaterialTheme(typography = AppTypography) {
                var stored by remember { mutableStateOf(initial) }
                var opened by remember { mutableStateOf(true) }
                AgentContentPreviewButton(901L, stored) { opened = true }
                if (opened) AgentContentPreviewDialog(stored, false, null,
                    onSave = {
                        stored = requireNotNull(AgentContentPreviewCodec.decode(AgentContentPreviewCodec.encode(it)))
                        saved = stored
                        opened = false
                    }, onDismiss = { opened = false })
            }
        }
        compose.onNodeWithTag("agent_preview_save").assertTextEquals("确认写入")
        screenshot("outline-restored-all")
        compose.onNodeWithTag("agent_preview_category_CHARACTER").performClick()
        compose.onNodeWithContentDescription("移动到其他分类").assertIsDisplayed()
        compose.onNodeWithContentDescription("删除大纲条目").assertIsDisplayed()
        compose.onNodeWithText("常驻化").assertIsOff().performClick().assertIsOn()
        compose.onNodeWithText("可更新").assertIsOff().performClick().assertIsOn()
        compose.onNodeWithText("常驻化").performClick().assertIsOff()
        compose.onNodeWithText("可更新").assertIsOn()
        compose.onNodeWithText("常驻化").performClick().assertIsOn()
        screenshot("outline-restored-actions")
        compose.onNodeWithContentDescription("移动到其他分类").performClick()
        compose.onNode(hasText("自定义支线") and !hasTestTag("agent_preview_category_自定义支线")).assertIsDisplayed()
        screenshot("outline-move-label-menu")
        compose.onNode(hasText("灵感库") and !hasTestTag("agent_preview_category_INSPIRATION")).performClick()
        compose.onNodeWithTag("agent_preview_category_INSPIRATION").assertIsSelected()
        compose.onNodeWithTag("agent_preview_outline_item_0").assertIsDisplayed()
        compose.onNodeWithText("常驻化").assertIsOn()
        compose.onNodeWithText("可更新").assertIsOn()
        compose.runOnIdle { assertNull(saved) }
        compose.onNodeWithTag("agent_preview_save").performClick()
        compose.runOnIdle {
            val item = requireNotNull(saved).outlineItems.first()
            assertEquals("INSPIRATION", item.category)
            assertTrue(item.pinned && item.updatable)
            assertEquals(initial.outlineItems[1], saved?.outlineItems?.get(1))
        }
        compose.onNodeWithTag("agent_preview_button_901").performClick()
        compose.onNodeWithTag("agent_preview_category_INSPIRATION").performScrollTo().performClick()
        compose.onNodeWithText("常驻化").assertIsOn()
        compose.onNodeWithText("可更新").assertIsOn()
    }

    @Test
    fun deleteConfirmationKeepsOtherCardsEditableAndPreventsEmptyWrite() {
        var saved: AgentContentPreview? = null
        compose.setContent {
            MaterialTheme(typography = AppTypography) {
                AgentContentPreviewDialog(initial, false, null, onSave = { saved = it }, onDismiss = {})
            }
        }
        compose.onNodeWithTag("agent_preview_category_CHARACTER").performClick()
        compose.onNodeWithContentDescription("删除大纲条目").performClick()
        compose.onNodeWithTag("agent_preview_outline_delete_cancel").performClick()
        compose.onNodeWithTag("agent_preview_outline_item_0").assertIsDisplayed()
        compose.onNodeWithContentDescription("删除大纲条目").performClick()
        compose.onNodeWithTag("agent_preview_outline_delete_confirm").performClick()
        compose.onNodeWithTag("agent_preview_outline_empty").assertIsDisplayed()
        compose.onNodeWithTag("agent_preview_category_自定义支线").performClick()
        compose.onNodeWithTag("agent_preview_outline_item_1").assertIsDisplayed()
        compose.onNodeWithContentDescription("编辑大纲条目").performClick()
        compose.onNodeWithTag("agent_preview_outline_field_1").performTextReplacement("删除邻居后仍可修改正确的条目")
        compose.onNodeWithTag("agent_preview_outline_edit_apply").performClick()
        compose.onNodeWithTag("agent_preview_save").performClick()
        compose.runOnIdle {
            assertEquals(1, saved?.outlineItems?.size)
            assertEquals("失踪的旧信", saved?.outlineItems?.single()?.title)
            assertEquals("删除邻居后仍可修改正确的条目", saved?.outlineItems?.single()?.content)
        }
        compose.onNodeWithContentDescription("删除大纲条目").performClick()
        compose.onNodeWithTag("agent_preview_outline_delete_confirm").performClick()
        compose.onNodeWithTag("agent_preview_outline_empty").assertIsDisplayed()
        compose.onNodeWithTag("agent_preview_save").assertIsNotEnabled()
        compose.runOnIdle {
            assertEquals(1, saved?.outlineItems?.size)
            assertEquals("删除邻居后仍可修改正确的条目", saved?.outlineItems?.single()?.content)
        }
    }

    @Test
    fun cancelDiscardsMovesFlagsAndDeletion() {
        var saved: AgentContentPreview? = null
        compose.setContent {
            MaterialTheme(typography = AppTypography) {
                var opened by remember { mutableStateOf(true) }
                AgentContentPreviewButton(902L, initial) { opened = true }
                if (opened) AgentContentPreviewDialog(initial, false, null,
                    onSave = { saved = it }, onDismiss = { opened = false })
            }
        }
        compose.onNodeWithTag("agent_preview_category_CHARACTER").performClick()
        compose.onNodeWithText("常驻化").performClick()
        compose.onNodeWithText("可更新").performClick()
        compose.onNodeWithContentDescription("移动到其他分类").performClick()
        compose.onNode(hasText("灵感库") and !hasTestTag("agent_preview_category_INSPIRATION")).performClick()
        compose.onNodeWithContentDescription("删除大纲条目").performClick()
        compose.onNodeWithTag("agent_preview_outline_delete_confirm").performClick()
        compose.onNodeWithTag("agent_preview_cancel").performClick()
        compose.runOnIdle { assertNull(saved) }
        compose.onNodeWithTag("agent_preview_button_902").performClick()
        compose.onNodeWithTag("agent_preview_category_CHARACTER").performClick()
        compose.onNodeWithTag("agent_preview_outline_item_0").assertIsDisplayed()
        compose.onNodeWithText("常驻化").assertIsOff()
        compose.onNodeWithText("可更新").assertIsOff()
    }

    @Test
    fun savingIgnoresCardMutations() {
        var saving by mutableStateOf(true)
        var saved: AgentContentPreview? = null
        compose.setContent {
            MaterialTheme(typography = AppTypography) {
                AgentContentPreviewDialog(initial, saving, null, onSave = { saved = it }, onDismiss = {})
            }
        }
        compose.onNodeWithTag("agent_preview_category_CHARACTER").performClick()
        compose.onNodeWithText("常驻化").performClick().assertIsOff()
        compose.onNodeWithText("可更新").performClick().assertIsOff()
        compose.onNodeWithContentDescription("移动到其他分类").performClick()
        compose.onNodeWithText("移动「沈知微」到其他标签").assertDoesNotExist()
        compose.onNodeWithContentDescription("删除大纲条目").performClick()
        compose.onNodeWithTag("agent_preview_outline_delete_confirm").assertDoesNotExist()
        compose.runOnIdle { saving = false }
        compose.onNodeWithTag("agent_preview_save").performClick()
        compose.runOnIdle { assertEquals(initial, saved) }
    }

    private fun screenshot(name: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val directory = File(instrumentation.targetContext.filesDir, "agent-flow-screenshots")
        check(directory.isDirectory || directory.mkdirs())
        val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        File(directory, "$name.png").outputStream().use {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
        bitmap.recycle()
    }
}
