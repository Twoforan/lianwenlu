package com.lianwenqi.desktop

import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.newId
import java.awt.*
import javax.swing.*

internal fun AssistantBookData.modelBinding(profiles: List<AssistantModelProfile>, fallback: String, body: Boolean = false): String {
    val id = if (body) contentModelId.ifBlank { taskModelId } else taskModelId
    if (id.isEmpty()) return fallback
    return profiles.singleOrNull { it.id == id }?.bindingName ?: error("自动化模型已移除，请在自动化设置中重新选择。")
}

internal fun editAgentSettings(parent: Component, initial: AssistantBookData, models: List<AssistantModelProfile>,
                               manage: (Component) -> List<AssistantModelProfile>, save: (AssistantBookData) -> Unit) {
    var profiles = models
    val colors = parent.studioColorsResolved()
    val fields = StudioStack(10, Insets(0, 0, 0, 10))
    fun label(text: String) = EditorUi.label(text, 14, colors.ink, true)
    fun model(title: String, current: String, fallback: String): JComboBox<String> {
        fields.add(label(title))
        val ids = listOf("") + profiles.map { it.id }
        return JComboBox((listOf(fallback) + profiles.map { it.bindingName }).toTypedArray()).apply {
            name = title
            selectedIndex = ids.indexOf(current)
            if (selectedIndex < 0) toolTipText = "已移除，请重新选择"
            preferredSize = Dimension(240, 34)
            fields.add(this)
        }
    }
    val task = model("任务模型", initial.taskModelId, "跟随书籍或默认模型")
    val body = model("生成正文模型", initial.contentModelId, "跟随任务模型")
    fields.add(StudioTextBlock("任务模型负责规划、对话和梗概。生成章节正文时可单独指定模型。", StudioFonts.sans(13f), colors.dim, 20f))
    fields.add(StudioHLine())
    val rules = StudioStack(10)
    val hint = StudioTextBlock("还没有规则。可以添加叙事视角、人物称呼或语言风格等要求，勾选启用后保存。", StudioFonts.sans(13f), colors.dim, 21f)
    data class Rule(val id: String, val title: JTextField, val enabled: JCheckBox, val text: JTextArea)
    val rows = mutableListOf<Rule>()
    fun addRule(id: String, text: String) {
        val title = EditorUi.input("规则名称").apply {
            this.text = initial.ruleNames[id].orEmpty()
            putClientProperty("JTextField.placeholderText", "规则名称（可选）")
        }
        val enabled = JCheckBox("启用", id in initial.rules && id !in initial.disabledRules).apply { isOpaque = false }
        val input = EditorUi.area("规则内容", 3).apply { this.text = text; caretPosition = 0 }
        val row = Rule(id, title, enabled, input)
        val card = StudioStack(6)
        card.add(JPanel(BorderLayout(8, 0)).apply {
            isOpaque = false
            add(title); add(enabled, BorderLayout.WEST)
            add(studioIconButton("trash", "移除规则，保存后生效") {
                rows.remove(row); rules.remove(card); hint.isVisible = rows.isEmpty(); rules.revalidate(); rules.repaint()
            }, BorderLayout.EAST)
        })
        card.add(EditorUi.scroll(input).apply { preferredSize = Dimension(350, 76) })
        hint.isVisible = false
        rows.add(row); rules.add(card); rules.revalidate(); rules.repaint()
        if (id !in initial.rules) SwingUtilities.invokeLater {
            input.requestFocusInWindow()
            card.scrollRectToVisible(Rectangle(0, 0, card.width, card.height))
        }
    }
    fields.add(JPanel(BorderLayout()).apply {
        isOpaque = false
        add(label("规则偏好 · 所有自动化会话"))
        add(StudioButton("添加规则", "plus", height = 32, kind = StudioButtonKind.TINT) {
            addRule(newId(), "")
        }, BorderLayout.EAST)
    })
    fields.add(hint)
    fields.add(rules)
    initial.rules.forEach(::addRule)
    fun JComboBox<String>.id(): String {
        require(selectedIndex >= 0) { "请重新选择$name" }
        return profiles.getOrNull(selectedIndex - 1)?.id.orEmpty()
    }
    showStudioSheet(parent, "自动化设置", 570, "保存", onOk = {
        val valid = rows.filter { it.text.text.isNotBlank() }
        require(valid.size <= 100 && valid.all { it.title.text.length <= 60 && it.text.text.length <= 4000 }) {
            "最多 100 条规则，每条名称限 60 字，内容限 4000 字。"
        }
        require(rows.none { it.text.text.isBlank() && (it.id in initial.rules || it.title.text.isNotBlank()) }) { "请填写规则内容或移除空规则。" }
        save(initial.copy(taskModelId = task.id(), contentModelId = body.id(),
            rules = valid.associate { it.id to it.text.text.trim() },
            ruleNames = valid.associate { it.id to it.title.text.trim() },
            disabledRules = valid.filterNot { it.enabled.isSelected }.mapTo(mutableSetOf()) { it.id }))
    }) {
        JPanel(BorderLayout(0, 8)).apply {
            isOpaque = false
            add(StudioScroll.wrap(fields).apply { preferredSize = Dimension(480, 400) })
            add(StudioButton("管理模型", "settings", kind = StudioButtonKind.OUTLINE) {
                shelfAction(this) {
                    val selected = listOf(task, body).associateWith { box ->
                        profiles.getOrNull(box.selectedIndex - 1)?.id.orEmpty()
                    }
                    profiles = manage(this)
                    selected.forEach { (box, id) ->
                        val names = listOf(box.getItemAt(0)) + profiles.map { it.bindingName }
                        box.model = DefaultComboBoxModel(names.toTypedArray())
                        box.selectedIndex = (listOf("") + profiles.map { it.id }).indexOf(id)
                    }
                }
            }, BorderLayout.SOUTH)
        }
    }
}

internal data class AgentMaterial(val key: String, val label: String, val text: String)
internal fun agentMaterials(book: BookDraft?, meta: ShelfMeta, selection: AssistantContext,
                            histories: List<AssistantSession>): List<AgentMaterial> = buildList {
    book?.volumes?.filter { it.id in selection.volumeSummaries }?.forEach {
        add(AgentMaterial("v/${it.id}", "卷梗概 · ${it.title}", meta.volumeSummaries[it.id].orEmpty()))
    }
    book?.chapters?.forEach {
        if (it.id in selection.summaries) add(AgentMaterial("s/${it.id}", "章节梗概 · ${it.title}", it.summary))
        if (it.id in selection.contents) add(AgentMaterial("c/${it.id}", "章节正文 · ${it.title}", it.content))
    }
    book?.outlines?.filter { it.id in selection.outlines }?.forEach {
        add(AgentMaterial("o/${it.id}", "${outlineCategory(it.category)} · ${it.title}", it.content))
    }
    histories.forEach { item ->
        add(AgentMaterial("h/${item.id}", "历史会话 · ${item.title}", item.turns.joinToString("\n\n") {
            "用户\n${it.prompt}\n助手\n${it.reply}"
        }))
    }
}

internal fun AssistantContext.without(keys: Set<String>) = copy(
    summaries = summaries.filterNotTo(mutableSetOf()) { "s/$it" in keys },
    contents = contents.filterNotTo(mutableSetOf()) { "c/$it" in keys },
    outlines = outlines.filterNotTo(mutableSetOf()) { "o/$it" in keys },
    volumeSummaries = volumeSummaries.filterNotTo(mutableSetOf()) { "v/$it" in keys }
)

internal fun editAgentMaterials(parent: Component, session: AssistantSession, available: List<AgentMaterial>,
                                save: (Set<String>, Set<String>) -> Unit) {
    val colors = parent.studioColorsResolved()
    val rows = StudioStack(6, Insets(0, 0, 0, 8))
    val modes = mutableMapOf<String, JComboBox<String>>()
    val preview = EditorUi.area("全文预览", 6).apply {
        isEditable = false
        background = colors.note
        border = BorderFactory.createEmptyBorder(8, 10, 8, 10)
    }
    val previewTitle = EditorUi.label("全文预览", 13, colors.ink, true)
    fun showPreview(entry: AgentMaterial) {
        previewTitle.text = "全文预览 · " + entry.label
        preview.text = entry.text.ifBlank { "此项暂无内容" }
        preview.caretPosition = 0
    }
    val options = listOf("加入上下文", "仅登记", "移除")
    val sorted = available.sortedBy { it.key.startsWith("h/") && it.key.drop(2) !in session.historyIds }
    val heading = EditorUi.label("", 13, colors.dim)
    fun updateCount() {
        val count = modes.values.count { it.selectedIndex != 2 }
        heading.text = "已选 $count 项 · 仅登记的资料不会自动发送"
    }
    var history = false
    for (entry in sorted) {
        val past = entry.key.startsWith("h/")
        if (past && !history) {
            rows.add(EditorUi.label("历史自动化会话", 14, colors.ink, true))
            history = true
        }
        val mode = JComboBox((if (past) options.take(2) + "不选" else options).toTypedArray()).apply {
            name = entry.key
            selectedIndex = when {
                past && entry.key.drop(2) !in session.historyIds -> 2
                entry.key in session.referenceOnly -> 1
                else -> 0
            }
            addActionListener { updateCount() }
        }
        modes[entry.key] = mode
        rows.add(JPanel(BorderLayout(10, 0)).apply {
            isOpaque = false
            add(StudioButton(entry.label, "file", alignLeft = true, ellipsize = true, kind = StudioButtonKind.OUTLINE) {
                showPreview(entry)
            })
            add(mode, BorderLayout.EAST)
        })
    }
    updateCount()
    if (sorted.isEmpty()) rows.add(EditorUi.label("暂无资料，请在上下文或大纲页选择书籍资料。"))
    sorted.firstOrNull()?.let(::showPreview)
    showStudioSheet(parent, "已选资料", 640, "保存", onOk = {
        save(modes.filterValues { it.selectedIndex == 2 }.keys, modes.filterValues { it.selectedIndex == 1 }.keys)
    }) {
        JPanel(BorderLayout(0, 10)).apply {
            isOpaque = false
            add(heading, BorderLayout.NORTH)
            add(JPanel(GridLayout(2, 1, 0, 10)).apply {
                isOpaque = false
                add(StudioScroll.wrap(rows))
                if (sorted.isNotEmpty()) add(JPanel(BorderLayout(0, 6)).apply {
                    isOpaque = false
                    add(previewTitle, BorderLayout.NORTH)
                    add(EditorUi.scroll(preview))
                })
                preferredSize = Dimension(540, if (sorted.isEmpty()) 110 else 420)
            })
        }
    }
}
