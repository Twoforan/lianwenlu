package com.lianwenqi.app.util

import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.OutlineItem
import java.io.File
import java.nio.file.Files
import java.util.Locale
import java.util.zip.ZipFile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Real ZIP/JSON checks using only a per-test cache directory, with no database or network. */
@RunWith(AndroidJUnit4::class)
class ExportUtilOutlineZipTest {
    private lateinit var root: File
    private lateinit var context: Context
    private val book = Book(id = 42L, title = "标签导出测试", intro = "保留书籍信息")

    @Before
    fun setUp() {
        root = Files.createTempDirectory("outline-zip-test-").toFile()
        context = object : ContextWrapper(ApplicationProvider.getApplicationContext<Context>()) {
            override fun getCacheDir(): File = File(root, "cache").apply { mkdirs() }
        }
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    @Test
    fun collidingTagNamesKeepEveryGroupAndItsFullJsonContent() {
        val prefix = "长".repeat(60)
        val tags = listOf(
            "a/b", "a:b", "A/B", "a_b_2", "a_b_3", "a?b",
            prefix + "甲", prefix + "乙", prefix.take(58) + "_2",
            "", " \t ", "未分类", "未分类_2", "a/b"
        ) + List(12) { "😀".repeat(40) + it }
        val items = tags.mapIndexed { index, tag ->
            OutlineItem(
                id = index.toLong() + 1,
                bookId = book.id,
                category = if (index % 2 == 0) "人物" else "世界观",
                tag = tag,
                title = "条目 $index",
                content = "第 $index 组正文，保留原文及符号：\"quoted\"\n第二行",
                sortOrder = tags.size - index,
                updatable = index % 2 == 0,
                pinned = index % 3 == 0
            )
        }
        val expectedGroups = items.groupBy { normalizedTag(it.tag) }
        val file = ExportUtil.bookOutlinesByTagToZip(context, book, items)
        assertTrue(file.canonicalPath.startsWith(root.canonicalPath + File.separator))
        val documents = readDocuments(file)

        assertEquals(expectedGroups.size, documents.size)
        val seenGroups = HashSet<String>()
        documents.values.forEach { document ->
            assertBookMetadata(document)
            val exportedItems = document.getValue("items").jsonArray
            assertTrue(exportedItems.isNotEmpty())
            val groupTags = exportedItems.map {
                normalizedTag(it.jsonObject.getValue("tag").jsonPrimitive.content)
            }.toSet()
            assertEquals(1, groupTags.size)
            val tag = groupTags.single()
            assertTrue("each normalized tag must have its own document", seenGroups.add(tag))
            val expectedItems = expectedGroups.getValue(tag)
                .sortedWith(compareBy<OutlineItem> { it.category }.thenBy { it.sortOrder }.thenBy { it.id })
            assertEquals(JsonArray(expectedItems.map(::expectedItem)), exportedItems)
        }
        assertEquals(expectedGroups.keys, seenGroups)
        assertEquals(items.size, documents.values.sumOf { it.getValue("items").jsonArray.size })

        // Source ordering must not change which stable filename belongs to a tag group.
        val repeated = readDocuments(ExportUtil.bookOutlinesByTagToZip(context, book, items.reversed()))
        assertEquals(documents.keys.toList(), repeated.keys.toList())
        assertEquals(documents, repeated)
    }

    @Test
    fun emptyExportStillContainsOneUnclassifiedJsonDocument() {
        val file = ExportUtil.bookOutlinesByTagToZip(context, book, emptyList())
        val documents = readDocuments(file)

        assertEquals(listOf("未分类.json"), documents.keys.toList())
        val document = documents.getValue("未分类.json")
        assertBookMetadata(document)
        assertTrue(document.getValue("items").jsonArray.isEmpty())
    }

    private fun readDocuments(file: File): Map<String, JsonObject> = ZipFile(file).use { zip ->
        val documents = linkedMapOf<String, JsonObject>()
        val names = HashSet<String>()
        val entries = zip.entries()
        while (entries.hasMoreElements()) {
            val entry = entries.nextElement()
            assertFalse(entry.isDirectory)
            assertTrue(entry.name.endsWith(".json"))
            assertTrue(entry.name.removeSuffix(".json").length <= 60)
            assertFalse(entry.name.contains('/'))
            assertFalse(entry.name.contains('\\'))
            assertTrue("ZIP names must also be unique when extracted without case", names.add(entry.name.lowercase(Locale.ROOT)))
            val text = zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() }
            documents[entry.name] = Json.parseToJsonElement(text).jsonObject
        }
        documents
    }

    private fun assertBookMetadata(document: JsonObject) {
        assertEquals(book.id.toString(), document.getValue("bookId").jsonPrimitive.content)
        assertEquals(book.title, document.getValue("bookTitle").jsonPrimitive.content)
        assertEquals(book.intro, document.getValue("bookIntro").jsonPrimitive.content)
    }

    private fun expectedItem(item: OutlineItem): JsonObject = buildJsonObject {
        put("id", item.id)
        put("category", item.category)
        put("tag", item.tag)
        put("title", item.title)
        put("content", item.content)
        put("sortOrder", item.sortOrder)
        put("updatable", item.updatable)
        put("pinned", item.pinned)
    }

    private fun normalizedTag(tag: String): String = tag.trim().ifBlank { "未分类" }
}
