package com.lianwenqi.desktop

import com.lianwenqi.app.agent.revision.*
import com.lianwenqi.app.data.OUTLINE_HEAD_LABEL
import com.lianwenqi.app.data.encodeOutlineFields
import com.lianwenqi.app.data.entity.OutlineItem
import java.awt.Component
import java.awt.Container
import java.awt.event.ActionEvent
import javax.swing.*
import org.junit.Assert.*
import org.junit.Test

class DesktopRevisionReviewTest {
    private val hero = OutlineItem(id = 1, bookId = 5, title = "林玄", content = "北山人", pinned = true, tag = "甲")
    private val second = OutlineItem(id = 2, bookId = 5, title = "青衣客", content = "在渡口出现", updatable = true)
    private val input = RevisionInput(RevisionScope(5), "核对大纲", emptyList(), listOf(hero, second), listOf("STORY"),
        emptyMap(), emptySet(), emptyList(), 1, "本地模型", "测试", 0, 0, AgentWritePolicy.ASK_EVERY_TIME.name, "风雪")
    private val archive = Change("ARCHIVE", 2, reason = "按要求归档", evidence = listOf("o2"))
    private val add = Change("ADD", category = "STORY", title = "白露", fields = listOf(Field("身份", "旅人")),
        reason = "旧大纲提及", evidence = listOf("o1"))
    private fun review(vararg changes: Change) = RevisionEdits.review(input,
        listOf(RevisionResponse(1, changes.toList(), emptyList())), input.items)

    @Test fun switchingMergeTargetRebuildsEachTimeAndRetainsBothSources() {
        val original = review(Change("MERGE", 1, listOf(2), reason = "身份已确认", evidence = listOf("o1", "o2")))
        val swapped = original.reviseProposal(input, 0, primary = 2)
        val prop = swapped.proposals.single()
        assertTrue(prop.risk)
        assertEquals(listOf(hero), prop.archived)
        assertEquals(2L, prop.result.id)
        assertTrue(prop.result.updatable)
        assertTrue(prop.result.revisionFields().containsAll(listOf("别名" to hero.title, "内容" to hero.content, "内容" to second.content)))
        assertEquals(original.copy(revision = 3), swapped.reviseProposal(input, 0, primary = 1))
        assertThrows(IllegalArgumentException::class.java) { swapped.reviseProposal(input, 0, primary = 999) }
    }

    @Test fun editedSuggestionsRetainIdentityAndRequireExplicitReapproval() {
        val initial = review(Change("UPDATE", 2, addFields = listOf(Field("身份", "旅人")), reason = "核对", evidence = listOf("o2")))
        val title = "隐士"
        val fields = listOf(OUTLINE_HEAD_LABEL to title, "经历" to "上山", "经历" to "下山")
        val edit = second.copy(title = title, content = encodeOutlineFields(fields), pinned = true, tag = "变更", category = "其它")
        val next = initial.reviseProposal(input, 0, edited = edit)
        val p = next.proposals.single()
        assertEquals(2, next.revision)
        assertTrue(p.risk)
        assertEquals(second.copy(title = title, content = encodeOutlineFields(fields + ("别名" to second.title))), p.result)
        assertThrows(IllegalArgumentException::class.java) {
            RevisionEdits.simulate(input.copy(policy = AgentWritePolicy.AUTO_ALLOW_NORMAL.name),
                Approval(next, setOf(0), emptySet()), input.items, emptyList())
        }
        val rejected = next.reviseProposal(input, 0)
        assertTrue(rejected.pending.isEmpty())
        assertThrows(IllegalArgumentException::class.java) { rejected.reviseProposal(input, 0, edited = edit) }
        assertThrows(IllegalArgumentException::class.java) { initial.reviseProposal(input, 0, edited = hero) }
    }

    @Test fun riskyChoiceAndFinalWriteHaveSeparateConfirmationsAndUndoShowsTheReceipt() = onEdt {
        val selected = mutableListOf<Selection>()
        val confirmed = mutableListOf<String>()
        val written = mutableListOf<Approval>()
        val undone = mutableListOf<String>()
        var accepted = false
        val panel = DesktopRevisionReview(input, emptyList(), review(archive), null, { selected += it },
            { RevisionEdits.simulate(input, it, input.items, emptyList()) }, { fail() }, { approval, expected ->
                written += approval
                assertEquals(0L, expected.after.single().archivedTo)
                approval.review.copy(applied = approval.selected, revision = 2, receipts = listOf("已归档 1 条"), commits = listOf("批次1"))
            }, undo = { undone += it }, confirm = { _, title, _ -> confirmed += title; accepted })
        val submit = panel.submit()
        assertFalse(panel.all().isVisible)
        assertFalse(submit.isEnabled)
        assertTrue(panel.tree().filterIsInstance<JTextArea>().any { it.name == "原大纲" && second.content in it.text })
        assertEquals("o2", (panel.tree().single { it.name == "revision.evidence" } as JComboBox<*>).selectedItem)
        panel.toggle(0)
        assertTrue(selected.isEmpty())
        accepted = true
        panel.toggle(0)
        assertEquals(Selection(1, setOf(0), setOf(0)), selected.single())
        assertEquals("确认写入 1 条 · 归档 1 条", submit.text)
        accepted = false
        submit.doClick(0)
        assertTrue(written.isEmpty())
        accepted = true
        submit.doClick(0)
        assertEquals(1, written.size)
        assertEquals(4, confirmed.size)
        assertFalse(submit.isVisible)
        panel.button("撤销本次更新").doClick(0)
        assertEquals(listOf("批次1"), undone)
        assertTrue(panel.tree().filterIsInstance<JTextArea>().any { "本批已撤销" in it.text })
    }

    @Test fun automaticAndBatchPoliciesNeverIncludeRiskInBulkOrCommitOnOpen() = onEdt {
        for (policy in AgentWritePolicy.entries) {
            val settings = input.copy(policy = policy.name)
            val selected = mutableListOf<Selection>()
            val panel = DesktopRevisionReview(settings, emptyList(), review(add, archive), Selection(0, setOf(1), setOf(1)),
                { selected += it }, { RevisionEdits.simulate(settings, it, input.items, emptyList()) }, { fail() },
                { _, _ -> error("不能自动提交") })
            assertEquals(policy == AgentWritePolicy.AUTO_ALLOW_NORMAL, panel.submit().isEnabled)
            assertEquals(policy != AgentWritePolicy.ASK_EVERY_TIME, panel.all().isVisible)
            if (policy == AgentWritePolicy.ASK_EVERY_TIME) {
                panel.toggle(0)
                assertEquals(setOf(0), selected.single().explicit)
            } else {
                if (panel.all().isSelected) panel.all().doClick(0)
                panel.all().doClick(0)
                assertEquals(Selection(1, setOf(0), emptySet()), selected.last())
            }
            assertEquals("确认写入 1 条 · 归档 0 条", panel.submit().text)
        }
    }

    @Test fun disputedItemsAndChangedTargetsAreNeverWrittenBySelectingThem() = onEdt {
        val conflict = Dispute(listOf(1), "身份待核实", listOf("o1"))
        val saved = mutableListOf<Review>()
        val panel = DesktopRevisionReview(input, emptyList(), review(archive).copy(conflicts = listOf(conflict)),
            Selection(1, setOf(0), setOf(0)), {}, { RevisionEdits.simulate(input, it, listOf(hero), emptyList()) },
            { saved += it }, { _, _ -> error("证据失效") }, confirm = { _, _, _ -> true })
        assertFalse(panel.submit().isEnabled)
        val filter = panel.tree().single { it.name == "revision.filter" } as JComboBox<*>
        filter.selectedItem = "争议"
        panel.toggle(0)
        assertFalse(panel.submit().isEnabled)
        panel.button("保留原文").doClick(0)
        assertTrue(saved.single().conflicts.isEmpty())
        assertTrue(saved.single().decisions.joinToString().contains(conflict.reason))
        assertEquals(2, saved.single().revision)
        panel.button("放弃剩余草案").doClick(0)
        assertTrue(saved.last().discarded)
        assertFalse(panel.submit().isVisible)
    }

    private fun DesktopRevisionReview.toggle(index: Int) {
        list.selectedIndex = index
        list.getActionForKeyStroke(KeyStroke.getKeyStroke("SPACE")).actionPerformed(ActionEvent(list, 0, ""))
    }
    private fun Container.submit() = tree().single { it.name == "revision.commit" } as JButton
    private fun Container.all() = tree().single { it.name == "revision.all" } as JCheckBox
    private fun Container.button(title: String) = tree().filterIsInstance<JButton>().single { it.text == title }
    private fun Container.tree(): Sequence<Component> = sequence {
        for (child in components) {
            yield(child)
            if (child is Container) yieldAll(child.tree())
        }
    }
    private fun onEdt(block: () -> Unit) = SwingUtilities.invokeAndWait {
        setupUi()
        try { block() } finally { setupUi() }
    }
}
