package com.lianwenqi.app.data

import androidx.room.withTransaction
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.app.data.entity.Volume
import com.lianwenqi.app.data.entity.defaultOutlineKeys
import java.io.ByteArrayOutputStream
import java.io.SequenceInputStream
import java.util.Collections
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream

/** 卷章只保存当时的范围，不包含正文和梗概。保留条目 ID 以区分同名人物及跟踪改名。 */
@Serializable
data class OutlineSnapshot(
    val items: List<OutlineItem>,
    val categories: List<String>,
    val pinned: Set<String>,
    val fields: Map<String, List<String>>,
    val volumeIds: List<Long> = emptyList(),
    val chapterIds: List<Long> = emptyList()
) {
    fun hasContent(): Boolean = items.any { item ->
        val title = item.title.trim()
        when {
            title.isNotEmpty() && title != OUTLINE_HEAD_LABEL && title != "…" && title != "..." -> true
            isStructuredOutlineContent(item.content) -> decodeOutlineFields(item.content).any { it.second.isNotBlank() }
            else -> item.content.isNotBlank()
        }
    }

    /** 提交同样的字段只会刷新时间；新增章节也不构成一次大纲修改。 */
    internal fun sameOutline(other: OutlineSnapshot): Boolean =
        categories == other.categories && pinned == other.pinned && fields == other.fields &&
            sameOutlineItems(items, other.items)
}

private fun sameOutlineItems(a: List<OutlineItem>, b: List<OutlineItem>): Boolean =
    a.size == b.size && a.indices.all { i -> a[i].copy(updatedAt = b[i].updatedAt) == b[i] }

/** 与当前大纲分表，任何写作、上下文或卷同步查询都只会读到当前大纲。 */
class OutlineVersionRepository(
    private val db: AppDatabase,
    private val prefs: Prefs? = db.outlineVersionPrefs
) {
    private val dao = db.outlineVersionDao()

    fun observe(bookId: Long): Flow<List<OutlineVersionInfo>> = dao.observe(bookId)

    suspend fun list(bookId: Long): List<OutlineVersionInfo> = dao.list(bookId)

    suspend fun load(bookId: Long, versionId: Long): OutlineSnapshot = db.withTransaction {
        val info = requireNotNull(dao.get(bookId, versionId)) { "所选大纲版本已不存在，请重新选择" }
        val result = OutlineSnapshotCodec.decode(dao.chunks(versionId))
        check(result.items.size == info.itemCount && result.items.all { it.bookId == bookId }) {
            "大纲版本数据不完整，无法读取"
        }
        result
    }

    suspend fun snapshot(bookId: Long): OutlineSnapshot = db.withTransaction {
        requireNotNull(db.bookDao().getById(bookId)) { "书籍已不存在" }
        capture(bookId, db.outlineDao().getByBook(bookId))
    }

    private suspend fun capture(bookId: Long, items: List<OutlineItem>, through: Volume? = null): OutlineSnapshot {
        val settings = prefs?.readOutlineSnapshot(bookId, items) ?: OutlineSnapshot(
            items, (defaultOutlineKeys + items.map { it.category }).distinct(), emptySet(), emptyMap()
        )
        val volumes = db.volumeDao().getByBook(bookId)
        val end = if (through == null) volumes.size else volumes.indexOfFirst { it.id == through.id } + 1
        return settings.copy(
            volumeIds = volumes.take(end).map { it.id },
            chapterIds = dao.chapterIds(bookId, through?.id, through?.sortOrder)
        )
    }

    /** 替换原始设定总是生成新版本号。旧预览无法悄悄覆盖其他页面刚保存的版本。 */
    suspend fun saveOriginal(bookId: Long, snapshot: OutlineSnapshot, expectedId: Long? = null): Long =
        db.withTransaction {
            require(snapshot.hasContent()) { "请先填写大纲内容" }
            check(dao.originalId(bookId) == expectedId) { "原始大纲已变动，请重新查看后再保存" }
            if (expectedId != null) check(dao.delete(bookId, expectedId, original = true) == 1)
            save(OutlineVersionInfo(
                bookId = bookId, isOriginal = true, volumeId = null, name = "原始大纲",
                createdAt = System.currentTimeMillis(), itemCount = snapshot.items.size
            ), snapshot)
        }

    suspend fun saveManual(bookId: Long, name: String): Long = db.withTransaction {
        val current = snapshot(bookId)
        require(current.hasContent()) { "请先填写大纲内容" }
        dao.latestHistoryOrOriginal(bookId)?.let { previous ->
            require(!current.sameOutline(load(bookId, previous.id))) {
                if (previous.isOriginal) "当前大纲与原始大纲相同，无需重复保存"
                else "当前大纲与最近的历史版本相同，无需重复保存"
            }
        }
        save(OutlineVersionInfo(
            bookId = bookId, isOriginal = false, volumeId = null, name = name.trim().ifBlank { "手动保存" },
            createdAt = System.currentTimeMillis(), itemCount = current.items.size
        ), current)
    }

    suspend fun deleteHistory(bookId: Long, versionId: Long) {
        require(dao.delete(bookId, versionId, original = false) == 1) { "仅可删除本书现有的历史版本" }
    }

    /** 备份恢复时，调用方已按新书重映射条目和卷章 ID。版本 ID 始终重新生成。 */
    suspend fun restore(info: OutlineVersionInfo, snapshot: OutlineSnapshot): Long = db.withTransaction {
        if (info.isOriginal) {
            require(dao.originalId(info.bookId) == null) { "备份中存在重复的原始大纲" }
            require(snapshot.hasContent()) { "备份中的原始大纲为空" }
        }
        save(info.copy(id = 0, itemCount = snapshot.items.size), snapshot)
    }

    private suspend fun save(info: OutlineVersionInfo, snapshot: OutlineSnapshot): Long {
        val ids = mutableSetOf<Long>()
        require(snapshot.items.all { it.bookId == info.bookId && it.id > 0 && ids.add(it.id) }) {
            "大纲版本条目归属或标识异常"
        }
        if (info.isOriginal) dao.finishStart(info.bookId)
        val id = dao.insert(info)
        val bytes = OutlineSnapshotCodec.encode(snapshot)
        for (offset in bytes.indices step CHUNK_BYTES) {
            val payload = bytes.copyOfRange(offset, minOf(offset + CHUNK_BYTES, bytes.size))
            dao.insertChunk(OutlineVersionChunk(id, offset / CHUNK_BYTES, payload))
        }
        return id
    }

    /** 由正文写入事务调用。首次写作时没有大纲就跳过，之后由作者手动建立。 */
    internal suspend fun onBodySaved(chapterId: Long, content: String) {
        if (content.isBlank()) return
        val bookId = dao.startingBook(chapterId) ?: return
        val current = snapshot(bookId)
        if (current.hasContent()) saveOriginal(bookId, current) else dao.finishStart(bookId)
    }

    /** 与本批建议的实际写入和状态变更处于同一个 Room 事务，只留写入后的全书大纲。 */
    internal suspend fun applyVolumeChanges(
        bookId: Long,
        volumeId: Long,
        writes: suspend () -> List<OutlineWriteOutcome>
    ): List<OutlineWriteOutcome> = db.withTransaction {
        val volume = requireNotNull(db.volumeDao().getById(volumeId)?.takeIf { it.bookId == bookId }) {
            "更新所属分卷已不存在"
        }
        val before = db.outlineDao().getByBook(bookId)
        val outcomes = writes()
        if (outcomes.any { it is OutlineWriteOutcome.Applied }) {
            val after = db.outlineDao().getByBook(bookId)
            if (!sameOutlineItems(before, after)) {
                save(OutlineVersionInfo(
                    bookId = bookId, isOriginal = false, volumeId = volumeId, name = volume.title,
                    createdAt = System.currentTimeMillis(), itemCount = after.size
                ), capture(bookId, after, volume))
            }
        }
        outcomes
    }

    private companion object {
        const val CHUNK_BYTES = 256 * 1024
    }
}

/** 流式读写 UTF-8 JSON，跨块的中文和表情在解压之后统一解码。 */
@OptIn(ExperimentalSerializationApi::class)
internal object OutlineSnapshotCodec {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }

    fun encode(snapshot: OutlineSnapshot): ByteArray {
        val compressed = ByteArrayOutputStream()
        GZIPOutputStream(compressed).use { json.encodeToStream(OutlineSnapshot.serializer(), snapshot, it) }
        return compressed.toByteArray()
    }

    fun decode(chunks: List<OutlineVersionChunk>): OutlineSnapshot {
        check(chunks.isNotEmpty() && chunks.indices.all { chunks[it].position == it }) { "大纲版本缺少数据" }
        val input = SequenceInputStream(Collections.enumeration(chunks.map { it.payload.inputStream() }))
        return GZIPInputStream(input).use { json.decodeFromStream(OutlineSnapshot.serializer(), it) }
    }
}
