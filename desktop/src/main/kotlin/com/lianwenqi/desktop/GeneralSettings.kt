package com.lianwenqi.desktop

import com.lianwenqi.app.about.AboutItem
import com.lianwenqi.app.about.AboutPlatform
import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.pad
import com.lianwenqi.desktop.EditorUi.panel
import com.lianwenqi.desktop.EditorUi.scroll
import java.awt.*
import javax.swing.*

private fun settingsEntry(title: String, description: String, mark: Mark, action: () -> Unit) =
    shelfButton(title, tone = Tone.QUIET, height = 58, action = action).apply {
        toolTipText = description
        layout = BorderLayout(12, 0)
        // Paint the two text lines as labels, keeping the entire row keyboard accessible.
        text = ""
        add(JLabel(mark.icon(22, palette.accent)), BorderLayout.WEST)
        add(panel(2).apply {
            add(label(title, 15, palette.ink, true), BorderLayout.NORTH)
            add(label(description, 12, palette.muted))
        })
        add(JLabel(Mark.CHEVRON.icon(15, palette.muted)), BorderLayout.EAST)
        border = pad(8, 10, 8, 8)
    }

internal fun homeSettings(
    library: Library, startup: LibraryStartup?, config: SessionModel, theme: () -> Unit, reload: () -> Unit,
    sync: () -> Unit, memory: () -> Unit, checkUpdates: () -> Unit
): JPanel {
    val data = library.shelfData
    val ai = runCatching { AiSettings(AssistantModelProfiles(library.root), config, data) }.getOrNull()
    val sections = EditorColumn().apply {
        layout = BoxLayout(this, BoxLayout.Y_AXIS)
        background = palette.page
        border = pad(0, 0, 0, 6)
    }
    fun section(content: JComponent) {
        sections.add(object : SurfacePanel() {
            override fun getMaximumSize() = Dimension(Int.MAX_VALUE, preferredSize.height)
        }.apply {
            border = pad(16, 18, 16, 18)
            add(content)
            alignmentX = 0f
        })
        sections.add(Box.createVerticalStrut(12))
    }
    section(themeChooser { scheme, dark ->
        shelfAction(sections) {
            data.update { it.copy(themeId = scheme.id, nightMode = dark) }
            theme()
        }
    })
    val entries = JPanel(GridLayout(0, 2, 16, 2)).apply { isOpaque = false }
    fun item(title: String, description: String, mark: Mark, action: () -> Unit) {
        entries.add(settingsEntry(title, description, mark) { shelfAction(sections, action) }.apply {
            name = "general.$title"
        })
    }
    val main = scroll(sections)
    val pages = panel().apply { add(main) }
    fun showPage(page: JComponent) {
        pages.removeAll()
        pages.add(page)
        pages.revalidate()
        pages.repaint()
        page.requestFocusInWindow()
    }
    fun openAbout() {
        showPage(aboutMenu(back = { showPage(main) }) { item ->
            if (item == AboutItem.UPDATE) checkUpdates()
            else showPage(aboutDocument(item, ::openAbout))
        })
    }
    item("关于软件", "Windows ${DesktopUpdates.current} · 使用说明与更新", Mark.INFO, ::openAbout)
    item("前缀词管理", "自定义前缀、上下文与历史", Mark.PEN) {
        editPromptPolicy(sections, data.state.prefixPolicy) { policy -> data.update { it.copy(prefixPolicy = policy) } }
    }
    item("数据备份", "选择书稿、文风与提示词", Mark.DOWNLOAD) { exportBackup(sections, library, ai) }
    item("数据恢复", "预览备份，按需恢复副本", Mark.UNDO) { importBackup(sections, library, ai, theme) }
    item("局域网同步", "连接手机，同步两端书库", Mark.SYNC, sync)
    item("AI 工具", "大纲、章节梗概与正文写入设置", Mark.TOOLS) {
        showChatToolsDialog(sections, chatToolOptions, data.state.chatTools, data) { tools ->
            data.update { it.copy(chatTools = tools) }
        }
    }
    item("分卷压缩", "卷梗概来源、字数与大纲更新", Mark.MERGE) { compressionSettings(sections, data, ai?.catalog?.profiles.orEmpty()) }
    item("长期记忆", "向量模型、书籍索引与检索", Mark.SEARCH) { memorySettings(sections, config, memory) }
    item("文风管理", "文风档案、样本与标签", Mark.BRUSH) { styleManager(sections, library, ai) }
    item("创作人格 · 任曦", "作品分析、人格画像与模型绑定", Mark.MAGIC) {
        personaManager(sections, requireNotNull(ai) { "请先修复模型配置文件。" })
    }
    item("存储管理", "查看占用，清理本地检索索引", Mark.FOLDER) { storageManager(sections, library) }
    item("后台运行", "关闭窗口时保留在系统托盘", Mark.MOON) {
        val tray = JCheckBox("关闭窗口时最小化到系统托盘", data.state.closeToTray)
        val supported = SystemTray.isSupported()
        shelfDialog(sections, "后台运行", panel(10).apply {
            add(tray, BorderLayout.NORTH)
            add(label(if (supported) "双击托盘图标恢复窗口，右键选择「退出」可结束程序。" else "系统托盘不可用，请关闭此选项。", 13))
            add(label("窗口隐藏后，生成任务和已开启的同步可继续运行。", 13), BorderLayout.SOUTH)
        }, "保存") {
            require(!tray.isSelected || supported) { "当前环境不支持系统托盘。" }
            data.update { it.copy(closeToTray = tray.isSelected) }
        }
    }
    section(entries)
    section(heading("书架外观", flow().apply {
        add(shelfButton("选择背景图") {
            shelfAction(this) {
                pickShelfImage(this, data)?.let { path -> data.update { it.copy(background = path) }; reload() }
            }
        })
        add(shelfButton("恢复默认背景", tone = Tone.QUIET) {
            shelfAction(this) { data.update { it.copy(background = null) }; reload() }
        }.apply { isEnabled = data.state.background != null })
    }))
    section(panel(10).apply {
        add(heading("书库位置"), BorderLayout.NORTH)
        add(libraryFolderBar(library, startup))
    })
    sections.add(Box.createVerticalGlue())
    val general = panel().apply {
        name = "home.settings"
        add(pages)
    }
    if (ai == null) return general.apply {
        add(label("无法读取 AI 配置，已保留原文件。请检查 model-profiles.json。", 14, palette.danger), BorderLayout.NORTH)
    }
    return titledPage(HomePage.SETTINGS, general)
}

private fun aboutMenu(back: () -> Unit, open: (AboutItem) -> Unit) = settingsCard().apply {
    val version = label("炼文炉  ·  Windows ${DesktopUpdates.current}", 14, palette.muted)
    add(panel(12).apply {
        add(shelfButton("返回设置", Mark.BACK, action = back), BorderLayout.WEST)
        add(heading("关于软件", version))
    }, BorderLayout.NORTH)
    val rows = JPanel(GridLayout(0, 1, 0, 2)).apply { isOpaque = false }
    AboutItem.entries.forEach { item ->
        val (icon, description) = when (item) {
            AboutItem.MANUAL -> Mark.BOOK to "查阅电脑端操作指南"
            AboutItem.UPDATE -> Mark.SYNC to "自动更新、版本公告与支持作者"
            AboutItem.PRIVACY -> Mark.EYE to "了解数据存储、共享与使用约定"
            AboutItem.LICENSES -> Mark.CHECKLIST to "查看项目与第三方组件的许可"
            AboutItem.DISCLAIMER -> Mark.DOCUMENT to "了解 AI 生成内容与数据备份的注意事项"
        }
        rows.add(settingsEntry(item.title, description, icon) { shelfAction(rows) { open(item) } }.apply {
            name = "about.${item.title}"
        })
    }
    add(scroll(EditorColumn().apply { add(rows, BorderLayout.NORTH) }))
    editorShortcut("ESCAPE", back)
}

internal fun aboutDocument(item: AboutItem, back: () -> Unit, backLabel: String = "返回关于软件"): JPanel {
    val content = if (item == AboutItem.MANUAL) {
        requireNotNull(Library::class.java.getResourceAsStream("/desktop-guide.md")) { "未找到使用说明。" }
            .bufferedReader().use { it.readText() }.replace("**", "").replace("`", "").replace(Regex("(?m)^#+ "), "")
    } else {
        item.sections(AboutPlatform.WINDOWS).joinToString("\n\n") { "${it.heading}\n\n${it.body}" }
    }
    val area = EditorUi.area(item.title, 20, 15).apply {
        text = content
        isEditable = false
        caretPosition = 0
        border = pad(8, 10, 8, 14)
    }
    val find = searchBox("搜索${item.title}")
    val status = label("")
    fun search(start: Int) {
        val word = find.text.trim()
        val index = content.indexOf(word, start, true).takeIf { it >= 0 } ?: content.indexOf(word, 0, true)
        status.text = if (index < 0) "没有匹配项" else ""
        if (index >= 0) { area.select(index, index + word.length); area.caret.isSelectionVisible = true }
    }
    find.onEditorInput { search(0) }
    find.addActionListener { search(area.selectionEnd) }
    return settingsCard().apply {
        add(panel(12).apply {
            add(shelfButton(backLabel, Mark.BACK, action = back), BorderLayout.WEST)
            add(heading(item.title))
        }, BorderLayout.NORTH)
        add(panel(8).apply {
            add(panel(8).apply {
                add(find)
                add(flow().apply { add(status); add(shelfButton("下一个") { search(area.selectionEnd) }) }, BorderLayout.EAST)
            }, BorderLayout.NORTH)
            add(scroll(area))
        })
        editorShortcut("ctrl F") { find.requestFocusInWindow(); find.selectAll() }
        editorShortcut("ESCAPE", back)
    }
}
