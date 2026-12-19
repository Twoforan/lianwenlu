package com.lianwenqi.desktop

import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.pad
import com.lianwenqi.desktop.EditorUi.panel
import com.lianwenqi.desktop.EditorUi.scroll
import java.awt.*
import javax.swing.*

internal fun homeSettings(
    library: Library, portable: Boolean, config: SessionModel, theme: () -> Unit, reload: () -> Unit,
    sync: () -> Unit, memory: () -> Unit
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
        entries.add(shelfButton(title, tone = Tone.QUIET, height = 58) { shelfAction(sections, action) }.apply {
            name = "general.$title"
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
        })
    }
    item("检查更新", "Windows ${DesktopUpdates.current}", Mark.SYNC) { DesktopUpdates.check(sections) }
    item("使用说明", "查阅电脑端操作指南", Mark.BOOK) { showGuide(sections) }
    item("前缀词管理", "自定义前缀、上下文与历史", Mark.PEN) {
        editPromptPolicy(sections, data.state.prefixPolicy) { policy -> data.update { it.copy(prefixPolicy = policy) } }
    }
    item("数据备份", "选择书稿、文风与提示词", Mark.DOWNLOAD) { exportBackup(sections, library, ai) }
    item("数据恢复", "预览备份，按需恢复副本", Mark.UNDO) { importBackup(sections, library, ai, theme) }
    item("局域网同步", "连接手机，同步两端书库", Mark.SYNC, sync)
    item("AI 工具", "写入大纲、批量写入章节梗概", Mark.TOOLS) {
        showChatToolsDialog(sections, chatToolOptions, data.state.chatTools) { tools ->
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
        add(heading(if (portable) "便携书库" else "本地书库"), BorderLayout.NORTH)
        add(LibraryFolderBar(library.root, titles = library.shelf().associate { it.id to it.title }))
    })
    sections.add(Box.createVerticalGlue())
    val general = panel().apply {
        name = "home.settings"
        add(scroll(sections))
    }
    if (ai == null) return general.apply {
        add(label("无法读取 AI 配置，已保留原文件。请检查 model-profiles.json。", 14, palette.danger), BorderLayout.NORTH)
    }
    return titledPage(HomePage.SETTINGS, general)
}

private fun showGuide(parent: Component) {
    val guide = requireNotNull(Library::class.java.getResourceAsStream("/desktop-guide.md")) { "未找到使用说明。" }
        .bufferedReader().use { it.readText() }.replace("**", "").replace("`", "").replace(Regex("(?m)^#+ "), "")
    val area = EditorUi.area("使用说明", 20, 15).apply {
        text = guide
        isEditable = false
        caretPosition = 0
        border = pad(8, 10, 8, 14)
    }
    val find = searchBox("搜索说明")
    val status = label("")
    fun search(start: Int) {
        val word = find.text.trim()
        val index = guide.indexOf(word, start, true).takeIf { it >= 0 } ?: guide.indexOf(word, 0, true)
        status.text = if (index < 0) "没有匹配项" else ""
        if (index >= 0) { area.select(index, index + word.length); area.caret.isSelectionVisible = true }
    }
    find.onEditorInput { search(0) }
    find.addActionListener { search(area.selectionEnd) }
    JOptionPane.showMessageDialog(dialogOwner(parent), panel(10).apply {
        preferredSize = Dimension(690, 450)
        add(panel(8).apply {
            add(find)
            add(flow().apply { add(status); add(shelfButton("下一个") { search(area.selectionEnd) }) }, BorderLayout.EAST)
        }, BorderLayout.NORTH)
        add(scroll(area))
    }, "使用说明", JOptionPane.PLAIN_MESSAGE)
}
