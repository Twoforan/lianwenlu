package com.lianwenqi.desktop

import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftChapter
import com.lianwenqi.sync.DraftOutline
import com.lianwenqi.sync.DraftVolume
import java.awt.Component
import java.awt.Container
import javax.swing.JButton
import javax.swing.JList
import javax.swing.JTextArea
import javax.swing.JTextField
import javax.swing.SwingUtilities
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorPanelTest {
    @Test fun editsAreImmediateAndSurviveNavigationAndRemoteRefresh() = SwingUtilities.invokeAndWait {
        val snapshots = mutableListOf<BookDraft>()
        val editor = EditorPanel { snapshots.add(it.validated()) }
        val volume = DraftVolume(title = "卷一")
        val a = DraftChapter(volumeId = volume.id, title = "甲", content = "开头")
        val b = DraftChapter(volumeId = volume.id, title = "乙", order = 1)
        val book = BookDraft(title = "稿", volumes = listOf(volume), chapters = listOf(b, a))
        editor.open(book)
        assertTrue(snapshots.isEmpty())
        assertEquals(a, editor.activeChapter())
        val nav = editor.named<JList<*>>("editor.navigation")
        val summary = editor.named<JTextArea>("editor.summary")
        val title = editor.named<JTextField>("editor.title")
        val body = editor.named<EditorBody>("editor.body")
        summary.text = "梗概"
        assertTrue(title.isEditable)
        editor.renameChapter()
        assertEquals("甲", title.selectedText)
        title.replaceSelection("新标题")
        title.postActionEvent()
        body.append("，正文")
        assertEquals(3, snapshots.size)
        assertEquals("梗概", snapshots.last().chapters.first().summary)
        assertEquals("新标题", snapshots.last().chapters.first().title)
        nav.selectedIndex = 2
        assertEquals(b, editor.activeChapter())
        editor.appendToChapter("另起一章")
        assertEquals(4, snapshots.size)
        nav.selectedIndex = 1
        assertEquals("开头，正文", body.text)
        val remote = snapshots.last().copy(chapters = listOf(b, a.copy(content = "同步稿")))
        editor.open(remote)
        assertEquals("同步稿", body.text)
        assertFalse(editor.button("撤销").isEnabled)
        assertEquals(4, snapshots.size)
        editor.open(BookDraft(title = "空书"))
        assertNull(editor.activeChapter())
        editor.appendToChapter("不能写入旧书")
        assertEquals(4, snapshots.size)
    }

    @Test fun filteringAndOpeningOutlineDoNotMoveTheWritingTarget() = SwingUtilities.invokeAndWait {
        val first = DraftChapter(title = "月落")
        val second = DraftChapter(title = "日出", order = 1)
        val book = BookDraft(title = "书", chapters = listOf(first, second), outlines = listOf(DraftOutline(title = "日出")))
        val changes = mutableListOf<BookDraft>()
        val editor = EditorPanel { changes.add(it) }
        editor.open(book)
        val filter = editor.named<JTextField>("editor.filter")
        filter.text = "日出"
        editor.button("作品大纲").doClick(0)
        editor.appendToChapter("月下")
        assertEquals(first.id, editor.activeChapter()?.id)
        editor.button("章节目录").doClick(0)
        filter.postActionEvent()
        assertEquals(second.id, editor.activeChapter()?.id)
        assertEquals("月下", changes.single().chapters.first().content)
        assertEquals("", changes.single().chapters.last().content)
    }

    @Test fun searchReplaceAndUndoPublishOnlyCompleteChanges() = SwingUtilities.invokeAndWait {
        val changes = mutableListOf<String>()
        val editor = EditorPanel { changes.add(it.chapters.single().content) }
        editor.open(BookDraft(title = "书", chapters = listOf(DraftChapter(title = "章", content = "晨雾，晨雾"))))
        editor.focusSearch()
        editor.named<JTextField>("editor.query").text = "晨雾"
        editor.named<JTextField>("editor.replacement").text = "暮色"
        editor.button("全部替换").doClick(0)
        editor.button("撤销").doClick(0)
        editor.button("重做").doClick(0)
        assertEquals(listOf("暮色，暮色", "晨雾，晨雾", "暮色，暮色"), changes)
        editor.appendToChapter("字".repeat(EDITOR_LIMIT))
        assertEquals(3, changes.size)
        assertEquals("暮色，暮色", editor.activeChapter()?.content)
    }

    @Test fun preservesMultilineOutlineFieldsAndLegacyText() {
        val raw = """[{"n":"显示标签","v":"清风"},{"n":"经历","v":"过去：一\n现在：二","x":7},{"n":"经历","v":""}]"""
        val structured = EditorOutlineFields(DraftOutline(title = "旧名", content = raw))
        assertEquals("清风", structured.title)
        assertEquals(listOf("经历" to "过去：一\n现在：二", "经历" to ""), structured.fields)
        assertEquals(raw, structured.encode("清风", structured.fields))
        val json = Json.parseToJsonElement(structured.encode("新名", structured.fields + ("年龄" to "17"))).jsonArray
        assertEquals("新名", json[0].jsonObject["v"]?.jsonPrimitive?.content)
        assertEquals("7", json[1].jsonObject["x"]?.jsonPrimitive?.content)
        assertEquals("年龄", json.last().jsonObject["n"]?.jsonPrimitive?.content)
        for (text in listOf("- 旧条目\n甲：乙\n\n 丙", "[日记]：第一页")) {
            val legacy = EditorOutlineFields(DraftOutline(title = "旧名字", content = text))
            assertEquals("旧名字", legacy.title)
            assertEquals(listOf("内容" to text), legacy.fields)
            assertEquals(text, legacy.encode(legacy.title, legacy.fields))
        }
    }

    @Test fun titleTemplatesCountsAndReplacementLimits() {
        assertEquals("第12章", nextEditorTitle("第%n章", listOf("第11章 夜", "第2章")))
        assertEquals("第二十卷", nextEditorTitle("第%N卷", listOf("第十九卷")))
        assertEquals(5, editorWordCount("风、雨！Hello world 42"))
        assertEquals("x.x.", replaceEditorMatches("a.a.", "a", "x"))
        assertNull(replaceEditorMatches("a".repeat(EDITOR_LIMIT), "a", "aa"))
        assertEquals("", replaceEditorMatches("a".repeat(EDITOR_LIMIT), "a", ""))
    }

    private fun Container.descendants(): Sequence<Component> = sequence {
        for (child in components) {
            yield(child)
            if (child is Container) yieldAll(child.descendants())
        }
    }

    private inline fun <reified T : Component> Container.named(name: String): T =
        descendants().filterIsInstance<T>().first { it.name == name }

    private fun Container.button(label: String) = descendants().filterIsInstance<JButton>().first { it.text == label }
}
