package com.lianwenqi.desktop

import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftChapter
import com.lianwenqi.sync.DraftOutline
import com.lianwenqi.sync.DraftVolume
import java.awt.Component
import java.awt.Container
import java.awt.Dimension
import java.awt.event.MouseEvent
import java.nio.file.Files
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JList
import javax.swing.JMenuItem
import javax.swing.JTextArea
import javax.swing.JTextField
import javax.swing.SwingUtilities
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CatalogTest {
    @get:Rule val temp = TemporaryFolder()
    private val first = DraftVolume(title = "雾中", order = 0)
    private val second = DraftVolume(title = "雾中", order = 1)
    private val a = DraftChapter(volumeId = first.id, title = "渡口", content = "甲", summary = "甲摘")
    private val b = DraftChapter(volumeId = second.id, title = "长夜", content = "乙", order = 1)
    private val c = DraftChapter(volumeId = first.id, title = "旧信", content = "丙", summary = "丙摘", order = 2)
    private val loose = DraftChapter(title = "尾声", order = 3)
    private val note = DraftOutline(title = "人物")
    private val book = BookDraft(title = "回乡", volumes = listOf(first, second), chapters = listOf(a, b, c, loose), outlines = listOf(note))

    @Test fun onlyApprovedIdsCanBeDeletedAndBackupsSurviveTyping() {
        val root = temp.newFolder().toPath()
        val remaining = book.removeVolume(first.id)
        val approval = setOf(first.id, a.id, c.id)
        Library.open(root).use { lib ->
            val local = ShelfMeta(volumeSummaries = mapOf(first.id to "上卷", second.id to "下卷"))
            lib.shelfData.createOrEdit(book, local, null)
            assertThrows(IllegalStateException::class.java) { lib.save(remaining) }
            assertThrows(IllegalStateException::class.java) { lib.save(remaining, book, true) }
            assertThrows(IllegalStateException::class.java) { lib.saveEditorChange(book, remaining, setOf(first.id), local) }
            assertEquals(book, lib.shelf().single())
            val saved = lib.saveEditorChange(book, remaining, approval, local)
            assertEquals(mapOf(second.id to "下卷"), saved.volumeSummaries)
            assertNull(saved.lastChapterId)
            assertEquals(setOf(b.id, loose.id), saved.chapterUpdatedAt.keys)
            lib.save(remaining.copy(intro = "还有正文"))
            val before = root.resolve("backups/${book.id}.before-delete.json")
            assertEquals(book, Json.decodeFromString<BookDraft>(Files.readString(before)))
            assertThrows(IllegalStateException::class.java) { lib.saveEditorChange(book, remaining, approval, local) }
        }
        Library.open(root).use { lib ->
            assertEquals(remaining.copy(intro = "还有正文"), lib.shelf().single())
            assertEquals(mapOf(second.id to "下卷"), lib.shelfData.meta(book.id).volumeSummaries)
        }
    }

    @Test fun externalChangesAndMismatchedApprovalsCannotDeleteAnOutline() {
        val root = temp.newFolder().toPath()
        Library.open(root).use { lib ->
            lib.save(book)
            val expected = lib.shelf().single()
            val next = expected.copy(outlines = emptyList())
            assertThrows(IllegalStateException::class.java) { lib.saveEditorChange(expected, next, setOf(a.id), ShelfMeta()) }
            val path = root.resolve("books/${book.id}.json")
            val changed = Files.readString(path).replace("渡口", "外部变化")
            Files.writeString(path, changed)
            assertThrows(IllegalStateException::class.java) { lib.saveEditorChange(expected, next, setOf(note.id), ShelfMeta()) }
            assertEquals(changed, Files.readString(path))
            assertEquals(book, lib.shelf().single())
        }
    }

    @Test fun scopedBatchPreservesUnrelatedRowsAndUsesVisibleOrderForAllOperations() {
        val batch = ChapterBatch(book, first.id)
        val ordered = batch.ordered(listOf(c.id, a.id))
        assertEquals(listOf(c.id, b.id, a.id, loose.id), ordered.chapters.map { it.id })
        val chosen = setOf(a.id, c.id)
        assertThrows(IllegalArgumentException::class.java) { batch.ordered(listOf(a.id, a.id)) }
        assertThrows(IllegalArgumentException::class.java) { batch.move(ordered, setOf(b.id), null) }
        assertEquals(listOf("第1章", b.title, "第2章", loose.title), batch.renumber(ordered).chapters.map { it.title })
        assertEquals(listOf(c.id, a.id), batch.export(ordered, chosen).validated().chapters.map { it.id })
        val moved = batch.move(ordered, chosen, second.id).validated()
        assertEquals(listOf(b.id, c.id, a.id), moved.chapters.filter { it.volumeId == second.id }.map { it.id })
        val merged = batch.merge(ordered, chosen).validated()
        val only = merged.chapters.single { it.volumeId == first.id }
        assertEquals("旧信\n\n丙\n\n渡口\n\n甲", only.content)
        assertEquals("丙摘\n\n甲摘", only.summary)
        assertEquals(chosen, book.removalsTo(merged))
        assertEquals(listOf(second.id, first.id), book.orderVolumes(listOf(second.id, first.id)).canonical().volumes.map { it.id })
        assertThrows(IllegalArgumentException::class.java) { book.orderVolumes(listOf(first.id, first.id)) }
        val huge = book.copy(chapters = listOf(a.copy(content = "文".repeat(EDITOR_LIMIT)), c))
        assertThrows(IllegalArgumentException::class.java) { ChapterBatch(huge, first.id).merge(huge, chosen) }
    }

    @Test fun sidebarDragCollapseAndFilteringPreserveWritingAndUndo() = SwingUtilities.invokeAndWait {
        setupUi()
        val changes = mutableListOf<BookDraft>()
        val editor = EditorPanel { changes += it }
        editor.open(book)
        editor.size = Dimension(1110, 660)
        editor.layoutAll()
        val body = editor.named<EditorBody>("editor.body")
        val nav = editor.named<JList<*>>("editor.navigation")
        assertEquals(listOf("雾中", "渡口", "旧信", "新建章节", "雾中", "未分卷", "尾声", "新建章节"), nav.titles())
        body.append("新稿")
        body.caretPosition = 1
        val divider = editor.named<JComponent>("editor.divider")
        val sidebar = editor.named<JComponent>("editor.sidebar")
        val width = sidebar.width
        val events = mutableListOf<Pair<Int, Boolean>>()
        editor.split.onResize = { w, hidden -> events += w to hidden }
        divider.mouse(MouseEvent.MOUSE_PRESSED, 1, 0, 350)
        divider.mouse(MouseEvent.MOUSE_DRAGGED, 0, MouseEvent.BUTTON1_DOWN_MASK, 450)
        divider.mouse(MouseEvent.MOUSE_RELEASED, 1, 0, 450)
        editor.layoutAll()
        assertEquals(width + 100, sidebar.width)
        editor.named<JButton>("editor.collapse").doClick(0)
        editor.layoutAll()
        assertFalse(sidebar.isVisible)
        editor.named<JButton>("editor.expand").doClick(0)
        editor.layoutAll()
        assertEquals(width + 100, sidebar.width)
        assertEquals(listOf(false, true, false), events.map { it.second })
        editor.size = Dimension(780, 500)
        editor.layoutAll()
        assertTrue(sidebar.width <= 401)
        editor.size = Dimension(1110, 650)
        editor.layoutAll()
        assertEquals(width + 100, sidebar.width)
        val filter = editor.named<JTextField>("editor.filter")
        filter.text = "长夜"
        assertEquals(listOf("雾中", "长夜"), nav.titles())
        assertEquals(a.id, editor.activeChapter()?.id)
        assertEquals(1, body.caretPosition)
        editor.button("撤销").doClick(0)
        assertEquals("甲", body.text)
        assertEquals(2, changes.size)
    }

    @Test fun deletingAnEarlierChapterCannotRedirectTextAndFailedSaveDoesNotChangeTheEditor() = SwingUtilities.invokeAndWait {
        val changes = mutableListOf<BookDraft>()
        val editor = EditorPanel { changes += it }
        editor.open(book)
        editor.named<JList<*>>("editor.navigation").selectedIndex = 2
        editor.appendToChapter("一")
        val start = changes.last()
        val next = start.copy(chapters = start.chapters.filterNot { it.id == a.id })
        editor.saveDetails = { _, _, _, _ -> throw IllegalArgumentException("写入失败") }
        assertThrows(IllegalArgumentException::class.java) { editor.commit(start, next, removed = setOf(a.id)) }
        assertEquals(c.id, editor.activeChapter()?.id)
        editor.saveDetails = null
        editor.commit(start, next, removed = setOf(a.id))
        editor.appendToChapter("二")
        assertEquals("丙一二", changes.last().chapters.single { it.id == c.id }.content)
        assertEquals(b, changes.last().chapters.single { it.id == b.id })
        val committed = changes.last()
        editor.commit(committed, committed.copy(chapters = listOf(b, loose)), removed = setOf(c.id))
        assertEquals(b.id, editor.activeChapter()?.id)
        assertEquals("乙", editor.named<EditorBody>("editor.body").text)
        val last = changes.last()
        editor.commit(last, last.copy(chapters = emptyList()), removed = setOf(b.id, loose.id))
        assertNull(editor.activeChapter())
        assertEquals("", editor.named<EditorBody>("editor.body").text)
    }

    @Test fun compactHeaderKeepsActionsVisibleAndRoutesEachClick() = SwingUtilities.invokeAndWait {
        setupUi()
        val actions = mutableListOf<CatalogAction>()
        val opened = mutableListOf<String>()
        val sidebar = EditorNavigator({ opened += it }, { action, _ -> actions += action }, { _, _ -> }, { _, _, _ -> })
        sidebar.showBook(book, ShelfMeta(lastChapterId = c.id), a.id)
        sidebar.size = Dimension(292, 520)
        sidebar.layoutAll()
        val labels = sidebar.tree().filterIsInstance<JLabel>().map { it.text }.toList()
        assertTrue("书籍详情" in labels)
        assertFalse(book.title in labels)
        val row = sidebar.named<JComponent>("editor.quickActions")
        val buttons = row.components.filterIsInstance<JButton>()
        assertEquals(listOf("新建", "新建分卷", "继续上次"), buttons.map { it.text })
        buttons.forEach {
            assertEquals(palette.accent, it.foreground)
            assertTrue(it.width - it.insets.left - it.insets.right >= it.getFontMetrics(it.font).stringWidth(it.text))
        }
        sidebar.named<JButton>("editor.editBook").doClick(0)
        buttons[0].doClick(0)
        buttons[1].doClick(0)
        sidebar.switchTo(true)
        buttons[2].doClick(0)
        assertEquals(listOf(c.id), opened)
        assertEquals(c.title, sidebar.named<JList<*>>("editor.navigation").selectedValue.toString())
        sidebar.sortMenu().components.filterIsInstance<JMenuItem>().single { it.text == "分卷排序" }.doClick(0)
        assertEquals(listOf(CatalogAction.BOOK, CatalogAction.ADD_CHAPTER, CatalogAction.ADD_VOLUME, CatalogAction.SORT), actions)
        sidebar.showBook(BookDraft(title = "空书"), ShelfMeta(), null)
        assertFalse(buttons[2].isEnabled)
    }

    @Test fun singleVolumeSortPreservesChapterSelectionTextAndUndo() = SwingUtilities.invokeAndWait {
        val changes = mutableListOf<BookDraft>()
        val editor = EditorPanel { changes += it }
        editor.open(book.copy(volumes = listOf(first), chapters = listOf(a, c)))
        val sidebar = editor.named<EditorNavigator>("editor.sidebar")
        val rows = editor.named<JList<*>>("editor.navigation")
        assertTrue(sidebar.named<JButton>("editor.sort").isEnabled)
        editor.appendToChapter("乙")
        fun menu() = sidebar.sortMenu().components.filterIsInstance<JMenuItem>()
        assertEquals(listOf("正序", "倒序"), menu().map { it.text })
        menu().last().doClick(0)
        assertTrue(menu().last().isSelected)
        assertEquals(listOf(first.title, c.title, a.title, "新建章节"), rows.titles())
        assertEquals(a.title, rows.selectedValue.toString())
        assertEquals("甲乙", editor.activeChapter()?.content)
        menu().first().doClick(0)
        assertEquals(listOf(first.title, a.title, c.title, "新建章节"), rows.titles())
        assertEquals(1, changes.size)
        editor.button("撤销").doClick(0)
        assertEquals("甲", editor.activeChapter()?.content)
    }

    @Test fun narrowWorkspaceKeepsTitleAboveActionsWithoutChangingText() = SwingUtilities.invokeAndWait {
        setupUi()
        val editor = EditorPanel { fail("调整宽度时不应更改书稿") }
        editor.open(book)
        val title = editor.named<JTextField>("editor.title")
        val actions = editor.button("撤销").parent
        editor.focusSearch()
        for (width in listOf(580, 1100, 580)) {
            editor.size = Dimension(width, 520)
            editor.layoutAll()
            assertTrue(editor.named<JTextField>("editor.query").width >= 120)
            assertTrue(editor.named<JTextField>("editor.replacement").width >= 120)
            assertTrue(title.width >= 220)
            assertFalse(title.bounds.intersects(actions.bounds))
            assertTrue(actions.bounds.maxY <= actions.parent.height)
            assertEquals(width == 580, actions.y >= title.height)
            assertEquals(a.title, title.text)
        }
    }

    @Test fun searchButtonsFitOnFirstLayoutWhenOpeningAndClosingAssistant() = SwingUtilities.invokeAndWait {
        setupUi()
        val editor = EditorPanel { fail("切换侧栏时不应改写正文") }
        editor.open(book)
        editor.focusSearch()
        val query = editor.named<JTextField>("editor.query")
        query.text = "甲"
        for (width in listOf(896, 580, 896, 580)) {
            editor.size = Dimension(width, 526)
            editor.doLayout()
            editor.tree().filterIsInstance<Container>().forEach { it.doLayout() }
            for (caption in listOf("上一个", "下一个", "替换", "全部替换", "关闭")) {
                val button = editor.button(caption)
                assertTrue(caption, button.height >= button.preferredSize.height)
                assertTrue(caption, button.width >= button.preferredSize.width)
            }
            assertTrue(query.width >= 120)
            assertEquals("甲", query.text)
        }
    }

    @Test fun sidebarPreferencesAreLocalAndDoNotRewriteDraft() {
        val root = temp.newFolder().toPath()
        Library.open(root).use { lib ->
            lib.save(book)
            lib.shelfData.update { it.copy(sidebarCollapsed = true, sidebarWidth = 497) }
            assertFalse(Files.readString(root.resolve("books/${book.id}.json")).contains("sidebarWidth"))
        }
        Library.open(root).use { lib ->
            assertTrue(lib.shelfData.state.sidebarCollapsed)
            assertEquals(497, lib.shelfData.state.sidebarWidth)
            assertEquals(book, lib.shelf().single())
        }
    }

    private fun JList<*>.titles() = (0 until model.size).map { model.getElementAt(it).toString() }
    private fun JComponent.mouse(event: Int, button: Int, mods: Int, x: Int) = dispatchEvent(
        MouseEvent(this, event, 0L, mods, 3, 20, x, 200, 1, false, button)
    )
    private fun Container.tree(): Sequence<Component> = sequence {
        for (child in components) { yield(child); if (child is Container) yieldAll(child.tree()) }
    }
    private fun Container.layoutAll() {
        repeat(2) { doLayout(); tree().filterIsInstance<Container>().forEach { it.doLayout() } }
    }
    private inline fun <reified T> Container.named(name: String) = tree().filterIsInstance<T>().first { (it as Component).name == name }
    private fun Container.button(text: String) = tree().filterIsInstance<JButton>().first { it.text == text }
}
