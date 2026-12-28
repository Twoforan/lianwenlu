package com.lianwenqi.desktop

import com.lianwenqi.desktop.EditorUi.button
import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.pad
import com.lianwenqi.desktop.EditorUi.panel
import java.awt.BorderLayout
import java.awt.GridBagLayout
import java.awt.Image
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import javax.swing.ImageIcon
import javax.swing.JLabel
import javax.swing.JOptionPane
import javax.swing.JPanel

private const val AUTHOR_QQ = "1983845064"

// Keep both the contact and the payment image local, independent of release notes.
internal fun authorSupportPanel(copy: (String) -> Unit = {
    Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(it), null)
}): JPanel = SurfacePanel(8).apply {
    name = "author.contact"
    border = pad(14, 16, 12, 16)
    val hint = label("有建议或遇到问题？欢迎联系作者。", 13, palette.ink, true)
    add(panel(3).apply {
        add(hint, BorderLayout.NORTH)
        add(flow(0).apply {
            add(label("作者 QQ", 13))
            add(button(AUTHOR_QQ, "复制作者 QQ") {
                hint.text = try {
                    copy(AUTHOR_QQ)
                    "已复制作者 QQ"
                } catch (_: Exception) {
                    "剪贴板不可用，请记下下方的 QQ 号。"
                }
            }.apply { name = "author.qq" })
            add(label("验证答案：炼文炉", 13))
        })
    })
    add(JPanel(GridBagLayout()).apply {
        isOpaque = false
        add(shelfButton("支持作者", tone = Tone.ACTIVE, tip = "请作者喝杯奶茶") {
            shelfAction(this) {
                JOptionPane.showOptionDialog(dialogOwner(this), authorSupportContent(), "请作者喝杯奶茶",
                    JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, arrayOf("关闭"), "关闭")
            }
        }.apply { name = "author.support" })
    }, BorderLayout.EAST)
}

internal fun authorSupportContent(): JPanel = panel(12).apply {
    val source = ImageIcon(checkNotNull(DesktopUpdates::class.java.getResource("/author_wechat.png")) { "未找到作者微信收款码。" })
    check(source.iconWidth > 0 && source.iconHeight > 0) { "无法显示作者微信收款码。" }
    add(label("用微信扫一扫，支持炼文炉的开发和维护。", 15, palette.ink, true), BorderLayout.NORTH)
    add(JLabel(ImageIcon(source.image.getScaledInstance(-1, 360, Image.SCALE_SMOOTH))).apply {
        name = "author.wechat"
        accessibleContext.accessibleName = "作者微信收款码"
    })
    add(label("赞赏完全自愿，不影响任何功能的使用，也不附带额外权益。", 13), BorderLayout.SOUTH)
}
