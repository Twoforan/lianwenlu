package com.lianwenqi.app.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import kotlinx.coroutines.channels.Channel

/** 逻辑就绪以后，等待已去掉定位遮罩的正文真正绘制；每个页面只通知一次。 */
@Composable
internal fun Modifier.readerFirstFrame(ready: Boolean, onReady: () -> Unit): Modifier {
    val frames = remember { Channel<Unit>(Channel.CONFLATED) }
    var delivered by remember { mutableStateOf(false) }
    val callback by rememberUpdatedState(onReady)
    LaunchedEffect(ready) {
        if (ready && !delivered) {
            frames.receive()
            // 下一帧再交接，保证当前帧的绘制命令已提交。
            withFrameNanos { }
            delivered = true
            callback()
        }
    }
    return drawWithContent {
        drawContent()
        if (ready && !delivered) frames.trySend(Unit)
    }
}
