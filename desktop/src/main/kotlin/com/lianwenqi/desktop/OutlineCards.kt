package com.lianwenqi.desktop

import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.pad
import com.lianwenqi.desktop.EditorUi.panel
import com.lianwenqi.desktop.EditorUi.scroll
import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftOutline
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.Point
import javax.swing.JComboBox
import javax.swing.JMenuItem
import javax.swing.JPanel
import javax.swing.JPopupMenu
import javax.swing.JScrollPane
import javax.swing.JTextField
import javax.swing.SwingConstants
import javax.swing.SwingUtilities

/** All changes are submitted as one book-wide snapshot. showBook is the acknowledgement from the editor. */
internal class OutlineCards(
    private val onEdit: (id: String?, category: String) -> Unit,
    private val onChange: (List<DraftOutline>, Map<String, OutlineTemplate>, List<String>) -> Unit
) : JPanel(BorderLayout(0, 8)) {
    private var bookId: String? = null
    var onVersions: () -> Unit = {}
    private var items = emptyList<DraftOutline>()
    private var templates = emptyMap<String, OutlineTemplate>()
    private var categories = emptyList<String>()
    private var categoryOrder = emptyList<String>()
    private var tagsExpanded = false
    private var filter: String? = null
    val currentCategory: String get() = filter ?: "STORY"
    private var term = ""
    private var visibleItems = emptyList<DraftOutline>()
    private var selecting = false
    private val selected = linkedSetOf<String>()
    private val expanded = mutableSetOf<String>()
    private var page = 0
    private val header = panel(5)
    private val footer = panel(6)
    private val column = OutlineColumn()
    private val viewport: JScrollPane = scroll(column).apply {
        name = "outline.scroll"
        this.viewport.background = palette.page
        verticalScrollBar.unitIncrement = 30
    }

    init {
        name = "outline.cards"
        background = palette.page
        border = pad(2, 9, 8, 9)
        add(header, BorderLayout.NORTH)
        add(viewport)
        add(footer, BorderLayout.SOUTH)
        editorShortcut("ESCAPE") { if (selecting) selectMode(false) }
        editorShortcut("ctrl A") { if (selecting) toggleAll() }
        editorShortcut("DELETE") { if (selecting && selected.isNotEmpty()) deleteSelected() }
    }

    fun showBook(book: BookDraft, templates: Map<String, OutlineTemplate>, query: String, reveal: String? = null,
                 order: List<String> = emptyList()) {
        val switched = bookId != book.id
        val reset = switched || term != query.trim()
        if (switched) {
            filter = null
            expanded.clear()
            tagsExpanded = false
            clearSelection()
        }
        bookId = book.id
        items = book.outlines
        this.templates = templates
        this.term = query.trim()
        val available = outlineCategories(templates.keys + items.map { it.category })
        categoryOrder = order.intersect(available.toSet()).toList()
        categories = if (categoryOrder.isEmpty()) available.sortedByDescending { templates[it]?.pinned == true }
            else (categoryOrder + available).distinct()
        expanded.retainAll(items.mapTo(hashSetOf()) { it.id })
        if (filter !in categories) filter = null
        if (reveal != null) items.firstOrNull { it.id == reveal }?.let {
            clearSelection()
            if (filter != null) filter = it.category
        }
        render(reset, reveal)
    }

    fun activateFirst() {
        visibleItems.firstOrNull()?.let { if (selecting) toggleSelection(it.id) else onEdit(it.id, it.category) }
    }

    private fun render(reset: Boolean = false, reveal: String? = null) {
        visibleItems = items.filter { item ->
            (filter == null || item.category == filter) && (term.isEmpty() ||
                item.title.contains(term, true) || item.tag.contains(term, true) ||
                outlineCategory(item.category).contains(term, true) || item.content.contains(term, true))
        }
        selected.retainAll(visibleItems.mapTo(hashSetOf()) { it.id })
        val index = if (reveal == null) -1 else visibleItems.indexOfFirst { it.id == reveal }
        page = when {
            index >= 0 -> index / PAGE_SIZE
            reset -> 0
            else -> page.coerceIn(0, lastPage)
        }
        buildBars()
        buildCards(reset, reveal)
    }

    // Keep the number of live Swing components bounded even for very large mobile imports.
    private val lastPage get() = visibleItems.lastIndex.coerceAtLeast(0) / PAGE_SIZE

    private fun buildCards(reset: Boolean, reveal: String? = null) {
        val oldY = viewport.viewport.viewPosition.y
        column.removeAll()
        if (visibleItems.isEmpty()) {
            column.add(label(when {
                term.isNotEmpty() -> "没有匹配的大纲"
                filter != null -> "该分类暂无内容"
                else -> "暂无大纲，点击下方新建"
            }, 13).apply { horizontalAlignment = SwingConstants.CENTER; border = pad(42, 0, 30, 0) })
        }
        val start = page * PAGE_SIZE
        for (item in visibleItems.subList(start, minOf(start + PAGE_SIZE, visibleItems.size))) {
            val card = OutlineCard(item, item.id in expanded, selecting, item.id in selected,
                toggle = {
                    if (selecting) toggleSelection(item.id) else {
                        if (!expanded.add(item.id)) expanded.remove(item.id)
                        buildCards(false)
                    }
                },
                edit = { onEdit(item.id, item.category) },
                move = { move(listOf(item)) },
                delete = { delete(item) },
                pin = { replace(item, item.copy(pinned = !item.pinned)) },
                update = { replace(item, item.copy(updatable = !item.updatable)) },
                startSelection = { selectMode(true, item.id) })
            column.add(card)
        }
        column.revalidate()
        column.repaint()
        revalidate()
        repaint()
        viewport.viewport.viewPosition = Point(0, if (reset) 0 else oldY)
        if (reveal != null) {
            val card = column.components.firstOrNull { it.name == "outline.item.$reveal" } ?: return
            SwingUtilities.invokeLater {
                if (card.parent === column) column.scrollRectToVisible(card.bounds)
            }
        }
    }

    private fun buildBars() {
        header.removeAll()
        footer.removeAll()
        if (selecting) selectionBars() else normalBars()
        if (lastPage > 0) footer.add(panel(4).apply {
            add(compactOutlineButton("上一页", "outline.previous") { goTo(page - 1) }.apply { isEnabled = page > 0 }, BorderLayout.WEST)
            add(label("${page + 1} / ${lastPage + 1}", 12).apply { horizontalAlignment = SwingConstants.CENTER })
            add(compactOutlineButton("下一页", "outline.next") { goTo(page + 1) }.apply { isEnabled = page < lastPage }, BorderLayout.EAST)
        }, BorderLayout.NORTH)
        listOf(header, footer).forEach { it.revalidate(); it.repaint() }
    }

    private fun goTo(destination: Int) {
        page = destination.coerceIn(0, lastPage)
        buildBars()
        buildCards(true)
    }

    private fun normalBars() {
        val byCategory = items.groupBy { it.category }
        val tabs = OutlineCategoryStrip(tagsExpanded) { from, to ->
            val order = categories.toMutableList()
            order.add(to, order.removeAt(from))
            shelfAction(this) { onChange(items, templates, order) }
        }
        fun tab(key: String?) {
            val members = if (key == null) items else byCategory[key].orEmpty()
            val title = key?.let(::outlineCategory) ?: "全部"
            val pin = key != null && members.isNotEmpty() && members.all { it.pinned }
            val update = key != null && members.isNotEmpty() && members.all { it.updatable }
            val tip = "$title · ${members.size} 条" + (if (pin) " · 常驻" else "") +
                (if (update) " · 可更新" else "") + (if (key != null) "　长按拖动排序 · 右键管理分类" else "")
            val button = compactOutlineButton("$title  ${members.size}", "outline.category.${key ?: "ALL"}",
                if (filter == key) Tone.ACTIVE else Tone.NORMAL, when { pin -> Mark.PIN; update -> Mark.SYNC; else -> null }, tip
            ) { choose(key) }.apply {
                isSelected = filter == key
                preferredSize = Dimension(preferredSize.width.coerceIn(60, 132), 31)
                if (key != null) componentPopupMenu = categoryMenu(key, members)
            }
            tabs.addTab(button, key != null)
        }
        tab(null)
        categories.forEach { tab(it) }
        val actions = flow(2).apply {
            add(compactOutlineButton("", "outline.category.add", Tone.NORMAL, Mark.ADD, "新增标签") { editCategory(null) })
            add(compactOutlineButton("", "outline.category.toggle", Tone.NORMAL,
                if (tagsExpanded) Mark.UP else Mark.DOWN, if (tagsExpanded) "收起大纲标签" else "展开全部大纲标签") {
                tagsExpanded = !tagsExpanded
                buildBars()
            })
        }
        header.add(tabs.scroller {
            val available = width - insets.left - insets.right - actions.preferredSize.width - 5
            available to (height / 3).coerceAtLeast(70)
        })
        header.add(panel().apply { add(actions, BorderLayout.NORTH) }, BorderLayout.EAST)
        footer.add(panel(1).apply {
            val status = if (filter == null && term.isEmpty()) "已整理 ${items.size} 条大纲" else "显示 ${visibleItems.size} / ${items.size} 条"
            add(label(status, 12, palette.ink, true).apply { name = "outline.count" }, BorderLayout.NORTH)
            add(label("${categories.size} 个分类 · ${items.count { it.pinned }} 条常驻", 11))
        })
        footer.add(flow(4, FlowLayout.RIGHT).apply {
            add(compactOutlineButton("版本", "outline.versions", Tone.NORMAL, hint = "大纲版本") { onVersions() })
            add(compactOutlineButton("多选", "outline.select", Tone.NORMAL) { selectMode(true) }.apply { isEnabled = visibleItems.isNotEmpty() })
            add(compactOutlineButton("新建大纲", "outline.add", Tone.PRIMARY, Mark.ADD) {
                val key = filter ?: pickCategory("选择大纲分类", categories, "新建") ?: return@compactOutlineButton
                onEdit(null, key)
            })
        }, BorderLayout.EAST)
    }

    private fun selectionBars() {
        val all = visibleItems.isNotEmpty() && selected.size == visibleItems.size
        val title = filter?.let(::outlineCategory) ?: "全部"
        header.add(panel(4).apply {
            preferredSize = Dimension(120, 36)
            add(flow(0).apply {
                add(SurfacePanel().apply {
                    background = palette.soft
                    outline = palette.soft
                    val scope = label("$title  ${visibleItems.size}", 12, palette.link, true).apply {
                        border = pad(0, 9, 0, 9)
                        toolTipText = "当前筛选 · $title"
                    }
                    add(scope)
                    preferredSize = Dimension(scope.preferredSize.width.coerceIn(60, 96), 31)
                })
            })
            add(flow(3).apply {
                add(compactOutlineButton(if (all) "取消全选" else "全选", "outline.select.all",
                    if (all) Tone.ACTIVE else Tone.NORMAL, Mark.CHECKLIST, "全选或取消全选当前筛选结果", ::toggleAll)
                    .apply { isEnabled = visibleItems.isNotEmpty() })
                add(compactOutlineButton("退出", "outline.select.exit", Tone.NORMAL, Mark.CLOSE, "退出多选  Esc") {
                    selectMode(false)
                })
            }, BorderLayout.EAST)
        })
        footer.add(label("已选 ${selected.size} 条", 12, palette.link, true).apply {
            name = "outline.selectedCount"
            border = pad(0, 5, 0, 0)
        })
        footer.add(flow(4, FlowLayout.RIGHT).apply {
            add(compactOutlineButton("删除", "outline.select.delete", Tone.DANGER, Mark.TRASH,
                "删除所选大纲", ::deleteSelected).apply { isEnabled = selected.isNotEmpty() })
            add(compactOutlineButton("移动", "outline.select.move", if (selected.isEmpty()) Tone.NORMAL else Tone.PRIMARY,
                Mark.MOVE, "移动所选大纲") { move(selectedItems()) }.apply { isEnabled = selected.isNotEmpty() })
        }, BorderLayout.EAST)
    }

    private fun choose(key: String?) {
        clearSelection()
        filter = key
        render(reset = true)
    }

    private fun clearSelection() {
        selecting = false
        selected.clear()
    }

    private fun selectMode(active: Boolean, id: String? = null) {
        clearSelection()
        selecting = active
        id?.let { selected.add(it) }
        buildBars()
        buildCards(false, id)
        if (active) focusSelection()
    }

    private fun focusSelection() {
        viewport.isFocusable = true
        viewport.requestFocusInWindow()
    }

    private fun toggleSelection(id: String) {
        if (!selected.add(id)) selected.remove(id)
        refreshChecks()
    }

    private fun toggleAll() {
        val all = selected.size == visibleItems.size
        selected.clear()
        if (!all) visibleItems.mapTo(selected) { it.id }
        refreshChecks()
        focusSelection()
    }

    private fun refreshChecks() {
        for (card in column.components.filterIsInstance<OutlineCard>()) card.checked(card.item.id in selected)
        buildBars()
    }

    private fun selectedItems() = visibleItems.filter { it.id in selected }

    private fun replace(old: DraftOutline, next: DraftOutline) = shelfAction(this) {
        require(old in items) { "大纲已变化，请重新选择。" }
        onChange(items.map { if (it.id == old.id) next else it }, templates, categoryOrder)
    }

    private fun delete(item: DraftOutline) {
        if (confirmDeletion(this, "大纲条目", EditorOutlineFields(item).title.ifBlank { "该条目" }.take(50))) {
            submitSelection(listOf(item), null)
        }
    }

    private fun deleteSelected() {
        val targets = selectedItems()
        if (targets.isNotEmpty() && confirmDeletion(this, "大纲", "选中的 ${targets.size} 条大纲")) {
            submitSelection(targets, null)
        }
    }

    private fun move(targets: List<DraftOutline>) {
        val destinations = categories.filter { key -> targets.any { it.category != key } }
        val to = pickCategory("移动 ${targets.size} 条大纲", destinations, "移动") ?: return
        submitSelection(targets, to)
    }

    private fun pickCategory(title: String, keys: List<String>, accept: String): String? {
        val box = JComboBox(keys.map(::outlineCategory).toTypedArray()).apply {
            name = "outline.destination"
            preferredSize = Dimension(310, 38)
            maximumRowCount = 10
        }
        var choice: String? = null
        shelfDialog(this, title, box, accept, box) { choice = keys[box.selectedIndex] }
        return choice
    }

    internal fun submitSelection(targets: List<DraftOutline>, destination: String?) = shelfAction(this) {
        val ids = targets.mapTo(hashSetOf()) { it.id }
        require(ids.isNotEmpty() && visibleItems.filter { it.id in ids } == targets &&
            (!selecting || ids == selected)) { "大纲或筛选范围已变化，请重新选择。" }
        require(destination == null || destination in categories) { "该分类已不存在，请重新选择。" }
        val next = if (destination == null) items.filterNot { it.id in ids }
        else items.map { if (it.id in ids) it.copy(category = destination) else it }
        onChange(next, templates, categoryOrder)
        if (selecting) selectMode(false)
    }

    internal fun categoryMenu(key: String, group: List<DraftOutline> = items.filter { it.category == key }) = JPopupMenu().apply {
        name = "outline.category.menu"
        val pin = group.isNotEmpty() && group.all { it.pinned }
        val updatable = group.isNotEmpty() && group.all { it.updatable }
        action(if (pin) "取消常驻化" else "常驻化", group.isNotEmpty()) {
            changeFlags(key, pin = !pin)
        }
        action(if (updatable) "取消可更新" else "可更新", group.isNotEmpty()) {
            changeFlags(key, update = !updatable)
        }
        addSeparator()
        action("编辑名称") { editCategory(key) }
        val builtIn = key in outlineCategories(emptyList())
        action(if (builtIn) "清空分类" else "删除分类", group.isNotEmpty() || key in templates, danger = true) {
            val message = "将删除此分类的 ${group.size} 条大纲及本机字段模板。" +
                (if (term.isNotEmpty()) "包括搜索范围以外的条目。" else "") + (if (builtIn) "系统分类将保留。" else "")
            if (confirmDeletion(this@OutlineCards, "分类", outlineCategory(key).take(50), message)) {
                shelfAction(this@OutlineCards) { changeCategory(key, null) }
            }
        }
    }

    private fun changeFlags(key: String, pin: Boolean? = null, update: Boolean? = null) = shelfAction(this) {
        onChange(items.map { if (it.category != key) it else it.copy(pinned = pin ?: it.pinned, updatable = update ?: it.updatable) }, templates, categoryOrder)
    }

    private fun editCategory(from: String?) {
        val field = JTextField(from?.let(::outlineCategory).orEmpty()).apply {
            name = "outline.category.name"
            preferredSize = Dimension(320, 36)
            putClientProperty("JTextField.placeholderText", "输入分类名称")
            selectAll()
        }
        val body = panel(8).apply {
            add(field, BorderLayout.NORTH)
            add(label(if (from in outlineCategories(emptyList())) "条目和模板将迁入新分类，原系统分类保留。" else "例如：设定、伏笔、时间线", 12))
        }
        shelfDialog(this, if (from == null) "新增标签" else "编辑标签名称", body, if (from == null) "添加" else "保存", field) {
            val key = outlineCategoryKey(field.text.trim())
            require(key.isNotEmpty() && key.length <= 4096 && key != "全部") { "请填写有效的分类名称。" }
            require(categories.none { it.equals(key, true) || outlineCategory(it).equals(key, true) }) { "分类名称已存在。" }
            changeCategory(from, key)
        }
    }

    /** Creating, moving or removing a category never separates its field template from the draft. */
    internal fun changeCategory(from: String?, to: String?) {
        require(from == null || from in categories) { "分类已变化，请重试。" }
        require(to == null || to !in categories) { "分类名称已存在。" }
        val updated = templates.toMutableMap()
        val old = from?.let { updated.remove(it) }
        if (to != null) updated[to] = old ?: OutlineTemplate(defaultOutlineNames(from ?: to))
        val next = when {
            from == null -> items
            to == null -> items.filterNot { it.category == from }
            else -> items.map { if (it.category == from) it.copy(category = to) else it }
        }
        val order = categoryOrder.mapNotNull { if (it == from && it !in outlineCategories(emptyList())) to else it }
        onChange(next, updated.toMap(), order)
        choose(to)
    }

    private fun JPopupMenu.action(text: String, enabled: Boolean = true, danger: Boolean = false, click: () -> Unit) {
        add(JMenuItem().apply {
            putClientProperty("html.disable", true)
            this.text = text.take(50)
            border = pad(8, 14, 8, 14)
            isEnabled = enabled
            if (danger) foreground = palette.danger
            addActionListener { click() }
        })
    }

    private companion object { const val PAGE_SIZE = 32 }
}
