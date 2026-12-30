package com.lianwenqi.sync

import java.security.MessageDigest
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

fun newId(): String = UUID.randomUUID().toString()

private val uuidPattern = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
fun requireId(value: String): String = value.also { require(uuidPattern.matches(it)) { "书稿标识无效" } }

// Keep this allow-list separate from Room entities and backup settings. Never transfer paths or credentials.
@Serializable
data class DraftVolume(val id: String = newId(), val title: String, val order: Int = 0)

@Serializable
data class DraftChapter(
    val id: String = newId(), val volumeId: String? = null, val title: String,
    val summary: String = "", val content: String = "", val order: Int = 0
)

@Serializable
data class DraftOutline(
    val id: String = newId(), val category: String = "STORY", val tag: String = "",
    val title: String, val content: String = "", val order: Int = 0,
    val updatable: Boolean = false, val pinned: Boolean = false
)

@Serializable
data class BookDraft(
    val id: String = newId(), val title: String, val intro: String = "",
    val volumePrefix: String = "第%n卷", val chapterPrefix: String = "第%n章",
    val volumes: List<DraftVolume> = emptyList(), val chapters: List<DraftChapter> = emptyList(),
    val outlines: List<DraftOutline> = emptyList()
) {
    fun canonical() = copy(
        volumes = volumes.sortedWith(compareBy({ it.order }, { it.id })),
        chapters = chapters.sortedWith(compareBy({ it.order }, { it.id })),
        outlines = outlines.sortedWith(compareBy({ it.order }, { it.id }))
    )

    fun validated(): BookDraft {
        require(title.isNotBlank()) { "请填写书名" }
        require(volumes.size + chapters.size + outlines.size <= 20_000) { "单本书最多同步 2 万条记录" }
        val ids = hashSetOf(requireId(id))
        fun checkItem(key: String, name: String, order: Int) {
            require(ids.add(requireId(key))) { "书稿中存在重复标识" }
            require(name.length <= 4096 && order < Int.MAX_VALUE) { "条目标题过长或排序无效" }
        }
        require(title.length <= 4096 && volumePrefix.length <= 4096 && chapterPrefix.length <= 4096 &&
            intro.length <= 200_000) { "书名、前缀或简介过长" }
        volumes.forEach { checkItem(it.id, it.title, it.order) }
        val volumeIds = volumes.mapTo(hashSetOf()) { it.id }
        chapters.forEach {
            checkItem(it.id, it.title, it.order)
            require(it.volumeId == null || it.volumeId in volumeIds) { "章节所属分卷不存在" }
            require(it.content.length <= 200_000 && it.summary.length <= 200_000) {
                "《${it.title.take(48)}》正文或梗概超过 20 万字符，请先拆章"
            }
        }
        outlines.forEach {
            checkItem(it.id, it.title, it.order)
            require(it.category.isNotBlank() && it.category.length <= 4096 && it.tag.length <= 4096 &&
                it.content.length <= 300_000) { "大纲分类为空或内容过长" }
        }
        return this
    }

    internal fun metadata() = copy(volumes = emptyList(), chapters = emptyList(), outlines = emptyList())

    /** One digest per independent edit unit. No device clocks, cursor positions or platform-specific IDs. */
    fun fingerprints(): Map<String, String> = buildMap {
        val digest = MessageDigest.getInstance("SHA-256")
        fun hash(text: String): String = digest.digest(text.toByteArray()).joinToString("") {
            ((it.toInt() and 255) + 256).toString(16).substring(1)
        }
        put(id, hash(Json.encodeToString(metadata())))
        volumes.forEach { put(it.id, hash(Json.encodeToString(it))) }
        chapters.forEach { put(it.id, hash(Json.encodeToString(it))) }
        outlines.forEach { put(it.id, hash(Json.encodeToString(it))) }
    }

    fun containsAllOf(previous: BookDraft): Boolean = id == previous.id &&
        volumes.map { it.id }.toSet().containsAll(previous.volumes.map { it.id }) &&
        chapters.map { it.id }.toSet().containsAll(previous.chapters.map { it.id }) &&
        outlines.map { it.id }.toSet().containsAll(previous.outlines.map { it.id })
}
