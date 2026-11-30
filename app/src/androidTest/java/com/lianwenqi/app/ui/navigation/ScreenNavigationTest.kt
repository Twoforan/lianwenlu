package com.lianwenqi.app.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.clickable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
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
    fun unguardedLegacyCallbackReproducesManualOpeningOverBookshelf() {
        start()
        composeRule.runOnUiThread { fixture.tabs.selectTab("settings", fixture.shell) }
        settle()
        // 旧接线直接捕获 rootNav，不检查调用时的来源页面。
        val legacyManualCallback = { fixture.root.navigate("manual") }
        composeRule.runOnUiThread { fixture.tabs.selectTab("bookshelf", fixture.shell) }
        settle()
        composeRule.runOnUiThread {
            legacyManualCallback()
            assertEquals("bookshelf", fixture.tabs.currentDestination?.route)
            assertEquals("manual", fixture.root.currentDestination?.route)
        }
        settle()
    }

    @Test
    fun oldSettingsCallbackCannotOpenManualAfterSwitchingToBookshelf() {
        start()
        composeRule.runOnUiThread { fixture.tabs.selectTab("settings", fixture.shell) }
        settle()
        composeRule.runOnUiThread {
            val oldSettings = fixture.tabActions.getValue("settings")
            assertTrue(oldSettings.isCurrent)
            fixture.tabs.selectTab("bookshelf", fixture.shell)
            // 模拟旧设置卡片在切换窗口内收到的点击。
            oldSettings.navigateInParent("manual")
            assertEquals("shell", fixture.root.currentDestination?.route)
            assertEquals("bookshelf", fixture.tabs.currentDestination?.route)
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
        composeRule.runOnUiThread { assertEquals("bookshelf", fixture.tabs.currentDestination?.route) }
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
        lateinit var oldShelf: ScreenNavigation
        composeRule.runOnUiThread {
            oldShelf = fixture.tabActions.getValue("bookshelf")
            fixture.tabs.selectTab("settings", fixture.shell)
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
            fixture.tabs.selectTab("bookshelf", fixture.shell)
            assertEquals("manual", fixture.root.currentDestination?.route)
            assertEquals("settings", fixture.tabs.currentDestination?.route)
        }
    }

    @Test
    fun switchingTabsRestoresStateAndRepeatedSelectionDoesNotDuplicateTheTab() {
        start()
        composeRule.runOnUiThread { fixture.tabs.selectTab("settings", fixture.shell) }
        settle()
        composeRule.onNodeWithText("settings:0").performClick()
        settle()
        composeRule.onNodeWithText("settings:1").assertIsDisplayed()
        composeRule.runOnUiThread { fixture.tabs.selectTab("bookshelf", fixture.shell) }
        settle()
        composeRule.runOnUiThread { fixture.tabs.selectTab("settings", fixture.shell) }
        settle()
        composeRule.onNodeWithText("settings:1").assertIsDisplayed()
        composeRule.runOnUiThread {
            val entry = fixture.tabs.currentBackStackEntry
            fixture.tabs.selectTab("settings", fixture.shell)
            fixture.tabs.selectTab("settings", fixture.shell)
            assertTrue(entry === fixture.tabs.currentBackStackEntry)
        }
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
        lateinit var tabs: NavHostController
        lateinit var shell: ScreenNavigation
        val rootActions = mutableMapOf<String, ScreenNavigation>()
        val tabActions = mutableMapOf<String, ScreenNavigation>()

        @Composable
        fun Content() {
            val rootController = rememberNavController()
            SideEffect { root = rootController }
            NavHost(rootController, startDestination = "shell") {
                guardedComposable(rootController, "shell") { _, shellNavigation ->
                    val tabController = rememberNavController()
                    SideEffect {
                        shell = shellNavigation
                        tabs = tabController
                    }
                    NavHost(
                        tabController,
                        startDestination = "bookshelf",
                        enterTransition = { EnterTransition.None },
                        exitTransition = { ExitTransition.None },
                        popEnterTransition = { EnterTransition.None },
                        popExitTransition = { ExitTransition.None }
                    ) {
                        listOf("bookshelf", "settings", "ai").forEach { route ->
                            guardedComposable(tabController, route, parent = shellNavigation) { _, navigation ->
                                SideEffect { tabActions[route] = navigation }
                                var count by rememberSaveable { mutableStateOf(0) }
                                Text("$route:$count", Modifier.clickable { count++ })
                            }
                        }
                    }
                }
                listOf("book", "editor", "manual", "reader").forEach { route ->
                    guardedComposable(rootController, route) { _, navigation ->
                        SideEffect { rootActions[route] = navigation }
                        Text(route)
                    }
                }
            }
        }
    }
}
