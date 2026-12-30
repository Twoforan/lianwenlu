package com.lianwenqi.desktop

import com.lianwenqi.app.ai.ReasoningLevel
import com.lianwenqi.desktop.EditorUi.input
import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.pad
import com.lianwenqi.desktop.EditorUi.panel
import com.lianwenqi.desktop.EditorUi.scroll
import java.awt.*
import javax.swing.*

private val presets = listOf(
    Vendor("DeepSeek", "https://api.deepseek.com/v1"),
    Vendor("OpenAI（GPT）", "https://api.openai.com/v1"),
    Vendor("Claude（Anthropic）", "https://api.anthropic.com/v1", Api.Anthropic),
    Vendor("硅基流动 SiliconFlow", "https://api.siliconflow.cn/v1"),
    Vendor("月之暗面 Kimi", "https://api.moonshot.cn/v1"),
    Vendor("智谱 GLM", "https://open.bigmodel.cn/api/paas/v4"),
    Vendor("通义千问（兼容模式）", "https://dashscope.aliyuncs.com/compatible-mode/v1"),
    Vendor("Google Gemini（OpenAI 兼容）", "https://generativelanguage.googleapis.com/v1beta/openai")
)

private fun protocols(api: Api) = JComboBox(arrayOf("Chat Completions", "Responses", "Anthropic Messages")).apply {
    selectedIndex = api.ordinal
    name = "profiles.api"
}

private fun field(title: String, component: JComponent) = panel(5).apply {
    add(label(title, 13, palette.ink, true), BorderLayout.NORTH)
    add(component)
}

private fun pair(left: JComponent, right: JComponent) = JPanel(GridLayout(1, 2, 14, 0)).apply {
    isOpaque = false
    add(left); add(right)
}

private class Form : JPanel(GridBagLayout()) {
    init { background = palette.card; border = pad(0, 0, 0, 12) }
    fun row(component: JComponent) {
        add(component, GridBagConstraints().apply {
            gridx = 0; gridy = componentCount
            weightx = 1.0
            fill = GridBagConstraints.HORIZONTAL
            insets = Insets(0, 0, 13, 0)
        })
    }
    fun view(width: Int = 520): JScrollPane {
        val height = preferredSize.height
        preferredSize = Dimension(width - 20, height)
        return scroll(this).apply { preferredSize = Dimension(width, height.coerceAtMost(510)) }
    }
}

internal class CredentialFields(secret: String = "", saved: Boolean = false) {
    val password = JPasswordField(secret).apply { echoChar = '●'; name = "profiles.key" }
    val remember = JCheckBox("在此电脑记住密钥（Windows 当前用户加密）", saved).apply { isOpaque = false; name = "profiles.remember" }
    val value get() = String(password.password).trim()
    val component = panel(6).apply {
        add(password)
        add(JCheckBox("显示").apply {
            addActionListener { password.echoChar = if (isSelected) 0.toChar() else '●' }
        }, BorderLayout.EAST)
        add(remember, BorderLayout.SOUTH)
    }
}

internal fun vendorForm(parent: Component, settings: AiSettings, old: Vendor?, done: (String) -> Unit) {
    val name = input("供应商名称", old?.title.orEmpty()).apply { name = "profiles.provider" }
    val base = input("HTTPS 根地址，含版本路径", old?.base.orEmpty()).apply { this.name = "profiles.base" }
    val protocol = protocols(old?.api ?: Api.Chat)
    val preset = JComboBox((listOf("自定义（手动填写）") + presets.map { it.title }).toTypedArray()).apply {
        selectedIndex = 1 + presets.indexOfFirst { it.base == old?.base }
        addActionListener {
            val chosen = presets.getOrNull(selectedIndex - 1) ?: return@addActionListener
            if (name.text.isBlank() || presets.any { it.title == name.text }) name.text = chosen.title
            base.text = chosen.base
            protocol.selectedIndex = chosen.api.ordinal
        }
    }
    val first = input("默认密钥")
    val fields = CredentialFields()
    val form = Form().apply {
        row(field("内置供应商", preset))
        row(pair(field("供应商名称", name), field("新密钥的默认协议", protocol)))
        row(field("接口根地址  ·  包含版本路径，如 /v1", base))
        row(label("使用 HTTPS，本机服务可使用 http://localhost 或 http://127.0.0.1。", 12))
        if (old == null) {
            row(field("首个密钥名称（可选）", first))
            row(field("API Key（可稍后添加）", fields.component))
        } else row(label("修改地址会清除本供应商的已存密钥值，需重新填写。", 12, palette.danger))
    }
    shelfDialog(parent, if (old == null) "添加供应商" else "编辑供应商", form.view(), "保存", preset) {
        val vendor = (old ?: Vendor("", "")).copy(title = name.text.trim(), base = base.text.trim().trimEnd('/'),
            api = Api.entries[protocol.selectedIndex])
        vendor.api.url(vendor.base)
        val slot = if (old == null && (fields.value.isNotEmpty() || first.text.isNotBlank()))
            ModelAccount(vendor.id, first.text.trim().ifBlank { "默认密钥" }, vendor.api) else null
        settings.saveVendor(vendor, slot, fields.value, fields.remember.isSelected)
        done(vendor.id)
    }
}

internal fun accountForm(parent: Component, settings: AiSettings, vendor: Vendor, old: ModelAccount?, done: (String) -> Unit) {
    val name = input("密钥名称", old?.title ?: "默认密钥")
    val protocol = protocols(old?.api ?: vendor.api)
    val enabled = JCheckBox("启用密钥", old?.enabled ?: true)
    val fields = CredentialFields(old?.let { settings.root.credential(it, vendor.base) }.orEmpty(), !old?.protectedValue.isNullOrEmpty())
    val form = Form().apply {
        row(label("${vendor.title}   ·   ${vendor.base}", 13))
        row(pair(field("密钥名称", name), field("接口协议", protocol)))
        row(field("API Key（本机服务可留空）", fields.component))
        row(enabled)
    }
    shelfDialog(parent, if (old == null) "添加密钥" else "编辑密钥", form.view(), "保存", fields.password) {
        val slot = (old ?: ModelAccount(vendor.id, "", vendor.api)).copy(title = name.text.trim().ifBlank { "默认密钥" },
            api = Api.entries[protocol.selectedIndex], enabled = enabled.isSelected)
        settings.saveAccount(vendor, slot, fields.value, fields.remember.isSelected)
        done(slot.id)
    }
}

internal fun pickRemoteModels(parent: Component, models: List<RemoteModel>, existing: Set<String>, done: (List<RemoteModel>) -> Unit) {
    val search = searchBox("搜索模型 ID")
    val selected = mutableSetOf<String>()
    val count = label("")
    val list = JList<RemoteModel>().apply {
        fixedCellHeight = 32
        cellRenderer = ListCellRenderer { _, item, _, _, _ ->
            val added = item.id in existing
            JCheckBox().apply {
                putClientProperty("html.disable", true)
                text = item.toString() + if (added) "    已添加" else ""
                isSelected = added || item.id in selected
                isEnabled = !added
                background = if (item.id in selected) palette.soft else palette.card
            }
        }
    }
    fun updateCount() { count.text = "已选 ${selected.size} / ${models.size}" }
    fun filter() { list.setListData(models.filter { it.id.contains(search.text.trim(), true) }.toTypedArray()); updateCount() }
    fun toggle(item: RemoteModel) {
        if (item.id !in existing && !selected.add(item.id)) selected.remove(item.id)
        list.repaint(); updateCount()
    }
    list.addMouseListener(object : java.awt.event.MouseAdapter() {
        override fun mouseClicked(e: java.awt.event.MouseEvent) {
            val i = list.locationToIndex(e.point)
            if (i >= 0 && list.getCellBounds(i, i).contains(e.point)) toggle(list.model.getElementAt(i))
        }
    })
    list.editorShortcut("SPACE") { list.selectedValue?.let(::toggle) }
    search.onEditorInput { filter() }
    filter()
    val form = panel(10).apply {
        preferredSize = Dimension(510, 410)
        add(panel(8).apply { add(search); add(count, BorderLayout.EAST) }, BorderLayout.NORTH)
        add(scroll(list))
        add(flow(4).apply {
            add(shelfButton("全选筛选结果") {
                (0 until list.model.size).map { list.model.getElementAt(it).id }.filterNot { it in existing }.forEach(selected::add)
                list.repaint(); updateCount()
            })
            add(shelfButton("清空选择", tone = Tone.QUIET) { selected.clear(); list.repaint(); updateCount() })
        }, BorderLayout.SOUTH)
    }
    var accepted = false
    shelfDialog(parent, "选择可用模型", form, "下一步", search) {
        require(selected.isNotEmpty()) { "请至少选择一个尚未添加的模型。" }
        accepted = true
    }
    if (accepted) done(models.filter { it.id in selected })
}

// Fetch on demand so typing a partial key never starts a network request.
internal class RemotePicker(initial: String, private val service: () -> ModelService) : JPanel(BorderLayout(5, 0)) {
    private val combo = JComboBox<String>().apply {
        isEditable = true
        prototypeDisplayValue = "model-id"
        selectedItem = initial
    }
    val field = combo.editor.editorComponent as JTextField
    private var revision = 0
    private val fetchButton = shelfButton("拉取") { fetch() }
    private var models = emptyList<RemoteModel>()
    fun window() = models.find { it.id == field.text.trim() }?.window ?: 0

    fun resetList() {
        revision++
        models = emptyList()
        val typed = field.text
        combo.removeAllItems()
        combo.selectedItem = typed
    }

    init {
        isOpaque = false
        add(combo)
        add(fetchButton, BorderLayout.EAST)
        combo.addPopupMenuListener(object : javax.swing.event.PopupMenuListener {
            override fun popupMenuWillBecomeVisible(e: javax.swing.event.PopupMenuEvent) {
                if (models.isEmpty()) SwingUtilities.invokeLater { combo.hidePopup(); fetch() }
            }
            override fun popupMenuWillBecomeInvisible(e: javax.swing.event.PopupMenuEvent) {}
            override fun popupMenuCanceled(e: javax.swing.event.PopupMenuEvent) {}
        })
    }

    private fun fetch() {
        if (!fetchButton.isEnabled || !isShowing) return
        val client = try { service() } catch (e: Exception) {
            JOptionPane.showMessageDialog(dialogOwner(this), e.message ?: "请检查接口地址与密钥。")
            return
        }
        val epoch = revision
        fetchButton.isEnabled = false
        fetchButton.text = "…"
        object : SwingWorker<List<RemoteModel>, Unit>() {
            override fun doInBackground() = client.fetch()
            override fun done() {
                fetchButton.text = "拉取"
                fetchButton.isEnabled = true
                if (epoch != revision || !combo.isShowing) return
                val result = runCatching { get() }.getOrNull()
                if (result.isNullOrEmpty()) {
                    JOptionPane.showMessageDialog(dialogOwner(combo), "未读取到模型，请检查接口和密钥，或手动填写模型名。")
                    return
                }
                models = result
                val typed = field.text
                combo.model = DefaultComboBoxModel(result.map { it.id }.toTypedArray())
                combo.selectedItem = typed
                combo.showPopup()
            }
        }.execute()
    }
}

internal fun modelForm(parent: Component, settings: AiSettings, vendor: Vendor, slot: ModelAccount,
                       old: AssistantModelProfile?, batch: List<RemoteModel>, done: (String) -> Unit) {
    val names = batch.joinToString(limit = 3, truncated = "…") { it.id }
    val remote = if (old == null && batch.isEmpty()) RemotePicker("") {
        ModelService(vendor, slot, settings.root.credential(slot, vendor.base))
    } else null
    val model = (remote?.field ?: input("模型接口名", old?.model ?: names)).apply {
        name = "profiles.model"
        isEditable = old?.remote != true && batch.isEmpty()
        caretPosition = 0
        toolTipText = text
    }
    val alias = input("留空使用接口名", old?.label.orEmpty()).apply { name = "profiles.label" }
    val temp = JSpinner(SpinnerNumberModel(old?.temperature ?: 0.8, 0.0, 2.0, 0.05)).apply { name = "profiles.temperature" }
    val tokens = input("输出上限", (old?.maxTokens?.takeIf { it > 0 } ?: 8192).toString()).apply { name = "profiles.maxTokens" }
    val history = input("历史消息条数", (old?.historyLimit ?: 20).toString())
    val window = input("窗口容量", (old?.contextWindow ?: batch.singleOrNull()?.window)?.takeIf { it > 0 }?.toString().orEmpty())
    val unlimitedTokens = JCheckBox("无限", old?.maxTokens == 0).apply {
        toolTipText = "由服务端限制输出。Anthropic 必须指定上限，默认使用 8192 或思考预算加 1024 中的较大值。"
    }
    val unlimitedWindow = JCheckBox("无限", old?.unlimitedContext == true)
    fun limit(input: JTextField, check: JCheckBox) = panel(4).apply {
        input.isEnabled = !check.isSelected
        check.addActionListener { input.isEnabled = !check.isSelected }
        add(input)
        add(check, BorderLayout.EAST)
    }
    val thinking = JCheckBox("思考模式", old?.thinking?.enabled ?: true)
    val effort = JComboBox(ReasoningLevel.ordered.map { "强度 · " + it.label }.toTypedArray()).apply {
        selectedIndex = ReasoningLevel.normalize(old?.thinking?.level).ordinal
        isEnabled = thinking.isSelected
        thinking.addActionListener { isEnabled = thinking.isSelected }
    }
    val web = JCheckBox("支持联网搜索", old?.webSearch ?: false)
    val preset = EditorUi.area("预设提示词", 4).apply { text = old?.preset.orEmpty(); caretPosition = 0 }
    val personas = settings.catalog.templates.filter { it.type == TemplateType.PERSONA }
    val persona = JComboBox((listOf("不使用人格档案") + personas.map { it.title }).toTypedArray()).apply {
        selectedIndex = 1 + personas.indexOfFirst { it.id == old?.personaId }
    }
    val picker = shelfButton("浏览提示词库", Mark.DOCUMENT, Tone.ACTIVE) {
        val templates = settings.catalog.templates.filter { it.type == TemplateType.MODEL }
        val browser = TemplateBrowser(settings, true)
        if (templates.isEmpty()) JOptionPane.showMessageDialog(dialogOwner(preset), "请先在提示词库添加模型提示词。")
        else shelfDialog(preset, "选择模型提示词", browser.apply { preferredSize = Dimension(660, 360) }, "使用") {
            val template = requireNotNull(browser.chosen) { "请选择提示词。" }
            if (preset.text.isBlank()) preset.text = template.content
            else when (JOptionPane.showOptionDialog(dialogOwner(browser), "如何处理现有提示词？", "使用提示词",
                JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, arrayOf("替换", "追加", "取消"), "追加")) {
                0 -> preset.text = template.content
                1 -> preset.append("\n\n" + template.content)
            }
        }
    }
    val form = Form().apply {
        row(label("${vendor.title}    /    ${slot.title}    /    ${slot.api.route}", 13, palette.link))
        row(pair(field("模型接口名", remote ?: model), field(if (batch.size > 1) "显示名称前缀（可选）" else "显示名称（可选）", alias)))
        row(pair(field("输出温度  ·  0 至 2", temp), field("最大输出 tokens", limit(tokens, unlimitedTokens))))
        row(pair(field("历史消息条数  ·  0 不限", history), field("上下文窗口  ·  留空自动读取", limit(window, unlimitedWindow))))
        row(pair(panel(4).apply { add(thinking); add(effort, BorderLayout.EAST) }, web))
        row(pair(field("人格档案", persona), field("预设提示词", picker)))
        row(scroll(preset).apply {
            border = BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(palette.line), pad(4, 8, 4, 4))
            preferredSize = Dimension(500, 105)
        })
    }
    val title = if (old != null) "编辑模型" else if (batch.size > 1) "批量添加 ${batch.size} 个模型" else "添加模型"
    shelfDialog(parent, title, form.view(620), "保存模型", if (model.isEditable) model else alias) {
        temp.commitEdit()
        fun number(text: String): Int = requireNotNull(text.trim().ifEmpty { "0" }.toIntOrNull()?.takeIf { it >= 0 }) { "请填写非负整数。" }
        val items = batch.ifEmpty { listOf(RemoteModel(model.text.trim(), remote?.window() ?: 0)) }.map { item ->
            val prefix = alias.text.trim()
            val label = when {
                prefix.isBlank() -> item.id
                batch.size > 1 -> "$prefix · ${item.id}"
                else -> prefix
            }
            val taken = settings.catalog.profiles.any { it.provider == vendor.title && it.label == label && it.id != old?.id }
            (old ?: AssistantModelProfile()).copy(provider = vendor.title, base = vendor.base, accountId = slot.id,
                api = slot.api.name, model = item.id, remote = old?.remote ?: batch.isNotEmpty(),
                label = if (taken && prefix.isBlank()) "$label (${slot.title})" else label,
                temperature = (temp.value as Number).toDouble(), maxTokens = if (unlimitedTokens.isSelected) 0 else number(tokens.text), historyLimit = number(history.text),
                unlimitedContext = unlimitedWindow.isSelected,
                contextWindow = if (unlimitedWindow.isSelected) 0 else if (window.text.isBlank()) item.window else number(window.text), webSearch = web.isSelected,
                thinking = Thinking(thinking.isSelected, ReasoningLevel.ordered[effort.selectedIndex].storage),
                preset = preset.text, personaId = personas.getOrNull(persona.selectedIndex - 1)?.id.orEmpty())
        }
        settings.saveModels(items)
        if (settings.config.name.isBlank() && slot.enabled) settings.config.setDefault(items.first())
        done(items.first().id)
    }
}
