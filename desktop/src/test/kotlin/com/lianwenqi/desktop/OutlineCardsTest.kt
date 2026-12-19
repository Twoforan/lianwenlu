package com.lianwenqi.desktop

import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftOutline
import java.awt.Component
import java.awt.Container
import java.awt.Dimension
import java.awt.event.MouseEvent
import java.awt.image.BufferedImage
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.swing.JButton
import javax.swing.JComboBox
import javax.swing.JLabel
import javax.swing.JMenuItem
import javax.swing.JScrollPane
import javax.swing.JTextArea
import javax.swing.JTextField
import javax.swing.SwingUtilities
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.*
import org.junit.Test

class OutlineCardsTest {
    private val hero = DraftOutline(category = "CHARACTER", title = "旧名", tag = "女主",
        content = """[{"n":"显示标签","v":"江月"},{"n":"身份","v":"船主"},{"n":"经历","v":"甲：乙\n风雨"}]""")
    private val friend = DraftOutline(category = "CHARACTER", title = "未央", content = "同行之人")
    private val story = DraftOutline(category = "STORY", title = "渡口", content = "夜雨\n故人重逢")
    private val original = BookDraft(title = "山河", outlines = listOf(hero, story, friend))

    @Test fun filtersPreserveExpandedRowsAndPassRealTargetsToEditor() = onEdt {
        val edits = mutableListOf<Pair<String?, String>>()
        val view = OutlineCards({ id, category -> edits.add(id to category) }, { _, _, _ -> fail("浏览不应写入书稿") })
        view.showBook(original, emptyMap(), "")
        view.click("outline.category.CHARACTER")
        assertEquals("CHARACTER", view.currentCategory)
        assertEquals(listOf(hero, friend), view.cards())
        view.click("outline.open.${hero.id}")
        val body = view.named<JTextArea>("outline.details.${hero.id}")
        assertFalse(body.isEditable)
        assertTrue(body.text.contains("甲：乙\n风雨"))
        view.showBook(original, emptyMap(), "  女主 ")
        assertEquals(listOf(hero), view.cards())
        view.activateFirst()
        view.click("outline.add")
        assertEquals(listOf(hero.id to "CHARACTER", null to "CHARACTER"), edits)
        view.showBook(original, emptyMap(), "船主")
        assertEquals(body.text, view.named<JTextArea>("outline.details.${hero.id}").text)
        view.showBook(original, emptyMap(), "找不到")
        assertTrue(view.cards().isEmpty())
        assertFalse(view.named<JButton>("outline.select").isEnabled)
        view.showBook(BookDraft(title = "新书", outlines = listOf(story)), emptyMap(), "")
        assertEquals(listOf(story), view.cards())
        view.click("outline.edit.${story.id}")
        assertEquals(story.id to "STORY", edits.last())
    }

    @Test fun batchMoveAndDeleteAreScopedToVisibleItems() = onEdt {
        var book = original
        var writes = 0
        lateinit var view: OutlineCards
        view = OutlineCards({ _, _ -> fail("多选不应打开编辑窗口") }) { all, templates, order ->
            writes++
            book = book.copy(outlines = all)
            view.showBook(book, templates, "", order = order)
        }
        view.showBook(book, emptyMap(), "")
        view.click("outline.category.CHARACTER")
        view.click("outline.select")
        assertFalse(view.named<JButton>("outline.select.move").isEnabled)
        view.click("outline.select.all")
        assertEquals("已选 2 条", view.named<JLabel>("outline.selectedCount").text)
        view.showBook(book, emptyMap(), "女主")
        assertEquals("已选 1 条", view.named<JLabel>("outline.selectedCount").text)
        view.submitSelection(listOf(hero), "WORLD")
        assertEquals(listOf(hero.copy(category = "WORLD"), story, friend), book.outlines)
        assertEquals(listOf(friend), view.cards())
        view.click("outline.select")
        view.click("outline.open.${friend.id}")
        view.submitSelection(listOf(friend), null)
        assertEquals(listOf(hero.copy(category = "WORLD"), story), book.outlines)
        assertEquals(2, writes)
        assertTrue(view.cards().isEmpty())
    }

    @Test fun categoryEditsPublishOneSnapshotWithTemplatesAndUnrelatedItemsIntact() = onEdt {
        var book = original
        var templates = mapOf("CHARACTER" to OutlineTemplate(listOf("出身", "住址"), true), "旅程" to OutlineTemplate())
        val start = templates
        var changes = 0
        lateinit var view: OutlineCards
        view = OutlineCards({ _, _ -> fail() }) { items, next, order ->
            book = book.copy(outlines = items)
            templates = next
            changes++
            view.showBook(book, next, "", order = order)
        }
        view.showBook(book, templates, "")
        view.click("outline.pin.${hero.id}")
        view.click("outline.update.${hero.id}")
        assertTrue(book.outlines.first().let { it.pinned && it.updatable })
        assertFalse(book.outlines.last().pinned)
        view.categoryMenu("CHARACTER").components.filterIsInstance<JMenuItem>().first { it.text == "常驻化" }.doClick(0)
        assertTrue(book.outlines.last().pinned)
        view.changeCategory("CHARACTER", "船员")
        assertEquals(4, changes)
        assertEquals(listOf("船员", "STORY", "船员"), book.outlines.map { it.category })
        assertEquals(start["CHARACTER"], templates["船员"])
        assertNull(templates["CHARACTER"])
        assertEquals(story, book.outlines[1])
        view.changeCategory(null, "地点")
        assertTrue("地点" in templates)
        assertEquals("地点", view.currentCategory)
        view.changeCategory("船员", null)
        assertEquals(listOf(story), book.outlines)
        assertEquals(setOf("旅程", "地点"), templates.keys)
        assertEquals(6, changes)
    }

    @Test fun removingDuplicateFieldsKeepsUnknownKeysWithTheirOriginalRows() = onEdt {
        val source = hero.copy(content = """[{"n":"经历","v":"甲","x":1},{"n":"经历","v":"乙","x":2},{"n":"显示标签","v":"江月","key":"head"}]""")
        val form = OutlineForm(source, false, emptyMap())
        assertEquals(source, form.result())
        form.removeRow(0)
        form.named<JTextField>("outline.field.name.0").text = "去向"
        form.named<JTextArea>("outline.field.value.0").text = "第一站：西村\n第二站：江口"
        form.titleInput.text = "江月明"
        form.click("outline.field.add")
        form.named<JTextField>("outline.field.name.1").text = "称谓"
        val result = form.result()
        assertEquals(source.id, result.id)
        val objects = Json.parseToJsonElement(result.content).jsonArray.map { it.jsonObject }
        val kept = objects.single { it["n"]?.jsonPrimitive?.content == "去向" }
        assertEquals("2", kept["x"]?.jsonPrimitive?.content)
        assertEquals("第一站：西村\n第二站：江口", kept["v"]?.jsonPrimitive?.content)
        assertEquals("江月明", objects.single { "key" in it }["v"]?.jsonPrimitive?.content)
        assertEquals(1, objects.count { "x" in it })
        val legacy = story.copy(content = "[旧记录]：\n南岸：一\n 北岸：二")
        val old = OutlineForm(legacy, false, emptyMap())
        assertEquals(legacy, old.result())
        old.named<JTextArea>("outline.field.value.0").append("！")
        assertEquals(legacy.content + "！", old.result().content)
    }

    @Test fun categoryDefaultsAndPrivateTemplateDoNotDiscardTyping() = onEdt {
        var saved = emptyMap<String, OutlineTemplate>()
        val custom = OutlineTemplate(listOf("地点", "季节"), pinned = true)
        val form = OutlineForm(DraftOutline(title = ""), true, mapOf("旅程" to custom), { saved = it })
        assertThrows(IllegalArgumentException::class.java) { form.result() }
        val category = form.named<JComboBox<*>>("outline.category")
        assertEquals("梗概", form.named<JTextField>("outline.field.name.0").text)
        category.selectedItem = "人设"
        assertEquals("经历", form.named<JTextField>("outline.field.name.2").text)
        category.selectedItem = "旅程"
        assertEquals("地点", form.named<JTextField>("outline.field.name.0").text)
        form.named<JTextArea>("outline.field.value.0").text = "西村"
        form.named<JTextField>("outline.field.name.1").text = "时间"
        form.click("outline.template.save")
        assertEquals(custom.copy(fields = listOf("地点", "时间")), saved["旅程"])
        category.selectedItem = "世界观"
        form.titleInput.text = "江畔"
        form.named<JTextField>("outline.tag").text = "江南"
        val result = form.result()
        assertEquals("WORLD", result.category)
        assertEquals("江南", result.tag)
        assertEquals(listOf("地点" to "西村", "时间" to ""), EditorOutlineFields(result).fields)
        assertEquals(setOf("旅程"), saved.keys)
        form.removeRow(1)
        form.removeRow(0)
        category.selectedItem = "故事大纲"
        assertTrue(EditorOutlineFields(form.result()).fields.isEmpty())
    }

    @Test fun expandedCardsKeepWhiteSurfaceAndSelectionKeepsContentAndHeight() = onEdt {
        val view = OutlineCards({ _, _ -> fail() }, { _, _, _ -> fail() })
        view.showBook(original, emptyMap(), "")
        view.size = Dimension(324, 680)
        view.click("outline.open.${hero.id}")
        fun measure(): Int {
            repeat(3) { view.layoutTree() }
            val body = view.named<JTextArea>("outline.details.${hero.id}")
            assertEquals(java.awt.Color.WHITE, body.background)
            assertEquals(body.background, body.parent.background)
            val card = view.named<OutlineCard>("outline.item.${hero.id}")
            assertEquals(body.background, card.background)
            assertTrue(card.tree().filterIsInstance<JLabel>().any { it.text == "江" })
            return card.height
        }
        val height = measure()
        view.click("outline.select")
        view.click("outline.open.${hero.id}")
        assertEquals(height, measure())
        assertEquals("已选 1 条", view.named<JLabel>("outline.selectedCount").text)
        view.click("outline.select.exit")
        assertEquals(height, measure())
    }

    @Test fun expandedTagsOnlyScrollWhenTheyExceedAvailableHeight() = onEdt {
        val view = OutlineCards({ _, _ -> fail() }, { _, _, _ -> fail() })
        view.size = Dimension(364, 760)
        val templates = mapOf("伏笔" to OutlineTemplate(), "地名" to OutlineTemplate())
        view.showBook(original, templates, "")
        view.click("outline.category.toggle")
        fun strip(): OutlineCategoryStrip {
            repeat(4) { view.layoutTree() }
            return view.named("outline.categories")
        }
        val short = strip()
        assertTrue(short.components.all { short.visibleRect.contains(it.bounds) })
        assertFalse((short.parent.parent as JScrollPane).verticalScrollBar.isVisible)
        view.showBook(original, (1..50).associate { "分类$it" to OutlineTemplate() }, "")
        val long = strip()
        assertTrue((long.parent.parent as JScrollPane).verticalScrollBar.isVisible)
        assertTrue(long.components.all { it.isVisible && it.bounds.maxX <= long.width })
        long.scrollRectToVisible(long.components.last().bounds)
        assertTrue(long.visibleRect.contains(long.components.last().bounds))
    }

    @Test fun longPressReordersWrappedTagsWithoutChangingFilterOrDraft() {
        val held = CountDownLatch(1)
        lateinit var view: OutlineCards
        lateinit var source: JButton
        var saved = emptyList<String>()
        SwingUtilities.invokeAndWait {
            setupUi()
            view = OutlineCards({ _, _ -> fail() }) { items, templates, order ->
                assertEquals(original.outlines, items)
                saved = order
                view.showBook(original, templates, "", order = order)
            }
            view.size = Dimension(310, 640)
            view.showBook(original, emptyMap(), "")
            view.click("outline.category.CHARACTER")
            view.click("outline.category.toggle")
            repeat(3) { view.layoutTree() }
            val strip = view.named<OutlineCategoryStrip>("outline.categories")
            assertTrue(strip.components.all { it.isVisible && it.width > 0 && strip.visibleRect.contains(it.bounds) })
            source = view.named("outline.category.WORLD")
            assertTrue(source.y > 1)
            var pressed = false
            source.model.addChangeListener {
                if (source.model.isPressed) pressed = true else if (pressed) held.countDown()
            }
            source.dispatchEvent(MouseEvent(source, MouseEvent.MOUSE_PRESSED, System.currentTimeMillis(),
                MouseEvent.BUTTON1_DOWN_MASK, 8, 10, 1, false, MouseEvent.BUTTON1))
        }
        assertTrue(held.await(3, TimeUnit.SECONDS))
        SwingUtilities.invokeAndWait {
            val storyTab = view.named<JButton>("outline.category.STORY")
            val point = SwingUtilities.convertPoint(storyTab, 4, 12, source)
            source.dispatchEvent(MouseEvent(source, MouseEvent.MOUSE_DRAGGED, System.currentTimeMillis(),
                MouseEvent.BUTTON1_DOWN_MASK, point.x, point.y, 0, false))
            source.dispatchEvent(MouseEvent(source, MouseEvent.MOUSE_RELEASED, System.currentTimeMillis(),
                0, point.x, point.y, 1, false, MouseEvent.BUTTON1))
            assertEquals(listOf("WORLD", "STORY", "CHARACTER", "INSPIRATION"), saved)
            assertEquals("CHARACTER", view.currentCategory)
            assertEquals(listOf(hero, friend), view.cards())
            repeat(3) { view.layoutTree() }
            val tags = view.named<OutlineCategoryStrip>("outline.categories").components
            assertEquals("outline.category.ALL", tags[0].name)
            assertEquals("outline.category.WORLD", tags[1].name)
            view.click("outline.category.toggle")
            repeat(3) { view.layoutTree() }
            assertTrue(view.named<JButton>("outline.category.CHARACTER").isVisible)
            assertFalse(view.named<JButton>("outline.category.INSPIRATION").isVisible)
        }
    }

    @Test fun categoryOverflowKeepsCurrentTabVisibleAcrossResizes() = onEdt {
        val key = "旧城街巷和渡口周边的地理资料"
        val view = OutlineCards({ _, _ -> fail() }, { _, _, _ -> fail() })
        view.showBook(original, mapOf(key to OutlineTemplate()), "")
        view.click("outline.category.$key")
        val strip = view.named<javax.swing.JPanel>("outline.categories")
        for (width in listOf(292, 372, 820, 292)) {
            view.size = Dimension(width, 500)
            repeat(2) { view.layoutTree() }
            val selected = strip.named<JButton>("outline.category.$key")
            assertTrue(selected.isVisible && selected.isSelected)
            assertFalse(view.tree().any { it.name == "outline.category.picker" || it.name == "outline.category.more" })
            assertTrue(view.named<JButton>("outline.category.toggle").isVisible)
            val visible = strip.components.filter { it.isVisible }.sortedBy { it.x }
            assertTrue(visible.all { it.x >= 0 && it.width > 0 && it.bounds.maxX <= strip.width })
            assertTrue(visible.zipWithNext().none { (a, b) -> a.bounds.intersects(b.bounds) })
        }
    }

    @Test fun narrowWideAndDarkCardsFitAndRevealAcrossPages() = onEdt {
        val notes = List(37) { DraftOutline(title = "第${it}条长标题".repeat(12), content = "词条：要点\n第二行", order = it) }
        val book = original.copy(outlines = notes)
        for (night in listOf(false, true)) {
            setupUi(night)
            val view = OutlineCards({ _, _ -> fail() }, { _, _, _ -> fail() })
            view.showBook(book, emptyMap(), "", notes.last().id)
            assertTrue(notes.last() in view.cards())
            view.click("outline.previous")
            assertTrue(notes.first() in view.cards())
            view.click("outline.expand.${notes.first().id}")
            assertEquals(palette.card, view.named<JTextArea>("outline.details.${notes.first().id}").background)
            for (size in listOf(Dimension(292, 510), Dimension(700, 730))) {
                view.size = size
                repeat(3) { view.layoutTree() }
                val image = BufferedImage(size.width, size.height, BufferedImage.TYPE_INT_RGB)
                image.createGraphics().let { try { view.printAll(it) } finally { it.dispose() } }
                val cards = view.tree().filterIsInstance<OutlineCard>().toList()
                val contentWidth = view.named<JScrollPane>("outline.scroll").viewport.width
                assertTrue(contentWidth > 230)
                assertTrue(cards.all { it.width == contentWidth && it.height > 100 })
                assertTrue(cards.zipWithNext().none { (a, b) -> a.bounds.intersects(b.bounds) })
                for (id in listOf("outline.add", "outline.select", "outline.edit.${notes.first().id}")) {
                    val button = view.named<JButton>(id)
                    assertTrue(button.height >= 28 && button.width > 30)
                    assertTrue(button.x >= 0 && button.x + button.width <= button.parent.width)
                }
            }
        }
    }

    private fun onEdt(block: () -> Unit) = SwingUtilities.invokeAndWait {
        setupUi()
        try { block() } finally { setupUi() }
    }
    private fun Container.layoutTree() {
        doLayout()
        components.filterIsInstance<Container>().forEach { it.layoutTree() }
    }
    private fun Container.tree(): Sequence<Component> = sequence {
        for (c in components) {
            yield(c)
            if (c is Container) yieldAll(c.tree())
        }
    }
    private fun Container.cards() = tree().filterIsInstance<OutlineCard>().map { it.item }.toList()
    private inline fun <reified T> Container.named(id: String): T = tree().filterIsInstance<T>().first { (it as Component).name == id }
    private fun Container.click(id: String) = named<JButton>(id).doClick(0)
}
