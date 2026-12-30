package com.lianwenqi.app.ui.navigation

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 使用真实 Compose 导航与转场生命周期；不访问用户数据库或网络。 */
@RunWith(AndroidJUnit4::class)
class ScreenNavigationTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val fixture = NavigationFixture()

    @Test
    fun tappingAcrossTwoTabsPassesThroughChatAndSystemBackReturnsToBookshelf() {
        start()
        composeRule.runOnUiThread {
            fixture.tabs.select("settings")
            assertEquals("settings", fixture.tabs.selectedRoute)
        }
        composeRule.mainClock.advanceTimeBy(176)
        assertMovingBetween(.05f, .95f)
        composeRule.mainClock.advanceTimeBy(256)
        assertMovingBetween(1.05f, 1.95f)
        assertSettledOn("settings")
        composeRule.runOnUiThread { fixture.backDispatcher.onBackPressed() }
        composeRule.mainClock.advanceTimeBy(176)
        assertMovingBetween(1.05f, 1.95f)
        assertSettledOn("bookshelf")
        assertRoot("shell")
    }

    @Test
    fun draggingFollowsTheFingerBeforeReleaseAndSwipesBothWays() {
        start()
        val host = composeRule.onRoot()
        host.performTouchInput {
            down(Offset(width * .9f, centerY))
            moveTo(Offset(width * .65f, centerY), 64)
        }
        composeRule.mainClock.advanceTimeByFrame()
        assertMovingBetween(.1f, .3f)
        host.performTouchInput { moveTo(Offset(width * .26f, centerY), 80) }
        composeRule.mainClock.advanceTimeByFrame()
        assertMovingBetween(.5f, .75f)
        composeRule.runOnUiThread {
            val oldShelf = fixture.tabActions.getValue("bookshelf")
            val incomingChat = fixture.tabActions.getValue("ai")
            assertFalse(oldShelf.isCurrent)
            assertFalse(incomingChat.isCurrent)
            oldShelf.navigateInParent("book")
            incomingChat.navigateInParent("reader")
            assertEquals("shell", fixture.root.currentDestination?.route)
        }
        host.performTouchInput { up() }
        assertSettledOn("ai")
        host.performTouchInput { swipeLeft() }
        assertSettledOn("settings")
        host.performTouchInput { swipeRight() }
        assertSettledOn("ai")
        composeRule.runOnUiThread { fixture.backDispatcher.onBackPressed() }
        assertSettledOn("bookshelf")
    }

    @Test
    fun shortSlowDragReturnsToTheCurrentTabWithoutClickingIt() {
        start()
        val host = composeRule.onRoot()
        host.performTouchInput {
            down(Offset(width * .75f, centerY))
            moveTo(Offset(width * .66f, centerY), 200)
        }
        composeRule.mainClock.advanceTimeByFrame()
        assertMovingBetween(.01f, .12f)
        host.performTouchInput {
            advanceEventTime(160)
            up()
        }
        assertSettledOn("bookshelf")
    }

    @Test
    fun nestedContentKeepsItsHorizontalAndVerticalGestures() {
        val horizontal = ScrollState(0)
        val vertical = ScrollState(0)
        fixture.childModifier = Modifier.horizontalScroll(horizontal).verticalScroll(vertical).size(4000.dp)
        start()
        composeRule.onRoot().performTouchInput { swipeLeft() }
        settle()
        composeRule.runOnUiThread { assertTrue(horizontal.value > 0) }
        composeRule.onRoot().performTouchInput { swipeUp() }
        settle()
        composeRule.runOnUiThread {
            assertTrue(vertical.value > 0)
            assertEquals("bookshelf", fixture.tabs.settledRoute)
            assertEquals(0f, fixture.tabs.position, .001f)
        }
    }

    @Test
    fun disablingSwipesWhileTypingStillAllowsTabSelection() {
        fixture.swipeEnabled = false
        // 禁用翻页后子控件仍会响应点击。只让文字可点，避免背景横滑被整屏按钮记作点击。
        fixture.childModifier = Modifier.wrapContentSize(Alignment.TopStart)
        start()
        composeRule.onRoot().performTouchInput { swipeLeft() }
        assertSettledOn("bookshelf")
        composeRule.runOnUiThread { fixture.tabActions.getValue("bookshelf").selectTab("ai") }
        assertSettledOn("ai")
    }

    @Test
    fun movingTabsIgnoreContentTapsAndOnlyKeepTheLastTabRequest() {
        start()
        composeRule.runOnUiThread { fixture.tabs.select("ai") }
        composeRule.mainClock.advanceTimeBy(176)
        assertMovingBetween(.2f, .8f)
        composeRule.onRoot().performTouchInput {
            click(Offset(width * .1f, center.y))
            click(Offset(width * .9f, center.y))
        }
        composeRule.runOnUiThread {
            fixture.tabs.select("bookshelf")
            fixture.tabs.select("settings")
            assertEquals("settings", fixture.tabs.selectedRoute)
        }
        assertSettledOn("settings")
        composeRule.runOnUiThread { fixture.tabs.select("ai") }
        composeRule.mainClock.advanceTimeBy(100)
        composeRule.runOnUiThread {
            fixture.tabs.select("bookshelf")
            fixture.tabs.select("ai")
        }
        assertSettledOn("ai")
        composeRule.runOnUiThread { fixture.tabs.select("bookshelf") }
        assertSettledOn("bookshelf")
    }

    private fun assertMovingBetween(min: Float, max: Float) {
        composeRule.waitForIdle()
        composeRule.runOnUiThread {
            val pager = fixture.tabs.pager
            val position = pager.currentPage + pager.currentPageOffsetFraction
            assertTrue("position=$position expected=$min..$max", position in min..max)
            assertTrue(fixture.tabs.moving)
            val visible = pager.layoutInfo.visiblePagesInfo
            assertEquals(2, visible.size)
            assertEquals(pager.layoutInfo.pageSize, visible.last().offset - visible.first().offset)
        }
    }

    private fun assertSettledOn(route: String, count: Int = 0) {
        settle()
        composeRule.runOnUiThread {
            assertEquals(route, fixture.tabs.selectedRoute)
            assertEquals(route, fixture.tabs.settledRoute)
            assertFalse(fixture.tabs.moving)
            assertTrue(fixture.tabActions.getValue(route).isCurrent)
        }
        composeRule.onNodeWithText("$route:$count").assertIsDisplayed()
    }

    @Test
    fun unguardedLegacyCallbackReproducesManualOpeningOverBookshelf() {
        start()
        composeRule.runOnUiThread { fixture.tabs.select("settings") }
        settle()
        // 旧接线直接捕获 rootNav，不检查调用时的来源页面。
        val legacyManualCallback = { fixture.root.navigate("manual") }
        composeRule.runOnUiThread { fixture.tabs.select("bookshelf") }
        settle()
        composeRule.runOnUiThread {
            legacyManualCallback()
            assertEquals("bookshelf", fixture.tabs.selectedRoute)
            assertEquals("manual", fixture.root.currentDestination?.route)
        }
        settle()
    }

    @Test
    fun oldSettingsCallbackCannotOpenManualAfterSwitchingToBookshelf() {
        start()
        composeRule.runOnUiThread { fixture.tabs.select("settings") }
        settle()
        composeRule.runOnUiThread {
            val oldSettings = fixture.tabActions.getValue("settings")
            assertTrue(oldSettings.isCurrent)
            fixture.tabs.select("bookshelf")
            // 模拟旧设置卡片在切换窗口内收到的点击。
            oldSettings.navigateInParent("manual")
            assertEquals("shell", fixture.root.currentDestination?.route)
            assertEquals("bookshelf", fixture.tabs.selectedRoute)
            assertFalse(oldSettings.isCurrent)
        }
        settle()
        composeRule.runOnUiThread { fixture.tabActions.getValue("bookshelf").navigateInParent("book") }
        settle()
        assertRoot("book")
    }

    @Test
    fun outgoingCatalogCannotOpenEditorAfterReturningToBookshelf() {
        start()
        openBook()
        composeRule.runOnUiThread {
            val oldCatalog = fixture.rootActions.getValue("book")
            oldCatalog.popBackStack()
            oldCatalog.navigate("editor")
            assertEquals("shell", fixture.root.currentDestination?.route)
            assertFalse(oldCatalog.isCurrent)
        }
        settle()
        assertRoot("shell")
        composeRule.runOnUiThread { assertEquals("bookshelf", fixture.tabs.selectedRoute) }
    }

    @Test
    fun rapidNavigationAndBackCallbacksOnlyChangeTheStackOnce() {
        start()
        composeRule.runOnUiThread {
            val shelf = fixture.tabActions.getValue("bookshelf")
            shelf.navigateInParent("book")
            shelf.navigateInParent("manual")
            shelf.navigateInParent("book")
            assertEquals("book", fixture.root.currentDestination?.route)
        }
        settle()
        composeRule.runOnUiThread { fixture.rootActions.getValue("book").navigate("editor") }
        settle()
        composeRule.runOnUiThread {
            val editor = fixture.rootActions.getValue("editor")
            editor.popBackStack()
            editor.popBackStack()
            assertEquals("book", fixture.root.currentDestination?.route)
        }
        settle()
        assertRoot("book")
        composeRule.runOnUiThread { fixture.rootActions.getValue("book").popBackStack() }
        settle()
        assertRoot("shell")
    }

    @Test
    fun incomingPageCannotNavigateBeforeItsTransitionFinishes() {
        start()
        composeRule.runOnUiThread { fixture.tabActions.getValue("bookshelf").navigateInParent("book") }
        // 只推进一帧，页面已经创建，但默认淡入动画尚未结束。
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
        composeRule.runOnUiThread {
            val entry = fixture.root.currentBackStackEntry!!
            assertEquals("book", entry.destination.route)
            assertEquals(Lifecycle.State.STARTED, entry.lifecycle.currentState)
            val incoming = ScreenNavigation(fixture.root, entry)
            incoming.navigate("editor")
            incoming.popBackStack()
            assertEquals("book", fixture.root.currentDestination?.route)
        }
        settle()
        composeRule.runOnUiThread { fixture.rootActions.getValue("book").navigate("editor") }
        settle()
        assertRoot("editor")
    }

    @Test
    fun oldEntryCannotControlANewInstanceOfTheSameRoute() {
        start()
        openBook()
        lateinit var oldBook: ScreenNavigation
        composeRule.runOnUiThread {
            oldBook = fixture.rootActions.getValue("book")
            oldBook.popBackStack()
        }
        settle()
        openBook()
        composeRule.runOnUiThread {
            val newBook = fixture.rootActions.getValue("book")
            assertNotSame(oldBook, newBook)
            assertTrue(newBook.isCurrent)
            oldBook.navigate("editor")
            oldBook.popBackStack()
            assertFalse(oldBook.isCurrent)
            assertEquals("book", fixture.root.currentDestination?.route)
        }
    }

    @Test
    fun latePreviewAndHiddenTabCallbacksCannotReplaceTheCurrentPage() {
        start()
        lateinit var oldShelf: MainTabNavigation
        composeRule.runOnUiThread {
            oldShelf = fixture.tabActions.getValue("bookshelf")
            fixture.tabs.select("settings")
            // 模拟查询章节完成后的迟到回调。
            oldShelf.navigateInParent("reader")
            assertEquals("shell", fixture.root.currentDestination?.route)
        }
        settle()
        composeRule.runOnUiThread { fixture.tabActions.getValue("settings").navigateInParent("manual") }
        settle()
        composeRule.runOnUiThread {
            val hiddenSettings = fixture.tabActions.getValue("settings")
            assertFalse(hiddenSettings.isCurrent)
            hiddenSettings.navigateInParent("reader")
            fixture.tabs.select("bookshelf")
            assertEquals("manual", fixture.root.currentDestination?.route)
            assertEquals("settings", fixture.tabs.selectedRoute)
        }
    }

    @Test
    fun delayedReaderCommitWaitsForCaptureAndNavigatesFromTheCurrentTab() {
        fixture.deferReaderEntries()
        start()
        composeRule.runOnUiThread {
            fixture.tabActions.getValue("bookshelf").navigateInParent("reader/41")
            assertEquals("shell", fixture.root.currentDestination?.route)
            assertEquals(1, fixture.readerRequests.size)
            val request = fixture.readerRequests.single()
            assertEquals("reader/41", request.route)
            request.commit()
            assertEquals("reader/{bookId}", fixture.root.currentDestination?.route)
            assertEquals("41", fixture.root.currentBackStackEntry?.arguments?.getString("bookId"))
        }
        settle()
        assertRoot("reader/{bookId}")
    }

    @Test
    fun delayedReaderCommitCannotReplaceANewRootPage() {
        fixture.deferReaderEntries()
        start()
        composeRule.runOnUiThread {
            fixture.tabActions.getValue("bookshelf").navigateInParent("reader/42")
            fixture.shell.navigate("manual")
        }
        settle()
        composeRule.runOnUiThread {
            fixture.readerRequests.single().commit()
            assertEquals("manual", fixture.root.currentDestination?.route)
            assertEquals("shell", fixture.root.previousBackStackEntry?.destination?.route)
        }
        settle()
        assertRoot("manual")
    }

    @Test
    fun delayedReaderCommitKeepsTheOriginTabGuardAfterDelegatingToTheRoot() {
        fixture.deferReaderEntries()
        start()
        composeRule.runOnUiThread {
            fixture.tabActions.getValue("bookshelf").navigateInParent("reader/43")
            fixture.tabs.select("settings")
        }
        settle()
        composeRule.runOnUiThread {
            // The shell is still current, so checking only the root source would be insufficient.
            assertTrue(fixture.shell.isCurrent)
            assertEquals("settings", fixture.tabs.selectedRoute)
            fixture.readerRequests.single().commit()
            assertEquals("shell", fixture.root.currentDestination?.route)
            fixture.tabs.select("bookshelf")
        }
        settle()
        composeRule.runOnUiThread {
            // A rejected callback remains consumed even if its original tab becomes visible again.
            fixture.readerRequests.single().commit()
            assertEquals("bookshelf", fixture.tabs.selectedRoute)
            assertEquals("shell", fixture.root.currentDestination?.route)
        }
    }

    @Test
    fun successfulReaderCommitCannotRunTwiceOrReopenAfterReturning() {
        fixture.deferReaderEntries()
        start()
        openBook()
        composeRule.runOnUiThread {
            fixture.rootActions.getValue("book").navigate("reader/44")
            val request = fixture.readerRequests.single()
            request.commit()
            val readerEntry = fixture.root.currentBackStackEntry
            request.commit()
            assertTrue(readerEntry === fixture.root.currentBackStackEntry)
        }
        settle()
        composeRule.runOnUiThread { fixture.rootActions.getValue("reader/{bookId}").popBackStack() }
        settle()
        composeRule.runOnUiThread {
            assertTrue(fixture.rootActions.getValue("book").isCurrent)
            fixture.readerRequests.single().commit()
            assertEquals("book", fixture.root.currentDestination?.route)
            assertEquals("shell", fixture.root.previousBackStackEntry?.destination?.route)
        }
    }

    @Test
    fun rejectedReaderCommitStaysConsumedWhenTheSameRootEntryReturns() {
        fixture.deferReaderEntries()
        start()
        openBook()
        lateinit var originalBook: ScreenNavigation
        composeRule.runOnUiThread {
            originalBook = fixture.rootActions.getValue("book")
            originalBook.navigate("reader/45")
            originalBook.navigate("editor")
        }
        settle()
        composeRule.runOnUiThread {
            fixture.readerRequests.single().commit()
            assertEquals("editor", fixture.root.currentDestination?.route)
            fixture.rootActions.getValue("editor").popBackStack()
        }
        settle()
        composeRule.runOnUiThread {
            assertTrue(originalBook.isCurrent)
            fixture.readerRequests.single().commit()
            assertEquals("book", fixture.root.currentDestination?.route)
        }
    }

    @Test
    fun retainedTabsStayInactiveUntilSelected() {
        start()
        val prepared = composeRule.runOnUiThread { fixture.tabActions.toMap() }
        assertEquals(tabs.map { it.route }.toSet(), prepared.keys)
        composeRule.onNodeWithText("settings:0").assertDoesNotExist()
        composeRule.runOnUiThread {
            assertFalse(prepared.getValue("settings").isCurrent)
            fixture.tabs.select("settings")
        }
        assertSettledOn("settings")
        composeRule.onNodeWithText("bookshelf:0").assertDoesNotExist()
        composeRule.runOnUiThread {
            assertFalse(prepared.getValue("bookshelf").isCurrent)
            assertTrue(prepared.getValue("settings").isCurrent)
            fixture.tabs.select("bookshelf")
        }
        assertSettledOn("bookshelf")
        composeRule.runOnUiThread {
            prepared.forEach { (route, tab) -> assertSame(tab, fixture.tabActions.getValue(route)) }
        }
    }

    @Test
    fun switchingTabsRestoresStateAndRepeatedSelectionDoesNotDuplicateTheTab() {
        start()
        composeRule.runOnUiThread { fixture.tabs.select("settings") }
        assertSettledOn("settings")
        composeRule.onNodeWithText("settings:0").performClick()
        assertSettledOn("settings", count = 1)
        composeRule.runOnUiThread { fixture.tabs.select("bookshelf") }
        assertSettledOn("bookshelf")
        composeRule.runOnUiThread { fixture.tabs.select("settings") }
        assertSettledOn("settings", count = 1)
        composeRule.runOnUiThread {
            fixture.tabs.select("settings")
            fixture.tabs.select("settings")
            assertFalse(fixture.tabs.moving)
            fixture.tabActions.getValue("settings").navigateInParent("manual")
        }
        settle()
        assertRoot("manual")
        composeRule.runOnUiThread { fixture.rootActions.getValue("manual").popBackStack() }
        assertSettledOn("settings", count = 1)
    }

    private fun start() {
        composeRule.setContent { fixture.Content() }
        composeRule.waitForIdle()
        composeRule.runOnUiThread {
            assertTrue(fixture.shell.isCurrent)
            assertTrue(fixture.tabActions.getValue("bookshelf").isCurrent)
        }
        composeRule.mainClock.autoAdvance = false
    }

    private fun openBook() {
        composeRule.runOnUiThread { fixture.tabActions.getValue("bookshelf").navigateInParent("book") }
        settle()
        assertRoot("book")
    }

    private fun settle() {
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
    }

    private fun assertRoot(route: String) {
        composeRule.runOnUiThread { assertEquals(route, fixture.root.currentDestination?.route) }
    }

    private class NavigationFixture {
        lateinit var root: NavHostController
        lateinit var tabs: MainTabState
        lateinit var shell: ScreenNavigation
        lateinit var backDispatcher: OnBackPressedDispatcher
        var swipeEnabled = true
        var childModifier: Modifier = Modifier
        val rootActions = mutableMapOf<String, ScreenNavigation>()
        val tabActions = mutableMapOf<String, MainTabNavigation>()
        val readerRequests = mutableListOf<ReaderRequest>()
        private var readerEntry: ((String, () -> Unit) -> Unit)? = null

        fun deferReaderEntries() {
            readerEntry = { route, commit -> readerRequests += ReaderRequest(route, commit) }
        }

        @Composable
        fun Content() {
            val rootController = rememberNavController()
            val dispatcher = checkNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
            SideEffect {
                root = rootController
                backDispatcher = dispatcher
            }
            CompositionLocalProvider(LocalReaderEntry provides readerEntry) {
                NavHost(rootController, startDestination = "shell") {
                    guardedComposable(rootController, "shell") { _, shellNavigation ->
                        val tabState = rememberMainTabState(shellNavigation)
                        SideEffect {
                            shell = shellNavigation
                            tabs = tabState
                        }
                        MainTabHost(tabState, swipeEnabled = swipeEnabled) { route, navigation ->
                            SideEffect { tabActions[route] = navigation }
                            var count by rememberSaveable { mutableStateOf(0) }
                            Text("$route:$count", Modifier.fillMaxSize().then(childModifier).clickable { count++ })
                        }
                    }
                    listOf("book", "editor", "manual", "reader", "reader/{bookId}").forEach { route ->
                        guardedComposable(rootController, route) { _, navigation ->
                            SideEffect { rootActions[route] = navigation }
                            Text(route)
                        }
                    }
                }
            }
        }

        class ReaderRequest(val route: String, val commit: () -> Unit)
    }
}
