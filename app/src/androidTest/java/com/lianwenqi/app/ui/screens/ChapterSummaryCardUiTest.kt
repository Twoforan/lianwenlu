package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.data.entity.ChapterSummaryTag
import com.lianwenqi.app.data.entity.StyleTag
import com.lianwenqi.app.data.style.SummarySentence
import com.lianwenqi.app.data.style.SummarySentenceSegmenter
import com.lianwenqi.app.data.style.SummarySentenceSplitter
import com.lianwenqi.app.ui.theme.LianWenQiTheme
import com.lianwenqi.app.util.shortHash
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChapterSummaryCardUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun collapsedCardMatchesCompactHeightAndKeepsOnlyOnePreviewLine() {
        showCard(initialSummary = LONG_SUMMARY)

        compose.onNodeWithTag("chapter-summary-card").assertHeightIsEqualTo(63.dp)
        compose.onNodeWithTag("chapter-summary-toggle").assertHasClickAction().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithText("展开").assertIsDisplayed()
        compose.onNodeWithTag("chapter-summary-input").assertDoesNotExist()
        compose.onNodeWithText("自动保存").assertDoesNotExist()
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithTag("chapter-summary-preview", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(1, layouts.single().lineCount)
        screenshot("chapter-summary-collapsed")
    }

    @Test
    fun expandEditAndCollapseRetainsTextAndDispatchesOriginalSaveCallback() {
        val edits = mutableListOf<String>()
        showCard(initialSummary = "原有梗概", onEdit = { edits += it })

        compose.onNodeWithTag("chapter-summary-toggle").performClick()
        compose.onNodeWithTag("chapter-summary-input").assertIsDisplayed().assertIsNotFocused()
            .performClick().assertIsFocused().performTextReplacement(UPDATED_SUMMARY)
        compose.onNodeWithText("梗概内容").assertDoesNotExist()
        compose.onNodeWithText("文风标签区域").assertIsDisplayed()
        compose.onNodeWithText("自动保存").assertDoesNotExist()
        screenshot("chapter-summary-expanded")
        compose.onNodeWithTag("chapter-summary-collapse").assertHeightIsAtLeast(40.dp)
            .assertWidthIsAtLeast(48.dp).performClick()
        compose.onNodeWithTag("chapter-summary-input").assertDoesNotExist()
        compose.onNodeWithTag("chapter-summary-preview", useUnmergedTree = true).assertTextEquals(UPDATED_SUMMARY)
        compose.onNodeWithTag("chapter-summary-card").assertHeightIsEqualTo(63.dp)
        compose.onNodeWithTag("chapter-summary-toggle").performClick()
        compose.onNodeWithTag("chapter-summary-input").assertTextEquals(UPDATED_SUMMARY)
        compose.runOnIdle { assertEquals(listOf(UPDATED_SUMMARY), edits) }
    }

    @Test
    fun narrowDarkCardWithLargeFontKeepsToggleReadableAndEditingAvailable() {
        showCard(initialSummary = "夜色中，旅人发现一封旧信。", widthDp = 320, fontScale = 1.5f, dark = true)

        compose.onNodeWithTag("chapter-summary-toggle").assertHeightIsAtLeast(63.dp).performClick()
        compose.onNodeWithTag("chapter-summary-input").assertIsDisplayed().performTextReplacement("夜间编辑可用")
        compose.onNodeWithTag("chapter-summary-collapse").assertIsDisplayed().assertHeightIsAtLeast(40.dp)
        screenshot("chapter-summary-dark-large-font")
        compose.onNodeWithTag("chapter-summary-collapse").performClick()
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("展开", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertFalse(layouts.single().hasVisualOverflow)
    }

    @Test
    fun reopeningDuringCollapseAnimationKeepsTextWithoutForcingKeyboard() {
        showCard(initialSummary = "快速切换时保留内容")
        compose.onNodeWithTag("chapter-summary-toggle").performClick()
        compose.onNodeWithTag("chapter-summary-input").performClick().assertIsFocused()
            .performTextReplacement(UPDATED_SUMMARY)
        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithTag("chapter-summary-toggle").performClick()
            compose.mainClock.advanceTimeBy(32)
            compose.onNodeWithTag("chapter-summary-toggle").performClick()
            compose.mainClock.advanceTimeBy(400)
            compose.onNodeWithTag("chapter-summary-input").assertTextEquals(UPDATED_SUMMARY).assertIsNotFocused()
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test
    fun emptySummaryShowsHintAndCanBeOpenedFromWholeCardHeader() {
        showCard()
        compose.onNodeWithText("尚未添加章节梗概").assertIsDisplayed()
        compose.onNodeWithTag("chapter-summary-toggle").performClick()
        compose.onNodeWithText("记录本章的主要情节、人物与伏笔…").assertIsDisplayed()
        compose.onNodeWithTag("chapter-summary-input").assertIsNotFocused()
    }

    @Test
    fun expandedLightCardKeepsCollapsedBackground() {
        verifyStableBackground(dark = false)
    }

    @Test
    fun expandedDarkCardKeepsCollapsedBackground() {
        verifyStableBackground(dark = true)
    }

    @Test
    fun summaryAndTagsStayOpenTogetherAndTagsCollapseIndependently() {
        showCard(initialSummary = TAGGED_SUMMARY, withTags = true)
        compose.onNodeWithTag("chapter-summary-toggle").performClick()
        compose.onNodeWithTag("chapter-summary-input").assertIsDisplayed().assertIsNotFocused()
        compose.onNodeWithTag("chapter-summary-segment-0").assertIsDisplayed().assertHeightIsAtLeast(62.dp)
        compose.onNodeWithTag("chapter-summary-segment-1").assertIsDisplayed()
        screenshot("chapter-summary-with-tags")

        compose.onNodeWithTag("chapter-summary-tags-toggle").performClick()
        compose.onNodeWithTag("chapter-summary-segment-0").assertDoesNotExist()
        compose.onNodeWithTag("chapter-summary-input").assertIsDisplayed()
        compose.onNodeWithTag("chapter-summary-tags-toggle").performClick()
        compose.onNodeWithTag("chapter-summary-segment-0").assertIsDisplayed()
        compose.onNodeWithTag("chapter-summary-collapse").performClick()
        compose.onNodeWithTag("chapter-summary-card").assertHeightIsEqualTo(63.dp)
        compose.onNodeWithTag("chapter-summary-toggle").performClick()
        compose.onNodeWithTag("chapter-summary-segment-0").assertIsDisplayed()
    }

    @Test
    fun segmentCardKeepsOriginalTagSelectionCallback() {
        var savedHash = ""
        var savedSegment: SummarySentence? = null
        var savedTags = emptyList<StyleTag>()
        showCard(
            initialSummary = TAGGED_SUMMARY, withTags = true,
            onSaveTags = { hash, segment, picked ->
                savedHash = hash; savedSegment = segment; savedTags = picked
            }
        )
        compose.onNodeWithTag("chapter-summary-toggle").performClick()
        compose.onNodeWithTag("chapter-summary-segment-0").performClick()
        compose.onNodeWithText("选择标签").assertIsDisplayed()
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle {
            assertEquals(shortHash(TAGGED_SUMMARY), savedHash)
            assertEquals(0, savedSegment?.index)
            assertEquals(listOf(1L, 2L), savedTags.map { it.id })
        }
        compose.onNodeWithTag("chapter-summary-input").assertIsDisplayed()
        compose.onNodeWithTag("chapter-summary-segment-0").assertIsDisplayed()
    }

    @Test
    fun narrowDarkExpandedTagsKeepBothSectionsReadableAtLargeFont() {
        showCard(initialSummary = TAGGED_SUMMARY, widthDp = 320, fontScale = 1.5f, dark = true, withTags = true)
        compose.onNodeWithTag("chapter-summary-toggle").performClick()
        compose.onNodeWithTag("chapter-summary-input").assertIsDisplayed().assertIsNotFocused()
        compose.onNodeWithTag("chapter-summary-segment-1").assertIsDisplayed()
        screenshot("chapter-summary-with-tags-dark")
        compose.onNodeWithTag("chapter-summary-tags-toggle").performClick()
        compose.onNodeWithTag("chapter-summary-input").assertIsDisplayed()
        compose.onNodeWithTag("chapter-summary-collapse").performClick()
    }

    private fun verifyStableBackground(dark: Boolean) {
        showCard(initialSummary = "检查背景颜色", dark = dark)
        fun backgroundPixel(yDp: Int = 4): Int {
            val bitmap = compose.onNodeWithTag("chapter-summary-card").captureToImage().asAndroidBitmap()
            return bitmap.getPixel(bitmap.width / 2, with(compose.density) { yDp.dp.roundToPx() })
        }
        val collapsed = backgroundPixel()
        // 此处直接调用点击语义，单独检查底色；真实触摸交互由其他用例覆盖。
        compose.onNodeWithTag("chapter-summary-toggle")
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.onNodeWithTag("chapter-summary-input").assertIsDisplayed()
        assertEquals("展开后应保留收起时的背景颜色", collapsed, backgroundPixel(yDp = 70))
        compose.onNodeWithTag("chapter-summary-collapse")
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
        assertEquals("再次收起时背景颜色应保持一致", collapsed, backgroundPixel())
    }

    private fun showCard(
        initialSummary: String = "",
        widthDp: Int = 386,
        fontScale: Float = 1f,
        dark: Boolean = false,
        withTags: Boolean = false,
        onSaveTags: (String, SummarySentence, List<StyleTag>) -> Unit = { _, _, _ -> },
        onEdit: (String) -> Unit = {}
    ) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                LianWenQiTheme(darkTheme = dark) {
                    var summary by remember { mutableStateOf(TextFieldValue(initialSummary)) }
                    var expanded by remember { mutableStateOf(false) }
                    var tagsExpanded by remember { mutableStateOf(true) }
                    val candidates = remember {
                        listOf(
                            StyleTag(id = 1, category = "描写", name = "心理"),
                            StyleTag(id = 2, category = "描写", name = "悬念")
                        )
                    }
                    val tags = remember(initialSummary) {
                        SummarySentenceSegmenter.segment(initialSummary, SummarySentenceSplitter.split(initialSummary))
                            .flatMap { segment ->
                                candidates.map { tag ->
                                    ChapterSummaryTag(
                                        chapterId = 1, category = tag.category, name = tag.name, tagId = tag.id,
                                        summaryHash = shortHash(initialSummary), sentenceIndex = segment.index,
                                        sentenceStart = segment.start, sentenceEnd = segment.end,
                                        sentenceText = segment.text
                                    )
                                }
                            }
                    }
                    Box(Modifier.width(widthDp.dp)) {
                        ChapterSummaryCard(
                            summary = summary,
                            expanded = expanded,
                            onSummaryChange = { summary = it; onEdit(it.text) },
                            onExpandedChange = { expanded = it }
                        ) {
                            if (withTags) {
                                ChapterSummaryTagsSection(
                                    tags = tags, summary = summary.text, candidates = candidates,
                                    expanded = tagsExpanded,
                                    onToggleExpanded = { tagsExpanded = !tagsExpanded },
                                    onDelete = {}, onSaveSegmentTags = onSaveTags
                                )
                            } else {
                                Text("文风标签区域", color = bookDetailColors().secondary)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun screenshot(name: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = requireNotNull(context.getExternalFilesDir("ui-test-screenshots"))
        directory.mkdirs()
        val bitmap = compose.onNodeWithTag("chapter-summary-card").captureToImage().asAndroidBitmap()
        File(directory, "$name.png").outputStream().use {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    private companion object {
        const val TAGGED_SUMMARY = "他总是在犹豫要不要和她在一起。但是从没想过。问一问就好。她在旧车站等他。手里攥着一封旧信。信里的秘密终于有了答案。"
        const val LONG_SUMMARY = "林川在雨夜抵达边城，发现失踪多年的旧友留下暗号。他沿着线索来到废弃驿站，揭开旧信中的秘密，并决定在天亮前寻找知情人。"
        const val UPDATED_SUMMARY = "林川发现旧信，决定前往边城寻找失踪的同伴。"
    }
}
