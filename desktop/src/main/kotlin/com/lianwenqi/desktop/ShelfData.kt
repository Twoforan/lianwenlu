@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package com.lianwenqi.desktop

import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftChapter
import com.lianwenqi.sync.DraftVolume
import com.lianwenqi.sync.newId
import com.lianwenqi.sync.requireId
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.text.Collator
import java.util.Locale
import javax.imageio.ImageIO
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal const val SHELF_UNGROUPED = "ungrouped"
internal enum class ShelfSort { TIME, NAME }

@Serializable
internal data class ShelfGroup(val id: String, val name: String)

@Serializable
internal data class OutlineTemplate(val fields: List<String> = emptyList(), val pinned: Boolean = false)

@Serializable
internal data class BodyWriteSettings(val enabled: Boolean = false, val overwrite: Boolean = false) {
    fun canWriteDirectly(content: String) = enabled && (overwrite || content.isBlank())
}

@Serializable
internal data class ShelfMeta(
    val groupId: String? = null,
    val pinned: Boolean = false,
    val coverColor: Int = 0xFF8699B6.toInt(),
    val coverGlyph: String? = "☾",
    val coverEnglish: String = "LIANWENLU",
    val coverTitleMode: Int = 0,
    val coverPath: String? = null,
    val style: String = "",
    val model: String = "",
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val lastChapterId: String? = null,
    val volumeSummaries: Map<String, String> = emptyMap(),
    val outlineTemplates: Map<String, OutlineTemplate> = emptyMap(),
    val outlineCategoryOrder: List<String> = emptyList(),
    val chapterUpdatedAt: Map<String, Long> = emptyMap(),
    val chapterCursors: Map<String, Int> = emptyMap(),
    val summaryTags: Map<String, List<SummaryTagEntry>> = emptyMap(),
    val chapterTags: Map<String, List<String>> = emptyMap(),
    val outlineHistory: OutlineHistory = OutlineHistory(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) val revisionJournal: RevisionJournal = RevisionJournal(),
    @Transient val pendingCompressionVolumeId: String? = null,
    @Transient val pendingOutlineRestore: OutlineSnapshot? = null
)

/** Local book settings and writing aids. Never part of a LAN draft. */
@Serializable
internal data class ShelfState(
    val books: Map<String, ShelfMeta> = emptyMap(),
    val groups: List<ShelfGroup> = emptyList(),
    val groupFilter: String? = null,
    val sortMode: ShelfSort = ShelfSort.TIME,
    val sortAsc: Boolean = false,
    val listMode: Boolean = true,
    val previewMode: Boolean = false,
    val nightMode: Boolean = false,
    val background: String? = null,
    val styles: Map<String, String> = emptyMap(),
    val styleCreated: Map<String,Long> = emptyMap(),
    val styleUpdated: Map<String,Long> = emptyMap(),
    val syncedStyles: Map<String, com.lianwenqi.sync.BoundStyle> = emptyMap(),
    val models: List<String> = emptyList(),
    val sidebarWidth: Int = 372,
    val sidebarCollapsed: Boolean = false,
    val editorPreferences: EditorPreferences = EditorPreferences(),
    val chatTools: Set<String> = emptySet(),
    val themeId: String = "wisteria",
    val prefixPolicy: AssistantPromptPolicy = AssistantPromptPolicy(),
    val compression: CompressionSettings = CompressionSettings(),
    val closeToTray: Boolean = false,
    val bodyWriteSettings: BodyWriteSettings = BodyWriteSettings(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) val pendingRevision: PendingRevision? = null
)

internal class ShelfData(private val library: Library, initial: Map<String, ShelfMeta>) {
    private val file = library.root.resolve("shelf.json")
    private val images = library.root.resolve("images")
    private val json = Json { encodeDefaults = true }
    private var snapshot: String? = null
    private var damaged = false
    @Volatile var state: ShelfState = load(initial)
        private set

    private fun load(initial: Map<String, ShelfMeta>): ShelfState {
        return try {
            val text = if (Files.notExists(file, NOFOLLOW_LINKS)) null else {
                require(Files.isRegularFile(file, NOFOLLOW_LINKS))
                Files.readString(file)
            }
            val books = library.shelf().associateBy { it.id }
            val disk = text?.let { json.decodeFromString<ShelfState>(it) } ?: ShelfState()
            val saved = disk.pendingRevision?.recover(disk, books) ?: disk
            val ids = saved.groups.mapTo(hashSetOf()) { requireId(it.id) }
            require(ids.size == saved.groups.size)
            snapshot = text
            saved.copy(
                groupFilter = saved.groupFilter?.takeIf { it == SHELF_UNGROUPED || it in ids },
                books = initial.mapValues { (id, fallback) ->
                    val entry = saved.books[id] ?: library.restoredMeta(id)?.let { restored ->
                        restored.copy(style = restored.style.takeIf { it in saved.styles }.orEmpty(),
                            model = restored.model.takeIf { it in saved.models }.orEmpty())
                    } ?: return@mapValues fallback
                    entry.revisionJournal.checkArchives(books.getValue(id))
                    entry.copy(groupId = entry.groupId?.takeIf { it in ids },
                        createdAt = entry.createdAt.takeIf { it > 0 } ?: fallback.createdAt,
                        updatedAt = maxOf(entry.updatedAt, fallback.updatedAt))
                }
            )
        } catch (_: Exception) {
            damaged = true
            library.unreadable += file.fileName.toString()
            ShelfState(books = initial)
        }
    }

    fun meta(id: String) = state.books[id] ?: ShelfMeta()

    internal fun checkSync(id: String) {
        check(!damaged) { "书架配置损坏，无法核对大纲归档。请修复后再同步。" }
        check(meta(id).revisionJournal.archived.isEmpty()) {
            "本书有计划模式归档的大纲，当前同步协议不支持回收站。请先还原归档或撤销相应更新。"
        }
    }

    fun editOutlineHistory(book: BookDraft, expected: ShelfMeta, history: OutlineHistory) = update { state ->
        val latest = meta(book.id)
        check(book in library.shelf() && latest.outlineHistory == expected.outlineHistory &&
            book.outlineSnapshot(latest) == book.outlineSnapshot(expected)) { "书稿或大纲版本已变化，请重新打开。" }
        if (history.original != latest.outlineHistory.original) {
            val original = requireNotNull(history.original) { "原始大纲不能删除。" }
            require(original.hasContent()) { "大纲为空，无法设为原始大纲。" }
            book.copy(outlines = original.items).validated()
        }
        state.copy(books = state.books + (book.id to latest.copy(outlineHistory = history)))
    }

    fun modified(book: BookDraft) = meta(book.id).updatedAt
    fun created(book: BookDraft) = meta(book.id).createdAt
    fun lastChapter(book: BookDraft): String? {
        val id = meta(book.id).lastChapterId ?: return null
        return book.chapters.firstOrNull { it.id == id }?.title
    }

    fun visible(query: String): List<BookDraft> = synchronized(library) {
        val prefs = state
        val filter = prefs.groupFilter
        val search = query.trim()
        val order = if (prefs.sortMode == ShelfSort.TIME) compareBy<BookDraft> { modified(it) }
        else {
            val collator = Collator.getInstance(Locale.CHINA)
            Comparator<BookDraft> { a, b -> collator.compare(a.title, b.title) }
        }
        val sorted = compareByDescending<BookDraft> { meta(it.id).pinned }
            .then(if (prefs.sortAsc) order else order.reversed()).thenBy { it.id }
        library.shelf().filter { book ->
            book.title.contains(search, ignoreCase = true) && when (filter) {
                null -> true
                SHELF_UNGROUPED -> meta(book.id).groupId == null
                else -> meta(book.id).groupId == filter
            }
        }.sortedWith(sorted)
    }

    private fun persist(value: ShelfState, pending: PendingRevision? = null) {
        val now=System.currentTimeMillis()
        val next=if(value.styles==state.styles)value else value.copy(
            styleCreated=value.styles.keys.associateWith{value.styleCreated[it] ?: if(it in state.styles)0L else now},
            styleUpdated=value.styles.keys.associateWith{if(state.styles[it]!=value.styles[it])now else value.styleUpdated[it] ?: 0L},
            syncedStyles=value.syncedStyles.filter{(name,bound)->bound.text==value.styles[name]})
        library.requireOpen()
        check(!damaged) { "书架配置读取失败，已保留原文件。请备份并修复 shelf.json 后重开程序。" }
        val old = snapshot
        check(if (old == null) Files.notExists(file, NOFOLLOW_LINKS) else
            Files.isRegularFile(file, NOFOLLOW_LINKS) && Files.readString(file) == old) {
            "书架配置已在外部更改，请重新打开书库。"
        }
        val text = json.encodeToString(if (pending == null) next else next.copy(pendingRevision = pending))
        atomicWrite(file, text.toByteArray())
        snapshot = text
        if (pending == null) state = next
    }

    fun update(transform: (ShelfState) -> ShelfState) = synchronized(library) {
        library.requireOpen()
        val next = transform(state)
        if (next != state) persist(next)
    }

    /** Called under the library lock. Restore the previous local settings if the draft cannot be published. */
    internal fun recordSave(next: BookDraft, previous: BookDraft?, options: ShelfMeta?, sync: Boolean,
                            revision: Boolean = false, writeDraft: () -> Unit) {
        val before = state
        val old = meta(next.id)
        val now = System.currentTimeMillis()
        val times = mutableMapOf<String, Long>()
        val previousById = previous?.chapters.orEmpty().associateBy { it.id }
        var edited: String? = null
        for (chapter in next.chapters) {
            val prior = previousById[chapter.id]
            val changed = prior == null || prior.title != chapter.title || prior.summary != chapter.summary || prior.content != chapter.content
            if (!sync && changed) {
                times[chapter.id] = now
                if (edited == null) edited = chapter.id
            } else if (!changed) {
                old.chapterUpdatedAt[chapter.id]?.let { times[chapter.id] = it }
            }
        }
        val last = edited ?: old.lastChapterId?.takeIf { id -> next.chapters.any { it.id == id } }
        val validChapters = next.chapters.mapTo(hashSetOf()) { it.id }
        val extra = options ?: old
        // History belongs to the latest stored metadata. The editor may predate an autosave or deletion.
        val history = when {
            revision -> extra.outlineHistory
            previous == null -> if (!sync && extra.outlineHistory == OutlineHistory() && next.chapters.all { it.content.isBlank() })
                OutlineHistory(awaitingFirstBody = true) else extra.outlineHistory
            old.outlineHistory.awaitingFirstBody && next.chapters.any { it.content.isNotBlank() } -> {
                val original = if (sync) null else next.outlineSnapshot(extra).takeIf { it.hasContent() }
                old.outlineHistory.copy(original = original, awaitingFirstBody = false)
            }
            sync -> old.outlineHistory
            extra.pendingCompressionVolumeId != null -> old.outlineHistory.afterCompression(
                previous, next, extra, extra.pendingCompressionVolumeId)
            else -> old.outlineHistory
        }
        val journal = when {
            revision || previous == null -> extra.revisionJournal
            previous.outlines == next.outlines -> old.revisionJournal
            else -> old.revisionJournal.afterEditorChange(next, old.outlineHistory, extra.pendingOutlineRestore)
        }
        journal.checkArchives(next)
        val entry = extra.copy(createdAt = old.createdAt.takeIf { it > 0 } ?: now, revisionJournal = journal,
            outlineHistory = history, pendingCompressionVolumeId = null, pendingOutlineRestore = null,
            updatedAt = now, lastChapterId = last, chapterUpdatedAt = times,
            chapterCursors = extra.chapterCursors.filterKeys { it in validChapters },
            summaryTags = extra.summaryTags.filterKeys { it in validChapters })
        val after = before.copy(books = before.books + (next.id to entry))
        if (damaged && options == null) {
            // A broken preferences file must never prevent the writer from saving their manuscript.
            writeDraft()
            state = after
            return
        }
        // shelf.json is published first. If the process exits between the two atomic moves, the
        // draft on disk decides which metadata to use. The next shelf write drops the marker.
        val pending = if (previous != null && old.revisionJournal != journal)
            PendingRevision(next.id, old, previous.outlineDigest(), next.outlineDigest()) else null
        persist(after, pending)
        try { writeDraft() } catch (failure: Exception) {
            try { persist(before) } catch (rollback: Exception) {
                state = before
                failure.addSuppressed(rollback)
            }
            throw failure
        }
        if (pending != null) state = after
    }

    private fun checkGroup(id: String?) = require(id == null || state.groups.any { it.id == id }) { "分组已不存在，请重新选择。" }

    fun addGroup(name: String): String = synchronized(library) {
        val label = name.trim()
        require(label.isNotBlank() && label.length <= 80) { "请填写 1 至 80 个字符的分组名称。" }
        require(label !in listOf("全部分组", "未分组", "不分组") && state.groups.none { it.name.equals(label, true) }) {
            "分组名称已存在，请换一个名称。"
        }
        val id = newId()
        update { it.copy(groups = it.groups + ShelfGroup(id, label)) }
        id
    }

    fun removeGroup(id: String) = update { current ->
        checkGroup(id)
        current.copy(groups = current.groups.filterNot { it.id == id }, groupFilter = current.groupFilter?.takeUnless { it == id },
            books = current.books.mapValues { (_, value) -> if (value.groupId == id) value.copy(groupId = null) else value })
    }

    fun move(ids: Set<String>, groupId: String?) = update { current ->
        checkGroup(groupId)
        require(current.books.keys.containsAll(ids)) { "部分书籍已不存在，请重新选择。" }
        current.copy(books = current.books + ids.associateWith { meta(it).copy(groupId = groupId) })
    }

    fun togglePin(id: String) = update {
        require(id in it.books) { "书籍已不存在。" }
        it.copy(books = it.books + (id to meta(id).copy(pinned = !meta(id).pinned)))
    }

    private fun BookDraft.withFirstChapter(): BookDraft {
        if (chapters.isNotEmpty()) return this
        val volume = volumes.firstOrNull() ?: DraftVolume(title = nextEditorTitle(volumePrefix, emptyList()))
        val chapter = DraftChapter(volumeId = volume.id, title = nextEditorTitle(chapterPrefix, emptyList()))
        return copy(volumes = volumes.ifEmpty { listOf(volume) }, chapters = listOf(chapter))
    }

    fun createOrEdit(book: BookDraft, meta: ShelfMeta, expected: BookDraft?): BookDraft = synchronized(library) {
        checkGroup(meta.groupId)
        require(meta.style.isEmpty() || meta.style in state.styles) { "文风档案已不存在，请重新选择。" }
        require(meta.model.isEmpty() || meta.model in state.models) { "模型已不存在，请重新选择。" }
        require(meta.coverPath == null || imagePath(meta.coverPath) != null || meta.coverPath == expected?.let { this.meta(it.id).coverPath }) {
            "无法读取封面，请重新选择。"
        }
        val draft = (if (expected == null) book.withFirstChapter() else book).copy(title = book.title.trim()).validated().canonical()
        library.saveBook(draft, expected, false, meta)
        draft
    }

    fun duplicate(book: BookDraft, outline: Boolean, summaries: Boolean, content: Boolean,
                  selected: OutlineSource? = null): BookDraft = synchronized(library) {
        require(outline || summaries || content) { "请至少选择一项复制内容。" }
        val books = library.shelf()
        check(book in books) { "原书已更改，请重新选择。" }
        val meta = meta(book.id)
        val choice = selected?.takeIf { outline }
        check(choice == null || choice in book.outlineSources(meta)) { "大纲版本已变化，请重新选择。" }
        val source = if (summaries || content) choice?.version?.copyRange(book) ?: book else book
        val snapshot = choice?.snapshot ?: book.outlineSnapshot(meta)
        val current = choice == null || choice.current
        val options = snapshot.applyTo(meta).copy(revisionJournal = if (current) meta.revisionJournal else RevisionJournal())
        copyDraft(source.copy(outlines = snapshot.items), options, outline, summaries, content, restoring = false)
    }

    internal fun copyDraft(book: BookDraft, source: ShelfMeta, outline: Boolean, summaries: Boolean,
                           content: Boolean, restoring: Boolean): BookDraft = synchronized(library) {
        val names = library.shelf().mapTo(hashSetOf()) { it.title }
        val base = book.title.replace(Regex("（\\d+）$"), "")
        var serial = 1
        var title = book.title
        if (!restoring || title in names) do { title = "$base（${serial++}）" } while (title in names)
        val includeChapters = summaries || content
        val volumes = if (includeChapters) book.volumes.associate { it.id to it.copy(id = newId()) } else emptyMap()
        val chapters = if (!includeChapters) emptyList() else book.chapters.map { chapter ->
            chapter.copy(id = newId(), volumeId = chapter.volumeId?.let { volumes.getValue(it).id },
                summary = if (summaries) chapter.summary else "", content = if (content) chapter.content else "")
        }
        val notes = if (outline) book.outlines.map { it.copy(id = newId()) } else emptyList()
        val draft = book.copy(id = newId(), title = title, volumes = volumes.values.toList(), chapters = chapters, outlines = notes)
        val ids = mutableMapOf<String, String>()
        book.outlines.zip(notes).forEach { (old, new) -> ids[old.id] = new.id }
        val history = when {
            !outline -> OutlineHistory()
            restoring -> {
                volumes.forEach { (id, volume) -> ids[id] = volume.id }
                book.chapters.zip(chapters).forEach { (old, new) -> ids[old.id] = new.id }
                source.outlineHistory.remap(ids)
            }
            else -> OutlineHistory(original = draft.outlineSnapshot(source).takeIf { it.hasContent() })
        }
        val copiedSummaries = if (!summaries) emptyMap() else buildMap {
            for ((id, text) in source.volumeSummaries) volumes[id]?.let { put(it.id, text) }
        }
        createOrEdit(draft, source.copy(
            outlineHistory = history,
            revisionJournal = if (outline) source.revisionJournal.remapArchives(ids) else RevisionJournal(),
            pinned = restoring && source.pinned,
            chapterTags = book.chapters.zip(chapters).associate { (old, next) -> next.id to source.chapterTags[old.id].orEmpty() },
            coverPath = source.coverPath?.takeIf { imagePath(it) != null },
            volumeSummaries = copiedSummaries,
            chapterCursors = emptyMap(),
            summaryTags = if (!summaries) emptyMap() else book.chapters.zip(chapters).associate { (old, next) ->
                next.id to source.summaryTags[old.id].orEmpty().map { it.copy(chapterId = next.id) }
            },
            outlineTemplates = if (outline) source.outlineTemplates else emptyMap(),
            outlineCategoryOrder = if (outline) source.outlineCategoryOrder else emptyList()
        ), null)
    }

    fun delete(books: List<BookDraft>) = library.archiveBooks(books)

    fun imagePath(name: String?): Path? {
        if (name == null || !name.endsWith(".png") || runCatching { requireId(name.removeSuffix(".png")) }.isFailure) return null
        if (!Files.isDirectory(images, NOFOLLOW_LINKS)) return null
        return images.resolve(name).takeIf { Files.isRegularFile(it, NOFOLLOW_LINKS) }
    }

    // Keep the same PNG bytes on both sides so repeated syncs do not re-encode the cover.
    internal fun saveSyncedCover(encoded: String, maxSide: Int = 1600): String {
        val bytes = java.util.Base64.getDecoder().decode(encoded)
        ImageIO.createImageInputStream(bytes.inputStream()).use { stream ->
            val reader = ImageIO.getImageReaders(stream).asSequence().firstOrNull() ?: error("封面格式不支持")
            try {
                reader.input = stream
                require(reader.formatName.equals("png",true) && reader.getWidth(0) in 1..maxSide && reader.getHeight(0) in 1..maxSide)
                reader.read(0)
            } finally { reader.dispose() }
        }
        Files.createDirectories(images)
        require(Files.isDirectory(images, NOFOLLOW_LINKS) && images.toRealPath().parent == library.root.toRealPath())
        return "${newId()}.png".also { atomicWrite(images.resolve(it),bytes) }
    }

    /** Decode before accepting an image, bound its dimensions, then store a portable, metadata-free copy. */
    fun importImage(path: Path): String {
        library.requireOpen()
        require(Files.isRegularFile(path, NOFOLLOW_LINKS) && Files.size(path) in 1..32L * 1024 * 1024) { "请选择 32 MiB 以内的本地图片。" }
        val image = requireNotNull(ImageIO.createImageInputStream(path.toFile())) { "无法打开图片。" }.use { stream ->
            val reader = requireNotNull(ImageIO.getImageReaders(stream).asSequence().firstOrNull()) { "图片格式不支持。" }
            try {
                reader.input = stream
                val width = reader.getWidth(0)
                val height = reader.getHeight(0)
                require(width in 1..16384 && height in 1..16384 && width.toLong() * height <= 40_000_000) { "图片分辨率过大，请缩小后再试。" }
                val step = (maxOf(width, height) + 4095) / 4096
                reader.read(0, reader.defaultReadParam.apply { setSourceSubsampling(step, step, 0, 0) })
            } finally { reader.dispose() }
        }
        val bytes = ByteArrayOutputStream().apply { check(ImageIO.write(image, "png", this)) { "无法保存图片。" } }
        return synchronized(library) {
            library.requireOpen()
            Files.createDirectories(images)
            require(Files.isDirectory(images, NOFOLLOW_LINKS) && images.toRealPath().parent == library.root.toRealPath()) { "图片目录不可用。" }
            val name = "${newId()}.png"
            atomicWrite(images.resolve(name), bytes.toByteArray())
            name
        }
    }
}
