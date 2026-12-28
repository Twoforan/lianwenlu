package com.lianwenqi.desktop

import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftChapter
import kotlinx.serialization.json.JsonObject

/** One request owns one snapshot. Only confirmed changes can advance it. */
internal class AgentExecution(
    private var book: BookDraft?, private var meta: ShelfMeta, private var settings: AssistantBookData,
    private val memory: (BookDraft, String, Int) -> String,
    private val generate: (Boolean, DraftChapter, JsonObject) -> String,
    private val commit: (BookDraft, ShelfMeta, AgentSpec, AgentChange) -> ShelfMeta?,
    private val changeRule: (AgentSpec, JsonObject, AssistantBookData) -> Boolean
) {
    val previews = mutableListOf<ChatProposal>()
    val actions = mutableListOf<String>()
    private val attempted = mutableSetOf<Pair<String, JsonObject>>()
    // Local evidence of a successful generation, never inferred from a model-supplied proposal or history.
    private val generatedBodies = mutableSetOf<ChatProposal>()

    fun generatedBodyRows(target: BookDraft, rows: List<ChatProposal>): Map<Int, DraftChapter> {
        if (book?.id != target.id || generatedBodies.isEmpty()) return emptyMap()
        val chapters = target.chapters.associateBy { it.id }
        return buildMap {
            for ((index, row) in rows.withIndex()) {
                // 超长稿只保留预览，避免自动写入后编辑器无法加载整章。
                if (row.text.length > EDITOR_LIMIT || row !in generatedBodies) continue
                // Only immutable IDs bind a generation. Text, summary and title can change during the request.
                val chapter = chapters[row.targetId ?: continue] ?: continue
                put(index, chapter)
            }
        }
    }

    fun execute(call: ChatCall): String {
        val spec = agentSpecs.getValue(call.name)
        val args = call.agentArgs()
        if (spec.kind != AgentKind.READ_ONLY && !attempted.add(spec.id to args)) return "已处理相同提案，未重复执行。"
        fun target() = book ?: error("请先选择任务书籍")
        fun preview(generated: String? = null): String {
            val rows = agentPreviews(spec.id, args, book, generated)
            if (spec.id == "generate_chapter_content" && generated != null) generatedBodies.addAll(rows)
            previews.addAll(rows)
            return "已生成可编辑预览，未写入。请勿重复提交。\n" + rows.joinToString("\n") { it.label + "\n" + it.text.take(2000) }
        }
        return when (spec.kind) {
            AgentKind.READ_ONLY -> when (spec.id) {
                "list_preference_rules" -> settings.agentRules(args)
                "retrieve_memory" -> memory(target(), args.str("query"), args.number("topK", 5).coerceIn(1, 10))
                else -> target().readForAgent(spec.id, args, meta)
            }
            AgentKind.PREVIEW -> preview()
            AgentKind.GENERATE -> {
                val chapter = target().agentChapter(args.str("chapterId"))
                preview(generate(spec.id == "generate_chapter_content", chapter, args))
            }
            AgentKind.RULE -> run {
                val next = settings.changeAgentRule(spec.id, args)
                if (changeRule(spec, args, next)) {
                    settings = next
                    "已保存 · ${spec.title}"
                } else "已取消 · ${spec.title}"
            }.also(actions::add)
            AgentKind.BOOK -> run {
                if (spec.id == "update_chapter_content" || spec.id == "update_chapter_synopsis") return preview()
                val original = target()
                val change = original.agentChange(spec.id, args, meta)
                val saved = commit(original, meta, spec, change)
                if (saved == null) "已取消 · ${spec.title}" else {
                    book = change.book
                    meta = saved
                    "已保存 · ${change.result}"
                }
            }.also(actions::add)
        }
    }
}
