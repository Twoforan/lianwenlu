package com.lianwenqi.app.ui

import androidx.compose.runtime.compositionLocalOf
import com.lianwenqi.app.data.LayoutMode

/** Window policy, not a device check: split screen can turn a tablet into a phone-sized window. */
internal data class WindowLayout(val mode: LayoutMode, val width: Int) {
    private fun fits(automatic: Int, minimum: Int) = when (mode) {
        LayoutMode.AUTO -> width >= automatic
        LayoutMode.PHONE -> false
        LayoutMode.TABLET -> width >= minimum
    }

    val rail = fits(600, 480)
    val twoPanes = fits(840, 760)
    val threePanes = fits(1200, 1080)

    // A manual preference may lower a breakpoint, but must never squeeze out the editor.
    fun editorWidths(catalog: Boolean, assistant: Boolean, left: Int, right: Int): EditorWidths {
        if (!twoPanes) return EditorWidths(0, 0)
        val showCatalog = catalog && (!assistant || threePanes)
        val available = width - 400
        val catalogWidth = if (showCatalog) left.coerceIn(200, minOf(360, available - if (assistant) 360 else 0)) else 0
        val assistantWidth = if (assistant) right.coerceIn(360, minOf(540, available - catalogWidth)) else 0
        return EditorWidths(catalogWidth, assistantWidth)
    }
}

internal data class EditorWidths(val catalog: Int, val assistant: Int)

internal val LocalWindowLayout = compositionLocalOf { WindowLayout(LayoutMode.AUTO, 0) }
