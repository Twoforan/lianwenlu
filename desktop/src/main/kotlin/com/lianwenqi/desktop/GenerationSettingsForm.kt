package com.lianwenqi.desktop

import java.awt.BorderLayout
import java.awt.Cursor
import java.awt.Dimension
import java.awt.Graphics
import java.awt.GridLayout
import java.awt.Insets
import javax.swing.BorderFactory
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JOptionPane
import javax.swing.JPanel
import javax.swing.JSpinner
import javax.swing.JToggleButton
import javax.swing.SpinnerNumberModel
import javax.swing.SwingConstants

internal class GenerationSettingsForm(private val config: SessionModel, context: AssistantContext) {
    private val colors = sidebarColors()
    private val stack = StudioStack(14, Insets(14, 0, 12, 0))
    private val streaming = switch("流式输出", config.streaming)
    private val anti = switch("防截断", config.antiTruncation, "达到输出限制时自动续写，最多四次")
    private val summary = switch("生成正文时同时生成梗概", config.automaticSummary, "先生成梗概，再据此创作正文")
    private val tail = switch("尾部衔接", context.tailEnabled, "生成正文时参考上一章结尾")
    private val paragraphs = number("衔接段数", context.tailParagraphs.takeIf { it > 0 } ?: 2, 1, 20)
    private val samples = number("每轮文风抽样条数", config.styleSampleLimit, 0, 20)
    private val memory = number("记忆检索条数", config.memoryLimit, 1, 20)
    private val summaryMin = number("梗概字数下限", config.summaryMinWords, 0, 200000, 50)
    private val summaryMax = number("梗概字数上限", config.summaryMaxWords, 0, 200000, 50)
    private val contentMin = number("正文字数下限", config.contentMinWords, 0, 200000, 500)
    private val contentMax = number("正文字数上限", config.contentMaxWords, 0, 200000, 500)

    init {
        val countRow = count("衔接段数", paragraphs).apply { isVisible = tail.isSelected }
        tail.addItemListener {
            countRow.isVisible = tail.isSelected
            stack.revalidate()
            stack.repaint()
        }
        section("生成选项", "sliders") {
            add(streaming)
            add(anti)
            add(summary)
            add(tail)
            add(countRow)
        }
        section("取材数量", "book", "文风抽样填 0 可关闭") {
            add(count("每轮文风抽样条数", samples))
            add(count("记忆检索条数", memory))
        }
        section("字数范围", "align", "填 0 表示不限") {
            fun heading(text: String) = label(text, muted = true).apply { horizontalAlignment = SwingConstants.CENTER }
            add(range("", heading("下限"), heading("上限")))
            add(range("梗概", summaryMin, summaryMax))
            add(range("正文", contentMin, contentMax))
        }
    }

    private fun label(title: String, muted: Boolean = false) = JLabel(title).apply {
        font = StudioFonts.sans(if (muted) 12f else 14f)
        foreground = if (muted) colors.dim else colors.ink
    }

    private fun section(title: String, icon: String, hint: String = "", build: StudioStack.() -> Unit) {
        val header = JPanel(BorderLayout()).apply {
            isOpaque = false
            border = BorderFactory.createEmptyBorder(4, 0, 6, 0)
            add(JLabel(title, StudioIcons.icon(icon, 17, colors.accent), SwingConstants.LEFT).apply {
                font = StudioFonts.sans(14f, bold = true)
                foreground = colors.ink
                iconTextGap = 7
            })
            if (hint.isNotEmpty()) add(label(hint, muted = true), BorderLayout.EAST)
        }
        val rows = StudioStack(4, Insets(10, 14, 10, 14)).apply {
            add(header)
            add(StudioHLine(colors.line))
            build()
        }
        stack.add(StudioCard(fill = colors.paper).apply { add(rows) })
    }

    private fun switch(title: String, checked: Boolean, hint: String = title) =
        object : JToggleButton(title, checked) {
            init {
                isOpaque = false
                isContentAreaFilled = false
                isBorderPainted = false
                isRolloverEnabled = true
                cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
                toolTipText = hint
                font = StudioFonts.sans(14f)
                preferredSize = Dimension(230, 34)
            }

            override fun paintComponent(g: Graphics) = g.drawSmooth {
                if (model.isRollover || hasFocus()) {
                    color = colors.soft
                    fillRoundRect(0, 0, width, height, 12, 12)
                }
                color = colors.ink
                drawString(text, 2, (height - fontMetrics.height) / 2 + fontMetrics.ascent)
                val x = width - 38
                val y = (height - 20) / 2
                color = if (isSelected) colors.accent else colors.dim
                fillRoundRect(x, y, 36, 20, 20, 20)
                color = if (isSelected) colors.onAccent else colors.paper
                fillOval(x + if (isSelected) 19 else 3, y + 3, 14, 14)
            }
        }

    private fun number(title: String, value: Int, min: Int, max: Int, step: Int = 1) =
        JSpinner(SpinnerNumberModel(value.coerceIn(min, max), min, max, step)).apply {
            name = title
            accessibleContext.accessibleName = title
            toolTipText = "$title（$min–$max）"
            font = StudioFonts.sans(14f)
            editor = JSpinner.NumberEditor(this, "0").apply {
                textField.horizontalAlignment = SwingConstants.CENTER
                textField.accessibleContext.accessibleName = title
            }
            preferredSize = Dimension(100, 32)
        }

    private fun count(title: String, field: JSpinner) = JPanel(BorderLayout()).apply {
        isOpaque = false
        border = BorderFactory.createEmptyBorder(2, 2, 2, 0)
        add(label(title).apply { labelFor = field })
        add(field, BorderLayout.EAST)
    }

    private fun range(title: String, lower: JComponent, upper: JComponent) = JPanel(BorderLayout(8, 0)).apply {
        isOpaque = false
        add(label(title).apply { preferredSize = Dimension(44, 18) }, BorderLayout.WEST)
        add(JPanel(GridLayout(1, 2, 8, 0)).apply {
            isOpaque = false
            add(lower)
            add(upper)
        })
    }

    fun addShortcuts(history: () -> Unit, styles: () -> Unit, memory: () -> Unit) {
        fun shortcut(title: String, icon: String, action: () -> Unit) =
            StudioButton(title, icon, StudioButtonKind.TINT, height = 40, radius = 9, paddingH = 12,
                gap = 10, alignLeft = true, action = action).apply {
                layout = BorderLayout()
                border = BorderFactory.createEmptyBorder(0, 0, 0, 10)
                add(JLabel(StudioIcons.icon("right", 16, colors.accent)), BorderLayout.EAST)
            }
        section("快捷设置", "bolt") {
            add(shortcut("前缀与历史设置", "history", history))
            add(shortcut("文风样本与全局标签", "feather", styles))
            add(shortcut("记忆检索设置", "search", memory))
        }
    }

    fun page(onSave: () -> Unit): JPanel = object : JPanel(BorderLayout()) {
        init {
            background = colors.rail
            add(StudioScroll.wrap(stack, colors.rail))
            val save = StudioButton("保存", "check", StudioButtonKind.PRIMARY, height = 40, radius = 10, bold = true) {
                try {
                    onSave()
                } catch (failure: Exception) {
                    JOptionPane.showMessageDialog(dialogOwner(this), failure.message ?: "请检查输入值。", "生成设置", JOptionPane.WARNING_MESSAGE)
                }
            }.apply { name = "assistant.saveGeneration" }
            add(JPanel(BorderLayout()).apply {
                isOpaque = false
                border = BorderFactory.createEmptyBorder(10, 0, 14, 0)
                add(save)
            }, BorderLayout.SOUTH)
        }

        override fun getInsets(): Insets {
            val pad = ((width - 620) / 2).coerceAtLeast(18)
            return Insets(0, pad, 0, pad)
        }
    }

    fun save(context: AssistantContext): AssistantContext {
        val fields = listOf(samples, memory, summaryMin, summaryMax, contentMin, contentMax)
        for (field in if (tail.isSelected) fields + paragraphs else fields) {
            try {
                field.commitEdit()
            } catch (_: java.text.ParseException) {
                throw IllegalArgumentException("请检查${field.toolTipText}。")
            }
        }
        fun JSpinner.intValue() = (value as Number).toInt()
        require(summaryMax.intValue() == 0 || summaryMin.intValue() <= summaryMax.intValue()) { "梗概字数下限不能大于上限。" }
        require(contentMax.intValue() == 0 || contentMin.intValue() <= contentMax.intValue()) { "正文字数下限不能大于上限。" }
        config.streaming = streaming.isSelected
        config.antiTruncation = anti.isSelected
        config.automaticSummary = summary.isSelected
        config.styleSampleLimit = samples.intValue()
        config.memoryLimit = memory.intValue()
        config.summaryMinWords = summaryMin.intValue()
        config.summaryMaxWords = summaryMax.intValue()
        config.contentMinWords = contentMin.intValue()
        config.contentMaxWords = contentMax.intValue()
        config.persist()
        return context.copy(tailEnabled = tail.isSelected, tailParagraphs = paragraphs.intValue())
    }
}
