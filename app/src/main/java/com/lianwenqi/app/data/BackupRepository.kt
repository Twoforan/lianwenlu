package com.lianwenqi.app.data

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.BookGroup
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.OutlineCategory
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.app.data.entity.Prompt
import com.lianwenqi.app.data.entity.PromptType
import com.lianwenqi.app.data.entity.StyleProfile
import com.lianwenqi.app.data.entity.StyleSourceType
import com.lianwenqi.app.data.entity.Volume
import com.lianwenqi.app.data.entity.VolumeSummary
import com.lianwenqi.app.data.entity.VolumeSummarySourceType
import com.lianwenqi.app.data.entity.VolumeSummaryStatus
import com.lianwenqi.app.data.entity.defaultOutlineKeys
import com.lianwenqi.app.util.buildTitle
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** 备份文件里的书籍：只保留大纲 / 正文 / 梗概等文学数据，不含会话、模型与向量 */
@Serializable
data class BackupBook(
    val title: String,
    val intro: String = "",
    val coverColor: Int = 0,
    val volumePrefix: String = "第%n卷",
    val chapterPrefix: String = "第%n章",
    /** 所属书籍分组名；恢复时按名称匹配，不存在则新建 */
    val groupName: String = "",
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val volumes: List<BackupVolume> = emptyList(),
    val chapters: List<BackupChapter> = emptyList(),
    val outlines: List<BackupOutline> = emptyList(),
    /** 大纲分类标签顺序（含自定义标签）；为空表示沿用默认分类 */
    val outlineCategories: List<String> = emptyList(),
    /** 已「常驻化」的大纲分类标签 */
    val pinnedOutlineCategories: List<String> = emptyList(),
    /** 各分类的字段模板（未设置过的分类不出现） */
    val outlineFields: Map<String, List<String>> = emptyMap(),
    /**
     * 绑定的文风档案在 [BackupStyleProfile.id] 中的值；0 表示未绑定。
     * 旧备份没有该字段，按 0（未绑定）处理。
     */
    val styleId: Long = 0,
    /**
     * 整卷梗概：只含当前生效版与最近一条归档版（候选属于未确认的压缩任务，不进备份）。
     * 旧备份没有该字段，按空列表处理。
     */
    val volumeSummaries: List<BackupVolumeSummary> = emptyList()
)

/**
 * 备份文件里的整卷梗概。
 * 章节与分卷都按「备份内排序后的下标」引用：恢复时重新分配主键，必须按新 id 重映射；
 * [sourceChapterHashes] 保留生成时的内容指纹，恢复后用新章节 id + 原指纹重算 revision，
 * 从而保证恢复后的「过期」判断仍然准确。
 */
@Serializable
data class BackupVolumeSummary(
    /** 所属分卷在 [BackupBook.volumes] 排序后的下标 */
    val volumeIndex: Int = 0,
    /** ACTIVE / ARCHIVED（CANDIDATE 不导出） */
    val status: String = VolumeSummaryStatus.ACTIVE,
    val sourceType: String = VolumeSummarySourceType.SYNOPSIS,
    val modelContent: String = "",
    val userContent: String = "",
    /** 参与章节在 [BackupBook.chapters] 排序后的下标 */
    val sourceChapterIndexes: List<Int> = emptyList(),
    /** 与 [sourceChapterIndexes] 一一对应的内容指纹 */
    val sourceChapterHashes: List<String> = emptyList(),
    val sourceChapterCount: Int = 0,
    val processedChapterCount: Int = 0,
    val modelId: Long = 0,
    val modelName: String = "",
    /** 是否为当前生效版本；每卷至多一条为 true */
    val current: Boolean = false,
    val createdAt: Long = 0,
    val updatedAt: Long = 0
)

/** 备份文件里的文风档案：只保留分析结果与来源元数据，不含样本文本 */
@Serializable
data class BackupStyleProfile(
    /** 导出时的原 id，仅用于恢复时把书籍绑定重映射到新档案，不直接写入数据库 */
    val id: Long = 0,
    val name: String,
    val sourceType: String = StyleSourceType.MANUAL.name,
    val sourceMeta: String = "{}",
    val analysisJson: String = "{}",
    val analysisVersion: Int = 1,
    val modelName: String = "",
    val createdAt: Long = 0,
    val updatedAt: Long = 0
)

@Serializable
data class BackupVolume(
    val title: String,
    val sortOrder: Int = 0
)

@Serializable
data class BackupChapter(
    val title: String,
    val summary: String = "",
    val content: String = "",
    /** 所属分卷在 [BackupBook.volumes] 排序后的下标；为空表示未分卷 */
    val volumeIndex: Int? = null,
    val sortOrder: Int = 0,
    val createdAt: Long = 0,
    val updatedAt: Long = 0
)

@Serializable
data class BackupOutline(
    val category: String = OutlineCategory.STORY.name,
    val tag: String = "",
    val title: String,
    val content: String = "",
    val sortOrder: Int = 0,
    /** 是否参与卷梗概后的大纲更新（v23 新增，旧备份默认关闭） */
    val updatable: Boolean = false,
    /** 是否常驻化（v24 改为条目级，旧备份默认关闭） */
    val pinned: Boolean = false
)

/** 备份可勾选的分区：书籍内容 / 提示词库 / 系统设置 */
object BackupSections {
    const val BOOKS = "books"
    const val PROMPTS = "prompts"
    const val SETTINGS = "settings"

    val all: List<String> = listOf(BOOKS, PROMPTS, SETTINGS)
}

/** 备份文件里的一条提示词 */
@Serializable
data class BackupPrompt(
    val title: String,
    val content: String = "",
    /**
     * 提示词类型：MODEL / QUICK。
     * 旧备份没有该字段，反序列化时走默认值，一律按快捷提示词恢复。
     */
    val type: String = PromptType.QUICK.name,
    val createdAt: Long = 0
)

/** 备份文件里的一条系统设置：键 + 类型 + 字符串化值（类型见 [Prefs.importSettings]） */
@Serializable
data class BackupPreference(
    val key: String,
    val type: String,
    val value: String = ""
)

/** 备份包内容：app + format 作为「符合规则」的校验标识 */
@Serializable
data class BackupPayload(
    val app: String = BackupRepository.APP_ID,
    val format: Int = BackupRepository.FORMAT_VERSION,
    val exportedAt: Long = System.currentTimeMillis(),
    val appVersion: String = "",
    /** 本次备份包含的分区，见 [BackupSections]；旧备份为空，按实际内容推断 */
    val sections: List<String> = emptyList(),
    val books: List<BackupBook> = emptyList(),
    /** 文风档案；旧备份没有该字段，按空列表处理 */
    val styleProfiles: List<BackupStyleProfile> = emptyList(),
    /** 提示词库；旧备份没有该字段，按空列表处理 */
    val prompts: List<BackupPrompt> = emptyList(),
    /** 系统设置；旧备份没有该字段，按空列表处理 */
    val settings: List<BackupPreference> = emptyList()
)

/** 恢复结果：新建 / 覆盖 / 跳过的书籍数量，以及提示词与系统设置的恢复情况 */
data class RestoreResult(
    val created: Int,
    val replaced: Int,
    val skipped: Int,
    val prompts: Int = 0,
    val settingsRestored: Int = 0
)

/**
 * 数据备份与恢复：把全部书籍的大纲 / 正文 / 梗概打包成一个 zip（内含一份 JSON 清单）。
 * 恢复时校验清单标识，书名与现有书籍重合时由界面询问「覆盖」或「跳过」。
 */
class BackupRepository(
    private val db: AppDatabase,
    private val context: Context,
    private val prefs: Prefs
) {
    private val bookDao = db.bookDao()
    private val volumeDao = db.volumeDao()
    private val chapterDao = db.chapterDao()
    private val outlineDao = db.outlineDao()
    private val groupDao = db.bookGroupDao()
    private val memoryChunkDao = db.memoryChunkDao()
    private val styleDao = db.styleProfileDao()
    private val volumeSummaryDao = db.volumeSummaryDao()
    private val promptDao = db.promptDao()

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** 备份文件名（带时间戳） */
    fun defaultFileName(): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.CHINA).format(Date())
        return "炼文炉备份_$stamp.zip"
    }

    /** 导出勾选的分区到缓存目录下的 zip，供「分享」使用 */
    suspend fun createBackupZip(sections: Set<String> = BackupSections.all.toSet()): File {
        val payload = exportPayload(sections)
        // 与 FileProvider 的 cache-path「exports/」保持一致，分享时才能取到可读 Uri
        val dir = File(context.cacheDir, "exports").apply {
            com.lianwenqi.app.data.storage.StorageFileSafety.retainDirectoryForProcess(this)
            mkdirs()
        }
        val file = File(dir, defaultFileName())
        BufferedOutputStream(file.outputStream()).use { writeZip(payload, it) }
        return file
    }

    /** 导出勾选的分区并直接写入用户选择的保存位置（SAF） */
    suspend fun writeBackupTo(uri: Uri, sections: Set<String> = BackupSections.all.toSet()): Int {
        val payload = exportPayload(sections)
        val out = context.contentResolver.openOutputStream(uri)
            ?: throw IOException("无法写入所选位置")
        BufferedOutputStream(out).use { writeZip(payload, it) }
        return payload.books.size
    }

    /** 读取并校验备份文件；不符合规则时抛出 [IllegalArgumentException] */
    suspend fun readBackup(uri: Uri): BackupPayload {
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            readManifest(input)
        } ?: throw IllegalArgumentException("无法读取所选文件")
        val payload = runCatching { json.decodeFromString<BackupPayload>(bytes.decodeToString()) }
            .getOrElse { throw IllegalArgumentException("备份文件内容已损坏，无法解析") }
        if (payload.app != APP_ID || payload.format < 1) {
            throw IllegalArgumentException("不是有效的炼文炉备份文件")
        }
        if (payload.books.isEmpty() && payload.styleProfiles.isEmpty() &&
            payload.prompts.isEmpty() && payload.settings.isEmpty()
        ) {
            throw IllegalArgumentException("备份文件里没有可恢复的数据")
        }
        return payload
    }

    /** 备份实际包含的分区；旧备份没有 sections 字段时按内容推断 */
    fun availableSections(payload: BackupPayload): Set<String> {
        val declared = payload.sections.filter { it in BackupSections.all }.toSet()
        if (declared.isNotEmpty()) return declared
        return buildSet {
            if (payload.books.isNotEmpty() || payload.styleProfiles.isNotEmpty()) add(BackupSections.BOOKS)
            if (payload.prompts.isNotEmpty()) add(BackupSections.PROMPTS)
            if (payload.settings.isNotEmpty()) add(BackupSections.SETTINGS)
        }
    }

    /** 与现有书籍重名的书名（恢复前用于询问是否覆盖） */
    suspend fun conflictTitles(payload: BackupPayload): List<String> =
        payload.books.map { it.title.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .filter { title -> bookDao.findByTitle(title) != null }

    /**
     * 恢复：只恢复 [sections] 里勾选的分区。
     * 书籍重名时按 [overwrite] 覆盖（整本替换）或跳过，其余按新书加入书架；
     * 提示词同标题覆盖内容、否则新增；系统设置按备份里的键值写回。
     * 书籍导入整段在同一事务内完成，中途失败不会留下半本书。
     */
    suspend fun restore(
        payload: BackupPayload,
        overwrite: Boolean,
        sections: Set<String> = availableSections(payload)
    ): RestoreResult {
        val restoreSettings = BackupSections.SETTINGS in sections && payload.settings.isNotEmpty()
        if (restoreSettings) prefs.importSettings(payload.settings)
        val restoredPrompts =
            if (BackupSections.PROMPTS in sections && payload.prompts.isNotEmpty()) {
                restorePrompts(payload.prompts)
            } else {
                0
            }
        val books = if (BackupSections.BOOKS in sections &&
            (payload.books.isNotEmpty() || payload.styleProfiles.isNotEmpty())
        ) {
            db.withTransaction {
                val groups = groupDao.getAll().toMutableList()
                val styleMap = restoreStyleProfiles(payload.styleProfiles)
                var created = 0
                var replaced = 0
                var skipped = 0
                payload.books.forEach { raw ->
                    val title = raw.title.trim()
                    if (title.isBlank()) return@forEach
                    val existing = bookDao.findByTitle(title)
                    if (existing != null) {
                        if (!overwrite) {
                            skipped++
                            return@forEach
                        }
                        deleteBookRows(existing.id)
                        replaced++
                    } else {
                        created++
                    }
                    insertBook(raw.copy(title = title), groups, styleMap)
                }
                RestoreResult(created = created, replaced = replaced, skipped = skipped)
            }
        } else {
            RestoreResult(created = 0, replaced = 0, skipped = 0)
        }
        return books.copy(
            prompts = restoredPrompts,
            settingsRestored = if (restoreSettings) payload.settings.size else 0
        )
    }

    /** 恢复提示词库：按「类型 + 标题」匹配，同类型同标题覆盖内容，否则新增；返回处理的条数 */
    private suspend fun restorePrompts(prompts: List<BackupPrompt>): Int {
        var count = 0
        prompts.forEach { raw ->
            val title = raw.title.trim()
            if (title.isBlank()) return@forEach
            // 旧备份没有 type 字段 / 出现未知值：按快捷提示词处理，保证老数据可见
            val type = runCatching { PromptType.valueOf(raw.type) }.getOrDefault(PromptType.QUICK)
            val existing = promptDao.findByTypeAndTitle(type, title)
            if (existing != null) {
                promptDao.update(existing.copy(content = raw.content))
            } else {
                promptDao.insert(
                    Prompt(
                        title = title,
                        content = raw.content,
                        type = type,
                        createdAt = raw.createdAt.takeIf { it > 0 } ?: System.currentTimeMillis()
                    )
                )
            }
            count++
        }
        return count
    }

    /**
     * 恢复文风档案：同一份备份里同名档案只建一份，本机已有的同名档案直接复用（不覆盖已有分析结果）；
     * 新档案一律由数据库分配新 id，不用备份里的 id，避免与本机档案冲突。
     */
    private suspend fun restoreStyleProfiles(profiles: List<BackupStyleProfile>): Map<Long, Long> {
        val idMap = mutableMapOf<Long, Long>()
        profiles.forEach { raw ->
            val name = raw.name.trim()
            if (name.isBlank()) return@forEach
            val existing = styleDao.findByName(name)
            if (existing != null) {
                if (raw.id != 0L) idMap[raw.id] = existing.id
                return@forEach
            }
            val now = System.currentTimeMillis()
            val newId = styleDao.insert(
                StyleProfile(
                    name = name,
                    sourceType = StyleSourceType.fromKey(raw.sourceType).name,
                    sourceMeta = raw.sourceMeta.ifBlank { "{}" },
                    analysisJson = raw.analysisJson.ifBlank { "{}" },
                    analysisVersion = raw.analysisVersion,
                    modelName = raw.modelName,
                    createdAt = raw.createdAt.takeIf { it > 0 } ?: now,
                    updatedAt = raw.updatedAt.takeIf { it > 0 } ?: now
                )
            )
            if (raw.id != 0L) idMap[raw.id] = newId
        }
        return idMap
    }

    private suspend fun exportPayload(sections: Set<String>): BackupPayload {
        val includeBooks = BackupSections.BOOKS in sections
        val includePrompts = BackupSections.PROMPTS in sections
        val includeSettings = BackupSections.SETTINGS in sections
        val groupNames = groupDao.getAll().associate { it.id to it.name }
        val books = if (!includeBooks) emptyList() else bookDao.getAll().map { book ->
            val volumes = volumeDao.getByBook(book.id).sortedBy { it.sortOrder }
            val volumeIndex = volumes.mapIndexed { index, volume -> volume.id to index }.toMap()
            val outlines = outlineDao.getByBook(book.id)
            // 分类标签 / 字段模板 / 常驻化标记按书籍 id 存在 DataStore，不随数据库行迁移，需一并导出
            val categories = (prefs.outlineCategories(book.id) ?: defaultOutlineKeys) +
                outlines.map { it.category }
            val distinctCategories = categories.distinct()
            val fields = distinctCategories.mapNotNull { category ->
                prefs.outlineFields(book.id, category)?.let { category to it }
            }.toMap()
            // 只导出有效章节：旧版本删分卷留下的孤儿章节不能被带进备份、在恢复后复活
            val validChapters = chapterDao.getValidByBook(book.id).sortedBy { it.sortOrder }
            val chapterIndex = validChapters.mapIndexed { index, chapter -> chapter.id to index }.toMap()
            BackupBook(
                title = book.title,
                intro = book.intro,
                coverColor = book.coverColor,
                volumePrefix = book.volumePrefix,
                chapterPrefix = book.chapterPrefix,
                groupName = book.groupId?.let { groupNames[it] }.orEmpty(),
                createdAt = book.createdAt,
                updatedAt = book.updatedAt,
                volumes = volumes.map { BackupVolume(it.title, it.sortOrder) },
                // 只导出有效章节：旧版本删分卷留下的孤儿章节不能被带进备份、在恢复后复活
                chapters = validChapters.map { chapter ->
                    BackupChapter(
                        title = chapter.title,
                        summary = chapter.summary,
                        content = chapter.content,
                        volumeIndex = chapter.volumeId?.let { volumeIndex[it] },
                        sortOrder = chapter.sortOrder,
                        createdAt = chapter.createdAt,
                        updatedAt = chapter.updatedAt
                    )
                },
                outlines = outlines.map { item ->
                    BackupOutline(
                        category = item.category,
                        tag = item.tag,
                        title = item.title,
                        content = item.content,
                        sortOrder = item.sortOrder,
                        updatable = item.updatable,
                        pinned = item.pinned
                    )
                },
                outlineCategories = distinctCategories,
                outlineFields = fields,
                styleId = book.styleId,
                volumeSummaries = exportVolumeSummaries(volumes, volumeIndex, validChapters, chapterIndex)
            )
        }
        return BackupPayload(
            exportedAt = System.currentTimeMillis(),
            appVersion = appVersionName(),
            sections = sections.filter { it in BackupSections.all },
            books = books,
            styleProfiles = if (!includeBooks) emptyList() else styleDao.getAll().map { profile ->
                BackupStyleProfile(
                    id = profile.id,
                    name = profile.name,
                    sourceType = profile.sourceType,
                    sourceMeta = profile.sourceMeta,
                    analysisJson = profile.analysisJson,
                    analysisVersion = profile.analysisVersion,
                    modelName = profile.modelName,
                    createdAt = profile.createdAt,
                    updatedAt = profile.updatedAt
                )
            },
            prompts = if (!includePrompts) emptyList() else promptDao.getAll().map { prompt ->
                BackupPrompt(
                    title = prompt.title,
                    content = prompt.content,
                    type = prompt.type.name,
                    createdAt = prompt.createdAt
                )
            },
            settings = if (!includeSettings) emptyList() else prefs.exportSettings()
        )
    }

    /**
     * 导出卷梗概：每卷只导出当前生效版 + 最近一条归档版（候选不导出）。
     * 参与章节按「备份内章节下标」记录；章节已被删除时该条参与记录被丢弃，计数按实际导出重算。
     */
    private suspend fun exportVolumeSummaries(
        volumes: List<Volume>,
        volumeIndex: Map<Long, Int>,
        validChapters: List<Chapter>,
        chapterIndex: Map<Long, Int>
    ): List<BackupVolumeSummary> {
        val result = mutableListOf<BackupVolumeSummary>()
        volumes.forEach { volume ->
            val current = volumeSummaryDao.activeByVolume(volume.id)
            val archived = volumeSummaryDao.archivedByVolume(volume.id).take(VolumeSummary.MAX_ARCHIVED)
            (listOfNotNull(current) + archived).forEach { summary ->
                val mapped = summary.sourceChapterIdList()
                    .zip(summary.sourceChapterHashList())
                    .mapNotNull { (chapterId, hash) -> chapterIndex[chapterId]?.let { it to hash } }
                result += BackupVolumeSummary(
                    volumeIndex = volumeIndex.getValue(volume.id),
                    status = summary.status,
                    sourceType = summary.sourceType,
                    modelContent = summary.modelContent,
                    userContent = summary.userContent,
                    sourceChapterIndexes = mapped.map { it.first },
                    sourceChapterHashes = mapped.map { it.second },
                    sourceChapterCount = validChapters.count { it.volumeId == volume.id },
                    processedChapterCount = mapped.size,
                    modelId = summary.modelId,
                    modelName = summary.modelName,
                    current = summary.isCurrent == true,
                    createdAt = summary.createdAt,
                    updatedAt = summary.updatedAt
                )
            }
        }
        return result
    }

    private suspend fun deleteBookRows(bookId: Long) {
        memoryChunkDao.deleteByBook(bookId)
        chapterDao.deleteByBook(bookId)
        volumeDao.deleteByBook(bookId)
        outlineDao.deleteByBook(bookId)
        // 整本覆盖恢复前先清掉旧卷梗概，避免旧版本记录挂到新分卷上
        volumeSummaryDao.deleteByBook(bookId)
        // 压缩任务不随备份恢复：覆盖旧书时一并清理，避免把上次进程残留的假任务挂到新书上
        db.volumeCompressionDao().deleteBatchesByBook(bookId)
        db.volumeCompressionDao().deleteSessionsByBook(bookId)
        bookDao.deleteById(bookId)
    }

    private suspend fun insertBook(
        book: BackupBook,
        groups: MutableList<BookGroup>,
        styleMap: Map<Long, Long>
    ): Long {
        val groupId = book.groupName.trim().takeIf { it.isNotBlank() }?.let { name ->
            groups.firstOrNull { it.name == name }?.id ?: run {
                val id = groupDao.insert(BookGroup(name = name, sortOrder = groups.size))
                groups += BookGroup(id = id, name = name, sortOrder = groups.size)
                id
            }
        }
        val now = System.currentTimeMillis()
        val volumePrefix = book.volumePrefix.ifBlank { "第%n卷" }
        val chapterPrefix = book.chapterPrefix.ifBlank { "第%n章" }
        val bookId = bookDao.insert(
            Book(
                title = book.title,
                intro = book.intro,
                coverPath = null,
                coverColor = book.coverColor,
                volumePrefix = volumePrefix,
                chapterPrefix = chapterPrefix,
                pinned = false,
                groupId = groupId,
                createdAt = book.createdAt.takeIf { it > 0 } ?: now,
                updatedAt = book.updatedAt.takeIf { it > 0 } ?: now,
                // 按恢复时建立的 id 映射换算；映射不到（档案被跳过 / 旧备份）一律视为未绑定
                styleId = styleMap[book.styleId] ?: 0
            )
        )
        val volumes = book.volumes.sortedBy { it.sortOrder }
        val volumeIds = volumes.map { volume ->
            volumeDao.insert(Volume(bookId = bookId, title = volume.title, sortOrder = volume.sortOrder))
        }
        var firstChapter: Pair<Long, String>? = null
        val chapters = book.chapters.sortedBy { it.sortOrder }
        // 卷梗概按旧备份里的章节下标引用，恢复后必须换算成新章节 id
        val chapterIds = mutableListOf<Long>()
        val chapterCountByVolume = mutableMapOf<Long, Int>()
        chapters.forEachIndexed { index, chapter ->
            val volumeId = chapter.volumeIndex?.let { volumeIds.getOrNull(it) }
            val id = chapterDao.insert(
                Chapter(
                    bookId = bookId,
                    volumeId = volumeId,
                    title = chapter.title,
                    summary = chapter.summary,
                    content = chapter.content,
                    sortOrder = index,
                    createdAt = chapter.createdAt.takeIf { it > 0 } ?: now,
                    updatedAt = chapter.updatedAt.takeIf { it > 0 } ?: now
                )
            )
            chapterIds += id
            if (volumeId != null) {
                chapterCountByVolume[volumeId] = (chapterCountByVolume[volumeId] ?: 0) + 1
            }
            if (firstChapter == null) firstChapter = id to chapter.title
        }
        // 备份里没有章节（用户清空过）时补一个默认章节，保证书本打开后仍有可编辑内容
        if (firstChapter == null) {
            val volumeId = volumeIds.firstOrNull()
                ?: volumeDao.insert(Volume(bookId = bookId, title = buildTitle(volumePrefix, 1), sortOrder = 0))
            val title = buildTitle(chapterPrefix, 1)
            val id = chapterDao.insert(
                Chapter(bookId = bookId, volumeId = volumeId, title = title, sortOrder = 0)
            )
            firstChapter = id to title
        }
        firstChapter?.let { (id, title) -> bookDao.touch(bookId, now, id, title) }
        book.outlines.forEach { item ->
            outlineDao.insert(
                OutlineItem(
                    bookId = bookId,
                    category = item.category.ifBlank { OutlineCategory.STORY.name },
                    tag = item.tag,
                    title = item.title,
                    content = item.content,
                    sortOrder = item.sortOrder,
                    updatable = item.updatable,
                    // 旧备份只有分类级常驻化：恢复时下放到该分类下的条目
                    pinned = item.pinned || item.category in book.pinnedOutlineCategories
                )
            )
        }
        // 大纲分类 / 字段模板按新书 id 写回 DataStore
        if (book.outlineCategories.isNotEmpty()) {
            prefs.setOutlineCategories(bookId, book.outlineCategories)
        }
        book.outlineFields.forEach { (category, fields) ->
            prefs.setOutlineFields(bookId, category, fields)
        }
        restoreVolumeSummaries(bookId, volumeIds, chapterIds, chapterCountByVolume, book.volumeSummaries)
        return bookId
    }

    /**
     * 恢复卷梗概：按新 volumeId / 新章节 id 重建关联，用「新章节 id + 备份里保留的生成时指纹」
     * 重算 sourceRevision，因此恢复后的过期判断与压缩当时一致。
     * 每卷只认定一条生效版（备份第一条 current 生效，其余降级为归档），内容为空的记录直接跳过。
     */
    private suspend fun restoreVolumeSummaries(
        bookId: Long,
        volumeIds: List<Long>,
        chapterIds: List<Long>,
        chapterCountByVolume: Map<Long, Int>,
        summaries: List<BackupVolumeSummary>
    ) {
        if (summaries.isEmpty()) return
        val currentTaken = mutableSetOf<Long>()
        summaries.forEach { raw ->
            val volumeId = volumeIds.getOrNull(raw.volumeIndex) ?: return@forEach
            val storedStatus = VolumeSummaryStatus.normalize(raw.status)
            if (storedStatus !in VolumeSummaryStatus.persisted) return@forEach
            if (raw.modelContent.isBlank()) return@forEach

            val sourceType = VolumeSummarySourceType.normalize(raw.sourceType)
            val mapped = raw.sourceChapterIndexes.zip(raw.sourceChapterHashes)
                .mapNotNull { (index, hash) -> chapterIds.getOrNull(index)?.let { it to hash } }
            val chapterIdsJoined = mapped.joinToString(",") { it.first.toString() }
            val hashesJoined = mapped.joinToString(",") { it.second }
            val revision = VolumeSourceRevision.revision(
                sourceType,
                mapped.map { VolumeSourceRevision.Entry(it.first, it.second) }
            )
            val isCurrent = raw.current && storedStatus == VolumeSummaryStatus.ACTIVE &&
                currentTaken.add(volumeId)
            // 备份里的 current 标记与状态冲突时以标记为准：非 current 的 ACTIVE 一律降级为归档
            val status = when {
                isCurrent -> VolumeSummaryStatus.ACTIVE
                storedStatus == VolumeSummaryStatus.ACTIVE -> VolumeSummaryStatus.ARCHIVED
                else -> storedStatus
            }
            volumeSummaryDao.insert(
                VolumeSummary(
                    bookId = bookId,
                    volumeId = volumeId,
                    status = status,
                    sourceType = sourceType,
                    modelContent = raw.modelContent,
                    userContent = raw.userContent,
                    sourceRevision = revision,
                    sourceChapterCount = chapterCountByVolume[volumeId] ?: 0,
                    processedChapterCount = mapped.size,
                    sourceChapterIds = chapterIdsJoined,
                    sourceChapterHashes = hashesJoined,
                    modelId = raw.modelId,
                    modelName = raw.modelName,
                    compressionSessionId = null,
                    isCurrent = if (isCurrent) true else null,
                    createdAt = raw.createdAt.takeIf { it > 0 } ?: System.currentTimeMillis(),
                    updatedAt = raw.updatedAt.takeIf { it > 0 } ?: System.currentTimeMillis()
                )
            )
        }
    }

    private fun writeZip(payload: BackupPayload, out: OutputStream) {
        val bytes = json.encodeToString(BackupPayload.serializer(), payload).toByteArray(Charsets.UTF_8)
        ZipOutputStream(out).use { zos ->
            zos.putNextEntry(ZipEntry(ENTRY_NAME))
            zos.write(bytes)
            zos.closeEntry()
        }
    }

    /** 从 zip 中读出清单 JSON 的字节；找不到清单或不是 zip 时抛出 [IllegalArgumentException] */
    private fun readManifest(input: InputStream): ByteArray {
        val zis = runCatching { ZipInputStream(BufferedInputStream(input)) }
            .getOrElse { throw IllegalArgumentException("不是有效的炼文炉备份文件") }
        zis.use { zip ->
            val entry = runCatching {
                var e = zip.nextEntry
                while (e != null && !e.name.equals(ENTRY_NAME, ignoreCase = true) &&
                    !e.name.endsWith(".json", ignoreCase = true)
                ) {
                    e = zip.nextEntry
                }
                e
            }.getOrElse { throw IllegalArgumentException("不是有效的炼文炉备份文件") }
            if (entry == null) throw IllegalArgumentException("不是有效的炼文炉备份文件")
            return zip.readBytes()
        }
    }

    private fun appVersionName(): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }.getOrDefault("")

    companion object {
        const val APP_ID = "lianwenlu"
        const val FORMAT_VERSION = 1
        const val ENTRY_NAME = "lianwenlu-backup.json"
    }
}
