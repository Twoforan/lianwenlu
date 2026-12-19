package com.lianwenqi.desktop

import com.lianwenqi.desktop.EditorUi.accent
import com.lianwenqi.desktop.EditorUi.ink
import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.pad
import com.lianwenqi.desktop.EditorUi.panel
import com.lianwenqi.sync.*
import java.awt.*
import java.awt.event.*
import java.net.*
import javax.swing.*

internal class SyncDialog(owner: Window, library: Library, store: DesktopShelf) :
    JDialog(owner,"局域网同步",ModalityType.MODELESS) {
    private val link = ShelfLink(false,library.desktopId,DesktopSettings(library),store) {
        SwingUtilities.invokeLater { if (isDisplayable) render(it) }
    }
    private val device = JTextField(link.state.name)
    private val addresses = NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp }
        .flatMap { it.inetAddresses.toList() }.filter { LanAddress.allowed(it) && !it.isLoopbackAddress }
    private val adapter = JComboBox(addresses.map { it.hostAddress }.toTypedArray())
    private val books = JCheckBox("全部书籍",true)
    private val ai = JCheckBox("AI 信息 · 对话与文风")
    private val models = JCheckBox("厂商配置 · 不含密钥")
    private val status = EditorUi.area("连接状态",2).apply { isEditable = false; isOpaque = false }
    private fun syncButton(text: String, action: () -> Unit) = actionButton(text, run = action).apply {
        foreground = palette.accent
        putClientProperty("FlatLaf.style", mapOf(
            "borderColor" to palette.accent,
            "hoverBorderColor" to palette.accent,
            "focusedBorderColor" to palette.accent,
            "hoverBackground" to palette.card
        ))
    }
    private val toggle = syncButton("开启可见并搜索") {
        if (link.state.visible) link.close() else {
            link.configure(device.text,Scope(books.isSelected,ai.isSelected,models.isSelected))
            link.start(addresses.getOrNull(adapter.selectedIndex))
        }
    }
    private val content = JPanel().apply {
        layout = BoxLayout(this,BoxLayout.Y_AXIS)
        border = pad(18,24,18,24)
    }
    private val controls = JPanel().apply { layout = BoxLayout(this,BoxLayout.Y_AXIS); isOpaque = false }
    private fun JPanel.row(c: Component, gap: Int = 10) {
        add(panel().apply { border = pad(gap,0,0,0); add(c); maximumSize = Dimension(Int.MAX_VALUE,preferredSize.height) })
    }
    private fun pair(left: Component,right: Component) = panel(12).apply { add(left); add(right,BorderLayout.EAST) }
    init {
        defaultCloseOperation = DISPOSE_ON_CLOSE
        addWindowListener(object : WindowAdapter() {
            override fun windowClosed(e: WindowEvent) = link.close()
        })
        with(content) {
            row(label("局域网同步",22,ink,true),0)
            row(pair(label("设备名称与网卡"),actionButton("清除已授权设备") {
                if (link.state.visible) status.text = "请先关闭局域网可见" else link.forgetDevices()
            }))
            row(pair(device,adapter),5)
            row(label("同步范围",16,ink,true),16)
            row(JPanel(FlowLayout(FlowLayout.LEFT,4,0)).apply {
                isOpaque = false
                add(books); add(ai); add(models)
            },6)
            row(label("只同步双方都勾选的内容。单选 AI 时仅同步共同书籍的对话和绑定文风。",13))
            row(toggle)
            row(status,14)
            add(controls)
            add(Box.createVerticalGlue())
            row(label("可切回书架继续写作。关闭此窗口会断开连接。",13))
        }
        contentPane = JScrollPane(content).apply { border = null; verticalScrollBar.unitIncrement = 18 }
        minimumSize = Dimension(550,470)
        setSize(600,655)
        setLocationRelativeTo(owner)
        render(link.state)
    }
    private var lastStatus: LinkState? = null
    private fun render(s: LinkState) {
        if (lastStatus?.copy(status = s.status) == s) {
            status.text = s.status
            return
        }
        lastStatus = s
        listOf(device,adapter,books,ai,models).forEach { it.isEnabled = !s.visible }
        toggle.text = if (s.visible) "关闭局域网可见" else "开启可见并搜索"
        status.text = s.status
        controls.removeAll()
        with(controls) {
            if (s.peer.isEmpty() && s.visible) {
                row(pair(label("在线手机",17,ink,true),actionButton(if (s.searching) "搜索中…" else "刷新") {
                    link.search()
                }.apply { isEnabled = !s.searching }))
                for (peer in s.devices) row(pair(label("手机 · ${peer.name}    ${peer.endpoint.substringBefore(':')}",15,ink),
                    syncButton("连接") { link.connect(peer) }))
            } else if (s.peer.isNotEmpty()) {
                row(pair(label("手机 · ${s.peer}",17,ink,true),actionButton("断开") { link.disconnect() }))
                row(label(s.scope.label(),14,accent))
                if (s.verify.isNotEmpty()) {
                    row(label("请核对双方身份指纹一致    ${s.verify}",16,ink,true))
                    row(pair(syncButton("允许并记住此设备") { link.approve(true) },
                        actionButton("拒绝") { link.approve(false) }))
                    toFront()
                    SwingUtilities.invokeLater {
                        if (isShowing && link.state.verify == s.verify) {
                            val allow = JOptionPane.showConfirmDialog(this@SyncDialog,
                                "允许连接「${s.peer}」？\n请确认两端身份指纹一致  ${s.verify}\n${s.scope.label()}\n允许后将记住该设备。",
                                "首次连接",JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION
                            if (link.state.verify == s.verify) link.approve(allow)
                        }
                    }
                } else if (s.connected) {
                    row(label(if (s.incoming) "主数据库与模式由发起端设置" else "主数据库 · 仅在冲突时优先",15,ink,true))
                    val group = ButtonGroup()
                    val options = JPanel(FlowLayout(FlowLayout.LEFT)).apply { isOpaque = false }
                    for ((phone,name) in listOf(false to s.name,true to s.peer)) {
                        val radio = JRadioButton((if (phone) "手机 · " else "电脑 · ") + name,s.primaryPhone == phone)
                        radio.isEnabled = !s.incoming && !s.working
                        radio.addActionListener { link.mode(phone,s.auto) }
                        group.add(radio)
                        options.add(radio)
                    }
                    row(options)
                    row(pair(JCheckBox("自动同步 · 每 30 秒",s.auto).apply {
                        isEnabled = !s.incoming && !s.working
                        addActionListener { link.mode(s.primaryPhone,isSelected) }
                    },syncButton("立即同步") { link.sync() }.apply { isEnabled = s.primaryPhone != null && !s.working }))
                }
            }
        }
        content.revalidate()
        content.repaint()
    }
}
