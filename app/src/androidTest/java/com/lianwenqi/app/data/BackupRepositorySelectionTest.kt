package com.lianwenqi.app.data

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.app.data.entity.StyleProfile
import com.lianwenqi.app.data.entity.Volume
import com.lianwenqi.app.data.volume.outlineContentFingerprint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Uses an isolated test installation; no remote requests or user database. */
@RunWith(AndroidJUnit4::class)
class BackupRepositorySelectionTest {
    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var prefs: Prefs
    private lateinit var repository: BackupRepository
    private val files = mutableListOf<File>()
    private val imports = mutableListOf<BackupPayload>()
    private val opened = mutableListOf<AppDatabase>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        prefs = Prefs(context)
        db = newDb()
        repository = BackupRepository(db, context, prefs)
    }

    private fun newDb(): AppDatabase = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
        .allowMainThreadQueries().build().also { opened += it }

    @After
    fun tearDown() {
        imports.forEach(repository::cleanupImportedCoverFiles)
        files.forEach { it.delete() }
        opened.forEach { it.close() }
    }

    private suspend fun seed(title: String, cover: String? = null, styleId: Long = 0): Long {
        val id = db.bookDao().insert(Book(title = title, coverPath = cover, styleId = styleId,
            coverGlyph = "☾", coverEnglish = "TEST", coverTitleMode = 1))
        val volume = db.volumeDao().insert(Volume(bookId = id, title = "第一卷"))
        db.chapterDao().insert(Chapter(bookId = id, volumeId = volume, title = "第一章", summary = "梗概", content = "正文"))
        db.outlineDao().insert(OutlineItem(bookId = id, title = "角色", content = "设定"))
        return id
    }

    private suspend fun load(file: File): BackupPayload {
        files += file
        return repository.readBackup(Uri.fromFile(file)).also { imports += it }
    }

    @Test
    fun actualChangesOnlyAndDeletionNeverTouchesOtherSnapshotsOrText() = runBlocking {
        val id = seed("版本删除回归")
        val versions = OutlineVersionRepository(db)
        val original = versions.saveOriginal(id, versions.snapshot(id))
        val volume = db.volumeDao().getByBook(id).single().id
        val outlines = OutlineRepository(db)
        suspend fun submit(value: String, conflict: Boolean = false) {
            val row = outlines.getOutline(id).single()
            val command = OutlineWriteCommand(1, "UPDATE", row.id, row.category, row.title, value,
                row.updatedAt, if (conflict) "已变动" else outlineContentFingerprint(row.content))
            versions.applyVolumeChanges(id, volume) { outlines.applyOutlineWrites(id, listOf(command)) }
        }
        submit("设定")
        submit("冲突", true)
        versions.applyVolumeChanges(id, volume) { emptyList() }
        assertEquals(listOf(original), versions.list(id).map { it.id })
        submit("第一版")
        submit("第一版")
        submit("第二版")
        val histories = versions.list(id).filterNot { it.isOriginal }
        assertEquals(listOf("第二版", "第一版"), histories.map { versions.load(id, it.id).items.single().content })
        assertTrue(histories.all { it.volumeId == volume })
        assertTrue(runCatching { versions.saveManual(id, "重复") }.isFailure)
        assertTrue(runCatching { versions.deleteHistory(id, original) }.isFailure)
        assertTrue(runCatching { versions.deleteHistory(id + 1, histories.first().id) }.isFailure)
        versions.deleteHistory(id, histories.first().id)
        assertTrue(db.outlineVersionDao().chunks(histories.first().id).isEmpty())
        assertEquals(listOf(original, histories.last().id), versions.list(id).map { it.id })
        assertEquals("设定", versions.load(id, original).items.single().content)
        assertEquals("第二版", outlines.getOutline(id).single().content)
        assertEquals("正文", db.chapterDao().getByBook(id).single().content)
        submit("第二版")
        assertEquals(2, versions.list(id).size)
    }

    @Test
    fun archivedCopiesAndZipRestoreKeepOriginalIdsLinkedToTheNewPrimary() = runBlocking {
        val book = seed("计划归档回归")
        val dao = db.outlineDao()
        val main = dao.getByBook(book).single()
        val old = dao.insert(OutlineItem(bookId = book, title = "化名", content = "来源", pinned = true))
        val versions = OutlineVersionRepository(db, prefs)
        versions.saveOriginal(book, versions.snapshot(book))
        dao.update(dao.getById(old)!!.copy(archivedTo = main.id))
        val copy = BookRepository(db).copyBook(book, true, false, false)
        val books = setOf(BackupSections.BOOKS)
        val zip = load(repository.createBackupZip(books, setOf(book), setOf(BackupBookContentSections.OUTLINES)))
        repository.restore(zip.copy(books = listOf(zip.books.single().copy(title = "归档恢复"))), false, books)
        val restored = db.bookDao().findByTitle("归档恢复")!!.id
        for (id in listOf(copy, restored)) {
            val active = dao.getByBook(id).single()
            val archived = dao.archived(id).single()
            assertNotEquals(main.id, active.id)
            assertNotEquals(old, archived.id)
            assertEquals(active.id, archived.archivedTo)
            assertTrue(archived.pinned)
            assertEquals("来源", archived.content)
        }
        val before = dao.archived(restored).single()
        val original = versions.list(restored).single { it.isOriginal }
        OutlineVersionEdits(db, prefs).restoreCurrent(restored, original.id, versions.snapshot(restored))
        assertEquals("化名", dao.getById(before.id)!!.title)
        assertTrue(dao.archived(restored).isEmpty())
        assertEquals(old, dao.archived(book).single().id)
    }

    @Test
    fun outlineBackupRemapsMissingAndRenamedItemsBeforeRestore() = runBlocking {
        val id = seed("版本备份回归")
        val dao = db.outlineDao()
        val versions = OutlineVersionRepository(db, prefs)
        val first = dao.getByBook(id).single()
        val retired = dao.insert(OutlineItem(bookId = id, title = "旧角色"))
        val original = versions.saveOriginal(id, versions.snapshot(id))
        dao.update(first.copy(title = "新名字"))
        versions.saveManual(id, "改名")
        dao.deleteById(retired)
        val volume = db.volumeDao().getByBook(id).single().id
        versions.applyVolumeChanges(id, volume) {
            OutlineRepository(db).applyOutlineWrites(id, listOf(OutlineWriteCommand(1, "ADD", null, "地点",
                "渡口", "湖边", 0, "")))
        }
        val books = setOf(BackupSections.BOOKS)
        val excluded = load(repository.createBackupZip(books, setOf(id), setOf(BackupBookContentSections.CHAPTER_CONTENT)))
        assertTrue(excluded.books.single().outlineVersions.isEmpty())
        val backup = load(repository.createBackupZip(books, setOf(id), setOf(BackupBookContentSections.OUTLINES)))
        assertEquals(3, backup.books.single().outlineVersions.size)
        repository.restore(backup.copy(books = listOf(backup.books.single().copy(title = "新版本书"))), false, books)
        val newBook = db.bookDao().findByTitle("新版本书")!!.id
        val infos = versions.list(newBook)
        val baseId = infos.single { it.isOriginal }.id
        val base = versions.load(newBook, baseId)
        val manual = versions.load(newBook, infos.single { it.name == "改名" }.id)
        assertNotEquals(original, baseId)
        assertEquals(base.items.map { it.id }, manual.items.map { it.id })
        assertTrue(base.items.none { it.id == first.id || it.id == retired || it.bookId != newBook })
        val history = infos.single { it.volumeId != null }
        val scope = versions.load(newBook, history.id)
        assertEquals(db.volumeDao().getByBook(newBook).single().id, history.volumeId)
        assertEquals(listOf(history.volumeId), scope.volumeIds)
        assertEquals(db.chapterDao().getByBook(newBook).map { it.id }, scope.chapterIds)
        val current = versions.snapshot(newBook)
        val renamed = current.items.single { it.title == "新名字" }
        assertEquals(base.items.first().id, renamed.id)
        val edits = OutlineVersionEdits(db, prefs)
        dao.update(renamed.copy(title = "再次改名"))
        assertTrue(runCatching { edits.restoreCurrent(newBook, baseId, current) }.isFailure)
        edits.restoreCurrent(newBook, baseId, versions.snapshot(newBook))
        assertTrue(versions.snapshot(newBook).sameOutline(base))
        assertEquals("新名字", dao.getById(first.id)!!.title)
        assertEquals(3, versions.list(newBook).size)
    }

    @Test
    fun exportSelectsOnlyChosenBooksAndIndependentContent() = runBlocking {
        val style = db.styleProfileDao().insert(StyleProfile(name = "关联文风"))
        db.styleProfileDao().insert(StyleProfile(name = "未关联文风"))
        val selected = seed("所选书籍", styleId = style)
        seed("未选书籍")
        val content = setOf(BackupBookContentSections.OUTLINES, BackupBookContentSections.CHAPTER_SUMMARIES)
        val payload = load(repository.createBackupZip(setOf(BackupSections.BOOKS), setOf(selected), content))
        val book = payload.books.single()
        assertEquals("所选书籍", book.title)
        assertEquals("设定", book.outlines.single().content)
        assertEquals("梗概", book.chapters.single().summary)
        assertEquals("", book.chapters.single().content)
        assertTrue(book.volumeSummaries.isEmpty())
        assertEquals(content, payload.bookContentSections!!.toSet())
        assertEquals("关联文风", payload.styleProfiles.single().name)
        assertEquals("☾", book.coverGlyph)
        assertEquals("TEST", book.coverEnglish)
        assertEquals(1, book.coverTitleMode)
        assertTrue(payload.prompts.isEmpty())
        assertTrue(payload.settings.isEmpty())
    }

    @Test
    fun promptsAndSettingsExportWithoutAnySelectedBook() = runBlocking {
        seed("不应导出的书")
        db.promptDao().insert(com.lianwenqi.app.data.entity.Prompt(title = "提示词", content = "提示内容"))
        val before = prefs.nightMode.first()
        try {
            prefs.setNightMode(true)
            val sections = setOf(BackupSections.PROMPTS, BackupSections.SETTINGS)
            val payload = load(repository.createBackupZip(sections, emptySet()))
            assertEquals(sections, repository.availableSections(payload))
            assertTrue(payload.books.isEmpty())
            assertTrue(payload.styleProfiles.isEmpty())
            assertEquals("提示内容", payload.prompts.single().content)
            assertEquals("true", payload.settings.single { it.key == "night_mode" }.value)
        } finally {
            prefs.setNightMode(before)
        }
    }

    @Test
    fun volumeSummariesExportIndependentlyFromChapterText() = runBlocking {
        val id = seed("卷梗概单独导出")
        val volume = db.volumeDao().getByBook(id).single()
        val summaries = VolumeSummaryRepository(db)
        val candidate = summaries.createCandidate(id, volume.id, "SYNOPSIS", "整卷梗概内容")!!
        assertTrue(summaries.confirmCandidate(candidate))
        val payload = load(repository.createBackupZip(setOf(BackupSections.BOOKS), setOf(id),
            setOf(BackupBookContentSections.VOLUME_SUMMARIES)))
        val book = payload.books.single()
        assertTrue(book.outlines.isEmpty())
        assertEquals("", book.chapters.single().content)
        assertEquals("", book.chapters.single().summary)
        assertEquals("整卷梗概内容", book.volumeSummaries.single().modelContent)
        assertTrue(book.volumeSummaries.single().current)
    }

    @Test
    fun importedCoverRoundTripAndOverwriteRetainSharedOriginal() = runBlocking {
        val cover = File(context.filesDir, "covers/backup-test-${UUID.randomUUID()}.png")
        cover.parentFile!!.mkdirs()
        val bitmap = android.graphics.Bitmap.createBitmap(2, 2, android.graphics.Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.MAGENTA)
        cover.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        val bytes = cover.readBytes()
        files += cover
        val selected = seed("带图片的原书", cover.absolutePath)
        val sibling = seed("共用封面的副本", cover.absolutePath)
        val payload = load(repository.createBackupZip(setOf(BackupSections.BOOKS), setOf(selected)))
        assertNotNull(payload.books.single().coverImageEntry)
        assertEquals(1, payload.coverAssetPaths.size)
        val result = repository.restore(payload, true, setOf(BackupSections.BOOKS), setOf("带图片的原书"))
        assertEquals(1, result.replaced)
        val restored = db.bookDao().findByTitle("带图片的原书")!!
        assertNotEquals(selected, restored.id)
        val restoredCover = File(restored.coverPath!!).also { files += it }
        assertArrayEquals(bytes, restoredCover.readBytes())
        assertTrue("A copied book still references this file", cover.isFile)
        assertEquals(cover.absolutePath, db.bookDao().getById(sibling)!!.coverPath)
        assertEquals("正文", db.chapterDao().getByBook(restored.id).single().content)
        assertEquals("☾", restored.coverGlyph)
    }

    @Test
    fun restoreProcessesSelectedBooksAndSkipLeavesExistingContent() = runBlocking {
        val existing = seed("同名书")
        val payload = BackupPayload(books = listOf(
            BackupBook("同名书", chapters = listOf(BackupChapter("不同的章节", content = "覆盖内容"))),
            BackupBook("选中的新书"), BackupBook("未选的新书")))
        val result = repository.restore(payload, false, setOf(BackupSections.BOOKS), setOf("同名书", "选中的新书"))
        assertEquals(1, result.skipped)
        assertEquals(1, result.created)
        assertEquals("正文", db.chapterDao().getByBook(existing).single().content)
        assertNull(db.bookDao().findByTitle("未选的新书"))
        assertNotNull(db.bookDao().findByTitle("选中的新书"))
    }

    @Test
    fun legacyZipAndFullSelectionPreserveUnboundStyleProfiles() = runBlocking {
        val file = File(context.cacheDir, "legacy-${UUID.randomUUID()}.zip").also { files += it }
        val payload = BackupPayload(format = 1, books = listOf(BackupBook("旧版书籍")),
            styleProfiles = listOf(BackupStyleProfile(id = 71, name = "未绑定旧档案")))
        ZipOutputStream(file.outputStream()).use {
            it.putNextEntry(ZipEntry(BackupRepository.ENTRY_NAME))
            it.write(Json.encodeToString(BackupPayload.serializer(), payload).toByteArray())
            it.closeEntry()
        }
        val loaded = load(file)
        assertNull(loaded.bookContentSections)
        val result = repository.restore(loaded, false, setOf(BackupSections.BOOKS), setOf("旧版书籍"))
        assertEquals(1, result.created)
        assertEquals(1, result.styleProfiles)
        assertNotNull(db.styleProfileDao().findByName("未绑定旧档案"))
    }

    @Test
    fun invalidAttachmentCannotReachRestoreAndTemporaryFilesAreRemoved() = runBlocking {
        val before = context.cacheDir.listFiles().orEmpty().filter { it.name.startsWith("backup-cover-import-") }.toSet()
        val file = File(context.cacheDir, "bad-${UUID.randomUUID()}.zip").also { files += it }
        ZipOutputStream(file.outputStream()).use {
            it.putNextEntry(ZipEntry("../outside.img"))
            it.write(byteArrayOf(1))
            it.closeEntry()
        }
        assertTrue(runCatching { repository.readBackup(Uri.fromFile(file)) }.isFailure)
        val after = context.cacheDir.listFiles().orEmpty().filter { it.name.startsWith("backup-cover-import-") }.toSet()
        assertEquals(before, after)
        assertTrue(db.bookDao().getAll().isEmpty())
    }

    @Test
    fun stylesExportAloneWithMultipleSelectionAndRestoreOnlyChosenIndexes() = runBlocking {
        val analysis = BackupStyleTestData.analysis
        val meta = """{"sampling":{"strategy":"FULL"},"samples":[{"name":"source.txt"}]}"""
        val a = db.styleProfileDao().insert(StyleProfile(name = "方案甲", analysisJson = analysis, sourceMeta = meta, modelName = "测试模型"))
        db.styleProfileDao().insert(StyleProfile(name = "未选方案", analysisJson = analysis))
        val c = db.styleProfileDao().insert(StyleProfile(name = "方案丙", analysisJson = analysis))
        val unfinished = db.styleProfileDao().insert(StyleProfile(name = "尚未分析"))
        seed("不应导出的书")
        val payload = load(repository.createBackupZip(setOf(BackupSections.STYLES), emptySet(), emptySet(), setOf(a, c, unfinished)))
        assertEquals(setOf(BackupSections.STYLES), repository.availableSections(payload))
        assertTrue(payload.books.isEmpty())
        assertTrue(payload.prompts.isEmpty())
        assertTrue(payload.settings.isEmpty())
        assertEquals(setOf("方案甲", "方案丙"), payload.styleProfiles.map { it.name }.toSet())
        assertEquals(analysis, payload.styleProfiles.first { it.name == "方案甲" }.analysisJson)
        assertEquals(meta, payload.styleProfiles.first { it.name == "方案甲" }.sourceMeta)
        val target = newDb()
        val targetRepository = BackupRepository(target, context, prefs)
        val chosen = payload.styleProfiles.indexOfFirst { it.name == "方案丙" }
        val empty = targetRepository.restore(payload, false, setOf(BackupSections.STYLES), emptySet(), emptySet())
        assertEquals(0, empty.styleProfiles)
        assertTrue(target.styleProfileDao().getAll().isEmpty())
        val restored = targetRepository.restore(payload, false, setOf(BackupSections.STYLES), emptySet(), setOf(chosen))
        assertEquals(1, restored.styleProfiles)
        assertEquals("方案丙", target.styleProfileDao().getAll().single().name)
        assertEquals(analysis, target.styleProfileDao().getAll().single().analysisJson)
        assertTrue(target.bookDao().getAll().isEmpty())
    }

    @Test
    fun booksKeepBoundProfileWhenIndependentStylesAreDeselected() = runBlocking {
        val bound = db.styleProfileDao().insert(StyleProfile(name = "随书文风", analysisJson = BackupStyleTestData.analysis))
        val other = db.styleProfileDao().insert(StyleProfile(name = "独立文风", analysisJson = BackupStyleTestData.analysis))
        val bookId = seed("带文风的书", styleId = bound)
        val payload = load(repository.createBackupZip(setOf(BackupSections.BOOKS, BackupSections.STYLES),
            setOf(bookId), emptySet(), setOf(other)))
        assertEquals(setOf("随书文风", "独立文风"), payload.styleProfiles.map { it.name }.toSet())
        val target = newDb()
        target.styleProfileDao().insert(StyleProfile(name = "本机占位"))
        target.styleProfileDao().insert(StyleProfile(name = "本机占位二"))
        val result = BackupRepository(target, context, prefs).restore(payload, false,
            setOf(BackupSections.BOOKS), setOf("带文风的书"), emptySet())
        assertEquals(1, result.created)
        assertEquals(1, result.styleProfiles)
        val restored = target.bookDao().findByTitle("带文风的书")!!
        assertEquals(target.styleProfileDao().findByName("随书文风")!!.id, restored.styleId)
        assertNotEquals(bound, restored.styleId)
        assertNull(target.styleProfileDao().findByName("独立文风"))
    }

    @Test
    fun sameNameStyleReusesLocalResultWithoutOverwritingAnalysis() = runBlocking {
        val localJson = """{"local":"保留已有分析"}"""
        val id = db.styleProfileDao().insert(StyleProfile(name = "同名方案", analysisJson = localJson))
        val payload = BackupPayload(sections = listOf(BackupSections.STYLES), styleProfiles = listOf(
            BackupStyleProfile(id = 501, name = "同名方案", analysisJson = BackupStyleTestData.analysis),
            BackupStyleProfile(id = 502, name = "不要恢复", analysisJson = BackupStyleTestData.analysis)))
        val result = repository.restore(payload, true, setOf(BackupSections.STYLES), emptySet(), setOf(0))
        assertEquals(1, result.styleProfiles)
        val local = db.styleProfileDao().getAll().single()
        assertEquals(id, local.id)
        assertEquals(localJson, local.analysisJson)
        assertNull(db.styleProfileDao().findByName("不要恢复"))
    }

    @Test
    fun legacyProfilesWithoutIdsCanBePickedAndCountedIndividually() = runBlocking {
        val payload = BackupPayload(format = 1, sections = listOf(BackupSections.BOOKS),
            books = listOf(BackupBook("旧备份书籍")), styleProfiles = listOf(
                BackupStyleProfile(name = "旧文风甲"), BackupStyleProfile(name = "旧文风乙")))
        val zip = File(context.cacheDir, "legacy-styles-${UUID.randomUUID()}.zip").also { files += it }
        ZipOutputStream(zip.outputStream()).use {
            it.putNextEntry(ZipEntry(BackupRepository.ENTRY_NAME))
            it.write(Json.encodeToString(BackupPayload.serializer(), payload).toByteArray())
            it.closeEntry()
        }
        val loaded = load(zip)
        assertTrue(BackupSections.STYLES in repository.availableSections(loaded))
        val result = repository.restore(loaded, false, setOf(BackupSections.STYLES), emptySet(), setOf(1))
        assertEquals(1, result.styleProfiles)
        assertEquals("旧文风乙", db.styleProfileDao().getAll().single().name)
        assertTrue(db.bookDao().getAll().isEmpty())
    }

}

/** Valid v1 analysis shared by the ZIP and real-page device tests. */
internal object BackupStyleTestData {
    val analysis = """{
      "schemaVersion":1,
      "overview":"叙述围绕人物的即时反应展开，通过动作与声音呈现克制的情绪",
      "narration":["多采用第三人称限制视角，叙述者极少直接评论人物动机"],
      "sentenceRhythm":["关键动作处连续使用短句形成停顿"],
      "diction":["动作动词密集，避免抽象的形容词堆砌"],
      "description":["环境描写集中在光线与声音的具体变化"],
      "paragraphStructure":["一段只推进一个动作或信息点，段落较短"],
      "dialogue":["证据不足：样本对话较少，无法判断口吻"],
      "emotion":["情绪由停顿与视线变化承载，表达克制"],
      "transition":["用时间标记与具体动作衔接场景"],
      "writingGuidelines":["先写动作停顿，再用一句短对白交代态度","转换场景前用具体声音作为落点"],
      "avoidances":["避免连续使用抽象情绪形容词收束段落"],
      "evidenceAndConfidence":[{"dimension":"narration","confidence":"high","evidence":"全篇未见评论性插入"}]
    }""".trimIndent()
}
