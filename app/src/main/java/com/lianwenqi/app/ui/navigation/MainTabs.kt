package com.lianwenqi.app.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import com.lianwenqi.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

internal data class TabItem(
    val route: String,
    val label: String,
    val iconRes: Int,
    val iconWidth: Dp,
    val iconHeight: Dp
)

internal val tabs = listOf(
    TabItem("bookshelf", "书架", R.drawable.ic_nav_shelf, 18.dp, 19.dp),
    TabItem("ai", "AI聊天", R.drawable.ic_nav_chat, 22.dp, 22.dp),
    TabItem("settings", "设置", R.drawable.ic_nav_settings, 23.dp, 23.dp)
)

@Composable
internal fun rememberMainTabState(shell: ScreenNavigation): MainTabState {
    val pager = rememberPagerState { tabs.size }
    val scope = rememberCoroutineScope()
    return remember(shell, pager, scope) { MainTabState(shell, pager, scope) }
}

/** 点击和拖动共用同一个分页位置。快速改选时从当前位移继续，不补播中间的点击。 */
internal class MainTabState(
    val shell: ScreenNavigation,
    val pager: PagerState,
    private val scope: CoroutineScope
) {
    private var animation: Job? = null
    private var requested by mutableStateOf<Int?>(null)
    val selectedRoute get() = tabs[requested ?: pager.currentPage].route
    val settledRoute get() = tabs[pager.settledPage].route
    val moving get() = requested != null || pager.isScrollInProgress
    val position get() = pager.currentPage + pager.currentPageOffsetFraction

    fun selectionFraction(index: Int) = (1f - abs(position - index)).coerceIn(0f, 1f)

    fun select(route: String) {
        val index = tabs.indexOfFirst { it.route == route }
        if (!shell.isCurrent || index < 0 || requested == index || (!moving && index == pager.currentPage)) return
        animation?.cancel()
        requested = index
        val job = scope.launch {
            val duration = (200 + 200 * abs(index - position)).toInt()
            pager.animateScrollToPage(index, animationSpec = tween(duration, easing = EaseInOut))
        }
        animation = job
        job.invokeOnCompletion {
            // 连续改选后可能再次点回同一个标签，只有最后一次点击可以清除目标。
            if (animation === job) requested = null
        }
    }
}

/** 手势预览页不能发起导航。阅读器截图完成后还要再检查一次发起请求的页面。 */
internal class MainTabNavigation(private val state: MainTabState, private val page: Int) {
    var attached = true
    val isSettled get() = !state.moving && state.pager.currentPage == page
    val isCurrent get() = attached && isSettled && state.shell.isCurrent

    fun navigateInParent(route: String) = state.shell.navigateFrom(route) { isCurrent }

    fun selectTab(route: String) {
        if (isCurrent) state.select(route)
    }
}

@Composable
internal fun MainTabHost(
    state: MainTabState,
    modifier: Modifier = Modifier,
    swipeEnabled: Boolean = true,
    content: @Composable (String, MainTabNavigation) -> Unit
) {
    // 子页面的编辑、批量选择等返回处理在此之后注册，仍优先于返回书架。
    BackHandler(enabled = state.moving || state.pager.currentPage != 0) {
        state.select(tabs.first().route)
    }
    // 即使从首页进入二级页面，仍保留每个标签的列表位置和子页签。
    val savedPages = rememberSaveableStateHolder()
    // 首屏先画当前标签。等入场结束再分帧准备其余两页，避免横滑中途创建聊天和设置页。
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var retained by remember(state) { mutableIntStateOf(0) }
    LaunchedEffect(state, lifecycle, state.moving) {
        while (retained < tabs.lastIndex && !state.moving) {
            withFrameNanos { }
            lifecycle.withResumed { if (!state.moving) retained++ }
        }
    }
    HorizontalPager(
        state = state.pager,
        modifier = modifier.fillMaxSize(),
        key = { tabs[it].route },
        beyondViewportPageCount = retained,
        userScrollEnabled = swipeEnabled,
        flingBehavior = PagerDefaults.flingBehavior(
            state = state.pager,
            snapAnimationSpec = spring(dampingRatio = 1f, stiffness = 260f)
        )
    ) { page ->
        val route = tabs[page].route
        val navigation = remember(state, page) { MainTabNavigation(state, page) }
        DisposableEffect(navigation) {
            onDispose { navigation.attached = false }
        }
        val guard = if (navigation.isSettled) Modifier else Modifier.clearAndSetSemantics { }
            .onPreviewKeyEvent { true }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                }
            }
        Box(Modifier.fillMaxSize().then(guard)) {
            savedPages.SaveableStateProvider(route) { content(route, navigation) }
        }
    }
}
