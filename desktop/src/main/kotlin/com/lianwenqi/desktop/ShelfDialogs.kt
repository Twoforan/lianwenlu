package com.lianwenqi.desktop

import com.lianwenqi.desktop.EditorUi.font
import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.pad
import com.lianwenqi.desktop.EditorUi.panel
import com.lianwenqi.sync.BookDraft
import java.awt.BorderLayout
import java.awt.Component
import java.awt.Dialog
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.GridLayout
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.BorderFactory
import javax.swing.DefaultListCellRenderer
import javax.swing.JButton
import javax.swing.JCheckBox
import javax.swing.JComboBox
import javax.swing.JComponent
import javax.swing.JDialog
import javax.swing.JList
import javax.swing.JOptionPane
import javax.swing.JPanel
import javax.swing.JTextField
import javax.swing.ListSelectionModel
import javax.swing.SwingUtilities
import javax.swing.WindowConstants

internal fun shelfAction(parent: Component, block: () -> Unit) {
    try { block() } catch (e: Exception) {
        JOptionPane.showMessageDialog(dialogOwner(parent), e.message ?: "操作失败，请检查书库后重试。", "炼文炉", JOptionPane.WARNING_MESSAGE)
    }
}

internal fun dialogOwner(component: Component): Component =
    component as? java.awt.Window ?: SwingUtilities.getWindowAncestor(component)
    ?: java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow ?: component

internal fun shelfDialog(
    parent: Component?, title: String, content: JComponent, confirm: String,
    focus: JComponent? = null, danger: Boolean = false, extra: JComponent? = null,
    beforeAccept: () -> Boolean = { true }, accept: () -> Unit
) {
    val owner = parent?.let(::dialogOwner) as? java.awt.Window
    val dialog = JDialog(owner, title, Dialog.ModalityType.APPLICATION_MODAL)
    val ok = shelfButton(confirm, tone = if (danger) Tone.DANGER else Tone.PRIMARY, height = 38) {
        shelfAction(content) {
            if (beforeAccept()) {
                accept()
                dialog.dispose()
            }
        }
    }
    val cancel = shelfButton("取消", height = 38) { dialog.dispose() }
    dialog.defaultCloseOperation = WindowConstants.DISPOSE_ON_CLOSE
    dialog.contentPane = panel(18).apply {
        isOpaque = true
        background = palette.card
        border = pad(21, 24, 18, 24)
        add(label(title, 21, palette.ink, true), BorderLayout.NORTH)
        add(content)
        add(panel(8).apply {
            extra?.let { add(it, BorderLayout.WEST) }
            add(flow(6, FlowLayout.RIGHT).apply { add(cancel); add(ok) }, BorderLayout.EAST)
        }, BorderLayout.SOUTH)
        editorShortcut("ESCAPE") { dialog.dispose() }
    }
    dialog.rootPane.defaultButton = if (danger) cancel else ok
    dialog.pack()
    val screen = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
    dialog.setSize(dialog.width.coerceAtMost(screen.width), dialog.height.coerceAtMost(screen.height))
    dialog.setLocationRelativeTo(owner ?: parent)
    SwingUtilities.invokeLater { (focus ?: dialog.rootPane.defaultButton)?.requestFocusInWindow() }
    dialog.isVisible = true
}

internal data class GroupChoice(val id: String?, val name: String) {
    override fun toString() = name
}

internal fun createGroup(parent: Component, data: ShelfData): String? {
    val field = JTextField(22).apply { putClientProperty("JTextField.placeholderText", "分组名称") }
    var result: String? = null
    shelfDialog(parent, "创建分组", field, "创建", field) { result = data.addGroup(field.text.trim()) }
    return result
}

private fun groupList() = JList<GroupChoice>().apply {
    fixedCellHeight = 42
    selectionMode = ListSelectionModel.SINGLE_SELECTION
    background = palette.page
    selectionBackground = palette.soft
    selectionForeground = palette.link
    cellRenderer = object : DefaultListCellRenderer() {
        override fun getListCellRendererComponent(list: JList<*>?, value: Any?, index: Int, selected: Boolean, focus: Boolean): Component {
            putClientProperty("html.disable", true)
            super.getListCellRendererComponent(list, value, index, selected, focus)
            border = pad(0, 12, 0, 12)
            font = font(14, selected)
            return this
        }
    }
    addMouseListener(object : MouseAdapter() {
        override fun mouseClicked(e: MouseEvent) {
            if (e.clickCount == 2 && selectedIndex >= 0 && getCellBounds(selectedIndex, selectedIndex).contains(e.point)) {
                rootPane.defaultButton?.doClick(0)
            }
        }
    })
}

internal fun chooseGroup(parent: Component, data: ShelfData, title: String, initial: String?, allowAll: Boolean = false): GroupChoice? {
    val list = groupList()
    fun reload(select: String?) {
        val choices = buildList {
            if (allowAll) add(GroupChoice(null, "全部分组"))
            add(GroupChoice(if (allowAll) SHELF_UNGROUPED else null, "未分组"))
            data.state.groups.forEach { add(GroupChoice(it.id, it.name)) }
        }
        list.setListData(choices.toTypedArray())
        list.selectedIndex = choices.indexOfFirst { it.id == select }.coerceAtLeast(0)
        list.ensureIndexIsVisible(list.selectedIndex)
    }
    reload(initial)
    val add = shelfButton("创建分组", Mark.ADD, Tone.QUIET) { createGroup(list, data)?.let { reload(it) } }
    val body = EditorUi.scroll(list).apply { preferredSize = Dimension(362, (list.model.size * 42).coerceIn(126, 330)) }
    var result: GroupChoice? = null
    shelfDialog(parent, title, body, if (allowAll) "确定" else "移动", list, extra = add) {
        result = requireNotNull(list.selectedValue) { "请选择分组" }
    }
    return result
}

internal fun manageGroups(parent: Component, library: Library) {
    val data = library.shelfData
    val list = groupList()
    lateinit var delete: JButton
    fun reload(select: String?) {
        val groups = data.state.groups.map { g ->
            val n = library.shelf().count { data.meta(it.id).groupId == g.id }
            GroupChoice(g.id, "${g.name}     ·     $n 本")
        }
        list.setListData(groups.toTypedArray())
        list.selectedIndex = groups.indexOfFirst { it.id == select }
        list.ensureIndexIsVisible(list.selectedIndex)
        delete.isEnabled = list.selectedValue != null
    }
    delete = shelfButton("删除分组", Mark.TRASH, Tone.DANGER) {
        val id = list.selectedValue?.id ?: return@shelfButton
        val group = data.state.groups.firstOrNull { it.id == id } ?: return@shelfButton
        val count = library.shelf().count { data.meta(it.id).groupId == id }
        val note = if (count == 0) "该分组下没有书籍。" else "分组中的 $count 本书会移回「未分组」，书稿将保留。"
        if (confirmDeletion(list, "分组", "「${group.name}」", note)) shelfAction(list) {
            data.removeGroup(id)
            reload(null)
        }
    }
    list.addListSelectionListener { delete.isEnabled = list.selectedValue != null }
    reload(data.state.groupFilter)
    val create = shelfButton("创建分组", Mark.ADD) { createGroup(list, data)?.let { reload(it) } }
    val form = panel(10).apply {
        add(label("选择分组并确定，即可查看其中的书籍。"), BorderLayout.NORTH)
        add(EditorUi.scroll(list).apply { preferredSize = Dimension(390, 220) })
        add(panel().apply { add(create, BorderLayout.WEST); add(delete, BorderLayout.EAST) }, BorderLayout.SOUTH)
    }
    shelfDialog(parent, "分组管理", form, "确定", list) {
        list.selectedValue?.let { group -> data.update { it.copy(groupFilter = group.id) } }
    }
}

internal fun copyBook(parent: Component, data: ShelfData, book: BookDraft, selected: OutlineSource? = null): BookDraft? {
    val outline = JCheckBox("本书大纲　·　条目、分类和字段模板", true)
    val summaries = JCheckBox("复制梗概　·　章节梗概和本机卷梗概")
    val content = JCheckBox("章节正文　·　正文和目录结构")
    val choices = book.outlineSources(data.meta(book.id))
    require(selected == null || selected in choices) { "大纲版本已变化，请重新选择。" }
    val sources = JComboBox(choices.toTypedArray()).apply {
        name = "copy.outlineSource"
        selectedItem = selected ?: choices.first()
        preferredSize = Dimension(436, 34)
    }
    val range = label("", 12, palette.link)
    fun updateRange() {
        sources.isEnabled = outline.isSelected
        val version = (sources.selectedItem as OutlineSource).version
        val through = version?.takeIf { outline.isSelected && it.volumeId != null }
        val unavailable = through != null && runCatching { through.copyRange(book) }.isFailure
        for (check in listOf(content, summaries)) {
            check.isEnabled = !unavailable
            if (unavailable) check.isSelected = false
        }
        range.text = when {
            unavailable -> "卷或章节已删除或移出范围，此版本仅能复制大纲。"
            through != null -> "正文和梗概取当前内容，仅含当时截至「${through.title.take(12)}」的 ${through.chapterIds.size} 章。"
            else -> "勾选正文或梗概会复制全书当前内容。"
        }
    }
    sources.addActionListener { updateRange() }
    outline.addActionListener { updateRange() }
    updateRange()
    val form = panel(10).apply {
        add(label("《${book.title.take(28)}》", 16, palette.ink, true), BorderLayout.NORTH)
        add(JPanel(GridLayout(5, 1, 0, 6)).apply {
            border = BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(palette.line), pad(14, 14, 14, 14))
            add(outline); add(sources); add(summaries); add(content); add(range)
        })
        add(label("保留书籍信息、分组与绑定，新书书名将自动添加序号。"), BorderLayout.SOUTH)
    }
    var result: BookDraft? = null
    shelfDialog(parent, "复制本书", form, "创建副本") {
        require(outline.isSelected || summaries.isSelected || content.isSelected) { "请至少选择一项复制内容" }
        result = data.duplicate(book, outline.isSelected, summaries.isSelected, content.isSelected, sources.selectedItem as OutlineSource)
    }
    return result
}

internal fun confirmDelete(parent: Component, targets: List<BookDraft>): Boolean {
    if (targets.isEmpty()) return false
    val name = if (targets.size == 1) "《${targets.single().title}》" else "已选的 ${targets.size} 本书"
    return confirmDeletion(parent, "书籍", name, "原稿将移入本机书库的 backups 文件夹，手机端不受影响。")
}
