package com.lianwenqi.desktop

import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftChapter
import com.lianwenqi.sync.DraftVolume
import com.lianwenqi.sync.newId
import com.lianwenqi.sync.requireId
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.WRITE
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal fun newBook(title: String, content: String = ""): BookDraft {
    val volume = DraftVolume(title = "第1卷")
    return BookDraft(title = title.trim(), volumes = listOf(volume), chapters = listOf(
        DraftChapter(volumeId = volume.id, title = "第1章", content = content)
    )).validated()
}

internal fun BookDraft.asText(): String = buildString {
    appendLine(title)
    if (intro.isNotBlank()) appendLine().appendLine(intro)
    val groups = chapters.groupBy { it.volumeId }
    fun appendGroup(id: String?) {
        for (chapter in groups[id].orEmpty()) {
            appendLine().appendLine(chapter.title).appendLine().appendLine(chapter.content)
        }
    }
    for (volume in volumes) {
        appendLine().appendLine(volume.title)
        appendGroup(volume.id)
    }
    appendGroup(null)
}

/** Flush the temporary file on the same volume before replacing a complete snapshot. */
internal fun atomicWrite(path: Path, bytes: ByteArray) {
    val tmp = Files.createTempFile(path.toAbsolutePath().parent, ".lwl-", ".tmp")
    try {
        FileChannel.open(tmp, WRITE).use { channel ->
            val data = ByteBuffer.wrap(bytes)
            while (data.hasRemaining()) channel.write(data)
            channel.force(true)
        }
        Files.move(tmp, path, ATOMIC_MOVE, REPLACE_EXISTING)
    } finally {
        Files.deleteIfExists(tmp)
    }
}

internal class Library private constructor(val root: Path, private val lock: FileChannel) : Closeable {
    companion object {
        fun open(root: Path, expectedId: String? = null): Library {
            if (expectedId == null) Files.createDirectories(root)
            val channel = FileChannel.open(root.resolve("library.lock"), CREATE, WRITE)
            try {
                val acquired = try { channel.tryLock() } catch (_: OverlappingFileLockException) { null }
                check(acquired != null) { "这个书库正在使用中，请切换到已打开的炼文炉窗口。" }
                // A remembered path may now refer to another disk. Check before creating any data.
                if (expectedId != null) {
                    check(Files.readString(root.resolve("desktop.id")).trim() == expectedId &&
                        Files.isDirectory(root.resolve("books"))) { "书库已变化，请核对位置后重新选择。" }
                    // Windows may report isWritable=false even when file creation works.
                    // Verify the operations used for saving without touching existing files.
                    for (dir in listOf(root, root.resolve("books"), root.resolve("backups"))) {
                        if (Files.notExists(dir)) continue // Older libraries may lack backups.
                        Files.delete(Files.createTempFile(dir, ".lwl-", ".tmp"))
                    }
                }
                return Library(root, channel)
            } catch (e: Exception) {
                channel.close()
                throw e
            }
        }
    }

    private val books = Files.createDirectories(root.resolve("books"))
    private val backups = Files.createDirectories(root.resolve("backups"))
    private val json = Json { encodeDefaults = true }
    val desktopId: String = root.resolve("desktop.id").let { file ->
        if (Files.notExists(file, java.nio.file.LinkOption.NOFOLLOW_LINKS)) newId().also { atomicWrite(file, it.toByteArray()) }
        else requireId(Files.readString(file).trim())
    }
    private val revisions = mutableMapOf<String, BookDraft>()
    val unreadable = mutableListOf<String>()

    init {
        Files.newDirectoryStream(books, "*.json").use { files ->
            for (path in files.sortedByDescending { Files.getLastModifiedTime(it) }) {
                try {
                    val draft = read(path)
                    require(path == file(draft.id))
                    revisions[draft.id] = draft
                } catch (_: Exception) {
                    unreadable += path.fileName.toString()
                }
            }
        }
    }

    val shelfData = ShelfData(this, revisions.values.associate { draft ->
        val times = Files.readAttributes(file(draft.id), java.nio.file.attribute.BasicFileAttributes::class.java)
        draft.id to ShelfMeta(createdAt = times.creationTime().toMillis(), updatedAt = times.lastModifiedTime().toMillis())
    })

    internal fun requireOpen() = check(lock.isOpen) { "书库已关闭，请重新打开。" }

    private fun file(id: String) = books.resolve("${requireId(id)}.json")
    private fun read(path: Path) = json.decodeFromString<BookDraft>(Files.readString(path)).validated().canonical()

    @Synchronized fun shelf(): List<BookDraft> = revisions.values.toList()

    @Synchronized fun save(draft: BookDraft) = save(draft, revisions[draft.id])

    @Synchronized fun save(draft: BookDraft, expected: BookDraft?, sync: Boolean = false) {
        saveBook(draft, expected, sync, null)
    }

    private fun verifyOriginal(expected: BookDraft) {
        val path = file(expected.id)
        check(revisions[expected.id] == expected && Files.isRegularFile(path, java.nio.file.LinkOption.NOFOLLOW_LINKS) &&
            read(path) == expected) { "书稿已在其他位置更改，为避免覆盖，本次没有保存。请先导出当前稿。" }
    }

    @Synchronized internal fun saveBook(draft: BookDraft, expected: BookDraft?, sync: Boolean, meta: ShelfMeta?) =
        store(draft, expected, sync, meta, emptySet())

    /** Autosave and LAN imports always pass an empty removal set. */
    @Synchronized internal fun saveEditorChange(
        expected: BookDraft, next: BookDraft, removed: Set<String>, local: ShelfMeta
    ): ShelfMeta {
        val latest = shelfData.meta(expected.id)
        val volumes = next.volumes.mapTo(hashSetOf()) { it.id }
        val options = latest.copy(volumeSummaries = local.volumeSummaries.filterKeys { it in volumes },
            pendingCompressionVolumeId = local.pendingCompressionVolumeId,
            pendingOutlineRestore = local.pendingOutlineRestore,
            outlineTemplates = local.outlineTemplates,
            outlineCategoryOrder = local.outlineCategoryOrder,
            summaryTags = local.summaryTags,
            chapterTags = local.chapterTags,
            chapterCursors = latest.chapterCursors + local.chapterCursors)
        store(next, expected, false, options, removed)
        return shelfData.meta(next.id)
    }

    @Synchronized internal fun saveRevision(expected: BookDraft, draft: BookDraft, journal: RevisionJournal, title: String) {
        require(expected.copy(outlines = draft.outlines) == draft) { "计划模式只能更新大纲。" }
        require(expected.outlines != draft.canonical().outlines) { "没有实际变更。" }
        journal.checkArchives(draft)
        val old = shelfData.meta(expected.id)
        val backup = OutlineVersion(title, expected.outlineSnapshot(old), revisionBackup = true)
        val meta = old.copy(revisionJournal = journal,
            outlineHistory = old.outlineHistory.copy(versions = old.outlineHistory.versions + backup))
        store(draft, expected, false, meta, expected.removalsTo(draft), revision = true)
    }

    private fun store(draft: BookDraft, expected: BookDraft?, sync: Boolean, meta: ShelfMeta?, removed: Set<String>,
                      revision: Boolean = false) {
        requireOpen()
        val next = draft.validated().canonical()
        if (sync) shelfData.checkSync(next.id)
        val path = file(next.id)
        if (expected == null) {
            check(next.id !in revisions && Files.notExists(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                "电脑已有此书，请在电脑上打开对应书籍后重新同步。"
            }
        } else {
            require(expected.id == next.id) { "书籍标识已变化，请重新打开。" }
            verifyOriginal(expected)
            if (removed.isEmpty()) {
                check(next.containsAllOf(expected)) { "书稿缺少本地条目，未覆盖原稿。" }
            } else {
                check(!sync && expected.removalsTo(next) == removed) { "删除范围已变化，请重新核对所选条目。" }
            }
            if (expected == next && (meta == null || meta == shelfData.meta(next.id))) return
            if (expected != next) {
                val suffix = when {
                    sync -> "before-sync"
                    removed.isNotEmpty() -> "before-delete"
                    else -> "previous"
                }
                atomicWrite(backups.resolve("${next.id}.$suffix.json"), Files.readAllBytes(path))
            }
        }
        shelfData.recordSave(next, expected, meta, sync, revision) {
            if (expected != next) atomicWrite(path, json.encodeToString(next).toByteArray())
        }
        revisions[next.id] = next
    }

    /** A restored JSON must match the archived version byte for byte. Never match on a title. */
    internal fun restoredMeta(id: String): ShelfMeta? {
        val original = file(id)
        val prefix = "$id.deleted-"
        return try {
            val candidates = Files.newDirectoryStream(backups, "$prefix*.shelf").use { files ->
                files.filter { Files.isRegularFile(it, java.nio.file.LinkOption.NOFOLLOW_LINKS) }
                    .sortedByDescending { Files.getLastModifiedTime(it) }
            }
            for (notes in candidates) {
                val stem = notes.fileName.toString().removeSuffix(".shelf")
                val archived = notes.resolveSibling("$stem.json")
                if (Files.isRegularFile(archived, java.nio.file.LinkOption.NOFOLLOW_LINKS) &&
                    Files.mismatch(original, archived) == -1L) {
                    return json.decodeFromString<ShelfMeta>(Files.readString(notes))
                }
            }
            null
        } catch (_: Exception) {
            unreadable += "$id 的本机书架备份"
            null
        }
    }

    /** Preflight every selection first. Each move preserves the original bytes under a unique recovery name. */
    @Synchronized internal fun archiveBooks(targets: List<BookDraft>) {
        requireOpen()
        val ids = targets.mapTo(hashSetOf()) { it.id }
        require(ids.size == targets.size && ids.isNotEmpty()) { "请重新选择书籍。" }
        targets.forEach(::verifyOriginal)
        val moved = linkedMapOf<String, Path>()
        val sidecars = linkedMapOf<String, Path>()
        try {
            for (book in targets) {
                val stem = "${requireId(book.id)}.deleted-${newId()}"
                val backup = backups.resolve("$stem.json")
                val notes = backups.resolve("$stem.shelf")
                atomicWrite(notes, json.encodeToString(shelfData.meta(book.id)).toByteArray())
                sidecars[book.id] = notes
                Files.move(file(book.id), backup)
                moved[book.id] = backup
            }
            shelfData.update { it.copy(books = it.books - ids) }
            revisions.keys.removeAll(ids)
        } catch (error: Exception) {
            var failed = 0
            for ((id, notes) in sidecars) {
                val backup = moved[id]
                if (backup != null) try { Files.move(backup, file(id)) } catch (rollback: Exception) {
                    error.addSuppressed(rollback)
                    revisions.remove(id)
                    failed++
                    continue // The draft is still in backups. Keep its matching notes there too.
                }
                try { Files.deleteIfExists(notes) } catch (cleanup: Exception) { error.addSuppressed(cleanup) }
            }
            if (failed > 0) throw IllegalStateException("删除中断，$failed 本书未能移回书架，原稿保留在 backups 中。", error)
            throw error
        }
    }

    @Synchronized override fun close() = lock.close()
}
