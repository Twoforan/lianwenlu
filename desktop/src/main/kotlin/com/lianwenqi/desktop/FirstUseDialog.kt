package com.lianwenqi.desktop

import com.lianwenqi.app.about.AboutItem
import com.lianwenqi.app.about.AboutPlatform
import com.lianwenqi.app.about.FirstUseConsent
import com.lianwenqi.app.about.firstUseSummary
import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.pad
import com.lianwenqi.desktop.EditorUi.panel
import com.lianwenqi.desktop.EditorUi.scroll
import java.awt.BorderLayout
import java.awt.Dialog
import java.awt.Dimension
import java.awt.GraphicsEnvironment
import java.awt.GridLayout
import java.awt.Window
import javax.swing.JComponent
import javax.swing.JDialog
import javax.swing.JPanel
import javax.swing.JTextPane
import javax.swing.SwingUtilities
import javax.swing.WindowConstants
import javax.swing.text.SimpleAttributeSet
import javax.swing.text.StyleConstants

/** Called on the launcher thread before opening a library or starting the update service. */
internal fun confirmFirstUse(
    consent: FirstUseConsent = FirstUseConsent(desktopSettingsDirectory().toFile()),
    prompt: (FirstUseConsent) -> Boolean = ::showFirstUseDialog
): Boolean = consent.isAccepted() || prompt(consent)

private fun showFirstUseDialog(consent: FirstUseConsent): Boolean {
    var accepted = false
    SwingUtilities.invokeAndWait {
        setupUi()
        val dialog = JDialog(null as Window?, "炼文炉", Dialog.ModalityType.APPLICATION_MODAL)
        dialog.defaultCloseOperation = WindowConstants.DISPOSE_ON_CLOSE
        dialog.contentPane = firstUsePanel(consent) { allow ->
            accepted = allow
            dialog.dispose()
        }
        val screen = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
        dialog.minimumSize = Dimension(minOf(480, screen.width), minOf(345, screen.height))
        dialog.setSize(minOf(640, screen.width), minOf(550, screen.height))
        dialog.setLocationRelativeTo(null)
        dialog.isVisible = true
    }
    return accepted
}

internal fun firstUsePanel(consent: FirstUseConsent, finish: (Boolean) -> Unit): JPanel {
    val pages = JPanel(BorderLayout()).apply {
        background = palette.card
        border = pad(20, 24, 20, 24)
    }
    fun showPage(view: JComponent) {
        pages.removeAll()
        pages.add(view)
        pages.revalidate()
        pages.repaint()
        view.requestFocusInWindow()
    }

    val summary = panel(14)
    summary.add(panel(6).apply {
        add(label("使用协议与风险提示", 22, palette.ink, true), BorderLayout.NORTH)
        add(label("点击「同意并继续」即表示接受以下两份条款，可在「关于软件」中重看。", 13))
    }, BorderLayout.NORTH)
    summary.add(scroll(summaryText()))
    val error = label("无法保存同意记录，请检查本机设置目录的写入权限后重试。", 13, palette.danger).apply { isVisible = false }
    summary.add(panel(12).apply {
        add(JPanel(GridLayout(1, 2, 12, 0)).apply {
            for (item in listOf(AboutItem.PRIVACY, AboutItem.DISCLAIMER)) {
                add(shelfButton("查看" + item.title, Mark.DOCUMENT, Tone.ACTIVE) {
                    showPage(aboutDocument(item, { showPage(summary) }, "返回摘要"))
                })
            }
        }, BorderLayout.NORTH)
        add(error)
        add(JPanel(GridLayout(1, 2, 12, 0)).apply {
            add(shelfButton("不同意并退出", height = 42) { finish(false) })
            add(shelfButton("同意并继续", tone = Tone.PRIMARY, height = 42) {
                if (consent.accept()) finish(true) else error.isVisible = true
            })
        }, BorderLayout.SOUTH)
    }, BorderLayout.SOUTH)
    summary.editorShortcut("ESCAPE") { finish(false) }
    showPage(summary)
    return pages
}

private fun summaryText() = JTextPane().apply {
    isEditable = false
    font = EditorUi.font(15)
    foreground = palette.ink
    background = palette.card
    border = pad(2, 0, 0, 10)
    accessibleContext.accessibleName = "使用协议与风险提示摘要"
    val title = SimpleAttributeSet().apply {
        StyleConstants.setBold(this, true)
        StyleConstants.setForeground(this, palette.accent)
    }
    for (section in firstUseSummary(AboutPlatform.WINDOWS)) {
        styledDocument.insertString(document.length, section.heading + "\n", title)
        styledDocument.insertString(document.length, section.body + "\n", null)
    }
    styledDocument.setParagraphAttributes(0, document.length, SimpleAttributeSet().apply {
        StyleConstants.setSpaceBelow(this, 5f)
        StyleConstants.setLineSpacing(this, 0.15f)
    }, false)
    caretPosition = 0
}
