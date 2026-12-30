package com.lianwenqi.app.creativepersona.text

import android.content.Context
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.data.style.StyleExtractResult
import com.lianwenqi.app.data.style.StyleSample
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Exercises the actual persona import boundary with local fixtures; never calls a model. */
@RunWith(AndroidJUnit4::class)
class CreativePersonaTextImporterTest {
    private lateinit var importer: CreativePersonaTextImporter
    private lateinit var dir: File

    @Before
    fun setUp() {
        val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
        importer = CreativePersonaTextImporter(context)
        dir = File(context.cacheDir, "persona-import-test-${UUID.randomUUID()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun oversizedTxtCannotBecomeSuccessfulAfterWhitespaceCleanup() {
        val bytes = ByteArray(TEXT_BYTE_LIMIT + 128) { ' '.code.toByte() }
        "第一章\n开篇。".toByteArray(Charsets.UTF_8).copyInto(bytes)
        val ending = "第二章\n不能丢掉的结尾。".toByteArray(Charsets.UTF_8)
        ending.copyInto(bytes, bytes.size - ending.size)
        assertFailure(extract("超限.txt", bytes), "过大")
    }

    @Test
    fun txtExactlyAtByteLimitIsAcceptedWhenTheStreamEndsThere() {
        val bytes = ByteArray(TEXT_BYTE_LIMIT) { ' '.code.toByte() }
        val source = "第一章\n完整结尾。"
        val ending = source.toByteArray(Charsets.UTF_8)
        ending.copyInto(bytes, bytes.size - ending.size)
        val result = extract("边界.txt", bytes)
        assertTrue(result is StyleExtractResult.Success)
        assertEquals(source, (result as StyleExtractResult.Success).text)
    }

    @Test
    fun oversizedEpubChapterFailsBeforeMarkupFallbackCanAcceptItsPrefix() {
        val chapter = "<html><body><p>开篇。</p>" + " ".repeat(TEXT_BYTE_LIMIT) +
            "<p>不能丢掉的结尾。</p></body></html>"
        assertFailure(extract("超限.epub", epub(mapOf("c1" to chapter), listOf("c1"))), "过大")
    }

    @Test
    fun epubWithAMissingSpineFileCannotImportOnlyTheRemainingChapters() {
        val bytes = epub(mapOf("c1" to "<html><body><p>第一章正文。</p></body></html>"), listOf("c1", "c2"))
        assertFailure(extract("缺章.epub", bytes), "缺少章节文件")
    }

    @Test
    fun epubWithADanglingSpineIdCannotSilentlyDropThatChapter() {
        val bytes = epub(
            mapOf("c1" to "<html><body><p>第一章正文。</p></body></html>"),
            listOf("c1"), listOf("c1", "missing")
        )
        assertFailure(extract("悬空索引.epub", bytes), "章节索引未找到内容项")
    }

    @Test
    fun completeEpubKeepsSpineOrderAndExistingEntityFallback() {
        val bytes = epub(
            mapOf(
                "c1" to "<html><body><p>第一章正文。</p></body></html>",
                "c2" to "<html><body><p>第二章&nbsp;正文。</p></body></html>"
            ),
            listOf("c1", "c2"), listOf("c2", "c1")
        )
        val result = extract("完整.epub", bytes)
        assertTrue(result is StyleExtractResult.Success)
        assertEquals("第二章 正文。\n第一章正文。", (result as StyleExtractResult.Success).text)
    }

    private fun extract(name: String, bytes: ByteArray): StyleExtractResult {
        val file = File(dir, name).apply { writeBytes(bytes) }
        return runBlocking { importer.extract(Uri.fromFile(file), name) }
    }

    private fun assertFailure(result: StyleExtractResult, messagePart: String) {
        assertTrue("Incomplete source was accepted: $result", result is StyleExtractResult.Failure)
        assertTrue((result as StyleExtractResult.Failure).message.contains(messagePart))
    }

    private fun epub(
        chapters: Map<String, String>,
        manifestIds: List<String>,
        spineIds: List<String> = manifestIds
    ): ByteArray {
        val manifest = manifestIds.joinToString("\n") {
            """<item id="$it" href="$it.xhtml" media-type="application/xhtml+xml"/>"""
        }
        val spine = spineIds.joinToString("\n") { """<itemref idref="$it"/>""" }
        val entries = linkedMapOf(
            "mimetype" to "application/epub+zip",
            "META-INF/container.xml" to """<container><rootfiles><rootfile full-path="OEBPS/content.opf"/></rootfiles></container>""",
            "OEBPS/content.opf" to """<package><manifest>$manifest</manifest><spine>$spine</spine></package>"""
        )
        chapters.forEach { (id, content) -> entries["OEBPS/$id.xhtml"] = content }
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            entries.forEach { (path, content) ->
                zip.putNextEntry(ZipEntry(path))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }

    companion object {
        private const val TEXT_BYTE_LIMIT = 4 * StyleSample.MAX_SAMPLE_CHARS + 4
    }
}
