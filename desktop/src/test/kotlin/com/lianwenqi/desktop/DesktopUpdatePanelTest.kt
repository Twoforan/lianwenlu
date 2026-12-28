package com.lianwenqi.desktop

import java.awt.Container
import java.awt.image.BufferedImage
import java.io.File
import java.net.URI
import javax.imageio.ImageIO
import javax.swing.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopUpdatePanelTest {
    @get:Rule val temp = TemporaryFolder()

    private fun all(c: Container): List<Container> = c.components.filterIsInstance<Container>().flatMap { listOf(it) + all(it) }
    private fun session(settings: DesktopUpdateSettings) = DesktopUpdateSession(settings, portable = true,
        fetch = { error("No network") }, openVerified = { _, _ -> error("No execution") }, changed = { _, _ -> })

    @Test fun updateAndAnnouncementHaveOfflineSupportAndPersistentOptions() = SwingUtilities.invokeAndWait {
        val settings = DesktopUpdateSettings(temp.root.toPath())
        val screen = DesktopUpdatePanel(settings, session(settings)) {}
        screen.render(UpdateState(UpdatePhase.FAILED, message = "无法获取 Windows 版本"))
        for (panel in listOf(screen, announcementContent())) {
            val children = all(panel)
            assertTrue(children.any { it.name == "author.support" })
            assertTrue(children.any { it.name == "author.qq" })
            val notes = children.filterIsInstance<JTextArea>().single()
            assertFalse(notes.isEditable)
            assertTrue(notes.text.contains("更换"))
            assertEquals(DesktopUpdates.announcement, notes.text)
        }
        val boxes = all(screen).filterIsInstance<JCheckBox>()
        val check = boxes.single { it.text == "启动时自动检查更新" }
        val download = boxes.single { it.text == "自动下载更新包" }
        assertTrue(check.isSelected)
        assertFalse(download.isSelected)
        download.doClick(0)
        assertTrue(settings.read().automaticDownload)
        check.doClick(0)
        assertFalse(settings.read().automaticCheck)
        assertFalse(download.isEnabled)
        check.doClick(0)
        assertTrue(download.isEnabled)
        assertTrue(settings.read().automaticCheck)
    }

    @Test fun updateActionsFitBothThemesAndTrackTheSelectedPackage() = SwingUtilities.invokeAndWait {
        val settings = DesktopUpdateSettings(temp.root.toPath())
        fun asset(extension: String): WindowsAsset {
            val name = "Lianwenlu-1.10.0-Windows.$extension"
            val uri = URI.create("https://github.com/Twoforan/lianwenlu/releases/download/v5.2.0/$name")
            return WindowsAsset("1.10.0", name, uri, 44900000, "0".repeat(64))
        }
        val exe = asset("exe")
        val zip = asset("zip")
        val release = WindowsRelease("1.10.0", "• 支持选择书库。\n\n• 自动检查 Windows 更新。", listOf(exe, zip))
        try {
            for (dark in listOf(false, true)) {
                setupUi(dark, if (dark) "pine" else "wisteria")
                val screen = DesktopUpdatePanel(settings, session(settings)) {}
                screen.setSize(554, 460)
                screen.isVisible = false
                screen.addNotify()
                try {
                    fun render(phase: UpdatePhase, asset: WindowsAsset, action: String) {
                        screen.render(UpdateState(phase, release, asset, percent = 47))
                        repeat(3) { screen.doLayout(); all(screen).forEach { it.doLayout() } }
                        val children = all(screen)
                        val primary = children.filterIsInstance<JButton>().single { it.text == action }
                        assertTrue(primary.width >= 72 && primary.height >= 32)
                        val buttons = children.filterIsInstance<JButton>().filter { it.isVisible && !it.text.isNullOrEmpty() }
                        assertTrue(buttons.all { it.x >= 0 && it.x + it.width <= it.parent.width && it.y + it.height <= it.parent.height })
                        assertEquals(release.notes, children.filterIsInstance<JTextArea>().single().text)
                        val image = BufferedImage(screen.width, screen.height, BufferedImage.TYPE_INT_RGB)
                        image.createGraphics().apply { screen.printAll(this); dispose() }
                        ImageIO.write(image, "png", File("build/update-$phase-$dark.png"))
                    }
                    render(UpdatePhase.AVAILABLE, zip, "下载更新")
                    val combo = all(screen).filterIsInstance<JComboBox<*>>().single()
                    assertTrue(combo.selectedItem.toString().contains("ZIP"))
                    assertEquals(2, combo.itemCount)
                    render(UpdatePhase.DOWNLOADING, zip, "后台下载")
                    assertEquals(47, all(screen).filterIsInstance<JProgressBar>().single().value)
                    render(UpdatePhase.READY, exe, "立即安装")
                    render(UpdatePhase.READY, zip, "打开下载文件夹")
                    render(UpdatePhase.FAILED, exe, "重新下载")
                } finally { screen.removeNotify() }
            }
        } finally { setupUi() }
    }
}
