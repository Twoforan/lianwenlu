package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.data.OUTLINE_HEAD_LABEL
import com.lianwenqi.app.data.encodeOutlineFields
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.app.ui.theme.AppTypography
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 卡片使用内存数据，验证字段预览、完整展开与动作回调，并导出整卡截图供设计核对。 */
@RunWith(AndroidJUnit4::class)
class BookDetailOutlineCardUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun structuredPreviewShowsTwoFieldsAndCanExpandAndCollapseTheRest() {
        showCard(listOf(
            "身份" to "身份详细情况",
            "性格" to "性格详细情况",
            "经历" to "沈知微曾独自渡过忘川，循着旧信找到失踪的同伴。"
        ))

        compose.onNodeWithText("沈知微").assertIsDisplayed()
        compose.onNodeWithText("身份详细情况").assertIsDisplayed()
        compose.onNodeWithText("性格详细情况").assertIsDisplayed()
        compose.onNodeWithText("经历").assertDoesNotExist()
        compose.onNodeWithText("常驻化").assertIsOn()
        compose.onNodeWithText("可更新").assertIsOff()
        saveCardImage("light-collapsed")

        compose.onNodeWithText("身份详细情况", useUnmergedTree = true).performTouchInput { click() }
        compose.onNodeWithText("经历").assertIsDisplayed()
        compose.onNodeWithText("沈知微曾独自渡过忘川，循着旧信找到失踪的同伴。").assertIsDisplayed()
        compose.onNodeWithText("身份详细情况").assertIsDisplayed()
        compose.onNodeWithText("性格详细情况").assertIsDisplayed()
        saveCardImage("light-expanded")

        compose.onNodeWithText("沈知微", useUnmergedTree = true).performTouchInput { click() }
        compose.onNodeWithText("经历").assertDoesNotExist()
        compose.onNodeWithText("身份详细情况").assertIsDisplayed()
        compose.onNodeWithText("性格详细情况").assertIsDisplayed()
        compose.onNodeWithText("点击展开全部").performClick()
        compose.onNodeWithText("沈知微曾独自渡过忘川，循着旧信找到失踪的同伴。").assertIsDisplayed()
    }

    @Test
    fun twoFieldsStillOfferExpansionWhenALongValueOverflowsOnANarrowDarkCard() {
        val identity = "身份详细情况：沈知微是隐居山城的药师，也曾是负责守护旧信的渡口使者。" +
            "为了寻找失踪的同伴，她循着信中的线索穿过忘川，在江湖纷争中守住自己的承诺。"
        showCard(listOf("身份" to identity, "性格" to "性格详细情况"), dark = true, width = 280.dp)

        compose.onNodeWithText("常驻化").assertIsOn()
        compose.onNodeWithText("可更新").assertIsOff()
        val collapsed = textLayout(identity)
        assertEquals("收起时长字段只预览一行", 1, collapsed.lineCount)
        assertTrue("长字段预览应实际发生省略", collapsed.hasVisualOverflow)
        compose.onNodeWithText("点击展开全部").assertIsDisplayed()
        saveCardImage("dark-narrow-collapsed")

        compose.onNodeWithText(identity, useUnmergedTree = true).performTouchInput { click() }
        val expanded = textLayout(identity)
        assertTrue("即使只有两个字段，展开也应恢复长值的多行正文", expanded.lineCount > 1)
        assertFalse("展开后长值不应继续省略", expanded.hasVisualOverflow)
        compose.onNodeWithText("性格详细情况").assertIsDisplayed()
        compose.onNodeWithContentDescription("编辑大纲条目").assertIsDisplayed()
        saveCardImage("dark-narrow-expanded")

        compose.onNodeWithText("收起").performClick()
        assertEquals(1, textLayout(identity).lineCount)
        assertTrue(textLayout(identity).hasVisualOverflow)
        compose.onNodeWithText("点击展开全部").assertIsDisplayed()
    }

    @Test
    fun cardActionsInvokeOnlyTheirMatchingCallbacks() {
        val calls = mutableListOf<String>()
        showCard(
            listOf("身份" to "身份详细情况", "性格" to "性格详细情况", "经历" to "经历详细情况"),
            onMove = { calls += "move" },
            onDelete = { calls += "delete" },
            onEdit = { calls += "edit" },
            onTogglePinned = { calls += "pin" },
            onToggleUpdatable = { calls += "update" }
        )
        compose.onNodeWithText("点击展开全部").assertIsDisplayed()
        val actions = listOf(
            compose.onNodeWithContentDescription("移动到其他分类"),
            compose.onNodeWithContentDescription("删除大纲条目"),
            compose.onNodeWithText("常驻化"),
            compose.onNodeWithText("可更新"),
            compose.onNodeWithText("编辑")
        )
        actions.forEach { action ->
            action.performTouchInput { click() }
            compose.onNodeWithText("经历详细情况").assertDoesNotExist()
        }
        compose.runOnIdle { assertEquals(listOf("move", "delete", "pin", "update", "edit"), calls) }

        compose.onNodeWithText("身份详细情况", useUnmergedTree = true).performTouchInput { click() }
        actions.forEach { action ->
            action.performTouchInput { click() }
            compose.onNodeWithText("经历详细情况").assertIsDisplayed()
        }
        compose.runOnIdle {
            assertEquals(List(2) { listOf("move", "delete", "pin", "update", "edit") }.flatten(), calls)
        }
    }

    private fun showCard(
        fields: List<Pair<String, String>>,
        dark: Boolean = false,
        width: Dp = 400.dp,
        onEdit: () -> Unit = {},
        onMove: () -> Unit = {},
        onDelete: () -> Unit = {},
        onTogglePinned: () -> Unit = {},
        onToggleUpdatable: () -> Unit = {}
    ) {
        val item = OutlineItem(
            id = 72, bookId = 1, category = "CHARACTER", title = "沈知微",
            content = encodeOutlineFields(listOf(OUTLINE_HEAD_LABEL to "沈知微") + fields),
            pinned = true, updatable = false
        )
        compose.setContent {
            MaterialTheme(
                colorScheme = if (dark) darkColorScheme() else lightColorScheme(),
                typography = AppTypography
            ) {
                Box(
                    Modifier.width(width).heightIn(max = 640.dp)
                        .background(bookDetailColors().page).testTag("outline-card-preview")
                ) {
                    OutlineRow(
                        item = item, onEdit = onEdit, onMove = onMove, onDelete = onDelete,
                        onTogglePinned = onTogglePinned, onToggleUpdatable = onToggleUpdatable
                    )
                }
            }
        }
    }

    private fun textLayout(text: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single()
    }

    private fun saveCardImage(name: String) {
        compose.waitForIdle()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = requireNotNull(context.getExternalFilesDir("ui-test-screenshots"))
        check(directory.isDirectory || directory.mkdirs())
        val bitmap = compose.onNodeWithTag("outline-card-preview").captureToImage().asAndroidBitmap()
        File(directory, "outline-card-$name.png").outputStream().use {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }
}
