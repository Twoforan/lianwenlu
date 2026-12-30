package com.lianwenqi.desktop

import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.pad
import com.lianwenqi.desktop.EditorUi.panel
import com.lianwenqi.desktop.EditorUi.scroll
import java.awt.*
import java.awt.datatransfer.StringSelection
import javax.swing.*

internal class TemplateBrowser(private val settings: AiSettings, private val picking: Boolean = false, private val personas: Boolean = false) :
    JPanel(BorderLayout(12, 12)) {
    private val filter = JComboBox(TemplateType.entries.toTypedArray()).apply {
        selectedItem = if (personas) TemplateType.PERSONA else if (picking) TemplateType.MODEL else TemplateType.QUICK
    }
    private val type get() = filter.selectedItem as TemplateType
    private val query = searchBox("搜索标题或内容")
    private val list = settingsList<AiTemplate> { item, selected ->
        settingRow(item.title, item.content.take(80).replace('\n', ' '), selected)
    }
    val chosen get() = list.selectedValue
    private val preview = EditorUi.area("内容预览", 8, 15).apply { isEditable = false; border = pad(8, 8, 8, 8) }
    private val heading = label("", 17, palette.ink, true)
    private val info = label("", 12)
    private val count = label("")
    private val actions = flow(4)
    init {
        isOpaque = false
        add(panel(10).apply {
            if (!picking && !personas) add(filter, BorderLayout.WEST)
            add(query)
            if (!picking) add(shelfButton(if (personas) "添加档案" else "添加提示词", Mark.ADD, Tone.PRIMARY) { edit(null) }.apply {
                filter.addActionListener { text = if (type == TemplateType.PERSONA) "添加档案" else "添加提示词" }
            }, BorderLayout.EAST)
        }, BorderLayout.NORTH)
        add(settingsCard().apply {
            preferredSize = Dimension(235, 280)
            add(count, BorderLayout.NORTH)
            add(scroll(list))
        }, BorderLayout.WEST)
        add(settingsCard().apply {
            add(panel(5).apply { add(heading, BorderLayout.NORTH); add(info) }, BorderLayout.NORTH)
            add(scroll(preview))
            if (!picking) add(actions, BorderLayout.SOUTH)
        })
        filter.addActionListener { query.text = ""; refresh() }
        query.onEditorInput { refresh() }
        list.addListSelectionListener { if (!it.valueIsAdjusting) display() }
        if (!picking) list.openSelected { edit(it) }
        editorShortcut("ctrl F") { query.requestFocusInWindow(); query.selectAll() }
        refresh()
    }

    internal fun refresh(id: String? = null) {
        val needle = query.text.trim()
        val items = settings.catalog.templates.filter { it.type == type &&
            (it.title.contains(needle, true) || it.content.contains(needle, true)) }
        count.text = "$type   ·   ${items.size} 条"
        list.setListData(items.toTypedArray())
        list.selectedIndex = if (items.isEmpty()) -1 else items.indexOfFirst { it.id == id }.coerceAtLeast(0)
        if (list.selectedIndex >= 0) list.ensureIndexIsVisible(list.selectedIndex)
        display()
    }

    private fun display() {
        val item = chosen
        heading.text = item?.title ?: if (query.text.isBlank()) "还没有$type" else "没有匹配项"
        info.text = if (item == null) when (type) {
            TemplateType.MODEL -> "编辑模型时可选填到预设提示词。"
            TemplateType.QUICK -> "在聊天和写作助手的快捷提示词中使用。"
            TemplateType.PERSONA -> "填写人格正文后，在模型设置中绑定。"
        } else "${item.content.length} 字符" + if (item.type == TemplateType.PERSONA)
            run {
                val prefs=settings.root.writingPrefs()
                val effective=if(prefs.enabled)item.scopes.intersect(prefs.scopes) else emptySet()
                " · 已绑定 ${settings.catalog.profiles.count{it.personaId==item.id}} 个模型 · "+effective.joinToString("、").ifBlank{"已停用"}
            } else ""
        preview.text = item?.content.orEmpty()
        preview.caretPosition = 0
        actions.removeAll()
        if (item != null && !picking) {
            actions.add(shelfButton("复制", Mark.PASTE) {
                shelfAction(this) {
                    Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(item.content), null)
                    info.text = "已复制到剪贴板"
                }
            })
            actions.add(shelfButton("编辑", Mark.PEN) { edit(item) })
            actions.add(shelfButton("删除", Mark.TRASH, Tone.DANGER) {
                shelfAction(this) {
                    if (confirmDeletion(this, type.title, item.title,
                            if (type == TemplateType.PERSONA) "同时解除模型的人格绑定。" else "已填入模型的内容会保留。")) {
                        val catalog = settings.catalog
                        settings.update(catalog.copy(templates = catalog.templates - item,
                            profiles = catalog.profiles.map { if (it.personaId == item.id) it.copy(personaId = "") else it }))
                        refresh()
                    }
                }
            })
        }
        revalidate(); repaint()
    }

    internal fun edit(item: AiTemplate?, analysis: String = "") {
        editTemplateText(this,settings,item,type,personas,analysis){id->
            query.text=""
            refresh(id)
        }
    }
}

internal fun editPersonaText(parent:Component,settings:AiSettings,item:AiTemplate?,analysis:String="")=
    editTemplateText(parent,settings,item,TemplateType.PERSONA,true,analysis){}

private fun editTemplateText(parent:Component,settings:AiSettings,item:AiTemplate?,type:TemplateType,
                             personas:Boolean,analysis:String,done:(String)->Unit){
    val draft = item ?: AiTemplate(type, if (personas && settings.catalog.templates.none { it.type == type && it.title == "任曦" }) "任曦" else "", analysis)
    val title = EditorUi.input("标题", draft.title)
    val content = EditorUi.area("内容", 10).apply { text = draft.content; caretPosition = 0 }
    val scopes = listOf("聊天", "梗概", "正文", "自动化").map { JCheckBox(it, it in draft.scopes) }
    val form = panel(10).apply {
        preferredSize = Dimension(540, 375)
        add(panel(5).apply { add(label("标题"), BorderLayout.NORTH); add(title) }, BorderLayout.NORTH)
        add(panel(5).apply {
            add(label(if (type == TemplateType.PERSONA) "人格正文" else "提示词内容"), BorderLayout.NORTH)
            add(scroll(content).apply { border = BorderFactory.createLineBorder(palette.line) })
        })
        if (type == TemplateType.PERSONA) add(flow().apply {
            add(label("应用范围")); scopes.forEach { add(it) }
        }, BorderLayout.SOUTH)
    }
    shelfDialog(parent, (if (item == null) "添加" else "编辑") + type.title, form, "保存", title) {
        val saved = draft.copy(title = title.text.trim(), content = content.text,
            scopes = scopes.filter { it.isSelected }.map { it.text }.toSet())
        settings.update(settings.catalog.copy(templates = settings.catalog.templates.filterNot { it.id == saved.id } + saved))
        done(saved.id)
    }
}
