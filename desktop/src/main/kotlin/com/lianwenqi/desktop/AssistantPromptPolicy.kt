package com.lianwenqi.desktop

import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftChapter
import com.lianwenqi.sync.DraftOutline
import java.awt.Dimension
import java.awt.GridLayout
import javax.swing.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

@Serializable
internal data class AssistantPromptPolicy(
    val custom: String = "", val context: Boolean = true, val outlines: Boolean = true,
    val adaptive: Boolean = false, val historySummaries: Boolean = false, val historyContents: Boolean = false,
    val turns: Boolean = false, val replies: Boolean = false, val questions: Boolean = false,
    val analyzeTags: Boolean = false
)

@Serializable
internal data class AssistantPrefix(
    val custom: String? = null, val style: String? = null, val materials: Map<String, String> = emptyMap(),
    val selected: Set<String> = emptySet()
)

internal data class PromptPlan(val prefix: AssistantPrefix, val text: String, val history: List<Pair<String, String>>)

private fun DraftOutline.matchesSummary(summary: String): Boolean {
    if (pinned || summary.isBlank()) return false
    val fields = runCatching { Json.parseToJsonElement(content) as? JsonArray }.getOrNull()
    val value = if (fields == null) title else fields.filterIsInstance<JsonObject>()
        .firstOrNull { (it["n"] as? JsonPrimitive)?.content == "显示标签" }?.get("v")?.let { (it as? JsonPrimitive)?.content }.orEmpty()
    return value.trim().isNotEmpty() && summary.contains(value.trim())
}

/** Explicit selections persist for a conversation. Automatic current-chapter attachments always use the latest buffer. */
internal fun AssistantPromptPolicy.plan(
    session: AssistantSession, book: BookDraft, meta: ShelfMeta, chapter: DraftChapter?, selection: AssistantContext,
    attachSummary: Boolean, attachBody: Boolean, styleText: String?, regenerateId: String? = null
): PromptPlan {
    val before = session.prefix
    val frozen = before.materials.toMutableMap()
    val selected = mutableSetOf<String>()
    val dynamic = linkedMapOf<String, String>()
    fun material(key: String, text: String, enabled: Boolean, refresh: Boolean = false) {
        if (enabled) {
            selected += key
            if (key !in frozen || refresh && key !in before.selected) frozen[key] = text
        } else dynamic[key] = text
    }
    for (volume in book.volumes) if (volume.id in selection.volumeSummaries) {
        meta.volumeSummaries[volume.id]?.let { material("v/${volume.id}", "卷梗概 ${volume.title}\n$it", context, true) }
    }
    val past = session.turns.takeWhile { it.id != regenerateId }
    val previousIds = past.mapNotNull { it.chapterId }.toSet() - chapter?.id
    for (item in book.chapters) {
        val summaryKey = "s/${item.id}"
        val bodyKey = "c/${item.id}"
        val summary = "章节梗概 ${item.title}\n${item.summary}"
        val body = "章节正文 ${item.title}\n${item.content}"
        if (item.id in selection.summaries) material(summaryKey, summary, context)
        if (item.id in selection.contents) material(bodyKey, body, context)
        if ((item.id in previousIds && historySummaries) || (item.id == chapter?.id && attachSummary)) dynamic[summaryKey] = summary
        if ((item.id in previousIds && historyContents) || (item.id == chapter?.id && attachBody)) dynamic[bodyKey] = body
    }
    for (outline in book.outlines) {
        val key = "o/${outline.id}"
        val value = "大纲 ${outlineCategory(outline.category)} / ${outline.title}\n${outline.content}"
        if (outline.id in selection.outlines) material(key, value, outlines, true)
        if (adaptive && outline.matchesSummary(chapter?.summary.orEmpty())) frozen.putIfAbsent(key, value)
    }
    val prefix = AssistantPrefix(before.custom ?: custom, before.style ?: styleText?.takeIf(String::isNotBlank), frozen, selected)
    val text = buildList {
        prefix.custom?.takeIf(String::isNotBlank)?.let { add(it) }
        if (styleText != null) prefix.style?.let { add("文风要求\n$it") }
        add("书名\n${book.title}")
        if (book.intro.isNotBlank()) add("简介\n${book.intro}")
        addAll((frozen + dynamic).values)
    }.joinToString("\n\n")
    val history = past.flatMap { turn -> buildList {
        if (turns && questions && turn.prompt.isNotBlank()) add("user" to turn.prompt)
        if (turns && replies && turn.reply.isNotBlank()) add("assistant" to turn.reply)
    } }
    return PromptPlan(prefix, text, history)
}

internal fun editPromptPolicy(parent: JComponent, policy: AssistantPromptPolicy, defaults: AssistantPromptPolicy? = null, save: (AssistantPromptPolicy) -> Unit) {
    val custom = EditorUi.area("自定义前缀", 3).apply { text = policy.custom }
    val context = JCheckBox("上下文前缀化", policy.context)
    val outlines = JCheckBox("大纲前缀化", policy.outlines)
    val adaptive = JCheckBox("适配性筛选", policy.adaptive)
    val tags = JCheckBox("调用模型分析文风标签", policy.analyzeTags)
    val summaries = JCheckBox("历史梗概", policy.historySummaries)
    val contents = JCheckBox("历史正文", policy.historyContents)
    val turns = JCheckBox("每轮消息", policy.turns)
    val replies = JCheckBox("AI 回复", policy.replies)
    val questions = JCheckBox("用户回复", policy.questions)
    fun enableRoles() { replies.isEnabled = turns.isSelected; questions.isEnabled = turns.isSelected }
    turns.addActionListener { enableRoles() }; enableRoles()
    val form = JPanel().apply {
        layout = BoxLayout(this, BoxLayout.Y_AXIS)
        add(EditorUi.label("自定义前缀在新对话首轮生效。").apply { alignmentX = 0.5f })
        add(EditorUi.scroll(custom).apply { preferredSize = Dimension(440, 75); border = BorderFactory.createLineBorder(palette.line) })
        add(JPanel(GridLayout(0, 2, 10, 4)).apply {
            for (option in listOf(context, outlines, adaptive, tags, summaries, contents, turns, JLabel(), replies, questions)) add(option)
        })
        add(EditorUi.label("已固定的资料会随本次对话保留。新开对话可清除这些资料。", 12).apply { alignmentX = 0.5f })
        add(EditorUi.label("适配性筛选会加入与梗概匹配的大纲。标签分析会额外请求模型。", 12).apply { alignmentX = 0.5f })
    }
    val reset = defaults?.let { base ->
        shelfButton("使用通用设置") {
            custom.text = base.custom
            context.isSelected = base.context
            outlines.isSelected = base.outlines
            adaptive.isSelected = base.adaptive
            tags.isSelected = base.analyzeTags
            summaries.isSelected = base.historySummaries
            contents.isSelected = base.historyContents
            turns.isSelected = base.turns
            replies.isSelected = base.replies
            questions.isSelected = base.questions
            enableRoles()
        }
    }
    shelfDialog(parent, if (defaults == null) "前缀词管理" else "前缀与历史设置", form, "保存", extra = reset) {
        save(AssistantPromptPolicy(custom.text.trim(), context.isSelected, outlines.isSelected, adaptive.isSelected,
            summaries.isSelected, contents.isSelected, turns.isSelected, replies.isSelected, questions.isSelected, tags.isSelected))
    }
}

internal fun parseAssistantTags(chapter: DraftChapter, candidates: List<String>, reply: String): List<SummaryTagEntry> {
    val parts = summaryTagSegments(chapter.summary)
    val hash = summaryTagHash(chapter.summary)
    val parsed = runCatching { Json.parseToJsonElement(reply.substringAfter('[').substringBeforeLast(']').let { "[$it]" }) as JsonArray }
        .getOrElse { throw IllegalArgumentException("文风标签格式无效，请重新生成或关闭自动分析。") }
    return parsed.filterIsInstance<JsonObject>().mapNotNull { row ->
        val part = parts.getOrNull(((row["段"] as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null) - 1) ?: return@mapNotNull null
        val tags = (row["标签"] as? JsonArray).orEmpty().filterIsInstance<JsonPrimitive>()
            .map { it.content }.filter { it in candidates }.distinct()
        if (tags.isEmpty()) null else SummaryTagEntry(chapter.id, hash, part.index, part.start, part.end, part.text, tags)
    }.distinctBy { it.segmentIndex }
}
