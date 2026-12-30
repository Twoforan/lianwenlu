package com.lianwenqi.desktop

import com.lianwenqi.sync.BookDraft
import java.awt.Component
import java.awt.Dimension
import java.awt.Insets

internal enum class AgentWritePolicy(val title: String, val level: String, val explanation: String) {
    ASK_EVERY_TIME("每次操作都询问", "低权限", "逐项勾选要写入的内容，确认后保存。"),
    BATCH_CONFIRM("一般写入批量确认", "中权限", "预览时默认勾选新增的大纲和章节梗概，可一次确认。"),
    AUTO_ALLOW_NORMAL("一般写入自动执行", "高权限", "自动保存本次任务书籍中新增的大纲和章节梗概。")
}

internal fun editAgentPermissions(parent: Component, current: AgentWritePolicy, save: (AgentWritePolicy) -> Unit) {
    val colors = parent.studioColorsResolved()
    var choice = current
    val list = StudioStack(8, Insets(0, 0, 0, 6))
    val buttons = mutableMapOf<AgentWritePolicy, StudioButton>()
    fun update() = buttons.forEach { (policy, button) ->
        button.kind = if (policy == choice) StudioButtonKind.TINT else StudioButtonKind.OUTLINE
        button.iconName = if (policy == choice) "checked" else "shield"
        button.repaint()
    }
    for (policy in AgentWritePolicy.entries) {
        val button = StudioButton("${policy.level}    ${policy.title}", "shield", height = 40,
            alignLeft = true, fontSizePx = 14f) { choice = policy; update() }
        buttons[policy] = button
        list.add(button)
        list.add(StudioTextBlock(policy.explanation, StudioFonts.sans(13f), colors.dim, 21f,
            padding = Insets(0, 10, 6, 10)))
    }
    update()
    list.add(StudioHLine())
    list.add(StudioTextBlock("仅应用于后续自动化任务。生成正文遵循「设置 → AI 工具 → 写入设置」。其他覆盖操作、手动导入、历史提案和未指定目标书籍的任务都需要确认。", StudioFonts.sans(13f), colors.text, 22f))
    showStudioSheet(parent, "权限设置 · 写入权限", 500, "保存", onOk = { save(choice) }) {
        StudioScroll.wrap(list).apply { preferredSize = Dimension(430, 350) }
    }
}

internal fun ReplyRecord.proposalRows() = (calls.flatMap { it.proposals() } + previews).distinct()

// Classify against the local book, never against a risk flag supplied by the model.
internal fun ChatProposal.generalWrite(book: BookDraft): Boolean =
    !previewOnly && (kind == OUTLINES || kind == CHAPTERS) && !matches(book)

internal fun automaticRows(policy: AgentWritePolicy, target: BookDraft, rows: List<ChatProposal>): Set<Int> {
    if (policy != AgentWritePolicy.AUTO_ALLOW_NORMAL) return emptySet()
    // Two proposals may address the same item via aliases or an omitted volume.
    val counts = rows.groupingBy { (it.kind == OUTLINES) to it.title }.eachCount()
    return rows.indices.filterTo(linkedSetOf()) { index ->
        val row = rows[index]
        counts[(row.kind == OUTLINES) to row.title] == 1 && row.generalWrite(target)
    }
}
