package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.data.OutlineVersionInfo
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OutlineVersionScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val records = listOf(
        OutlineVersionInfo(1, 42, true, null, "原始大纲", 1766793600000, 8),
        OutlineVersionInfo(5, 42, false, 11, "风起云涌", 1766851200000, 9),
        OutlineVersionInfo(4, 42, false, 11, "风起云涌", 1766764800000, 8),
        OutlineVersionInfo(3, 42, false, 7, "初入江湖", 1766678400000, 7),
        OutlineVersionInfo(2, 42, false, null, "人物关系整理", 1766592000000, 6)
    )

    @Test fun saveExpandedListAndDeleteConfirmScreenshots() {
        var deleting by mutableStateOf(false)
        compose.setContent {
            MaterialTheme {
                VersionListDialog("山海之间", records, false, {}, {}, {}, {}, { deleting = true })
                if (deleting) AlertDialog(
                    onDismissRequest = { deleting = false },
                    title = { Text("删除这条历史版本？") },
                    text = { Text("卷压缩 · 2025-12-27 09:20:00\n\n删除后无法撤销。原始大纲、当前大纲、其他版本、正文和卷梗概均会保留。") },
                    dismissButton = { TextButton(onClick = { deleting = false }) { Text("取消") } },
                    confirmButton = { TextButton(onClick = { deleting = false }) { Text("确认删除") } }
                )
            }
        }
        compose.onNodeWithText("2 个版本").performClick()
        capture("outline-history-expanded")
        compose.onAllNodesWithText("删除版本", substring = true)[0].performClick()
        capture("outline-history-delete-confirm")
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = requireNotNull(context.getExternalFilesDir(null))
        check(dir.isDirectory || dir.mkdirs())
        val file = File(dir, "$name.png")
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        requireNotNull(bitmap).compress(Bitmap.CompressFormat.PNG, 100, file.outputStream())
    }
}
