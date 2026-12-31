package com.lianwenqi.desktop

import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftOutline
import com.lianwenqi.sync.Scope
import com.lianwenqi.sync.newId
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RevisionJournalTest {
    @get:Rule val temp = TemporaryFolder()
    private val root by lazy { temp.newFolder("大纲书库").toPath() }
    private val main = DraftOutline(title = "江舟", content = "少侠", pinned = true)
    private val alias = DraftOutline(title = "少主", order = 1, content = "原名江舟", updatable = true)
    private val removed = DraftOutline(title = "旧线索", order = 2)
    private val other = DraftOutline(title = "别处", order = 3)
    private val start = newBook("渡江", "保留章节正文").copy(outlines = listOf(main, alias, removed, other))
    private val merged = main.copy(content = "少侠，别名少主")
    private val done = start.copy(outlines = listOf(merged, other))
    private val task = newId()
    private val destinations = mapOf(alias.id to main.id, removed.id to null)
    private fun Library.applyPlan() = commitRevision(start, done, task, 1, destinations, "合并与归档", setOf(0, 1))
    private fun Library.meta() = shelfData.meta(start.id)

    @Test fun commitAndUndoAreIdempotentAcrossReopenAndPreserveOtherEdits() {
        val peer = newId()
        val batchId = Library.open(root).use { lib ->
            lib.save(start)
            val batchId = lib.applyPlan()
            assertEquals(batchId, lib.applyPlan())
            assertEquals(done, lib.shelf().single())
            val meta = lib.meta()
            assertEquals(start.outlines, meta.outlineHistory.versions.single().snapshot.items)
            assertTrue(meta.outlineHistory.versions.single().revisionBackup)
            assertEquals(setOf(0, 1), meta.revisionJournal.find(task, 1)!!.selected)
            assertEquals(listOf(alias, removed), meta.revisionJournal.archived)
            assertEquals(destinations, meta.revisionJournal.archivedTo)
            assertThrows(IllegalArgumentException::class.java) {
                lib.commitRevision(start, done, task, 1, destinations, "重复", setOf(0))
            }
            val store = DesktopShelf(lib, { true }, {})
            assertThrows(IllegalStateException::class.java) { store.read(done.id, peer, Scope()) }
            assertThrows(IllegalStateException::class.java) { lib.save(start, done, sync = true) }
            assertThrows(IllegalStateException::class.java) { lib.save(start) }
            assertNull(store.read(done.id, peer, Scope(false, true))!!.value.draft)
            batchId
        }
        Library.open(root).use { lib ->
            assertEquals(batchId, lib.applyPlan())
            val edit = other.copy(content = "手写", updatable = true)
            lib.save(done.copy(outlines = listOf(merged, edit)))
            lib.undoRevision(start.id, batchId)
            lib.undoRevision(start.id, batchId)
            val restored = start.copy(outlines = listOf(main, alias, removed, edit))
            assertEquals(restored, lib.shelf().single())
            assertTrue(lib.meta().revisionJournal.find(task, 1)!!.undone)
            assertEquals(2, lib.meta().outlineHistory.versions.size)
            assertTrue(lib.meta().revisionJournal.archived.isEmpty())
            assertEquals(restored, DesktopShelf(lib, { true }, {}).read(start.id, peer, Scope())!!.value.draft)
        }
    }

    @Test fun restoredRowsAndEditedMergeTargetsBlockUndoWithoutPartialWrites() {
        Library.open(root).use { lib ->
            lib.save(start)
            val key = lib.applyPlan()
            val changed = done.copy(outlines = listOf(merged.copy(pinned = false), other))
            lib.save(changed)
            assertThrows(IllegalArgumentException::class.java) { lib.undoRevision(start.id, key) }
            assertEquals(changed, lib.shelf().single())
            assertEquals(1, lib.meta().outlineHistory.versions.size)
            lib.save(done)
            lib.restoreRevision(start.id, alias.id)
            assertThrows(IllegalArgumentException::class.java) { lib.undoRevision(start.id, key) }
            assertEquals(listOf(merged, alias, other), lib.shelf().single().outlines)
            assertEquals(mapOf(removed.id to null), lib.meta().revisionJournal.archivedTo)
        }
    }

    @Test fun editingAnExistingMergeTargetCanBeUndoneInReverseOrderWithoutRestoringItsSources() {
        Library.open(root).use { lib ->
            lib.save(start)
            val first = lib.applyPlan()
            val edited = done.copy(outlines = listOf(merged.copy(content = "少侠，别名少主，现居江南"), other))
            val second = lib.commitRevision(done, edited, newId(), 1, emptyMap(), "更新居住地", setOf(0))
            assertThrows(IllegalArgumentException::class.java) { lib.undoRevision(start.id, first) }
            assertEquals(edited, lib.shelf().single())
            lib.undoRevision(start.id, second)
            assertEquals(done, lib.shelf().single())
            assertEquals(destinations, lib.meta().revisionJournal.archivedTo)
            lib.undoRevision(start.id, first)
            assertEquals(start, lib.shelf().single())
            assertTrue(lib.meta().revisionJournal.archived.isEmpty())
        }
    }

    @Test fun undoingAnAdditionKeepsTheOriginalSyncIdInTheRecycleBin() {
        val empty = start.copy(outlines = emptyList())
        Library.open(root).use { lib ->
            lib.save(empty)
            val batch = lib.commitRevision(empty, start, task, 1, emptyMap(), "创建初始大纲")
            assertTrue(lib.meta().outlineHistory.versions.single().snapshot.items.isEmpty())
            lib.undoRevision(start.id, batch)
            assertEquals(empty, lib.shelf().single())
            assertEquals(start.outlines, lib.meta().revisionJournal.archived)
            lib.restoreRevision(start.id, main.id)
            assertEquals(main, lib.shelf().single().outlines.single())
        }
    }

    @Test fun rearchivingTheSameItemCannotBeUndoneByAnOlderReceipt() {
        Library.open(root).use { lib ->
            lib.save(start)
            val archive = mapOf(removed.id to null)
            val changed = start.copy(outlines = start.outlines - removed)
            val first = lib.commitRevision(start, changed, task, 1, archive, "第一次归档")
            lib.restoreRevision(start.id, removed.id)
            val second = lib.commitRevision(start, changed, task, 2, archive, "第二次归档")
            assertThrows(IllegalArgumentException::class.java) { lib.undoRevision(start.id, first) }
            assertEquals(changed, lib.shelf().single())
            lib.undoRevision(start.id, second)
            assertEquals(start, lib.shelf().single())
        }
    }

    @Test fun invalidChangesAndInterruptedDraftWriteRestoreThePreviousMetadata() {
        Library.open(root).use { lib ->
            lib.save(start)
            val before = lib.meta()
            assertThrows(IllegalArgumentException::class.java) {
                lib.commitRevision(start, done.copy(title = "越权"), task, 1, destinations, "修改书名")
            }
            assertThrows(IllegalArgumentException::class.java) {
                lib.commitRevision(start, done, task, 1, destinations + (alias.id to removed.id), "无效主项")
            }
            val next = before.copy(revisionJournal = RevisionJournal(listOf(alias, removed), destinations))
            assertThrows(IllegalStateException::class.java) {
                lib.shelfData.recordSave(done, start, next, false, revision = true) { error("写入中断") }
            }
            assertEquals(before, lib.meta())
            assertEquals(start, lib.shelf().single())
        }
        Library.open(root).use { lib ->
            assertEquals(RevisionJournal(), lib.meta().revisionJournal)
            lib.applyPlan()
        }
        // Recreate the disk image immediately before the second atomic move publishes the draft.
        val draft = root.resolve("books/${start.id}.json")
        val previous = root.resolve("backups/${start.id}.before-delete.json")
        Files.write(draft, Files.readAllBytes(previous))
        Library.open(root).use { lib ->
            assertTrue(lib.unreadable.isEmpty())
            assertEquals(start, lib.shelf().single())
            assertEquals(RevisionJournal(), lib.meta().revisionJournal)
            assertTrue(lib.meta().outlineHistory.versions.isEmpty())
            lib.applyPlan()
            assertEquals(done, lib.shelf().single())
        }
    }

    @Test fun copyAndBackupRemapArchiveTargetsAndStripApprovals() {
        Library.open(root).use { lib ->
            lib.save(start)
            lib.applyPlan()
            fun checkCopy(copy: BookDraft) {
                val journal = lib.shelfData.meta(copy.id).revisionJournal
                assertTrue(journal.batches.isEmpty())
                assertEquals(listOf(alias.title, removed.title), journal.archived.map { it.title })
                assertTrue(journal.archived.none { it.id in destinations })
                val primary = copy.outlines.first().id
                assertNotEquals(main.id, primary)
                assertEquals(primary, journal.archivedTo[journal.archived.first().id])
                assertNull(journal.archivedTo[journal.archived.last().id])
            }
            val backup = backupSnapshot(lib, null)
            val partial = backup.selected(setOf(start.id), emptySet(), false, false, false, false, true)
            assertEquals(RevisionJournal(), partial.books.single().meta.revisionJournal)
            val zip = root.resolve("导出.zip")
            writeBackup(zip, backup, lib.shelfData)
            restoreBackup(lib, null, readBackup(zip))
            val restored = lib.shelf().single { it.id != start.id }
            checkCopy(restored)
            val meta = lib.shelfData.meta(restored.id)
            val prior = meta.outlineHistory.versions.single().snapshot
            assertEquals(meta.revisionJournal.archived.first().id, prior.items[1].id)
            val next = restored.copy(outlines = prior.items)
            lib.saveEditorChange(restored, next, restored.removalsTo(next), prior.applyTo(meta))
            assertTrue(lib.shelfData.meta(restored.id).revisionJournal.archived.isEmpty())
            checkCopy(lib.shelfData.duplicate(done, true, false, false))
            val oldVersion = done.outlineSources(lib.meta()).single { it.version != null }
            val copy = lib.shelfData.duplicate(done, true, false, false, oldVersion)
            assertEquals(RevisionJournal(), lib.shelfData.meta(copy.id).revisionJournal)
            assertEquals(destinations, lib.meta().revisionJournal.archivedTo)
        }
    }
}
