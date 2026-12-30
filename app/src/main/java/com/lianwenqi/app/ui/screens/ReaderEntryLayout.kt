package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.areNavigationBarsVisible
import androidx.compose.foundation.layout.areSystemBarsVisible
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.delay

/**
 * 首次进入全屏时，窗口和 Compose Insets 会随着系统栏动画连续变化。
 * 先只绘制阅读背景，等实际视口稳定后再创建正文和菜单，避免把非全屏首帧拉伸成全屏。
 * 就绪后不再隐藏内容，系统栏临时唤出、旋转屏幕或修改全屏设置均沿用现有阅读状态。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun rememberReaderEntryReady(
    immersive: Boolean,
    viewportSize: IntSize,
    menuVisible: Boolean
): Boolean = rememberReaderEntryReady(
    immersive, viewportSize,
    // 菜单默认展开时状态栏会一直显示，只等导航栏收起。
    systemBars = if (menuVisible) WindowInsets.navigationBars else WindowInsets.systemBars,
    systemBarsVisible = if (menuVisible) WindowInsets.areNavigationBarsVisible else WindowInsets.areSystemBarsVisible
)

@Composable
internal fun rememberReaderEntryReady(
    immersive: Boolean,
    viewportSize: IntSize,
    systemBars: WindowInsets,
    systemBarsVisible: Boolean
): Boolean {
    var ready by remember { mutableStateOf(!immersive) }
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val top = systemBars.getTop(density)
    val bottom = systemBars.getBottom(density)
    val left = systemBars.getLeft(density, layoutDirection)
    val right = systemBars.getRight(density, layoutDirection)
    val imeBottom = WindowInsets.ime.getBottom(density)

    LaunchedEffect(immersive, viewportSize, systemBarsVisible, top, bottom, left, right, imeBottom) {
        if (ready) return@LaunchedEffect
        if (!immersive) {
            ready = true
        } else if (!systemBarsVisible && top == 0 && bottom == 0 && left == 0 && right == 0 &&
            imeBottom == 0 && viewportSize.width > 0 && viewportSize.height > 0
        ) {
            // 尺寸或动画中的 Insets 再变化时取消本次等待，从最终布局重新计时。
            delay(120)
            ready = true
        }
    }
    LaunchedEffect(ready) {
        if (!ready) {
            // 某些多窗口模式或 ROM 不允许隐藏系统栏，不能因此一直停留在背景页。
            delay(1000)
            ready = true
        }
    }
    return ready
}
