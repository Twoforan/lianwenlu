package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.ui.theme.AppTypography
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 内存书籍直接渲染弹窗，不读写用户书库。 */
@RunWith(AndroidJUnit4::class)
class ShelfCopyBookDialogUiTest {
    @get:Rule val compose = createComposeRule()

    private val book = Book(id = 42, title = "山海之间", coverColor = 0xFF8699B6.toInt())
    private var copied: Triple<Boolean, Boolean, Boolean>? = null
    private var dismissCount = 0

    private fun showDialog(night: Boolean = false, source: Book = book, fontScale: Float = 1f) {
        compose.setContent {
            MaterialTheme(typography = AppTypography) {
                val density = LocalDensity.current.density
                CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
                    ShelfCopyBookDialog(
                        book = source, night = night,
                        onDismiss = { dismissCount++ },
                        onCopy = { outline, summaries, content -> copied = Triple(outline, summaries, content) }
                    )
                }
            }
        }
    }

    @Test
    fun defaultsToOutlineAndShowsSourceAndCopyRules() {
        showDialog()
        compose.onNodeWithText("复制本书").assertIsDisplayed()
        compose.onNodeWithText(book.title).assertIsDisplayed()
        compose.onNodeWithText("保留书籍信息、分组与文风绑定").assertIsDisplayed()
        compose.onNodeWithText("已选 1 / 3 项").assertIsDisplayed()
        compose.onNodeWithTag("shelf-copy-outline").assertIsOn()
        compose.onNodeWithTag("shelf-copy-summaries").assertIsOff()
        compose.onNodeWithTag("shelf-copy-content").assertIsOff()
        compose.onNodeWithTag("shelf-copy-confirm").assertIsDisplayed().assertIsEnabled()
        saveDialogImage("shelf-copy-light")
        compose.onNodeWithText("开始复制").performClick()
        compose.runOnIdle { assertEquals(Triple(true, false, false), copied) }
    }

    @Test
    fun allOptionCombinationsDispatchExactFlagsAndEmptySelectionCannotCopy() {
        showDialog()
        val tags = listOf("shelf-copy-outline", "shelf-copy-summaries", "shelf-copy-content")
        var previousMask = 1
        for (mask in 0..7) {
            tags.forEachIndexed { index, tag ->
                if ((previousMask and (1 shl index)) != (mask and (1 shl index))) {
                    compose.onNodeWithTag(tag).performClick()
                }
                if ((mask and (1 shl index)) != 0) compose.onNodeWithTag(tag).assertIsOn()
                else compose.onNodeWithTag(tag).assertIsOff()
            }
            previousMask = mask
            compose.onNodeWithText("已选 ${Integer.bitCount(mask)} / 3 项").assertIsDisplayed()
            compose.runOnIdle { copied = null }
            val confirm = compose.onNodeWithTag("shelf-copy-confirm")
            if (mask == 0) {
                confirm.assertIsNotEnabled().performClick()
                compose.onNodeWithText("请至少选择一项复制内容").assertIsDisplayed()
                compose.runOnIdle { assertNull(copied) }
                saveDialogImage("shelf-copy-empty")
            } else {
                confirm.assertIsEnabled().performClick()
                compose.runOnIdle {
                    assertEquals(Triple((mask and 1) != 0, (mask and 2) != 0, (mask and 4) != 0), copied)
                }
            }
        }
    }

    @Test
    fun cancelAndCloseOnlyDismissWithoutCopying() {
        showDialog()
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithContentDescription("关闭复制本书").performClick()
        compose.runOnIdle {
            assertEquals(2, dismissCount)
            assertNull(copied)
        }
    }

    @Test
    fun darkModeLongTitleIsLimitedToTwoLinesAndActionsRemainVisible() {
        val longTitle = "这是一段很长很长的书名用于确认复制来源不会挤占顶部标题和底部操作区域".repeat(3)
        showDialog(night = true, source = book.copy(title = longTitle))
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(longTitle).assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertTrue(layouts.single().lineCount <= 2)
        assertTrue(layouts.single().hasVisualOverflow)
        compose.onNodeWithTag("shelf-copy-confirm").assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithContentDescription("关闭复制本书").assertIsDisplayed()
        saveDialogImage("shelf-copy-dark-long-title")
    }

    @Test
    fun blankHistoricalTitleUsesReadableFallback() {
        showDialog(source = book.copy(title = "  "))
        compose.onNodeWithText("未命名书籍").assertIsDisplayed()
        compose.onNodeWithTag("shelf-copy-confirm").assertIsEnabled()
    }

    @Test
    fun largeFontScrollsContentWithoutHidingTheActions() {
        showDialog(fontScale = 1.7f)
        compose.onNodeWithTag("shelf-copy-confirm").assertIsDisplayed()
        compose.onNodeWithTag("shelf-copy-content").performScrollTo().performClick().assertIsOn()
        compose.onNodeWithTag("shelf-copy-confirm").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(Triple(true, false, true), copied) }
        saveDialogImage("shelf-copy-large-font")
    }

    @Test
    fun selectedOptionsSurviveStateRestoration() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            MaterialTheme(typography = AppTypography) {
                ShelfCopyBookDialog(book = book, night = false, onDismiss = {}, onCopy = { _, _, _ -> })
            }
        }
        compose.onNodeWithTag("shelf-copy-outline").performClick()
        compose.onNodeWithTag("shelf-copy-summaries").performClick()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("shelf-copy-outline").assertIsOff()
        compose.onNodeWithTag("shelf-copy-summaries").assertIsOn()
        compose.onNodeWithTag("shelf-copy-content").assertIsOff()
        compose.onNodeWithText("已选 1 / 3 项").assertIsDisplayed()
    }

    private fun saveDialogImage(name: String) {
        val directory = InstrumentationRegistry.getInstrumentation().targetContext
            .getExternalFilesDir("ui-test-screenshots")!!
        directory.mkdirs()
        val bitmap = compose.onNode(isDialog()).captureToImage().asAndroidBitmap()
        File(directory, "$name.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
