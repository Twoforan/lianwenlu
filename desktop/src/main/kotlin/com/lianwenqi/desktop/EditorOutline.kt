package com.lianwenqi.desktop

import com.lianwenqi.desktop.EditorUi.area
import com.lianwenqi.desktop.EditorUi.font
import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.pad
import com.lianwenqi.desktop.EditorUi.panel
import com.lianwenqi.desktop.EditorUi.scroll
import com.lianwenqi.sync.DraftOutline
import java.awt.BorderLayout
import java.awt.Component
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.GridLayout
import javax.swing.JCheckBox
import javax.swing.JComboBox
import javax.swing.JComponent
import javax.swing.JOptionPane
import javax.swing.JPanel
import javax.swing.JScrollPane
import javax.swing.JTextArea
import javax.swing.JTextField
import javax.swing.SwingUtilities
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val HEAD = "显示标签"
private val categories = mapOf("STORY" to "故事大纲", "CHARACTER" to "人设", "WORLD" to "世界观", "INSPIRATION" to "灵感库")
internal fun outlineCategory(key: String) = categories[key] ?: key
internal fun outlineCategoryKey(label: String): String =
    categories.entries.find { it.value == label || it.key.equals(label, ignoreCase = true) }?.key ?: label
internal fun outlineCategories(extra: Collection<String>) = (categories.keys + extra).distinct()
internal fun defaultOutlineNames(key: String): List<String> = when (key) {
    "STORY" -> listOf("梗概")
    "CHARACTER" -> listOf("性别", "身份", "经历")
    "WORLD" -> listOf("类型", "描述")
    else -> listOf("内容")
}

/** Preserve field order and unknown keys. A malformed JSON-looking note is still editable as plain text. */
internal class EditorOutlineFields(source: DraftOutline) {
    private val original = source.content
    private val objects = if (!original.trimStart().startsWith('[')) null else runCatching {
        (Json.parseToJsonElement(original) as JsonArray).map { element ->
            val obj = element as JsonObject
            require("n" in obj || "v" in obj)
            require(listOfNotNull(obj["n"], obj["v"]).all { it is JsonPrimitive && it.isString })
            obj
        }
    }.getOrNull()
    private val head = objects?.indexOfFirst { it.string("n") == HEAD } ?: -1
    val title = objects?.getOrNull(if (head >= 0) head else 0)?.string("v")?.trim()
        ?.takeUnless { it.isBlank() || it == "..." || it == "…" } ?: source.title
    private val old = objects?.filterIndexed { index, _ -> index != head }
    val fields = old?.map { it.string("n") to it.string("v") } ?: listOf("内容" to original)

    fun encode(name: String, rows: List<Pair<String, String>>): String {
        if (rows == fields && name == title) return original
        val unchanged = fields.withIndex().groupBy({ it.value }, { it.index }).mapValues { ArrayDeque(it.value) }
        val origins = rows.map { unchanged[it]?.removeFirstOrNull() }
        val used = origins.filterNotNull().toSet()
        return encode(name, rows, origins.mapIndexed { i, found -> found ?: i.takeIf { it in fields.indices && it !in used } })
    }

    /** Field names may repeat. Keep the actual source index through edits and confirmed removals. */
    internal fun encode(name: String, rows: List<Pair<String, String>>, origins: List<Int?>): String {
        if (rows == fields && name == title && origins.indices.all { origins[it] == it }) return original
        if (objects == null && rows.size == 1 && rows.first().first == "内容" && original.isNotEmpty()) {
            return rows.first().second
        }
        val body = rows.mapIndexed { index, (n, v) ->
            val previous = origins[index]?.let { old?.getOrNull(it) }
            if (previous != null && previous.string("n") == n && previous.string("v") == v) previous
            else field(previous, n, v)
        }.toMutableList()
        val previousHead = objects?.getOrNull(head)
        val heading = if (previousHead != null && name == title) previousHead else field(previousHead, HEAD, name)
        body.add(head.coerceIn(0, body.size), heading)
        return JsonArray(body).toString()
    }

    private fun JsonObject.string(key: String) = (get(key) as? JsonPrimitive)?.content.orEmpty()
    private fun field(old: JsonObject?, name: String, value: String) = JsonObject(
        old.orEmpty() + mapOf("n" to JsonPrimitive(name), "v" to JsonPrimitive(value))
    )
}

internal fun Component.editorDialog(heading: String, content: JComponent, confirm: () -> Unit) {
    while (JOptionPane.showOptionDialog(dialogOwner(this), content, heading, JOptionPane.OK_CANCEL_OPTION,
            JOptionPane.PLAIN_MESSAGE, null, arrayOf("保存", "取消"), "保存") == 0) {
        try {
            confirm()
            return
        } catch (invalid: IllegalArgumentException) {
            JOptionPane.showMessageDialog(dialogOwner(this), invalid.message, "请检查输入", JOptionPane.WARNING_MESSAGE)
        }
    }
}

internal fun Component.editOutline(
    source: DraftOutline, isNew: Boolean, templates: Map<String, OutlineTemplate>, save: (DraftOutline) -> Unit
) = editOutline(source, isNew, templates, saveTemplates = null, save = save)

internal fun Component.editOutline(
    source: DraftOutline, isNew: Boolean, templates: Map<String, OutlineTemplate>,
    saveTemplates: ((Map<String, OutlineTemplate>) -> Unit)?, extraCategories: Collection<String> = emptyList(),
    save: (DraftOutline) -> Unit
) {
    val form = OutlineForm(source, isNew, templates, saveTemplates, extraCategories)
    val heading = if (isNew) "新建大纲" else "编辑大纲"
    showDetailDialog(this, heading, "detail.outline", 560) { _, close ->
        DetailCard(close).apply {
            initialFocus = form.titleInput
            add(panel(12).apply {
                border = pad(16, 18, 12, 12)
                add(DetailBadge(Mark.BOOKMARK, 44, 22, palette.link, palette.soft), BorderLayout.WEST)
                add(panel(2).apply {
                    add(label(heading, 20, palette.ink, true), BorderLayout.NORTH)
                    add(label("大纲资料 · 显示标签将作为卡片标题", 12))
                })
                add(shelfButton("", Mark.CLOSE, Tone.QUIET, "关闭", 36, 18, close), BorderLayout.EAST)
            }, BorderLayout.NORTH)
            add(form.apply { border = pad(0, 18, 0, 18) })
            val submit = shelfButton("保存", Mark.CHEVRON, Tone.PRIMARY, height = 44) {
                shelfAction(form) { save(form.result()); close() }
            }.apply {
                horizontalTextPosition = javax.swing.SwingConstants.LEFT
                isEnabled = form.titleInput.text.isNotBlank()
            }
            form.titleInput.onEditorInput { submit.isEnabled = form.titleInput.text.isNotBlank() }
            defaultAction = submit
            add(JPanel(GridLayout(1, 2, 10, 0)).apply {
                isOpaque = false
                border = pad(14, 18, 16, 18)
                add(cancel); add(submit)
            }, BorderLayout.SOUTH)
        }
    }
}

/** Private working copy. Only the explicit template action persists independently of the entry. */
internal class OutlineForm(
    private val source: DraftOutline,
    private val isNew: Boolean,
    initialTemplates: Map<String, OutlineTemplate>,
    saveTemplates: ((Map<String, OutlineTemplate>) -> Unit)? = null,
    extraCategories: Collection<String> = emptyList()
) : JPanel(BorderLayout(0, 10)) {
    private val data = EditorOutlineFields(source)
    private var templates = initialTemplates
    private val keys = outlineCategories(templates.keys + extraCategories + source.category)
    private val category = JComboBox(keys.map(::outlineCategory).toTypedArray()).apply {
        name = "outline.category"
        isEditable = true
        maximumRowCount = 8
        selectedIndex = keys.indexOf(source.category)
        font = font(14)
        toolTipText = "选择现有分类或输入新名称"
    }
    val titleInput = lineInput("outline.title", HEAD, data.title, "输入列表中显示的标题")
    private val tag = lineInput("outline.tag", "标签", source.tag, "选填，用于检索和导出")
    private val pinned = JCheckBox("常驻化", source.pinned).apply { name = "outline.pinned"; isOpaque = false }
    private val updatable = JCheckBox("可更新", source.updatable).apply { name = "outline.updatable"; isOpaque = false }
    private val counter = label("", 12, palette.link, true)
    private val hint = label("选择分类时可自动带入模板。", 12)
    private val column = OutlineColumn()
    private val sheet = scroll(column).apply { name = "outline.fields" }
    private data class Row(val origin: Int?, val key: JTextField, val value: JTextArea)
    private val rows = mutableListOf<Row>()
    private var applied = emptyList<String>()
    private var manualFields = false

    init {
        name = "outline.form"
        isOpaque = false
        preferredSize = Dimension(512, 416)
        add(panel(8).apply {
            add(panel(6).apply {
                add(label("大纲信息", 14, palette.ink, true).apply {
                    icon = Mark.DOCUMENT.icon(17, palette.link)
                }, BorderLayout.WEST)
                add(flow(6, FlowLayout.RIGHT).apply {
                    add(counter); add(pinned); add(updatable)
                }, BorderLayout.EAST)
            }, BorderLayout.NORTH)
            add(fieldLabel("显示标签　·　必填", titleInput))
            add(JPanel(GridLayout(1, 2, 10, 0)).apply {
                isOpaque = false
                add(fieldLabel("分类　·　可直接输入", category))
                add(fieldLabel("标签", tag))
            }, BorderLayout.SOUTH)
        }, BorderLayout.NORTH)
        add(sheet)
        add(panel(6).apply {
            add(compactOutlineButton("添加字段", "outline.field.add", Tone.ACTIVE, Mark.ADD) {
                manualFields = true
                val row = addRow("", "", null)
                SwingUtilities.invokeLater {
                    sheet.verticalScrollBar.value = sheet.verticalScrollBar.maximum
                    row.key.requestFocusInWindow()
                }
            }, BorderLayout.WEST)
            if (saveTemplates != null) add(compactOutlineButton("保存当前表", "outline.template.save", Tone.NORMAL,
                Mark.CHECKLIST, "仅将当前字段名称保存为分类模板") {
                shelfAction(this@OutlineForm) {
                    val key = categoryKey()
                    val names = values().map { it.first }
                    require(names.isNotEmpty()) { "请先添加一个字段。" }
                    require(names.none { it.isBlank() || it == HEAD || '\n' in it }) { "模板中含有无效字段名。" }
                    val template = (templates[key] ?: OutlineTemplate()).copy(fields = names)
                    val next = templates + (key to template)
                    saveTemplates(next)
                    templates = next
                    hint.text = "已保存「${outlineCategory(key).take(18)}」字段模板"
                    if (keys.none { it == key } && (0 until category.itemCount).none { category.getItemAt(it) == outlineCategory(key) }) {
                        category.addItem(outlineCategory(key))
                    }
                }
            }, BorderLayout.EAST)
            add(hint)
        }, BorderLayout.SOUTH)
        if (isNew) {
            applyTemplate()
            category.addActionListener { applyTemplate() }
        } else {
            data.fields.forEachIndexed { i, (name, value) -> addRow(name, value, i) }
            hint.text = "可直接修改字段名和多行内容。"
        }
        changed()
    }

    private fun lineInput(id: String, description: String, value: String, placeholder: String) = JTextField(value).apply {
        name = id
        font = font(14)
        preferredSize = Dimension(120, 35)
        toolTipText = description
        accessibleContext.accessibleName = description
        putClientProperty("JTextField.placeholderText", placeholder)
    }

    private fun fieldLabel(text: String, input: JComponent) = panel(4).apply {
        add(label(text, 12), BorderLayout.NORTH)
        add(input)
    }

    private fun categoryKey(): String {
        val raw = category.editor.item?.toString().orEmpty().trim()
        val key = when {
            raw == outlineCategory(source.category) -> source.category
            else -> outlineCategoryKey(raw)
        }
        require(key.isNotBlank() && key.length <= 4096 && (key != "全部" || key == source.category)) { "请填写有效的大纲分类。" }
        return key
    }

    private fun applyTemplate() {
        // A combo action must never discard a manually added, removed, renamed or filled field.
        if (manualFields || rows.map { it.key.text } != applied || rows.any { it.value.text.isNotEmpty() }) {
            hint.text = "已保留当前输入的字段。"
            return
        }
        val key = runCatching { categoryKey() }.getOrNull() ?: return
        val names = templates[key]?.fields.orEmpty().filter { it != HEAD && it.isNotBlank() }.ifEmpty { defaultOutlineNames(key) }
        if (names == applied) return
        applied = names
        rows.clear()
        column.removeAll()
        names.forEach { addRow(it, "", null) }
        sheet.verticalScrollBar.value = 0
        hint.text = if (templates[key]?.fields.isNullOrEmpty()) "已带入默认字段。" else "已带入本书字段模板。"
    }

    private fun addRow(key: String, value: String, origin: Int?): Row {
        val title = lineInput("", "字段名", key, "输入字段名称")
        val text = area("字段内容", 3).apply {
            this.text = value
            border = pad(6, 8, 6, 8)
            caretPosition = 0
        }
        val row = Row(origin, title, text)
        val surface = SurfacePanel(6).apply {
            preferredSize = Dimension(300, 136)
            border = pad(8, 10, 10, 10)
            add(panel(5).apply {
                add(title)
                add(compactOutlineButton("", "", Tone.DANGER, Mark.TRASH, "删除字段") {
                    if (confirmDeletion(this@OutlineForm, "字段", title.text.ifBlank { "未命名字段" }.take(48),
                            "同时移除该字段的内容。保存条目后生效。")) {
                        removeRow(rows.indexOf(row))
                    }
                }, BorderLayout.EAST)
            }, BorderLayout.NORTH)
            add(JScrollPane(text))
        }
        rows.add(row)
        column.add(surface)
        nameRow(rows.lastIndex)
        changed()
        return row
    }

    private fun nameRow(index: Int) {
        val row = rows[index]
        row.key.name = "outline.field.name.$index"
        row.value.name = "outline.field.value.$index"
        val card = column.getComponent(index) as JPanel
        card.name = "outline.field.$index"
        val header = (card.layout as BorderLayout).getLayoutComponent(BorderLayout.NORTH) as JPanel
        (header.layout as BorderLayout).getLayoutComponent(BorderLayout.EAST).name = "outline.field.delete.$index"
    }

    internal fun removeRow(index: Int) {
        rows.removeAt(index)
        column.remove(index)
        for (i in index until rows.size) nameRow(i)
        manualFields = true
        changed()
    }

    private fun changed() {
        counter.text = "${rows.size + 1} 个字段"
        column.revalidate()
        column.repaint()
    }

    private fun values() = rows.map { row ->
        val old = row.origin?.let { data.fields[it].first }
        val name = if (old != null && row.key.text == old.replace('\n', ' ')) old else row.key.text.trim().also {
            require(it.isNotEmpty() && it != HEAD) { "请填写字段名，显示标签已单独设置。" }
        }
        name to row.value.text
    }

    fun result(): DraftOutline {
        val title = if (!isNew && titleInput.text == data.title.replace('\n', ' ')) data.title else titleInput.text.trim()
        require(title.isNotBlank()) { "请填写显示标签。" }
        val name = if (title == data.title && !isNew) source.title else title
        val currentTag = if (tag.text == source.tag.replace('\n', ' ')) source.tag else tag.text
        val content = data.encode(title, values(), rows.map { it.origin })
        require(name.length <= 4096 && currentTag.length <= 4096 && content.length <= 300_000) { "大纲标题、标签或内容过长。" }
        return source.copy(title = name, tag = currentTag, category = categoryKey(),
            pinned = pinned.isSelected, updatable = updatable.isSelected, content = content)
    }
}
