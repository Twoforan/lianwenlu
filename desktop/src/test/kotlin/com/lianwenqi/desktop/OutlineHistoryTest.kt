package com.lianwenqi.desktop

import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftChapter
import com.lianwenqi.sync.DraftOutline
import com.lianwenqi.sync.DraftVolume
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OutlineHistoryTest {
    @get:Rule val temp = TemporaryFolder()
    private val root by lazy { temp.newFolder("版本测试").toPath() }
    private val first = DraftVolume(title = "渡口")
    private val second = DraftVolume(title = "渡口", order = 1)
    private val hero = DraftOutline(title = "江舟", content = "渔家少年", updatable = true)
    private val start = BookDraft(title = "归途", outlines = listOf(hero), volumes = listOf(first, second),
        chapters = listOf(DraftChapter(title = "出海", volumeId = first.id, summary = "第一章"),
            DraftChapter(title = "返回", volumeId = second.id, summary = "第二章", order = 1)))
    private val writing = start.copy(chapters = start.chapters.map { it.copy(content = it.title + "正文") })
    private val local = ShelfMeta(volumeSummaries = mapOf(first.id to "第一卷", second.id to "第二卷"),
        outlineCategoryOrder = listOf("STORY", "WORLD"), outlineTemplates = mapOf("STORY" to OutlineTemplate(listOf("梗概"))))
    private val compressed = writing.withOutlineAdditions(first.title, mapOf(hero to "已离家\n成为船长"))

    @Test fun firstWritingWithoutOutlineIsNeverBackfilledAfterClearingBody() {
        Library.open(root).use { lib ->
            val noNotes = start.copy(outlines = emptyList())
            lib.save(noNotes)
            lib.save(writing.copy(outlines = emptyList()))
            lib.save(start)
            lib.save(writing)
            assertNull(lib.shelfData.meta(start.id).outlineHistory.original)
            assertFalse(lib.shelfData.meta(start.id).outlineHistory.awaitingFirstBody)
        }
    }

    @Test fun repeatCompressionKeepsSeparateResultsAndDeletingOneDoesNotDropTheOther() {
        Library.open(root).use { lib ->
            val data = lib.shelfData
            lib.save(writing)
            val options = local.copy(pendingCompressionVolumeId = first.id)
            lib.saveEditorChange(writing, compressed, emptySet(), options)
            val later = compressed.withOutlineAdditions(first.title, mapOf(compressed.outlines.single() to "寻到故人"))
            val meta = lib.saveEditorChange(compressed, later, emptySet(), options)
            val history = meta.outlineHistory
            assertEquals(listOf(first.id, first.id), history.versions.map { it.volumeId })
            assertEquals(listOf(compressed.outlines, later.outlines), history.versions.map { it.snapshot.items })
            data.editOutlineHistory(later, meta, history.delete(history.versions.first().id))
            assertEquals(history.versions.last(), data.meta(later.id).outlineHistory.versions.single())
            assertEquals(later, lib.shelf().single())
        }
    }

    @Test fun onlyCommittedChangesCreateOnePostUpdateRecordAndDeletionSurvivesAutosave() {
        Library.open(root).use { lib ->
            val data = lib.shelfData
            lib.save(start)
            lib.save(writing)
            val original = data.meta(start.id).outlineHistory.original!!
            assertEquals(start.outlines, original.items)
            val compression = local.copy(pendingCompressionVolumeId = first.id)
            val noChange = lib.saveEditorChange(writing, writing, emptySet(), compression)
            assertTrue(noChange.outlineHistory.versions.isEmpty())
            assertThrows(IllegalStateException::class.java) {
                data.recordSave(compressed, writing, compression, false) { error("模拟书稿写入失败") }
            }
            assertEquals(noChange, data.meta(writing.id))
            val saved = lib.saveEditorChange(writing, compressed, emptySet(), compression)
            val history = saved.outlineHistory
            val version = history.versions.single()
            assertEquals(compressed.outlineSnapshot(local), version.snapshot)
            assertEquals(original, history.original)
            assertNull(saved.pendingCompressionVolumeId)
            assertEquals(history, history.saveManual(version.snapshot, "换名重存"))
            assertEquals(compressed, compressed.withOutlineAdditions(first.title,
                mapOf(compressed.outlines.single() to " 已离家\n成为船长 ")))
            assertThrows(IllegalStateException::class.java) { lib.saveEditorChange(writing, compressed, emptySet(), compression) }
            assertThrows(IllegalArgumentException::class.java) { data.editOutlineHistory(compressed, saved, history.copy(original = null)) }
            assertThrows(IllegalArgumentException::class.java) { history.delete("原始大纲") }
            data.editOutlineHistory(compressed, saved, history.delete(version.id))
            assertThrows(IllegalStateException::class.java) { data.editOutlineHistory(compressed, saved, history) }
            // Simulate the editor retaining the old metadata after closing the history dialog.
            lib.saveEditorChange(compressed, compressed, emptySet(), saved.copy(chapterCursors = mapOf(writing.chapters[0].id to 1)))
            assertEquals(compressed, lib.shelf().single())
            assertEquals(local.volumeSummaries, data.meta(start.id).volumeSummaries)
            assertFalse(Files.readString(root.resolve("books/${start.id}.json")).contains("outlineHistory"))
        }
        Library.open(root).use { lib ->
            val history = lib.shelfData.meta(start.id).outlineHistory
            assertEquals(start.outlines, history.original!!.items)
            assertTrue(history.versions.isEmpty())
            assertEquals(compressed, lib.shelf().single())
        }
    }

    @Test fun oldBooksAreNotBackfilledAndManualVersionsAndRestoreLeaveManuscriptAlone() {
        Library.open(root).use { lib ->
            val data = lib.shelfData
            data.createOrEdit(writing, local, null)
            assertNull(data.meta(writing.id).outlineHistory.original)
            lib.save(compressed, writing, sync = true)
            val before = data.meta(writing.id)
            assertEquals(OutlineHistory(), before.outlineHistory)
            val snapshot = compressed.outlineSnapshot(before)
            val history = before.outlineHistory.saveManual(snapshot, "设定完成")
            data.editOutlineHistory(compressed, before, history)
            val revision = compressed.copy(outlines = compressed.outlines + DraftOutline(title = "新人物", order = 1))
            lib.saveEditorChange(compressed, revision, emptySet(), local.copy(outlineTemplates = emptyMap()))
            val next = revision.copy(outlines = snapshot.items)
            val saved = lib.saveEditorChange(revision, next, revision.removalsTo(next), snapshot.applyTo(data.meta(writing.id)))
            assertEquals(local.outlineTemplates, saved.outlineTemplates)
            assertEquals(local.volumeSummaries, saved.volumeSummaries)
            assertEquals(history, saved.outlineHistory)
            assertEquals(compressed, lib.shelf().single())
        }
    }

    @Test fun volumeCopyUsesRecordedIdsWithCurrentTextAndKeepsAnIndependentOriginal() {
        Library.open(root).use { lib ->
            val data = lib.shelfData
            data.createOrEdit(start, local, null)
            lib.save(writing)
            lib.saveEditorChange(writing, compressed, emptySet(), local.copy(pendingCompressionVolumeId = first.id))
            val current = compressed.copy(outlines = listOf(hero.copy(content = "已回乡")), chapters =
                compressed.chapters.map { it.copy(content = it.title + "修订") } + DraftChapter(title = "后加章", volumeId = first.id, order = 2))
            lib.save(current)
            val choices = current.outlineSources(data.meta(current.id))
            val copy = data.duplicate(current, true, true, true, choices.single { it.version != null })
            assertEquals("出海修订", copy.chapters.single().content)
            assertEquals("第一章", copy.chapters.single().summary)
            assertEquals(compressed.outlines.single().content, copy.outlines.single().content)
            val meta = data.meta(copy.id)
            assertEquals(mapOf(copy.volumes.single().id to "第一卷"), meta.volumeSummaries)
            assertEquals(copy.outlines, meta.outlineHistory.original!!.items)
            assertTrue(meta.outlineHistory.versions.isEmpty())
            val original = data.duplicate(current, true, false, false, choices.single { it.original })
            assertEquals(hero.content, original.outlines.single().content)
            assertNotEquals(hero.id, original.outlines.single().id)
            assertEquals(current.outlines.single().content, data.duplicate(current, true, false, false).outlines.single().content)
            assertThrows(IllegalArgumentException::class.java) { choices.last().version!!.copyRange(current.removeVolume(first.id)) }
        }
    }

    @Test fun mergeRepeatedFieldsByOccurrenceAndKeepUnselectedFieldsAndUnknownKeys() {
        val old = hero.copy(content = """[{"n":"显示标签","v":"江舟"},{"n":"经历","v":"甲"},{"n":"经历","v":"乙","key":"保留"}]""")
        val changed = old.copy(content = """[{"n":"显示标签","v":"江舟"},{"n":"经历","v":"不选"},{"n":"经历","v":"乙二"},{"n":"身份","v":"新船长"}]""")
        val original = start.copy(outlines = listOf(old)).outlineSnapshot(local)
        val extra = DraftOutline(title = "江舟", content = "同名者")
        val source = start.copy(outlines = listOf(changed, extra)).outlineSnapshot(local)
        val added = original.merge(original.additionsFrom(source).filter { it.field != 0 }, source)
        assertEquals(listOf("经历" to "甲", "经历" to "乙二", "身份" to "新船长"), EditorOutlineFields(added.items.first()).fields)
        assertTrue(added.items.first().content.contains("保留"))
        assertEquals(extra.id, added.items.last().id)
        assertTrue(added.previewComparedTo(original).contains("同名者"))
        assertEquals(listOf(old), original.items)
    }

    @Test fun backupFilteringAndRestoredHistoryRemapVolumeChapterAndOutlineIds() {
        Library.open(root).use { lib ->
            val data = lib.shelfData
            data.createOrEdit(start, local, null)
            lib.save(writing)
            lib.saveEditorChange(writing, compressed, emptySet(), local.copy(pendingCompressionVolumeId = first.id))
            val backup = backupSnapshot(lib, null)
            val filtered = backup.selected(setOf(start.id), emptySet(), false, false, false, false, true)
            assertEquals(OutlineHistory(), filtered.books.single().meta.outlineHistory)
            val path = root.resolve("test.zip")
            writeBackup(path, backup, data)
            restoreBackup(lib, null, readBackup(path))
            val restored = lib.shelf().single { it.id != start.id }
            val history = data.meta(restored.id).outlineHistory
            val saved = history.versions.single()
            assertEquals(restored.volumes.first().id, saved.volumeId)
            assertEquals(restored.outlines.single().id, history.original!!.items.single().id)
            assertEquals(restored.outlines, saved.snapshot.items)
            assertEquals(restored.chapters.first(), saved.copyRange(restored).chapters.single())
            assertNotEquals(first.id, saved.volumeId)
        }
    }
}
