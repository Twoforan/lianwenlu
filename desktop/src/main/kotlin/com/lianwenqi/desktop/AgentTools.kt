package com.lianwenqi.desktop

import com.lianwenqi.sync.*
import kotlinx.serialization.json.*

internal enum class AgentKind(val label: String) {
    READ_ONLY("只读"), GENERATE("生成"), PREVIEW("预览"), BOOK("书稿"), RULE("规则")
}

internal data class AgentSpec(val id: String, val title: String, val kind: AgentKind,
                              val description: String, val required: List<String>, val optional: List<String>) {
    fun schema() = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            (required + optional).forEach { key ->
                putJsonObject(key) {
                    put("type", when (key) {
                        "chapterIds" -> "array"
                        "offset", "maxChars", "limit", "topK" -> "integer"
                        "enabled" -> "boolean"
                        else -> "string"
                    })
                    if (key == "chapterIds") putJsonObject("items") { put("type", "string") }
                }
            }
        }
        put("required", JsonArray(required.map(::JsonPrimitive)))
    }
}

internal val agentSpecs = buildList {
    fun tool(kind: AgentKind, id: String, title: String, description: String, required: String = "", optional: String = "") {
        fun keys(value: String) = value.split(' ').filter(String::isNotEmpty)
        add(AgentSpec(id, title, kind, description, keys(required), keys(optional)))
    }
    val read = AgentKind.READ_ONLY
    tool(read, "get_book_info", "读取书籍信息", "查看书名、简介、分卷和大纲分类")
    tool(read, "list_chapters", "列出章节", "查看章节编号、标题、分卷和字数", optional = "volumeId")
    tool(read, "get_chapter_synopsis", "读取章节梗概", "一次读取最多 20 章", "chapterIds")
    tool(read, "get_chapter_content", "读取章节正文", "从 offset 起读取最多 8000 字", "chapterId", "offset maxChars")
    tool(read, "get_volume_synopsis", "读取卷梗概", "查看指定分卷或全书卷梗概", optional = "volumeId")
    tool(read, "get_outline", "读取大纲", "按分类查看设定及条目编号", optional = "category")
    tool(read, "search_chapters", "搜索章节", "搜索标题、梗概与正文，最多返回 10 个片段", "keyword")
    tool(read, "retrieve_memory", "检索长期记忆", "在已建立的向量记忆中检索相关片段", "query", "topK")
    tool(read, "list_preference_rules", "读取规则偏好", "查看全局规则编号、内容与启用状态，每页最多 5 条", optional = "offset limit")
    tool(AgentKind.GENERATE, "generate_chapter_synopsis", "生成章节梗概", "由任务模型生成指定章节的可编辑梗概草稿", "chapterId", "instruction")
    tool(AgentKind.GENERATE, "generate_chapter_content", "生成章节正文", "由正文模型按指定章节和梗概生成正文草稿，无需再提交预览", "chapterId", "summary instruction")
    tool(AgentKind.PREVIEW, "preview_synopsis", "预览梗概", "提交完整梗概草稿供编辑", "title text", "chapterId")
    tool(AgentKind.PREVIEW, "preview_chapter_content", "预览正文", "提交已有的完整正文草稿供编辑", "title text", "chapterId")
    tool(AgentKind.PREVIEW, "preview_outline", "预览大纲", "itemsJson 为含 category、title、content 的 JSON 数组字符串", "itemsJson", "title")
    val book = AgentKind.BOOK
    tool(book, "create_volume", "新建分卷", "在书末添加分卷", "title", "reason")
    tool(book, "delete_volume", "删除分卷", "删除分卷及卷内全部章节", "volumeId", "reason")
    tool(book, "create_chapter", "新建章节", "添加章节，可同时填写梗概", "title", "volumeId synopsis reason")
    tool(book, "delete_chapter", "删除章节", "删除指定章节及正文", "chapterId", "reason")
    tool(book, "update_chapter_synopsis", "更新章节梗概", "替换指定章节的梗概", "chapterId synopsis", "reason")
    tool(book, "update_chapter_content", "更新章节正文", "替换已有章节的完整正文，创作新正文请用生成工具", "chapterId content", "reason")
    tool(book, "create_outline_category", "新建大纲分类", "添加一个自定义分类", "category", "reason")
    tool(book, "delete_outline_category", "删除大纲分类", "仅删除空的自定义分类", "category", "reason")
    tool(book, "create_outline_node", "新建大纲条目", "提供 content 或每行一个“字段：值”的 fields", "category title", "content fields tag reason")
    tool(book, "update_outline_node", "更新大纲条目", "更新标题、分类、标签或完整内容，fields 每行一个“字段：值”", "outlineId", "category title content fields tag reason")
    tool(book, "move_outline_node", "移动大纲条目", "将条目移至指定分类", "outlineId category", "reason")
    tool(book, "delete_outline_node", "删除大纲条目", "删除指定大纲条目", "outlineId", "reason")
    val rule = AgentKind.RULE
    tool(rule, "create_preference_rule", "新建规则偏好", "新增全局规则，默认关闭", "content", "name")
    tool(rule, "update_preference_rule", "更新规则偏好", "修改规则内容并保留启用状态", "ruleId content", "name")
    tool(rule, "set_preference_rule_enabled", "启用或停用规则", "切换全局规则开关", "ruleId enabled")
    tool(rule, "delete_preference_rule", "删除规则偏好", "删除指定全局规则", "ruleId")
}.associateBy { it.id }

internal fun agentToolOptions(hasBook: Boolean, policy: AgentWritePolicy) = agentSpecs.values.map { spec ->
    val note = when {
        spec.kind == AgentKind.RULE -> "逐项确认"
        spec.id == "list_preference_rules" -> ""
        !hasBook && spec.kind != AgentKind.PREVIEW -> "需选择任务书籍"
        spec.id == "generate_chapter_content" -> "按 AI 工具中的写入设置处理"
        spec.kind == AgentKind.PREVIEW || spec.kind == AgentKind.GENERATE -> "仅预览"
        spec.kind == AgentKind.READ_ONLY -> ""
        spec.id in setOf("create_chapter", "create_outline_node") && policy == AgentWritePolicy.AUTO_ALLOW_NORMAL -> "新增自动保存"
        else -> "需确认"
    }
    ChatToolOption(spec.id, spec.title, listOf(spec.kind.label, spec.description, note).filter(String::isNotEmpty).joinToString(" · "))
}

internal fun ChatCall.agentArgs(): JsonObject {
    val args = Json.parseToJsonElement(arguments.ifBlank { "{}" }).jsonObject
    val spec = agentSpecs.getValue(name)
    require(args.keys.all { it in spec.required || it in spec.optional }) { "工具参数不匹配" }
    spec.required.forEach { key ->
        require(if (key == "chapterIds") args[key] is JsonArray else args.str(key).isNotBlank()) { "缺少参数 $key" }
    }
    return args
}

internal fun BookDraft.agentChapter(id: String) = chapters.singleOrNull { it.id == id } ?: error("在当前书籍中找不到指定章节")
internal fun BookDraft.agentVolume(id: String) = volumes.singleOrNull { it.id == id } ?: error("在当前书籍中找不到指定分卷")
internal fun BookDraft.categories(meta: ShelfMeta) = outlineCategories(meta.outlineTemplates.keys + outlines.map { it.category })
internal fun JsonObject.number(key: String, default: Int) = str(key).toIntOrNull() ?: default

internal fun BookDraft.readForAgent(name: String, args: JsonObject, meta: ShelfMeta): String {
    val volume = args.str("volumeId").takeIf(String::isNotBlank)?.let(::agentVolume)
    return when (name) {
        "get_book_info" -> "$title\n$intro\n${chapters.size} 章\n分类 ${categories(meta)}\n" +
            volumes.joinToString("\n") { "volumeId=${it.id} ${it.title}" }
        "list_chapters" -> chapters.filter { volume == null || it.volumeId == volume.id }.joinToString("\n") {
            "chapterId=${it.id} ${it.title} volumeId=${it.volumeId} ${editorWordCount(it.content)} 字"
        }
        "get_volume_synopsis" -> volumes.filter { volume == null || it == volume }.joinToString("\n") {
            "${it.id} ${it.title}\n${meta.volumeSummaries[it.id].orEmpty()}"
        }
        "get_chapter_synopsis" -> args.getValue("chapterIds").jsonArray.also { require(it.size in 1..20) }
            .joinToString("\n") { agentChapter(it.jsonPrimitive.content).run { "$id $title\n$summary" } }
        "get_chapter_content" -> agentChapter(args.str("chapterId")).run {
            val start = args.number("offset", 0).coerceIn(0, content.length)
            val end = minOf(start + args.number("maxChars", 4000).coerceIn(1, 8000), content.length)
            "$title nextOffset=${if (end < content.length) end else -1}\n${content.substring(start, end)}"
        }
        "get_outline" -> outlines.filter { args.str("category").isBlank() || it.category == outlineCategoryKey(args.str("category")) }
            .joinToString("\n") { "outlineId=${it.id} ${it.category} ${it.title} ${it.tag}\n${it.content}" }
        "search_chapters" -> {
            val keyword = args.str("keyword")
            chapters.asSequence().mapNotNull {
                val text = "${it.title}\n${it.summary}\n${it.content}"
                val index = text.indexOf(keyword, ignoreCase = true)
                if (index < 0) null else "${it.id} ${it.title}\n" + text.drop((index - 75).coerceAtLeast(0)).take(240)
            }.take(10).joinToString("\n")
        }
        else -> error("无法读取此资料")
    }.ifBlank { "没有匹配的资料" }
}

internal fun AssistantBookData.agentRules(args: JsonObject): String {
    val offset = args.number("offset", 0).coerceAtLeast(0)
    return "共 ${rules.size} 条\n" + rules.entries.drop(offset).take(args.number("limit", 5).coerceIn(1, 5))
        .joinToString("\n") { (id, text) -> "ruleId=$id ${ruleNames[id].orEmpty()} enabled=${id !in disabledRules}\n$text" }
}

internal fun AssistantBookData.changeAgentRule(name: String, args: JsonObject): AssistantBookData {
    val create = name == "create_preference_rule"
    val id = if (create) newId() else args.str("ruleId").also { require(it in rules) { "规则不存在" } }
    val text = args.str("content").trim()
    val title = args.str("name").trim()
    require(title.length <= 60 && text.length <= 4000) { "名称限 60 字，内容限 4000 字" }
    return when (name) {
        "delete_preference_rule" -> copy(rules = rules - id, ruleNames = ruleNames - id, disabledRules = disabledRules - id)
        "set_preference_rule_enabled" -> copy(disabledRules = if (args.str("enabled").toBooleanStrict()) disabledRules - id else disabledRules + id)
        "create_preference_rule", "update_preference_rule" -> {
            require(text.isNotBlank() && (!create || rules.size < 100)) { "内容为空或已达 100 条上限" }
            copy(rules = rules + (id to text), ruleNames = if ("name" in args) ruleNames + (id to title) else ruleNames,
                disabledRules = if (create) disabledRules + id else disabledRules)
        }
        else -> error("未知规则操作")
    }
}
