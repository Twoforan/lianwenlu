package com.lianwenqi.app.data

import androidx.room.withTransaction
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.app.data.entity.Volume
import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftChapter
import com.lianwenqi.sync.DraftOutline
import com.lianwenqi.sync.DraftVolume
import com.lianwenqi.sync.newId
import com.lianwenqi.sync.requireId
import kotlinx.coroutines.flow.first

data class LanSnapshot(val bookId: Long?, val draft: BookDraft?, val baseline: Map<String, String>) {
    // 仅供本次提交校验。两台电脑第一次同步时基线都为空，单凭基线无法判断对端。
    internal var desktopId: String? = null
        private set

    internal constructor(bookId: Long?, draft: BookDraft?, baseline: Map<String, String>, desktopId: String) :
        this(bookId, draft, baseline) {
        this.desktopId = desktopId
    }
}

/** 网络交互和冲突确认都在事务外。只交换书稿，配置、封面、阅读进度与本地主键留在手机。 */
class LanBookStore(private val db: AppDatabase) {
    private val sync = db.lanSyncDao()

    suspend fun snapshot(bookId: Long?, desktopId: String): LanSnapshot {
        requireId(desktopId)
        if (bookId == null) return LanSnapshot(null, null, emptyMap(), desktopId)
        return db.withTransaction {
            LanSnapshot(bookId, readLocal(bookId).draft, baseline(bookId, desktopId), desktopId)
        }
    }

    suspend fun apply(expected: LanSnapshot, desktopId: String, merged: BookDraft): Long {
        require(expected.desktopId == requireId(desktopId)) { "同步的电脑已改变，请重新连接并预览" }
        val draft = merged.validated().canonical()
        require(draft.title != ManualSeeder.TITLE) { "内置说明书的书名由应用保留，请换一个书名" }
        val fingerprints = draft.fingerprints()
        val retained = expected.baseline.filterKeys { it.startsWith("meta:") }
        return db.withTransaction {
            val local = expected.bookId?.let { readLocal(it) }
            val previous = expected.bookId?.let { baseline(it, desktopId) }.orEmpty()
            check(expected.draft == local?.draft && expected.baseline == previous) {
                "预览后手机书稿或同步记录已改变，请重新同步"
            }
            if (local == null) {
                require(!sync.containsAny(listOf(draft.id))) { "手机已有此书，请选择对应的书籍同步" }
            } else {
                require(draft.containsAllOf(local.draft)) { "书稿不匹配或缺少手机上的条目，请重新预览" }
            }
            // 只允许当前书稿内已有的同类 UUID 指向旧行。新增 UUID 也不能属于别的书或隐藏的孤儿章节。
            val additions = fingerprints.keys.filterNot { local?.owns(it) == true }
            require(additions.chunked(900).none { sync.containsAny(it) }) { "同步标识与其他书稿冲突，请重新选择书籍" }

            val bookId = if (local?.draft == draft) local.book.id else writeDraft(local, draft)
            if (previous != fingerprints + retained) {
                sync.clearBaseline(bookId, desktopId)
                sync.insertBaseline((fingerprints + retained).map { (id, hash) -> LanBaseline(bookId, desktopId, id, hash) })
            }
            bookId
        }
    }

    private suspend fun baseline(bookId: Long, desktopId: String): Map<String, String> =
        sync.baseline(bookId, desktopId).associate { it.syncId to it.fingerprint }

    private data class LocalBook(
        val book: Book,
        val draft: BookDraft,
        val volumes: Map<String, Volume>,
        val chapters: Map<String, Chapter>,
        val outlines: Map<String, OutlineItem>
    ) {
        fun owns(id: String) = id == draft.id || id in volumes || id in chapters || id in outlines
    }

    private suspend fun readLocal(bookId: Long): LocalBook {
        // v1 同步协议会补回缺失行，不允许把归档副本重新当作有效条目。
        check(db.outlineDao().archived(bookId).isEmpty()) {
            "本书有计划模式归档的大纲，当前同步协议不支持回收站。请先恢复归档或撤销相应更新。"
        }
        val book = checkNotNull(db.bookDao().getById(bookId)) { "手机上的书籍已不存在，请重新选择" }
        require(book.title != ManualSeeder.TITLE && book.id != db.manualBookId.first()) { "内置说明书不参与同步" }
        sync.pruneDeletedItems(bookId)
        val ids = sync.identities(bookId).associateBy { it.kind to it.localId }
        val added = mutableListOf<LanIdentity>()
        fun uuid(kind: String, id: Long) = ids[kind to id]?.syncId ?: newId().also {
            added += LanIdentity(it, bookId, kind, id)
        }

        val volumes = db.volumeDao().getByBook(bookId).associateBy { uuid("volume", it.id) }
        val volumeIds = volumes.entries.associate { (key, volume) -> volume.id to key }
        val chapters = db.chapterDao().getValidByBook(bookId).associateBy { uuid("chapter", it.id) }
        val outlines = db.outlineDao().getByBook(bookId).associateBy { uuid("outline", it.id) }
        val draft = BookDraft(
            id = uuid("book", bookId), title = book.title, intro = book.intro,
            volumePrefix = book.volumePrefix, chapterPrefix = book.chapterPrefix,
            volumes = volumes.map { (id, v) -> DraftVolume(id, v.title, v.sortOrder) },
            chapters = chapters.map { (id, c) ->
                DraftChapter(id, c.volumeId?.let { volumeIds.getValue(it) }, c.title, c.summary, c.content, c.sortOrder)
            },
            outlines = outlines.map { (id, o) ->
                DraftOutline(id, o.category, o.tag, o.title, o.content, o.sortOrder, o.updatable, o.pinned)
            }
        ).validated().canonical()
        if (added.isNotEmpty()) sync.insertIdentities(added)
        return LocalBook(book, draft, volumes, chapters, outlines)
    }

    private suspend fun writeDraft(local: LocalBook?, draft: BookDraft): Long {
        val now = System.currentTimeMillis()
        val added = mutableListOf<LanIdentity>()
        val book = (local?.book ?: Book(title = draft.title)).copy(
            title = draft.title, intro = draft.intro, volumePrefix = draft.volumePrefix,
            chapterPrefix = draft.chapterPrefix, updatedAt = now
        )
        val bookId = local?.book?.id ?: db.bookDao().insert(book).also {
            added += LanIdentity(draft.id, it, "book", it)
        }
        val volumes = draft.volumes.associate { v ->
            val old = local?.volumes?.get(v.id)
            val row = (old ?: Volume(bookId = bookId, title = v.title)).copy(title = v.title, sortOrder = v.order)
            val id = if (old == null) {
                db.volumeDao().insert(row).also { added += LanIdentity(v.id, bookId, "volume", it) }
            } else {
                if (row != old) db.volumeDao().update(row)
                old.id
            }
            v.id to id
        }
        val chapterTitles = draft.chapters.associate { c ->
            val old = local?.chapters?.get(c.id)
            val row = (old ?: Chapter(bookId = bookId, title = c.title)).copy(
                volumeId = c.volumeId?.let { volumes.getValue(it) }, title = c.title,
                summary = c.summary, content = c.content, sortOrder = c.order,
                lastCursor = (old?.lastCursor ?: 0).coerceIn(0, c.content.length)
            )
            val id = if (old == null) {
                db.chapterDao().insert(row).also { added += LanIdentity(c.id, bookId, "chapter", it) }
            } else {
                if (row != old) {
                    db.chapterDao().update(row.copy(updatedAt = now))
                    if (row.content != old.content || row.volumeId != old.volumeId) {
                        db.memoryChunkDao().deleteByChapter(old.id)
                    }
                }
                old.id
            }
            id to c.title
        }
        // BookDetailViewModel 观察 outline_item 的分类集合，自动补齐自定义分类并保留本地字段模板。
        for (o in draft.outlines) {
            val old = local?.outlines?.get(o.id)
            val row = (old ?: OutlineItem(bookId = bookId, title = o.title)).copy(
                category = o.category, tag = o.tag, title = o.title, content = o.content,
                sortOrder = o.order, updatable = o.updatable, pinned = o.pinned
            )
            if (old == null) {
                added += LanIdentity(o.id, bookId, "outline", db.outlineDao().insert(row))
            } else if (row != old) {
                db.outlineDao().update(row.copy(updatedAt = now))
            }
        }
        val last = book.lastChapterId?.takeIf { it in chapterTitles } ?: chapterTitles.keys.firstOrNull()
        db.bookDao().update(book.copy(id = bookId, lastChapterId = last, lastChapterTitle = last?.let { chapterTitles[it] }))
        if (added.isNotEmpty()) sync.insertIdentities(added)
        return bookId
    }
}
