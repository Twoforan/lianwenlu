package com.lianwenqi.desktop

import com.lianwenqi.desktop.EditorUi.font
import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.pad
import com.lianwenqi.desktop.EditorUi.panel
import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftOutline
import java.awt.BorderLayout
import java.awt.Component
import java.awt.Cursor
import java.awt.Dimension
import java.awt.Graphics
import java.awt.GridLayout
import java.awt.event.MouseEvent
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.swing.ButtonGroup
import javax.swing.DefaultListModel
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JList
import javax.swing.JMenuItem
import javax.swing.JPanel
import javax.swing.JPopupMenu
import javax.swing.JRadioButtonMenuItem
import javax.swing.JTextField
import javax.swing.ListCellRenderer
import javax.swing.ListSelectionModel
import javax.swing.SwingUtilities
import javax.swing.SwingWorker

internal enum class CatalogAction { BOOK, ADD_VOLUME, ADD_CHAPTER, ADD_HERE, VOLUME_MENU, CHAPTER_MENU, SORT, RENAME_VOLUME }

/** The catalog's selection and the writing target are independent: opening a menu never selects another chapter. */
internal class EditorNavigator(
    private val selectChapter: (String) -> Unit,
    private val action: (CatalogAction, String?) -> Unit,
    editNote: (String?, String) -> Unit,
    changeNotes: (List<DraftOutline>, Map<String, OutlineTemplate>, List<String>) -> Unit
) : JPanel(BorderLayout()) {
    private enum class Kind { VOLUME, CHAPTER, ADD }
    private data class Row(val kind: Kind, val id: String?, val title: String, val count: Int = 0) {
        override fun toString() = title
    }
    private val rows = DefaultListModel<Row>()
    private val closed = mutableSetOf<String?>()
    private val counts = mutableMapOf<String, Int>()
    private val totals = mutableMapOf<String?, Long>()
    private var counting: SwingWorker<Map<String, Int>, Unit>? = null
    private var draft: BookDraft? = null
    private var meta = ShelfMeta()
    private var current: String? = null
    private var lastEdited: String? = null
    private var descending = false
    private var updating = false
    private var showingOutlines = false
    var collapse: () -> Unit = {}
    private val resume = quickAction("继续上次") { resumeWriting() }
    private val sortButton: JButton = shelfButton("", Mark.SORT, Tone.QUIET, "目录排序", 34, 19) {
        showSortMenu()
    }.apply { name = "editor.sort" }
    private val editButton = shelfButton("", Mark.PEN, Tone.QUIET, "编辑书籍信息", 34, 18) {
        action(CatalogAction.BOOK, null)
    }.apply { name = "editor.editBook" }
    private val toggleAll = shelfButton("", Mark.DOWN, Tone.QUIET, "展开全部分卷", 32) { toggleVolumes() }
    private val countLabel = label("", 12)
    private val filter = JTextField().apply {
        name = "editor.filter"
        preferredSize = Dimension(100, 34)
        background = palette.page
        font = font(14)
        putClientProperty("JTextField.leadingIcon", Mark.SEARCH.icon(16, palette.muted))
        putClientProperty("JTextField.showClearButton", true)
        putClientProperty("FlatLaf.style", "arc: 18; margin: 3,8,3,8")
        accessibleContext.accessibleName = "筛选章节或大纲"
        toolTipText = "筛选章节或大纲  Ctrl+L"
        onEditorInput { if (!updating) rebuild() }
        addActionListener { activateFirst() }
    }
    var onOutlineVersions: () -> Unit = {}
    private val outlines = OutlineCards(editNote, changeNotes).apply { onVersions = { onOutlineVersions() } }
    private val directoryTab = tab("章节目录", false)
    private val outlineTab = tab("作品大纲", true)
    private val list = object : JList<Row>(rows) {
        private var consumedPress = false
        override fun processMouseEvent(e: MouseEvent) {
            val index = locationToIndex(e.point)
            val bounds = if (index >= 0) getCellBounds(index, index) else null
            if (e.id == MouseEvent.MOUSE_PRESSED) {
                consumedPress = true
                if (bounds == null || !bounds.contains(e.point)) return
                val row = rows[index]
                val menu = SwingUtilities.isRightMouseButton(e) || e.x >= width - 34 && row.kind != Kind.ADD && row.id != null
                if (menu || row.kind != Kind.CHAPTER) {
                    requestFocusInWindow()
                    if (!menu && SwingUtilities.isLeftMouseButton(e)) selectedIndex = index
                    return
                }
                consumedPress = false
            }
            if (consumedPress) {
                if (e.id == MouseEvent.MOUSE_RELEASED && bounds != null && bounds.contains(e.point)) {
                    val row = rows[index]
                    if (SwingUtilities.isRightMouseButton(e) || e.x >= width - 34 && row.kind != Kind.ADD && row.id != null) {
                        menuFor(row)
                    } else if (SwingUtilities.isLeftMouseButton(e)) {
                        if (e.clickCount == 2 && row.kind == Kind.VOLUME && row.id != null) action(CatalogAction.RENAME_VOLUME, row.id)
                        else if (e.clickCount == 1) activate(row)
                    }
                }
                if (e.id == MouseEvent.MOUSE_RELEASED || e.id == MouseEvent.MOUSE_CLICKED) return
            }
            super.processMouseEvent(e)
        }
        override fun getToolTipText(e: MouseEvent): String? {
            val i = locationToIndex(e.point)
            if (i < 0 || !getCellBounds(i, i).contains(e.point)) return null
            val row = rows[i]
            if (row.kind == Kind.ADD) return "在此卷中新建章节"
            if (e.x >= width - 34 && row.id != null) return if (row.kind == Kind.CHAPTER) "章节操作" else "分卷操作"
            return "${row.title.take(100)}  ·  ${if (row.kind == Kind.VOLUME) "点击折叠或展开" else "右键打开菜单"}"
        }
    }.apply {
        name = "editor.navigation"
        putClientProperty("html.disable", true)
        background = palette.card
        fixedCellHeight = 53
        fixedCellWidth = 180
        selectionMode = ListSelectionModel.SINGLE_SELECTION
        cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        toolTipText = "目录"
        cellRenderer = CatalogRenderer()
        addListSelectionListener { e ->
            if (updating || e.valueIsAdjusting) return@addListSelectionListener
            val row = selectedValue ?: return@addListSelectionListener
            if (row.kind == Kind.CHAPTER) open(requireNotNull(row.id))
        }
        editorShortcut("ENTER") { selectedValue?.let(::activate) }
        editorShortcut("shift F10") { selectedValue?.let(::menuFor) }
        editorShortcut("CONTEXT_MENU") { selectedValue?.let(::menuFor) }
    }
    private val listPane = EditorUi.scroll(list).apply { verticalScrollBar.unitIncrement = 53 }
    private val catalog = panel().apply {
        border = pad(0, 16, 0, 10)
        add(panel().apply {
            add(countLabel)
            add(toggleAll, BorderLayout.EAST)
        }, BorderLayout.NORTH)
        add(listPane)
    }
    private val content = panel()

    init {
        name = "editor.sidebar"
        background = palette.card
        add(panel(7).apply {
            border = pad(8, 15, 4, 15)
            add(panel().apply {
                add(shelfButton("", Mark.COLLAPSE, Tone.QUIET, "收起侧栏  Ctrl+B", 32, 19) { collapse() }
                    .apply { name = "editor.collapse" }, BorderLayout.WEST)
                add(label("书籍详情", 16, palette.ink, true).apply { border = pad(0, 7, 0, 0) })
                add(flow(2).apply { add(sortButton); add(editButton) }, BorderLayout.EAST)
            }, BorderLayout.NORTH)
            add(JPanel(GridLayout(1, 3, 4, 0)).apply {
                name = "editor.quickActions"
                isOpaque = false
                add(quickAction("新建", "新建章节  Ctrl+Shift+N") { action(CatalogAction.ADD_CHAPTER, null) })
                add(quickAction("新建分卷") { action(CatalogAction.ADD_VOLUME, null) })
                add(resume)
            })
            add(panel(8).apply {
                add(JPanel(GridLayout(1, 2)).apply { add(directoryTab); add(outlineTab) }, BorderLayout.NORTH)
                add(filter)
            }, BorderLayout.SOUTH)
        }, BorderLayout.NORTH)
        add(content)
        switchTo(false)
    }

    private fun quickAction(text: String, tip: String = text, run: () -> Unit) =
        shelfButton(text, tone = Tone.QUIET, tip = tip, height = 34, action = run).apply {
            foreground = palette.accent
            font = font(14)
            border = pad(0, 3, 0, 3)
        }

    private fun showSortMenu() {
        val menu = sortMenu()
        menu.show(sortButton, sortButton.width - menu.preferredSize.width, sortButton.height + 3)
    }

    internal fun sortMenu() = JPopupMenu().apply {
        val group = ButtonGroup()
        for ((caption, reverse) in listOf("正序" to false, "倒序" to true)) {
            val item = JRadioButtonMenuItem(caption, descending == reverse).apply {
                border = pad(8, 14, 8, 14)
                addActionListener {
                    descending = reverse
                    if (showingOutlines) switchTo(false)
                    rebuild(current)
                }
            }
            group.add(item)
            add(item)
        }
        if ((draft?.volumes?.size ?: 0) > 1) {
            addSeparator()
            add(JMenuItem("分卷排序").apply {
                border = pad(8, 14, 8, 14)
                addActionListener { this@EditorNavigator.action(CatalogAction.SORT, null) }
            })
        }
    }

    private fun tab(text: String, outline: Boolean) = object : JButton(text) {
        init {
            isContentAreaFilled = false; isBorderPainted = false; isFocusPainted = false
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            preferredSize = Dimension(106, 40)
            addActionListener { switchTo(outline) }
        }
        override fun paintComponent(g: Graphics) {
            super.paintComponent(g)
            g.drawSmooth {
                color = palette.edge; drawLine(0, height - 1, width, height - 1)
                if (isSelected || model.isRollover) {
                    color = if (isSelected) palette.accent else palette.muted
                    fillRoundRect((width - 39) / 2, height - 3, 39, 3, 3, 3)
                }
            }
        }
    }

    fun switchTo(outline: Boolean) {
        showingOutlines = outline
        for (tab in listOf(directoryTab, outlineTab)) {
            tab.isSelected = (tab === outlineTab) == outline
            tab.foreground = if (tab.isSelected) palette.ink else palette.muted
            tab.font = font(15, tab.isSelected)
        }
        filter.putClientProperty("JTextField.placeholderText", if (outline) "搜索大纲、标签或内容" else "搜索卷名或章节")
        content.removeAll()
        content.add(if (outline) outlines else catalog)
        rebuild()
        content.revalidate(); content.repaint()
    }

    fun focusFilter() { filter.requestFocusInWindow(); filter.selectAll() }

    fun targetVolume(): String? {
        val row = list.selectedValue
        if (!showingOutlines && row != null && row.kind != Kind.CHAPTER) return row.id
        val chapter = draft?.chapters?.find { it.id == current }
        return if (chapter == null) draft?.volumes?.lastOrNull()?.id else chapter.volumeId
    }

    fun showBook(book: BookDraft, local: ShelfMeta, chapterId: String?, reveal: String? = null) {
        val previous = draft
        val switched = previous?.id != book.id
        draft = book
        meta = local
        editedTimes.clear()
        current = chapterId
        lastEdited = local.lastChapterId?.takeIf { id -> book.chapters.any { it.id == id } } ?: chapterId
        resume.isEnabled = lastEdited != null
        if (switched) {
            closed.clear(); closed.addAll(book.volumes.map { it.id }); descending = false
            closed.remove(book.chapters.firstOrNull { it.id == chapterId }?.volumeId ?: if (chapterId == null) book.volumes.firstOrNull()?.id else null)
        }
        if (switched || reveal != null) {
            updating = true
            try { filter.text = "" } finally { updating = false }
            if (reveal != null) {
                book.chapters.find { it.id == reveal }?.let { closed.remove(it.volumeId) }
                closed.remove(reveal)
            }
        }
        val nextTab = when {
            reveal != null -> book.outlines.any { it.id == reveal }
            switched -> false
            else -> showingOutlines
        }
        if (nextTab != showingOutlines) switchTo(nextTab)
        if (switched || previous?.chapters != book.chapters) countBook(book)
        rebuild(reveal ?: if (switched) current else null)
        repaint()
    }

    private fun countBook(book: BookDraft) {
        counting?.cancel(true)
        counts.clear(); totals.clear()
        counting = object : SwingWorker<Map<String, Int>, Unit>() {
            override fun doInBackground() = buildMap {
                for (chapter in book.chapters) {
                    if (isCancelled) break
                    put(chapter.id, editorWordCount(chapter.content))
                }
            }
            override fun done() {
                if (isCancelled || counting !== this) return
                get().forEach { (id, words) -> counts.putIfAbsent(id, words) }
                totals.clear()
                for (chapter in book.chapters) totals[chapter.volumeId] = (totals[chapter.volumeId] ?: 0L) + counts.getValue(chapter.id)
                list.repaint()
            }
        }.also { it.execute() }
    }

    fun volumeStats(id: String, chapters: Int): String = "$chapters 章 · ${if (chapters == 0) "0" else totals[id] ?: "统计中"} 字"

    fun updateChapter(book: BookDraft, titleChanged: Boolean, words: Int) {
        draft = book
        val chapter = book.chapters.firstOrNull { it.id == current } ?: return
        lastEdited = chapter.id
        editedTimes[chapter.id] = System.currentTimeMillis()
        val old = counts.put(chapter.id, words) ?: 0
        totals[chapter.volumeId] = (totals[chapter.volumeId] ?: 0L) - old + words
        if (titleChanged && !showingOutlines) {
            if (filter.text.isNotBlank()) rebuild() else {
                val index = (0 until rows.size()).firstOrNull { rows[it].kind == Kind.CHAPTER && rows[it].id == current }
                if (index != null) rows.set(index, Row(Kind.CHAPTER, current, chapter.title.ifBlank { "未命名章节" }))
            }
        }
        list.repaint()
    }

    private fun open(id: String) {
        current = id
        selectChapter(id)
        list.repaint()
    }
    fun revealChapter(id: String) {
        if (current == id) return
        current = id
        closed.remove(draft?.chapters?.firstOrNull { it.id == id }?.volumeId)
        if (showingOutlines) switchTo(false)
        filter.text = ""
        rebuild(id)
    }
    private fun activateFirst() {
        if (showingOutlines) return outlines.activateFirst()
        val index = (0 until rows.size()).firstOrNull { rows[it].kind == Kind.CHAPTER } ?: return
        list.selectedIndex = index
        list.ensureIndexIsVisible(index)
    }
    private fun activate(row: Row) {
        when (row.kind) {
            Kind.CHAPTER -> open(requireNotNull(row.id))
            Kind.ADD -> action(CatalogAction.ADD_HERE, row.id)
            Kind.VOLUME -> {
                if (!closed.add(row.id)) closed.remove(row.id)
                rebuild(row.id)
            }
        }
    }
    private fun menuFor(row: Row) {
        if (row.id == null || row.kind == Kind.ADD) return
        action(if (row.kind == Kind.CHAPTER) CatalogAction.CHAPTER_MENU else CatalogAction.VOLUME_MENU, row.id)
    }
    private fun resumeWriting() {
        val id = lastEdited ?: return
        val chapter = draft?.chapters?.find { it.id == id } ?: return
        closed.remove(chapter.volumeId)
        filter.text = ""
        open(id)
        switchTo(false); rebuild(id)
    }
    private fun toggleVolumes() {
        val book = draft ?: return
        if (closed.isNotEmpty()) closed.clear() else {
            closed.addAll(book.volumes.map { it.id })
            if (book.chapters.any { it.volumeId == null }) closed.add(null)
        }
        rebuild()
    }

    private fun rebuild(reveal: String? = null) {
        val book = draft ?: return
        val term = filter.text.trim()
        if (showingOutlines) {
            outlines.showBook(book, meta.outlineTemplates, term, reveal, meta.outlineCategoryOrder)
            return
        }
        val byVolume = book.chapters.groupBy { it.volumeId }
        closed.retainAll(book.volumes.mapTo(mutableSetOf<String?>()) { it.id }.apply { if (null in byVolume) add(null) })
        val all = mutableListOf<Row>()
        var matches = 0
        fun volume(id: String?, name: String) {
            val chapters = byVolume[id].orEmpty()
            val visible = if (name.contains(term, true)) chapters else chapters.filter { it.title.contains(term, true) }
            if (visible.isEmpty() && !name.contains(term, true)) return
            matches += visible.size
            all.add(Row(Kind.VOLUME, id, name, chapters.size))
            if (id in closed && term.isEmpty()) return
            for (chapter in if (descending) visible.asReversed() else visible) {
                all.add(Row(Kind.CHAPTER, chapter.id, chapter.title.ifBlank { "未命名章节" }))
            }
            if (term.isEmpty()) all.add(Row(Kind.ADD, id, "新建章节"))
        }
        for (volume in if (descending) book.volumes.asReversed() else book.volumes) volume(volume.id, volume.title)
        if (null in byVolume) volume(null, "未分卷")
        updating = true
        try {
            rows.clear(); rows.addAll(all)
            val focus = reveal ?: current
            val index = all.indexOfFirst { focus != null && it.kind != Kind.ADD && it.id == focus }
            list.selectedIndex = index
            if (index >= 0 && reveal != null) list.ensureIndexIsVisible(index)
        } finally { updating = false }
        toggleAll.isVisible = term.isEmpty() && all.isNotEmpty()
        toggleAll.icon = (if (closed.isEmpty()) Mark.UP else Mark.DOWN).icon(16)
        toggleAll.toolTipText = if (closed.isEmpty()) "收起全部分卷" else "展开全部分卷"
        toggleAll.accessibleContext.accessibleName = toggleAll.toolTipText
        countLabel.text = when {
            all.isEmpty() -> if (term.isEmpty()) "暂无章节，点击上方「新建」开始写作" else "没有匹配项"
            term.isNotEmpty() -> "找到 $matches 章"
            descending -> "目录倒序"
            else -> "目录正序"
        }
    }

    private inner class CatalogRenderer : JComponent(), ListCellRenderer<Row> {
        private lateinit var row: Row
        private var focus = false
        override fun getListCellRendererComponent(list: JList<out Row>, value: Row, index: Int, selected: Boolean, focused: Boolean): Component {
            row = value; focus = focused
            return this
        }
        override fun paintComponent(g: Graphics) = g.drawSmooth {
            val active = row.kind == Kind.CHAPTER && row.id == current
            color = when { active -> palette.soft; focus -> palette.hover; else -> palette.card }
            fillRoundRect(0, 0, width, height - 1, 16, 16)
            if (row.kind != Kind.VOLUME && !active) {
                color = palette.edge; drawLine(0, height - 1, width, height - 1)
            }
            fun icon(mark: Mark, x: Int, size: Int) = mark.icon(size, color).paintIcon(this@CatalogRenderer, this, x, (height - size) / 2)
            if (row.kind == Kind.ADD) {
                font = font(14); color = palette.muted
                val x = (width - fontMetrics.stringWidth(row.title) - 22) / 2
                icon(Mark.ADD, x, 15); drawString(row.title, x + 22, 31)
                return@drawSmooth
            }
            val header = row.kind == Kind.VOLUME
            val accent = if (active) palette.link else palette.muted
            color = accent
            val edge = width - 13 - if (row.id != null) 27 else 0
            if (row.id != null) icon(if (header) Mark.PEN else Mark.MORE, width - 24, 15)
            val metric = if (header) "${row.count}章 · ${if (row.count == 0) "0" else totals[row.id] ?: "…"}字" else "${counts[row.id] ?: "…"}字"
            font = font(if (header) 11 else 12)
            val right = edge - fontMetrics.stringWidth(metric)
            drawString(metric, right, 31)
            if (header) {
                color = palette.ink
                icon(if (row.id in closed && filter.text.isBlank()) Mark.CHEVRON else Mark.DOWN, 5, 17)
            } else {
                if (active) { color = palette.accent; fillRoundRect(6, 14, 3, 24, 3, 3) }
                font = font(12); color = accent
                val stamp = editedTimes[row.id] ?: meta.chapterUpdatedAt[row.id]
                val detail = when {
                    stamp != null -> timestamp.format(Instant.ofEpochMilli(stamp))
                    active -> "当前章节"
                    else -> "章节正文"
                }
                drawString(ellipsize(detail, width - 60), 31, 41)
            }
            font = font(if (header) 15 else 14, header || active)
            color = if (active) palette.link else palette.ink
            drawString(ellipsize(row.title, right - 40), 31, if (header) 32 else 22)
        }
    }
    private val editedTimes = mutableMapOf<String, Long>()
    private val timestamp = DateTimeFormatter.ofPattern("MM-dd HH:mm").withZone(ZoneId.systemDefault())
}
