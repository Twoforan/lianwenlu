package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BookExportDialogUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun showsRequestedExportGroupsAndDispatchesActions() {
        val actions = mutableListOf<BookExportAction>()
        compose.setContent {
            MaterialTheme {
                BookExportDialog(
                    night = false,
                    bookTitle = "测试书",
                    onDismiss = {},
                    onExport = { actions += it }
                )
            }
        }
        compose.onNodeWithText("导出书籍").assertIsDisplayed()
        compose.onNodeWithText("导出书籍正文").assertIsDisplayed()
        compose.onNodeWithText("导出世界书").assertIsDisplayed()
        compose.onNodeWithText("导出整本为单个 txt").assertIsDisplayed()
        compose.onNodeWithText("导出整本为单个 word").assertIsDisplayed()
        compose.onNodeWithText("导出整本为单个 pdf").assertIsDisplayed()
        compose.onNodeWithText("导出所有大纲为单个 json").assertIsDisplayed()
        compose.onNodeWithText("按照标签导出 json").assertIsDisplayed()

        val screenshotDir = InstrumentationRegistry.getInstrumentation().targetContext
            .getExternalFilesDir("ui-test-screenshots")!!
        screenshotDir.mkdirs()
        compose.onNode(isDialog()).captureToImage().asAndroidBitmap().let { bitmap ->
            File(screenshotDir, "book-export-dialog.png").outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }

        compose.onNodeWithTag("book-export-txt").performClick()
        compose.runOnIdle { assertEquals(listOf(BookExportAction.BOOK_TXT), actions) }
    }
}
