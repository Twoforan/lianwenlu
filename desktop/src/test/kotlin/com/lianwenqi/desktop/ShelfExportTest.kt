package com.lianwenqi.desktop

import com.lianwenqi.desktop.ShelfExportFormat.BY_TAG
import com.lianwenqi.desktop.ShelfExportFormat.OUTLINES
import com.lianwenqi.desktop.ShelfExportFormat.PDF
import com.lianwenqi.desktop.ShelfExportFormat.TXT
import com.lianwenqi.desktop.ShelfExportFormat.WORD
import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftChapter
import com.lianwenqi.sync.DraftOutline
import com.lianwenqi.sync.DraftVolume
import java.awt.datatransfer.Clipboard
import java.awt.datatransfer.ClipboardOwner
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipFile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ShelfExportTest {
    @get:Rule val temp = TemporaryFolder()
    private val root by lazy { temp.newFolder("书库").toPath().toRealPath() }
    private val out by lazy { Files.createDirectory(root.resolve("exports")) }
    private val first = DraftVolume(title = "上卷", order = 1)
    private val last = DraftVolume(title = "下卷", order = 2)
    private val fields = """[{"n":"显示标签","v":"小青"},{"n":"背景","v":"甲：乙\n新行","extra":true}]"""
    private val book = BookDraft(title = "月&星", intro = "简介", volumes = listOf(last, first, DraftVolume(title = "空卷")),
        chapters = listOf(
            DraftChapter(title = "后记", content = "尾声", order = -1),
            DraftChapter(volumeId = first.id, title = "<二>", content = "次章", order = 3),
            DraftChapter(volumeId = last.id, title = "三", content = "正文🌙", order = 2),
            DraftChapter(volumeId = first.id, title = "一", content = "甲\r\n\r\n<乙>&", summary = "私密梗概", order = 1)
        ),
        outlines = listOf(
            DraftOutline(title = "旧记录", category = "WORLD", tag = "", content = "旧版：文本\n原样保留"),
            DraftOutline(title = "次要", category = "CHARACTER", tag = "人物", content = "备注", order = 2),
            DraftOutline(title = "主角", category = "CHARACTER", tag = " 人物 ", content = fields, order = 1,
                updatable = true, pinned = true)
        ))

    private fun save(format: ShelfExportFormat, draft: BookDraft = book): Path =
        requireNotNull(saveShelfExport(root, out.resolve(format.fileName(draft.title)), draft, format))

    @Test fun txtMatchesMobileGroupsAndWordEscapesHtml() {
        assertEquals("月&星\n\n简介\n\n上卷\n\n一\n甲\r\n\r\n<乙>&\n\n<二>\n次章\n\n下卷\n\n三\n正文🌙\n\n后记\n尾声\n\n",
            Files.readString(save(TXT)))
        val doc = Files.readString(save(WORD))
        assertTrue(doc.contains("charset=utf-8"))
        assertTrue(doc.contains("<h1>月&amp;星</h1>"))
        assertTrue(doc.contains("<h2>&lt;二&gt;</h2>"))
        assertTrue(doc.contains("&lt;乙&gt;&amp;</p>"))
        assertTrue(doc.contains("&nbsp;"))
        assertFalse(doc.contains("私密梗概"))
        assertFalse(doc.contains("旧记录"))
    }

    @Test fun worldBookMatchesMobileFieldTypesAndPreservesEmbeddedJsonAsText() {
        val json = Json.parseToJsonElement(Files.readString(save(OUTLINES))).jsonObject
        assertEquals(setOf("bookId", "bookTitle", "bookIntro", "items"), json.keys)
        assertFalse(json.getValue("bookId").jsonPrimitive.isString)
        assertTrue(json.getValue("bookId").jsonPrimitive.long > 0)
        assertEquals(book.title, json.getValue("bookTitle").jsonPrimitive.content)
        assertEquals(book.intro, json.getValue("bookIntro").jsonPrimitive.content)
        val items = json.getValue("items").jsonArray.map { it.jsonObject }
        assertEquals(listOf("主角", "次要", "旧记录"), items.map { it.getValue("title").jsonPrimitive.content })
        assertEquals(3, items.map { it.getValue("id").jsonPrimitive.long }.distinct().size)
        val head = items.first()
        assertEquals(setOf("id", "category", "tag", "title", "content", "sortOrder", "updatable", "pinned"), head.keys)
        assertFalse(head.getValue("id").jsonPrimitive.isString)
        assertEquals(fields, head.getValue("content").jsonPrimitive.content)
        assertEquals(" 人物 ", head.getValue("tag").jsonPrimitive.content)
        assertEquals(1, head.getValue("sortOrder").jsonPrimitive.int)
        assertTrue(head.getValue("pinned").jsonPrimitive.boolean)
        assertTrue(head.getValue("updatable").jsonPrimitive.boolean)
        assertEquals(book.outlines.first().content, items.last().getValue("content").jsonPrimitive.content)
        val zip = readZip(save(BY_TAG, book.copy(outlines = book.outlines.reversed())))
        assertEquals(setOf("人物.json", "未分类.json"), zip.keys)
        for (part in zip.values) assertEquals(json["bookId"], part["bookId"])
        assertEquals(items.take(2), zip.getValue("人物.json").getValue("items").jsonArray.toList())
        assertEquals(items.last(), zip.getValue("未分类.json").getValue("items").jsonArray.single())
    }

    private fun readZip(path: Path): Map<String, JsonObject> = ZipFile(path.toFile()).use { zip ->
        zip.entries().asSequence().associate { entry ->
            val text = zip.getInputStream(entry).bufferedReader().use { it.readText() }
            entry.name to Json.parseToJsonElement(text).jsonObject
        }
    }

    @Test fun tagNamesPreventTraversalReservedDevicesAndCaseOrTruncationCollisions() {
        val tags = listOf("A/b", "a:b", "a_b_2", "a?b", "CON.a", "..\\危险", "x".repeat(59) + "🌙", "x".repeat(59) + "🌟")
        val draft = book.copy(outlines = tags.map { DraftOutline(title = it, tag = it) })
        val docs = readZip(save(BY_TAG, draft))
        assertEquals(tags.size, docs.keys.map { it.lowercase() }.distinct().size)
        assertTrue("a_b_2.json" in docs)
        assertTrue("_CON.a.json" in docs)
        for (name in docs.keys) {
            assertFalse('/' in name || '\\' in name || ':' in name || '\uFFFD' in name)
            assertTrue(name.removeSuffix(".json").length <= 60)
        }
        assertEquals(tags.toSet(), docs.values.map { it.getValue("items").jsonArray.single().jsonObject.getValue("tag").jsonPrimitive.content }.toSet())
        assertEquals("_Lpt1.txt", TXT.fileName("Lpt1"))
    }

    @Test fun emptyWorldBookStillHasOneUnclassifiedJson() {
        val empty = book.copy(outlines = emptyList())
        val docs = readZip(save(BY_TAG, empty))
        assertEquals(setOf("未分类.json"), docs.keys)
        assertTrue(docs.values.single().getValue("items").jsonArray.isEmpty())
        assertEquals(Json.parseToJsonElement(Files.readString(save(OUTLINES, empty))), docs.values.single())
    }

    @Test fun protectsLibraryBeforeAskingForConsent() {
        for (name in listOf("books", "backups", "covers")) Files.createDirectory(root.resolve(name))
        for (name in listOf("books/${book.id}.json", "backups/${book.id}.previous.json", "covers/cover.json", "desktop.id", "shelf.json")) {
            val file = Files.writeString(root.resolve(name), "旧数据")
            assertThrows(IllegalArgumentException::class.java) {
                saveShelfExport(root, file, book, OUTLINES) { error("书库内不得弹出覆盖确认") }
            }
            assertEquals("旧数据", Files.readString(file))
        }
        assertThrows(IllegalArgumentException::class.java) { saveShelfExport(root, out.resolve("../books/新档"), book, OUTLINES) }
        assertThrows(IllegalArgumentException::class.java) { saveShelfExport(root, out.resolve("NUL.txt"), book, TXT) }
        assertTrue(Files.notExists(root.resolve("books/新档.json")))
    }

    @Test fun rechecksTargetAfterOverwriteConsentAndCleansUp() {
        val other = temp.newFolder("另存").toPath().toRealPath()
        val requested = other.resolve("文件")
        val actual = Files.writeString(other.resolve("文件.txt"), "旧")
        assertNull(saveShelfExport(root, requested, book, TXT) { assertEquals(actual, it); false })
        assertEquals("旧", Files.readString(actual))
        assertThrows(IllegalStateException::class.java) {
            saveShelfExport(root, requested, book, TXT) { Files.writeString(it, "已被其他程序改写"); true }
        }
        assertEquals("已被其他程序改写", Files.readString(actual))
        assertEquals(actual, saveShelfExport(root, requested, book, TXT) { true })
        assertTrue(Files.readString(actual).startsWith(book.title))
        assertEquals(listOf(actual), Files.list(other).use { it.toList() })
        assertEquals("另存.TXT", saveShelfExport(root, other.resolve("另存.TXT"), book, TXT)?.fileName.toString())
    }

    @Test fun shareUsesOnlyTheFileListFlavorAndDoesNotReplaceAnEarlierCopy() {
        val clipboard = Clipboard("本地测试")
        val path = copyShelfTxt(root, book, clipboard)
        assertEquals(listOf(DataFlavor.javaFileListFlavor), clipboard.availableDataFlavors.toList())
        assertEquals(listOf(path.toFile()), clipboard.getData(DataFlavor.javaFileListFlavor))
        assertEquals(Files.readString(save(TXT)), Files.readString(path))
        val second = copyShelfTxt(root, book.copy(intro = "新版本"), clipboard)
        assertNotEquals(path, second)
        assertFalse(Files.readString(path).contains("新版本"))
        assertTrue(Files.readString(second).contains("新版本"))
    }

    @Test fun busyClipboardLeavesNoPlainTextBehind() {
        val busy = object : Clipboard("占用") {
            override fun setContents(contents: Transferable, owner: ClipboardOwner?) { error("正在使用") }
        }
        assertThrows(IOException::class.java) { copyShelfTxt(root, book, busy) }
        assertEquals(0L, Files.list(root).use { it.count() })
    }

    @Test fun pdfSpansPagesHasChineseUnicodeMapsAndValidByteOffsets() {
        val different = (0x4E00..0x4F20).joinToString("") { it.toChar().toString() }
        val text = different + "中文分页🌙。".repeat(1100) + "\r\n最后一段"
        val doc = Files.readString(save(PDF, book.copy(chapters = listOf(DraftChapter(title = "章", content = text)))), Charsets.ISO_8859_1)
        assertTrue(doc.startsWith("%PDF-1.4"))
        assertTrue(doc.endsWith("%%EOF\n"))
        assertTrue(doc.contains("/MediaBox [0 0 595 842]"))
        assertTrue(Regex("/Type /Page ").findAll(doc).count() > 1)
        assertTrue(Regex("/ToUnicode ").findAll(doc).count() >= 2)
        assertTrue(doc.contains("<4e2d>"))
        assertTrue(doc.contains("<d83cdf19>"))
        val xref = doc.substringAfterLast("startxref\n").substringBefore('\n').toInt()
        val table = doc.substring(xref).lineSequence().toList()
        assertEquals("xref", table.first())
        for (id in 1 until table[1].substringAfter(' ').toInt()) {
            val position = table[id + 2].take(10).toInt()
            assertTrue("PDF indirect object $id", doc.startsWith("$id 0 obj\n", position))
        }
    }

    @Test fun emptyBodyDoesNotAddBlankPdfPages() {
        val pdf = Files.readString(save(PDF, BookDraft(title = "仅书名")), Charsets.ISO_8859_1)
        assertEquals(1, Regex("/Type /Page ").findAll(pdf).count())
    }
}
