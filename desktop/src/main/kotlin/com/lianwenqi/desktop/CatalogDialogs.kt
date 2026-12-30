package com.lianwenqi.desktop

import com.lianwenqi.desktop.EditorUi.font
import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.pad
import com.lianwenqi.desktop.EditorUi.panel
import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftChapter
import com.lianwenqi.sync.DraftVolume
import java.awt.BorderLayout
import java.awt.Component
import java.awt.Cursor
import java.awt.Dimension
import java.awt.Graphics
import java.awt.GridLayout
import java.awt.event.MouseEvent
import java.nio.file.Path
import javax.swing.BorderFactory
import javax.swing.DefaultListModel
import javax.swing.JButton
import javax.swing.JComboBox
import javax.swing.JComponent
import javax.swing.JList
import javax.swing.JPanel
import javax.swing.JTextField
import javax.swing.ListCellRenderer
import javax.swing.ListSelectionModel
import javax.swing.SwingUtilities

private fun titleField(value: String) = JTextField(value).apply {
    name = "catalog.title"
    preferredSize = Dimension(360, 40)
    font = font(15)
    accessibleContext.accessibleName = "标题"
    selectAll()
}

internal fun catalogName(parent: Component, title: String, initial: String, save: (String) -> Unit) {
    val field = titleField(initial)
    val form = panel(10).apply {
        add(label(if (title.contains("章节")) "章节标题" else "分卷标题", 13, palette.ink, true).apply {
            icon = Mark.PEN.icon(16, palette.link)
        }, BorderLayout.NORTH)
        add(field)
    }
    shelfDialog(parent, title, form, if (title.startsWith("新建")) "创建" else "保存", field) {
        val name = field.text.trim()
        require(name.isNotEmpty()) { "请填写标题。" }
        save(name)
    }
}

private fun volumePicker(titles: List<String>) = JComboBox(titles.toTypedArray()).apply {
    name = "catalog.volumes"
    maximumRowCount = 9
    preferredSize = Dimension(360, 38)
    renderer = ListCellRenderer { _, value, _, selected, _ ->
        label(value.orEmpty(), 14, if (selected) palette.link else palette.ink).apply {
            border = pad(6, 8, 6, 8)
            isOpaque = true
            background = if (selected) palette.soft else palette.card
        }
    }
}

internal fun createChapter(parent: Component, book: BookDraft, target: String?, choose: Boolean, save: (DraftChapter) -> Unit) {
    val byVolume = book.chapters.groupBy { it.volumeId }
    val picker = volumePicker(book.volumes.map { it.title } + "未分卷").apply {
        selectedIndex = book.volumes.indexOfFirst { it.id == target }.takeIf { it >= 0 } ?: book.volumes.size
    }
    fun volumeId() = book.volumes.getOrNull(picker.selectedIndex)?.id
    fun suggestion() = nextEditorTitle(book.chapterPrefix, byVolume[volumeId()].orEmpty().map { it.title })
    var suggested = suggestion()
    val field = titleField(suggested)
    picker.addActionListener {
        val next = suggestion()
        if (field.text == suggested) { field.text = next; field.selectAll() }
        suggested = next
    }
    val form = panel(14).apply {
        add(panel(6).apply {
            add(label("所属分卷", 13, palette.ink, true), BorderLayout.NORTH)
            if (choose && book.volumes.isNotEmpty()) add(picker)
            else add(label(picker.selectedItem.toString(), 14, palette.link).apply { preferredSize = Dimension(360, 26) })
        }, BorderLayout.NORTH)
        add(panel(6).apply {
            add(label("章节标题", 13, palette.ink, true), BorderLayout.NORTH)
            add(field)
        })
    }
    shelfDialog(parent, "新建章节", form, "创建", field) {
        val name = field.text.trim()
        require(name.isNotEmpty()) { "请填写章节标题。" }
        save(DraftChapter(title = name, volumeId = volumeId(), order = (book.chapters.lastOrNull()?.order ?: -1) + 1))
    }
}

private data class SortRow(val id: String, val title: String) {
    override fun toString() = title
}

/** The highlighted row is the keyboard/drag target. Check marks stay with their IDs when rows move. */
private class SortList(entries: List<SortRow>, private val multiple: Boolean) : JPanel(BorderLayout(0, 10)) {
    val checked = linkedSetOf<String>()
    var onSelection: () -> Unit = {}
    private val model = DefaultListModel<SortRow>().apply { addAll(entries) }
    private val stats = label("", 13, palette.link, true)
    private val all = shelfButton("全选", tone = Tone.QUIET, height = 32) { toggleAll() }.apply {
        preferredSize = Dimension(90, 32)
        name = "catalog.all"
    }
    private val up = shelfButton("上移", Mark.UP, height = 32) { shift(-1) }
    private val down = shelfButton("下移", Mark.DOWN, height = 32) { shift(1) }
    private val rows: JList<SortRow> = object : JList<SortRow>(model) {
        private var dragging = false
        private var pressed = -1
        override fun processMouseEvent(e: MouseEvent) {
            if (SwingUtilities.isLeftMouseButton(e)) {
                val index = locationToIndex(e.point)
                if (e.id == MouseEvent.MOUSE_PRESSED) {
                    if (index < 0 || !getCellBounds(index, index).contains(e.point)) return
                    requestFocusInWindow()
                    pressed = index
                    selectedIndex = index
                    dragging = !multiple || e.x >= width - 44
                    return
                }
                if (e.id == MouseEvent.MOUSE_RELEASED) {
                    if (!dragging && pressed >= 0 && pressed == index) toggle()
                    dragging = false
                    pressed = -1
                    return
                }
            }
            super.processMouseEvent(e)
        }
        override fun processMouseMotionEvent(e: MouseEvent) {
            if (e.id == MouseEvent.MOUSE_DRAGGED) {
                if (dragging && selectedIndex >= 0) moveRow(locationToIndex(e.point))
                return
            }
            cursor = Cursor.getPredefinedCursor(if (!multiple || e.x >= width - 44) Cursor.MOVE_CURSOR else Cursor.HAND_CURSOR)
            super.processMouseMotionEvent(e)
        }
    }.apply {
        name = "catalog.order"
        background = palette.card
        fixedCellHeight = 45
        fixedCellWidth = 260
        selectionMode = ListSelectionModel.SINGLE_SELECTION
        cellRenderer = object : JComponent(), ListCellRenderer<SortRow> {
            private lateinit var item: SortRow
            private var focused = false
            private var number = 0
            override fun getListCellRendererComponent(list: JList<out SortRow>, value: SortRow, index: Int,
                                                       selected: Boolean, hasFocus: Boolean): Component {
                item = value; focused = selected; number = index + 1
                return this
            }
            override fun paintComponent(g: Graphics) {
                val owner = this
                g.drawSmooth {
                    val chosen = item.id in checked
                    color = when { chosen -> palette.soft; focused -> palette.hover; else -> palette.card }
                    fillRoundRect(0, 0, width, height - 1, 18, 18)
                    color = palette.edge; drawLine(8, height - 1, width - 8, height - 1)
                    color = if (chosen || focused) palette.link else palette.muted
                    if (multiple) {
                        if (chosen) {
                            fillOval(11, 13, 19, 19)
                            Mark.CHECK.icon(15, palette.onAccent).paintIcon(owner, this, 13, 15)
                        } else drawOval(11, 13, 19, 19)
                    }
                    font = font(12); drawString(number.toString().padStart(2, '0'), if (multiple) 43 else 12, 27)
                    val x = if (multiple) 86 else 55
                    color = if (chosen) palette.link else palette.ink
                    font = font(14, chosen); drawString(ellipsize(item.title, width - x - 50), x, 28)
                    Mark.GRIP.icon(18, palette.muted).paintIcon(owner, this, width - 31, 13)
                }
            }
        }
        editorShortcut("alt UP") { shift(-1) }
        editorShortcut("alt DOWN") { shift(1) }
        if (multiple) {
            getInputMap(WHEN_FOCUSED).put(javax.swing.KeyStroke.getKeyStroke("SPACE"), "toggle")
            actionMap.put("toggle", object : javax.swing.AbstractAction() {
                override fun actionPerformed(e: java.awt.event.ActionEvent?) = toggle()
            })
        }
    }

    init {
        isOpaque = false
        add(panel(6).apply {
            add(stats)
            add(flow(5).apply { if (multiple) add(all); add(up); add(down) }, BorderLayout.EAST)
        }, BorderLayout.NORTH)
        add(EditorUi.scroll(rows).apply { verticalScrollBar.unitIncrement = 45 })
        rows.addListSelectionListener { updateState() }
        if (!model.isEmpty) rows.selectedIndex = 0
        updateState()
    }
    fun focus(id: String) {
        val index = ids().indexOf(id)
        if (index >= 0) { rows.selectedIndex = index; rows.ensureIndexIsVisible(index) }
    }
    fun ids() = (0 until model.size()).map { model[it].id }
    private fun updateState() {
        stats.text = if (multiple) "已选 ${checked.size} / ${model.size()} 章" else "共 ${model.size()} 卷"
        all.text = if (checked.size == model.size()) "取消全选" else "全选"
        up.isEnabled = rows.selectedIndex > 0
        down.isEnabled = rows.selectedIndex in 0 until model.size() - 1
        rows.repaint()
        onSelection()
    }
    private fun toggle() {
        val id = rows.selectedValue?.id ?: return
        if (!checked.add(id)) checked.remove(id)
        updateState()
    }
    private fun toggleAll() {
        if (checked.size == model.size()) checked.clear() else checked.addAll(ids())
        updateState()
    }
    private fun shift(delta: Int) = moveRow(rows.selectedIndex + delta)
    private fun moveRow(to: Int) {
        val from = rows.selectedIndex
        if (from < 0 || to !in 0 until model.size() || to == from) return
        val item = model.remove(from)
        model.add(to, item)
        rows.selectedIndex = to
        rows.ensureIndexIsVisible(to)
    }
}

internal fun sortVolumes(parent: Component, book: BookDraft, save: (BookDraft) -> Unit) {
    val list = SortList(book.volumes.map { SortRow(it.id, it.title) }, false)
    val content = panel(10).apply {
        preferredSize = Dimension(450, 336)
        add(label("拖动分卷或按 Alt + ↑ / ↓ 调整顺序，保存后生效。"), BorderLayout.NORTH)
        add(list)
    }
    shelfDialog(parent, "分卷排序", content, "保存排序") {
        val order = list.ids()
        if (order != book.volumes.map { it.id }) save(book.orderVolumes(order))
    }
}

internal fun manageChapters(parent: Component, book: BookDraft, chapter: DraftChapter, root: Path?,
                            save: (BookDraft, Set<String>) -> Unit) {
    val batch = ChapterBatch(book, chapter.volumeId)
    val list = SortList(batch.items.map { SortRow(it.id, it.title.ifBlank { "未命名章节" }) }, true)
    list.focus(chapter.id)
    val title = book.volumes.find { it.id == chapter.volumeId }?.title ?: "未分卷"
    val form = panel(8).apply {
        preferredSize = Dimension(510, 418)
        add(panel(4).apply {
            add(label(title, 15, palette.ink, true), BorderLayout.NORTH)
            add(label("点击勾选，拖动右侧手柄排序。移动、删除、合并或重排会一并保存顺序。", 12))
        }, BorderLayout.NORTH)
        add(list)
    }
    fun ordered() = batch.ordered(list.ids())
    fun publish(next: BookDraft, removed: Set<String> = emptySet()) {
        save(next, removed)
        SwingUtilities.getWindowAncestor(form)?.dispose()
    }
    fun operation(label: String, icon: Mark, tone: Tone = Tone.NORMAL, run: (Set<String>) -> Unit) =
        shelfButton(label, icon, tone, height = 36) { shelfAction(form) { run(list.checked.toSet()) } }
    val move = operation("移动至", Mark.MOVE) { ids ->
        val other = book.volumes.filterNot { it.id == chapter.volumeId }
        val destinations = other.map { it.id } + if (chapter.volumeId != null) listOf(null) else emptyList()
        val labels = other.map { it.title } + (if (chapter.volumeId != null) listOf("未分卷") else emptyList())
        val picker = volumePicker(labels + "新建分卷并移入")
        val field = titleField(nextEditorTitle(book.volumePrefix, book.volumes.map { it.title }))
        field.isEnabled = picker.selectedIndex == destinations.size
        picker.addActionListener { field.isEnabled = picker.selectedIndex == destinations.size }
        val content = panel(10).apply { add(picker, BorderLayout.NORTH); add(field) }
        var result: BookDraft? = null
        shelfDialog(form, "移动 ${ids.size} 章至分卷", content, "移动", picker) {
            val volume = if (picker.selectedIndex == destinations.size) {
                require(field.text.isNotBlank()) { "请填写新卷名。" }
                DraftVolume(title = field.text.trim(), order = (book.volumes.lastOrNull()?.order ?: -1) + 1)
            } else null
            result = batch.move(ordered(), ids, volume?.id ?: destinations.getOrNull(picker.selectedIndex), volume)
        }
        result?.let { publish(it) }
    }
    val delete = operation("删除所选", Mark.TRASH, Tone.DANGER) { ids ->
        if (confirmDeletion(form, "章节", "本卷已选的 ${ids.size} 章", "本机将移除选中章节的正文和梗概。手机端不受影响。")) {
            publish(ordered().let { old -> old.copy(chapters = old.chapters.filterNot { it.id in ids }) }, ids)
        }
    }
    val merge = operation("合并为单章", Mark.MERGE) { ids ->
        val merged = batch.merge(ordered(), ids)
        if (confirmDeletion(form, "原章节", "选中的 ${ids.size} 章", "按当前顺序合并为一章，保留各章标题、正文和梗概，原章节会从本机移除。", "合并")) {
            publish(merged, ids)
        }
    }
    fun export(format: ShelfExportFormat, label: String) = operation(label, Mark.DOWNLOAD) { ids ->
        chooseShelfFile(form, requireNotNull(root), batch.export(ordered(), ids), format)
    }
    val txt = export(ShelfExportFormat.TXT, "合并生成 TXT")
    val word = export(ShelfExportFormat.WORD, "合并生成 Word")
    val renumber = operation("章节序号重排", Mark.SORT) {
        val next = batch.renumber(ordered())
        val message = panel(8).apply {
            preferredSize = Dimension(394, 72)
            add(label("将按当前顺序改写本卷全部 ${batch.items.size} 个章节标题。", 14, palette.ink, true), BorderLayout.NORTH)
            add(label("从「${numberedTitle(book.chapterPrefix, 1).take(20)}」起编号，原章节标题将被替换。"))
        }
        var confirmed = false
        shelfDialog(form, "章节序号重排", message, "确认重排", danger = true) { confirmed = true }
        if (confirmed) publish(next)
    }
    form.add(JPanel(GridLayout(2, 3, 8, 7)).apply {
        border = BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, palette.edge), pad(10, 0, 0, 0))
        listOf(move, delete, merge, txt, word, renumber).forEach { add(it) }
    }, BorderLayout.SOUTH)
    list.onSelection = {
        val count = list.checked.size
        move.isEnabled = count > 0; delete.isEnabled = count > 0; merge.isEnabled = count > 1
        txt.isEnabled = count > 0 && root != null; word.isEnabled = txt.isEnabled
    }
    list.onSelection()
    shelfDialog(parent, "章节批量管理", form, "保存排序") { save(ordered(), emptySet()) }
}
