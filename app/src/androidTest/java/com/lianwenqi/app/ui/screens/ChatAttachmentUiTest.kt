package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.data.ChatAttachment
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 共用附件组件的交互回归；只使用临时缓存，不初始化 ViewModel、数据库或网络。 */
@RunWith(AndroidJUnit4::class)
class ChatAttachmentUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val cacheFiles = mutableListOf<File>()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @After
    fun cleanUpCacheFiles() {
        cacheFiles.forEach { it.delete() }
        assertTrue("测试创建的缓存应全部清理", cacheFiles.none { it.exists() })
    }

    @Test
    fun narrowLargeFontTrayKeepsPreviewAndRemoveAsSeparateTouchTargets() {
        val attachment = ChatAttachment("file", "很长的章节附件名称也要保留独立移除按钮.txt")
        val previews = mutableListOf<ChatAttachment>()
        val removals = mutableListOf<ChatAttachment>()
        showTray(listOf(attachment), onPreview = { previews += it }, onRemove = { removals += it })

        compose.onNodeWithTag(TRAY_TAG).assertWidthIsEqualTo(320.dp)
        val preview = compose.onNode(hasText(attachment.name) and hasClickAction())
        val remove = compose.onNodeWithContentDescription("移除附件：${attachment.name}")
        preview.assertIsDisplayed().assertHasClickAction().assertHeightIsAtLeast(48.dp)
        remove.assertIsDisplayed().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        assertTrue(
            "移除入口应在预览点击区右侧且不重叠",
            remove.getUnclippedBoundsInRoot().left >= preview.getUnclippedBoundsInRoot().right
        )
        saveScreenshot("tray-320dp-font130", compose.onNodeWithTag(TRAY_TAG))

        preview.touch()
        compose.runOnIdle {
            assertEquals(listOf(attachment), previews)
            assertTrue(removals.isEmpty())
        }
        remove.touch()
        compose.runOnIdle {
            assertEquals(listOf(attachment), previews)
            assertEquals(listOf(attachment), removals)
        }
    }

    @Test
    fun multipleAttachmentsKeepInputOrderAndCanBeReachedByHorizontalScrolling() {
        val attachments = (1..6).map { ChatAttachment("file", "顺序附件$it.txt") }
        val previews = mutableListOf<ChatAttachment>()
        val removals = mutableListOf<ChatAttachment>()
        showTray(attachments, onPreview = { previews += it }, onRemove = { removals += it })
        val row = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))

        compose.onNodeWithText(attachments.first().name).assertIsDisplayed()
        row.performTouchInput { swipeLeft() }
        assertTrue(
            "真实横滑应改变附件列表位置",
            row.fetchSemanticsNode().config[SemanticsProperties.HorizontalScrollAxisRange].value() > 0f
        )
        attachments.forEachIndexed { index, attachment ->
            row.performScrollToIndex(index)
            compose.onNodeWithText(attachment.name).assertIsDisplayed().touch()
        }
        compose.onNodeWithContentDescription("移除附件：${attachments.last().name}").touch()
        row.performScrollToIndex(0)
        compose.onNodeWithText(attachments.first().name).assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(attachments, previews)
            assertEquals(listOf(attachments.last()), removals)
        }
    }

    @Test
    fun emptyAttachmentsDoNotShowATrayOrScrollContainer() {
        showTray(emptyList())
        compose.onNodeWithTag(TRAY_TAG).assertDoesNotExist()
        compose.onNodeWithText("待发送附件").assertDoesNotExist()
        compose.onNodeWithText("点击卡片查看").assertDoesNotExist()
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
            .assertCountEquals(0)
    }

    @Test
    fun previewReadsAndScrollsRealCachedTextAndDispatchesDismissAndDeleteSeparately() {
        val body = buildString {
            appendLine("真实缓存正文开头：这不是文件名或占位文本。")
            repeat(100) { appendLine("第${it + 1}段：沈观澜归拢散落经卷，窗外的雨声渐渐停歇。") }
            append("真实缓存正文末尾：所有段落都应保留。")
        }
        val file = newCacheFile(".txt").apply { writeText(body) }
        val attachment = ChatAttachment("file", "缓存正文预览.txt", file.absolutePath)
        var dismisses = 0
        var deletes = 0
        showPreview(attachment, onDismiss = { dismisses++ }, onDelete = { deletes++ })
        waitForText(body)
        compose.onNodeWithText(body).assertTextEquals(body).assertIsDisplayed()
        saveScreenshot("text-preview", compose.onNode(isDialog()))

        val scroll = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
        val before = scroll.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
        assertTrue(
            "真实缓存正文应长于可视区",
            scroll.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].maxValue() > 0f
        )
        scroll.performTouchInput { swipeUp() }
        assertTrue(
            "纵向手势应实际滚动正文",
            scroll.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value() > before
        )
        compose.onNodeWithText("完成").assertHeightIsAtLeast(48.dp).touch()
        compose.runOnIdle {
            assertEquals(1, dismisses)
            assertEquals(0, deletes)
        }
        compose.onNodeWithContentDescription("关闭预览")
            .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).touch()
        compose.runOnIdle {
            assertEquals(2, dismisses)
            assertEquals(0, deletes)
        }
        compose.onNodeWithText("移除附件").assertHeightIsAtLeast(48.dp).touch()
        compose.runOnIdle {
            assertEquals(2, dismisses)
            assertEquals(1, deletes)
            assertTrue("组件只派发移除回调，不自行删除缓存", file.exists())
        }
    }

    @Test
    fun missingCacheFinishesLoadingAndExplainsHowToRecover() {
        val missing = newCacheFile(".txt")
        assertTrue(missing.delete())
        val attachment = ChatAttachment("file", "已清理的附件.txt", missing.absolutePath)
        showPreview(attachment)

        waitForText("暂时无法查看")
        compose.onNodeWithText("暂时无法查看").assertIsDisplayed()
        compose.onNodeWithText("本地附件可能已被清理，请移除后重新选择。").assertIsDisplayed()
        compose.onNodeWithText("本地内容不可用", substring = true).assertIsDisplayed()
        compose.onNodeWithText("正在读取内容…").assertDoesNotExist()
        compose.onNodeWithText("正在读取", substring = true).assertDoesNotExist()
        compose.onNodeWithText("完成").assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithText("移除附件").assertIsDisplayed().assertIsEnabled()
        saveScreenshot("missing-cache", compose.onNode(isDialog()))
    }

    @Test
    fun cachedImageShowsItsPreviewWithoutBeingDecodedAsText() {
        val file = newCacheFile(".png")
        val bitmap = Bitmap.createBitmap(24, 16, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(Color.rgb(102, 88, 232))
            file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally {
            bitmap.recycle()
        }
        val attachment = ChatAttachment("image", "图片缓存示例.png", file.absolutePath)
        showPreview(attachment)
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("24 × 16", substring = true).fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithContentDescription(attachment.name).fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithText("正在读取内容…").fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithText("图片预览").assertIsDisplayed()
        compose.onNodeWithContentDescription(attachment.name).assertIsDisplayed()
        compose.onNodeWithText("图片无法显示").assertDoesNotExist()
        compose.onNodeWithText("文本内容").assertDoesNotExist()
        saveScreenshot("image-preview", compose.onNode(isDialog()))
    }

    private fun showTray(
        attachments: List<ChatAttachment>,
        onPreview: (ChatAttachment) -> Unit = {},
        onRemove: (ChatAttachment) -> Unit = {}
    ) {
        compose.setContent {
            NarrowLargeFontTray {
                PendingAttachmentTray(attachments, onPreview, onRemove, Modifier.testTag(TRAY_TAG))
            }
        }
    }

    @Composable
    private fun NarrowLargeFontTray(content: @Composable () -> Unit) {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, 1.3f)) {
            MaterialTheme {
                Box(Modifier.width(320.dp)) { content() }
            }
        }
    }

    private fun showPreview(
        attachment: ChatAttachment,
        onDismiss: () -> Unit = {},
        onDelete: () -> Unit = {}
    ) {
        compose.setContent {
            MaterialTheme { AttachmentPreviewDialog(attachment, onDismiss, onDelete) }
        }
    }

    private fun waitForText(text: String) {
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun SemanticsNodeInteraction.touch() =
        assertIsDisplayed().assertIsEnabled().performTouchInput { click() }

    private fun newCacheFile(suffix: String): File =
        File.createTempFile("attachment-ui-", suffix, context.cacheDir).also { cacheFiles += it }

    private fun saveScreenshot(name: String, node: SemanticsNodeInteraction) {
        val directory = File(requireNotNull(context.getExternalFilesDir(null)), "attachment-ui")
        check(directory.isDirectory || directory.mkdirs())
        val output = File(directory, "$name.png")
        output.outputStream().use { stream ->
            assertTrue(node.captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, stream))
        }
        assertTrue(output.length() > 0L)
    }

    private companion object {
        const val TRAY_TAG = "pending-attachment-tray"
    }
}
