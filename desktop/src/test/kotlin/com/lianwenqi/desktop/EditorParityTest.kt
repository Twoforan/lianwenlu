package com.lianwenqi.desktop

import com.lianwenqi.sync.*
import java.awt.Component
import java.awt.Container
import javax.swing.*
import javax.swing.text.StyleConstants
import org.junit.Assert.*
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.Rule

class EditorParityTest {
    @get:Rule val temp = TemporaryFolder()
    private fun Container.all(): Sequence<Component> = sequence { for (c in components) { yield(c); if (c is Container) yieldAll(c.all()) } }
    private inline fun <reified T> Container.named(name: String) = all().filterIsInstance<T>().first { (it as Component).name == name }

    @Test fun caretTracksFontSizeWithoutParagraphSpacing() = SwingUtilities.invokeAndWait {
        setupUi()
        val body = EditorBody().apply { text = "第一行\n第二行"; setSize(400, 500) }
        for (size in listOf(12, 17, 32, 40)) for (spacing in listOf(1f, 1.5f, 3f)) {
            body.applyAppearance(EditorPreferences(fontSize = size, lineSpacing = spacing), null)
            body.caretPosition = 5
            val image = java.awt.image.BufferedImage(400, 500, java.awt.image.BufferedImage.TYPE_INT_ARGB)
            val g = image.createGraphics()
            body.caret.isVisible = true
            body.caret.paint(g)
            body.caret.isVisible = false
            g.dispose()
            val x = body.modelToView2D(5).bounds.x
            assertEquals(size, (0 until 500).count { image.getRGB(x, it) != 0 })
        }
    }

    @Test fun appearanceDoesNotEditTextAndFormatIsOneUndoStep() = SwingUtilities.invokeAndWait {
        setupUi()
        val source = "  第一段。\n\n第二段。 "
        val changes = mutableListOf<BookDraft>()
        val editor = EditorPanel { changes += it }
        editor.open(BookDraft(title = "书", chapters = listOf(DraftChapter(title = "第一章", content = source))))
        val body = editor.named<EditorBody>("editor.body")
        val settings = EditorPreferences(center = true, lineSpacing = 2f, fontSize = 23, blankLines = 1, indent = 3)
        editor.restorePreferences(settings)
        assertEquals(source, body.text)
        assertTrue(changes.isEmpty())
        assertEquals(StyleConstants.ALIGN_CENTER, StyleConstants.getAlignment(body.styledDocument.getParagraphElement(0).attributes))
        assertEquals(1f, StyleConstants.getLineSpacing(body.styledDocument.getParagraphElement(0).attributes))
        editor.named<JButton>("editor.panel.一键排版").doClick(0)
        assertEquals("　　　第一段。\n\n　　　第二段。", body.text)
        assertEquals(1, changes.size)
        editor.all().filterIsInstance<JButton>().first { it.text == "撤销" }.doClick(0)
        assertEquals(source, body.text)
        editor.disposeEditor()
    }

    @Test fun chapterNavigationStaysInVolumeAndCreatesAtEnd() = SwingUtilities.invokeAndWait {
        val vol = DraftVolume(title = "一")
        val other = DraftVolume(title = "二", order = 1)
        val a = DraftChapter(volumeId = vol.id, title = "第1章", content = "原稿")
        val b = DraftChapter(volumeId = other.id, title = "第1章", content = "隔卷", order = 1)
        val editor = EditorPanel { }
        editor.open(BookDraft(title = "书", volumes = listOf(vol, other), chapters = listOf(a, b)))
        editor.appendToChapter("续")
        editor.navigateChapter(1)
        assertEquals(vol.id, editor.activeChapter()?.volumeId)
        assertEquals("第2章", editor.activeChapter()?.title)
        assertEquals(3, editor.currentBook()?.chapters?.size)
        editor.navigateChapter(-1)
        assertEquals("原稿续", editor.activeChapter()?.content)
        assertEquals("隔卷", editor.currentBook()?.chapters?.single { it.id == b.id }?.content)
        editor.disposeEditor()
    }

    @Test fun preferencesAndCursorAssociationsPersistOutsideLanDraft() {
        val root = temp.newFolder().toPath()
        val chapter = DraftChapter(title = "第一章", content = "正文")
        val book = BookDraft(title = "书", chapters = listOf(chapter))
        Library.open(root).use { lib ->
            lib.save(book)
            lib.shelfData.update { state -> state.copy(editorPreferences = EditorPreferences(fontSize = 24, textBaseline = true),
                books = state.books + (book.id to lib.shelfData.meta(book.id).copy(chapterCursors = mapOf(chapter.id to 1)))) }
            assertFalse(java.nio.file.Files.readString(root.resolve("books/${book.id}.json")).contains("chapterCursors"))
        }
        Library.open(root).use { lib ->
            assertEquals(24, lib.shelfData.state.editorPreferences.fontSize)
            assertTrue(lib.shelfData.state.editorPreferences.textBaseline)
            assertEquals(1, lib.shelfData.meta(book.id).chapterCursors[chapter.id])
        }
    }

    @Test fun editingTagsPersistsWithoutChangingChapterText() {
        val root = temp.newFolder().toPath()
        val chapter = DraftChapter(title = "第一章", summary = "发现一封信。", content = "保留的正文")
        val book = BookDraft(title = "书", chapters = listOf(chapter))
        val segment = summaryTagSegments(chapter.summary).single()
        val tag = SummaryTagEntry(chapter.id, summaryTagHash(chapter.summary), segment.index, segment.start, segment.end, segment.text, listOf("伏笔"))
        Library.open(root).use { lib ->
            lib.save(book)
            val meta = lib.shelfData.meta(book.id).copy(summaryTags = mapOf(chapter.id to listOf(tag)))
            assertEquals(listOf(tag), lib.saveEditorChange(book, book, emptySet(), meta).summaryTags[chapter.id])
            assertEquals(book, lib.shelf().single())
        }
        Library.open(root).use { lib -> assertEquals(listOf(tag), lib.shelfData.meta(book.id).summaryTags[chapter.id]) }
    }

    @Test fun longChineseParagraphWrapsWithinTheVisibleEditor() = SwingUtilities.invokeAndWait {
        val body = EditorBody()
        body.text = "没有英文空格的中文段落".repeat(30)
        body.applyAppearance(EditorPreferences(), null)
        body.size = java.awt.Dimension(220, 1200)
        body.doLayout()
        assertTrue(body.modelToView2D(150).y > body.modelToView2D(0).y)
        assertTrue(body.modelToView2D(150).maxX <= 220)
    }

    @Test fun assistantTemporarilyCollapsesRailAndPanelsRemainExclusive() = SwingUtilities.invokeAndWait {
        setupUi()
        val editor = EditorPanel { fail("打开工具不应修改正文") }
        editor.open(BookDraft(title = "书", chapters = listOf(DraftChapter(title = "章", content = "正文"))))
        val split = editor.split
        split.restore(366, false)
        split.assistantVisible = true
        split.setSize(536, 526); split.doLayout()
        assertTrue(editor.named<JPanel>("editor.rail").isVisible)
        assertFalse(split.collapsed)
        split.setSize(1080, 700); split.doLayout()
        assertFalse(editor.named<JPanel>("editor.rail").isVisible)
        assertEquals(366, editor.named<JPanel>("editor.sidebar").width)
        val style = editor.named<JButton>("editor.panel.样式")
        val view = editor.named<JButton>("editor.panel.查看")
        style.doClick(0)
        assertTrue(style.isSelected)
        view.doClick(0)
        assertFalse(style.isSelected)
        assertTrue(view.isSelected)
        editor.focusSearch()
        assertFalse(view.isSelected)
        assertThrows(IllegalArgumentException::class.java) { editor.checkWriteLimit("append", "文".repeat(EDITOR_LIMIT)) }
        assertEquals("正文", editor.activeChapter()?.content)
        editor.disposeEditor()
    }

    @Test fun nonOverlappingSearchCyclesEvenWhenTextRepeats() = SwingUtilities.invokeAndWait {
        val editor = EditorPanel { fail("查找不应修改正文") }
        editor.open(BookDraft(title = "书", chapters = listOf(DraftChapter(title = "章", content = "哈哈哈哈哈"))))
        editor.focusSearch()
        editor.named<JTextField>("editor.query").text = "哈哈"
        val body = editor.named<EditorBody>("editor.body")
        fun find(label: String): Int {
            editor.all().filterIsInstance<JButton>().first { it.text == label }.doClick(0)
            return body.selectionStart
        }
        assertEquals(0, find("下一个"))
        assertEquals(2, find("下一个"))
        assertEquals(0, find("下一个"))
        assertEquals(2, find("上一个"))
        editor.disposeEditor()
    }

    @Test fun oversizedDraftIsNeverReplacedWithAnEmptyEditingBuffer() = SwingUtilities.invokeAndWait {
        val chapter = DraftChapter(title = "长章", content = "长".repeat(EDITOR_LIMIT + 1))
        val editor = EditorPanel { fail("不得写回超长章节") }
        editor.open(BookDraft(title = "书", chapters = listOf(chapter)))
        assertFalse(editor.named<EditorBody>("editor.body").isShowing)
        assertThrows(IllegalArgumentException::class.java) { editor.checkWriteLimit("body", "覆盖") }
        editor.replaceBody("覆盖")
        assertEquals(chapter, editor.activeChapter())
        editor.disposeEditor()
    }
}
