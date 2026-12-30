package com.lianwenqi.desktop

import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftChapter
import com.lianwenqi.sync.DraftOutline
import com.lianwenqi.sync.DraftVolume
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ShelfDataTest {
    @get:Rule val temp = TemporaryFolder()
    private val root by lazy { temp.newFolder("便携书库").toPath() }
    private val prefs get() = root.resolve("shelf.json")
    private fun file(book: BookDraft): Path = root.resolve("books/${book.id}.json")

    @Test fun oldLibraryGainsLocalSettingsWithoutChangingDraftOrIdentity() {
        val draft = newBook("故园", "原来的正文")
        Files.createDirectories(root.resolve("books"))
        val oldJson = Json.encodeToString(draft)
        Files.writeString(file(draft), oldJson)
        val identity = Library.open(root).use { lib ->
            val shelf = lib.shelfData
            assertEquals(listOf(draft), shelf.visible(""))
            assertFalse(Files.exists(prefs))
            assertTrue(shelf.created(draft) > 0)
            assertNull(shelf.lastChapter(draft))
            val group = shelf.addGroup("长篇")
            shelf.update { it.copy(styles = mapOf("清淡" to "不加修饰"), models = listOf("模型甲"),
                listMode = false, previewMode = true, nightMode = true, groupFilter = group) }
            val meta = shelf.meta(draft.id).copy(groupId = group, pinned = true, coverGlyph = "❀", coverTitleMode = 1,
                coverEnglish = "AUTUMN", coverColor = 0x322290, style = "清淡", model = "模型甲")
            shelf.createOrEdit(draft, meta, draft)
            assertEquals(oldJson, Files.readString(file(draft)))
            assertTrue(Files.list(root.resolve("backups")).use { it.count() == 0L })
            lib.desktopId
        }
        Library.open(root).use { lib ->
            assertEquals(identity, lib.desktopId)
            val data = lib.shelfData
            val state = data.state
            val meta = data.meta(draft.id)
            assertTrue(state.previewMode && state.nightMode && !state.listMode && meta.pinned)
            assertEquals(state.groups.single().id, state.groupFilter)
            assertEquals(state.groupFilter, meta.groupId)
            assertEquals("不加修饰", state.styles[meta.style])
            assertEquals("模型甲", meta.model)
            assertEquals("❀", meta.coverGlyph)
            assertEquals(0x322290, meta.coverColor)
            assertEquals(1, meta.coverTitleMode)
            assertEquals("AUTUMN", meta.coverEnglish)
            assertEquals(draft, data.visible(" 故 ").single())
            assertEquals(oldJson, Files.readString(file(draft)))
        }
    }

    @Test fun filtersSortAndPinsSurviveGroupRemovalWithoutLosingBooks() {
        val a = newBook("Alpha")
        val b = newBook("Beta")
        val c = newBook("Gamma")
        Library.open(root).use { lib ->
            val data = lib.shelfData
            listOf(a, b, c).forEach { lib.save(it) }
            val group = data.addGroup(" 小说 ")
            for (bad in listOf("", "小说", "未分组", "全部分组")) {
                assertThrows(IllegalArgumentException::class.java) { data.addGroup(bad) }
            }
            data.move(setOf(a.id, b.id), group)
            data.togglePin(b.id)
            data.update { it.copy(sortMode = ShelfSort.NAME, sortAsc = true) }
            assertEquals(listOf(b, a, c), data.visible(""))
            data.update { it.copy(sortAsc = false) }
            assertEquals(listOf(b, c, a), data.visible(""))
            data.update { it.copy(groupFilter = SHELF_UNGROUPED) }
            assertEquals(listOf(c), data.visible(""))
            data.update { it.copy(groupFilter = group) }
            assertEquals(listOf(b, a), data.visible("A"))
            data.removeGroup(group)
            assertNull(data.state.groupFilter)
            assertTrue(data.state.books.values.all { it.groupId == null })
            assertThrows(IllegalArgumentException::class.java) { data.move(setOf(c.id), group) }
        }
        Library.open(root).use { lib ->
            assertEquals(listOf(b, c, a), lib.shelfData.visible(""))
            assertTrue(lib.shelfData.state.groups.isEmpty())
        }
    }

    @Test fun copyOptionsRekeyAllEntriesPreserveBindingsAndKeepVolumeLinks() {
        val volume = DraftVolume(title = "旧卷")
        val chapter = DraftChapter(title = "甲", volumeId = volume.id, content = "正文", summary = "梗概")
        val extra = DraftChapter(title = "乙", content = "附录", order = 1)
        val note = DraftOutline(title = "人物", tag = "主角", content = "设定", pinned = true)
        val original = BookDraft(title = "江南", volumePrefix = "卷%N", chapterPrefix = "序%n", volumes = listOf(volume),
            chapters = listOf(chapter, extra), outlines = listOf(note))
        Library.open(root).use { lib ->
            val data = lib.shelfData
            val group = data.addGroup("待修")
            data.update { it.copy(models = listOf("m"), styles = mapOf("s" to "简练")) }
            data.createOrEdit(original, ShelfMeta(groupId = group, pinned = true, style = "s", model = "m"), null)
            assertThrows(IllegalArgumentException::class.java) { data.duplicate(original, false, false, false) }
            val outline = data.duplicate(original, true, false, false)
            assertEquals("江南（1）", outline.title)
            assertEquals("卷一", outline.volumes.single().title)
            assertEquals("序1", outline.chapters.single().title)
            assertEquals("", outline.chapters.single().content)
            assertNotEquals(note.id, outline.outlines.single().id)
            assertEquals(note, outline.outlines.single().copy(id = note.id))
            assertEquals("江南（2）", data.duplicate(outline, true, false, false).title)
            for ((summaries, content) in listOf(true to true, true to false, false to true)) {
                val copy = data.duplicate(original, false, summaries, content)
                assertTrue(copy.outlines.isEmpty())
                assertTrue(copy.fingerprints().keys.intersect(original.fingerprints().keys).isEmpty())
                val first = copy.chapters.first()
                assertEquals(copy.volumes.single().id, first.volumeId)
                assertNull(copy.chapters.last().volumeId)
                assertEquals(if (content) chapter.content else "", first.content)
                assertEquals(if (summaries) chapter.summary else "", first.summary)
                val meta = data.meta(copy.id)
                assertFalse(meta.pinned)
                assertEquals(group, meta.groupId)
                assertEquals("m", meta.model)
                assertEquals("s", meta.style)
            }
            assertEquals(original, lib.shelf().first())
        }
    }

    @Test fun localNotesFollowTheCorrectVolumeAndCopyOptionsAfterReopening() {
        val a = DraftVolume(title = "同名卷")
        val b = DraftVolume(title = "同名卷", order = 1)
        val book = BookDraft(title = "渡口", volumes = listOf(a, b), chapters = listOf(
            DraftChapter(title = "序", volumeId = a.id, summary = "章一", content = "正文一"),
            DraftChapter(title = "序", volumeId = b.id, summary = "章二", content = "正文二", order = 1)))
        val templates = mapOf("人物关系" to OutlineTemplate(listOf("称谓", "经历"), true), "地名" to OutlineTemplate())
        val notes = ShelfMeta(volumeSummaries = mapOf(a.id to "前卷梗概", b.id to "后卷梗概"), outlineTemplates = templates)
        val copies = Library.open(root).use { lib ->
            val data = lib.shelfData
            data.createOrEdit(book, notes, null)
            lib.saveEditorChange(book, book, emptySet(), notes.copy(outlineCategoryOrder = listOf("地名", "人物关系")))
            assertFalse(Files.readString(file(book)).contains("前卷梗概"))
            assertFalse(Files.readString(file(book)).contains("人物关系"))
            listOf(data.duplicate(book, true, true, false), data.duplicate(book, true, false, false),
                data.duplicate(book, false, false, true), data.duplicate(book, false, true, true))
        }
        Library.open(root).use { lib ->
            val data = lib.shelfData
            val (both, outline, body, summaries) = copies
            for (copy in listOf(both, summaries)) {
                val local = data.meta(copy.id)
                assertEquals(listOf("前卷梗概", "后卷梗概"), copy.volumes.map { local.volumeSummaries[it.id] })
                assertTrue(local.volumeSummaries.keys.intersect(notes.volumeSummaries.keys).isEmpty())
                assertEquals(listOf("章一", "章二"), copy.chapters.map { it.summary })
            }
            assertEquals(listOf("地名", "人物关系"), data.meta(book.id).outlineCategoryOrder)
            assertEquals(data.meta(book.id).outlineCategoryOrder, data.meta(outline.id).outlineCategoryOrder)
            assertTrue(data.meta(body.id).outlineCategoryOrder.isEmpty())
            assertEquals(templates, data.meta(both.id).outlineTemplates)
            assertEquals(templates, data.meta(outline.id).outlineTemplates)
            assertTrue(data.meta(summaries.id).outlineTemplates.isEmpty())
            assertTrue(data.meta(outline.id).volumeSummaries.isEmpty())
            assertTrue(data.meta(body.id).volumeSummaries.isEmpty())
            assertTrue(data.meta(body.id).outlineTemplates.isEmpty())
            assertTrue(body.chapters.all { it.summary.isEmpty() && it.content.isNotEmpty() })
            assertEquals(notes.volumeSummaries, data.meta(book.id).volumeSummaries)
        }
    }

    @Test fun metadataChecksAndSyncPreserveLocalChapterAndBindings() {
        val first = DraftChapter(title = "甲")
        val second = DraftChapter(title = "乙", order = 1)
        val draft = BookDraft(title = "雪", chapters = listOf(first, second))
        Library.open(root).use { lib ->
            val data = lib.shelfData
            for (missing in listOf(ShelfMeta(style = "缺失"), ShelfMeta(model = "缺失"), ShelfMeta(groupId = "缺失"))) {
                assertThrows(IllegalArgumentException::class.java) { data.createOrEdit(draft, missing, null) }
            }
            assertTrue(lib.shelf().isEmpty())
            val group = data.addGroup("在写")
            data.createOrEdit(draft, ShelfMeta(groupId = group, pinned = true), null)
            assertEquals("甲", data.lastChapter(draft))
            val edited = draft.copy(chapters = listOf(first, second.copy(content = "本机修改")))
            lib.save(edited)
            assertEquals("乙", data.lastChapter(edited))
            val reordered = edited.copy(chapters = listOf(first.copy(order = -1), edited.chapters.last()))
            lib.save(reordered)
            assertEquals("乙", data.lastChapter(reordered))
            val merged = reordered.copy(chapters = listOf(first.copy(content = "手机更改"), reordered.chapters.last()))
            lib.save(merged, reordered, sync = true)
            assertEquals("乙", data.lastChapter(merged))
            assertTrue(data.meta(merged.id).pinned)
            assertEquals(group, data.meta(merged.id).groupId)
            assertThrows(IllegalStateException::class.java) { data.createOrEdit(draft, ShelfMeta(), draft) }
            val received = newBook("从手机接收")
            lib.save(received, null, sync = true)
            assertNull(data.lastChapter(received))
        }
        Library.open(root).use { lib ->
            assertEquals("乙", lib.shelfData.lastChapter(lib.shelf().single { it.id == draft.id }))
        }
    }

    @Test fun importedImageLivesInsideTheLibraryAndMissingOrInvalidPathsFallBack() {
        val input = temp.newFile("本地图.png")
        ImageIO.write(BufferedImage(40, 50, BufferedImage.TYPE_INT_RGB), "png", input)
        val draft = newBook("山月")
        val image = Library.open(root).use { lib ->
            val data = lib.shelfData
            assertThrows(IllegalArgumentException::class.java) { data.importImage(temp.newFile().toPath()) }
            val name = data.importImage(input.toPath())
            assertNull(data.imagePath("../$name"))
            assertNull(data.imagePath(input.path))
            val path = requireNotNull(data.imagePath(name))
            assertEquals(root.resolve("images"), path.parent)
            assertEquals(40, ImageIO.read(path.toFile()).width)
            data.createOrEdit(draft, ShelfMeta(coverPath = name), null)
            data.update { it.copy(background = name) }
            assertFalse(Files.readString(prefs).contains(input.name))
            name
        }
        Library.open(root).use { lib ->
            val data = lib.shelfData
            assertEquals(image, data.state.background)
            assertEquals(image, data.meta(draft.id).coverPath)
            assertNotNull(data.imagePath(image))
            assertNull(data.imagePath("${draft.id}.png"))
        }
    }

    @Test fun deleteChecksEveryDraftBeforeMovingAndKeepsRecoverableOriginals() {
        val a = newBook("春", "保留的正文")
        val b = newBook("秋")
        Library.open(root).use { lib ->
            lib.save(a); lib.save(b)
            val originalA = Files.readAllBytes(file(a))
            val originalB = Files.readAllBytes(file(b))
            Files.writeString(file(b), Json.encodeToString(b.copy(title = "外部改名")))
            assertThrows(IllegalStateException::class.java) { lib.shelfData.delete(listOf(a, b)) }
            assertTrue(Files.exists(file(a)))
            assertEquals(2, lib.shelf().size)
            Files.write(file(b), originalB)
            lib.shelfData.delete(listOf(a, b))
            assertTrue(lib.shelf().isEmpty())
            assertTrue(lib.shelfData.state.books.isEmpty())
            val backups = Files.newDirectoryStream(root.resolve("backups"), "*.json").use { it.toList() }
            assertEquals(2, backups.size)
            val backup = backups.single { it.fileName.toString().startsWith("${a.id}.deleted-") }
            assertArrayEquals(originalA, Files.readAllBytes(backup))
            Files.copy(backup, file(a))
        }
        Library.open(root).use { assertEquals(listOf(a), it.shelf()) }
    }

    @Test fun deletedNotesAreRestoredOnlyForTheMatchingBookAndVersion() {
        val a = newBook("同名", "初稿甲")
        val b = newBook("同名", "初稿乙")
        val changed = b.copy(chapters = listOf(b.chapters.single().copy(content = "乙的新版本")))
        val archived = root.resolve("backups")
        fun backup(book: BookDraft) = Files.newDirectoryStream(archived, "${book.id}.deleted-*.json").use { it.single() }
        val template = OutlineTemplate(listOf("年龄", "出身"), pinned = true)
        Library.open(root).use { lib ->
            val data = lib.shelfData
            val group = data.addGroup("旧稿")
            for (book in listOf(a, b)) {
                data.createOrEdit(book, ShelfMeta(groupId = group, pinned = true,
                    volumeSummaries = mapOf(book.volumes.single().id to "卷梗概${book.chapters.single().content}"),
                    outlineTemplates = mapOf("人物" to template)), null)
            }
            data.delete(listOf(a, b))
            assertEquals(2, Files.newDirectoryStream(archived, "*.shelf").use { it.count() })
            data.removeGroup(group)
        }
        Files.copy(backup(a), file(a))
        Files.copy(backup(b), file(b))
        Files.writeString(file(b), Files.readString(file(b)).replace("初稿乙", "乙的新版本"))
        Library.open(root).use { lib ->
            val data = lib.shelfData
            assertEquals(setOf(a, changed), lib.shelf().toSet())
            val recovered = data.meta(a.id)
            assertTrue(recovered.pinned)
            assertNull(recovered.groupId)
            assertEquals(mapOf(a.volumes.single().id to "卷梗概初稿甲"), recovered.volumeSummaries)
            assertEquals(mapOf("人物" to template), recovered.outlineTemplates)
            assertFalse(data.meta(b.id).pinned)
            assertTrue(data.meta(b.id).volumeSummaries.isEmpty())
            assertTrue(data.meta(b.id).outlineTemplates.isEmpty())
            data.togglePin(a.id)
        }
        Library.open(root).use { lib ->
            assertFalse(lib.shelfData.meta(a.id).pinned)
            assertEquals(template, lib.shelfData.meta(a.id).outlineTemplates["人物"])
        }
    }

    @Test fun changedPreferencesRollBackDeletionAndProtectTheExternalVersion() {
        Library.open(root).use { lib ->
            val books = listOf(newBook("甲"), newBook("乙"))
            books.forEach { lib.save(it) }
            val before = lib.shelfData.state
            val changed = Files.readString(prefs) + "\n"
            Files.writeString(prefs, changed)
            assertThrows(IllegalStateException::class.java) { lib.shelfData.delete(books) }
            assertEquals(books, lib.shelf())
            assertEquals(before, lib.shelfData.state)
            assertTrue(books.all { Files.exists(file(it)) })
            assertTrue(Files.list(root.resolve("backups")).use { it.count() == 0L })
            assertEquals(changed, Files.readString(prefs))
        }
    }

    @Test fun damagedPreferencesRetainOriginalBytesAndDoNotBlockManuscriptSaving() {
        val original = newBook("夜雨")
        Library.open(root).use { it.save(original) }
        Files.writeString(prefs, "{无效配置")
        val next = original.copy(intro = "修改")
        Library.open(root).use { lib ->
            assertEquals(listOf("shelf.json"), lib.unreadable)
            lib.save(next)
            assertThrows(IllegalStateException::class.java) { lib.shelfData.togglePin(next.id) }
            assertEquals("{无效配置", Files.readString(prefs))
        }
        Library.open(root).use { assertEquals(listOf(next), it.shelf()) }
    }
}
