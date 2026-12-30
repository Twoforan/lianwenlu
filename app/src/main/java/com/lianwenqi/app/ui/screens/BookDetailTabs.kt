package com.lianwenqi.app.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** 两个页面常驻，切换时保留目录展开状态、大纲分类和各自的滚动位置。 */
@Composable
internal fun BookDetailTabs(
    modifier: Modifier = Modifier,
    pagerState: PagerState = rememberPagerState(pageCount = { 2 }),
    catalogContent: @Composable () -> Unit,
    outlineContent: @Composable () -> Unit
) {
    val scope = rememberCoroutineScope()
    var tabAnimation by remember { mutableStateOf<Job?>(null) }
    val colors = bookDetailColors()

    Column(modifier) {
        TabRow(
            selectedTabIndex = pagerState.targetPage,
            modifier = Modifier.padding(horizontal = 20.dp),
            containerColor = colors.page,
            contentColor = colors.text,
            divider = { HorizontalDivider(thickness = 1.dp, color = colors.divider) },
            indicator = { positions ->
                // 在布局阶段读取偏移，指示条与页面共用同一进度，不逐帧重组列表。
                TabRowDefaults.SecondaryIndicator(
                    Modifier
                        .fillMaxWidth()
                        .wrapContentSize(Alignment.BottomStart)
                        .offset {
                            val progress = pagerState.currentPage + pagerState.currentPageOffsetFraction
                            val tabWidth = positions.first().width
                            IntOffset((tabWidth * progress + (tabWidth - 39.dp) / 2).roundToPx(), 0)
                        }
                        .width(39.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    height = 3.dp,
                    color = colors.accent
                )
            }
        ) {
            listOf("目录", "大纲").forEachIndexed { index, title ->
                Tab(
                    selected = pagerState.targetPage == index,
                    onClick = {
                        // 即使尚未产生第一帧位移，也先停止旧任务，确保最后一次点击生效。
                        tabAnimation?.cancel()
                        tabAnimation = scope.launch {
                            pagerState.animateScrollToPage(
                                page = index,
                                animationSpec = tween(280, easing = FastOutSlowInEasing)
                            )
                        }
                    },
                    modifier = Modifier.height(56.dp),
                    selectedContentColor = colors.text,
                    unselectedContentColor = colors.secondary,
                    text = { Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium) }
                )
            }
        }
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxWidth().weight(1f),
            beyondViewportPageCount = 1,
            verticalAlignment = Alignment.Top
        ) { page ->
            // 预先保留相邻页，避免点页签时才解析和测量另一页。
            Column(Modifier.fillMaxSize()) {
                when (page) {
                    0 -> catalogContent()
                    1 -> outlineContent()
                }
            }
        }
    }
}
