package com.lianwenqi.desktop

import com.lianwenqi.sync.*
import kotlinx.serialization.json.*

internal data class AgentChange(val book: BookDraft, val meta: ShelfMeta, val detail: String, val result: String,
                               val allowAutomatic: Boolean = false)

private fun JsonObject.outlineContent(old: DraftOutline?, title: String): String {
    val editor = EditorOutlineFields(old ?: DraftOutline(title = title))
    val fields = when {
        str("fields").isNotBlank() -> str("fields").lines().filter(String::isNotBlank).map {
            val parts = it.split('：', ':', limit = 2)
            require(parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) { "大纲字段应使用“字段名：内容”" }
            parts[0].trim() to parts[1].trim()
        }.filter { it.first != "显示标签" }
        str("content").isNotBlank() -> listOf("内容" to str("content"))
        old != null -> editor.fields
        else -> error("请提供大纲内容")
    }
    require(fields.isNotEmpty())
    return editor.encode(title, fields)
}

internal fun BookDraft.agentChange(name: String, args: JsonObject, meta: ShelfMeta): AgentChange {
    val title = args.str("title").trim()
    val category = outlineCategoryKey(args.str("category").trim())
    fun change(next: BookDraft, detail: String, id: String, auto: Boolean = false, local: ShelfMeta = meta) =
        AgentChange(next.validated().canonical(), local, "《${this.title}》\n$detail", "${agentSpecs.getValue(name).title} · $id", auto)
    fun outline() = outlines.singleOrNull { it.id == args.str("outlineId") } ?: error("在当前书籍中找不到大纲条目")
    return when (name) {
        "create_volume" -> {
            require(volumes.none { it.title == title }) { "已存在同名分卷" }
            val item = DraftVolume(title = title, order = (volumes.maxOfOrNull { it.order } ?: -1) + 1)
            change(copy(volumes = volumes + item), title, item.id)
        }
        "delete_volume" -> {
            val item = agentVolume(args.str("volumeId"))
            val chapters = chapters.filter { it.volumeId == item.id }
            change(removeVolume(item.id), "删除《${item.title}》及卷内全部 ${chapters.size} 章和卷梗概\n" +
                chapters.joinToString("\n") { it.title }, item.id)
        }
        "create_chapter" -> {
            val volume = args.str("volumeId").takeIf(String::isNotBlank)?.let(::agentVolume) ?: volumes.lastOrNull()
            require(chapters.none { it.title == title && it.volumeId == volume?.id }) { "已有同名章节，请使用更新工具" }
            val item = DraftChapter(volumeId = volume?.id, title = title, summary = args.str("synopsis"),
                order = (chapters.maxOfOrNull { it.order } ?: -1) + 1)
            change(copy(chapters = chapters + item), "${volume?.title.orEmpty()} / $title\n${item.summary}", item.id, true)
        }
        "delete_chapter" -> {
            val item = agentChapter(args.str("chapterId"))
            change(copy(chapters = chapters - item), "删除章节《${item.title}》及其梗概、正文\n${item.summary}\n${item.content}", item.id)
        }
        "create_outline_category", "delete_outline_category" -> {
            val create = name == "create_outline_category"
            require(category.length in 1..50)
            if (create) require(category !in categories(meta)) { "分类已存在" }
            else require(category in meta.outlineTemplates && category !in outlineCategories(emptyList()) &&
                outlines.none { it.category == category }) { "只能删除空的自定义分类" }
            val templates = if (create) meta.outlineTemplates + (category to OutlineTemplate()) else meta.outlineTemplates - category
            val order = if (create) categories(meta) + category else meta.outlineCategoryOrder - category
            change(this, category, category, local = meta.copy(outlineTemplates = templates,
                outlineCategoryOrder = if (create && meta.outlineCategoryOrder.isNotEmpty()) meta.outlineCategoryOrder + category else order))
        }
        "delete_outline_node" -> {
            val item = outline()
            change(copy(outlines = outlines - item), "删除 ${outlineCategory(item.category)} / ${item.title}\n${item.content}", item.id)
        }
        "create_outline_node", "update_outline_node", "move_outline_node" -> {
            val old = if (name == "create_outline_node") null else outline()
            val base = old ?: DraftOutline(title = title, order = (outlines.maxOfOrNull { it.order } ?: -1) + 1)
            val nextTitle = title.ifBlank { base.title }
            val nextCategory = category.ifBlank { base.category }
            if (name == "move_outline_node") require(nextCategory in categories(meta)) { "目标分类不存在" }
            require(outlines.none { it.id != base.id && it.category == nextCategory && it.title == nextTitle }) { "已有同名大纲" }
            val item = if (name == "move_outline_node") base.copy(category = nextCategory)
                else base.copy(title = nextTitle, category = nextCategory, content = args.outlineContent(old, nextTitle),
                    tag = if ("tag" in args) args.str("tag") else base.tag)
            fun describe(o: DraftOutline) = "${outlineCategory(o.category)} / ${o.title}  ${o.tag}\n${o.content}"
            val detail = old?.let { "原条目\n${describe(it)}\n\n修改后\n" }.orEmpty() + describe(item)
            change(copy(outlines = outlines.filterNot { it.id == item.id } + item), detail, item.id, old == null)
        }
        else -> error("未知书稿操作")
    }
}

internal fun agentPreviews(name: String, args: JsonObject, book: BookDraft?, generated: String? = null): List<ChatProposal> {
    if (name == "preview_outline") {
        val items = Json.parseToJsonElement(args.str("itemsJson")).jsonArray
        require(items.isNotEmpty()) { "大纲预览为空" }
        return items.map {
            val row = it.jsonObject
            val title = row.str("title").trim()
            require(title.isNotBlank())
            ChatProposal(OUTLINES, row.str("category").ifBlank { "故事大纲" }, title, row.outlineContent(null, title), previewOnly = true)
        }
    }
    val chapter = args.str("chapterId").takeIf(String::isNotBlank)?.let { requireNotNull(book).agentChapter(it) }
    val volume = chapter?.volumeId?.let { requireNotNull(book).agentVolume(it).title }.orEmpty()
    val text = generated ?: args.str("text").ifBlank { args.str("synopsis").ifBlank { args.str("content") } }
    val title = chapter?.title ?: args.str("title").trim()
    require(text.isNotBlank() && title.isNotBlank()) { "草稿标题或内容为空" }
    return listOf(ChatProposal(if (name.endsWith("synopsis")) CHAPTERS else BODY, volume, title, text,
        targetId = chapter?.id, previewOnly = true))
}
