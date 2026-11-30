package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BookDetailTabsUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun switchingRetainsBothPagesLocalStateAndScrollPositions() {
        var starts = 0
        var disposals = 0
        compose.setContent {
            MaterialTheme {
                BookDetailTabs(
                    modifier = Modifier.width(360.dp).height(500.dp),
                    catalogContent = {
                        DisposableEffect(Unit) {
                            starts++
                            onDispose { disposals++ }
                        }
                        StatefulPage("分卷")
                    },
                    outlineContent = { StatefulPage("大纲分类") }
                )
            }
        }
        compose.onNodeWithText("展开分卷").performClick()
        compose.onNodeWithTag("分卷列表").performScrollToIndex(40)
        compose.onNodeWithText("分卷条目40").assertIsDisplayed()
        compose.onNodeWithText("大纲").performClick()
        compose.onNodeWithText("展开大纲分类").performClick()
        compose.onNodeWithTag("大纲分类列表").performScrollToIndex(35)
        compose.onNodeWithText("目录").performClick()
        compose.onNodeWithText("收起分卷").assertIsDisplayed()
        compose.onNodeWithText("分卷条目40").assertIsDisplayed()
        compose.onNodeWithText("大纲").performClick()
        compose.onNodeWithText("收起大纲分类").assertIsDisplayed()
        compose.onNodeWithText("大纲分类条目35").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(1, starts)
            assertEquals(0, disposals)
        }
    }

    @Test
    fun switchingSlidesContinuouslyAndCanReverseBeforeSettling() {
        simplePages()
        compose.waitForIdle()
        val width = compose.onNodeWithTag("pages").fetchSemanticsNode().boundsInRoot.width
        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithText("大纲").performClick()
            compose.mainClock.advanceTimeBy(96)
            val incomingLeft = compose.onNodeWithTag("outline-page").fetchSemanticsNode().boundsInRoot.left
            assertTrue("动画中途应能看到部分进入的大纲页", incomingLeft > 0f && incomingLeft < width)
            compose.onNodeWithText("目录").performClick()
            compose.mainClock.advanceTimeBy(400)
            compose.onNodeWithText("目录").assertIsSelected()
            compose.onNodeWithText("目录页内容").assertIsDisplayed()
            assertEquals(0f, compose.onNodeWithTag("catalog-page").fetchSemanticsNode().boundsInRoot.left, 1f)
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test
    fun reversingBeforeFirstAnimationFrameHonorsLastClick() {
        simplePages()
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithText("大纲").performClick()
            compose.onNodeWithText("目录").performClick()
            compose.mainClock.advanceTimeBy(400)
            compose.onNodeWithText("目录").assertIsSelected()
            compose.onNodeWithText("目录页内容").assertIsDisplayed()
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test
    fun swipingKeepsTabSelectionInSync() {
        simplePages()
        compose.onNodeWithTag("pages").performTouchInput { swipeLeft() }
        compose.onNodeWithText("大纲").assertIsSelected()
        compose.onNodeWithText("大纲页内容").assertIsDisplayed()
        compose.onNodeWithTag("pages").performTouchInput { swipeRight() }
        compose.onNodeWithText("目录").assertIsSelected()
        compose.onNodeWithText("目录页内容").assertIsDisplayed()
    }

    @Test
    fun returningFromTemporaryManagementPageKeepsSelectedTab() {
        var showTabs by mutableStateOf(true)
        compose.setContent {
            MaterialTheme {
                val pagerState = rememberPagerState(pageCount = { 2 })
                if (showTabs) {
                    BookDetailTabs(
                        modifier = Modifier.width(360.dp).height(500.dp),
                        pagerState = pagerState,
                        catalogContent = { Text("目录页内容") },
                        outlineContent = { Text("大纲页内容") }
                    )
                }
            }
        }
        compose.onNodeWithText("大纲").performClick()
        compose.onNodeWithText("大纲").assertIsSelected()
        compose.runOnIdle { showTabs = false }
        compose.waitForIdle()
        compose.runOnIdle { showTabs = true }
        compose.onNodeWithText("大纲").assertIsSelected()
        compose.onNodeWithText("大纲页内容").assertIsDisplayed()
    }

    private fun simplePages() {
        compose.setContent {
            MaterialTheme {
                BookDetailTabs(
                    modifier = Modifier.width(360.dp).height(500.dp).testTag("pages"),
                    catalogContent = {
                        Box(Modifier.fillMaxSize().testTag("catalog-page")) { Text("目录页内容") }
                    },
                    outlineContent = {
                        Box(Modifier.fillMaxSize().testTag("outline-page")) { Text("大纲页内容") }
                    }
                )
            }
        }
    }
}

@Composable
private fun StatefulPage(label: String) {
    var expanded by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        TextButton(onClick = { expanded = !expanded }) {
            Text("${if (expanded) "收起" else "展开"}$label")
        }
        LazyColumn(Modifier.weight(1f).testTag("${label}列表")) {
            items(80) { Text("${label}条目$it", Modifier.height(48.dp)) }
        }
    }
}
