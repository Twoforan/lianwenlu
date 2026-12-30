package com.lianwenqi.app.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput

/** Full-window transparent hit target for custom dialogs whose content fills the Dialog window. */
@Composable
internal fun DialogOutsideDismissLayer(onDismissRequest: () -> Unit) {
    Box(
        Modifier.fillMaxSize().pointerInput(onDismissRequest) {
            detectTapGestures { onDismissRequest() }
        }
    )
}

/** Keeps taps in empty padding inside a dialog card from reaching the outside-dismiss layer. */
internal fun Modifier.dialogContentTouchShield(): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        waitForUpOrCancellation()
    }
}
