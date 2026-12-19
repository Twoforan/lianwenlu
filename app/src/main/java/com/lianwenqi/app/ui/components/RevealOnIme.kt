package com.lianwenqi.app.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.relocation.BringIntoViewResponder
import androidx.compose.foundation.relocation.bringIntoViewResponder
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity

/** Ask the nearest scroll containers to reveal the field after the IME resizes them.
 * Leave subsequent caret movement and manual scrolling to the text field and its parent.
 */
@OptIn(ExperimentalFoundationApi::class)
internal fun Modifier.revealOnIme(): Modifier = composed {
    val requester = remember { BringIntoViewRequester() }
    val caret = remember { CaretBounds() }
    var focused by remember { mutableStateOf(false) }
    if (focused) {
        val bottom = WindowInsets.ime.getBottom(LocalDensity.current)
        if (bottom > 0) {
            LaunchedEffect(bottom) {
                // Wait for the new viewport to be laid out, including on a focus switch.
                withFrameNanos { }
                requester.bringIntoView()
                // A field taller than its parent cannot be shown in full. Replay the
                // text field's own caret request in the resized viewport.
                caret.rect?.let { requester.bringIntoView(it) }
            }
        }
    }
    bringIntoViewRequester(requester).bringIntoViewResponder(caret).onFocusChanged {
        focused = it.isFocused
        if (!focused) caret.rect = null
    }
}

// Pass requests through unchanged. The adjacent requester uses the same coordinates.
@OptIn(ExperimentalFoundationApi::class)
private class CaretBounds : BringIntoViewResponder {
    var rect: Rect? = null

    override fun calculateRectForParent(localRect: Rect): Rect = localRect

    override suspend fun bringChildIntoView(localRect: () -> Rect?) {
        localRect()?.let { rect = it }
    }
}
