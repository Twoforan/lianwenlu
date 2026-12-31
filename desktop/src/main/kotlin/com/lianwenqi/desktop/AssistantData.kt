@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package com.lianwenqi.desktop

import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftChapter
import com.lianwenqi.sync.newId
import com.lianwenqi.sync.requireId
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import kotlin.math.sqrt
import kotlinx.serialization.Serializable
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
internal data class AssistantTurn(
    val id: String = newId(), val chapterId: String? = null, val chapterTitle: String = "",
    val prompt: String, val variants: List<String> = emptyList(), val active: Int = 0,
    val mode: String = "聊天", val request: String = "", val log: String = "",
    val created: Long = System.currentTimeMillis(), val sourceContent: String? = null, val sourceSummary: String? = null,
    val retrieved: String = "",
    val groupName: String = "", val foldedQuestion: Boolean = false, val foldedAnswer: Boolean = false,
    val attachments: List<ChatAttachment> = emptyList(), val tools: Set<String> = emptySet(),
    val records: Map<Int, ReplyRecord> = emptyMap(), val draft: ReplyDraft? = null,
    val interrupted: Boolean = false, val files: List<String> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) val revision: DesktopRevision? = null
) {
    val record get() = records[active] ?: ReplyRecord(request, log, retrieved)
    val reply get() = variants.getOrElse(active) { "" }
}

@Serializable
internal data class ReplyRecord(val request: String, val log: String, val retrieved: String,
                               val calls: List<ChatCall> = emptyList(), val round: String = "",
                               val targetBook: String? = null, val written: Set<Int> = emptySet(),
                               val previews: List<ChatProposal> = emptyList())

@Serializable
internal data class ReplyDraft(val answer: String, val reasoning: String)

@Serializable
internal data class AssistantSession(val id: String = newId(), val title: String = "新对话", val turns: List<AssistantTurn> = emptyList(),
                                     val prefix: AssistantPrefix = AssistantPrefix(),
                                     val referenceId: String? = null, val reference: AssistantContext = AssistantContext(),
                                     val referenceScope: Set<String>? = null, val extraction: ExtractionTask? = null,
                                     val referenceOnly: Set<String> = emptySet(), val historyIds: Set<String> = emptySet(),
                                     @EncodeDefault(EncodeDefault.Mode.NEVER) val revisionMode: Boolean = false,
                                     @EncodeDefault(EncodeDefault.Mode.NEVER) val revisionReference: AssistantContext? = null,
                                     @EncodeDefault(EncodeDefault.Mode.NEVER) val revisionAccess: RevisionAccess = RevisionAccess())

@Serializable
internal data class AssistantBookData(
    val sessions: List<AssistantSession> = listOf(AssistantSession()), val activeSession: String = "",
    val prompts: Map<String, String> = emptyMap(), val context: AssistantContext = AssistantContext(),
    val memoryScope: Set<String>? = null, val confirmMemory: Boolean = true, val expandedGroups: Set<String> = emptySet(),
    val policy: AssistantPromptPolicy = AssistantPromptPolicy(),
    val customPolicy: Boolean = policy != AssistantPromptPolicy(),
    val useStyle: Boolean = false, val useMemory: Boolean = false, val rules: Map<String, String> = emptyMap(),
    val disabledRules: Set<String> = emptySet(), val ruleNames: Map<String, String> = emptyMap(),
    val taskModelId: String = "", val contentModelId: String = "",
    val writePolicy: AgentWritePolicy = AgentWritePolicy.ASK_EVERY_TIME
)

@Serializable
internal data class AssistantPreferences(
    val base: String = "https://api.openai.com/v1", val model: String = "", val api: String = "Chat",
    val temperature: Double = 0.8, val maxTokens: Int = 4096, val streaming: Boolean = true,
    val antiTruncation: Boolean = true, val automaticSummary: Boolean = false,
    val embeddingBase: String = "https://api.openai.com/v1", val embeddingModel: String = "",
    val styleSampleLimit: Int = 3, val summaryMinWords: Int = 0, val summaryMaxWords: Int = 500,
    val contentMinWords: Int = 0, val contentMaxWords: Int = 6000,
    val memoryLimit: Int = 6, val profileId: String = ""
)

/** Separate local history. The draft JSON and LAN transfer format remain unchanged. */
internal class AssistantStore(private val root: Path, bookId: String?, agent: Boolean = false) {
    private val folder = root.resolve("assistant")
    private val file = folder.resolve(when { agent -> "automation.json"; bookId == null -> "chat.json"; else -> "${requireId(bookId)}.json" })
    private var snapshot: String? = null
    val isNew get() = snapshot == null
    private val json = Json { encodeDefaults = true }
    fun load(): AssistantBookData {
        require(Files.notExists(folder, NOFOLLOW_LINKS) || Files.isDirectory(folder, NOFOLLOW_LINKS)) { "AI 历史目录无法读取。" }
        if (Files.notExists(file, NOFOLLOW_LINKS)) return AssistantBookData()
        require(Files.isRegularFile(file, NOFOLLOW_LINKS)) { "AI 历史文件无法读取。" }
        val text = Files.readString(file)
        val parsed = json.decodeFromString<AssistantBookData>(text)
        require(parsed.sessions.isNotEmpty() && parsed.sessions.map { requireId(it.id) }.distinct().size == parsed.sessions.size)
        parsed.sessions.forEach { session ->
            require(session.turns.map { requireId(it.id) }.distinct().size == session.turns.size)
            session.turns.forEach { require(it.active == 0 || it.active in it.variants.indices) }
        }
        snapshot = text
        return parsed
    }
    fun save(value: AssistantBookData) {
        require(Files.notExists(folder, NOFOLLOW_LINKS) || Files.isDirectory(folder, NOFOLLOW_LINKS))
        Files.createDirectories(folder)
        val existing = if (Files.notExists(file, NOFOLLOW_LINKS)) null else {
            require(Files.isRegularFile(file, NOFOLLOW_LINKS))
            Files.readString(file)
        }
        require(existing == snapshot) { "AI 历史已被外部修改，请重新打开书籍。" }
        val text = json.encodeToString(value)
        atomicWrite(file, text.toByteArray(Charsets.UTF_8))
        snapshot = text
    }
}

internal data class AssistantTarget(val bookId: String, val chapterId: String, val content: String, val summary: String) {
    fun matches(book: BookDraft?, chapter: DraftChapter?) = book?.id == bookId && chapter?.id == chapterId &&
        chapter.content == content && chapter.summary == summary
}

@Serializable
internal data class AssistantContext(
    val summaries: Set<String> = emptySet(), val contents: Set<String> = emptySet(),
    val outlines: Set<String> = emptySet(), val volumeSummaries: Set<String> = emptySet(),
    val tailParagraphs: Int = 0,
    // Older books used zero as the off switch.
    val tailEnabled: Boolean = tailParagraphs > 0
) {
    fun text(book: BookDraft, meta: ShelfMeta, current: DraftChapter?): String = buildString {
        appendLine("书名\n${book.title}")
        if (book.intro.isNotBlank()) appendLine("简介\n${book.intro}")
        for (volume in book.volumes) if (volume.id in volumeSummaries) {
            meta.volumeSummaries[volume.id]?.let { appendLine("\n卷梗概 ${volume.title}\n$it") }
        }
        for (chapter in book.chapters) {
            if (chapter.id in summaries) appendLine("\n章节梗概 ${chapter.title}\n${chapter.summary}")
            if (chapter.id in contents) appendLine("\n章节正文 ${chapter.title}\n${chapter.content}")
        }
        for (outline in book.outlines) if (outline.id in outlines) {
            appendLine("\n大纲 ${outline.category} / ${outline.title}\n${outline.content}")
        }
    }.trim()
}

internal fun chapterTailContext(book: BookDraft, current: DraftChapter?, paragraphs: Int): String {
    if (paragraphs <= 0 || current == null) return ""
    val groups = book.chapters.groupBy { it.volumeId }
    val ordered = groups[null].orEmpty().sortedBy { it.order } + book.volumes.sortedBy { it.order }
        .flatMap { groups[it.id].orEmpty().sortedBy { chapter -> chapter.order } }
    val previous = ordered.getOrNull(ordered.indexOfFirst { it.id == current.id } - 1) ?: return ""
    val tail = previous.content.lineSequence().map { it.trim() }.filter { it.isNotBlank() }.toList()
        .takeLast(paragraphs.coerceIn(1, 20))
    if (tail.isEmpty()) return ""
    return "【尾部衔接·上一章结尾】\n来源章节《${previous.title}》\n仅供了解前情，本章开篇以本章梗概和用户要求为准，不要照抄或复述。\n" + tail.joinToString("\n\n")
}

internal fun enforceAssistantSummaryRange(text: String, maximum: Int): String {
    val value = text.trim()
    if (maximum <= 0 || editorWordCount(value) <= maximum) return value
    for (index in value.indices.reversed()) {
        if (value[index] in "。！？…\n!?.;；") {
            val prefix = value.substring(0, index + 1).trimEnd()
            if (prefix.isNotBlank() && editorWordCount(prefix) <= maximum) return prefix
        }
    }
    return value
}

@Serializable
internal data class MemoryChunk(val id: String, val title: String, val text: String, val vector: List<Double>)
@Serializable
internal data class MemoryIndex(val model: String, val base: String, val chunks: List<MemoryChunk>)

internal fun rankMemory(chunks: List<MemoryChunk>, query: List<Double>, limit: Int): List<Pair<MemoryChunk, Double>> =
    chunks.map { it to cosineSimilarity(query, it.vector) }.sortedByDescending { it.second }.take(limit)

internal fun cosineSimilarity(a: List<Double>, b: List<Double>): Double {
    require(a.isNotEmpty() && a.size == b.size && a.all { it.isFinite() } && b.all { it.isFinite() }) { "向量维度不一致。" }
    var dot = 0.0; var aa = 0.0; var bb = 0.0
    for (i in a.indices) { dot += a[i] * b[i]; aa += a[i] * a[i]; bb += b[i] * b[i] }
    return if (aa == 0.0 || bb == 0.0) 0.0 else dot / sqrt(aa * bb)
}

internal fun memorySources(book: BookDraft): List<Pair<String, String>> = buildList {
    for (chapter in book.chapters) {
        val text = "${chapter.title}\n${chapter.summary}\n${chapter.content}".trim()
        text.chunked(1400).forEachIndexed { index, part -> add("${chapter.id}:$index" to part) }
    }
    for (outline in book.outlines) add(outline.id to "${outline.title}\n${outline.content}")
}

internal class AssistantMemory(private val root: Path, private val bookId: String) {
    private val directory = root.resolve("assistant")
    private val file get() = directory.resolve("${requireId(bookId)}.vectors.json")
    private val json = Json { encodeDefaults = true }
    fun load(): MemoryIndex? {
        if (Files.notExists(file, NOFOLLOW_LINKS)) return null
        require(Files.isDirectory(directory, NOFOLLOW_LINKS) && Files.isRegularFile(file, NOFOLLOW_LINKS)) { "记忆文件无法读取。" }
        return json.decodeFromString(Files.readString(file))
    }
    fun save(index: MemoryIndex) {
        require(Files.notExists(directory, NOFOLLOW_LINKS) || Files.isDirectory(directory, NOFOLLOW_LINKS))
        require(Files.notExists(file, NOFOLLOW_LINKS) || Files.isRegularFile(file, NOFOLLOW_LINKS))
        Files.createDirectories(directory)
        atomicWrite(file, json.encodeToString(index).toByteArray(Charsets.UTF_8))
    }
}
