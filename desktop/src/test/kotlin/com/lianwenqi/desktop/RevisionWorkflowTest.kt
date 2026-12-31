package com.lianwenqi.desktop

import com.lianwenqi.app.agent.revision.*
import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftChapter
import com.lianwenqi.sync.DraftOutline
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RevisionWorkflowTest {
    @get:Rule val temp = TemporaryFolder()
    private val root by lazy { temp.newFolder("审核工作流").toPath() }
    private val hero = DraftOutline(category = "CHARACTER", title = "舟子", content = "船主")
    private val chapter = DraftChapter(title = "夜航", content = "舟子驶向江心。")
    private val book = BookDraft(title = "渡江", outlines = listOf(hero), chapters = listOf(chapter))
    private val model = AssistantRuntimeModel(Api.Chat, "http://127.0.0.1:12345/v1", "local", "", 0.0, 4096)
    private var settings = RevisionSettings(model, AssistantBookData(), "绑定")
    private var excluded = emptySet<String>()
    private val file by lazy { cacheRevisionText(root, "江心有座灯塔。") }
    private fun history() = AssistantStore(root, null, agent = true)
    private fun storedTurn() = history().load().sessions.single().turns.single()

    @Before fun prepareReview() {
        Library.open(root).use { library ->
            library.save(book)
            val view = RevisionBook(book, library.shelfData.meta(book.id))
            val reference = AssistantContext(contents = setOf(chapter.id))
            val scope = view.scope(RevisionAccess(), reference, emptySet())
            val files = listOf(file)
            val task = view.prepare(scope, REVISION_DEFAULT, view.sources(scope, root, files), settings)
            val changes = listOf(
                Change("ADD", category = "WORLD", title = "灯塔", fields = listOf(Field("位置", "江心")),
                    reason = "原文出现", evidence = listOf("s1.p0")),
                Change("UPDATE", 1, addFields = listOf(Field("行程", "夜航")),
                    reason = "章节记录", evidence = listOf("s2.p0", "o1"))
            )
            val review = RevisionEdits.review(task.input, listOf(RevisionResponse(1, changes, emptyList())), view.current)
            val turn = AssistantTurn(prompt = REVISION_DEFAULT, mode = REVISION_MODE, attachments = files)
                .withRevision(task.copy(review = review))
            val session = AssistantSession(referenceId = book.id, revisionReference = reference, turns = listOf(turn))
            history().save(AssistantBookData(sessions = listOf(session)))
        }
    }

    private fun Library.openReview(loseReceipt: Boolean = false): RevisionReviewSession {
        val store = history()
        var data = store.load()
        return RevisionReviewSession(this, data.sessions.single().turns.single(), { settings }, { excluded }) { before, after ->
            if (loseReceipt) error("模拟聊天文件保存失败")
            val session = data.sessions.single()
            val turn = session.turns.single()
            assertEquals(before, turn.revision)
            data = data.copy(sessions = listOf(session.copy(turns = listOf(turn.withRevision(after)))))
            store.save(data)
        }
    }

    private fun Library.preview(session: RevisionReviewSession, index: Int): Pair<Approval, WriteSet> {
        val task = session.task
        val view = RevisionBook(shelf().single(), shelfData.meta(book.id), task.ids)
        val approval = Approval(requireNotNull(task.review), setOf(index), setOf(index))
        return approval to view.preview(task, approval)
    }

    @Test fun editsClearPriorConsentAndPartialWritesResumeAfterReopening() {
        Library.open(root).use { library ->
            val session = library.openReview()
            val (old, plan) = library.preview(session, 0)
            val selection = Selection(old.review.revision, old.selected, old.explicit)
            session.remember(selection)
            assertEquals(selection, storedTurn().revision!!.selection)
            val edited = old.review.proposals.first().result.copy(title = "江心灯塔")
            session.edit(old.review.reviseProposal(session.task.input, 0, edited = edited))
            assertNull(storedTurn().revision!!.selection)
            assertThrows(IllegalArgumentException::class.java) { session.remember(selection) }
            assertThrows(IllegalArgumentException::class.java) { session.commit(old, plan) }
            assertEquals(book, library.shelf().single())
            val (approved, expected) = library.preview(session, 0)
            val partial = session.commit(approved, expected)
            assertEquals(listOf(1), partial.pending)
            assertEquals(partial, storedTurn().revision!!.review)
            assertEquals("江心灯塔", library.shelf().single().outlines.last().title)
            val backup = library.shelfData.meta(book.id).outlineHistory.versions.single { it.revisionBackup }
            assertEquals(book.outlines, backup.snapshot.items)
        }
        Library.open(root).use { library ->
            val session = library.openReview()
            val (approved, expected) = library.preview(session, 1)
            val done = session.commit(approved, expected)
            assertEquals(setOf(0, 1), done.applied)
            assertEquals(2, done.commits.distinct().size)
            assertTrue("夜航" in library.shelf().single().outlines.first().content)
            done.commits.asReversed().forEach { library.undoRevision(book.id, it) }
        }
        Library.open(root).use { library ->
            assertEquals(book, library.shelf().single())
            val journal = library.shelfData.meta(book.id).revisionJournal
            assertEquals("江心灯塔", journal.archived.single().title)
            assertTrue(journal.batches.all { it.undone })
            assertTrue(library.openReview().task.review!!.pending.isEmpty())
        }
    }

    @Test fun finalApprovalRechecksSettingsExclusionsAndSourceContents() {
        Library.open(root).use { library ->
            val session = library.openReview()
            val (approved, expected) = library.preview(session, 0)
            fun blocked() {
                assertThrows(IllegalArgumentException::class.java) { session.commit(approved, expected) }
                assertTrue(library.shelfData.meta(book.id).revisionJournal.batches.isEmpty())
                assertEquals(book.outlines, library.shelf().single().outlines)
            }
            val original = settings
            settings = RevisionSettings(model, AssistantBookData(writePolicy = AgentWritePolicy.AUTO_ALLOW_NORMAL), "绑定")
            blocked()
            settings = original
            excluded = setOf("o/${hero.id}")
            blocked()
            excluded = setOf("c/${chapter.id}")
            blocked()
            excluded = emptySet()
            library.save(book.copy(chapters = listOf(chapter.copy(content = "舟子驶向江岸。"))))
            blocked()
            library.save(book)
            Files.writeString(cachePath(root, file.id), "岸边有座灯塔。")
            blocked()
        }
    }

    @Test fun lostConversationReceiptIsReconciledExactlyOnceWithoutUsingModelOrFiles() {
        Library.open(root).use { library ->
            val session = library.openReview(loseReceipt = true)
            val (approved, expected) = library.preview(session, 0)
            val failure = assertThrows(IllegalStateException::class.java) { session.commit(approved, expected) }
            assertTrue(failure.message.orEmpty().contains("已写入"))
            assertTrue(storedTurn().revision!!.review!!.commits.isEmpty())
        }
        Files.delete(cachePath(root, file.id))
        Library.open(root).use { library ->
            val batch = library.shelfData.meta(book.id).revisionJournal.batches.single()
            val display = history().load().reconcileRevisions(library.shelfData)
            val reply = display.sessions.single().turns.single()
            assertEquals(listOf(batch.id), reply.revision!!.review!!.commits)
            assertTrue("部分已写入" in reply.reply)
            assertSame(display, display.reconcileRevisions(library.shelfData))
            val recovered = library.openReview().task
            assertEquals(listOf(batch.id), recovered.review!!.commits)
            assertEquals(listOf(1), recovered.review!!.pending)
            assertEquals(recovered, storedTurn().revision)
            assertEquals(recovered, library.openReview().task)
            assertEquals(2, library.shelf().single().outlines.size)
            library.undoRevision(book.id, batch.id)
            assertEquals(book, library.shelf().single())
        }
    }

    @Test fun undoInReviewOrBookJournalUpdatesReceiptsButNeverReopensAppliedSuggestions() {
        Library.open(root).use { library ->
            val session = library.openReview()
            for (i in 0..1) {
                val (approved, expected) = library.preview(session, i)
                session.commit(approved, expected)
            }
            val ids = session.task.review!!.commits
            session.undo(ids.last())
            assertTrue("已撤销 1/2 批" in storedTurn().reply)
            assertEquals(setOf(ids.last()), storedTurn().revision!!.undone)
            library.undoRevision(book.id, ids.first())
        }
        Files.delete(cachePath(root, file.id))
        Library.open(root).use { library ->
            val old = history().load()
            assertSame(old, old.reconcileRevisions(library.shelfData, "其他书"))
            val repaired = old.reconcileRevisions(library.shelfData)
            val turn = repaired.sessions.single().turns.single()
            assertTrue("已撤销全部 2 批写入" in turn.reply && "已撤销全部 2 批写入" in turn.log)
            assertFalse("已新增" in turn.reply)
            assertTrue(turn.revision!!.review!!.pending.isEmpty())
            assertEquals(2, turn.revision!!.review!!.receipts.size)
            assertSame(repaired, repaired.reconcileRevisions(library.shelfData))
            assertEquals(book, library.shelf().single())
        }
    }
}
