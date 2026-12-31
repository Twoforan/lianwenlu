package com.lianwenqi.app.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.BookGroup
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.ChatMessage
import com.lianwenqi.app.data.entity.ChatSession
import com.lianwenqi.app.data.entity.MemoryChunk
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.app.data.entity.Prompt
import com.lianwenqi.app.data.entity.PromptType
import com.lianwenqi.app.data.entity.Provider
import com.lianwenqi.app.data.entity.ProviderKey
import com.lianwenqi.app.data.entity.StyleProfile
import com.lianwenqi.app.data.entity.Volume
import kotlinx.coroutines.flow.Flow

@Dao
interface BookGroupDao {
    @Query("SELECT * FROM book_group ORDER BY sortOrder ASC, id ASC")
    fun observeAll(): Flow<List<BookGroup>>

    @Query("SELECT * FROM book_group ORDER BY sortOrder ASC, id ASC")
    suspend fun getAll(): List<BookGroup>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(group: BookGroup): Long

    @Update
    suspend fun update(group: BookGroup)

    @Delete
    suspend fun delete(group: BookGroup)
}

@Dao
interface BookDao {
    /** 置顶优先，之后按修改时间倒序 */
    @Query("SELECT * FROM book ORDER BY pinned DESC, updatedAt DESC")
    fun observeByTimeDesc(): Flow<List<Book>>

    @Query("SELECT * FROM book ORDER BY pinned DESC, updatedAt ASC")
    fun observeByTimeAsc(): Flow<List<Book>>

    @Query("SELECT * FROM book ORDER BY pinned DESC, title ASC")
    fun observeByNameAsc(): Flow<List<Book>>

    @Query("SELECT * FROM book ORDER BY pinned DESC, title DESC")
    fun observeByNameDesc(): Flow<List<Book>>

    @Query("SELECT * FROM book WHERE id = :id")
    fun observeById(id: Long): Flow<Book?>

    @Query("SELECT * FROM book WHERE id = :id")
    suspend fun getById(id: Long): Book?

    /** 按书名精确匹配（内置说明书更新时，用于在丢失记录后重新找回这本书） */
    @Query("SELECT * FROM book WHERE title = :title LIMIT 1")
    suspend fun findByTitle(title: String): Book?

    @Query("SELECT * FROM book ORDER BY pinned DESC, updatedAt DESC")
    suspend fun getAll(): List<Book>

    @Insert
    suspend fun insert(book: Book): Long

    @Update
    suspend fun update(book: Book)

    @Query("UPDATE book SET pinned = :pinned WHERE id = :id")
    suspend fun setPinned(id: Long, pinned: Boolean)

    @Query("UPDATE book SET groupId = :groupId WHERE id = :id")
    suspend fun setGroup(id: Long, groupId: Long?)

    @Query("UPDATE book SET groupId = NULL WHERE groupId = :groupId")
    suspend fun clearGroup(groupId: Long)

    @Query("UPDATE book SET updatedAt = :time, lastChapterId = :chapterId, lastChapterTitle = :chapterTitle WHERE id = :id")
    suspend fun touch(id: Long, time: Long, chapterId: Long?, chapterTitle: String?)

    @Query("DELETE FROM book WHERE id = :id")
    suspend fun deleteById(id: Long)

    /** 书籍的文风绑定；0 表示解绑 */
    @Query("UPDATE book SET styleId = :styleId WHERE id = :id")
    suspend fun setStyle(id: Long, styleId: Long)

    /** 删除文风档案前，批量解绑所有引用它的书籍，避免留下无效绑定 */
    @Query("UPDATE book SET styleId = 0 WHERE styleId = :styleId")
    suspend fun clearStyle(styleId: Long)

    /** 删除 AI 模型时解除书籍绑定，避免留下无效模型引用 */
    @Query("UPDATE book SET aiModelId = 0 WHERE aiModelId = :modelId")
    suspend fun clearAiModel(modelId: Long)

    /** 绑定该文风档案的书籍数量 */
    @Query("SELECT COUNT(*) FROM book WHERE styleId = :styleId")
    suspend fun countByStyle(styleId: Long): Int
}

/** 文风档案的读写 */
@Dao
interface StyleProfileDao {
    @Query("SELECT * FROM style_profile ORDER BY updatedAt DESC, id DESC")
    fun observeAll(): Flow<List<StyleProfile>>

    @Query("SELECT * FROM style_profile ORDER BY updatedAt DESC, id DESC")
    suspend fun getAll(): List<StyleProfile>

    @Query("SELECT * FROM style_profile WHERE id = :id")
    suspend fun getById(id: Long): StyleProfile?

    /** 备份恢复时按名称复用同名档案 */
    @Query("SELECT * FROM style_profile WHERE name = :name LIMIT 1")
    suspend fun findByName(name: String): StyleProfile?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(profile: StyleProfile): Long

    @Update
    suspend fun update(profile: StyleProfile)

    @Query("DELETE FROM style_profile WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface VolumeDao {
    @Query("SELECT * FROM volume WHERE bookId = :bookId ORDER BY sortOrder ASC, id ASC")
    fun observeByBook(bookId: Long): Flow<List<Volume>>

    @Query("SELECT * FROM volume WHERE bookId = :bookId ORDER BY sortOrder ASC, id ASC")
    suspend fun getByBook(bookId: Long): List<Volume>

    @Query("SELECT * FROM volume WHERE id = :id")
    suspend fun getById(id: Long): Volume?

    @Insert
    suspend fun insert(volume: Volume): Long

    @Update
    suspend fun update(volume: Volume)

    @Query("UPDATE volume SET sortOrder = :order WHERE id = :id")
    suspend fun setOrder(id: Long, order: Int)

    @Query("DELETE FROM volume WHERE id = :id")
    suspend fun deleteById(id: Long)

    /** 清空某本书的全部分卷（数据恢复时整本覆盖用） */
    @Query("DELETE FROM volume WHERE bookId = :bookId")
    suspend fun deleteByBook(bookId: Long)
}

@Dao
interface ChapterDao {
    @Query("SELECT * FROM chapter WHERE bookId = :bookId ORDER BY sortOrder ASC, id ASC")
    fun observeByBook(bookId: Long): Flow<List<Chapter>>

    @Query("SELECT * FROM chapter WHERE bookId = :bookId ORDER BY sortOrder ASC, id ASC")
    suspend fun getByBook(bookId: Long): List<Chapter>

    /**
     * 有效章节：行存在，且 [Chapter.volumeId] 为空（未分卷）或指向同一本书的现存分卷。
     * 旧版本删除分卷只删了 volume 行，会留下 volumeId 悬空的孤儿章节；所有面向用户的读取
     * （目录、阅读、搜索、向量化、记忆检索、备份导出）都必须走这里，避免各写各的过滤条件。
     *
     * 列表 / 阅读用的查询把正文限制在前 200000 字：单行超过 SQLite CursorWindow（2MB）
     * 会让整个查询抛 SQLiteBlobTooBigException 直接闪退，用户在目录 / 翻页时就会崩溃。
     * 正文超限时追加截断提示；需要完整正文的路径（编辑、备份导出、向量化、整卷梗概）
     * 仍走 [getByBook] / [getValidByBook] / [getById]，避免写回时丢内容。
     */
    @Query(
        "SELECT c.id, c.bookId, c.volumeId, c.title, c.summary, " +
            "CASE WHEN length(c.content) > 200000 THEN substr(c.content, 1, 200000) " +
            "|| char(10) || char(10) || '……（本章正文过长，此处仅显示前 20 万字）' " +
            "ELSE c.content END AS content, " +
            "c.lastCursor, c.sortOrder, c.createdAt, c.updatedAt " +
            "FROM chapter c LEFT JOIN volume v ON v.id = c.volumeId " +
            "WHERE c.bookId = :bookId AND (c.volumeId IS NULL OR (v.id IS NOT NULL AND v.bookId = c.bookId)) " +
            "ORDER BY c.sortOrder ASC, c.id ASC"
    )
    fun observeValidByBook(bookId: Long): Flow<List<Chapter>>

    /**
     * 与 [observeValidByBook] 同样的截断口径，供书架统计字数等只读场景使用，
     * 避免因为某一章体积过大导致整个书架加载失败。
     */
    @Query(
        "SELECT c.id, c.bookId, c.volumeId, c.title, c.summary, " +
            "CASE WHEN length(c.content) > 200000 THEN substr(c.content, 1, 200000) " +
            "|| char(10) || char(10) || '……（本章正文过长，此处仅显示前 20 万字）' " +
            "ELSE c.content END AS content, " +
            "c.lastCursor, c.sortOrder, c.createdAt, c.updatedAt " +
            "FROM chapter c LEFT JOIN volume v ON v.id = c.volumeId " +
            "WHERE c.bookId = :bookId AND (c.volumeId IS NULL OR (v.id IS NOT NULL AND v.bookId = c.bookId)) " +
            "ORDER BY c.sortOrder ASC, c.id ASC"
    )
    suspend fun getValidPreviewByBook(bookId: Long): List<Chapter>

    /** 有效章节的可挂起版本，口径与 [observeValidByBook] 一致，但返回完整正文（编辑、导出、向量化用） */
    @Query(
        "SELECT c.* FROM chapter c LEFT JOIN volume v ON v.id = c.volumeId " +
            "WHERE c.bookId = :bookId AND (c.volumeId IS NULL OR (v.id IS NOT NULL AND v.bookId = c.bookId)) " +
            "ORDER BY c.sortOrder ASC, c.id ASC"
    )
    suspend fun getValidByBook(bookId: Long): List<Chapter>

    /**
     * 某分卷内的有效章节（口径与 [getValidByBook] 一致：分卷必须存在且同属该书）。
     * 整卷梗概的输入章节、章节总数与过期检测都以这里为准。
     */
    @Query(
        "SELECT c.* FROM chapter c LEFT JOIN volume v ON v.id = c.volumeId " +
            "WHERE c.bookId = :bookId AND c.volumeId = :volumeId AND v.id IS NOT NULL AND v.bookId = c.bookId " +
            "ORDER BY c.sortOrder ASC, c.id ASC"
    )
    suspend fun getValidByVolume(bookId: Long, volumeId: Long): List<Chapter>

    /** 有效章节 id 集合，供记忆检索 / 向量化等只需要 id 的场景复用同一口径 */
    @Query(
        "SELECT c.id FROM chapter c LEFT JOIN volume v ON v.id = c.volumeId " +
            "WHERE c.bookId = :bookId AND (c.volumeId IS NULL OR (v.id IS NOT NULL AND v.bookId = c.bookId))"
    )
    suspend fun validIdsByBook(bookId: Long): List<Long>

    @Query("SELECT * FROM chapter WHERE id = :id")
    fun observeById(id: Long): Flow<Chapter?>

    @Query("SELECT * FROM chapter WHERE id = :id")
    suspend fun getById(id: Long): Chapter?

    @Query("SELECT COUNT(*) FROM chapter WHERE bookId = :bookId")
    suspend fun countByBook(bookId: Long): Int

    @Query("SELECT COUNT(*) FROM chapter WHERE bookId = :bookId")
    fun observeCountByBook(bookId: Long): Flow<Int>

    @Insert
    suspend fun insert(chapter: Chapter): Long

    @Update
    suspend fun update(chapter: Chapter)

    @Query("UPDATE chapter SET title = :title, summary = :summary, content = :content, lastCursor = :cursor, updatedAt = :time WHERE id = :id")
    suspend fun saveContent(id: Long, title: String, summary: String, content: String, cursor: Int, time: Long)

    /** F6：只更新梗概，保留标题 / 正文 / 光标，避免为写入梗概加载整章正文 */
    @Query("UPDATE chapter SET summary = :summary, updatedAt = :time WHERE id = :id")
    suspend fun updateSummary(id: Long, summary: String, time: Long)

    /** F6：只更新正文，保留标题 / 梗概 / 光标 */
    @Query("UPDATE chapter SET content = :content, updatedAt = :time WHERE id = :id")
    suspend fun updateContent(id: Long, content: String, time: Long)

    @Query("UPDATE chapter SET sortOrder = :order WHERE id = :id")
    suspend fun setOrder(id: Long, order: Int)

    @Query("UPDATE chapter SET volumeId = :volumeId, sortOrder = :order WHERE id = :id")
    suspend fun moveToVolume(id: Long, volumeId: Long?, order: Int)

    @Query("SELECT length(content) FROM chapter WHERE id = :id")
    suspend fun contentLength(id: Long): Int?

    @Query("DELETE FROM chapter WHERE id = :id")
    suspend fun deleteById(id: Long)

    /** 清空某本书的全部章节（内置说明书按版本更新时整章替换用） */
    @Query("DELETE FROM chapter WHERE bookId = :bookId")
    suspend fun deleteByBook(bookId: Long)

    /**
     * 全书查找：匹配仍基于完整正文，但返回的正文同样截断到前 200000 字，
     * 避免命中超长章节时整次查询因单行超过 CursorWindow 而崩溃。
     */
    @Query(
        "SELECT c.id, c.bookId, c.volumeId, c.title, c.summary, " +
            "CASE WHEN length(c.content) > 200000 THEN substr(c.content, 1, 200000) " +
            "|| char(10) || char(10) || '……（本章正文过长，此处仅显示前 20 万字）' " +
            "ELSE c.content END AS content, " +
            "c.lastCursor, c.sortOrder, c.createdAt, c.updatedAt " +
            "FROM chapter c LEFT JOIN volume v ON v.id = c.volumeId " +
            "WHERE c.bookId = :bookId AND (c.volumeId IS NULL OR (v.id IS NOT NULL AND v.bookId = c.bookId)) AND " +
            "(c.title LIKE '%' || :keyword || '%' OR c.summary LIKE '%' || :keyword || '%' OR c.content LIKE '%' || :keyword || '%') " +
            "ORDER BY c.sortOrder ASC, c.id ASC"
    )
    suspend fun searchInBook(bookId: Long, keyword: String): List<Chapter>
}

@Dao
interface OutlineDao {
    @Query("SELECT * FROM outline_item WHERE bookId = :bookId AND archivedTo IS NOT NULL ORDER BY id")
    suspend fun archived(bookId: Long): List<OutlineItem>

    @Query("DELETE FROM outline_item WHERE bookId = :bookId AND archivedTo IS NULL")
    suspend fun deleteActive(bookId: Long)

    @Query("UPDATE outline_item SET archivedTo = 0 WHERE bookId = :bookId AND archivedTo > 0 " +
        "AND archivedTo NOT IN (SELECT id FROM outline_item WHERE bookId = :bookId AND archivedTo IS NULL)")
    suspend fun detachArchived(bookId: Long)

    @Query("SELECT * FROM outline_item WHERE archivedTo IS NULL AND bookId = :bookId ORDER BY sortOrder ASC, id ASC")
    fun observeByBook(bookId: Long): Flow<List<OutlineItem>>

    @Query("SELECT * FROM outline_item WHERE archivedTo IS NULL AND bookId = :bookId AND category = :category ORDER BY sortOrder ASC, id ASC")
    fun observeByCategory(bookId: Long, category: String): Flow<List<OutlineItem>>

    @Query("DELETE FROM outline_item WHERE archivedTo IS NULL AND bookId = :bookId AND category = :category")
    suspend fun deleteByCategory(bookId: Long, category: String)

    /** 重命名分类：把该分类下的条目迁移到新分类名 */
    @Query("UPDATE outline_item SET category = :to WHERE archivedTo IS NULL AND bookId = :bookId AND category = :from")
    suspend fun renameCategory(bookId: Long, from: String, to: String)

    @Query("SELECT * FROM outline_item WHERE archivedTo IS NULL AND bookId = :bookId ORDER BY sortOrder ASC, id ASC")
    suspend fun getByBook(bookId: Long): List<OutlineItem>

    @Query("SELECT * FROM outline_item WHERE archivedTo IS NULL AND id = :id")
    suspend fun getById(id: Long): OutlineItem?

    /** F6：按本次范围快照读取真实条目（身份只认 id，不按标题匹配） */
    @Query("SELECT * FROM outline_item WHERE archivedTo IS NULL AND id IN (:ids)")
    suspend fun getByIds(ids: List<Long>): List<OutlineItem>

    @Insert
    suspend fun insert(item: OutlineItem): Long

    @Update
    suspend fun update(item: OutlineItem)

    /** 只切换「可更新」标记，不改内容与排序 */
    @Query("UPDATE outline_item SET updatable = :updatable WHERE archivedTo IS NULL AND id = :id")
    suspend fun setUpdatable(id: Long, updatable: Boolean)

    /** 只切换「常驻化」标记，不改内容与排序 */
    @Query("UPDATE outline_item SET pinned = :pinned WHERE archivedTo IS NULL AND id = :id")
    suspend fun setPinned(id: Long, pinned: Boolean)

    /** 整类批量切换「可更新」 */
    @Query("UPDATE outline_item SET updatable = :updatable WHERE archivedTo IS NULL AND bookId = :bookId AND category = :category")
    suspend fun setUpdatableByCategory(bookId: Long, category: String, updatable: Boolean)

    /** 整类批量切换「常驻化」 */
    @Query("UPDATE outline_item SET pinned = :pinned WHERE archivedTo IS NULL AND bookId = :bookId AND category = :category")
    suspend fun setPinnedByCategory(bookId: Long, category: String, pinned: Boolean)

    @Query("DELETE FROM outline_item WHERE archivedTo IS NULL AND id = :id")
    suspend fun deleteById(id: Long)

    /** 清空某本书的全部大纲条目（数据恢复时整本覆盖用） */
    @Query("DELETE FROM outline_item WHERE bookId = :bookId")
    suspend fun deleteByBook(bookId: Long)
}

/** 某章已向量化块的哈希与生成时的章节更新时间，用于增量判定 */
data class ChunkHashRow(val hash: String, val chapterUpdatedAt: Long)

/** 某章已向量化块对应的最新正文更新时间；进度页据此区分「已向量化 / 需要更新」 */
data class ChapterVectorTime(val chapterId: Long, val chapterUpdatedAt: Long)

/** 长期记忆：书籍正文向量块的读写 */
@Dao
interface MemoryChunkDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(chunks: List<MemoryChunk>)

    @Query("DELETE FROM memory_chunk WHERE chapterId = :chapterId")
    suspend fun deleteByChapter(chapterId: Long)

    @Query("DELETE FROM memory_chunk WHERE bookId = :bookId")
    suspend fun deleteByBook(bookId: Long)

    @Query("SELECT * FROM memory_chunk WHERE bookId = :bookId")
    suspend fun getByBook(bookId: Long): List<MemoryChunk>

    @Query("SELECT hash, chapterUpdatedAt FROM memory_chunk WHERE chapterId = :chapterId")
    suspend fun hashesOf(chapterId: Long): List<ChunkHashRow>

    @Query("SELECT COUNT(DISTINCT chapterId) FROM memory_chunk WHERE bookId = :bookId")
    suspend fun countDistinctChapter(bookId: Long): Int

    @Query("SELECT MAX(chapterUpdatedAt) FROM memory_chunk WHERE bookId = :bookId")
    suspend fun latestChapterUpdatedAt(bookId: Long): Long?

    /** 本书各章已存向量的正文更新时间（每章取最大），用于进度页判断「需要更新」 */
    @Query(
        "SELECT chapterId, MAX(chapterUpdatedAt) AS chapterUpdatedAt FROM memory_chunk " +
            "WHERE bookId = :bookId GROUP BY chapterId"
    )
    suspend fun vectorTimesByBook(bookId: Long): List<ChapterVectorTime>

    @Query("SELECT DISTINCT chapterId FROM memory_chunk WHERE bookId = :bookId")
    suspend fun vectorizedChapterIds(bookId: Long): List<Long>

    /** 本书已存向量的维度（取任意一块）；未向量化返回 null。用于检测换模型后的维度变化 */
    @Query("SELECT dim FROM memory_chunk WHERE bookId = :bookId LIMIT 1")
    suspend fun anyDim(bookId: Long): Int?

    /** 本书任意一块的哈希（取第一块）；未向量化返回 null。用于判断已存向量是否由当前向量化源写入 */
    @Query("SELECT hash FROM memory_chunk WHERE bookId = :bookId LIMIT 1")
    suspend fun anyHash(bookId: Long): String?

    @Query("SELECT DISTINCT chapterId FROM memory_chunk WHERE bookId = :bookId")
    fun observeVectorizedChapters(bookId: Long): Flow<List<Long>>
}

@Dao
interface PromptDao {
    @Query("SELECT * FROM prompt ORDER BY id DESC")
    fun observeAll(): Flow<List<Prompt>>

    /** 只观察某一类型：快捷面板与提示词库分页都必须走这里，避免两种类型混在一起 */
    @Query("SELECT * FROM prompt WHERE type = :type ORDER BY id DESC")
    fun observeByType(type: PromptType): Flow<List<Prompt>>

    @Query("SELECT * FROM prompt ORDER BY id DESC")
    suspend fun getAll(): List<Prompt>

    @Query("SELECT * FROM prompt WHERE type = :type ORDER BY id DESC")
    suspend fun getByType(type: PromptType): List<Prompt>

    /** 按标题查找（恢复备份时同标题覆盖内容；保留给旧调用，新代码用 [findByTypeAndTitle]） */
    @Query("SELECT * FROM prompt WHERE title = :title LIMIT 1")
    suspend fun findByTitle(title: String): Prompt?

    /** 恢复备份：标题允许跨类型重复，必须按「类型 + 标题」匹配 */
    @Query("SELECT * FROM prompt WHERE type = :type AND title = :title LIMIT 1")
    suspend fun findByTypeAndTitle(type: PromptType, title: String): Prompt?

    @Insert
    suspend fun insert(prompt: Prompt): Long

    @Update
    suspend fun update(prompt: Prompt)

    @Query("DELETE FROM prompt WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface ProviderDao {
    @Query("SELECT * FROM provider ORDER BY id ASC")
    fun observeAll(): Flow<List<Provider>>

    @Query("SELECT * FROM provider ORDER BY id ASC")
    suspend fun getAll(): List<Provider>

    @Query("SELECT * FROM provider WHERE id = :id")
    suspend fun getById(id: Long): Provider?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(provider: Provider): Long

    @Update
    suspend fun update(provider: Provider)

    @Query("DELETE FROM provider WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface ProviderKeyDao {
    @Query("SELECT * FROM provider_key ORDER BY id ASC")
    fun observeAll(): Flow<List<ProviderKey>>

    @Query("SELECT * FROM provider_key WHERE providerId = :providerId ORDER BY id ASC")
    suspend fun getByProvider(providerId: Long): List<ProviderKey>

    @Query("SELECT * FROM provider_key WHERE id = :id")
    suspend fun getById(id: Long): ProviderKey?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(key: ProviderKey): Long

    @Update
    suspend fun update(key: ProviderKey)

    @Query("DELETE FROM provider_key WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM provider_key WHERE providerId = :providerId")
    suspend fun deleteByProvider(providerId: Long)
}

@Dao
interface AiModelDao {
    @Query("SELECT * FROM ai_model ORDER BY id ASC")
    fun observeAll(): Flow<List<AiModel>>

    @Query("SELECT * FROM ai_model ORDER BY id ASC")
    suspend fun getAll(): List<AiModel>

    @Query("SELECT * FROM ai_model WHERE providerId = :providerId ORDER BY id ASC")
    suspend fun getByProvider(providerId: Long): List<AiModel>

    @Query("SELECT * FROM ai_model WHERE providerKeyId = :providerKeyId ORDER BY id ASC")
    suspend fun getByProviderKey(providerKeyId: Long): List<AiModel>

    @Query("SELECT * FROM ai_model ORDER BY id ASC LIMIT 1")
    suspend fun getFirst(): AiModel?

    @Query("SELECT * FROM ai_model WHERE id = :id")
    suspend fun getById(id: Long): AiModel?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(model: AiModel): Long

    @Update
    suspend fun update(model: AiModel)

    @Query("DELETE FROM ai_model WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE ai_model SET creativePersonaProfileId = :profileId WHERE id = :modelId")
    suspend fun setCreativePersona(modelId: Long, profileId: Long?)

    @Query("UPDATE ai_model SET creativePersonaProfileId = NULL WHERE creativePersonaProfileId = :profileId")
    suspend fun clearCreativePersona(profileId: Long)

    @Query("UPDATE ai_model SET isDefault = 0")
    suspend fun clearDefault()
}

@Dao
interface ChatDao {
    @Query("SELECT * FROM chat_session ORDER BY id ASC")
    suspend fun allForSync(): List<ChatSession>

    @Query("SELECT * FROM chat_session ORDER BY updatedAt DESC")
    fun observeSessions(): Flow<List<ChatSession>>

    @Query("SELECT * FROM chat_session WHERE id = :id")
    suspend fun getSession(id: Long): ChatSession?

    /** 章节内 AI 抽屉恢复历史对话：取该章节最近一次会话 */
    @Query("SELECT * FROM chat_session WHERE chapterId = :chapterId ORDER BY updatedAt DESC LIMIT 1")
    suspend fun getSessionByChapter(chapterId: Long): ChatSession?

    /** 「跟书」模式：取该书最近一次绑定本书（未绑定章节）的会话 */
    @Query(
        "SELECT * FROM chat_session WHERE bookId = :bookId AND chapterId IS NULL " +
            "ORDER BY updatedAt DESC LIMIT 1"
    )
    suspend fun getBookSession(bookId: Long): ChatSession?

    /** 「跟书」模式：该书全部绑定本书的会话，最新的在前 */
    @Query(
        "SELECT * FROM chat_session WHERE bookId = :bookId AND chapterId IS NULL " +
            "ORDER BY updatedAt DESC"
    )
    suspend fun bookSessions(bookId: Long): List<ChatSession>

    /** 「跟章节」模式：该章节下的全部会话（新建对话时用于销毁旧对话） */
    @Query("SELECT * FROM chat_session WHERE chapterId = :chapterId ORDER BY updatedAt DESC")
    suspend fun sessionsByChapter(chapterId: Long): List<ChatSession>

    @Insert
    suspend fun insertSession(session: ChatSession): Long

    @Update
    suspend fun updateSession(session: ChatSession)

    @Update
    suspend fun updateSessions(sessions: List<ChatSession>)

    @Query("UPDATE chat_session SET title = :title WHERE id = :id")
    suspend fun updateSessionTitle(id: Long, title: String)

    /** 只刷新会话最近使用时间，不覆盖标题 / 前缀等其他字段 */
    @Query("UPDATE chat_session SET updatedAt = :updatedAt WHERE id = :id")
    suspend fun touchSession(id: Long, updatedAt: Long)

    /** 更新会话级「前缀」（自定义前缀 + 已冻结条目） */
    @Query("UPDATE chat_session SET prefix = :prefix WHERE id = :id")
    suspend fun updateSessionPrefix(id: Long, prefix: String)

    @Query("DELETE FROM chat_session WHERE id = :id")
    suspend fun deleteSession(id: Long)

    @Query("SELECT * FROM chat_message WHERE sessionId = :sessionId ORDER BY id ASC")
    fun observeMessages(sessionId: Long): Flow<List<ChatMessage>>

    @Query("SELECT * FROM chat_message WHERE sessionId = :sessionId ORDER BY id ASC")
    suspend fun getMessages(sessionId: Long): List<ChatMessage>

    @Query("SELECT * FROM chat_message WHERE id = :id")
    suspend fun getMessage(id: Long): ChatMessage?

    @Query("SELECT * FROM chat_message WHERE replyToId = :replyToId ORDER BY variantIndex ASC, id ASC")
    suspend fun getVariants(replyToId: Long): List<ChatMessage>

    @Query("SELECT COALESCE(MAX(variantIndex), -1) FROM chat_message WHERE replyToId = :replyToId")
    suspend fun maxVariantIndex(replyToId: Long): Int

    @Insert
    suspend fun insertMessage(message: ChatMessage): Long

    @Query("UPDATE chat_message SET content = :content WHERE id = :id")
    suspend fun updateContent(id: Long, content: String)

    /** 编辑后重发：同步更新隐藏的附加提示词（本章梗概 / 新参考资料 / 记忆检索片段） */
    @Query("UPDATE chat_message SET promptExtra = :extra WHERE id = :id")
    suspend fun updatePromptExtra(id: Long, extra: String)

    @Query("UPDATE chat_message SET active = 0 WHERE replyToId = :replyToId")
    suspend fun deactivateVariants(replyToId: Long)

    @Query("UPDATE chat_message SET contentCollapsed = :collapsed WHERE id = :id")
    suspend fun updateContentCollapsed(id: Long, collapsed: Boolean)

    /** 修改未绑定章节「本轮对话」的显示名（只改消息，不同步书籍） */
    @Query("UPDATE chat_message SET roundName = :name WHERE id = :id")
    suspend fun updateRoundName(id: Long, name: String)

    @Query("UPDATE chat_message SET active = 1 WHERE id = :id")
    suspend fun activateMessage(id: Long)

    @Query("DELETE FROM chat_message WHERE replyToId = :replyToId")
    suspend fun deleteVariants(replyToId: Long)

    @Query("DELETE FROM chat_message WHERE sessionId = :sessionId")
    suspend fun clearMessages(sessionId: Long)

    @Query("DELETE FROM chat_message WHERE id = :id")
    suspend fun deleteMessage(id: Long)

    /** 批量删除指定消息（编辑历史提示词后丢弃旧内容用） */
    @Query("DELETE FROM chat_message WHERE id IN (:ids)")
    suspend fun deleteMessagesByIds(ids: List<Long>)
}