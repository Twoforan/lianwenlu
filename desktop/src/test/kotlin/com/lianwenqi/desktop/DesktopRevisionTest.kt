package com.lianwenqi.desktop

import com.lianwenqi.app.agent.revision.*
import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftChapter
import com.lianwenqi.sync.DraftOutline
import com.lianwenqi.sync.DraftVolume
import com.lianwenqi.sync.newId
import com.lianwenqi.sync.requireId
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopRevisionTest {
    @get:Rule val temp = TemporaryFolder()
    private val root by lazy { temp.newFolder("计划模式").toPath() }
    private val first = DraftVolume(title = "东行")
    private val second = DraftVolume(title = "西归", order = 1)
    private val arrival = DraftChapter(volumeId = first.id, title = "抵达", content = "江引到了东岸。", summary = "抵达东岸", order = 5)
    private val returnTrip = DraftChapter(volumeId = second.id, title = "返程", content = "次日，江引乘船返程。", summary = "次日返程")
    private val hero = DraftOutline(category = "CHARACTER", title = "江引", content = "船主", updatable = true, tag = "主角")
    private val alias = DraftOutline(category = "CHARACTER", title = "江老板", content = "船主的别名", order = 1)
    private val place = DraftOutline(category = "WORLD", title = "东岸", content = "渡口", order = 2, updatable = true)
    private val book = BookDraft(title = "渡江", volumes = listOf(first, second), chapters = listOf(returnTrip, arrival),
        outlines = listOf(hero, alias, place))
    private val meta = ShelfMeta(volumeSummaries = mapOf(first.id to "东行卷梗概"))
    private val view = RevisionBook(book, meta)
    private val model = AssistantRuntimeModel(Api.Chat, "http://127.0.0.1:12345/v1", "local", "", 0.0, 4096)
    private val data = AssistantBookData(rules = mapOf("a" to "保留备注", "b" to "未启用"),
        ruleNames = mapOf("a" to "作者要求"), disabledRules = setOf("b"))
    private val settings = RevisionSettings(model, data, "绑定")
    private val scope = view.scope(RevisionAccess(), AssistantContext(), emptySet())
    private val merge = Change("MERGE", 1, listOf(2), reason = "同一人", evidence = listOf("o1", "o2"))
    private val add = Change("ADD", category = "WORLD", title = "渡船", fields = listOf(Field("类型", "木船")),
        reason = "已出现", evidence = listOf("o3"))

    private fun reviewed(vararg changes: Change, range: RevisionScope = scope): DesktopRevision {
        val task = view.prepare(range, REVISION_DEFAULT, emptyList(), settings)
        return task.copy(review = RevisionEdits.review(task.input,
            listOf(RevisionResponse(1, changes.toList(), emptyList())), view.current + view.archived))
    }
    private fun DesktopRevision.approve(i: Int) = Approval(requireNotNull(review), setOf(i), setOf(i))

    @Test fun registeredOnlyAndExplicitlyEmptySelectionsNeverBecomeFullReadAccess() {
        assertNull(scope.readIds)
        val ref = AssistantContext(setOf(arrival.id), setOf(arrival.id), setOf(hero.id), setOf(first.id))
        val excluded = setOf("o/${hero.id}", "c/${arrival.id}", "v/${first.id}", "s/${arrival.id}")
        val empty = view.scope(RevisionAccess(), ref, excluded)
        assertEquals(scope.copy(readIds = emptySet()), empty)
        assertEquals(empty, view.scope(RevisionAccess(narrowed = true), AssistantContext(), emptySet()))
        assertTrue(view.sources(empty, root, emptyList()).isEmpty())
        assertThrows(IllegalArgumentException::class.java) { view.prepare(empty, REVISION_DEFAULT, emptyList(), settings) }
        val allButOne = view.scope(RevisionAccess(), AssistantContext(), excluded)
        assertEquals(listOf(alias.title, place.title), view.prepare(allButOne, REVISION_DEFAULT, emptyList(), settings).input.items.map { it.title })
        val onlySummary = view.scope(RevisionAccess(), ref, excluded - "s/${arrival.id}")
        val sources = view.sources(onlySummary, root, emptyList())
        assertEquals(arrival.summary, sources.single().text)
        assertTrue(view.prepare(onlySummary, REVISION_DEFAULT, sources, settings).input.items.isEmpty())
        assertThrows(IllegalArgumentException::class.java) { view.prepare(onlySummary, "整理新卷大纲", sources, settings) }
        assertThrows(IllegalArgumentException::class.java) { view.prepare(scope, "请帮我续写一章", emptyList(), settings) }
    }

    @Test fun readWriteAndAdditionConstraintsRemainIndependentAtPreview() {
        val access = RevisionAccess(writeCategories = setOf("CHARACTER"), addCategories = setOf("WORLD"), lightningOnly = true)
        val restricted = view.scope(access, AssistantContext(), emptySet())
        val task = reviewed(add, merge, range = restricted)
        assertEquals(3, task.input.items.size)
        assertEquals(listOf(hero.title), task.input.items.filter(task.input::editable).map { it.title })
        assertEquals(listOf("WORLD"), task.input.additions)
        assertEquals(add.title, view.preview(task, task.approve(0)).adds.single().title)
        assertThrows(IllegalArgumentException::class.java) { view.preview(task, task.approve(1)) }
        val readOnly = view.scope(RevisionAccess(readOnly = setOf(hero.id), addCategories = emptySet()), AssistantContext(), emptySet())
        val locked = reviewed(add, merge, range = readOnly)
        assertThrows(IllegalArgumentException::class.java) { view.preview(locked, locked.approve(0)) }
        assertThrows(IllegalArgumentException::class.java) { view.preview(locked, locked.approve(1)) }
    }

    @Test fun completeSourcesFollowVolumesAndDeduplicateWithoutLosingProvenance() {
        val ref = AssistantContext(contents = setOf(returnTrip.id, arrival.id), summaries = setOf(returnTrip.id, arrival.id),
            volumeSummaries = setOf(first.id))
        val range = view.scope(RevisionAccess(), ref, emptySet())
        val sources = view.sources(range, root, emptyList())
        assertEquals(listOf(arrival.content, arrival.summary, returnTrip.content, returnTrip.summary, "东行卷梗概"), sources.map { it.text })
        val pasted = cacheRevisionText(root, arrival.content)
        val combined = view.sources(range, root, listOf(pasted))
        assertEquals(sources.map { it.text }, combined.map { it.text })
        val stamp = combined.first().stamp
        assertEquals("file:${pasted.id};${sources.first().stamp.key}", stamp.key)
        assertTrue(pasted.name in stamp.label && arrival.title in stamp.label)
        val task = view.prepare(range, "整理新卷大纲", combined, settings)
        assertEquals(combined.map { it.stamp }, task.input.sources)
        val changed = RevisionBook(book.copy(chapters = listOf(returnTrip, arrival.copy(content = "新的正文"))), meta, task.ids)
        assertNotEquals(task.input.sources, changed.sources(range, root, listOf(pasted)).map { it.stamp })
        val missing = RevisionBook(book.copy(chapters = listOf(returnTrip)), meta, task.ids)
        assertThrows(IllegalArgumentException::class.java) { missing.sources(range, root, listOf(pasted)) }
    }

    @Test fun longPlainTextIsCompleteAndInvalidOrNonTextAttachmentsFailClosed() {
        val original = "雪".repeat(210_000) + "全文结尾"
        val file = cacheRevisionText(root, original)
        assertEquals(original, file.revisionText(root))
        val path = cachePath(root, file.id)
        Files.write(path, original.toByteArray(Charsets.UTF_16))
        assertEquals(original, file.revisionText(root))
        assertThrows(IllegalArgumentException::class.java) { file.copy(mime = "image/jpeg").revisionText(root) }
        assertThrows(IllegalArgumentException::class.java) { file.copy(url = "https://example.org").revisionText(root) }
        Files.write(path, byteArrayOf(-61, 40))
        assertThrows(IllegalStateException::class.java) { file.revisionText(root) }
        assertThrows(IllegalArgumentException::class.java) { cacheRevisionText(root, "\u0000") }
    }

    @Test fun resumeChecksBookRuleModelPermissionTemplateAndAuthorizedRows() {
        val task = reviewed(merge)
        assertEquals(listOf("作者要求\n保留备注"), task.input.rules)
        view.validate(task, settings, analysis = true)
        val modifications = listOf(RevisionSettings(model.copy(model = "other"), data, "绑定"),
            RevisionSettings(model, data.copy(disabledRules = emptySet()), "绑定"),
            RevisionSettings(model, data.copy(writePolicy = AgentWritePolicy.AUTO_ALLOW_NORMAL), "绑定"),
            RevisionSettings(model, data, "另一个绑定"))
        modifications.forEach { changed ->
            assertThrows(IllegalArgumentException::class.java) { view.validate(task, changed, analysis = false) }
        }
        val other = RevisionBook(book.copy(id = newId()), meta, task.ids)
        assertThrows(IllegalArgumentException::class.java) { other.validate(task, settings, analysis = false) }
        assertThrows(IllegalArgumentException::class.java) { RevisionBook(book, meta, task.ids + hero.id) }
        val template = meta.copy(outlineTemplates = mapOf("WORLD" to OutlineTemplate(listOf("地点"), true)))
        assertThrows(IllegalArgumentException::class.java) { RevisionBook(book, template, task.ids).validate(task, settings, false) }
        val modified = RevisionBook(book.copy(outlines = listOf(hero.copy(content = "手动修改"), alias, place)), meta, task.ids)
        assertThrows(IllegalArgumentException::class.java) { modified.validate(task, settings, true) }
        assertThrows(IllegalArgumentException::class.java) { modified.preview(task, task.approve(0)) }
    }

    @Test fun conflictingHiddenNamesChangedEvidenceAndChangedOrderingBlockApplication() {
        val restricted = scope.copy(readIds = setOf(3L))
        val collision = reviewed(add.copy(title = "江·引"), range = restricted)
        assertTrue(collision.review!!.proposals.isEmpty())
        assertEquals(1, collision.review!!.conflicts.size)
        val task = reviewed(add)
        val approve = task.approve(0)
        val plan = view.preview(task, approve)
        val modified = RevisionBook(book.copy(outlines = listOf(hero, alias, place.copy(content = "已更改"))), meta, task.ids)
        assertThrows(IllegalArgumentException::class.java) { modified.preview(task, approve) }
        val manual = DraftOutline(title = "手写", order = 5)
        val updated = book.copy(outlines = book.outlines + manual)
        Library.open(root).use { library ->
            library.save(updated)
            val latest = RevisionBook(updated, meta, task.ids)
            assertThrows(IllegalArgumentException::class.java) { latest.commit(library, newId(), task, approve, plan) }
            assertEquals(updated, library.shelf().single())
            assertTrue(library.shelfData.meta(book.id).revisionJournal.batches.isEmpty())
        }
    }

    @Test fun partialMergeSurvivesLostReceiptAndRemainingAdditionUsesFreshUuid() {
        val task = reviewed(add, merge).copy(selection = Selection(1, setOf(1), setOf(1)))
        val turn = AssistantTurn(prompt = REVISION_DEFAULT, mode = REVISION_MODE).withRevision(task)
        AssistantStore(root, book.id, agent = true).save(data.copy(sessions = listOf(AssistantSession(turns = listOf(turn)))))
        val manual = DraftOutline(title = "书前手记", order = -1)
        val updated = book.copy(outlines = listOf(manual) + book.outlines)
        val approved = task.approve(1)
        val expected = view.preview(task, approved)
        val submitted = Library.open(root).use { library ->
            library.save(updated)
            val latest = RevisionBook(updated, meta, task.ids)
            latest.validate(task, settings, analysis = false)
            latest.commit(library, turn.id, task, approved, expected)
        }
        Library.open(root).use { library ->
            val stored = AssistantStore(root, book.id, agent = true).load().sessions.single().turns.single()
            val journal = library.shelfData.meta(book.id).revisionJournal
            val mergedBook = library.shelf().single()
            assertEquals(listOf(manual.id, hero.id, place.id), mergedBook.outlines.map { it.id })
            assertEquals(manual, mergedBook.outlines.first())
            assertEquals(book.chapters, mergedBook.chapters)
            assertEquals(mapOf(alias.id to hero.id), journal.archivedTo)
            val recovered = requireNotNull(stored.revision).reconcile(stored.id, journal)
            assertEquals(submitted, recovered)
            assertNull(recovered.selection)
            assertEquals(listOf(0), recovered.review!!.pending)
            assertEquals(recovered, recovered.reconcile(stored.id, journal))
            val latest = RevisionBook(mergedBook, library.shelfData.meta(book.id), recovered.ids)
            latest.validate(recovered, settings, analysis = false)
            assertEquals(1L, latest.archived.single().archivedTo)
            val remaining = recovered.approve(0)
            val done = latest.commit(library, turn.id, recovered, remaining, latest.preview(recovered, remaining))
            val review = requireNotNull(done.review)
            assertTrue(review.pending.isEmpty())
            assertEquals(2, review.commits.distinct().size)
            val added = library.shelf().single().outlines.single { it.title == add.title }
            assertFalse(requireId(added.id) in task.ids)
            assertEquals(2, library.shelfData.meta(book.id).revisionJournal.batches.size)
        }
    }
}
