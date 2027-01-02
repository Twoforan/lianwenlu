package com.lianwenqi.app.data

import androidx.room.withTransaction
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.BookGroup
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.Volume
import com.lianwenqi.app.util.ParsedTxt
import com.lianwenqi.app.util.TextTool
import com.lianwenqi.app.util.buildTitle
import com.lianwenqi.app.util.nextTitleIndex
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class SortMode { TIME, NAME }

/**
 * 单章正文可整章读入内存的上限（字）。
 * 超过该值的一行会超出 SQLite CursorWindow（2MB）上限，直接读取会抛 SQLiteBlobTooBigException；
 * 列表 / 阅读 / 查找走截断查询，编辑页遇到超限章节会提示而不是闪退。
 */
const val MAX_CHAPTER_CONTENT_CHARS = 200_000

/** 书籍列表所需的聚合信息 */
data class BookSummary(
    val book: Book,
    val wordCount: Int,
    val chapterCount: Int
)

/**
 * 书籍领域：书籍、分卷、章节、书籍分组。
 *
 * [beforeDeleteBook] / [beforeDeleteVolume] 由 AppContainer 注入压缩任务协调器：
 * 删除前先安全取消在途任务；即使没有注入，下面的事务也会直接清理任务表，
 * 不会留下指向已删书 / 卷的孤儿任务。
 */
class BookRepository(
    private val db: AppDatabase,
    private val beforeDeleteBook: suspend (Long) -> Unit = {},
    private val beforeDeleteVolume: suspend (Long, Long) -> Unit = { _, _ -> }
) {
    private val bookDao = db.bookDao()
    private val volumeDao = db.volumeDao()
    private val chapterDao = db.chapterDao()
    private val outlineDao = db.outlineDao()
    private val outlineVersions = OutlineVersionRepository(db)
    private val groupDao = db.bookGroupDao()
    private val styleProfileDao = db.styleProfileDao()
    // 删除章节 / 书籍 / 合并章节时需要同步清理其长期记忆向量块，避免已删内容仍被检索召回
    private val memoryChunkDao = db.memoryChunkDao()
    // 整卷梗概独立于章节存储，删书 / 删卷时必须显式级联清理
    private val volumeSummaryDao = db.volumeSummaryDao()
    // 压缩任务与批次同样独立存储，删除书 / 卷时必须级联清理
    private val volumeCompressionDao = db.volumeCompressionDao()

    // ---------------- 书架 ----------------

    fun observeBooks(mode: SortMode, asc: Boolean): Flow<List<Book>> = when (mode) {
        SortMode.TIME -> if (asc) bookDao.observeByTimeAsc() else bookDao.observeByTimeDesc()
        SortMode.NAME -> if (asc) bookDao.observeByNameAsc() else bookDao.observeByNameDesc()
    }

    fun observeBookSummaries(mode: SortMode, asc: Boolean): Flow<List<BookSummary>> =
        observeBooks(mode, asc).map { books ->
            books.map { b ->
                // 书架统计只读正文前 20 万字，超长章节不会让整个书架加载崩溃
                val chapters = chapterDao.getValidPreviewByBook(b.id)
                BookSummary(
                    book = b,
                    wordCount = chapters.sumOf { TextTool.countWords(it.content) },
                    chapterCount = chapters.size
                )
            }
        }

    fun observeBook(id: Long): Flow<Book?> = bookDao.observeById(id)

    suspend fun getBook(id: Long): Book? = bookDao.getById(id)

    suspend fun allBooks(): List<Book> = bookDao.getAll()

    private suspend fun requireAiModel(aiModelId: Long) {
        if (aiModelId != 0L) {
            requireNotNull(db.aiModelDao().getById(aiModelId)) {
                "所选 AI 模型已不存在，请重新选择或改为「不绑定」"
            }
        }
    }

    /**
     * 新建书籍：同时创建首卷与首章。[styleId] 为 0 表示不绑定文风档案。
     * 绑定非 0 档案时在同一事务内校验档案存在，避免写入悬空引用。
     */
    suspend fun createBook(
        title: String,
        intro: String,
        coverPath: String?,
        coverColor: Int,
        volumePrefix: String,
        chapterPrefix: String,
        groupId: Long? = null,
        styleId: Long = 0,
        coverGlyph: String? = null,
        coverEnglish: String = "LIANWENLU",
        coverTitleMode: Int = 0,
        aiModelId: Long = 0
    ): Long = db.withTransaction {
        requireAiModel(aiModelId)
        if (styleId != 0L) {
            requireNotNull(styleProfileDao.getById(styleId)) { "文风档案不存在：$styleId" }
        }
        val bookId = bookDao.insert(
            Book(
                title = title,
                intro = intro,
                coverPath = coverPath,
                coverColor = coverColor,
                volumePrefix = volumePrefix,
                chapterPrefix = chapterPrefix,
                groupId = groupId,
                styleId = styleId,
                coverGlyph = coverGlyph,
                coverEnglish = coverEnglish,
                coverTitleMode = coverTitleMode,
                aiModelId = aiModelId
            )
        )
        val volumeId = volumeDao.insert(
            Volume(bookId = bookId, title = buildTitle(volumePrefix, 1), sortOrder = 0)
        )
        val chapterId = chapterDao.insert(
            Chapter(
                bookId = bookId,
                volumeId = volumeId,
                title = buildTitle(chapterPrefix, 1),
                sortOrder = 0
            )
        )
        bookDao.touch(bookId, System.currentTimeMillis(), chapterId, buildTitle(chapterPrefix, 1))
        db.outlineVersionDao().registerBook(OutlineVersionStart(bookId))
        bookId
    }

    /** 导入已预览的卷章，和普通新书一样登记大纲版本，不额外创建空白首章。 */
    suspend fun importTxtBook(
        parsed: ParsedTxt,
        intro: String,
        coverColor: Int,
        groupId: Long?
    ): Long = db.withTransaction {
        require(parsed.chapterCount > 0) { "没有可导入的章节" }
        val bookId = bookDao.insert(
            Book(title = parsed.suggestedTitle, intro = intro, coverColor = coverColor, groupId = groupId)
        )
        var chapterOrder = 0
        parsed.volumes.forEachIndexed { volumeIndex, volume ->
            val volumeId = volumeDao.insert(
                Volume(bookId = bookId, title = volume.title, sortOrder = volumeIndex)
            )
            volume.chapters.forEach { chapter ->
                require(chapter.content.length <= MAX_CHAPTER_CONTENT_CHARS) {
                    "「${chapter.title}」超过单章 ${MAX_CHAPTER_CONTENT_CHARS} 字符上限，请调整分章后重试"
                }
                val chapterId = chapterDao.insert(
                    Chapter(
                        bookId = bookId, volumeId = volumeId, title = chapter.title,
                        content = chapter.content, sortOrder = chapterOrder
                    )
                )
                if (chapterOrder == 0) {
                    bookDao.touch(bookId, System.currentTimeMillis(), chapterId, chapter.title)
                }
                chapterOrder++
            }
        }
        db.outlineVersionDao().registerBook(OutlineVersionStart(bookId))
        bookId
    }

    suspend fun deleteBook(bookId: Long) {
        beforeDeleteBook(bookId)
        db.withTransaction {
            chapterDao.getByBook(bookId).forEach { chapterDao.deleteById(it.id) }
            volumeDao.getByBook(bookId).forEach { volumeDao.deleteById(it.id) }
            outlineDao.deleteByBook(bookId)
            // 长期记忆向量块按书籍清理，防止删书后仍被检索召回
            memoryChunkDao.deleteByBook(bookId)
            // 卷梗概（含候选与归档）随书删除，避免留下指向已删卷的孤儿记录
            volumeSummaryDao.deleteByBook(bookId)
            // 压缩任务与批次随书清理（在途任务已在事务前由协调器取消）
            volumeCompressionDao.deleteBatchesByBook(bookId)
            volumeCompressionDao.deleteSessionsByBook(bookId)
            bookDao.deleteById(bookId)
        }
    }

    /**
     * 「复制本书」：按勾选复制大纲 / 所有梗概（章节梗概 + 卷梗概）/ 所有章节正文。
     * 新书标题自动加序号，从（1）开始取第一个未被占用的；文风绑定随书籍配置一并保留
     * （引用原档案 id，不复制档案本身）。未勾选梗概与正文时新书保持「默认首卷首章」的空白结构。
     * [outlineVersionId] 为空时沿用当前大纲。选分卷版本并保留剧情时，只能带入该版本记录的卷章，
     * 正文和梗概读现有内容。副本以所选大纲为自己的原始大纲，不继承原书历史。
     * 返回新书 id（原书不存在时返回 0）。
     */
    suspend fun copyBook(
        sourceBookId: Long,
        copyOutline: Boolean,
        copySummaries: Boolean,
        copyContent: Boolean,
        outlineVersionId: Long? = null
    ): Long = db.withTransaction {
        val src = bookDao.getById(sourceBookId) ?: return@withTransaction 0L
        require(copyOutline || outlineVersionId == null) { "请选择要复制的大纲" }
        // 和复制同一事务内确认归属及版本，删除后不可悄悄回落到当前大纲或整书。
        val version = outlineVersionId?.let {
            requireNotNull(db.outlineVersionDao().get(sourceBookId, it)) { "所选大纲版本已不存在，请重新选择" }
        }
        val snapshot = when {
            !copyOutline -> null
            version != null -> outlineVersions.load(sourceBookId, version.id)
            else -> outlineVersions.snapshot(sourceBookId)
        }
        val throughVolume = version?.takeUnless { it.isOriginal }?.volumeId
        val branch = throughVolume != null
        require(!branch || copyContent == copySummaries) { "按卷续写需同时复制正文和梗概" }
        // 去掉原标题末尾已有的（n）作为基准名，避免复制副本时叠加成「书名（1）（1）」
        val base = src.title.replace(Regex("（\\d+）$"), "")
        val existing = bookDao.getAll().map { it.title }.toSet()
        var index = 1
        while ("$base（$index）" in existing) index++
        val now = System.currentTimeMillis()
        val newId = bookDao.insert(
            Book(
                title = "$base（$index）",
                intro = src.intro,
                coverPath = src.coverPath,
                coverColor = src.coverColor,
                volumePrefix = src.volumePrefix,
                chapterPrefix = src.chapterPrefix,
                groupId = src.groupId,
                styleId = src.styleId,
                coverGlyph = src.coverGlyph,
                coverEnglish = src.coverEnglish,
                coverTitleMode = src.coverTitleMode,
                aiModelId = src.aiModelId.takeIf { db.aiModelDao().getById(it) != null } ?: 0,
                createdAt = now,
                updatedAt = now
            )
        )
        // 旧卷 / 旧章节 id → 新 id：卷梗概的参与章节需要按映射重新指向新章节
        val volumeMap = mutableMapOf<Long, Long>()
        val chapterMap = mutableMapOf<Long, Long>()
        var firstChapterId: Long? = null
        var firstChapterTitle: String? = null
        var hasContent = false

        if (copySummaries || copyContent) {
            val scope = if (branch) requireNotNull(snapshot) else null
            if (scope != null) {
                require(throughVolume != null && throughVolume > 0L && scope.volumeIds.lastOrNull() == throughVolume) {
                    "此版本没有可用的分卷范围，请选择仅复制大纲"
                }
            }
            val volumeIds = scope?.volumeIds?.toSet()
            val srcVolumes = volumeDao.getByBook(sourceBookId).filter { volumeIds == null || it.id in volumeIds }
            require(!branch || srcVolumes.any { it.id == throughVolume }) {
                "所选分卷已删除，请选择仅复制大纲"
            }
            srcVolumes.forEach { volume ->
                volumeMap[volume.id] = volumeDao.insert(
                    Volume(bookId = newId, title = volume.title, sortOrder = volume.sortOrder)
                )
            }
            val srcChapters = if (scope == null) {
                chapterDao.getValidByBook(sourceBookId)
            } else {
                // 新增到旧卷的章、移入的后续章节、已移出范围的章都不带入。
                scope.chapterIds.distinct().mapNotNull { id ->
                    chapterDao.getById(id)?.takeIf { it.bookId == sourceBookId && it.volumeId in volumeMap }
                }.sortedWith(compareBy(Chapter::sortOrder, Chapter::id)).also {
                    require(it.isNotEmpty()) { "此版本没有可保留的章节，请选择仅复制大纲" }
                }
            }
            srcChapters.forEachIndexed { order, chapter ->
                if (copyContent && chapter.content.isNotBlank()) hasContent = true
                val newChapterId = chapterDao.insert(
                    Chapter(
                        bookId = newId,
                        volumeId = chapter.volumeId?.let { volumeMap[it] },
                        title = chapter.title,
                        summary = if (copySummaries) chapter.summary else "",
                        content = if (copyContent) chapter.content else "",
                        sortOrder = order,
                        createdAt = now,
                        updatedAt = now
                    )
                )
                chapterMap[chapter.id] = newChapterId
                if (firstChapterId == null) {
                    firstChapterId = newChapterId
                    firstChapterTitle = chapter.title
                }
            }
            // 卷梗概只复制每卷当前生效版本；归档与候选属于历史 / 未确认任务，不进入副本
            if (copySummaries) {
                val chaptersByVolume = srcChapters.groupBy { it.volumeId }
                srcVolumes.forEach { volume ->
                    val summary = volumeSummaryDao.activeByVolume(volume.id) ?: return@forEach
                    val newVolumeId = volumeMap[volume.id] ?: return@forEach
                    val sourceIds = summary.sourceChapterIdList()
                    val retained = chaptersByVolume[volume.id].orEmpty()
                    // 卷梗概是整段文字，单独裁掉来源 ID 无法删去后来章节的情节。
                    if (branch) {
                        val retainedIds = retained.mapTo(mutableSetOf()) { it.id }
                        if (sourceIds.isEmpty() || !retainedIds.containsAll(sourceIds)) return@forEach
                    }
                    val mapped = sourceIds
                        .zip(summary.sourceChapterHashList())
                        .mapNotNull { (chapterId, hash) -> chapterMap[chapterId]?.let { it to hash } }
                    volumeSummaryDao.insert(
                        summary.copy(
                            id = 0,
                            bookId = newId,
                            volumeId = newVolumeId,
                            sourceChapterIds = mapped.joinToString(",") { it.first.toString() },
                            sourceChapterHashes = mapped.joinToString(",") { it.second },
                            // 章节 id 已变化，必须按新 id 重算指纹，否则复制后会被判为「已过期」
                            sourceRevision = VolumeSourceRevision.revision(
                                summary.sourceType,
                                mapped.map { VolumeSourceRevision.Entry(it.first, it.second) }
                            ),
                            sourceChapterCount = retained.size,
                            processedChapterCount = mapped.size,
                            compressionSessionId = null,
                            isCurrent = true,
                            createdAt = now,
                            updatedAt = now
                        )
                    )
                }
            }
        }

        if (firstChapterId == null) {
            // 未复制章节（只复制大纲 / 原书没有章节）：补默认首卷首章，保证打开后有可编辑内容
            val volumeId = volumeMap.values.firstOrNull()
                ?: volumeDao.insert(
                    Volume(bookId = newId, title = buildTitle(src.volumePrefix, 1), sortOrder = 0)
                )
            val title = buildTitle(src.chapterPrefix, 1)
            firstChapterId = chapterDao.insert(
                Chapter(bookId = newId, volumeId = volumeId, title = title, sortOrder = 0)
            )
            firstChapterTitle = title
        }
        bookDao.touch(newId, now, firstChapterId, firstChapterTitle)

        val copied = snapshot?.copy(
            items = snapshot.items.map { item ->
                val row = item.copy(id = 0, bookId = newId)
                row.copy(id = outlineDao.insert(row))
            },
            volumeIds = emptyList(), chapterIds = emptyList()
        )
        if (copied != null && version == null) {
            val targets = snapshot.items.zip(copied.items).associate { (old, new) -> old.id to new.id }
            outlineDao.archived(sourceBookId).forEach { old ->
                outlineDao.insert(old.copy(id = 0, bookId = newId, archivedTo = targets[old.archivedTo] ?: 0L))
            }
        }
        if (copied != null && copied.hasContent()) {
            outlineVersions.saveOriginal(newId, copied)
        } else if (!hasContent) {
            db.outlineVersionDao().registerBook(OutlineVersionStart(newId))
        }
        if (copied != null) db.outlineVersionPrefs?.replaceOutlinePrefs(newId, copied)
        newId
    }

    /**
     * 更新书籍信息（编辑：封面 / 书名 / 简介 / 分组 / 前缀 / 文风绑定）。
     * 在同一事务内校验书籍仍存在、非 0 的 [Book.styleId] 指向的档案仍存在，避免写入悬空绑定。
     * 书籍不存在时返回 false（不写入）；档案不存在时抛 [IllegalArgumentException] 并整笔回滚。
     */
    suspend fun updateBook(book: Book): Boolean = db.withTransaction {
        if (bookDao.getById(book.id) == null) return@withTransaction false
        requireAiModel(book.aiModelId)
        if (book.styleId != 0L) {
            requireNotNull(styleProfileDao.getById(book.styleId)) { "文风档案不存在：${book.styleId}" }
        }
        bookDao.update(book.copy(updatedAt = System.currentTimeMillis()))
        true
    }

    suspend fun setPinned(bookId: Long, pinned: Boolean) = bookDao.setPinned(bookId, pinned)

    suspend fun moveToGroup(bookId: Long, groupId: Long?) = bookDao.setGroup(bookId, groupId)

    suspend fun touchBook(bookId: Long, chapterId: Long?, chapterTitle: String?) =
        bookDao.touch(bookId, System.currentTimeMillis(), chapterId, chapterTitle)

    fun observeGroups() = groupDao.observeAll()
    suspend fun createGroup(name: String) = groupDao.insert(BookGroup(name = name))
    suspend fun deleteGroup(id: Long) = db.withTransaction {
        bookDao.clearGroup(id)
        groupDao.delete(BookGroup(id = id, name = ""))
    }

    // ---------------- 分卷 / 章节 ----------------

    fun observeVolumes(bookId: Long): Flow<List<Volume>> = volumeDao.observeByBook(bookId)

    /**
     * 有效章节：行存在且 volumeId 为空或指向同一本书的现存分卷。
     * 目录、阅读器、搜索、向量化进度、记忆检索候选池与备份导出统一使用这一口径，
     * 历史遗留的孤儿章节（volumeId 指向已删分卷）在这里被排除。
     */
    fun observeChapters(bookId: Long): Flow<List<Chapter>> = chapterDao.observeValidByBook(bookId)

    suspend fun getChapters(bookId: Long): List<Chapter> = chapterDao.getValidByBook(bookId)

    suspend fun getVolumes(bookId: Long): List<Volume> = volumeDao.getByBook(bookId)

    fun observeChapter(id: Long): Flow<Chapter?> = chapterDao.observeById(id)

    suspend fun getChapter(id: Long): Chapter? = chapterDao.getById(id)

    /** 章节正文长度（不读正文本身），用于判断能否整章载入编辑器 */
    suspend fun chapterContentLength(id: Long): Int = chapterDao.contentLength(id) ?: 0

    suspend fun createVolume(bookId: Long, prefix: String? = null): Long {
        val book = bookDao.getById(bookId)
        val volumes = volumeDao.getByBook(bookId)
        val template = prefix ?: book?.volumePrefix ?: "第%n卷"
        val index = nextTitleIndex(template, volumes.map { it.title })
        return volumeDao.insert(
            Volume(bookId = bookId, title = buildTitle(template, index), sortOrder = volumes.size)
        )
    }

    /** 以指定标题新建分卷（章节梗概导入时按 AI 给的分卷名建卷） */
    suspend fun createVolumeWithTitle(bookId: Long, title: String): Long {
        val volumes = volumeDao.getByBook(bookId)
        return volumeDao.insert(
            Volume(bookId = bookId, title = title, sortOrder = volumes.size)
        )
    }

    /** 新建章节。volumeId 为空时放入最后一卷 */
    suspend fun createChapter(bookId: Long, volumeId: Long? = null): Long {
        val book = bookDao.getById(bookId)
        val chapters = chapterDao.getByBook(bookId)
        val order = chapters.size
        val vid = volumeId ?: volumeDao.getByBook(bookId).lastOrNull()?.id
        val template = book?.chapterPrefix ?: "第%n章"
        // 编号按「当前分卷内」顺延：每个分卷都从第1章重新开始
        val siblings = chapters.filter { it.volumeId == vid }
        val title = buildTitle(template, nextTitleIndex(template, siblings.map { it.title }))
        val id = chapterDao.insert(
            Chapter(bookId = bookId, volumeId = vid, title = title, sortOrder = order)
        )
        touchBook(bookId, id, title)
        return id
    }

    /** 以指定标题与梗概新建章节（章节梗概导入用），追加到全书末尾 */
    suspend fun createChapterWithSummary(
        bookId: Long,
        volumeId: Long?,
        title: String,
        summary: String
    ): Long {
        val chapters = chapterDao.getByBook(bookId)
        val id = chapterDao.insert(
            Chapter(
                bookId = bookId,
                volumeId = volumeId,
                title = title,
                summary = summary,
                sortOrder = chapters.size
            )
        )
        touchBook(bookId, id, title)
        return id
    }

    suspend fun saveChapter(chapter: Chapter) = db.withTransaction {
        chapterDao.update(chapter.copy(updatedAt = System.currentTimeMillis()))
        outlineVersions.onBodySaved(chapter.id, chapter.content)
    }

    suspend fun saveChapterContent(id: Long, title: String, summary: String, content: String, cursor: Int) = db.withTransaction {
        chapterDao.saveContent(id, title, summary, content, cursor, System.currentTimeMillis())
        outlineVersions.onBodySaved(id, content)
    }

    /** F6：Agent 受控写入只改梗概，保留标题 / 正文 / 光标 */
    suspend fun updateChapterSynopsis(id: Long, summary: String) {
        chapterDao.updateSummary(id, summary, System.currentTimeMillis())
    }

    /** F6：Agent 受控写入只改正文，保留标题 / 梗概 / 光标 */
    suspend fun updateChapterContent(id: Long, content: String) = db.withTransaction {
        chapterDao.updateContent(id, content, System.currentTimeMillis())
        outlineVersions.onBodySaved(id, content)
    }

    suspend fun deleteChapter(bookId: Long, chapterId: Long) {
        chapterDao.deleteById(chapterId)
        // 同步清理该章节的全部向量块：删章节即意味着「不要了」，残留在向量库会污染后续检索
        memoryChunkDao.deleteByChapter(chapterId)
        val remaining = chapterDao.getByBook(bookId)
        remaining.forEachIndexed { i, c -> if (c.sortOrder != i) chapterDao.setOrder(c.id, i) }
    }

    /**
     * 删除分卷：连同该卷下的章节与这些章节的向量块一起级联删除，整段在同一事务内完成，
     * 不会出现「卷没了、章节还在」的孤儿状态；删除后全书章节序号归一化为连续。
     * 返回被删除的章节数（分卷不存在时返回 0）。
     */
    suspend fun deleteVolume(volumeId: Long): Int {
        val volume = volumeDao.getById(volumeId) ?: return 0
        val bookId = volume.bookId
        beforeDeleteVolume(bookId, volumeId)
        return db.withTransaction {
            val doomed = chapterDao.getByBook(bookId).filter { it.volumeId == volumeId }
            doomed.forEach { memoryChunkDao.deleteByChapter(it.id) }
            doomed.forEach { chapterDao.deleteById(it.id) }
            // 卷梗概属于该卷，随卷一起删除（候选与归档不残留）
            volumeSummaryDao.deleteByVolume(volumeId)
            // 该卷的压缩任务与批次一并清理
            volumeCompressionDao.deleteBatchesByVolume(volumeId)
            volumeCompressionDao.deleteSessionsByVolume(volumeId)
            volumeDao.deleteById(volumeId)
            normalizeChapterOrder(bookId)
            // 分卷序号同样归一化，避免目录顺序出现跳号
            volumeDao.getByBook(bookId).forEachIndexed { i, v ->
                if (v.sortOrder != i) volumeDao.setOrder(v.id, i)
            }
            doomed.size
        }
    }

    suspend fun renameVolume(volume: Volume, title: String) = volumeDao.update(volume.copy(title = title))

    /** 排序：按 sortOrder 列表重排章节 */
    suspend fun reorderChapters(orderedIds: List<Long>) {
        orderedIds.forEachIndexed { index, id -> chapterDao.setOrder(id, index) }
    }

    suspend fun reorderVolumes(ordered: List<Volume>) {
        ordered.forEachIndexed { index, v -> volumeDao.setOrder(v.id, index) }
    }

    suspend fun moveChapterToVolume(chapterId: Long, volumeId: Long?, order: Int) =
        chapterDao.moveToVolume(chapterId, volumeId, order)

    /** 批量删除章节，剩余章节序号归一化为连续 */
    suspend fun deleteChapters(bookId: Long, chapterIds: List<Long>) {
        chapterIds.forEach { chapterDao.deleteById(it) }
        // 被删章节的向量块一并清理，避免已删内容继续参与记忆检索
        chapterIds.forEach { memoryChunkDao.deleteByChapter(it) }
        normalizeChapterOrder(bookId)
    }

    /**
     * 批量把章节移动到指定分卷：被移动章节保持原有相对顺序，追加到目标分卷末尾，
     * 其余章节顺序不变。最后整体归一化 sortOrder。
     */
    suspend fun moveChaptersToVolume(bookId: Long, orderedIds: List<Long>, volumeId: Long?) {
        val all = chapterDao.getByBook(bookId)
        val idSet = orderedIds.toSet()
        val moving = orderedIds.mapNotNull { id -> all.firstOrNull { it.id == id } }
        if (moving.isEmpty()) return
        // 目标分卷内（排除即将移入的）最后一章，移入章节追加其后
        val lastInTarget = all.lastOrNull { it.volumeId == volumeId && it.id !in idSet }
        val seq = mutableListOf<Chapter>()
        all.filter { it.id !in idSet }.forEach { c ->
            seq.add(c)
            if (c.id == lastInTarget?.id) seq.addAll(moving)
        }
        if (lastInTarget == null) seq.addAll(moving)
        seq.forEachIndexed { index, c ->
            val vol = if (c.id in idSet) volumeId else c.volumeId
            chapterDao.moveToVolume(c.id, vol, index)
        }
    }

    /**
     * 把若干章节按给定顺序合并为一章：标题取第一章，正文以各章标题作为分隔；
     * 合并后删除原章节并归一化序号，返回新章节 id（无有效章节时返回 null）。
     */
    suspend fun mergeChapters(bookId: Long, orderedIds: List<Long>): Long? {
        val all = chapterDao.getByBook(bookId)
        val chosen = orderedIds.mapNotNull { id -> all.firstOrNull { it.id == id } }
        if (chosen.isEmpty()) return null
        val first = chosen.first()
        val content = buildString {
            chosen.forEach { c ->
                append(c.title).append("\n\n")
                if (c.content.isNotBlank()) append(c.content).append("\n\n")
            }
        }.trimEnd('\n')
        val mergedId = chapterDao.insert(
            Chapter(
                bookId = bookId,
                volumeId = first.volumeId,
                title = first.title,
                summary = first.summary,
                content = content,
                sortOrder = first.sortOrder
            )
        )
        chosen.forEach { chapterDao.deleteById(it.id) }
        // 合并即删除原章节：其向量块同步清理，避免残留在检索池里
        chosen.forEach { memoryChunkDao.deleteByChapter(it.id) }
        touchBook(bookId, mergedId, first.title)
        normalizeChapterOrder(bookId)
        return mergedId
    }

    /**
     * 章节序号重排：只重排 [volumeId] 所在分卷（null 表示未分卷章节）的章节标题，卷内从 1 重新编号；
     * 其他分卷的标题保持不变，最后整体归一化 sortOrder（不改变现有先后顺序）。
     */
    suspend fun renumberChapters(bookId: Long, volumeId: Long?) {
        val template = bookDao.getById(bookId)?.chapterPrefix ?: "第%n章"
        // getByBook 已按 sortOrder 排序，卷内相对顺序即当前顺序
        chapterDao.getByBook(bookId)
            .filter { it.volumeId == volumeId }
            .forEachIndexed { i, c -> chapterDao.update(c.copy(title = buildTitle(template, i + 1))) }
        normalizeChapterOrder(bookId)
    }

    /** 把整本书的章节 sortOrder 归一化为连续序号 */
    private suspend fun normalizeChapterOrder(bookId: Long) {
        chapterDao.getByBook(bookId).forEachIndexed { i, c ->
            if (c.sortOrder != i) chapterDao.setOrder(c.id, i)
        }
    }

    suspend fun searchInBook(bookId: Long, keyword: String): List<Chapter> =
        if (keyword.isBlank()) emptyList() else chapterDao.searchInBook(bookId, keyword)
}
