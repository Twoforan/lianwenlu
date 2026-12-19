package com.lianwenqi.desktop

import com.lianwenqi.sync.BookDraft
import java.awt.*
import javax.swing.*
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener

internal fun javax.swing.text.JTextComponent.onChatChange(action: () -> Unit) {
    document.addDocumentListener(object : DocumentListener {
        override fun changedUpdate(e: DocumentEvent) = action()
        override fun insertUpdate(e: DocumentEvent) = action()
        override fun removeUpdate(e: DocumentEvent) = action()
    })
}

internal class ChatText(value: String, color: Color, size: Float) : JTextArea(value), WidthAware {
    init {
        isEditable = false
        lineWrap = true
        wrapStyleWord = true
        isOpaque = false
        foreground = color
        font = StudioFonts.sans(size)
        border = BorderFactory.createEmptyBorder()
        caretPosition = 0
        (caret as? javax.swing.text.DefaultCaret)?.updatePolicy = javax.swing.text.DefaultCaret.NEVER_UPDATE
        componentPopupMenu = JPopupMenu().apply {
            add(JMenuItem("复制选中内容").apply { addActionListener { this@ChatText.copy() } })
            add(JMenuItem("全选").apply { addActionListener { this@ChatText.selectAll() } })
        }
    }
    fun update(value: String) {
        if (value.startsWith(text)) append(value.substring(document.length)) else text = value
    }
    override fun heightFor(width: Int): Int {
        val root = getUI().getRootView(this)
        root.setSize(width.coerceAtLeast(1).toFloat(), Float.MAX_VALUE)
        return kotlin.math.ceil(root.getPreferredSpan(javax.swing.text.View.Y_AXIS)).toInt() + 4
    }
}

internal fun selectChatBook(parent: Component, library: Library, create: () -> BookDraft?, title: String,
                            allowNone: Boolean = true, choose: (BookDraft?) -> Unit) {
    val data = library.shelfData
    val groups = data.state.groups
    val group = JComboBox((listOf("全部分组", "未分组") + groups.map { it.name }).toTypedArray())
    val search = EditorUi.input("搜索书名")
    val list = JList<String>().apply { selectionMode = ListSelectionModel.SINGLE_SELECTION; fixedCellHeight = 35 }
    var choices = emptyList<BookDraft>()
    fun filter() {
        choices = library.shelf().filter {
            val id = data.meta(it.id).groupId
            it.title.contains(search.text.trim(), true) && when (group.selectedIndex) {
                0 -> true
                1 -> id == null
                else -> id == groups[group.selectedIndex - 2].id
            }
        }
        list.setListData(choices.map { "  " + it.title }.toTypedArray())
        if (choices.isNotEmpty()) list.selectedIndex = 0
    }
    group.addActionListener { filter() }
    search.onChatChange { filter() }
    filter()
    val panel = EditorUi.panel(8).apply {
        preferredSize = Dimension(420, 340)
        add(EditorUi.panel(6).apply { add(group, BorderLayout.WEST); add(search) }, BorderLayout.NORTH)
        add(EditorUi.scroll(list))
    }
    val options = listOfNotNull("选择", "新建书籍", if (allowNone) "不绑定" else null, "取消").toTypedArray()
    when (options.getOrNull(JOptionPane.showOptionDialog(dialogOwner(parent), panel, title, JOptionPane.DEFAULT_OPTION,
        JOptionPane.PLAIN_MESSAGE, null, options, options.first()))) {
        "选择" -> choices.getOrNull(list.selectedIndex)?.let(choose)
        "不绑定" -> choose(null)
        "新建书籍" -> create()?.let(choose)
    }
}

internal fun previewProposals(parent: Component, library: Library, initial: BookDraft?, items: List<ChatProposal>,
                              create: () -> BookDraft?, fixedTarget: Boolean = false,
                              policy: AgentWritePolicy? = null, written: (List<Int>) -> Unit = {},
                              done: (BookDraft) -> Unit) {
    if (items.isEmpty()) return
    var book = initial
    val rows = items
    while (true) {
        val target = book
        val panel = StudioStack(10, Insets(10, 12, 10, 12))
        val checks = mutableListOf<JCheckBox>()
        val edits = rows.map { row ->
            val overwrite = target?.let(row::matches) == true
            val selected = when (policy) {
                null -> !overwrite
                AgentWritePolicy.ASK_EVERY_TIME -> false
                else -> target != null && row.generalWrite(target)
            }
            val check = JCheckBox(row.label + if (overwrite) "   将覆盖同名内容" else "", selected).apply {
                if (overwrite) foreground = Color(200, 73, 66)
                putClientProperty("html.disable", true)
            }
            checks += check
            panel.add(check)
            val outline = if (row.kind == OUTLINES) EditorOutlineFields(com.lianwenqi.sync.DraftOutline(
                title = row.title, content = row.text)) else null
            val input = EditorUi.area("内容", 4).apply {
                text = outline?.fields?.joinToString("\n") { it.first + "：" + it.second.replace("\n", "\\n") } ?: row.text
                caretPosition = 0
            }
            panel.add(EditorUi.scroll(input).apply { preferredSize = Dimension(490, 104) })
            input
        }
        val view = EditorUi.panel(8).apply {
            preferredSize = Dimension(540, 390)
            add(EditorUi.label("目标书籍  " + (target?.title ?: "请选择书籍") + "    ·    " + rows.size + " 项"), BorderLayout.NORTH)
            add(EditorUi.scroll(panel))
            add(EditorUi.label("只写入勾选内容。大纲每行填写一个“字段：内容”，未勾选项保持原样。", 12), BorderLayout.SOUTH)
        }
        val options = if (fixedTarget) arrayOf("确认写入", "取消") else arrayOf("确认写入", "选择书籍", "取消")
        val choice = JOptionPane.showOptionDialog(SwingUtilities.getWindowAncestor(parent) ?: parent, view,
            policy?.let { "写入确认 · ${it.title}" } ?: "导入预览", JOptionPane.DEFAULT_OPTION,
            JOptionPane.PLAIN_MESSAGE, null, options, "取消")
        if (choice !in 0..1 || fixedTarget && choice == 1) return

        if (choice == 1 || target == null) {
            selectChatBook(parent, library, create, "选择写入目标", false) { book = it }
            continue
        }
        val selected = rows.indices.filter { checks[it].isSelected }
        if (selected.isEmpty()) { JOptionPane.showMessageDialog(dialogOwner(parent), "请先勾选要写入的内容。"); continue }
        shelfAction(parent) {
            val changed = rows.mapIndexedNotNull { i, row ->
                if (!checks[i].isSelected) return@mapIndexedNotNull null
                val raw = edits[i].text
                if (row.kind != OUTLINES) return@mapIndexedNotNull row.copy(text = raw)
                val fields = EditorOutlineFields(com.lianwenqi.sync.DraftOutline(title = row.title, content = row.text))
                val values = raw.lines().filter { it.isNotBlank() }.map { line ->
                    require(line.indexOf('：') > 0) { "大纲字段请使用“字段：内容”格式。" }
                    line.substringBefore('：') to line.substringAfter('：').replace("\\n", "\n")
                }
                require(values.isNotEmpty()) { "大纲至少保留一个字段。" }
                row.copy(text = fields.encode(row.title, values))
            }
            val next = target.withProposals(changed)
            library.save(next, target)
            written(selected)
            done(next)
        }
        return
    }
}

internal data class HistoryEntry(val owner: String?, val session: AssistantSession, val book: String, val group: String?)

internal class ChatHistory(private val activate: (HistoryEntry) -> Unit,
                           private val menu: (HistoryEntry, Component) -> Unit) : JPanel(BorderLayout(0, 10)) {
    private val query = EditorUi.input("搜索会话或正文").apply { name = "chat.search"
        putClientProperty("JTextField.placeholderText", "搜索标题或对话内容") }
    private val filter = JComboBox<String>()
    private val rows = StudioStack(4)
    private var items = emptyList<HistoryEntry>()
    private var options = emptyList<Pair<String, (HistoryEntry) -> Boolean>>()
    private var selected = ""
    init {
        preferredSize = Dimension(238, 100)
        border = BorderFactory.createEmptyBorder(18, 12, 10, 12)
        add(StudioStack(10).apply {
            add(EditorUi.label("会话记录", 16, palette.ink, true))
            add(query); add(filter)
        }, BorderLayout.NORTH)
        add(StudioScroll.wrap(rows, sidebarColors().side))
        query.onChatChange { drawRows() }
        filter.addActionListener { drawRows() }
    }
    fun refresh(entries: List<HistoryEntry>, data: ShelfData, active: String) {
        selected = active
        items = entries.sortedByDescending { it.session.turns.lastOrNull()?.created ?: Long.MAX_VALUE }
        val previous = filter.selectedItem
        options = buildList {
            add("全部会话" to { true })
            add("未绑定书籍" to { it.owner == null })
            data.state.groups.forEach { group -> add("分组 · " + group.name to { it.group == group.id }) }
            items.distinctBy { it.owner }.filter { it.owner != null }.forEach { entry ->
                add("书籍 · " + entry.book to { it.owner == entry.owner })
            }
        }
        val labels = options.map { it.first }
        filter.model = DefaultComboBoxModel(labels.toTypedArray())
        if (previous in labels) filter.selectedItem = previous
        background = sidebarColors().side
        drawRows()
    }
    private fun drawRows() {
        val match = options.getOrNull(filter.selectedIndex)?.second ?: return
        val key = query.text.trim()
        rows.removeAll()
        for (entry in items) {
            val item = entry.session
            if (!match(entry) || !(item.title.contains(key, true) || entry.book.contains(key, true) ||
                    item.turns.any { it.prompt.contains(key, true) || it.reply.contains(key, true) })) continue
            val current = item.id == selected
            val colors = sidebarColors()
            val row = object : JPanel(BorderLayout(2, 0)) {
                override fun paintComponent(g: Graphics) {
                    if (current) g.drawSmooth {
                        color = colors.soft
                        fillRoundRect(1, 1, width - 2, height - 2, 16, 16)
                    }
                }
            }.apply {
                isOpaque = false
                border = BorderFactory.createEmptyBorder(3, 3, 6, 4)
                add(StudioButton(item.title, kind = StudioButtonKind.QUIET,
                    baseForeground = if (current) colors.accent else colors.text, bold = current,
                    height = 34, fontSizePx = 13f, alignLeft = true, ellipsize = true) { activate(entry) }.apply {
                    name = "chat.session." + item.id
                    isRequestFocusEnabled = false
                    toolTipText = item.title
                })
                add(studioIconButton("more", "会话操作", 28, 16) { menu(entry, this) }, BorderLayout.EAST)
                add(EditorUi.label("  " + entry.book + "  ·  " + item.turns.size + " 轮", 12, sidebarColors().dim), BorderLayout.SOUTH)
            }
            rows.add(row)
        }
        if (rows.componentCount == 0) rows.add(EditorUi.label("没有匹配的会话"))
        rows.revalidate(); rows.repaint()
    }
}
