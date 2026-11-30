package com.lianwenqi.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** Uses a window so dialogs are centered independently of page toolbars and navigation bars. */
@Composable
internal fun CenteredDialog(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxWithConstraintsScope.() -> Unit
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        CenteredDialogLayout(onDismissRequest = onDismissRequest, modifier = modifier, content = content)
    }
}

/** Shares only positioning; each dialog keeps its own card, size and content layout. */
@Composable
internal fun CenteredDialogLayout(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxWithConstraintsScope.() -> Unit
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val systemInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val horizontalInset = with(density) {
        maxOf(
            systemInsets.getLeft(this, layoutDirection),
            systemInsets.getRight(this, layoutDirection)
        ).toDp()
    }
    val verticalInset = with(density) {
        maxOf(systemInsets.getTop(this), systemInsets.getBottom(this)).toDp()
    } + 12.dp
    val keyboardInset = with(density) { WindowInsets.ime.getBottom(this).toDp() }
    // Symmetric system-bar margins keep the card at the screen center. With the keyboard
    // open, center it in the remaining space and let its own scrollable body shrink.
    val contentPadding = PaddingValues(
        start = horizontalInset,
        end = horizontalInset,
        top = verticalInset,
        bottom = maxOf(verticalInset, keyboardInset + 12.dp)
    )
    Box(Modifier.fillMaxSize()) {
        // Keep the dismiss target outside content padding so screen edges also dismiss.
        DialogOutsideDismissLayer(onDismissRequest)
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize()
                .padding(contentPadding)
                .consumeWindowInsets(contentPadding)
                .then(modifier),
            contentAlignment = Alignment.Center,
            content = content
        )
    }
}
