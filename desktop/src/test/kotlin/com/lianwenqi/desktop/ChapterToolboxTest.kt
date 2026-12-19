package com.lianwenqi.desktop

import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftChapter
import java.awt.Component
import java.awt.Container
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import javax.imageio.ImageIO
import javax.swing.AbstractButton
import javax.swing.JTextArea
import javax.swing.SwingUtilities
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ChapterToolboxTest {
    @get:Rule val temp = TemporaryFolder()
    private val current = DraftChapter(title = "<渡口>", summary = "夜&信", content = "甲🌙\n\n乙")
    private val book = BookDraft(title = "长夜", intro = "简介不分享", chapters = listOf(current,
        DraftChapter(title = "别章", content = "别章不分享")))

    private fun encode(format: ChapterExportFormat): ByteArray = ByteArrayOutputStream().also {
        encodeChapterExport(book, current, format, it)
    }.toByteArray()

    @Test fun chapterFormatsIncludeOnlyCurrentSnapshotAndTextFormatsKeepSummary() {
        assertEquals("长夜\n<渡口>\n【梗概】夜&信\n\n甲🌙\n\n乙", encode(ChapterExportFormat.TXT).toString(Charsets.UTF_8))
        val word = encode(ChapterExportFormat.WORD).toString(Charsets.UTF_8)
        assertTrue(word.contains("&lt;渡口&gt;"))
        assertTrue(word.contains("【梗概】夜&amp;信"))
        assertFalse(word.contains("简介不分享"))
        assertFalse(word.contains("别章不分享"))
        val pdf = encode(ChapterExportFormat.PDF).toString(Charsets.ISO_8859_1)
        assertTrue(pdf.startsWith("%PDF-1.4"))
        assertTrue(pdf.contains("/Type /Pages"))
        val image = ImageIO.read(ByteArrayInputStream(encode(ChapterExportFormat.IMAGE)))
        assertNotNull(image)
        assertEquals(1080, image.width)
        assertTrue(image.height >= 600)
        assertTrue((0 until image.height).any { y -> (60 until 400).any { x -> image.getRGB(x, y) != -1 } })
    }

    @Test fun exportDeclineAndProtectedDestinationsDoNotChangeFiles() {
        val root = temp.newFolder("书库").toPath()
        val directory = Files.createDirectory(root.resolve("exports"))
        val target = directory.resolve("chapter.txt")
        Files.writeString(target, "原文件")
        assertNull(saveChapterExport(root, target, book, current, ChapterExportFormat.TXT))
        assertEquals("原文件", Files.readString(target))
        assertEquals(target, saveChapterExport(root, target, book, current, ChapterExportFormat.TXT) { true })
        assertTrue(Files.readString(target).contains(current.content))
        assertEquals(listOf(target.toFile()), chapterFileTransfer(target).getTransferData(java.awt.datatransfer.DataFlavor.javaFileListFlavor))
        val books = Files.createDirectory(root.resolve("books"))
        assertThrows(IllegalArgumentException::class.java) {
            saveChapterExport(root, books.resolve("chapter"), book, current, ChapterExportFormat.TXT)
        }
        assertThrows(IllegalArgumentException::class.java) {
            saveChapterExport(root, directory.resolve("CON.txt"), book, current, ChapterExportFormat.TXT)
        }
        assertThrows(IllegalArgumentException::class.java) {
            saveChapterExport(root, target, book.copy(chapters = emptyList()), current, ChapterExportFormat.TXT)
        }
        assertFalse(Files.exists(books.resolve("chapter.txt")))
    }

    @Test fun offlineNamesRespectEveryMobileLengthAndRemainUnique() {
        for (length in 2..4) {
            for (gender in 0..2) {
                val people = NameGenerator.personNames(20, gender, length)
                assertEquals(20, people.toSet().size)
                assertTrue(people.all { it.length == length })
            }
            val places = NameGenerator.placeNames(20, length)
            assertEquals(20, places.toSet().size)
            assertTrue(places.all { it.length == length })
        }
        assertEquals(20, NameGenerator.personNames(20).size)
        assertEquals(20, NameGenerator.placeNames(20).size)
    }

    @Test fun localAndAiNamesUseVisibleOptionsAndInsertAsOneResult() = SwingUtilities.invokeAndWait {
        setupUi()
        val inserted = mutableListOf<String>()
        val prompts = mutableListOf<String>()
        val toolbox = ChapterToolbox({ current }, { book }, { null }, { inserted += it }, { prompt, callback ->
            prompts += prompt
            callback("青山、长川")
        })
        fun button(id: String) = toolbox.tree().filterIsInstance<AbstractButton>().first { it.name == id || it.text == id }
        val result = toolbox.tree().filterIsInstance<JTextArea>().single()
        button("toolbox.place").doClick(0)
        button("toolbox.length.2").doClick(0)
        button("toolbox.generate").doClick(0)
        assertEquals(5, result.text.split("、").size)
        assertTrue(result.text.split("、").all { it.length == 2 })
        button("toolbox.insert").doClick(0)
        assertTrue(inserted.single().startsWith("\n"))
        assertEquals("", result.text)
        button("toolbox.more").doClick(0)
        button("AI 地名").doClick(0)
        assertTrue(prompts.single().contains("每个地名2个汉字"))
        assertEquals("青山、长川", result.text)
        toolbox.disposeTools()
    }

    private fun Container.tree(): Sequence<Component> = sequence {
        for (component in components) { yield(component); if (component is Container) yieldAll(component.tree()) }
    }
}
