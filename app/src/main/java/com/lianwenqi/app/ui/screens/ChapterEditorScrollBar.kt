package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import com.lianwenqi.app.ui.theme.appColors

/** 稿件中的 10dp 箭头、8 × 85dp 圆角滑块；高度由编辑区约束提供。 */
@Composable
internal fun ChapterEditorScrollBar(
    progress: Float,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    modifier: Modifier = Modifier
) {
    val currentProgress by rememberUpdatedState(progress.coerceIn(0f, 1f))
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDrag by rememberUpdatedState(onDrag)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    val density = LocalDensity.current
    val color = appColors.divider

    Box(
        modifier
            .width(28.dp)
            .fillMaxHeight()
            .semantics {
                contentDescription = "章节滚动条"
                progressBarRangeInfo = ProgressBarRangeInfo(currentProgress, 0f..1f)
                setProgress { fraction ->
                    currentOnDragStart()
                    currentOnDrag(fraction.coerceIn(0f, 1f))
                    currentOnDragEnd()
                    true
                }
            }
            .pointerInput(density) {
                val topInset = 7.dp.toPx()
                val bottomInset = 5.dp.toPx()
                val preferredThumbHeight = 85.dp.toPx()
                var grabOffset = 0f

                fun thumbHeight(): Float = preferredThumbHeight.coerceAtMost(
                    (size.height - topInset - bottomInset).coerceAtLeast(0f)
                )
                fun thumbTravel(): Float =
                    (size.height - topInset - bottomInset - thumbHeight()).coerceAtLeast(0f)
                fun scrollTo(y: Float) {
                    val travel = thumbTravel()
                    currentOnDrag(if (travel > 0f) ((y - topInset - grabOffset) / travel).coerceIn(0f, 1f) else 0f)
                }

                detectVerticalDragGestures(
                    onDragStart = { position ->
                        val height = thumbHeight()
                        val thumbTop = topInset + thumbTravel() * currentProgress
                        // 从滑块任意位置抓取都保持原位置，不让滑块中心突然跳到手指下。
                        grabOffset = if (position.y in thumbTop..(thumbTop + height)) {
                            position.y - thumbTop
                        } else {
                            height / 2f
                        }
                        currentOnDragStart()
                        scrollTo(position.y)
                    },
                    onDragEnd = { currentOnDragEnd() },
                    onDragCancel = { currentOnDragEnd() },
                    onVerticalDrag = { change, _ ->
                        change.consume()
                        scrollTo(change.position.y)
                    }
                )
            },
        contentAlignment = Alignment.CenterEnd
    ) {
        Canvas(Modifier.width(10.dp).fillMaxHeight()) {
            val scale = size.width / 10f
            val topInset = 7f * scale
            val bottomInset = 5f * scale
            val thumbHeight = (85f * scale).coerceAtMost(
                (size.height - topInset - bottomInset).coerceAtLeast(0f)
            )
            val travel = (size.height - topInset - bottomInset - thumbHeight).coerceAtLeast(0f)

            // 直接使用设计稿 SVG 的三角形轮廓，保留透明轨道。
            drawPath(
                Path().apply {
                    moveTo(5f * scale, 0f)
                    lineTo(9.33013f * scale, 5.25f * scale)
                    lineTo(0.669873f * scale, 5.25f * scale)
                    close()
                },
                color
            )
            drawRoundRect(
                color = color,
                topLeft = Offset(scale, topInset + travel * currentProgress),
                size = Size(8f * scale, thumbHeight),
                cornerRadius = CornerRadius(4f * scale)
            )
            drawPath(
                Path().apply {
                    moveTo(0.669873f * scale, size.height - 3.75f * scale)
                    lineTo(9.33013f * scale, size.height - 3.75f * scale)
                    lineTo(5f * scale, size.height)
                    close()
                },
                color
            )
        }
    }
}
