package com.lianwenqi.desktop

import java.awt.*
import javax.swing.*

internal data class ChatToolOption(val id: String, val title: String, val description: String)

internal val chatToolOptions = listOf(
    ChatToolOption(OUTLINES, "写入大纲工具", "AI 可在回答时调用工具，把人设 / 世界观等结构化写入作品大纲"),
    ChatToolOption(CHAPTERS, "批量写入章节梗概", "AI 可在回答时调用工具，把章节名与梗概批量写入书籍分卷与章节")
)

internal fun showChatToolsDialog(
    parent: Component, tools: List<ChatToolOption>, selected: Set<String>,
    settings: ShelfData? = null,
    save: ((Set<String>) -> Unit)? = null
) {
    val automatic = save == null
    val title = if (automatic) "Agent 工具" else "AI 工具"
    val subtitle = if (automatic) "按任务需要自动调用，全部工具均已启用" else "选择允许 AI 在对话中调用的工具"
    val colors = parent.studioColorsResolved()
    showStudioModal(parent, title) { area, close ->
        val cardWidth = (area.width - 32).coerceIn(240, if (automatic) 560 else 440)
        val maxHeight = ((area.height - 48) * .85).toInt().coerceIn(200, 600)
        val header = JPanel(BorderLayout(12, 0)).apply {
            isOpaque = false
            border = BorderFactory.createEmptyBorder(14, 18, 14, 10)
            add(StudioCard(15, colors.soft, borderWidth = 0).apply {
                preferredSize = Dimension(46, 46)
                add(JLabel(StudioIcons.icon("wrench", 25, colors.accent)))
            }, BorderLayout.WEST)
            add(StudioStack(3).apply {
                add(StudioTextBlock(title, StudioFonts.sans(21f, bold = true), colors.ink, 26f))
                add(StudioTextBlock(subtitle, StudioFonts.sans(12f), colors.dim, 18f))
            })
            add(studioIconButton("x", "关闭$title", 36, 20, close), BorderLayout.EAST)
        }
        val list = StudioStack(10, Insets(16, 16, 16, 16))
        val summary = StudioTextBlock("", StudioFonts.sans(12f), colors.dim, 18f,
            padding = Insets(2, 2, 2, 2)).apply { name = "chat.tools.summary" }
        list.add(summary)
        var checked = tools.map { it.id }.filter { automatic || it in selected }.toSet()
        fun updateSummary() = summary.update(if (automatic) "默认启用全部工具（共 ${tools.size} 个）"
            else "已选择 ${checked.size} / ${tools.size} 个工具，选择后自动保存")
        updateSummary()
        if (tools.isEmpty()) list.add(StudioCard(14, colors.paper, colors.line).apply {
            border = BorderFactory.createEmptyBorder(20, 20, 20, 20)
            add(EditorUi.label("暂无可用工具", 13, colors.dim))
        })
        for (tool in tools) {
            val row = ChatToolCard(tool, colors, tool.id in checked, automatic)
            if (save != null) row.addActionListener {
                val next = if (row.isSelected) checked + tool.id else checked - tool.id
                try {
                    save(next)
                    checked = next
                    updateSummary()
                } catch (failure: Exception) {
                    row.isSelected = tool.id in checked
                    JOptionPane.showMessageDialog(dialogOwner(row.rootPane), failure.message, "工具选择未保存", JOptionPane.WARNING_MESSAGE)
                }
            }
            list.add(row)
        }
        if (settings != null) list.add(bodyWriteSettingsSection(settings, colors))
        val scroll = StudioScroll.wrap(list).apply {
            isOpaque = true
            background = colors.rail
            border = BorderFactory.createMatteBorder(1, 0, 1, 0, colors.line)
            val contentWidth = cardWidth - 2
            val fullHeight = list.heightFor(contentWidth) + insets.top + insets.bottom
            preferredSize = Dimension(contentWidth, fullHeight)
            // Measure at the actual viewport width before Swing decides whether a scrollbar fits.
            viewport.setSize(contentWidth, fullHeight - insets.top - insets.bottom)
        }
        val top = if (!automatic) header else JPanel(BorderLayout()).apply {
            isOpaque = false
            add(header, BorderLayout.NORTH)
            val search = EditorUi.input("搜索工具").apply {
                name = "agent.tool.search"
                putClientProperty("JTextField.placeholderText", "搜索工具名称或用途")
            }
            val types = JComboBox((listOf("全部分类") + AgentKind.entries.map { it.label }).toTypedArray())
            val cards = list.components.filterIsInstance<ChatToolCard>()
            fun filter() {
                val key = search.text.trim()
                val kind = AgentKind.entries.getOrNull(types.selectedIndex - 1)
                cards.forEachIndexed { i, card ->
                    val tool = tools[i]
                    card.isVisible = (kind == null || agentSpecs[tool.id]?.kind == kind) &&
                        (tool.title + tool.description + tool.id).contains(key, true)
                }
                val count = cards.count { it.isVisible }
                if (count == tools.size) updateSummary()
                else summary.update("匹配 $count / ${tools.size} 个工具")
                list.revalidate(); list.repaint()
                scroll.verticalScrollBar.value = 0
            }
            search.onChatChange { filter() }
            types.addActionListener { filter() }
            add(JPanel(BorderLayout(10, 0)).apply {
                isOpaque = false
                border = BorderFactory.createEmptyBorder(0, 16, 12, 16)
                add(search); add(types, BorderLayout.EAST)
            })
        }
        val footer = JPanel(BorderLayout()).apply {
            isOpaque = false
            border = BorderFactory.createEmptyBorder(12, 16, 12, 16)
            add(StudioButton(if (automatic) "关闭" else "完成", kind = StudioButtonKind.PRIMARY,
                height = 46, radius = 13, fontSizePx = 15f, bold = true, action = close))
        }
        StudioCard(18, colors.paper, colors.line).apply {
            border = BorderFactory.createEmptyBorder(1, 1, 1, 1)
            add(top, BorderLayout.NORTH)
            add(scroll)
            add(footer, BorderLayout.SOUTH)
            preferredSize = Dimension(cardWidth, minOf(maxHeight, preferredSize.height))
        }
    }
}

internal fun bodyWriteSettingsSection(data: ShelfData, colors: StudioPalette) = StudioStack(10).apply {
    add(StudioTextBlock("写入设置", StudioFonts.sans(14f, bold = true), colors.ink, 20f,
        padding = Insets(8, 2, 0, 2)))
    val initial = data.state.bodyWriteSettings
    val write = ChatToolCard(ChatToolOption("writeBody", "生成正文后自动写入",
        "章节助手或 Agent 生成正文后写入目标章节。已有正文时默认先询问。"), colors, initial.enabled, false)
    val overwrite = ChatToolCard(ChatToolOption("overwriteBody", "自动覆盖已有正文",
        "不再询问，直接替换该章全部正文，包括手动修改过的内容。"), colors, initial.overwrite, false)
    overwrite.isVisible = initial.enabled
    for (button in listOf(write, overwrite)) {
        add(button)
        button.addActionListener {
            try {
                data.update { it.copy(bodyWriteSettings = BodyWriteSettings(write.isSelected, overwrite.isSelected)) }
                overwrite.isVisible = write.isSelected
                revalidate()
                repaint()
                if (button === write && write.isSelected) SwingUtilities.invokeLater {
                    scrollRectToVisible(overwrite.bounds)
                }
            } catch (failure: Exception) {
                button.isSelected = !button.isSelected
                JOptionPane.showMessageDialog(dialogOwner(rootPane), failure.message, "写入设置未保存", JOptionPane.WARNING_MESSAGE)
            }
        }
    }
}

private class ChatToolCard(option: ChatToolOption, private val colors: StudioPalette,
                           checked: Boolean, readOnly: Boolean) : JToggleButton(), WidthAware {
    private val details = StudioStack(5).apply {
        add(StudioTextBlock(option.title, StudioFonts.sans(14f, bold = true), colors.ink, 20f))
        val description = if (readOnly) option.description else option.description.replace("，", "，\n")
        add(StudioTextBlock(description, StudioFonts.sans(12f), colors.dim, 18f))
    }
    init {
        name = "chat.tool.${option.id}"
        getAccessibleContext().apply {
            accessibleName = option.title
            accessibleDescription = if (readOnly) "已启用 · ${option.description}" else option.description
        }
        isSelected = checked
        isEnabled = !readOnly
        isFocusable = !readOnly
        isOpaque = false
        isBorderPainted = false
        isContentAreaFilled = false
        if (!readOnly) cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        layout = null
        add(details)
    }
    override fun heightFor(width: Int) = maxOf(76, details.heightFor(width - 61) + 28)
    override fun doLayout() {
        val h = details.heightFor(width - 61)
        details.setBounds(47, (height - h) / 2, width - 61, h)
    }
    override fun paintComponent(g: Graphics) = g.drawSmooth {
        color = if (isSelected) colors.soft else colors.paper
        fillRoundRect(0, 0, width, height, 28, 28)
        color = when {
            hasFocus() -> colors.accent
            isSelected -> colors.accent.alpha(.3f)
            else -> colors.line
        }
        stroke = BasicStroke(if (hasFocus()) 2f else 1f)
        drawStudioBorder(width, height, 28)
        translate(14, (height - 21) / 2)
        if (isSelected) {
            color = colors.accent
            fillRoundRect(0, 0, 21, 21, 12, 12)
            translate(3, 3)
            StudioIcons.paint(this, "check", 15, colors.onAccent)
        } else {
            color = colors.dim.alpha(.4f)
            stroke = BasicStroke(1.4f)
            drawRoundRect(0, 0, 20, 20, 12, 12)
        }
    }
}
