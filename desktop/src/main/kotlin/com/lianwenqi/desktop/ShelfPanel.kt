package com.lianwenqi.desktop

import com.lianwenqi.desktop.EditorUi.font
import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.pad
import com.lianwenqi.desktop.EditorUi.panel
import com.lianwenqi.sync.BookDraft
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.Graphics
import java.awt.GridBagLayout
import java.awt.Point
import javax.swing.BorderFactory
import javax.swing.JButton
import javax.swing.JMenuItem
import javax.swing.JPanel
import javax.swing.JPopupMenu
import javax.swing.JTextField
import javax.swing.SwingConstants
import javax.swing.SwingUtilities
import javax.swing.SwingWorker

internal class ShelfPanel(
    private val library: Library,
    private val images: ShelfImages,
    private val open: (BookDraft) -> Unit,
    private val preview: (BookDraft) -> Unit,
    private val sync: () -> Unit,
    private val toggleTheme: () -> Unit
) : JPanel(BorderLayout(0, 18)) {
    private val data = library.shelfData
    private val state get() = data.state
    private val tiles = ShelfTiles()
    private val scroll = EditorUi.scroll(tiles).apply { isOpaque = false; viewport.isOpaque = false }
    private val body = panel()
    private val heading = label("书架", 26, palette.ink, true)
    private val count = label("", 13)
    private val filters = flow(8, FlowLayout.RIGHT)
    private val chosen = mutableSetOf<String>()
    private var batch = false
    private val bottom = SurfacePanel().apply { isVisible = false; border = pad(10, 10, 10, 10) }
    private val selectAll = shelfButton("全选", tone = Tone.QUIET) {
        val all = chosen.size == books.size
        chosen.clear()
        if (!all) books.mapTo(chosen) { it.id }
        updateSelection()
    }
    private val move = shelfButton("移至分组", Mark.FOLDER) { moveBooks(selectedBooks()) }
    private val remove = shelfButton("删除", tone = Tone.DANGER) { deleteBooks(selectedBooks()) }
    private var books = emptyList<BookDraft>()
    private var wordTask: SwingWorker<Unit, Pair<BookTile, Long>>? = null
    private val wordCounts = mutableMapOf<String, Pair<BookDraft, Long>>()
    private var backdrop = data.imagePath(state.background)
    private val search = JTextField().apply {
        name = "shelf.search"
        font = font(13)
        preferredSize = Dimension(218, 39)
        background = palette.card
        foreground = palette.ink
        putClientProperty("JTextField.placeholderText", "搜索书名")
        putClientProperty("JTextField.leadingIcon", Mark.SEARCH.icon(17, palette.muted))
        putClientProperty("JTextField.showClearButton", true)
        putClientProperty("FlatLaf.style", "arc: 22; margin: 4,9,4,9")
        accessibleContext.accessibleName = "搜索书名"
        toolTipText = "搜索书名  Ctrl+F"
        onEditorInput { refresh(top = true) }
        addActionListener { if (books.size == 1 && !batch) activate(books.single()) }
    }
    private val more: JButton = shelfButton("", Mark.MORE, tip = "更多", height = 40, iconSize = 20) { showShelfMenu() }

    private fun showShelfMenu() = shelfMenu().below(more)

    init {
        name = "home.shelf"
        background = palette.page
        border = pad(27, 30, 18, 22)
        add(panel(20).apply {
            add(panel().apply {
                add(heading)
                add(flow(9).apply {
                    add(search)
                    add(shelfButton("", if (palette.night) Mark.SUN else Mark.MOON,
                        tip = if (palette.night) "切换日间模式" else "切换夜间模式", height = 40, iconSize = 20, action = toggleTheme))
                    add(shelfButton("新建书籍", Mark.ADD, Tone.PRIMARY, height = 40) { createBook() })
                    add(more)
                }, BorderLayout.EAST)
            }, BorderLayout.NORTH)
            add(panel().apply { add(count); add(filters, BorderLayout.EAST) })
        }, BorderLayout.NORTH)
        add(body)
        bottom.add(selectAll, BorderLayout.WEST)
        bottom.add(flow(8, FlowLayout.RIGHT).apply {
            add(move); add(remove)
            add(shelfButton("退出批量管理", tone = Tone.PRIMARY) { setBatch(false) })
        }, BorderLayout.EAST)
        add(bottom, BorderLayout.SOUTH)
        editorShortcut("ctrl F") { search.requestFocusInWindow(); search.selectAll() }
        editorShortcut("ESCAPE") { if (batch) setBatch(false) else search.text = "" }
        refresh()
    }

    override fun paintComponent(g: Graphics) {
        super.paintComponent(g)
        images.get(backdrop, this, 1920)?.let { image -> g.drawSmooth {
            crop(image, width, height)
            color = Color(palette.page.red, palette.page.green, palette.page.blue, if (palette.night) 155 else 170)
            fillRect(0, 0, width, height)
        } }
    }

    var query: String
        get() = search.text
        set(value) { search.text = value }

    fun refresh(top: Boolean = false, locate: String? = null) {
        backdrop = data.imagePath(state.background)
        books = data.visible(query)
        val ids = books.mapTo(mutableSetOf()) { it.id }
        chosen.retainAll(ids)
        count.text = "共 ${books.size} 本"
        buildFilters()
        wordTask?.cancel(true)
        wordCounts.keys.retainAll(library.shelf().mapTo(mutableSetOf()) { it.id })
        body.removeAll()
        tiles.removeAll()
        tiles.listMode = state.listMode
        if (books.isEmpty()) body.add(emptyView()) else {
            for (book in books) {
                val tile = BookTile(book, data, images, batch, open = { activate(book) }, pin = { pin(book) }) { anchor, x, y ->
                    bookMenu(book).show(anchor, x, y)
                }
                tile.words = wordCounts[book.id]?.takeIf { it.first === book }?.second
                tiles.add(tile)
            }
            body.add(scroll)
            if (state.listMode) countWords()
        }
        updateSelection()
        revalidate()
        repaint()
        if (top) scroll.viewport.viewPosition = Point()
        if (locate != null) SwingUtilities.invokeLater {
            items().firstOrNull { it.book.id == locate }?.let { tile ->
                tiles.scrollRectToVisible(tile.bounds)
                tile.requestFocusInWindow()
            }
        }
    }

    private fun items() = tiles.components.filterIsInstance<BookTile>()

    private fun countWords() {
        val todo = items().filter { it.words == null }
        if (todo.isEmpty()) return
        wordTask = object : SwingWorker<Unit, Pair<BookTile, Long>>() {
            override fun doInBackground() {
                for (tile in todo) {
                    var n = 0L
                    for (chapter in tile.book.chapters) {
                        if (isCancelled) return
                        n += editorWordCount(chapter.content)
                    }
                    publish(tile to n)
                }
            }
            override fun process(chunks: MutableList<Pair<BookTile, Long>>) {
                if (isCancelled) return
                for ((tile, n) in chunks) {
                    tile.words = n
                    wordCounts[tile.book.id] = tile.book to n
                }
            }
        }.also { it.execute() }
    }

    private fun activate(book: BookDraft) {
        when {
            batch -> { if (!chosen.add(book.id)) chosen.remove(book.id); updateSelection() }
            state.previewMode -> preview(book)
            else -> open(book)
        }
    }

    private fun emptyView() = JPanel(GridBagLayout()).apply {
        isOpaque = false
        val empty = library.shelf().isEmpty()
        val title = when {
            empty -> "开始你的第一本书"
            query.isNotBlank() -> "没有匹配的书籍"
            else -> "该分组下暂无书籍"
        }
        add(panel(15).apply {
            add(EmptyShelfArt(), BorderLayout.NORTH)
            add(panel(7).apply {
                add(label(title, 21, palette.ink, true).apply { horizontalAlignment = SwingConstants.CENTER }, BorderLayout.NORTH)
                if (empty) add(label("新建作品，或从同一局域网内的手机接收书稿。", 13).apply { horizontalAlignment = SwingConstants.CENTER })
            })
            add(flow(10, FlowLayout.CENTER).apply {
                if (empty || query.isBlank()) add(shelfButton("新建书籍", Mark.ADD, Tone.PRIMARY, height = 40) { createBook() })
                if (empty) add(shelfButton("从手机接收", Mark.SYNC, height = 40, action = sync))
                else add(shelfButton("查看全部书籍", height = 40) { change { it.copy(groupFilter = null) }; query = "" })
            }, BorderLayout.SOUTH)
        })
    }

    private fun setBatch(value: Boolean) {
        batch = value
        chosen.clear()
        refresh()
    }

    private fun selectedBooks() = books.filter { it.id in chosen }
    private fun updateSelection() {
        heading.text = if (batch) "已选 ${chosen.size} 本" else "书架"
        bottom.isVisible = batch
        if (!batch) return
        selectAll.isEnabled = books.isNotEmpty()
        selectAll.text = if (books.isNotEmpty() && chosen.size == books.size) "取消全选" else "全选"
        selectAll.preferredSize = Dimension(100, 36)
        move.isEnabled = chosen.isNotEmpty()
        remove.isEnabled = chosen.isNotEmpty()
        items().forEach { it.isSelected = it.book.id in chosen }
    }

    private fun change(top: Boolean = true, block: (ShelfState) -> ShelfState) {
        shelfAction(this) { data.update(block); refresh(top) }
    }

    private fun buildFilters() {
        filters.removeAll()
        val groupName = when (state.groupFilter) {
            SHELF_UNGROUPED -> "未分组"
            else -> state.groups.find { it.id == state.groupFilter }?.name ?: "全部分组"
        }
        val groups = shelfButton(groupName, Mark.FOLDER, tip = "分组筛选", height = 32) {
            val picked = chooseGroup(this, data, "分组筛选", state.groupFilter, allowAll = true)
            if (picked != null) change { it.copy(groupFilter = picked.id) }
        }.apply { preferredSize = Dimension(preferredSize.width.coerceAtMost(162), 32) }
        filters.add(groups)
        val mode = if (state.sortMode == ShelfSort.TIME) "按时间" else "按名称"
        val direction = if (state.sortAsc) "正序" else "倒序"
        lateinit var sort: JButton
        sort = shelfButton("$mode · $direction", Mark.SORT, tip = "排序方式", height = 32) {
            JPopupMenu().apply {
                item("按时间", mode == "按时间") { change { it.copy(sortMode = ShelfSort.TIME) } }
                item("按名称", mode == "按名称") { change { it.copy(sortMode = ShelfSort.NAME) } }
                addSeparator()
                item("正序", state.sortAsc) { change { it.copy(sortAsc = true) } }
                item("倒序", !state.sortAsc) { change { it.copy(sortAsc = false) } }
            }.below(sort)
        }
        filters.add(sort)
        filters.add(shelfButton("", if (state.listMode) Mark.GRID else Mark.LIST, height = 32,
            tip = if (state.listMode) "图墙模式" else "列表模式") { change { it.copy(listMode = !it.listMode) } })
        filters.add(shelfButton(if (state.previewMode) "预览模式" else "编辑模式", if (state.previewMode) Mark.EYE else Mark.PEN,
            Tone.PRIMARY, if (state.previewMode) "切换到编辑模式" else "切换到预览模式", 32) {
            change(false) { it.copy(previewMode = !it.previewMode) }
        })
    }

    internal fun shelfMenu() = JPopupMenu().apply {
        item(if (state.listMode) "图墙模式" else "列表模式") { change { it.copy(listMode = !it.listMode) } }
        item(if (batch) "退出批量管理" else "批量管理") { setBatch(!batch) }
        addSeparator()
        item("创建分组") { createGroup(this@ShelfPanel, data)?.let { refresh() } }
        item("分组管理") { manageGroups(this@ShelfPanel, library); refresh(true) }
    }

    private fun bookMenu(book: BookDraft) = JPopupMenu().apply {
        item(if (state.previewMode) "进入详情" else "预览本书") { if (state.previewMode) open(book) else preview(book) }
        item("编辑本书") { editBook(book) }
        item("导出书籍") { exportFromShelf(this@ShelfPanel, library.root, book) }
        item("移至分组") { moveBooks(listOf(book)) }
        item("分享本书") { shareFromShelf(this@ShelfPanel, library.root, book) }
        item(if (data.meta(book.id).pinned) "取消置顶" else "置顶本书") { pin(book) }
        item("复制本书") { copyBook(this@ShelfPanel, data, book)?.let { reveal(it) } }
        addSeparator()
        item("删除本书", danger = true) { deleteBooks(listOf(book)) }
    }

    private fun pin(book: BookDraft) = shelfAction(this) { data.togglePin(book.id); refresh(locate = book.id) }

    fun createBook() = editBook(null)
    private fun editBook(book: BookDraft?) {
        val result = bookForm(this, data, images, book)
        if (result == null) refresh() else reveal(result)
    }

    fun reveal(book: BookDraft) {
        if (batch) setBatch(false)
        if (!book.title.contains(query.trim(), true)) query = ""
        if (data.visible(query).none { it.id == book.id }) change { it.copy(groupFilter = null) }
        refresh(locate = book.id)
    }

    private fun moveBooks(targets: List<BookDraft>) {
        if (targets.isEmpty()) return
        val group = targets.map { data.meta(it.id).groupId }.distinct().singleOrNull()
        val choice = chooseGroup(this, data, "移动到分组", group) ?: return
        shelfAction(this) {
            data.move(targets.mapTo(mutableSetOf()) { it.id }, choice.id)
            setBatch(false)
        }
    }

    private fun deleteBooks(targets: List<BookDraft>) {
        if (targets.isEmpty() || !confirmDelete(this, targets)) return
        shelfAction(this) { data.delete(targets); batch = false; chosen.clear() }
        refresh()
    }
}

private fun JPopupMenu.item(text: String, checked: Boolean = false, danger: Boolean = false, action: () -> Unit) {
    add(JMenuItem(text).apply {
        border = BorderFactory.createEmptyBorder(8, 14, 8, 14)
        if (checked) { foreground = palette.link; icon = Mark.CHECK.icon(14) }
        if (danger) foreground = palette.danger
        addActionListener { action() }
    })
}

private fun JPopupMenu.below(button: JButton) = show(button, button.width - preferredSize.width, button.height + 5)
