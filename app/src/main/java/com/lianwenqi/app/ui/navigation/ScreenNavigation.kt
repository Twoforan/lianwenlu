package com.lianwenqi.app.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.compositionLocalOf
import androidx.lifecycle.Lifecycle
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable

internal val LocalReaderEntry = compositionLocalOf<((String, () -> Unit) -> Unit)?> { null }

/** 统一为每个页面绑定来源校验，避免新增页面遗漏防护。 */
internal fun NavGraphBuilder.guardedComposable(
    controller: NavHostController,
    route: String,
    arguments: List<NamedNavArgument> = emptyList(),
    parent: ScreenNavigation? = null,
    enterTransition: (AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition?)? = null,
    content: @Composable (NavBackStackEntry, ScreenNavigation) -> Unit
) {
    composable(route, arguments = arguments, enterTransition = enterTransition) { entry ->
        val readerEntry = LocalReaderEntry.current
        val navigation = remember(controller, entry, parent, readerEntry) {
            ScreenNavigation(controller, entry, parent, readerEntry)
        }
        content(entry, navigation)
    }
}

/**
 * 导航动画结束前，离开的页面仍可能留在 Compose 中并收到点击或异步回调。
 * 每次操作都检查原始 entry，而不是只比较 route，避免旧页面推动新页面的返回栈。
 * Tab 的操作还必须确认外层 shell 仍处于前台。
 */
internal class ScreenNavigation(
    private val controller: NavHostController,
    private val source: NavBackStackEntry,
    private val parent: ScreenNavigation? = null,
    private val readerEntry: ((String, () -> Unit) -> Unit)? = null
) {
    val isCurrent: Boolean
        get() = controller.currentBackStackEntry === source &&
            source.lifecycle.currentState == Lifecycle.State.RESUMED &&
            (parent?.isCurrent != false)

    fun navigate(route: String) = navigateFrom(route) { true }

    private fun navigateFrom(route: String, originIsCurrent: () -> Boolean) {
        if (isCurrent && originIsCurrent()) {
            var committed = false
            val commit = {
                val firstCommit = !committed
                committed = true
                if (firstCommit && isCurrent && originIsCurrent()) {
                    controller.navigate(route) { launchSingleTop = true }
                }
                Unit
            }
            if (route.startsWith("reader/") && readerEntry != null) readerEntry.invoke(route, commit)
            else commit()
        }
    }

    fun popBackStack() {
        if (isCurrent) controller.popBackStack()
    }

    fun navigateInParent(route: String) {
        if (isCurrent) parent?.navigateFrom(route) { isCurrent }
    }

    fun selectTab(route: String) {
        if (isCurrent) controller.selectTab(route, parent)
    }
}

/** 底栏使用点击当下的 entry，不能使用上一次重组捕获的 currentRoute。 */
internal fun NavHostController.selectTab(route: String, parent: ScreenNavigation?) {
    val source = currentBackStackEntry ?: return
    if (parent?.isCurrent == false ||
        source.lifecycle.currentState != Lifecycle.State.RESUMED ||
        source.destination.route == route
    ) return

    navigate(route) {
        popUpTo(graph.startDestinationId) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
