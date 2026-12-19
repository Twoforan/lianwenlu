package com.lianwenqi.desktop

import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftChapter
import com.lianwenqi.sync.DraftVolume
import java.awt.Component
import java.awt.Container
import java.awt.Dimension
import java.awt.image.BufferedImage
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JTextArea
import javax.swing.SwingUtilities
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ShelfUiTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun primaryHoverRingStaysInsideAllFourEdges() = SwingUtilities.invokeAndWait {
        val buttons = listOf(shelfButton("", tone = Tone.PRIMARY) {}, StudioButton(kind = StudioButtonKind.PRIMARY))
        for (button in buttons) for (scale in listOf(1.0, 1.25, 1.5, 2.0)) {
            button.setSize(96, 36)
            val w = (button.width * scale).toInt()
            val h = (button.height * scale).toInt()
            fun render(hover: Boolean): BufferedImage {
                button.model.isRollover = hover
                val image = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
                val g = image.createGraphics()
                g.scale(scale, scale)
                button.paint(g)
                g.dispose()
                return image
            }
            val idle = render(false)
            val hovered = render(true)
            val cleared = render(false)
            val d = (3 * scale).toInt()
            fun checkRing(x: Int, y: Int) {
                assertNotEquals(idle.getRGB(x, y), hovered.getRGB(x, y))
                assertEquals(idle.getRGB(x, y), cleared.getRGB(x, y))
            }
            for (x in w / 4..3 * w / 4) {
                checkRing(x, d)
                checkRing(x, h - d - 1)
            }
            for (y in h / 3..2 * h / 3) {
                checkRing(d, y)
                checkRing(w - d - 1, y)
            }
        }
    }

    @Test fun searchModePinAndEmptyStateUseRealBooks() = withLibrary { library ->
        val data = library.shelfData
        val a = newBook("江南", "水乡")
        val b = newBook("归途", "序")
        library.save(a); library.save(b)
        var opened: BookDraft? = null
        var previewed: BookDraft? = null
        val shelf = ShelfPanel(library, ShelfImages(), { opened = it }, { previewed = it }, {}, {})
        shelf.render(720, 560)
        assertEquals(2, shelf.find<BookTile>().size)
        shelf.query = "  江南 "
        assertEquals(a, shelf.find<BookTile>().single().book)
        shelf.find<BookTile>().single().doClick(0)
        assertEquals(a, opened)
        shelf.button("切换到预览模式").doClick(0)
        assertTrue(data.state.previewMode)
        shelf.find<BookTile>().single().doClick(0)
        assertEquals(a, previewed)
        shelf.button("置顶本书").doClick(0)
        assertTrue(data.meta(a.id).pinned)
        shelf.button("图墙模式").doClick(0)
        shelf.query = ""
        assertFalse(data.state.listMode)
        assertEquals(a, shelf.find<BookTile>().first().book)
        shelf.query = "不存在的书名"
        assertTrue(shelf.find<BookTile>().isEmpty())
        shelf.button("查看全部书籍").doClick(0)
        assertEquals(2, shelf.find<BookTile>().size)
        assertEquals(2, library.shelf().size)
    }

    @Test fun narrowingSearchExcludesHiddenBooksFromBatchActions() = withLibrary { library ->
        listOf("春雨", "春风", "秋水").forEach { library.save(newBook(it)) }
        val shelf = ShelfPanel(library, ShelfImages(), { fail("多选不应打开书稿") }, {}, {}, {})
        shelf.shelfMenu().components.filterIsInstance<javax.swing.JMenuItem>().single { it.text == "批量管理" }.doClick(0)
        assertFalse(shelf.button("删除").isEnabled)
        shelf.button("全选").doClick(0)
        assertEquals(3, shelf.find<BookTile>().count { it.isSelected })
        shelf.query = "春"
        assertTrue(shelf.find<JLabel>().any { it.text == "已选 2 本" })
        shelf.button("图墙模式").doClick(0)
        shelf.query = ""
        assertEquals(setOf("春雨", "春风"), shelf.find<BookTile>().filter { it.isSelected }.map { it.book.title }.toSet())
        shelf.find<BookTile>().single { it.book.title == "秋水" }.doClick(0)
        shelf.button("取消全选").doClick(0)
        assertFalse(shelf.button("移至分组").isEnabled)
        shelf.button("退出批量管理").doClick(0)
        assertTrue(shelf.find<BookTile>().none { it.isSelected })
        assertEquals(3, library.shelf().size)
    }

    @Test fun previewRespectsVolumeOrderAndNeverMutatesTheBook() = withLibrary {
        val volume = DraftVolume(title = "卷一")
        val first = DraftChapter(title = "第一章", volumeId = volume.id, content = "风从江上来。")
        val second = DraftChapter(title = "后记", content = "终章")
        val book = BookDraft(title = "江上", volumes = listOf(volume), chapters = listOf(second, first))
        var action = ""
        val editor = EditorPanel { fail("预览跳转不应改写正文") }
        editor.open(book)
        val preview = BookPreview(book, { action = "back" }) { id ->
            editor.openBook(book, ShelfMeta(), id)
            action = "edit"
        }
        val body = preview.find<JTextArea>().single()
        assertFalse(body.isEditable)
        assertEquals(first.content, body.text)
        assertFalse(preview.button("上一章").isEnabled)
        preview.button("下一章").doClick(0)
        assertEquals(second.content, body.text)
        assertFalse(preview.button("下一章").isEnabled)
        preview.button("进入详情").doClick(0)
        assertEquals("edit", action)
        assertEquals(second, editor.activeChapter())
        preview.button("返回书架").doClick(0)
        assertEquals("back", action)
    }

    @Test fun standaloneChatRetainsDraftAndNeverOffersBookActionsAcrossThemes() = withLibrary { library ->
        val config = SessionModel().apply { name = "本地模型" }
        val chat = AssistantPanel(null, config, library.shelfData)
        chat.refreshProfile()
        val prompt = chat.find<JTextArea>().first { it.accessibleContext.accessibleName == "写作要求" }
        prompt.text = "保留本次输入"
        for (night in listOf(true, false)) {
            setupUi(night)
            chat.refreshTheme()
            chat.render(710, 565)
            assertEquals("保留本次输入", prompt.text)
            assertTrue(chat.find<JButton>().any { it.text == "AI 聊天" })
            assertFalse(prompt.isOpaque)
            assertTrue(chat.find<JButton>().none { it.isVisible && it.text in setOf("追加到本章", "追加到正文", "写入正文") })
            assertTrue(chat.find<javax.swing.JCheckBox>().none { it.isVisible })
            assertTrue(chat.find<JButton>().any { it.text == config.name })
        }
    }

    @Test fun navigationAndBothLayoutsFitAtMinimumAndNormalWidths() = withLibrary { library ->
        val data = library.shelfData
        var selected = HomePage.SHELF
        val rail = navigationRail(HomePage.SHELF, null, { selected = it }, {}, {})
        for (page in HomePage.entries) {
            rail.button(page.title).doClick(0)
            assertEquals(page, selected)
        }
        val shelf = ShelfPanel(library, ShelfImages(), {}, {}, {}, {})
        shelf.render(706, 574)
        assertTrue(shelf.find<JLabel>().any { it.text == "开始你的第一本书" })
        val books = List(9) { newBook("第${it + 1}本书") }
        books.forEach { library.save(it) }
        shelf.refresh()
        for (list in listOf(true, false)) {
            data.update { it.copy(listMode = list) }
            shelf.refresh()
            for (width in listOf(706, 980, 1500)) {
                shelf.render(width, 600)
                val cards = shelf.find<BookTile>()
                assertEquals(9, cards.size)
                assertTrue(cards.all { it.width in 130..width && it.height >= 126 })
                for ((a, b) in cards.zipWithNext()) assertFalse(a.bounds.intersects(b.bounds))
                assertTrue(cards.all { it.x + it.width <= it.parent.width })
                assertEquals(list && width == 706, cards.first().y != cards[1].y)
            }
        }
    }

    @Test fun wallUsesCurrentViewportOnFirstLayoutAndAfterResize() = withLibrary { library ->
        repeat(10) { library.save(newBook("作品 $it")) }
        library.shelfData.update { it.copy(listMode = false) }
        val shelf = ShelfPanel(library, ShelfImages(), {}, {}, {}, {})
        val scroll = shelf.find<javax.swing.JScrollPane>().single()
        val tiles = shelf.find<ShelfTiles>().single()
        for (width in listOf(978, 706, 1500, 978)) {
            shelf.render(width, 753, passes = 1)
            val last = shelf.find<BookTile>().last()
            assertEquals(last.y + last.height, tiles.preferredSize.height)
            assertEquals(width == 706, scroll.verticalScrollBar.isVisible)
            tiles.scrollRectToVisible(last.bounds)
            assertTrue("最后一排应能滚动到完整可见", scroll.viewport.viewRect.contains(last.bounds))
        }
    }

    private fun withLibrary(test: (Library) -> Unit) {
        Library.open(temp.newFolder().toPath()).use { library ->
            SwingUtilities.invokeAndWait {
                setupUi()
                try { test(library) } finally { setupUi() }
            }
        }
    }

    private fun Container.tree(): Sequence<Component> = sequence {
        for (component in components) {
            yield(component)
            if (component is Container) yieldAll(component.tree())
        }
    }
    private inline fun <reified T> Container.find() = tree().filterIsInstance<T>().toList()
    private fun Container.button(label: String) = find<JButton>().first { it.toolTipText == label || it.text == label }

    private fun JComponent.render(width: Int, height: Int, passes: Int = 2) {
        size = Dimension(width, height)
        fun layoutTree(root: Container) {
            root.doLayout()
            root.components.filterIsInstance<Container>().forEach { layoutTree(it) }
        }
        repeat(passes) { layoutTree(this) }
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        image.createGraphics().let { g -> try { printAll(g) } finally { g.dispose() } }
    }
}
