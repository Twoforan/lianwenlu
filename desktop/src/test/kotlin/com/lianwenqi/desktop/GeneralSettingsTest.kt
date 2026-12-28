package com.lianwenqi.desktop

import com.lianwenqi.sync.DraftOutline
import com.lianwenqi.sync.newId
import java.awt.Container
import java.awt.Dimension
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import java.util.Collections
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.imageio.ImageIO
import javax.swing.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GeneralSettingsTest {
    @get:Rule val temp = TemporaryFolder()

    private fun all(c: Container): List<Container> = c.components.filterIsInstance<Container>().flatMap { listOf(it) + all(it) }

    private fun capture(page: JComponent, name: String) {
        val image = BufferedImage(page.width, page.height, BufferedImage.TYPE_INT_RGB)
        image.createGraphics().apply { page.printAll(this); dispose() }
        ImageIO.write(image, "png", File("build/$name.png"))
    }

    @Test fun backupRecoveryMakesIndependentCopiesWithoutCredentials() {
        val root = temp.newFolder().toPath()
        Library.open(root).use { library ->
            val data = library.shelfData
            val ai = AiSettings(AssistantModelProfiles(root), SessionModel(root), data)
            val vendor = Vendor("本地", "https://example.com/v1")
            ai.update(ProfileCatalog(vendors = listOf(vendor),
                accounts = listOf(ModelAccount(vendor.id, "账户", Api.Chat, protectedValue = "never-export")),
                templates = listOf(AiTemplate(TemplateType.QUICK, "测试", "自定义内容"))))
            val group = data.addGroup("作品")
            val book = newBook("春日", "保留正文").copy(outlines = listOf(DraftOutline(title = "人物")))
            data.update { it.copy(styles = mapOf("风格" to "简练"), themeId = "pine",
                prefixPolicy = AssistantPromptPolicy(custom = "前缀"), compression = CompressionSettings(VolumeSource.BODY)) }
            val cover = temp.newFile("test.png")
            ImageIO.write(BufferedImage(20, 20, BufferedImage.TYPE_INT_RGB), "png", cover)
            data.createOrEdit(book, ShelfMeta(style = "风格", coverPath = data.importImage(cover.toPath()), groupId = group,
                volumeSummaries = mapOf(book.volumes.first().id to "卷梗概")), null)
            val snapshot = backupSnapshot(library, ai)
            val partial = snapshot.selected(setOf(book.id), emptySet(), false, false, false, true, false)
            assertTrue(partial.books.single().book.chapters.single().content.isEmpty())
            assertTrue(partial.books.single().book.outlines.isEmpty())
            assertTrue(partial.templates.isEmpty())
            val zip = root.resolve("backup.zip")
            writeBackup(zip, snapshot, data)
            assertTrue(runCatching { writeBackup(zip, partial, data) }.isFailure)
            java.util.zip.ZipFile(zip.toFile()).use { z ->
                val json = z.getInputStream(z.entries().nextElement()).bufferedReader().readText()
                assertFalse(json.contains("never-export"))
            }
            val backup = readBackup(zip)
            data.update { it.copy(themeId = "cloud", prefixPolicy = AssistantPromptPolicy(), compression = CompressionSettings()) }
            restoreBackup(library, ai, backup)
            assertEquals(book, library.shelf().single { it.id == book.id })
            val copy = library.shelf().single { it.id != book.id }
            assertNotEquals(book.title, copy.title)
            assertNotEquals(book.chapters.first().id, copy.chapters.first().id)
            assertEquals("保留正文", copy.chapters.first().content)
            assertEquals("卷梗概", data.meta(copy.id).volumeSummaries[copy.volumes.single().id])
            assertEquals(group, data.meta(copy.id).groupId)
            assertNotNull(data.imagePath(data.meta(copy.id).coverPath))
            assertEquals("简练", data.state.styles[data.meta(copy.id).style])
            assertEquals(2, ai.catalog.templates.size)
        }
        Library.open(root).use {
            assertEquals("pine", it.shelfData.state.themeId)
            assertEquals("前缀", it.shelfData.state.prefixPolicy.custom)
            assertEquals(VolumeSource.BODY, it.shelfData.state.compression.source)
        }
    }

    @Test fun rejectForeignZipAndOnlySelectIndexes() {
        val root = temp.newFolder().toPath()
        val zip = root.resolve("invalid.zip")
        ZipOutputStream(Files.newOutputStream(zip)).use { it.putNextEntry(ZipEntry("../alien")) }
        assertTrue(runCatching { readBackup(zip) }.isFailure)
        val dir = Files.createDirectory(root.resolve("assistant"))
        Files.createFile(dir.resolve("chat.json"))
        Files.createFile(dir.resolve("unknown.vectors.json"))
        val index = Files.createFile(dir.resolve(newId() + ".vectors.json"))
        assertEquals(listOf(index), indexFiles(root))
    }

    @Test fun compressionScopesAndRejectsUnlistedRows() {
        val target = DraftOutline(title = "人物", updatable = true)
        val book = newBook("标题").copy(outlines = listOf(DraftOutline(title = "草稿"), target))
        val scope = CompressionSettings().scope(book)
        assertEquals(listOf(target), scope)
        assertEquals(mapOf(target to "新事实"), outlineAdditions(scope, """[{"编号":1,"补充":"新事实"},{"编号":2,"补充":"不适用"}]"""))
    }

    @Test fun generalPageAndCheckboxAcrossThemes() {
        Library.open(temp.newFolder().toPath()).use { library ->
            SwingUtilities.invokeAndWait {
                try {
                    for (night in listOf(false, true)) {
                        setupUi(night, if (night) "pine" else "wisteria")
                        val box = CredentialFields().remember
                        box.setSize(385, 36)
                        box.model.isRollover = true
                        box.doClick(0)
                        for (hover in listOf(true, false)) {
                            box.model.isRollover = hover
                            val image = BufferedImage(385, 36, BufferedImage.TYPE_INT_RGB)
                            image.createGraphics().apply { color = palette.card; fillRect(0, 0, 385, 36); box.paint(this); dispose() }
                            ImageIO.write(image, "png", File("build/remember-$night-$hover.png"))
                            val pixels = image.getRGB(0, 0, 30, 36, null, 0, 30)
                            assertTrue(box.isSelected)
                            assertTrue(pixels.count { it == palette.accent.rgb } > 50)
                            assertTrue(pixels.any { it == palette.onAccent.rgb })
                        }
                        var switched = false
                        val startup = LibraryStartup(library.root.resolveSibling("Lianwenlu.exe").toString(), null, temp.root.toPath())
                        val page = homeSettings(library, startup, SessionModel(library.root), { switched = true }, {}, {}, {}, {})
                        page.addNotify()
                        for (width in listOf(706, 1020)) {
                            page.size = Dimension(width, if (width == 706) 565 else 730)
                            repeat(3) { page.doLayout(); all(page).forEach { it.doLayout() } }
                            val rows = all(page).filterIsInstance<JButton>().filter { it.name?.startsWith("general.") == true }
                            assertEquals(12, rows.size)
                            assertTrue(rows.any { it.name == "general.关于软件" })
                            assertFalse(rows.any { it.name == "general.检查更新" || it.name == "general.使用说明" })
                            val change = all(page).filterIsInstance<JButton>().single { it.text == "更换书库" }
                            assertTrue(change.width >= 76 && change.height >= 30)
                            assertTrue(rows.all { it.width > 270 && it.height >= 58 })
                            capture(page, "general-$width-$night")
                        }
                        val themes = all(page).filterIsInstance<JButton>().filter { it.name?.startsWith("theme.") == true }
                        assertEquals(6, themes.size)
                        themes.single { it.text == "海棠" }.doClick(0)
                        assertTrue(switched)
                        assertEquals("begonia", library.shelfData.state.themeId)
                        page.removeNotify()
                    }
                } finally { setupUi() }
            }
        }
    }

    private fun containsFullLicense(document: String, license: String): Boolean {
        val expected = license.trimEnd('\r', '\n').lines()
        return license.isNotBlank() && Collections.indexOfSubList(document.lines(), expected) >= 0
    }

    @Test fun licenseCheckAcceptsDifferentLineEndingsButRequiresTheFullText() {
        val license = "MIT License\n\nCopyright\nTerms\n"
        val document = "组件说明\r\n\r\nMIT License\r\n\r\nCopyright\r\nTerms"
        assertTrue(containsFullLicense(document, license))
        assertTrue(containsFullLicense(document.replace("\r\n", "\n"), license.replace("\n", "\r\n")))
        assertFalse(containsFullLicense(document.removeSuffix("Terms"), license))
        assertFalse(containsFullLicense(document.replace("Copyright", "Copyright "), license))
    }

    @Test fun aboutMenuOpensSearchableDocumentsAndReturnsToSettings() {
        Library.open(temp.newFolder().toPath()).use { library ->
            SwingUtilities.invokeAndWait {
                var checks = 0
                val page = homeSettings(library, null, SessionModel(library.root), {}, {}, {}, {}) { checks++ }
                fun buttons() = all(page).filterIsInstance<JButton>()
                fun layoutPage() = repeat(3) { page.doLayout(); all(page).forEach { it.doLayout() } }
                page.size = Dimension(706, 565)
                // No top-level peer exists in this off-screen fixture. Keep caret events off the screen reader.
                page.isVisible = false
                page.addNotify()
                try {
                    val about = buttons().single { it.name == "general.关于软件" }
                    about.doClick(0)
                    layoutPage()
                    val names = listOf("使用说明", "检查更新", "用户隐私与协议", "开源许可", "免责声明")
                    val entries = buttons().filter { it.name?.startsWith("about.") == true }
                    assertEquals(names, entries.map { it.accessibleContext.accessibleName })
                    capture(page, "about-menu")
                    buttons().single { it.name == "about.检查更新" }.doClick(0)
                    assertEquals(1, checks)
                    assertTrue(entries.all { it.width > 270 && it.height >= 58 })
                    assertTrue(all(page).filterIsInstance<JLabel>().any { it.text?.contains("Windows ${DesktopUpdates.current}") == true })
                    for (name in names - "检查更新") {
                        buttons().single { it.name == "about.$name" }.doClick(0)
                        layoutPage()
                        val document = all(page).filterIsInstance<JTextArea>().single()
                        assertEquals(name, document.accessibleContext.accessibleName)
                        assertTrue(document.text.isNotBlank() && !document.isEditable && document.lineWrap)
                        assertTrue(document.parent is JViewport)
                        if (name == "开源许可") {
                            assertTrue("开源许可页应包含完整的 LICENSE 正文",
                                containsFullLicense(document.text, File("../LICENSE").readText()))
                        }
                        if (name == "使用说明") {
                            val search = all(page).filterIsInstance<JTextField>().single()
                            search.text = "书库"
                            assertEquals("书库", document.selectedText)
                            val first = document.selectionStart
                            search.postActionEvent()
                            assertTrue(document.selectionStart > first)
                        }
                        buttons().single { it.text == "返回关于软件" }.doClick(0)
                    }
                    buttons().single { it.text == "返回设置" }.doClick(0)
                    assertTrue(about in buttons())
                } finally { page.removeNotify() }
            }
        }
    }
}
