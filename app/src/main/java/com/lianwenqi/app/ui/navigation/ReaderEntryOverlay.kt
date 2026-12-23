package com.lianwenqi.app.ui.navigation

import com.lianwenqi.app.ui.theme.overlayColor
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** 保留来源页的像素，不随全屏窗口变大拉伸；新阅读页完成定位后才交接。 */
@Composable
internal fun ReaderEntryOverlay(
    image: ImageBitmap,
    offset: Offset,
    background: Color,
    ready: Boolean,
    onDismiss: () -> Unit,
    onBack: () -> Unit
) {
    val alpha = remember(image) { Animatable(1f) }
    var slowLoading by remember(image) { mutableStateOf(false) }
    LaunchedEffect(image, ready) {
        if (ready) {
            alpha.animateTo(0f, tween(160))
            onDismiss()
        }
    }
    // 慢加载保留来源画面并提供返回操作，不能超时后露出未准备好的空白页。
    LaunchedEffect(image) {
        delay(8_000)
        slowLoading = true
    }
    BackHandler(onBack = onBack)
    Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha.value }) {
        Box(
            Modifier.fillMaxSize().background(background).clearAndSetSemantics { }
                .pointerInput(image) {
                    awaitPointerEventScope {
                        while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                    }
                }
        ) {
            Canvas(Modifier.fillMaxSize()) { drawImage(image, topLeft = offset) }
        }
        if (slowLoading && !ready) {
            Surface(
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                shape = MaterialTheme.shapes.large,
                color = overlayColor(MaterialTheme.colorScheme.surface),
                tonalElevation = 6.dp
            ) {
                Column(
                    Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator()
                    Text("正在准备阅读页面…")
                    TextButton(onClick = onBack) { Text("返回原页面") }
                }
            }
        }
    }
}
