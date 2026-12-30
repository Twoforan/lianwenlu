package com.lianwenqi.desktop

import com.lianwenqi.desktop.EditorUi.area
import com.lianwenqi.desktop.EditorUi.button
import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.pad
import com.lianwenqi.desktop.EditorUi.panel
import com.lianwenqi.desktop.EditorUi.scroll
import java.awt.*
import java.awt.datatransfer.StringSelection
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.nio.file.Path
import javax.swing.*

internal class DesktopUpdateWindow(
    private val owner: JFrame,
    private val settings: DesktopUpdateSettings = DesktopUpdateSettings(),
    fetch: () -> WindowsRelease = { DesktopUpdates.fetch() },
    install: (Path) -> Unit
) {
    private var dialog: JDialog? = null
    private var view: DesktopUpdatePanel? = null
    private var pending = false
    private val session = DesktopUpdateSession(settings, fetch = fetch, openVerified = { asset, file ->
        if (owner.isShowing && dialog?.isShowing == true) {
            if (asset.portable) Desktop.getDesktop().open(file.parent.toFile()) else install(file)
        }
    }) { state, show ->
        view?.render(state)
        if (show && dialog?.isShowing != true) {
            pending = true
            presentIfVisible()
        }
    }

    init {
        owner.addWindowListener(object : WindowAdapter() {
            override fun windowActivated(e: WindowEvent) = presentIfVisible()
        })
    }

    fun start() {
        object : SwingWorker<Boolean, Unit>() {
            override fun doInBackground() = settings.recordLaunch(DesktopUpdates.current)
            override fun done() {
                if (!owner.isDisplayable) return
                if (owner.isShowing && runCatching { get() }.getOrDefault(false)) showAnnouncement(owner)
                if (owner.isDisplayable) session.start()
            }
        }.execute()
    }

    private fun presentIfVisible() {
        if (pending && owner.isShowing && owner.extendedState and Frame.ICONIFIED == 0) present()
    }

    fun check() {
        if (dialog == null && session.state.phase != UpdatePhase.READY) session.check()
        present()
    }

    private fun present() {
        pending = false
        dialog?.let { it.toFront(); return }
        val window = JDialog(owner, "检查更新", Dialog.ModalityType.MODELESS)
        dialog = window
        val panel = DesktopUpdatePanel(settings, session, ::hide)
        view = panel
        panel.render(session.state)
        window.apply {
            defaultCloseOperation = WindowConstants.DO_NOTHING_ON_CLOSE
            addWindowListener(object : WindowAdapter() {
                override fun windowClosing(e: WindowEvent) = closeDialog()
            })
            contentPane = panel
            rootPane.editorShortcut("ESCAPE", ::closeDialog)
            minimumSize = Dimension(570, 460)
            setSize(620, 564)
            setLocationRelativeTo(owner)
            isVisible = true
        }
    }

    // X cancels a pending download/open. Only the explicit background button leaves it running.
    private fun closeDialog() {
        if (session.state.phase in listOf(UpdatePhase.DOWNLOADING, UpdatePhase.VERIFYING)) session.cancel()
        hide()
    }

    private fun hide() {
        session.dismissCheck()
        dialog?.dispose()
        dialog = null
        view = null
    }

    fun shutdown() {
        pending = false
        hide()
        session.cancel()
    }
}

private fun notesArea(text: String) = area("更新内容", 8, 14).also {
    it.isEditable = false
    it.border = pad(3, 5, 6, 12)
    it.text = text
    it.caretPosition = 0
}

internal fun announcementContent() = panel(14).apply {
    preferredSize = Dimension(524, 360)
    add(label("Windows ${DesktopUpdates.current} 更新内容", 20, palette.ink, true), BorderLayout.NORTH)
    add(scroll(notesArea(DesktopUpdates.announcement)))
    add(authorSupportPanel(), BorderLayout.SOUTH)
}

private fun showAnnouncement(owner: Component) {
    JOptionPane.showOptionDialog(dialogOwner(owner), announcementContent(), "本版公告",
        JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, arrayOf("知道了"), "知道了")
}

internal class DesktopUpdatePanel(
    private val settings: DesktopUpdateSettings, private val session: DesktopUpdateSession,
    private val dismiss: () -> Unit
) : JPanel(BorderLayout(0, 12)) {
    private val title = label("", 21, palette.ink, true)
    private val status = label("", 13)
    private val progress = JProgressBar(0, 100).apply { isVisible = false }
    private val notes = notesArea(DesktopUpdates.announcement)
    private val section = label("本版公告", 15, palette.ink, true)
    private val actions = panel(8)
    private val copy = button("复制", "复制更新内容") {
        shelfAction(this) {
            Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(notes.text), null)
            section.text = "已复制更新内容"
        }
    }
    private var last: UpdateState? = null

    init {
        name = "update.panel"
        background = palette.page
        border = pad(18, 22, 16, 22)
        add(panel(6).apply {
            add(panel().apply {
                add(title)
                add(label("当前版本  ${DesktopUpdates.current}", 13), BorderLayout.EAST)
            }, BorderLayout.NORTH)
            add(status)
            add(progress, BorderLayout.SOUTH)
        }, BorderLayout.NORTH)
        add(SurfacePanel(6).apply {
            border = pad(8, 14, 12, 12)
            add(panel().apply {
                add(section, BorderLayout.WEST)
                add(flow(2, FlowLayout.RIGHT).apply {
                    add(button("本版公告") { showAnnouncement(this) })
                    add(copy)
                    add(button("GitHub 发布页") {
                        runCatching { Desktop.getDesktop().browse(DesktopUpdates.page) }.onFailure {
                            JOptionPane.showInputDialog(dialogOwner(this), "请复制地址到浏览器打开", DesktopUpdates.page.toString())
                        }
                    })
                }, BorderLayout.EAST)
            }, BorderLayout.NORTH)
            add(scroll(notes))
        })
        add(panel(12).apply {
            add(options(), BorderLayout.NORTH)
            add(authorSupportPanel())
            add(actions, BorderLayout.SOUTH)
        }, BorderLayout.SOUTH)
    }

    private fun options(): JPanel {
        val prefs = settings.read()
        val autoCheck = JCheckBox("启动时自动检查更新", prefs.automaticCheck)
        val autoDownload = JCheckBox("自动下载更新包", prefs.automaticDownload).apply {
            toolTipText = "启动时仅下载当前使用的版本类型，安装前仍需确认。"
            isEnabled = autoCheck.isSelected
        }
        return flow(6).apply {
            for (box in listOf(autoCheck, autoDownload)) {
                box.isOpaque = false
                box.foreground = palette.ink
                box.font = EditorUi.font(14)
                box.addActionListener {
                    try {
                        settings.save(prefs.copy(automaticCheck = autoCheck.isSelected, automaticDownload = autoDownload.isSelected))
                    } catch (_: Exception) {
                        box.isSelected = !box.isSelected
                        JOptionPane.showMessageDialog(dialogOwner(this), "未能保存更新设置，请检查本机文件夹权限。")
                    }
                    autoDownload.isEnabled = autoCheck.isSelected
                }
                add(box)
            }
            add(label("安装前需确认", 12))
        }
    }

    fun render(state: UpdateState) {
        val phase = state.phase
        val asset = state.asset
        val release = state.release
        progress.value = state.percent
        if (phase == UpdatePhase.DOWNLOADING) {
            status.text = if (state.percent == 100) "正在校验 SHA-256…" else "正在下载 ${asset?.format}  ·  ${state.percent}%"
            if (last?.phase == phase) return
        }
        last = state
        title.text = when {
            release != null -> "发现 Windows ${release.version}"
            phase == UpdatePhase.CURRENT -> "已是最新版本"
            phase == UpdatePhase.FAILED -> "检查更新失败"
            else -> "检查 Windows 更新"
        }
        if (phase != UpdatePhase.DOWNLOADING) status.text = state.message.ifBlank {
            when {
                phase == UpdatePhase.CHECKING -> "正在查询 GitHub 正式发布…"
                phase == UpdatePhase.VERIFYING -> "正在复核更新包大小和 SHA-256…"
                phase == UpdatePhase.READY && asset?.portable == true -> "校验通过。请退出程序后将 ZIP 完整解压到新文件夹，再打开原书库。"
                phase == UpdatePhase.READY -> "安装包已通过校验。请先备份书库，确认后将保存书稿并退出程序。"
                release == null -> "暂无更高版本的 Windows 安装包。"
                asset == null -> "缺少有效的下载或校验信息，请前往 GitHub 发布页。"
                release.preferred(session.portable) == null -> "暂时没有与当前程序对应的更新包，可手动选择其他格式。"
                else -> "升级前请将整个书库备份到程序目录外。"
            }
        }
        status.foreground = if (state.message.isBlank()) palette.smallText else palette.danger
        progress.isVisible = phase == UpdatePhase.DOWNLOADING
        section.text = if (release == null) "Windows ${DesktopUpdates.current}" else "新版公告"
        val content = release?.notes ?: DesktopUpdates.announcement
        if (content != notes.text) { notes.text = content; notes.caretPosition = 0 }
        actions.removeAll()
        val controls = flow(6, FlowLayout.RIGHT)
        actions.add(controls, BorderLayout.EAST)
        if (phase in listOf(UpdatePhase.CURRENT, UpdatePhase.FAILED, UpdatePhase.AVAILABLE, UpdatePhase.READY)) {
            actions.add(shelfButton("重新检查", Mark.SYNC, Tone.QUIET) { session.check() }, BorderLayout.WEST)
        }
        when (phase) {
            UpdatePhase.CHECKING -> controls.add(shelfButton("隐藏", action = dismiss))
            UpdatePhase.DOWNLOADING -> {
                controls.add(shelfButton("取消下载") { session.cancel() })
                controls.add(shelfButton("后台下载", tone = Tone.PRIMARY, action = dismiss))
            }
            UpdatePhase.VERIFYING -> controls.add(shelfButton("取消") { session.cancel() })
            UpdatePhase.READY -> {
                if (release?.downloadable.orEmpty().size > 1) {
                    controls.add(shelfButton("更换格式", action = session::switchFormat))
                }
                controls.add(shelfButton("稍后", action = dismiss))
                if (asset?.portable == true) {
                    controls.add(shelfButton("打开下载文件夹", Mark.FOLDER, Tone.PRIMARY, action = session::open))
                } else controls.add(shelfButton("立即安装", Mark.DOWNLOAD, Tone.PRIMARY) {
                    val message = "请确认已备份书库，并结束同步和生成任务。\n将保存当前书稿，退出炼文炉并打开 Windows ${release?.version} 安装向导。"
                    if (JOptionPane.showOptionDialog(dialogOwner(this), message, "确认安装", JOptionPane.YES_NO_OPTION,
                            JOptionPane.QUESTION_MESSAGE, null, arrayOf("保存并安装", "稍后"), "稍后") == 0) session.open()
                })
            }
            else -> {
                if (asset != null && release != null) {
                    val choices = release.downloadable
                    val formats = JComboBox(choices.map { "${it.format} · %.1f MB".format(it.size / 1_000_000.0) }.toTypedArray())
                    formats.accessibleContext.accessibleName = "更新包类型"
                    formats.selectedIndex = choices.indexOf(asset)
                    controls.add(formats)
                    controls.add(shelfButton(if (phase == UpdatePhase.FAILED) "重新下载" else "下载更新", Mark.DOWNLOAD, Tone.PRIMARY) {
                        session.download(choices[formats.selectedIndex])
                    })
                }
                controls.add(shelfButton(if (release == null) "关闭" else "稍后", action = dismiss))
            }
        }
        revalidate()
        repaint()
    }
}
