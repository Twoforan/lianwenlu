package com.lianwenqi.app.agent.revision

import com.lianwenqi.app.data.OUTLINE_HEAD_LABEL
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.app.data.decodeOutlineFields
import com.lianwenqi.app.data.encodeOutlineFields
import com.lianwenqi.app.data.isStructuredOutlineContent
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

@Serializable
internal data class RevisionScope(
    val bookId: Long,
    val chapters: Set<Long> = emptySet(),
    val summaries: Set<Long> = emptySet(),
    val volumes: Set<Long> = emptySet(),
    val readIds: Set<Long>? = null,
    val writeCategories: Set<String>? = null,
    val addCategories: Set<String>? = null,
    val lightningOnly: Boolean = false,
    val readOnly: Set<Long> = emptySet()
)

@Serializable
internal data class RevisionInput(
    val scope: RevisionScope, val goal: String, val rules: List<String>, val items: List<OutlineItem>,
    val categories: List<String>, val templates: Map<String, List<String>>, val pinned: Set<String>,
    val sources: List<SourceStamp>, val modelId: Long, val modelName: String, val route: String,
    val window: Int, val output: Int, val policy: String, val bookTitle: String, val version: Int = 1
) {
    fun editable(item: OutlineItem) = item.id !in scope.readOnly && (!scope.lightningOnly || item.updatable) &&
        (scope.writeCategories == null || item.category in scope.writeCategories)
    val destinations get() = categories.filter { scope.writeCategories == null || it in scope.writeCategories }
    val additions get() = categories.filter { scope.addCategories == null || it in scope.addCategories }
}

@Serializable internal data class SourceStamp(val key: String, val label: String, val chars: Int, val digest: String)
internal data class RevisionSource(val stamp: SourceStamp, val text: String)
@Serializable internal data class Field(val name: String, val value: String)
@Serializable internal data class Patch(val fieldId: String, val value: String)
@Serializable internal data class Change(
    val op: String, val targetId: Long? = null, val sourceIds: List<Long> = emptyList(),
    val category: String? = null, val title: String? = null, val fields: List<Field> = emptyList(),
    val set: List<Patch> = emptyList(), val addFields: List<Field> = emptyList(), val removeFieldIds: List<String> = emptyList(),
    val aliases: List<String> = emptyList(), val toCategory: String? = null, val afterId: Long? = null,
    val reason: String = "", val evidence: List<String>
)
@Serializable internal data class Dispute(val candidateIds: List<Long>, val reason: String, val evidence: List<String>)
@Serializable internal data class RevisionResponse(val version: Int, val changes: List<Change>, val conflicts: List<Dispute>)
@Serializable internal data class Fact(val entity: String, val text: String, val evidence: List<String>, val aliases: List<String> = emptyList())
@Serializable internal data class Facts(val version: Int, val facts: List<Fact>)

internal fun OutlineItem.revisionFields(): List<Pair<String, String>> {
    if (!isStructuredOutlineContent(content)) return listOf(OUTLINE_HEAD_LABEL to title) +
        if (content.isEmpty()) emptyList() else listOf("内容" to content)
    val fields = decodeOutlineFields(content)
    // Never normalize malformed legacy JSON or drop unknown attributes in a partial patch.
    require(fields.all { it.first.isNotBlank() } && fields.drop(1).none { it.first == OUTLINE_HEAD_LABEL } && runCatching {
        Json.parseToJsonElement(encodeOutlineFields(fields)) == Json.parseToJsonElement(content)
    }.getOrDefault(false)) { "条目 #$id 不是无损字段格式，请先人工整理" }
    return fields
}

internal fun normalized(name: String) = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFKC)
    .lowercase().filterNot { it.isWhitespace() || it in "·•-—_《》「」“”" }

/** Kotlinx normally accepts duplicate keys (last wins). Reject before decoding any proposed write. */
internal object RevisionProtocol {
    private val tokens = Regex(""""(?:[^"\\]++|\\.)*+"|[{}\[\]]""")
    private fun strict(text: String): JsonObject {
        require(text.length in 2..8_000_000)
        val stack = ArrayDeque<MutableSet<String>>()
        for (m in tokens.findAll(text)) {
            when (m.value.first()) {
                '{', '[' -> { require(stack.size < 32); stack.addLast(mutableSetOf()) }
                '}', ']' -> stack.removeLast()
                else -> {
                    var i = m.range.last + 1
                    while (i < text.length && text[i].isWhitespace()) i++
                    if (text.getOrNull(i) == ':') require(stack.last().add(Json.decodeFromString<String>(m.value)))
                }
            }
        }
        require(stack.isEmpty())
        val root = Json.parseToJsonElement(text).jsonObject
        fun types(value: JsonElement, key: String) {
            when (value) {
                is JsonObject -> value.forEach { (k, v) -> types(v, k) }
                is JsonArray -> value.forEach { types(it, key) }
                is JsonPrimitive -> if (key in listOf("version", "targetId", "afterId", "sourceIds", "candidateIds")) {
                    require(!value.isString && value.longOrNull != null)
                } else require(value.isString)
            }
        }
        types(root, "")
        return root
    }

    fun facts(text: String, evidence: Set<String>): List<Fact> {
        val response = Json.decodeFromJsonElement<Facts>(strict(text))
        require(response.version == 1 && response.facts.size <= 5000)
        return response.facts.onEach { fact ->
            require(fact.entity.isNotBlank() && fact.entity.length <= 200 && fact.text.isNotBlank() && fact.text.length <= 8000)
            require(fact.evidence.isNotEmpty() && fact.evidence.all { it in evidence })
            require(fact.aliases.all { it.isNotBlank() && it.length <= 200 })
        }
    }

    fun changes(text: String, input: RevisionInput, ids: Set<Long>, evidence: Set<String>): RevisionResponse {
        val obj = strict(text)
        val result = Json.decodeFromJsonElement<RevisionResponse>(obj)
        require(result.version == 1 && result.changes.size + result.conflicts.size <= 5000)
        val rows = input.items.associateBy { it.id }
        fun writable(id: Long) = requireNotNull(rows[id]).also { require(id in ids && input.editable(it)) }
        result.conflicts.forEach {
            require(it.candidateIds.all(ids::contains) && it.evidence.isNotEmpty() && it.evidence.all(evidence::contains))
            require(it.reason.isNotBlank() && it.reason.length <= 4000)
        }
        result.changes.forEachIndexed { index, c ->
            val patchKeys = setOf("set", "addFields", "removeFieldIds", "aliases")
            val allowed = when (c.op) {
                "ADD" -> setOf("category", "title", "fields")
                "UPDATE" -> patchKeys
                "RENAME" -> setOf("title", "aliases")
                "MOVE", "REORDER" -> setOf("toCategory", "afterId")
                "MERGE" -> patchKeys + "sourceIds"
                "DELETE", "ARCHIVE" -> emptySet()
                else -> error("未知操作")
            } + setOf("op", "evidence", "reason") + if (c.op == "ADD") emptySet() else setOf("targetId")
            require(obj.getValue("changes").jsonArray[index].jsonObject.keys.all { it in allowed })
            require(c.evidence.isNotEmpty() && c.evidence.all { it in evidence } && c.reason.isNotBlank() && c.reason.length <= 4000)
            require(c.aliases.all { it.isNotBlank() && it.length <= 200 })
            if (c.op in setOf("ADD", "RENAME")) require(!c.title.isNullOrBlank() && c.title.length <= 200)
            (c.fields + c.addFields).forEach { f ->
                require(f.name.isNotBlank() && f.name.length <= 100 && f.name.trim() != OUTLINE_HEAD_LABEL && f.value.isNotBlank() && f.value.length <= 100000)
            }
            if (c.op == "ADD") {
                require(c.category in input.additions && c.fields.isNotEmpty())
            } else {
                val row = writable(requireNotNull(c.targetId))
                if (c.op == "MERGE") {
                    require(c.sourceIds.isNotEmpty() && c.targetId !in c.sourceIds && c.sourceIds.distinct() == c.sourceIds)
                    c.sourceIds.forEach { writable(it) }
                }
                if (c.op in listOf("MOVE", "REORDER")) {
                    val dest = c.toCategory ?: row.category
                    require(dest in input.destinations && (c.op != "REORDER" || dest == row.category))
                    require(c.toCategory != null || c.afterId != null)
                    c.afterId?.let { require(it in ids && it != row.id && rows[it]?.category == dest) }
                }
                val keys = c.set.map { it.fieldId } + c.removeFieldIds
                if (c.op == "UPDATE") require(keys.isNotEmpty() || c.addFields.isNotEmpty() || c.aliases.isNotEmpty())
                if (keys.isNotEmpty()) {
                    val valid = row.revisionFields().mapIndexedNotNull { i, f -> if (f.first != OUTLINE_HEAD_LABEL) "f$i" else null }
                    require(keys.distinct() == keys && valid.containsAll(keys))
                    require(c.set.all { it.value.isNotBlank() && it.value.length <= 100000 })
                }
            }
        }
        return result
    }
}
