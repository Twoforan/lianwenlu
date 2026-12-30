package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import com.lianwenqi.app.data.storage.StorageCategory
import com.lianwenqi.app.data.storage.StorageCategoryUsage
import com.lianwenqi.app.data.storage.StorageCleanupResult
import com.lianwenqi.app.data.storage.StorageSnapshot
import com.lianwenqi.app.ui.theme.AppTypography
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Presentation-only tests: no real service, database, file cleanup, download or network calls. */
@RunWith(AndroidJUnit4::class)
class StorageManagementUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun entryOnlyDisplaysDataAndSeparatesPhysicalFromLogicalSize() {
        val events = mutableListOf<String>()
        compose.setContent { TestTheme { Page(readyState(), events = events) } }
        compose.onNodeWithTag("storage_total").assertTextEquals("8.0 KB")
        compose.onNodeWithText("其中：主数据库实际占用").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("统计应用私有目录中的数据文件，不含应用安装本体；系统设置的数值可能不同。").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("下方内容估算用于了解分类，不与数据文件占用重复相加。").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("创作数据与聊天记录仅展示，不提供删除。").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("确认后即可清理临时文件、导出/分享副本、更新残片和已安装版本的旧安装包，无需等待保留天数。").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertTrue(events.isEmpty()) }
        compose.onNodeWithTag("storage_refresh").performScrollTo().performClick()
        compose.onNodeWithContentDescription("返回").performClick()
        compose.runOnIdle { assertEquals(listOf("refresh", "back"), events) }
    }

    @Test
    fun busyDisablesRefreshAndEveryMutationIncludingRebuild() {
        compose.setContent { TestTheme { Page(readyState().copy(busyMessage = "正在扫描存储…")) } }
        compose.onNodeWithTag("storage_refresh").assertIsNotEnabled()
        compose.onNodeWithTag("storage_busy").performScrollTo().assertIsDisplayed()
        StorageAction.entries.forEach { action ->
            compose.onNodeWithTag("storage_action_${action.name}").performScrollTo().assertIsNotEnabled()
        }
    }

    @Test
    fun emptyAndUnknownCandidatesDisableCleanupWithoutDisablingRebuild() {
        val previews = readyState().previews.toMutableMap().apply {
            this[StorageAction.TEMPORARY] = preview(0, 0)
            remove(StorageAction.ATTACHMENTS)
            this[StorageAction.MODELS] = preview(1, 0)
            this[StorageAction.INDEX] = preview(0, 0)
        }
        compose.setContent { TestTheme { Page(readyState().copy(previews = previews)) } }
        StorageAction.entries.filter { it != StorageAction.REBUILD }.forEach {
            compose.onNodeWithTag("storage_action_${it.name}").performScrollTo().assertIsNotEnabled()
        }
        compose.onNodeWithTag("storage_action_REBUILD").performScrollTo().assertIsEnabled()
        compose.onNodeWithTag("storage_preview_ATTACHMENTS").performScrollTo().assertTextEquals("暂无法预估，请刷新后重试。")
    }

    @Test
    fun previewConfirmationShowsExpectedSizeAndCancelDoesNotExecute() {
        val events = mutableListOf<String>()
        var state by mutableStateOf(readyState())
        compose.setContent {
            TestTheme {
                StorageManagementPage(state, false,
                    onBack = {}, onRefresh = {},
                    onRequestAction = { action -> state = state.copy(confirmation = StorageConfirmation(action, preview())) },
                    onConfirm = { events += "execute"; state = state.copy(confirmation = null) },
                    onDismissConfirmation = { events += "cancel"; state = state.copy(confirmation = null) })
            }
        }
        compose.onNodeWithTag("storage_action_ATTACHMENTS").performScrollTo().performClick()
        compose.onNodeWithTag("storage_confirmation_size").assertTextEquals("预计清理 2 项，约 1.0 KB。实际释放以完成结果为准。")
        compose.onNodeWithText("仅移除已无引用的附件。使用中的附件、背景与字体会保留。").assertIsDisplayed()
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle { assertEquals(listOf("cancel"), events) }
        compose.onNodeWithTag("storage_action_ATTACHMENTS").performClick()
        compose.onNodeWithTag("storage_confirm").performClick()
        compose.runOnIdle { assertEquals(listOf("cancel", "execute"), events) }
    }

    @Test
    fun modelAndRebuildConfirmationsExplainDownloadAndApiCosts() {
        var confirmation by mutableStateOf(StorageConfirmation(StorageAction.MODELS, preview()))
        compose.setContent { TestTheme { StorageConfirmationDialog(confirmation, memorySettingsPalette(false), {}, {}) } }
        compose.onNodeWithText("将关闭本地工具并移除模型。以后再次使用需要重新下载；现在不会自动下载。").assertIsDisplayed()
        compose.runOnIdle { confirmation = StorageConfirmation(StorageAction.REBUILD, finalRebuildConfirmation = true) }
        compose.onNodeWithText("确认开始重建？").assertIsDisplayed()
        compose.onNodeWithText("即将按当前配置重建全部书籍索引。API 模式会联网并可能产生费用；本地模式须已有可用模型。是否继续？").assertIsDisplayed()
    }

    @Test
    fun failedScanKeepsOldTotalAndRealCleanupResultAndWarningsStayVisible() {
        val result = StorageCleanupResult(false, 2, 1024, 1, 128, 1, listOf("部分文件暂时无法清理。"))
        val state = readyState().copy(warning = "本次扫描未完成，仍显示上次结果。请稍后刷新。",
            outcome = StorageOperationOutcome(StorageAction.TEMPORARY, result))
        compose.setContent { TestTheme { Page(state) } }
        compose.onNodeWithTag("storage_total").assertTextEquals("8.0 KB")
        compose.onNodeWithText("本次扫描未完成，仍显示上次结果。请稍后刷新。").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("storage_outcome").performScrollTo().assertTextEquals("已删除 1 项，实际释放 128 B。")
        compose.onNodeWithText("1 项未完成，可稍后重试。").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("部分文件暂时无法清理。").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun darkAndLargeFontLayoutKeepsActionTextReadable() {
        var dark by mutableStateOf(false)
        var scale by mutableStateOf(1f)
        compose.setContent { TestTheme(dark, scale) { Page(readyState(), dark) } }
        compose.onNodeWithTag("storage_total").assertIsDisplayed()
        compose.runOnIdle { dark = true; scale = 2f }
        compose.onNodeWithText("存储管理").assertIsDisplayed()
        val screenshotDir = InstrumentationRegistry.getInstrumentation().targetContext
            .getExternalFilesDir("ui-test-screenshots")!!
        assertTrue(screenshotDir.isDirectory || screenshotDir.mkdirs())
        val diagnosticsFile = File(screenshotDir, "storage-large-font-layouts.txt").apply { writeText("") }
        StorageAction.entries.forEach { action ->
            val button = compose.onNodeWithTag("storage_action_${action.name}")
            button.performScrollTo().assertIsDisplayed()
            button.captureToImage().asAndroidBitmap().let { bitmap ->
                File(screenshotDir, "storage-action-${action.name}-dark-large.png").outputStream().use {
                    assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
            }
            val text = compose.onAllNodesWithText(action.buttonLabel, useUnmergedTree = true)[0]
            val layouts = mutableListOf<TextLayoutResult>()
            text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertEquals("The action label must have one text layout", 1, layouts.size)
            val layout = layouts.single()
            val bounds = text.fetchSemanticsNode().boundsInRoot
            val diagnostic = "action=${action.name}, size=${layout.size}, " +
                "paragraphWidth=${layout.multiParagraph.width}, overflowWidth=${layout.didOverflowWidth}, " +
                "overflowHeight=${layout.didOverflowHeight}, lineRight=${(0 until layout.lineCount).map(layout::getLineRight)}, bounds=$bounds"
            diagnosticsFile.appendText("$diagnostic\n")
            // A Material button's paragraph may keep its parent's maximum width while the
            // text node shrinks to fit. Check actual glyph lines and visible bounds instead.
            assertFalse("Action label is vertically clipped: $diagnostic", layout.didOverflowHeight)
            repeat(layout.lineCount) { line ->
                assertFalse("Action label is ellipsized: $diagnostic", layout.isLineEllipsized(line))
                assertTrue("Action glyphs exceed the text node: $diagnostic",
                    layout.getLineLeft(line) >= -1f && layout.getLineRight(line) <= layout.size.width + 1f)
            }
            assertEquals("The complete label must remain visible: $diagnostic", action.buttonLabel.length,
                layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
            assertTrue("Action layout exceeds its visible bounds: $diagnostic",
                bounds.width + 1f >= layout.size.width && bounds.height + 1f >= layout.size.height)
        }
    }

    @Test
    fun generalSettingsStorageEntryCallsItsOwnNavigationCallback() {
        var opened = 0
        compose.setContent {
            TestTheme {
                GeneralSettingsTab(false, {}, {}, {}, {}, {}, {}, {}, {}, {}, onOpenStorage = { opened++ })
            }
        }
        compose.onNodeWithText("存储管理").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, opened) }
    }

    @Composable
    private fun Page(state: StorageManagementState, dark: Boolean = false, events: MutableList<String> = mutableListOf()) {
        StorageManagementPage(state, dark,
            onBack = { events += "back" }, onRefresh = { events += "refresh" },
            onRequestAction = { events += it.name }, onConfirm = { events += "confirm" },
            onDismissConfirmation = { events += "cancel" })
    }

    @Composable
    private fun TestTheme(dark: Boolean = false, fontScale: Float = 1f, content: @Composable () -> Unit) {
        val density = LocalDensity.current.density
        CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
            MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme(), typography = AppTypography) {
                Box(Modifier.width(320.dp).fillMaxHeight()) { content() }
            }
        }
    }

    private fun readyState() = StorageManagementState(
        snapshot = StorageSnapshot(1L, 8192L, 4096L,
            StorageCategory.entries.map { StorageCategoryUsage(it, 512L, 2048L) }, emptyList()),
        previews = StorageAction.entries.filter { it != StorageAction.REBUILD }.associateWith { preview() }
    )

    private fun preview(count: Int = 2, bytes: Long = 1024) = StorageCleanupResult(true, count, bytes, 0, 0, 0, emptyList())
}
