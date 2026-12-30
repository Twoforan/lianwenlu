package com.lianwenqi.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.MessageDigest

@Serializable data class Scope(val books: Boolean = true, val ai: Boolean = false, val providers: Boolean = false) {
    fun common(b: Scope) = Scope(books && b.books, ai && b.ai, providers && b.providers)
    fun label() = listOfNotNull("全部书籍".takeIf { books }, "AI 信息".takeIf { ai }, "厂商配置".takeIf { providers }).joinToString(" · ")
}
@Serializable data class ModelSpec(val provider: String, val base: String, val api: String, val label: String,
    val model: String, val temperature: Float, val tokens: Int) {
    fun valid(): Boolean = runCatching {
        val uri = java.net.URI(base)
        provider.isNotBlank() && model.isNotBlank() && label.isNotBlank() && provider.length <= 100 &&
            label.length <= 100 && model.length <= 200 && base.length <= 2048 && api in listOf("Chat","Responses") &&
            uri.host != null && (uri.scheme == "https" || (uri.scheme == "http" && uri.host in listOf("localhost","127.0.0.1","[::1]"))) && uri.userInfo == null &&
            uri.query == null && uri.fragment == null && temperature in 0f..2f && tokens in 256..65536
    }.getOrDefault(false)
}
@Serializable data class Exchange(val id: String, val prompt: String, val answers: List<String>, val active: Int)
@Serializable data class Conversation(val id: String, val title: String, val turns: List<Exchange>)
@Serializable data class BookCover(
    val color: Int, val glyph: String?, val english: String, val titleMode: Int, val png: String? = null
)
@Serializable data class BookLook(val group: String?, val pinned: Boolean, val cover: BookCover)
@Serializable data class BoundStyle(val name: String, val text: String, val analysis: String? = null)

private inline fun <reified T> digest(value: T) = java.util.Base64.getEncoder().encodeToString(
    MessageDigest.getInstance("SHA-256").digest(Json.encodeToString(value).toByteArray())
)
private fun validGroup(name: String) = name.isNotBlank() && name.length <= 80

@Serializable data class ShelfEntry(
    val draft: BookDraft?, val chats: List<Conversation>, val look: BookLook? = null, val style: BoundStyle? = null
) {
    fun metadataHashes(scope: Scope) = buildMap {
        if (scope.books && look != null) {
            put("meta:group",digest(look.group))
            put("meta:pin",digest(look.pinned))
            put("meta:cover",digest(look.cover))
        }
        if (scope.ai) put("meta:style",digest(style))
    }

    fun validate(id: String, scope: Scope) {
        require(if (scope.books) draft?.validated()?.id == id else draft == null)
        require(scope.ai || (chats.isEmpty() && style == null))
        require(scope.books || look == null)
        look?.let {
            require(it.group == null || validGroup(it.group))
            require(it.cover.titleMode in 0..1 && (it.cover.png?.length ?: 0) <= 16 * 1024 * 1024)
        }
        style?.let {
            require(it.name.isNotBlank() && it.name.length <= 100 && it.text.length <= 32768)
            require((it.analysis?.toByteArray()?.size ?: 0) <= 32768)
        }
        require(chats.map { requireId(it.id) }.distinct().size == chats.size)
        chats.forEach { chat ->
            require(chat.turns.map { requireId(it.id) }.distinct().size == chat.turns.size)
            chat.turns.forEach { require(it.active == 0 || it.active in it.answers.indices) }
        }
    }
}
data class LocalEntry(val value: ShelfEntry, val baseline: Map<String,String> = emptyMap(), val token: Any? = null)
interface ShelfStore {
    fun groups(): List<String> = emptyList()
    fun addGroups(names: List<String>) {}
    fun ids(peer: String): List<String>
    fun read(id: String, peer: String, scope: Scope): LocalEntry?
    fun save(id: String, peer: String, scope: Scope, before: LocalEntry?, next: ShelfEntry)
    fun profiles(): List<ModelSpec>
    fun importProfiles(items: List<ModelSpec>, preferRemote: Boolean)
}

internal fun combineEntries(phone: LocalEntry?, pc: ShelfEntry?, primaryPhone: Boolean, scope: Scope): ShelfEntry {
    val local = phone?.value
    val book = if (!scope.books) null else {
        val plan = MergePlan(local?.draft, pc?.draft, phone?.baseline.orEmpty())
        plan.resolve(plan.defaults(if (primaryPhone) MergePlan.Keep.PHONE else MergePlan.Keep.DESKTOP))
    }
    val first = if (primaryPhone) local else pc
    val second = if (primaryPhone) pc else local
    val chats = (first?.chats.orEmpty() + second?.chats.orEmpty()).groupBy { it.id }.values.map { versions ->
        versions.first().copy(turns = versions.flatMap { it.turns }.groupBy { it.id }.values.map { edits ->
            val preferred = edits.first()
            preferred.copy(answers = preferred.answers + edits.drop(1).flatMap { it.answers }.filterNot { it in preferred.answers })
        })
    }
    // Each attribute follows the same three-way merge as a chapter. Null after a
    // previous sync is an explicit unbind. On first contact keep populated values.
    val left = local?.metadataHashes(scope).orEmpty()
    val right = pc?.metadataHashes(scope).orEmpty()
    fun <T> choose(key: String, a: T?, b: T?): T? {
        val previous = phone?.baseline?.get(key)
        return when {
            local == null || key !in left -> b
            pc == null || key !in right || a == b -> a
            previous != null && previous == left[key] -> b
            previous != null && previous == right[key] -> a
            previous == null && a == null -> b
            previous == null && b == null -> a
            else -> if (primaryPhone) a else b
        }
    }
    val a = local?.look
    val b = pc?.look
    val look = if (scope.books && (a != null || b != null)) BookLook(
        choose("meta:group",a?.group,b?.group),
        requireNotNull(choose("meta:pin",a?.pinned,b?.pinned)),
        requireNotNull(choose("meta:cover",a?.cover,b?.cover))
    ) else null
    return ShelfEntry(book,chats,look,if (scope.ai) choose("meta:style",local?.style,pc?.style) else null)
}

private fun ShelfEntry?.hash() = MessageDigest.getInstance("SHA-256")
    .digest(Json.encodeToString(this).toByteArray()).toList()

// One book per transaction and frame. Only advance the phone baseline after the PC write.
internal class ShelfTransfer(private val store: ShelfStore, private val phone: Boolean, private val wire: ShelfWire) {
    private val synced = mutableMapOf<String,List<Byte>>()
    fun run(scope: Scope, primaryPhone: Boolean, progress: (String) -> Unit): String {
        val peer = wire.peer.id
        var count = 0
        if (scope.providers) {
            val local = store.profiles().filter { it.valid() }
            if (phone) wire.put(local)
            val remote = wire.get<List<ModelSpec>>()
            require(remote.size <= 2000 && remote.all { it.valid() })
            if (!phone) wire.put(local)
            store.importProfiles(remote, primaryPhone != phone)
        }
        if (scope.books) {
            val names = store.groups()
            if (phone) wire.put(names)
            val other = wire.get<List<String>>()
            require(other.size <= 10000 && other.all(::validGroup)) { "分组名称或数量超出范围" }
            if (!phone) wire.put(names)
            store.addGroups(other)
        }
        if (scope.books || scope.ai) {
            val local = store.ids(peer).toSet()
            if (phone) wire.put(local.toList())
            val remote = wire.get<List<String>>().map(::requireId).toSet()
            if (!phone) wire.put(local.toList())
            val ids = (if (scope.books) local union remote else local intersect remote).sorted()
            for ((index,id) in ids.withIndex()) {
                progress("正在同步  ${index+1} / ${ids.size}")
                val before = store.read(id, peer, scope)
                val hash = before?.value.hash()
                val unchanged = synced[id] == hash
                wire.put(unchanged)
                if (wire.get<Boolean>() && unchanged) continue
                if (phone) {
                    val desktop = wire.get<ShelfEntry?>()
                    desktop?.validate(id,scope)
                    val merged = combineEntries(before, desktop, primaryPhone, scope)
                    merged.validate(id,scope)
                    wire.put(merged)
                    check(wire.read() == "saved")
                    store.save(id, peer, scope, before, merged)
                    wire.send("done")
                    synced[id] = merged.hash()
                } else {
                    wire.put(before?.value)
                    val merged = wire.get<ShelfEntry>()
                    merged.validate(id,scope)
                    before?.value?.draft?.let { require(merged.draft!!.containsAllOf(it)) }
                    if (before?.value != merged) store.save(id,peer,scope,before,merged)
                    wire.send("saved")
                    check(wire.read() == "done")
                    synced[id] = merged.hash()
                }
            }
            count = ids.size
        }
        wire.send("complete")
        check(wire.read() == "complete")
        return "同步完成 · $count 本书" + if (scope.providers) " · 已核对厂商配置" else ""
    }
}
