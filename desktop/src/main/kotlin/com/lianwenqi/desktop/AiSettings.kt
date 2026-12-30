package com.lianwenqi.desktop

import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.pad
import com.lianwenqi.desktop.EditorUi.panel
import com.lianwenqi.desktop.EditorUi.scroll
import java.awt.*
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.nio.file.Path
import javax.swing.*

internal class AiSettings(val store: AssistantModelProfiles, val config: SessionModel, private val data: ShelfData) {
    val catalog get() = store.catalog
    val root get() = store.root
    val active get() = catalog.defaultModel(config)

    fun update(next: ProfileCatalog) {
        if (next == catalog) return
        val old = catalog
        val default = active
        store.write(next)
        if (old.profiles == catalog.profiles) return
        val byId = catalog.profiles.associateBy { it.id }
        val bindings = old.profiles.associate { it.bindingName to byId[it.id]?.bindingName.orEmpty() }
        val replacement = default?.let { byId[it.id] }
        try {
            if (default != replacement) config.setDefault(replacement)
            data.update { state ->
                state.copy(models = (state.models.map { bindings[it] ?: it }.filter(String::isNotBlank) +
                    catalog.profiles.map { it.bindingName }).distinct(),
                    books = state.books.mapValues { (_, meta) -> bindings[meta.model]?.let { meta.copy(model = it) } ?: meta })
            }
        } catch (failure: Exception) {
            store.write(old)
            if (default != replacement) config.setDefault(default)
            throw failure
        }
    }

    fun saveVendor(vendor: Vendor, first: ModelAccount?, secret: String, remember: Boolean) {
        val old = catalog.vendors.find { it.id == vendor.id }
        val changed = old != null && old.base != vendor.base
        val affected = catalog.accounts.filter { it.vendorId == vendor.id }
        val base = catalog.copy(
            vendors = if (old == null) catalog.vendors + vendor else catalog.vendors.map { if (it == old) vendor else it },
            accounts = catalog.accounts.map { if (changed && it in affected) it.copy(protectedValue = "") else it },
            profiles = catalog.profiles.map { profile ->
                if (affected.any { it.id == profile.accountRef }) profile.copy(provider = vendor.title, base = vendor.base) else profile
            })
        if (first == null) update(base) else saveAccount(vendor, first, secret, remember, base)
        if (changed) affected.forEach { root.cacheCredential(it, requireNotNull(old).base, "") }
    }

    fun saveAccount(vendor: Vendor, account: ModelAccount, value: String, remember: Boolean, source: ProfileCatalog = catalog) {
        checkCredential(vendor.base, value)
        val others = source.accounts.filter { it.vendorId == vendor.id && it.id != account.id }
        require(value.isBlank() || others.none { root.credential(it, vendor.base) == value }) { "该供应商下已有相同的 API Key。" }
        val saved = account.copy(protectedValue = if (remember) root.protect(account, vendor.base, value) else "")
        val accounts = if (source.accounts.none { it.id == saved.id }) source.accounts + saved
            else source.accounts.map { if (it.id == saved.id) saved else it }
        update(source.copy(accounts = accounts, profiles = source.profiles.map {
            if (it.accountRef == saved.id) it.copy(api = saved.api.name) else it
        }))
        root.cacheCredential(saved, vendor.base, value)
    }

    fun delete(vendor: Vendor, account: ModelAccount?) {
        val removed = catalog.accounts.filter { it.vendorId == vendor.id && (account == null || it == account) }
        val next = catalog.withoutAccounts(removed.map { it.id }.toSet())
        update(if (account == null) next.copy(vendors = next.vendors - vendor) else next)
        removed.forEach { root.cacheCredential(it, vendor.base, "") }
    }

    fun saveModels(items: List<AssistantModelProfile>) {
        val rest = catalog.profiles.filterNot { old -> items.any { it.id == old.id } }
        require(items.all { item -> rest.none { it.accountRef == item.accountRef && it.model == item.model } ||
            catalog.profiles.any { it.id == item.id && it.model == item.model } }) { "当前密钥下已添加此模型。" }
        update(catalog.copy(profiles = rest + items))
    }
}

internal fun manageModelProfiles(parent: Component, root: Path, config: SessionModel, data: ShelfData): Boolean {
    val settings = AiSettings(AssistantModelProfiles(root), config, data)
    val dialog = JDialog(SwingUtilities.getWindowAncestor(parent), "AI 设置", Dialog.ModalityType.APPLICATION_MODAL)
    dialog.defaultCloseOperation = WindowConstants.DISPOSE_ON_CLOSE
    dialog.contentPane = titledPage(HomePage.MODELS, ModelBrowser(settings)).apply { editorShortcut("ESCAPE") { dialog.dispose() } }
    val screen = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
    dialog.minimumSize = Dimension(minOf(710, screen.width), minOf(555, screen.height))
    dialog.setSize(minOf(1040, screen.width), minOf(720, screen.height))
    dialog.setLocationRelativeTo(dialogOwner(parent))
    dialog.isVisible = true
    return config.name.isNotBlank()
}

internal fun aiPage(library: Library, config: SessionModel, page: HomePage): JPanel {
    val settings = runCatching { AiSettings(AssistantModelProfiles(library.root), config, library.shelfData) }
        .getOrNull() ?: return titledPage(page, label("无法读取 AI 配置，请检查 model-profiles.json。", 14, palette.danger))
    return titledPage(page, if (page == HomePage.MODELS) ModelBrowser(settings) else TemplateBrowser(settings))
}

internal fun titledPage(page: HomePage, content: JComponent) = panel(18).apply {
    name = "home." + page.name.lowercase()
    isOpaque = true
    background = palette.page
    border = pad(22, 20, 18, 20)
    add(label(page.title, 25, palette.ink, true), BorderLayout.NORTH)
    add(content)
}

internal fun settingsCard() = SurfacePanel(12).apply { border = pad(16, 14, 14, 14) }
internal fun heading(title: String, actions: JComponent? = null) = panel(4).apply {
    add(label(title, 17, palette.ink, true).apply { toolTipText = title })
    actions?.let { add(it, BorderLayout.EAST) }
}
internal fun searchBox(description: String) = EditorUi.input(description).apply {
    putClientProperty("JTextField.placeholderText", description)
    putClientProperty("JTextField.showClearButton", true)
    preferredSize = Dimension(135, 36)
}
internal fun <T> settingsList(row: (T, Boolean) -> JComponent): JList<T> = object : JList<T>() {
    override fun getScrollableTracksViewportWidth() = true
}.apply {
    selectionMode = ListSelectionModel.SINGLE_SELECTION
    background = palette.card
    fixedCellHeight = 60
    cellRenderer = ListCellRenderer { _, value, _, selected, _ ->
        row(value, selected).apply {
            isOpaque = true
            background = if (selected) palette.soft else palette.card
            border = pad(7, 10, 7, 10)
        }
    }
}
internal fun <T> JList<T>.openSelected(action: (T) -> Unit) {
    editorShortcut("ENTER") { selectedValue?.let(action) }
    addMouseListener(object : MouseAdapter() {
        override fun mouseClicked(e: MouseEvent) {
            if (e.clickCount == 2 && selectedIndex >= 0 && getCellBounds(selectedIndex, selectedIndex).contains(e.point))
                selectedValue?.let(action)
        }
    })
}
internal fun settingRow(title: String, subtitle: String, selected: Boolean) = panel(2).apply {
    add(label(title, 14, if (selected) palette.link else palette.ink, true), BorderLayout.NORTH)
    add(label(subtitle, 12))
}

internal class ModelBrowser(private val settings: AiSettings) : JPanel(BorderLayout(12, 0)) {
    private val catalog get() = settings.catalog
    private val search = searchBox("搜索供应商、密钥或模型")
    private val detail = settingsCard()
    private val count = label("", 12)
    private val providers = settingsList<Vendor> { vendor, selected ->
        val slots = catalog.accounts.filter { it.vendorId == vendor.id }
        val models = catalog.profiles.count { model -> slots.any { it.id == model.accountRef } }
        settingRow(vendor.title, "${slots.size} 个密钥   ·   $models 个模型", selected)
    }
    private var accountId = settings.active?.accountRef
    private var modelId = settings.active?.id
    private var generation = 0
    private var resultText = ""

    init {
        isOpaque = false
        providers.name = "ai.providers"
        providers.addListSelectionListener { if (!it.valueIsAdjusting) showProvider() }
        providers.openSelected { editVendor(it) }
        search.onEditorInput { refresh(providers.selectedValue?.id) }
        editorShortcut("ctrl F") { search.requestFocusInWindow(); search.selectAll() }
        add(settingsCard().apply {
            preferredSize = Dimension(216, 320)
            add(panel(12).apply {
                add(heading("供应商", count), BorderLayout.NORTH)
                add(search)
            }, BorderLayout.NORTH)
            add(scroll(providers))
            add(shelfButton("添加供应商", Mark.ADD, Tone.PRIMARY) { editVendor(null) }.apply { name = "ai.addVendor" }, BorderLayout.SOUTH)
        }, BorderLayout.WEST)
        add(detail)
        refresh(catalog.accounts.find { it.id == accountId }?.vendorId)
    }

    private fun refresh(id: String?) {
        val query = search.text.trim()
        val matching = catalog.vendors.filter { vendor ->
            vendor.title.contains(query, true) || vendor.base.contains(query, true) ||
                catalog.accounts.any { it.vendorId == vendor.id && matches(it, query) }
        }
        count.text = "${matching.size} 家"
        providers.setListData(matching.toTypedArray())
        providers.selectedIndex = if (matching.isEmpty()) -1 else matching.indexOfFirst { it.id == id }.coerceAtLeast(0)
        if (!providers.isSelectionEmpty) providers.ensureIndexIsVisible(providers.selectedIndex)
        if (matching.isEmpty()) showProvider()
    }

    private fun matches(slot: ModelAccount, query: String) = slot.title.contains(query, true) ||
        catalog.profiles.any { it.accountRef == slot.id && (it.label.contains(query, true) || it.model.contains(query, true)) }

    private fun editVendor(vendor: Vendor?) = vendorForm(this, settings, vendor) { id ->
        search.text = ""
        refresh(id)
    }

    private fun editAccount(vendor: Vendor, account: ModelAccount?) = accountForm(this, settings, vendor, account) {
        accountId = it
        search.text = ""
        refresh(vendor.id)
    }

    private fun delete(vendor: Vendor, account: ModelAccount?) = shelfAction(this) {
        val type = if (account == null) "供应商" else "密钥"
        if (confirmDeletion(this, type, account?.title ?: vendor.title, "将删除其下的所有模型并解除相关书籍绑定，书稿保留。")) {
            settings.delete(vendor, account)
            refresh(vendor.id)
        }
    }

    private fun showProvider() {
        generation++
        detail.removeAll()
        val vendor = providers.selectedValue
        if (vendor == null) {
            val empty = catalog.vendors.isEmpty()
            detail.add(panel(12).apply {
                add(label(if (empty) "添加第一家供应商" else "没有匹配的供应商", 21, palette.ink, true)
                    .apply { horizontalAlignment = SwingConstants.CENTER }, BorderLayout.NORTH)
                add(label(if (empty) "选择常用服务或填写自定义接口，再添加模型。" else "试试其他名称或模型 ID。")
                    .apply { horizontalAlignment = SwingConstants.CENTER })
                add(flow(4, FlowLayout.CENTER).apply {
                    add(shelfButton(if (empty) "选择供应商" else "清空搜索", if (empty) Mark.ADD else Mark.SEARCH) {
                        if (empty) editVendor(null) else search.text = ""
                    })
                }, BorderLayout.SOUTH)
            }.let { content -> JPanel(GridBagLayout()).apply { isOpaque = false; add(content) } })
        } else {
            val slots = catalog.accounts.filter { it.vendorId == vendor.id }
            val query = search.text.trim()
            val choices = slots.filter { matches(it, query) }.ifEmpty { slots }
            val slot = choices.find { it.id == accountId } ?: choices.firstOrNull()
            accountId = slot?.id
            val header = panel(10)
            header.add(panel(2).apply {
                add(heading(vendor.title, flow(3).apply {
                    add(shelfButton("", Mark.PEN, Tone.QUIET, "编辑供应商") { editVendor(vendor) })
                    add(shelfButton("", Mark.TRASH, Tone.DANGER, "删除供应商") { delete(vendor, null) })
                    add(shelfButton("添加密钥", Mark.ADD) { editAccount(vendor, null) })
                }), BorderLayout.NORTH)
                add(label(vendor.base, 12).apply { toolTipText = vendor.base })
            }, BorderLayout.NORTH)
            if (slot == null) {
                detail.add(label("还没有密钥。添加密钥后即可管理模型。").apply { horizontalAlignment = SwingConstants.CENTER })
            } else {
                val secret = settings.root.credential(slot, vendor.base)
                val masked = if (secret.isEmpty()) "未填写" else "••••" + secret.takeLast(4).takeIf { secret.length > 8 }.orEmpty()
                val combo = JComboBox(slots.toTypedArray()).apply {
                    name = "ai.accounts"
                    selectedItem = slot
                    addActionListener {
                        accountId = (selectedItem as ModelAccount).id
                        if (search.text.isNotBlank()) search.text = "" else showProvider()
                    }
                }
                header.add(panel(5).apply {
                    add(label("密钥", 13, palette.ink, true), BorderLayout.WEST)
                    add(combo)
                    add(flow(2).apply {
                        add(JCheckBox("启用", slot.enabled).apply {
                            isOpaque = false
                            addActionListener {
                                shelfAction(this) {
                                    settings.update(catalog.copy(accounts = catalog.accounts.map {
                                        if (it == slot) slot.copy(enabled = isSelected) else it
                                    }))
                                }
                                showProvider()
                            }
                        })
                        add(shelfButton("", Mark.PEN, Tone.QUIET, "编辑密钥") { editAccount(vendor, slot) })
                        add(shelfButton("", Mark.TRASH, Tone.DANGER, "删除密钥") { delete(vendor, slot) })
                    }, BorderLayout.EAST)
                })
                header.add(label("${slot.api.route}   ·   $masked   ·   " +
                    if (slot.protectedValue.isEmpty()) "仅本次运行" else "Windows 加密", 12), BorderLayout.SOUTH)
                detail.add(models(vendor, slot, secret))
            }
            detail.add(header, BorderLayout.NORTH)
        }
        detail.revalidate(); detail.repaint()
    }

    private fun models(vendor: Vendor, slot: ModelAccount, secret: String): JPanel {
        val all = catalog.profiles.filter { it.accountRef == slot.id }
        val query = search.text.trim()
        val entries = all.filter { it.label.contains(query, true) || it.model.contains(query, true) }.ifEmpty { all }
        val default = settings.active
        val list = settingsList<AssistantModelProfile> { item, selected ->
            val info = listOfNotNull(item.model, "温度 ${item.temperature}",
                if (item.contextWindow > 0) "窗口 ${item.contextWindow}" else null,
                if (item.webSearch) "联网" else null,
                if (item.thinking?.enabled == true) "思考 · " + com.lianwenqi.app.ai.ReasoningLevel.normalize(item.thinking.level).label else null,
                if (item.maxTokens > 0) "输出 ${item.maxTokens}" else "输出不限").joinToString("   ·   ")
            panel(6).apply {
                add(settingRow(item.label, info, selected))
                if (item == default) add(label("默认", 13, palette.link, true), BorderLayout.EAST)
            }
        }
        list.name = "profiles.list"
        list.setListData(entries.toTypedArray())
        list.selectedIndex = if (entries.isEmpty()) -1 else entries.indexOfFirst { it.id == modelId }.coerceAtLeast(0)
        val status = label("测试会话将发送一条简短请求，可能产生费用。", 12)
        fun message(value: String, failed: Boolean = false) {
            status.text = value
            status.foreground = if (failed) palette.danger else palette.link
            status.toolTipText = value
        }
        if (resultText.isNotEmpty()) {
            message(resultText)
            resultText = ""
        }
        fun edit(item: AssistantModelProfile?, batch: List<RemoteModel> = emptyList()) {
            modelForm(this, settings, vendor, slot, item, batch) {
                modelId = it
                search.text = ""
                refresh(vendor.id)
            }
        }
        list.openSelected { edit(it) }
        lateinit var perform: (Boolean, Boolean) -> Unit
        val test = shelfButton("测试会话", height = 32) { perform(true, false) }
        val read = shelfButton("测试读取", height = 32) { perform(false, false) }
        val fetch = shelfButton("批量添加", Mark.DOWNLOAD, height = 32) { perform(false, true) }
        fun runTest(chat: Boolean, pick: Boolean) = shelfAction(this) {
            val service = ModelService(vendor, slot, secret)
            val chosen = list.selectedValue
            val address = if (chat) service.endpoint else service.listing
            val epoch = generation
            val buttons = listOf(test, read, fetch)
            buttons.forEach { it.isEnabled = false }
            message("正在请求 $address")
            object : SwingWorker<List<RemoteModel>, Unit>() {
                var answer = ""
                override fun doInBackground(): List<RemoteModel> {
                    if (!chat) return service.fetch()
                    answer = service.test(requireNotNull(chosen))
                    return emptyList()
                }
                override fun done() {
                    if (epoch != generation || !isShowing) return
                    buttons.forEach { it.isEnabled = true }
                    test.isEnabled = !list.isSelectionEmpty
                    try {
                        val result = get()
                        if (chat) message("会话成功 · $answer  ·  $address")
                        else if (result.isEmpty()) message("未读取到模型，请检查地址和密钥。$address", true)
                        else {
                            settings.update(catalog.withWindows(slot, result))
                            resultText = "读取到 ${result.size} 个模型  ·  $address"
                            showProvider()
                            if (pick) pickRemoteModels(this@ModelBrowser, result, all.map { it.model }.toSet()) { edit(null, it) }
                        }
                    } catch (error: Exception) {
                        val cause = (error as? java.util.concurrent.ExecutionException)?.cause ?: error
                        val reason = when (cause) {
                            is java.net.http.HttpTimeoutException -> "连接超时"
                            is java.net.ConnectException -> "无法连接，请检查地址和网络"
                            is IllegalStateException, is IllegalArgumentException -> cause.message?.takeIf { it.startsWith("HTTP") || it.startsWith("读取失败") } ?: "请检查接口地址、密钥和模型配置"
                            else -> "请求失败，请检查网络和接口"
                        }
                        message("$reason  ·  $address", true)
                    }
                }
            }.execute()
        }
        perform = ::runTest
        val mark = shelfButton("设为默认", null, Tone.ACTIVE, height = 32) {
            shelfAction(this) { settings.config.setDefault(list.selectedValue); showProvider() }
        }
        val change = shelfButton("编辑", Mark.PEN, height = 32) { edit(list.selectedValue) }
        val remove = shelfButton("", Mark.TRASH, Tone.DANGER, "删除模型", height = 32) {
            val selected = list.selectedValue ?: return@shelfButton
            shelfAction(this) {
                if (confirmDeletion(this, "模型", selected.bindingName, "将解除相关书籍绑定，书稿保留。")) {
                    settings.update(catalog.copy(profiles = catalog.profiles.filterNot { it.id == selected.id }))
                    refresh(vendor.id)
                }
            }
        }
        fun selection() {
            val selected = list.selectedValue
            modelId = selected?.id
            list.toolTipText = selected?.let { it.bindingName + " · " + it.model }
            change.isEnabled = selected != null
            remove.isEnabled = selected != null
            mark.isEnabled = selected != null && selected != default && slot.enabled
            test.isEnabled = selected != null && slot.enabled && read.isEnabled
        }
        read.isEnabled = slot.enabled
        fetch.isEnabled = slot.enabled
        list.addListSelectionListener { selection() }
        if (list.selectedIndex >= 0) list.ensureIndexIsVisible(list.selectedIndex)
        selection()
        return panel(9).apply {
            border = BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, palette.edge), pad(10, 0, 0, 0))
            add(heading("模型 · ${entries.size}", flow(3).apply {
                add(fetch)
                add(shelfButton("添加模型", Mark.ADD, Tone.PRIMARY, height = 32) { edit(null) })
            }), BorderLayout.NORTH)
            if (entries.isEmpty()) add(label("手动输入模型 ID，或从接口批量添加。").apply { horizontalAlignment = SwingConstants.CENTER })
            else add(scroll(list))
            add(panel(8).apply {
                add(panel(3).apply {
                    add(JPanel(GridLayout(1, 4, 4, 0)).apply {
                        isOpaque = false
                        add(read); add(test); add(change); add(mark)
                    })
                    add(remove, BorderLayout.EAST)
                }, BorderLayout.NORTH)
                add(status)
            }, BorderLayout.SOUTH)
        }
    }
}
