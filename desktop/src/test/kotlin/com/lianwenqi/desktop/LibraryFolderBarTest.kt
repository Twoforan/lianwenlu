package com.lianwenqi.desktop

import java.awt.Component
import java.awt.Container
import java.nio.file.AccessDeniedException
import java.nio.file.Path
import javax.swing.JButton
import javax.swing.JLabel
import javax.swing.JTextField
import javax.swing.SwingUtilities
import org.junit.Assert.*
import org.junit.Test

class LibraryFolderBarTest {
    private val root = Path.of("便携 版 & 书稿", "LianwenluData").toAbsolutePath()

    @Test fun openAndCopyUseTheSameVisibleReadOnlyPath() = SwingUtilities.invokeAndWait {
        var opened: Path? = null
        var copied: String? = null
        val bar = LibraryFolderBar(root, { opened = it }, { copied = it })
        val field = bar.children().filterIsInstance<JTextField>().single()
        assertFalse(field.isEditable)
        assertEquals(root.toString(), field.text)
        bar.click("打开书库目录")
        bar.click("复制路径")
        assertEquals(root, opened)
        assertEquals(field.text, copied)
    }

    @Test fun refusedFolderOpenLeavesPathSelectedAndCopyUsable() = SwingUtilities.invokeAndWait {
        var copied: String? = null
        val bar = LibraryFolderBar(root, { throw AccessDeniedException(it.toString()) }, { copied = it })
        bar.click("打开书库目录")
        assertEquals(root.toString(), bar.children().filterIsInstance<JTextField>().single().selectedText)
        assertTrue(bar.hint().contains("文件资源管理器"))
        val listing = bar.children().filterIsInstance<javax.swing.JTextArea>().single { it.name == "library.files" }
        assertTrue(listing.text.contains(root.toString()))
        bar.click("收起清单")
        bar.click("复制路径")
        assertEquals(root.toString(), copied)
        assertTrue(bar.hint().contains("已复制"))
    }

    @Test fun clipboardUnavailableStillAllowsManualCopy() = SwingUtilities.invokeAndWait {
        val bar = LibraryFolderBar(root, {}, { error("Clipboard busy") })
        bar.click("复制路径")
        assertTrue(bar.hint().contains("Ctrl+C"))
        assertEquals(root.toString(), bar.children().filterIsInstance<JTextField>().single().selectedText)
    }

    @get:org.junit.Rule val temp = org.junit.rules.TemporaryFolder()

    @Test fun chooserHandlesBrowsingCancellationAndDefaultReset() = SwingUtilities.invokeAndWait {
        val target = temp.newFolder("我的 书库").toPath()
        var result: Path? = null
        val first = LibraryChooser(root, null, null) { _, _ -> result }
        assertEquals(root, first.destination())
        first.click("浏览…")
        assertEquals(root, first.destination())
        result = target
        first.click("浏览…")
        assertEquals(target, first.destination())
        first.click("使用默认位置")
        assertEquals(root, first.destination())
        first.path.text = "相对路径"
        assertThrows(IllegalStateException::class.java) { first.destination() }
        assertEquals(target, LibraryChooser(root, root, target).destination())
    }

    @Test fun pendingPathDoesNotReplaceTheCurrentPathAndUndoPersists() = SwingUtilities.invokeAndWait {
        val base = temp.root.toPath()
        val startup = LibraryStartup(base.resolve("Lianwenlu.exe").toString(), null, base.resolve("prefs"))
        val target = base.resolve("新书库")
        startup.openSelected(startup.defaultRoot).use { library ->
            startup.selectForNextLaunch(library, target)
            val bar = libraryFolderBar(library, startup)
            val paths = bar.children().filterIsInstance<JTextField>().toList()
            assertEquals(library.root.toString(), paths.single { it.name == "library.path" }.text)
            val next = paths.single { it.text == target.toString() }
            assertFalse(next.isEditable)
            assertTrue(next.parent.isVisible)
            bar.click("撤销更换")
            assertFalse(next.parent.isVisible)
            assertNull(startup.pendingRoot)
        }
        requireNotNull(startup.open()).use { assertEquals(startup.defaultRoot, it.root) }
    }

    @Test fun inAppListShowsExistingFilesAndRefreshesWithoutOpeningExplorer() = SwingUtilities.invokeAndWait {
        val folder = temp.newFolder().toPath()
        Library.open(folder).use { library ->
            val draft = newBook("临时书稿", "不应在清单中展示的正文")
            library.save(draft)
            library.save(draft.copy(intro = "修改简介"))
            val bar = LibraryFolderBar(folder, { throw AssertionError("Called Explorer") }, titles = mapOf(draft.id to draft.title))
            val list = bar.children().filterIsInstance<javax.swing.JTextArea>().single { it.name == "library.files" }
            bar.click("查看书库")
            assertFalse(list.isEditable)
            assertTrue(list.text.contains(folder.toString()))
            assertTrue(list.text.contains(draft.title))
            assertTrue(list.text.contains("${draft.id}.json"))
            assertTrue(list.text.contains("${draft.id}.previous.json"))
            assertFalse(list.text.contains(draft.chapters.single().content))
            assertFalse(list.text.contains("library.lock"))
            bar.click("收起清单")
            java.nio.file.Files.writeString(folder.resolve("导出稿.txt"), "内容")
            bar.click("查看书库")
            assertTrue(list.text.contains("导出稿.txt"))
        }
    }

    @Test fun navigationShortcutOpensWithAllExportFormatsListed() = SwingUtilities.invokeAndWait {
        val folder = temp.newFolder().toPath()
        Library.open(folder).use {
            val exports = java.nio.file.Files.createDirectories(folder.resolve("exports"))
            val names = listOf("正文.txt", "书稿.doc", "校样.pdf", "世界书.json", "分类.zip")
            for (name in names + "未完成.tmp") java.nio.file.Files.createFile(exports.resolve(name))
            val bar = LibraryFolderBar(folder, expanded = true)
            val list = bar.children().filterIsInstance<javax.swing.JTextArea>().single { it.name == "library.files" }
            assertTrue(names.all { it in list.text })
            assertFalse("未完成.tmp" in list.text)
            bar.click("收起清单")
        }
    }

    @Test fun missingDirectoryIsReportedInsideTheList() = SwingUtilities.invokeAndWait {
        val bar = LibraryFolderBar(temp.root.toPath().resolve("missing"))
        bar.click("查看书库")
        val list = bar.children().filterIsInstance<javax.swing.JTextArea>().single { it.name == "library.files" }
        assertTrue(list.text.contains("无法读取"))
    }

    private fun Container.children(): Sequence<Component> = sequence {
        for (component in components) {
            yield(component)
            if (component is Container) yieldAll(component.children())
        }
    }

    private fun Container.click(text: String) = children().filterIsInstance<JButton>().single { it.text == text }.doClick(0)
    private fun Container.hint() = children().filterIsInstance<JLabel>().single { it.name == "library.hint" }.text
}
