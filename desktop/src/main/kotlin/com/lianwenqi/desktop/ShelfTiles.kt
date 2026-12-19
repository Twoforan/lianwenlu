package com.lianwenqi.desktop

import com.lianwenqi.desktop.EditorUi.font
import com.lianwenqi.sync.BookDraft
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Cursor
import java.awt.Dimension
import java.awt.Graphics
import java.awt.Rectangle
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.text.SimpleDateFormat
import java.util.Date
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.Scrollable
import javax.swing.SwingUtilities

/** Fixed-height rows scroll vertically. A narrow window always has room for a complete card. */
internal class ShelfTiles : JPanel(null), Scrollable {
    var listMode = true
    private val gap get() = if (listMode) 12 else 20
    // ScrollPaneLayout asks for the height before it resizes the viewport. Measure against
    // the pane itself and reserve the same gutter with or without a visible scrollbar.
    private val availableWidth: Int get() {
        val pane = parent?.parent as? javax.swing.JScrollPane ?: return width
        return (pane.width - pane.insets.left - pane.insets.right - pane.verticalScrollBar.preferredSize.width).coerceAtLeast(1)
    }
    private val columns get() = ((availableWidth + gap) / (if (listMode) 416 else 162)).coerceAtLeast(1)
    private val cellWidth get() = ((availableWidth + gap) / columns - gap).coerceAtLeast(1)
    private val cellHeight get() = if (listMode) 136 else cellWidth * 135 / 110 + 46
    init { isOpaque = false }
    override fun doLayout() {
        val cols = columns
        val w = cellWidth
        val h = cellHeight
        for (i in 0 until componentCount) getComponent(i).setBounds(i % cols * (w + gap), i / cols * (h + gap), w, h)
    }
    override fun getPreferredSize(): Dimension {
        val rows = (componentCount + columns - 1) / columns
        return Dimension(availableWidth, rows * cellHeight + (rows - 1).coerceAtLeast(0) * gap)
    }
    override fun getPreferredScrollableViewportSize() = preferredSize
    override fun getScrollableTracksViewportWidth() = true
    override fun getScrollableTracksViewportHeight() = false
    override fun getScrollableBlockIncrement(visibleRect: Rectangle, orientation: Int, direction: Int) = visibleRect.height
    override fun getScrollableUnitIncrement(visibleRect: Rectangle, orientation: Int, direction: Int) = 35
}

internal class BookTile(
    val book: BookDraft, data: ShelfData, private val images: ShelfImages, private val batch: Boolean,
    private val open: () -> Unit, pin: () -> Unit, private val more: (JComponent, Int, Int) -> Unit
) : JButton() {
    private val meta = data.meta(book.id)
    private val picture = data.imagePath(meta.coverPath)
    private val list = data.state.listMode
    private val modified = "修改  ${time.format(Date(data.modified(book)))}"
    private val created = "创建  ${time.format(Date(data.created(book)))}"
    private val last = data.lastChapter(book)?.let { "上次编辑  $it" }
    private val group = data.state.groups.firstOrNull { it.id == meta.groupId }?.name
    private val menu: JButton = shelfButton("", Mark.MORE, Tone.QUIET, "更多操作", 28) { showMore() }
    private val pinButton = shelfButton(if (list) "置顶" else "", Mark.PIN, if (meta.pinned) Tone.ACTIVE else Tone.QUIET,
        if (meta.pinned) "取消置顶" else "置顶本书", 28, 14, pin)
    var words: Long? = null
        set(value) { field = value; repaint() }

    init {
        name = "shelf.book.${book.id}"
        layout = null
        isBorderPainted = false
        isContentAreaFilled = false
        isFocusPainted = false
        isRolloverEnabled = true
        isOpaque = false
        cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        getAccessibleContext().accessibleName = if (batch) "选择《${book.title}》" else "打开《${book.title}》"
        if (!batch) {
            add(menu)
            add(pinButton)
            pinButton.font = font(12, meta.pinned)
            pinButton.iconTextGap = 4
            pinButton.border = EditorUi.pad(0, 4, 0, 4)
            addMouseListener(object : MouseAdapter() {
                override fun mouseReleased(e: MouseEvent) {
                    if (SwingUtilities.isRightMouseButton(e)) more(this@BookTile, e.x, e.y)
                }
            })
            editorShortcut("shift F10", ::showMore)
        }
        addActionListener { open() }
        editorShortcut("ENTER", open)
        addFocusListener(object : java.awt.event.FocusAdapter() {
            override fun focusGained(e: java.awt.event.FocusEvent?) = scrollRectToVisible(Rectangle(size))
        })
    }

    private fun showMore() = more(menu, 0, menu.height)

    override fun doLayout() {
        if (list) {
            menu.setBounds(width - 39, 10, 28, 28)
            pinButton.setBounds(width - 76, height - 39, 66, 28)
        } else {
            menu.setBounds(width - 30, height - 33, 28, 28)
            pinButton.setBounds(width - 58, height - 33, 28, 28)
        }
    }

    override fun paintComponent(g: Graphics) = g.drawSmooth {
        val active = isSelected
        val highlight = model.isRollover || model.isPressed
        val w = width
        val h = height
        if (list || active || highlight) {
            val arc = if (list) 30 else 20
            if (list) {
                color = Color.BLACK.alpha(0.03f)
                fillRoundRect(0, 3, w, h - 3, arc, arc)
            }
            color = if (list) palette.card else palette.soft
            fillRoundRect(1, 1, w - 2, h - 4, arc, arc)
            color = when { active -> palette.accent; highlight -> palette.link; else -> palette.edge }
            stroke = BasicStroke(if (active) 2f else 1f)
            drawRoundRect(1, 1, w - 2, h - 4, arc, arc)
        }
        val image = images.get(picture, this@BookTile)
        if (list) {
            paintCover(13, 13, 78, 107, book.title, meta, image)
            fun line(text: String, y: Int, bound: Int = w - 122) = drawString(ellipsize(text, bound), 108, y)
            font = font(17, true)
            color = palette.ink
            line(book.title, 33, w - 154)
            font = font(12)
            color = palette.muted
            val info = if (book.chapters.isEmpty()) "暂未创建正文" else "${words ?: "…"} 字  ·  ${book.chapters.size} 章"
            line(if (group == null) info else "$info   ·   $group", 57)
            if (last != null) line(last, 76)
            line(modified, 96, w - 188)
            line(created, 114, w - 188)
        } else {
            paintCover(5, 4, w - 10, h - 46, book.title, meta, image)
            color = palette.ink
            font = font(14, true)
            drawString(ellipsize(book.title, w - (if (batch) 12 else 64)), 6, h - 14)
        }
        if (batch) {
            val pos = if (list) 16 else 10
            color = if (isSelected) palette.accent else palette.card
            fillOval(pos, pos, 22, 22)
            color = if (isSelected) palette.accent else palette.muted
            drawOval(pos, pos, 22, 22)
            if (isSelected) Mark.CHECK.icon(16, palette.onAccent).paintIcon(this@BookTile, this, pos + 3, pos + 3)
        }
    }

    companion object { private val time = SimpleDateFormat("yyyy-MM-dd HH:mm") }
}

/** Empty-state artwork is deliberately separate from the library and has no book actions. */
internal class EmptyShelfArt : JComponent() {
    init { preferredSize = Dimension(260, 142) }
    override fun paintComponent(g: Graphics) = g.drawSmooth {
        translate(width / 2, 70)
        color = palette.soft
        fillOval(-108, -55, 216, 118)
        color = palette.accent
        for ((x, y) in listOf(-111 to -18, 94 to -45, 116 to 14)) {
            drawLine(x - 4, y, x + 4, y)
            drawLine(x, y - 4, x, y + 4)
        }
        listOf(-1, 1, 0).forEachIndexed { i, side ->
            drawSmooth {
                translate(43 * side, if (side == 0) -4 else 8)
                rotate(side * 0.23)
                val colors = listOf(0x668BA9, 0xC48C68, 0x6755BC)
                val glyph = listOf("✦", "❀", "☾")[i]
                paintCover(-36, -51, 72, 102, "", ShelfMeta(coverColor = colors[i], coverGlyph = glyph), null)
            }
        }
    }
}
