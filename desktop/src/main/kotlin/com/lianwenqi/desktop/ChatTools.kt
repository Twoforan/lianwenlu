package com.lianwenqi.desktop

import com.lianwenqi.sync.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

internal const val OUTLINES = "import_outline"
internal const val CHAPTERS = "import_chapters"
internal const val BODY = "draft_chapter"
internal const val WEB = "web_search"
internal const val READ = "read_reference"

@Serializable
internal data class ChatCall(val name: String, val arguments: String)

private val stringType = buildJsonObject { put("type", "string") }
private fun arrayOfRows(row: JsonObject) = buildJsonObject { put("type", "array"); put("items", row) }
private fun fields(vararg keys: Pair<String, JsonObject>) = buildJsonObject {
    put("type", "object")
    put("properties", JsonObject(keys.toMap()))
    put("required", JsonArray(keys.map { JsonPrimitive(it.first) }))
}

internal fun chatTool(api: Api, name: String): JsonObject {
    if (name == WEB) return buildJsonObject {
        if (api == Api.Anthropic) { put("type", "web_search_20250305"); put("name", WEB) }
        else put("type", WEB)
    }
    val (description, params) = when (name) {
        OUTLINES -> "提议导入人设、世界观等大纲。type 为分类，name 为显示名称。仍应自然语言回答。" to
            fields("blocks" to arrayOfRows(fields("type" to stringType, "name" to stringType,
                "fields" to arrayOfRows(fields("key" to stringType, "value" to stringType)))))
        CHAPTERS -> "提议批量导入章节名与梗概，volume 是卷名，order 是卷内序号。" to
            fields("chapters" to arrayOfRows(fields("volume" to stringType, "chapterName" to stringType,
                "summary" to stringType, "order" to buildJsonObject { put("type", "integer") })))
        BODY -> "提交指定卷、章节的正文草稿供作者预览。" to fields("volume" to stringType,
            "chapterName" to stringType, "content" to stringType)
        READ -> "按资料目录编号读取当前书籍的一项资料。" to fields("id" to stringType)
        else -> agentSpecs.getValue(name).let { (it.title + "。" + it.description) to it.schema() }
    }
    if (api == Api.Anthropic) return buildJsonObject {
        put("name", name); put("description", description); put("input_schema", params)
    }
    val function = buildJsonObject { put("name", name); put("description", description); put("parameters", params) }
    return buildJsonObject {
        put("type", "function")
        if (api == Api.Chat) put("function", function) else function.forEach { (k, v) -> put(k, v) }
    }
}

internal fun JsonObject.str(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()

internal class ChatCallParser {
    private val parts = sortedMapOf<Int, ChatCall>()
    private fun add(index: Int, fn: JsonObject, complete: Boolean = false) {
        val old = parts[index] ?: ChatCall("", "")
        val name = fn.str("name")
        val args = fn.str("arguments")
        parts[index] = ChatCall(if (complete) name else old.name + name, if (complete) args else old.arguments + args)
    }
    fun accept(value: JsonObject) {
        val index = value.str("index").toIntOrNull() ?: 0
        val block = value["content_block"] as? JsonObject
        if (block?.str("type") == "tool_use") parts[index] = ChatCall(block.str("name"), "")
        val delta = value["delta"] as? JsonObject
        if (delta?.str("type") == "input_json_delta") add(index, buildJsonObject { put("arguments", delta.str("partial_json")) })
        (value["content"] as? JsonArray)?.filterIsInstance<JsonObject>()?.forEachIndexed { i, row ->
            if (row.str("type") == "tool_use") parts[i] = ChatCall(row.str("name"), row["input"].toString())
        }
        val choice = (value["choices"] as? JsonArray)?.firstOrNull() as? JsonObject
        val message = (choice?.get("delta") ?: choice?.get("message")) as? JsonObject
        (message?.get("tool_calls") as? JsonArray)?.forEachIndexed { i, row ->
            val obj = row.jsonObject
            (obj["function"] as? JsonObject)?.let { add(obj.str("index").toIntOrNull() ?: i, it) }
        }
        val idx = value.str("output_index").toIntOrNull() ?: 0
        val item = value["item"] as? JsonObject
        if (item?.str("type") == "function_call") add(idx, item, true)
        if (value.str("type") == "response.function_call_arguments.delta") {
            add(idx, buildJsonObject { put("arguments", value.str("delta")) })
        }
        val response = value["response"] as? JsonObject ?: value
        (response["output"] as? JsonArray)?.forEachIndexed { i, row ->
            if (row.jsonObject.str("type") == "function_call") add(i, row.jsonObject, true)
        }
    }
    fun calls() = parts.values.filter { it.name.isNotBlank() }
}

internal fun inlineCalls(text: String): List<ChatCall> = buildList {
    for ((name, kind) in listOf(OUTLINES to "OUTLINE", CHAPTERS to "CHAPTER")) {
        for (pattern in listOf("<<<AI_" + kind + "_JSON_V1>>>(.*?)<<<END_AI_" + kind + "_JSON_V1>>>",
            "<function=$name>(.*?)</function>")) {
            Regex(pattern, RegexOption.DOT_MATCHES_ALL).findAll(text).forEach { add(ChatCall(name, it.groupValues[1].trim())) }
        }
    }
    Regex("<function=$BODY>(.*?)</function>", RegexOption.DOT_MATCHES_ALL).findAll(text)
        .forEach { add(ChatCall(BODY, it.groupValues[1].trim())) }
    val raw = runCatching { Json.parseToJsonElement(text.trim().removePrefix("```json").removeSuffix("```").trim()) }.getOrNull()
    for (obj in ((raw as? JsonArray)?.toList() ?: listOfNotNull(raw)).filterIsInstance<JsonObject>()) {
        when {
            "chapters" in obj -> add(ChatCall(CHAPTERS, obj.toString()))
            "blocks" in obj -> add(ChatCall(OUTLINES, obj.toString()))
            "chapterName" in obj && "content" in obj -> add(ChatCall(BODY, obj.toString()))
            obj.str("name") in setOf(CHAPTERS, OUTLINES, BODY) ->
                add(ChatCall(obj.str("name"), obj.str("arguments").ifBlank { obj["arguments"].toString() }))
        }
    }
}

@Serializable
internal data class ChatProposal(val kind: String, val group: String, val title: String, val text: String, val order: Int = 0,
                                 val targetId: String? = null, val previewOnly: Boolean = false) {
    val label get() = when (kind) { OUTLINES -> "大纲"; BODY -> "正文"; else -> "梗概" } +
        " · " + listOf(group, title).filter(String::isNotEmpty).joinToString(" / ")
    fun matches(book: BookDraft) = if (kind == OUTLINES)
        book.outlines.any { it.category == outlineCategoryKey(group) && it.title == title }
    else if (targetId != null) book.chapters.any { it.id == targetId }
    else book.chapters.any { it.title == title && (group.isEmpty() || book.volumes.any { v -> v.id == it.volumeId && v.title == group }) }
}

internal fun ChatCall.proposals(): List<ChatProposal> = runCatching {
    val args = Json.parseToJsonElement(arguments).jsonObject
    when (name) {
        OUTLINES -> args.getValue("blocks").jsonArray.map { row ->
            val obj = row.jsonObject
            val fields = obj.getValue("fields").jsonArray.map {
                it.jsonObject.str("key").trim() to it.jsonObject.str("value")
            }.filter { it.first.isNotBlank() && it.first != "显示标签" }
            val title = obj.str("name").trim()
            val content = EditorOutlineFields(DraftOutline(title = "")).encode(title, fields)
            ChatProposal(name, obj.str("type").trim().ifEmpty { "故事大纲" }, title, content)
        }
        CHAPTERS -> args.getValue("chapters").jsonArray.map {
            val obj = it.jsonObject
            ChatProposal(name, obj.str("volume").trim(), obj.str("chapterName").trim(),
                obj.str("summary"), obj.str("order").toIntOrNull() ?: 0)
        }.sortedBy { it.order }
        BODY -> listOf(ChatProposal(name, args.str("volume").trim(), args.str("chapterName").trim(), args.str("content")))
        else -> emptyList()
    }.filter { it.title.isNotBlank() && it.text.isNotBlank() }
}.getOrDefault(emptyList())

internal fun BookDraft.withProposals(rows: List<ChatProposal>): BookDraft {
    val volumes = volumes.toMutableList()
    val chapters = chapters.toMutableList()
    val outlines = outlines.toMutableList()
    for (row in rows) {
        require(row.title.isNotBlank() && row.text.isNotBlank())
        if (row.targetId != null) {
            val index = chapters.indexOfFirst { it.id == row.targetId }
            require(index >= 0 && chapters[index].title == row.title) { "目标章节已删除或改名，请重新生成。" }
            val chapter = chapters[index]
            chapters[index] = when (row.kind) {
                BODY -> chapter.copy(content = row.text)
                CHAPTERS -> chapter.copy(summary = row.text)
                else -> error("无效章节写入类型")
            }
        } else if (row.kind == OUTLINES) {
            val category = outlineCategoryKey(row.group)
            val old = outlines.filter { it.category == category && it.title == row.title }
            require(old.size <= 1) { "存在多个同名条目，请先区分名称。" }
            if (old.isEmpty()) outlines += DraftOutline(category = category, title = row.title, content = row.text,
                order = (outlines.maxOfOrNull { it.order } ?: -1) + 1)
            else outlines[outlines.indexOf(old.single())] = old.single().copy(content = row.text)
        } else {
            require(row.kind == CHAPTERS || row.kind == BODY)
            val volume = if (row.group.isEmpty()) null else {
                val matches = volumes.filter { it.title == row.group }
                require(matches.size <= 1) { "存在多个同名卷，请先区分名称。" }
                matches.singleOrNull() ?: DraftVolume(title = row.group, order = (volumes.maxOfOrNull { it.order } ?: -1) + 1)
                    .also { volumes.add(it) }
            }
            val matches = chapters.filter { it.title == row.title && (volume == null || it.volumeId == volume.id) }
            require(matches.size <= 1) { "存在多个同名章节，请指定分卷。" }
            val old = matches.singleOrNull() ?: DraftChapter(title = row.title, volumeId = (volume ?: volumes.lastOrNull())?.id,
                order = (chapters.maxOfOrNull { it.order } ?: -1) + 1).also { chapters.add(it) }
            chapters[chapters.indexOf(old)] = if (row.kind == BODY) old.copy(content = row.text) else old.copy(summary = row.text)
        }
    }
    return copy(volumes = volumes, chapters = chapters, outlines = outlines).validated().canonical()
}
