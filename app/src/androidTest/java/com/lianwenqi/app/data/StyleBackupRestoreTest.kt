package com.lianwenqi.app.data

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.data.entity.Prompt
import com.lianwenqi.app.data.entity.PromptType
import com.lianwenqi.app.data.entity.StyleProfile
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** 备份 / 恢复的文风兼容：导出档案与绑定、恢复时 id 重映射、旧备份仍可恢复 */
@RunWith(AndroidJUnit4::class)
class StyleBackupRestoreTest {

    private lateinit var context: Context
    private lateinit var prefs: Prefs
    private val opened = mutableListOf<AppDatabase>()
    private val temporaryFiles = mutableListOf<File>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        prefs = Prefs(context)
    }

    @After
    fun tearDown() {
        opened.forEach { runCatching { it.close() } }
        temporaryFiles.forEach { runCatching { it.delete() } }
    }

    private fun temporaryZip(prefix: String): File =
        File.createTempFile(prefix, ".zip", context.cacheDir).also { temporaryFiles += it }

    private fun newDb(): AppDatabase {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        opened += db
        return db
    }

    @Test
    fun 导出并恢复后档案与书籍绑定都完整() = runBlocking {
        val db1 = newDb()
        val styleRepo1 = StyleRepository(db1)
        val bookRepo1 = BookRepository(db1)
        val styleId = styleRepo1.createProfile(
            StyleProfile(
                name = "冷峻叙事",
                sourceType = "CHAPTERS",
                sourceMeta = """{"chapterCount":10}""",
                analysisJson = """{"diction":["克制"]}""",
                modelName = "deepseek-chat"
            )
        )
        val bookId = bookRepo1.createBook("样书", "简介", null, 0, "第%n卷", "第%n章")
        styleRepo1.bindBook(bookId, styleId)

        val backupRepo1 = BackupRepository(db1, context, prefs)
        val file = temporaryZip("style-binding-")
        backupRepo1.writeBackupTo(Uri.fromFile(file), setOf(BackupSections.BOOKS))
        val payload = backupRepo1.readBackup(Uri.fromFile(file))
        assertEquals(1, payload.styleProfiles.size)
        assertEquals(styleId, payload.books.single().styleId)
        assertEquals("冷峻叙事", payload.styleProfiles.single().name)

        // 该测试只验证文风与绑定，避免恢复测试写入真实 DataStore 的大纲偏好。
        val payloadWithoutOutlinePrefs = payload.copy(
            books = payload.books.map { it.copy(outlineCategories = emptyList(), outlineFields = emptyMap()) }
        )

        val db2 = newDb()
        val result = BackupRepository(db2, context, prefs).restore(payloadWithoutOutlinePrefs, overwrite = false)
        assertEquals(1, result.created)

        val restoredProfiles = db2.styleProfileDao().getAll()
        assertEquals(1, restoredProfiles.size)
        assertEquals("冷峻叙事", restoredProfiles.single().name)
        assertEquals("""{"diction":["克制"]}""", restoredProfiles.single().analysisJson)

        val restoredBook = db2.bookDao().getAll().single()
        assertEquals(restoredProfiles.single().id, restoredBook.styleId)
        assertEquals("样书", restoredBook.title)
        assertEquals(1, db2.chapterDao().getByBook(restoredBook.id).size)
    }

    @Test
    fun 仅文风档案的Zip可读回并恢复来源元数据() = runBlocking {
        val source = newDb()
        val sourceRepo = StyleRepository(source)
        val sourceMeta = """{"mode":"DISTILLATION","coverage":"FULL","batchCount":4}"""
        val analysisJson = """{"schemaVersion":2,"overview":"完整蒸馏"}"""
        sourceRepo.createProfile(
            StyleProfile(
                name = "独立蒸馏档案",
                sourceType = "CHAPTERS",
                sourceMeta = sourceMeta,
                analysisJson = analysisJson,
                analysisVersion = 2,
                modelName = "fixture-model"
            )
        )

        val file = temporaryZip("style-only-")
        val backup = BackupRepository(source, context, prefs)
        backup.writeBackupTo(Uri.fromFile(file), setOf(BackupSections.BOOKS))
        val payload = backup.readBackup(Uri.fromFile(file))

        assertTrue(payload.books.isEmpty())
        assertEquals(1, payload.styleProfiles.size)
        // sections 缺失的旧备份仍应从 styleProfiles 推断出 BOOKS。
        assertEquals(
            setOf(BackupSections.BOOKS),
            backup.availableSections(payload.copy(sections = emptyList()))
        )

        val restoredDb = newDb()
        val result = BackupRepository(restoredDb, context, prefs).restore(payload, overwrite = false)
        assertEquals(0, result.created)
        val restored = restoredDb.styleProfileDao().getAll().single()
        assertEquals("独立蒸馏档案", restored.name)
        assertEquals("CHAPTERS", restored.sourceType)
        assertEquals(sourceMeta, restored.sourceMeta)
        assertEquals(analysisJson, restored.analysisJson)
        assertEquals(2, restored.analysisVersion)
    }

    @Test
    fun 混合提示词与文风档案但无书籍时都能恢复() = runBlocking {
        val source = newDb()
        StyleRepository(source).createProfile(
            StyleProfile(
                name = "无书籍蒸馏档案",
                sourceType = "WHOLE_BOOK",
                sourceMeta = """{"mode":"DISTILLATION","batchCount":1}""",
                analysisJson = """{"schemaVersion":2,"overview":"档案内容"}""",
                analysisVersion = 2
            )
        )
        source.promptDao().insert(Prompt(title = "恢复提示", content = "保留提示内容", type = PromptType.QUICK))

        val file = temporaryZip("style-prompt-")
        val backup = BackupRepository(source, context, prefs)
        backup.writeBackupTo(
            Uri.fromFile(file),
            setOf(BackupSections.BOOKS, BackupSections.PROMPTS)
        )
        val payload = backup.readBackup(Uri.fromFile(file))
        assertTrue(payload.books.isEmpty())
        assertEquals(1, payload.styleProfiles.size)
        assertEquals(1, payload.prompts.size)

        val restoredDb = newDb()
        val result = BackupRepository(restoredDb, context, prefs).restore(payload, overwrite = false)
        assertEquals(0, result.created)
        assertEquals(1, result.prompts)
        assertEquals(1, restoredDb.styleProfileDao().getAll().size)
        assertEquals("保留提示内容", restoredDb.promptDao().getAll().single().content)
    }

    @Test
    fun 显式不选择Books时不恢复文风档案但仍恢复提示词() = runBlocking {
        val source = newDb()
        StyleRepository(source).createProfile(StyleProfile(name = "应被跳过的档案"))
        source.promptDao().insert(Prompt(title = "只恢复提示", content = "提示正文", type = PromptType.QUICK))

        val file = temporaryZip("style-selection-")
        val backup = BackupRepository(source, context, prefs)
        backup.writeBackupTo(
            Uri.fromFile(file),
            setOf(BackupSections.BOOKS, BackupSections.PROMPTS)
        )
        val payload = backup.readBackup(Uri.fromFile(file))
        val restoredDb = newDb()
        val result = BackupRepository(restoredDb, context, prefs).restore(
            payload = payload,
            overwrite = false,
            sections = setOf(BackupSections.PROMPTS)
        )

        assertEquals(0, result.created)
        assertEquals(1, result.prompts)
        assertTrue(restoredDb.styleProfileDao().getAll().isEmpty())
        assertEquals("提示正文", restoredDb.promptDao().getAll().single().content)
    }

    @Test
    fun 同名档案复用且不存在档案的绑定回落为未绑定() = runBlocking {
        val db = newDb()
        val existingId = db.styleProfileDao().insert(StyleProfile(name = "档案A"))

        val payload = BackupPayload(
            books = listOf(
                BackupBook(title = "书X", styleId = 77),
                BackupBook(title = "书Y", styleId = 999)
            ),
            styleProfiles = listOf(
                BackupStyleProfile(id = 77, name = "档案A", analysisJson = """{"old":true}"""),
                BackupStyleProfile(id = 77, name = "档案A", analysisJson = """{"old":true}""")
            )
        )
        BackupRepository(db, context, prefs).restore(payload, overwrite = false)

        // 同名档案复用本机已有的一份，不重复创建、不覆盖已有分析结果
        val profiles = db.styleProfileDao().getAll()
        assertEquals(1, profiles.size)
        assertEquals(existingId, profiles.single().id)
        assertEquals("{}", profiles.single().analysisJson)

        val books = db.bookDao().getAll().associateBy { it.title }
        assertEquals(existingId, books["书X"]!!.styleId)
        assertEquals(0L, books["书Y"]!!.styleId)
    }

    @Test
    fun 旧版备份没有文风字段时正常恢复为未绑定() = runBlocking {
        val db = newDb()
        val payload = BackupPayload(
            books = listOf(
                BackupBook(
                    title = "旧书",
                    chapters = listOf(BackupChapter(title = "第一章", content = "正文"))
                )
            )
        )
        val result = BackupRepository(db, context, prefs).restore(payload, overwrite = false)
        assertEquals(1, result.created)
        assertTrue(db.styleProfileDao().getAll().isEmpty())
        val book = db.bookDao().getAll().single()
        assertEquals(0L, book.styleId)
        assertEquals("正文", db.chapterDao().getByBook(book.id).single().content)
    }
}
