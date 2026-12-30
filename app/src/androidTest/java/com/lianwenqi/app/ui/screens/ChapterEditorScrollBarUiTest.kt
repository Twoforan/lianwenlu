package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChapterEditorScrollBarUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun fillsOnlyTheSpaceBetweenTopAndBottomBars() {
        showEditor()

        scrollBar().assertHeightIsEqualTo(460.dp)
        val viewport = compose.onNodeWithTag("editor-viewport").fetchSemanticsNode().boundsInRoot
        val bar = scrollBar().fetchSemanticsNode().boundsInRoot
        assertEquals(viewport.top, bar.top, 0.5f)
        assertEquals(viewport.bottom, bar.bottom, 0.5f)
    }

    @Test
    fun followsBottomBarAndKeyboardSpaceChanges() {
        val bottomHeight = mutableStateOf(80.dp)
        showEditor(bottomHeight = { bottomHeight.value })
        scrollBar().assertHeightIsEqualTo(460.dp)

        compose.runOnIdle { bottomHeight.value = 240.dp }
        scrollBar().assertHeightIsEqualTo(300.dp)

        compose.runOnIdle { bottomHeight.value = 80.dp }
        scrollBar().assertHeightIsEqualTo(460.dp)
    }

    @Test
    fun draggingCanReachBothEnds() {
        var progress = 0f
        var starts = 0
        var ends = 0
        showEditor(onProgress = { progress = it }, onStart = { starts++ }, onEnd = { ends++ })

        scrollBar().performTouchInput {
            swipe(Offset(centerX, 1f), Offset(centerX, height - 1f), 600)
        }
        compose.runOnIdle {
            assertEquals(1f, progress, 0.001f)
            assertEquals(1, starts)
            assertEquals(1, ends)
        }
        scrollBar().performTouchInput {
            swipe(Offset(centerX, height - 1f), Offset(centerX, 1f), 600)
        }
        compose.runOnIdle {
            assertEquals(0f, progress, 0.001f)
            assertEquals(2, starts)
            assertEquals(2, ends)
        }
    }

    @Test
    fun accessibleProgressUsesTheLatestCallbackAndClampsToRange() {
        var progress = 0f
        showEditor(onProgress = { progress = it })

        scrollBar().performSemanticsAction(SemanticsActions.SetProgress) { it(0.75f) }
        compose.runOnIdle { assertEquals(0.75f, progress, 0.001f) }
        assertEquals(0.75f, scrollBar().fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current)
        scrollBar().performSemanticsAction(SemanticsActions.SetProgress) { it(2f) }
        compose.runOnIdle { assertEquals(1f, progress, 0.001f) }
    }

    private fun scrollBar() = compose.onNodeWithContentDescription("章节滚动条")

    private fun showEditor(
        bottomHeight: () -> androidx.compose.ui.unit.Dp = { 80.dp },
        onProgress: (Float) -> Unit = {},
        onStart: () -> Unit = {},
        onEnd: () -> Unit = {}
    ) {
        compose.setContent {
            var progress by remember { mutableFloatStateOf(0f) }
            Box(Modifier.size(320.dp, 600.dp)) {
                Scaffold(
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    topBar = { Box(Modifier.fillMaxWidth().height(60.dp)) },
                    bottomBar = { Box(Modifier.fillMaxWidth().height(bottomHeight())) }
                ) { padding ->
                    Box(Modifier.fillMaxSize().padding(padding)) {
                        Box(Modifier.fillMaxSize().testTag("editor-viewport"))
                        ChapterEditorScrollBar(
                            progress = progress,
                            onDragStart = onStart,
                            onDrag = { progress = it; onProgress(it) },
                            onDragEnd = onEnd,
                            modifier = Modifier.align(Alignment.CenterEnd)
                        )
                    }
                }
            }
        }
    }
}
