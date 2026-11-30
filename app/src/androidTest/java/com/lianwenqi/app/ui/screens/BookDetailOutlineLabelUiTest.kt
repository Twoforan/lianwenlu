package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.data.OUTLINE_HEAD_LABEL
import com.lianwenqi.app.data.encodeOutlineFields
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.app.ui.theme.AppTypography
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 编辑后的完整显示标签作为普通标题呈现；首字头像仅作装饰，不重复暴露文本语义。 */
@RunWith(AndroidJUnit4::class)
class BookDetailOutlineLabelUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun editedFirstFieldRendersAsPlainTitleInLightMode() {
        verifyEditedLabel(dark = false, width = 400.dp, label = "Wie · 山城少年")
    }

    @Test
    fun longEditedFirstFieldKeepsPlainTitleAndActionsOnANarrowDarkScreen() {
        verifyEditedLabel(
            dark = true, width = 280.dp,
            label = "第一卷 · 渡口相逢，山城少年循着旧信寻找师父，揭开家族往事与江湖纷争背后的秘密"
        )
    }

    private fun verifyEditedLabel(dark: Boolean, width: Dp, label: String) {
        lateinit var palette: BookDetailColors
        val body = "线索：旧信的署名与师父相同。"
        compose.setContent {
            MaterialTheme(
                colorScheme = if (dark) darkColorScheme() else lightColorScheme(),
                typography = AppTypography
            ) {
                palette = bookDetailColors()
                var entries by remember {
                    mutableStateOf(listOf(OutlineItem(
                        id = 72, bookId = 1, category = "STORY", title = "原有标题",
                        content = encodeOutlineFields(listOf(
                            OUTLINE_HEAD_LABEL to "原有标题", "梗概" to body
                        ))
                    )))
                }
                Box(Modifier.width(width).height(640.dp).background(palette.page)) {
                    OutlineTab(
                        bookId = 1, outline = entries, categories = listOf("STORY"),
                        loadFields = { defaultOutlineFields(it) }, onSaveFields = { _, _ -> },
                        onAddCategory = {}, onDeleteCategory = {}, onRenameCategory = { _, _ -> },
                        onToggleCategoryPinned = {}, onToggleCategoryUpdatable = {},
                        onSave = { updated -> entries = entries.map { if (it.id == updated.id) updated else it } },
                        onDelete = {}, onMove = { _, _ -> }, onToggleUpdatable = {}, onTogglePinned = {}
                    )
                }
            }
        }
        compose.onNodeWithContentDescription("编辑大纲条目").performClick()
        compose.onNode(hasSetTextAction() and hasText(OUTLINE_HEAD_LABEL))
            .performScrollTo().performTextReplacement(label)
        compose.onNodeWithText("保存").performClick()
        val labelNode = compose.onNodeWithText(label).assertIsDisplayed()
        compose.onNodeWithText("原有标题").assertDoesNotExist()
        compose.onNodeWithText(label.take(1)).assertDoesNotExist()
        compose.onNodeWithText(body).assertIsDisplayed()
        compose.onNodeWithContentDescription("移动到其他分类").assertIsDisplayed()
        compose.onNodeWithContentDescription("删除大纲条目").assertIsDisplayed()
        compose.onNodeWithContentDescription("编辑大纲条目").assertIsDisplayed()

        val image = labelNode.captureToImage().asAndroidBitmap()
        val pixels = IntArray(image.width * image.height)
        image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
        assertTrue("标题应直接绘制在卡片底色上", pixels.count { near(it, palette.page) } > pixels.size / 2)
        assertTrue("标题文字应使用主题正文色", pixels.count { near(it, palette.text) } > 5)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = requireNotNull(context.getExternalFilesDir("ui-test-screenshots"))
        check(directory.isDirectory || directory.mkdirs())
        File(directory, "outline-label-${if (dark) "dark-narrow" else "light"}.png").outputStream().use {
            assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, it))
        }

        // 再次编辑仍保留首字段全文及正文，长标签的视觉省略不会写回数据。
        compose.onNodeWithContentDescription("编辑大纲条目").performClick()
        compose.onNode(hasSetTextAction() and hasText(OUTLINE_HEAD_LABEL))
            .performScrollTo().assertTextContains(label)
        compose.onNode(hasSetTextAction() and hasText("梗概"))
            .performScrollTo().assertTextContains(body)
    }

    private fun near(pixel: Int, color: Color): Boolean {
        val expected = color.toArgb()
        return listOf(0, 8, 16).all { shift ->
            abs(((pixel ushr shift) and 255) - ((expected ushr shift) and 255)) <= 2
        }
    }
}
