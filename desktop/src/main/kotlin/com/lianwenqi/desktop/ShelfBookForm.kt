package com.lianwenqi.desktop

import com.lianwenqi.desktop.EditorUi.font
import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.pad
import com.lianwenqi.desktop.EditorUi.panel
import com.lianwenqi.sync.BookDraft
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Component
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.Graphics
import java.awt.GridLayout
import javax.swing.ButtonGroup
import javax.swing.JCheckBox
import javax.swing.JComboBox
import javax.swing.JComponent
import javax.swing.JFileChooser
import javax.swing.JList
import javax.swing.JPanel
import javax.swing.JTextArea
import javax.swing.JTextField
import javax.swing.JToggleButton
import javax.swing.ListCellRenderer
import javax.swing.filechooser.FileNameExtensionFilter

internal fun pickShelfImage(parent: Component, data: ShelfData): String? {
    val chooser = JFileChooser().apply {
        dialogTitle = "选择本地图片"
        fileFilter = FileNameExtensionFilter("图片 (PNG、JPEG、GIF、BMP)", "png", "jpg", "jpeg", "gif", "bmp")
    }
    if (chooser.showOpenDialog(dialogOwner(parent)) != JFileChooser.APPROVE_OPTION) return null
    return data.importImage(chooser.selectedFile.toPath())
}

private fun field(title: String, control: JComponent) = panel(5).apply {
    add(label(title, 13, palette.muted), BorderLayout.NORTH)
    add(control)
}

private fun inputField(hint: String, value: String = "") = JTextField(value).apply {
    font = font(14)
    putClientProperty("JTextField.placeholderText", hint)
    accessibleContext.accessibleName = hint
    preferredSize = Dimension(120, 35)
}

private fun notes(description: String, rows: Int, value: String = "") = JTextArea(value, rows, 0).apply {
    lineWrap = true
    wrapStyleWord = true
    font = font(14)
    border = pad(7, 9, 7, 9)
    caretPosition = 0
    accessibleContext.accessibleName = description
}

private fun <T> options() = JComboBox<T>().apply {
    renderer = ListCellRenderer { _: JList<out T>, value: T?, _, selected, _ ->
        label(value?.toString().orEmpty(), 13, if (selected) palette.link else palette.ink).apply {
            isOpaque = true
            background = if (selected) palette.soft else palette.card
            border = pad(4, 5, 4, 5)
        }
    }
    preferredSize = Dimension(120, 35)
    maximumRowCount = 8
}

internal fun addStyle(parent: Component, data: ShelfData, original: String? = null): String? {
    val name = inputField("文风名称")
    val prompt = notes("文风要求", 6)
    if (original != null) {
        name.text = original
        name.isEditable = false
        prompt.text = data.state.styles.getValue(original)
    }
    val body = panel(14).apply {
        preferredSize = Dimension(410, 236)
        add(field("名称", name), BorderLayout.NORTH)
        add(field("文风要求（使用本书 AI 助手时一并发送）", javax.swing.JScrollPane(prompt)))
    }
    var result: String? = null
    shelfDialog(parent, if (original == null) "新建文风档案" else "编辑文风档案", body, "保存", name) {
        val key = name.text.trim()
        val text = prompt.text.trim()
        require(key.isNotEmpty() && text.isNotEmpty()) { "请填写名称和文风要求" }
        require(original == key || key !in data.state.styles) { "已有同名文风，请换一个名称" }
        data.update { it.copy(styles = it.styles + (key to text)) }
        result = key
    }
    return result
}

private fun addModel(parent: Component, data: ShelfData): String? {
    val name = inputField("模型名称")
    val body = field("使用当前配置的接口，仅保存模型名称。", name)
    var result: String? = null
    shelfDialog(parent, "添加模型", body, "添加", name) {
        val key = name.text.trim()
        require(key.isNotBlank()) { "请填写模型名称" }
        data.update { it.copy(models = (it.models + key).distinct()) }
        result = key
    }
    return result
}

internal fun bookForm(parent: Component, data: ShelfData, images: ShelfImages, book: BookDraft?): BookDraft? {
    val source = book ?: BookDraft(title = "")
    var meta = book?.let { data.meta(it.id) } ?: ShelfMeta(groupId = data.state.groupFilter?.takeIf { id -> data.state.groups.any { it.id == id } })
    val title = inputField("请输入书籍名", source.title).apply { name = "book.title" }
    val intro = notes("本书简介", 3, source.intro).apply { name = "book.intro" }
    val volume = inputField("第%n卷", source.volumePrefix)
    val chapter = inputField("第%n章", source.chapterPrefix)
    val english = inputField("封面英文", meta.coverEnglish)
    val shortTitle = JCheckBox("封面只显示书名前四字", meta.coverTitleMode == 1).apply { isOpaque = false; font = font(12) }
    val cover = object : JComponent() {
        init { preferredSize = Dimension(220, 176) }
        override fun paintComponent(g: Graphics) {
            g.paintCover((width - 118) / 2, 6, 118, 162, title.text.ifBlank { "未命名" }, meta,
                images.get(data.imagePath(meta.coverPath), this))
        }
    }
    title.onEditorInput { cover.repaint() }
    english.onEditorInput { meta = meta.copy(coverEnglish = english.text); cover.repaint() }
    shortTitle.addActionListener { meta = meta.copy(coverTitleMode = if (shortTitle.isSelected) 1 else 0); cover.repaint() }
    val colors = flow(5, FlowLayout.CENTER).apply {
        val buttons = ButtonGroup()
        for (rgb in coverColors) {
            val swatch = object : JToggleButton() {
                override fun paintComponent(g: Graphics) = g.drawSmooth {
                    color = Color(rgb)
                    fillOval(3, 3, 18, 18)
                    if (isSelected) {
                        color = palette.link
                        stroke = java.awt.BasicStroke(1.6f)
                        drawOval(1, 1, 22, 22)
                    }
                }
            }.apply {
                isOpaque = false
                isBorderPainted = false
                isSelected = (meta.coverColor and 0xffffff) == rgb
                preferredSize = Dimension(24, 24)
                toolTipText = "封面配色 #%06X".format(rgb)
                accessibleContext.accessibleName = toolTipText
                addActionListener { meta = meta.copy(coverColor = Color(rgb).rgb, coverPath = null); cover.repaint() }
            }
            buttons.add(swatch); add(swatch)
        }
    }
    val glyphs = JPanel(GridLayout(2, 5, 4, 4)).apply {
        isOpaque = false
        val buttons = ButtonGroup()
        for (symbol in coverGlyphs) {
            val button = JToggleButton(symbol).apply {
                isSelected = symbol == meta.coverGlyph
                font = glyphFont(17, symbol)
                foreground = palette.link
                preferredSize = Dimension(34, 30)
                margin = java.awt.Insets(0, 0, 0, 0)
                putClientProperty("JButton.minimumWidth", 0)
                addActionListener { meta = meta.copy(coverGlyph = symbol, coverPath = null); cover.repaint() }
            }
            buttons.add(button); add(button)
        }
    }
    val design = SurfacePanel(12).apply {
        background = palette.page
        border = pad(9, 15, 13, 15)
        preferredSize = Dimension(248, 450)
        add(panel(6).apply {
            add(cover, BorderLayout.NORTH)
            add(flow(5, FlowLayout.CENTER).apply {
                add(shelfButton("上传封面", height = 32) {
                    shelfAction(cover) { pickShelfImage(cover, data)?.let { meta = meta.copy(coverPath = it); cover.repaint() } }
                })
                add(shelfButton("重置", tone = Tone.QUIET, height = 32) { meta = meta.copy(coverPath = null); cover.repaint() })
            })
        }, BorderLayout.NORTH)
        add(panel(10).apply {
            add(colors, BorderLayout.NORTH)
            add(glyphs)
            add(panel(4).apply {
                add(field("封面英文", english), BorderLayout.NORTH); add(shortTitle)
            }, BorderLayout.SOUTH)
        })
    }
    val group = options<GroupChoice>()
    fun loadGroups(id: String?) {
        group.removeAllItems(); group.addItem(GroupChoice(null, "不分组"))
        data.state.groups.forEach { group.addItem(GroupChoice(it.id, it.name)) }
        group.selectedIndex = (data.state.groups.indexOfFirst { it.id == id } + 1)
    }
    loadGroups(meta.groupId)
    val style = options<String>()
    val model = options<String>()
    fun loadChoices(box: JComboBox<String>, values: Collection<String>, selected: String) {
        box.removeAllItems(); box.addItem("不绑定")
        values.forEach { box.addItem(it) }
        box.selectedIndex = if (selected.isEmpty()) 0 else values.indexOf(selected) + 1
    }
    loadChoices(style, data.state.styles.keys, meta.style)
    loadChoices(model, data.state.models, meta.model)
    fun binding(box: JComboBox<*>, tip: String, onAdd: () -> Unit) = panel(4).apply {
        add(box); add(shelfButton("", Mark.ADD, tip = tip, height = 34, action = onAdd), BorderLayout.EAST)
    }
    val fields = panel(12).apply {
        add(field("书名", title), BorderLayout.NORTH)
        add(field("简介", javax.swing.JScrollPane(intro)))
        add(panel(10).apply {
            add(field("所属分组", binding(group, "新建分组") { createGroup(group, data)?.let { loadGroups(it) } }), BorderLayout.NORTH)
            add(JPanel(GridLayout(2, 1, 0, 10)).apply {
                add(field("文风绑定", binding(style, "新建文风档案") { addStyle(style, data)?.let { loadChoices(style, data.state.styles.keys, it) } }))
                add(field("绑定 AI", binding(model, "添加模型") { addModel(model, data)?.let { loadChoices(model, data.state.models, it) } }))
            })
            add(panel(5).apply {
                add(JPanel(GridLayout(1, 2, 12, 0)).apply { add(field("卷名前缀", volume)); add(field("章节前缀", chapter)) })
                add(label("%n 为阿拉伯数字，%N 为中文数字。", 12), BorderLayout.SOUTH)
            }, BorderLayout.SOUTH)
        }, BorderLayout.SOUTH)
    }
    val content = panel(22).apply {
        preferredSize = Dimension(638, 470)
        add(design, BorderLayout.WEST)
        add(fields)
    }
    val scroll = EditorUi.scroll(content).apply {
        horizontalScrollBarPolicy = javax.swing.JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED
        preferredSize = Dimension(658, 470)
    }
    val notesButton = book?.let { existing ->
        shelfButton("卷梗概与大纲模板", Mark.BOOK, Tone.QUIET) {
            editShelfNotes(title, existing, meta)?.let { meta = it }
        }
    }
    var result: BookDraft? = null
    shelfDialog(parent, if (book == null) "添加书籍" else "编辑书籍", scroll,
        if (book == null) "创建书籍" else "保存修改", title, extra = notesButton) {
        val updated = source.copy(title = title.text.trim(), intro = intro.text, volumePrefix = volume.text.ifBlank { "第%n卷" },
            chapterPrefix = chapter.text.ifBlank { "第%n章" })
        val options = meta.copy(groupId = (group.selectedItem as GroupChoice).id,
            style = if (style.selectedIndex == 0) "" else style.selectedItem.toString(),
            model = if (model.selectedIndex == 0) "" else model.selectedItem.toString())
        result = data.createOrEdit(updated, options, book)
    }
    return result
}
