package com.lianwenqi.desktop

import java.awt.BorderLayout
import java.awt.Rectangle
import javax.swing.JPanel
import javax.swing.JViewport
import javax.swing.Scrollable

/** Let wrapped text determine height after adopting the viewport width. */
internal class EditorColumn : JPanel(BorderLayout()), Scrollable {
    init { isOpaque = false }
    override fun getPreferredScrollableViewportSize() = preferredSize
    override fun getScrollableTracksViewportWidth() = true
    override fun getScrollableTracksViewportHeight() = (parent as? JViewport)?.height?.let { it >= preferredSize.height } ?: false
    override fun getScrollableUnitIncrement(visibleRect: Rectangle, orientation: Int, direction: Int) = 24
    override fun getScrollableBlockIncrement(visibleRect: Rectangle, orientation: Int, direction: Int) = (visibleRect.height - 24).coerceAtLeast(24)
}
