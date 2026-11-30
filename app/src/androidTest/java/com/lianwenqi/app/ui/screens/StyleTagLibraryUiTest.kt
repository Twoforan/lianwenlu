package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.data.entity.StyleSampleChunk
import com.lianwenqi.app.data.entity.StyleTag
import com.lianwenqi.app.data.entity.StyleTagSource
import com.lianwenqi.app.ui.theme.AppTypography
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Pure Compose fixtures and callbacks only: no database, repository, or real files. */
@RunWith(AndroidJUnit4::class)
class StyleTagLibraryUiTest {
    @get:Rule val compose = createComposeRule()

    private val tags = listOf(
        StyleTag(
            id = 1L,
            category = "叙事",
            name = "短句节奏",
            description = "短促有力的句子，推动叙事节奏"
        ),
        StyleTag(
            id = 2L,
            category = "对白",
            name = "冷峻对白",
            description = "克制、少形容词的对白表达"
        ),
        StyleTag(
            id = 3L,
            category = "描写",
            name = "雨夜意象",
            source = StyleTagSource.AI,
            description = "用雨声与阴影构成氛围"
        )
    )

    @Test
    fun searchMatchesNameAndDescriptionAndClearRestoresAllTags() {
        var query by mutableStateOf("")
        compose.setContent {
            TestTheme {
                page(tags = tags, query = query, onQueryChange = { query = it })
            }
        }

        compose.onNodeWithTag(SEARCH).performTextReplacement("氛围")
        compose.onNodeWithText("搜索结果").assertIsDisplayed()
        compose.onNodeWithText("找到 1 个标签").assertIsDisplayed()
        compose.onNodeWithText("雨夜意象").assertIsDisplayed()
        compose.onNodeWithText("用雨声与阴影构成氛围").assertIsDisplayed()
        compose.onNodeWithText("短句节奏").assertDoesNotExist()

        compose.onNodeWithContentDescription("清空搜索").performClick()
        compose.onNodeWithText("全部标签").assertIsDisplayed()
        compose.onNodeWithText("短句节奏").assertIsDisplayed()
        compose.onNodeWithText("冷峻对白").assertIsDisplayed()
        compose.runOnIdle { assertEquals("", query) }
    }

    @Test
    fun emptyLibraryAndNoSearchResultUseDifferentEmptyStates() {
        var currentTags by mutableStateOf<List<StyleTag>>(emptyList())
        var query by mutableStateOf("")
        compose.setContent {
            TestTheme {
                page(tags = currentTags, query = query, onQueryChange = { query = it })
            }
        }

        compose.onNodeWithTag(EMPTY).assertIsDisplayed()
        compose.onNodeWithText("还没有标签").assertIsDisplayed()
        compose.onNodeWithText("新增第一个标签").assertIsDisplayed()
        compose.onNodeWithText("全部标签").assertIsDisplayed()

        compose.runOnIdle {
            currentTags = tags
            query = "不存在的标签"
        }
        compose.onNodeWithText("搜索结果").assertIsDisplayed()
        compose.onNodeWithText("找到 0 个标签").assertIsDisplayed()
        compose.onNodeWithText("没有匹配的标签").assertIsDisplayed()
        compose.onNodeWithText("试试其他关键词，或清空搜索查看全部标签。").assertIsDisplayed()
        compose.onNodeWithText("还没有标签").assertDoesNotExist()
        compose.onNodeWithText("新增第一个标签").assertDoesNotExist()
    }

    @Test
    fun cardUsageEditDeleteCallbacksAreIsolated() {
        val usageCalls = mutableListOf<Long>()
        val editCalls = mutableListOf<Long>()
        val deleteCalls = mutableListOf<Long>()
        compose.setContent {
            TestTheme {
                page(
                    tags = tags,
                    usage = mapOf(1L to 2),
                    onEdit = { editCalls += it.id },
                    onDelete = { deleteCalls += it.id },
                    onOpenUsage = { usageCalls += it.id }
                )
            }
        }

        compose.onNodeWithTag("style-tag-1").performClick()
        compose.onNodeWithTag("style-tag-edit-1").performClick()
        compose.onNodeWithTag("style-tag-delete-1").performClick()
        compose.runOnIdle {
            assertEquals(listOf(1L), usageCalls)
            assertEquals(listOf(1L), editCalls)
            assertEquals(listOf(1L), deleteCalls)
        }
    }

    @Test
    fun blankTagNameCannotSaveAndSaveReturnsNormalizedContent() {
        var saved: TagDraft? = null
        compose.setContent {
            TestTheme {
                TagEditDialog(
                    title = "新增标签",
                    initial = TagDraft(category = "  叙事  "),
                    isGlobal = true,
                    onDismiss = {},
                    onConfirm = { saved = it }
                )
            }
        }

        compose.onNodeWithTag(NAME).performTextReplacement("   ")
        compose.onNodeWithTag(SAVE).assertIsNotEnabled()
        compose.onNodeWithTag(NAME).performTextReplacement("  短句   叙事  ")
        compose.onNodeWithTag(DESCRIPTION).performTextReplacement("  描述文本  ")
        compose.onNodeWithTag(SAVE).assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(
                TagDraft(category = "叙事", name = "短句 叙事", description = "描述文本"),
                saved
            )
        }
    }

    @Test
    fun usageDialogShowsLoadingEmptyAndFullTextStates() {
        var chunks by mutableStateOf<List<StyleSampleChunk>?>(null)
        val firstText = "第一段原文：雨声贴着窗沿落下，完整保留标点与换行。"
        val secondText = "第二段原文：她没有抬头，只把杯子往前推了推。"
        compose.setContent {
            TestTheme {
                StyleTagUsageDialog(tag = tags[0], chunks = chunks, onDismiss = {})
            }
        }

        compose.onNodeWithText("正在读取片段…").assertIsDisplayed()
        compose.runOnIdle { chunks = emptyList() }
        compose.onNodeWithText("还没有片段使用该标签").assertIsDisplayed()
        compose.onNodeWithText("分析样本并使用此标签后，相关片段会显示在这里。").assertIsDisplayed()

        compose.runOnIdle {
            chunks = listOf(
                StyleSampleChunk(
                    id = 11L, sampleId = 101L, chunkIndex = 0, text = firstText, hash = "h1"
                ),
                StyleSampleChunk(
                    id = 12L, sampleId = 101L, chunkIndex = 1, text = secondText, hash = "h2"
                )
            )
        }
        compose.onNodeWithText("共 2 个片段").assertIsDisplayed()
        compose.onNodeWithText("第 1 段").assertIsDisplayed()
        compose.onNodeWithText(firstText).assertIsDisplayed()
        compose.onNodeWithText("第 2 段").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(secondText).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun lightDarkAndNarrowLargeFontScreenshotsKeepKeyContentVisible() {
        var dark by mutableStateOf(false)
        var fontScale by mutableStateOf(1f)
        compose.setContent {
            TestTheme(dark = dark, fontScale = fontScale) {
                Box(
                    Modifier.width(320.dp).fillMaxHeight().testTag(SCREEN)
                ) {
                    page(tags = tags, usage = mapOf(1L to 2), modifier = Modifier.fillMaxSize())
                }
            }
        }

        compose.onNodeWithText("全局标签库").assertIsDisplayed()
        compose.onNodeWithText("短句节奏").assertIsDisplayed()
        saveScreenshot("style-tags-light.png")

        compose.runOnIdle { dark = true }
        compose.onNodeWithText("全局标签库").assertIsDisplayed()
        compose.onNodeWithText("全部标签").assertIsDisplayed()
        saveScreenshot("style-tags-dark.png")

        compose.runOnIdle { fontScale = 2f }
        compose.onNodeWithText("全局标签库").assertIsDisplayed()
        compose.onNodeWithTag(SEARCH).performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("style-tag-1").performScrollTo().assertIsDisplayed()
        assertAtMostTwoLines("全局标签库")
        saveScreenshot("style-tags-dark-double-font-320dp.png")
    }

    @Composable
    private fun page(
        tags: List<StyleTag>,
        usage: Map<Long, Int> = emptyMap(),
        query: String = "",
        onQueryChange: (String) -> Unit = {},
        onEdit: (StyleTag) -> Unit = {},
        onDelete: (StyleTag) -> Unit = {},
        onOpenUsage: (StyleTag) -> Unit = {},
        modifier: Modifier = Modifier
    ) {
        StyleTagLibraryPage(
            title = "全局标签库",
            subtitle = "所有档案共用的写作特征标签",
            isGlobal = true,
            tags = tags,
            usage = usage,
            query = query,
            onQueryChange = onQueryChange,
            onBack = {},
            onAdd = {},
            onEdit = onEdit,
            onDelete = onDelete,
            onOpenUsage = onOpenUsage
        )
    }

    @Composable
    private fun TestTheme(
        dark: Boolean = false,
        fontScale: Float = 1f,
        content: @Composable () -> Unit
    ) {
        val density = LocalDensity.current.density
        CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
            MaterialTheme(
                colorScheme = if (dark) darkColorScheme() else lightColorScheme(),
                typography = AppTypography
            ) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    content()
                }
            }
        }
    }

    private fun assertAtMostTwoLines(text: String) {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertTrue("关键标题必须提供可检查的文本布局", layouts.isNotEmpty())
        layouts.forEach { layout ->
            assertTrue("关键标题不能溢出，实际 ${layout.lineCount} 行", layout.lineCount in 1..2)
        }
    }

    private fun saveScreenshot(name: String) {
        compose.waitForIdle()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = requireNotNull(context.getExternalFilesDir("ui-test-screenshots"))
        check(directory.isDirectory || directory.mkdirs())
        val bitmap = compose.onNodeWithTag(SCREEN).captureToImage().asAndroidBitmap()
        File(directory, name).outputStream().use {
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    private companion object {
        const val SCREEN = "style-tag-library-screen"
        const val SEARCH = "style-tag-search"
        const val EMPTY = "style-tag-empty"
        const val NAME = "style-tag-name"
        const val DESCRIPTION = "style-tag-description"
        const val SAVE = "style-tag-save"
    }
}
