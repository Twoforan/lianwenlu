package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.Volume
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Preview catalog behavior without a database or changes to the user's books. */
@RunWith(AndroidJUnit4::class)
class ReaderCatalogDrawerUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun referenceLayoutHighlightsOnlyCurrentChapterAndSelectionKeepsTheChapterId() {
        val state = showDrawer()
        compose.onNodeWithText("章节目录").assertIsDisplayed()
        compose.onNodeWithText("3卷·24章·240字").assertIsDisplayed()
        compose.onNodeWithText("正在读·第13章").assertIsDisplayed()
        compose.onNodeWithText("灯下故人").assertIsDisplayed().assertIsSelected()
        compose.onNodeWithText("正在阅读·10字").assertIsDisplayed()
        compose.onNodeWithText("雨夜来信").assertIsDisplayed()
        saveScreenshot("reader-catalog-reference.png")
        compose.onNodeWithText("雨夜来信").performClick()
        compose.runOnIdle { assertEquals(14L, state.selectedId) }
        compose.onNodeWithText("章节目录").assertDoesNotExist()
    }

    @Test
    fun reversingChangesDisplayOrderWithoutRenumberingOrMutatingReadingOrder() {
        val state = showDrawer()
        compose.onNodeWithText("正序").performClick()
        compose.onNodeWithText("倒序").assertIsDisplayed()
        compose.onNodeWithText("正在读·第13章").assertIsDisplayed()
        compose.onNode(hasText("灯下故人") and hasText("13")).assertIsSelected()
        val before = compose.onNodeWithText("雨夜来信").fetchSemanticsNode().boundsInRoot
        val after = compose.onNodeWithText("灯下故人").fetchSemanticsNode().boundsInRoot
        assertTrue("Chapter 14 precedes chapter 13 in descending display", before.top < after.top)
        compose.runOnIdle { assertEquals((1L..24L).toList(), state.chapters.map { it.id }) }
        compose.onNodeWithText("倒序").performClick()
        compose.onNodeWithText("正序").assertIsDisplayed()
        compose.onNode(hasText("灯下故人") and hasText("13")).assertIsSelected()
    }

    @Test
    fun volumesCanBeCollapsedAndExpandedAndEmptyVolumesRemainReachable() {
        showDrawer()
        compose.onNodeWithText("第一卷·旧事").assertIsDisplayed()
        compose.onNodeWithText("章节1").assertDoesNotExist()
        compose.onNodeWithText("第二卷·重逢").performClick()
        compose.onNodeWithText("灯下故人").assertDoesNotExist()
        compose.onNodeWithText("第三卷·未完").assertIsDisplayed()
        compose.onNodeWithText("0章·0字").assertIsDisplayed()
        compose.onNodeWithText("第一卷·旧事").performClick()
        compose.onNodeWithText("章节1").assertIsDisplayed()
        compose.onNodeWithText("第一卷·旧事").performClick()
        compose.onNodeWithText("第二卷·重逢").performClick()
        compose.onNodeWithText("灯下故人").assertIsDisplayed().assertIsSelected()
    }

    @Test
    fun narrowLargeFontDrawerKeepsControlsReachableAndBlankAreaDoesNotDismissIt() {
        val state = showDrawer(width = 320.dp, fontScale = 1.3f)
        compose.onNodeWithText("章节目录").assertIsDisplayed()
        compose.onNodeWithText("正序").assertIsDisplayed()
        compose.onNodeWithContentDescription("关闭章节目录").assertIsDisplayed()
        saveScreenshot("reader-catalog-narrow.png")
        compose.onNodeWithTag(FIXTURE).performTouchInput {
            click(Offset(width - 16f, height - 40f))
        }
        compose.runOnIdle { assertEquals(0, state.dismissCalls) }
        compose.onNodeWithTag(FIXTURE).performTouchInput {
            click(Offset(10f, height / 2f))
        }
        compose.onNodeWithText("章节目录").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(1, state.dismissCalls)
            state.visible = true
        }
        compose.onNodeWithContentDescription("关闭章节目录").performClick()
        compose.onNodeWithText("章节目录").assertDoesNotExist()
        compose.runOnIdle { assertEquals(2, state.dismissCalls) }
    }

    @Test
    fun openingDeepInTheBookLocatesCurrentChapterAndUnassignedChaptersAreSelectable() {
        val chapters = (1L..100L).map { number ->
            Chapter(id = number, bookId = 1L, title = "独立章节$number", sortOrder = number.toInt())
        }
        val state = showDrawer(chapters = chapters, volumes = emptyList(), currentId = 90L)
        compose.onNodeWithText("正在读·第90章").assertIsDisplayed()
        compose.onNodeWithText("独立章节90").assertIsDisplayed().assertIsSelected()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("未分卷"))
        compose.onNodeWithText("未分卷").assertIsDisplayed()
        compose.onNodeWithText("100章·1000字").assertIsDisplayed()
        compose.onNodeWithText("独立章节1").performClick()
        compose.runOnIdle { assertEquals(1L, state.selectedId) }
    }

    @Test
    fun chaptersArrivingAfterOpeningStillLocateTheCurrentChapter() {
        val state = showDrawer(chapters = emptyList(), volumes = emptyList(), currentId = 90L)
        compose.onNodeWithText("还没有章节").assertIsDisplayed()
        compose.runOnIdle {
            state.chapters = (1L..100L).map { number ->
                Chapter(id = number, bookId = 1L, title = "晚到章节$number", sortOrder = number.toInt())
            }
        }
        compose.onNodeWithText("正在读·第90章").assertIsDisplayed()
        compose.onNodeWithText("晚到章节90").assertIsDisplayed().assertIsSelected()
    }

    @Test
    fun emptyBookShowsAnEmptyStateAndCanBeClosed() {
        val state = showDrawer(chapters = emptyList(), volumes = emptyList(), currentId = -1L)
        compose.onNodeWithText("0卷·0章·0字").assertIsDisplayed()
        compose.onNodeWithText("暂无章节").assertIsDisplayed()
        compose.onNodeWithText("还没有章节").assertIsDisplayed()
        compose.onNodeWithContentDescription("关闭章节目录").performClick()
        compose.runOnIdle { assertEquals(1, state.dismissCalls) }
    }

    private fun showDrawer(
        width: Dp = 440.dp,
        fontScale: Float = 1f,
        chapters: List<Chapter> = fixtureChapters(),
        volumes: List<Volume> = fixtureVolumes(),
        currentId: Long = 13L
    ): DrawerState {
        val state = DrawerState(chapters)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                MaterialTheme {
                    Box(Modifier.width(width).fillMaxHeight().background(Color.White).testTag(FIXTURE)) {
                        ReaderCatalogDrawer(
                            visible = state.visible,
                            book = Book(id = 1L, title = "书本名"),
                            chapters = state.chapters,
                            volumes = volumes,
                            currentId = currentId,
                            wordCounts = state.chapters.associate { it.id to 10 },
                            onSelect = { state.selectedId = it; state.visible = false },
                            onDismiss = { state.dismissCalls++; state.visible = false }
                        )
                    }
                }
            }
        }
        return state
    }

    private fun saveScreenshot(name: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = requireNotNull(context.getExternalFilesDir("ui-test-screenshots"))
        check(directory.isDirectory || directory.mkdirs())
        File(directory, name).outputStream().use {
            compose.onNodeWithTag(FIXTURE).captureToImage().asAndroidBitmap()
                .compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private class DrawerState(initialChapters: List<Chapter>) {
        var chapters by mutableStateOf(initialChapters)
        var visible by mutableStateOf(true)
        var selectedId: Long? = null
        var dismissCalls = 0
    }

    private companion object {
        const val FIXTURE = "reader-catalog-fixture"
        fun fixtureVolumes() = listOf(
            Volume(1L, 1L, "第一卷·旧事", sortOrder = 0),
            Volume(2L, 1L, "第二卷·重逢", sortOrder = 1),
            Volume(3L, 1L, "第三卷·未完", sortOrder = 2)
        )
        fun fixtureChapters() = (1L..24L).map { number ->
            Chapter(
                id = number, bookId = 1L, volumeId = if (number <= 12L) 1L else 2L,
                title = when (number) { 13L -> "灯下故人"; 14L -> "雨夜来信"; else -> "章节$number" },
                sortOrder = number.toInt()
            )
        }
    }
}
