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
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** 备份文件里的书籍：只保留大纲 / 正文 / 梗概等文学数据，不含会话、模型与向量 */
@Serializable
data class BackupBook(
    val title: String,
    val intro: String = "",
    val coverColor: Int = 0,
    /** 内置封面绘制参数；不保存生成后的图片 */
    val coverGlyph: String? = null,
    val coverEnglish: String = "LIANWENLU",
    val coverTitleMode: Int = 0,
    /** 导入封面图片在 ZIP 中的相对条目名；旧备份缺省为空 */
    val coverImageEntry: String? = null,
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
    val volumeSummaries: List<BackupVolumeSummary> = emptyList(),
    val outlineVersions: List<BackupOutlineVersion> = emptyList(),
    val archivedOutlines: List<OutlineItem> = emptyList()
)

/** 仅携带大纲。卷、章与条目的来源 ID 只用于在这本书内重新建立关联。 */
@Serializable
data class BackupOutlineVersion(val info: OutlineVersionInfo, val snapshot: OutlineSnapshot)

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
    val sortOrder: Int = 0,
    val sourceId: Long = 0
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
    val updatedAt: Long = 0,
    val sourceId: Long = 0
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
    val pinned: Boolean = false,
    val sourceId: Long = 0
)

/** 备份可勾选的分区：书籍内容 / 提示词库 / 系统设置 / 文风方案 */
object BackupSections {
    const val BOOKS = "books"
    const val PROMPTS = "prompts"
    const val SETTINGS = "settings"

    const val STYLES = "styles"

    val all: List<String> = listOf(BOOKS, PROMPTS, SETTINGS, STYLES)
}

/** 书籍备份中的可选内容；书名、卷章结构与封面配置始终随书籍记录导出。 */
object BackupBookContentSections {
    const val OUTLINES = "outlines"
    const val CHAPTER_SUMMARIES = "chapterSummaries"
    const val CHAPTER_CONTENT = "chapterContent"
    const val VOLUME_SUMMARIES = "volumeSummaries"

    val all: Set<String> = setOf(OUTLINES, CHAPTER_SUMMARIES, CHAPTER_CONTENT, VOLUME_SUMMARIES)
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
    val settings: List<BackupPreference> = emptyList(),
    /**
     * 本备份选中的书籍内容分区。null 表示旧版完整备份；空集合表示只含书籍基础信息。
     * 书籍列表的章节骨架仍保留，以便恢复卷章关系；未勾选的梗概或正文内容为空。
     */
    val bookContentSections: List<String>? = null,
    /** 只在读取备份时暂存 ZIP 封面附件的安全缓存路径；不会序列化进清单。 */
    @kotlinx.serialization.Transient
    val coverAssetPaths: Map<String, String> = emptyMap()
)

/** 恢复结果：新建 / 覆盖 / 跳过的书籍数量，以及提示词与系统设置的恢复情况 */
data class RestoreResult(
    val created: Int,
    val replaced: Int,
    val skipped: Int,
    val prompts: Int = 0,
    val settingsRestored: Int = 0,
    val styleProfiles: Int = 0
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
    private val versions = OutlineVersionRepository(db, prefs)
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

    /** 导出勾选的分区、书籍与书籍内容到缓存目录下的 zip，供「分享」使用 */
    suspend fun createBackupZip(
        sections: Set<String> = BackupSections.all.toSet(),
        selectedBookIds: Set<Long>? = null,
        bookContentSections: Set<String>? = null,
        selectedStyleProfileIds: Set<Long>? = null
    ): File {
        val payload = exportPayload(sections, selectedBookIds, bookContentSections, selectedStyleProfileIds)
        // 与 FileProvider 的 cache-path「exports/」保持一致，分享时才能取到可读 Uri
        val dir = File(context.cacheDir, "exports").apply {
            com.lianwenqi.app.data.storage.StorageFileSafety.retainDirectoryForProcess(this)
            mkdirs()
        }
        val file = File(dir, defaultFileName())
        BufferedOutputStream(file.outputStream()).use { writeZip(payload, it) }
        return file
    }

    /** 导出勾选的分区、书籍与书籍内容并直接写入用户选择的保存位置（SAF） */
    suspend fun writeBackupTo(
        uri: Uri,
        sections: Set<String> = BackupSections.all.toSet(),
        selectedBookIds: Set<Long>? = null,
        bookContentSections: Set<String>? = null,
        selectedStyleProfileIds: Set<Long>? = null
    ): Int {
        val payload = exportPayload(sections, selectedBookIds, bookContentSections, selectedStyleProfileIds)
        val out = context.contentResolver.openOutputStream(uri)
            ?: throw IOException("无法写入所选位置")
        BufferedOutputStream(out).use { writeZip(payload, it) }
        return payload.books.size
    }

    /** 读取并校验备份文件；封面附件只解压到随机缓存目录，不采用 ZIP 内路径作为本地路径。 */
    suspend fun readBackup(uri: Uri): BackupPayload {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IllegalArgumentException("无法读取所选文件")
        val tempDir = File(context.cacheDir, "backup-cover-import-${UUID.randomUUID()}")
        val extracted = mutableMapOf<String, String>()
        try {
            tempDir.mkdirs()
            var manifestBytes: ByteArray? = null
            var totalCoverBytes = 0L
            ZipInputStream(BufferedInputStream(input)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    when {
                        entry.isDirectory && entry.name == "covers/" -> Unit
                        (entry.name.equals(ENTRY_NAME, ignoreCase = true) ||
                            entry.name.endsWith(".json", ignoreCase = true)) && manifestBytes == null -> {
                            manifestBytes = readEntryLimited(zip, MAX_MANIFEST_BYTES)
                        }
                        COVER_ENTRY_REGEX.matches(entry.name) -> {
                            require(entry.name !in extracted) { "备份 ZIP 中存在重复的封面附件" }
                            val bytes = readEntryLimited(zip, MAX_COVER_BYTES)
                            totalCoverBytes += bytes.size
                            if (totalCoverBytes > MAX_TOTAL_COVER_BYTES) {
                                throw IllegalArgumentException("备份中的封面附件总量过大")
                            }
                            val target = File(tempDir, "cover_${extracted.size}.img")
                            target.writeBytes(bytes)
                            extracted[entry.name] = target.absolutePath
                        }
                        else -> throw IllegalArgumentException("备份 ZIP 中含有不支持的文件条目")
                    }
                    zip.closeEntry()
                }
            }
            val bytes = manifestBytes ?: throw IllegalArgumentException("备份 ZIP 中找不到数据清单")
            val parsed = runCatching { json.decodeFromString<BackupPayload>(bytes.decodeToString()) }
                .getOrElse { throw IllegalArgumentException("备份文件内容已损坏，无法解析") }
            if (parsed.app != APP_ID || parsed.format < 1) {
                throw IllegalArgumentException("不是有效的炼文炉备份文件")
            }
            if (parsed.books.isEmpty() && parsed.styleProfiles.isEmpty() &&
                parsed.prompts.isEmpty() && parsed.settings.isEmpty()
            ) {
                throw IllegalArgumentException("备份文件里没有可恢复的数据")
            }
            val referencedCoverEntries = parsed.books.mapNotNull { it.coverImageEntry }.toSet()
            if (referencedCoverEntries.any { !COVER_ENTRY_REGEX.matches(it) || it !in extracted }) {
                throw IllegalArgumentException("备份中的导入封面附件缺失或路径无效")
            }
            val usedAssets = extracted.filterKeys { it in referencedCoverEntries }
            extracted.filterKeys { it !in referencedCoverEntries }.values.forEach { File(it).delete() }
            if (usedAssets.isEmpty()) tempDir.deleteRecursively()
            return parsed.copy(coverAssetPaths = usedAssets)
        } catch (error: Throwable) {
            tempDir.deleteRecursively()
            throw error
        }
    }

    /** 清理读取备份时暂存的封面文件（取消恢复、恢复完成或失败后调用）。 */
    fun cleanupImportedCoverFiles(payload: BackupPayload) {
        val paths = payload.coverAssetPaths.values.map(::File)
        paths.forEach { it.delete() }
        paths.mapNotNull { it.parentFile }.distinct().forEach { it.delete() }
    }

    /** 备份实际包含的分区；旧备份没有 sections 字段时按内容推断 */
    fun availableSections(payload: BackupPayload): Set<String> = BackupStyleSelection.availableSections(payload)

    /** 与现有书籍重名的书名（恢复前用于询问是否覆盖） */
    suspend fun conflictTitles(payload: BackupPayload, bookTitles: Set<String>? = null): List<String> =
        payload.books.map { it.title.trim() }
            .filter { it.isNotBlank() && (bookTitles == null || it in bookTitles) }
            .distinct()
            .filter { title -> bookDao.findByTitle(title) != null }

    /**
     * 恢复：只恢复 [sections] 和 [bookTitles] 中勾选的内容。
     * 同名书籍可整体覆盖或跳过；封面文件先写入应用私有目录，数据库事务失败时清理新文件。
     */
    suspend fun restore(
        payload: BackupPayload,
        overwrite: Boolean,
        sections: Set<String> = availableSections(payload),
        bookTitles: Set<String>? = null,
        selectedStyleProfileIndexes: Set<Int>? = null
    ): RestoreResult {
        val restoreSettings = BackupSections.SETTINGS in sections && payload.settings.isNotEmpty()
        if (restoreSettings) prefs.importSettings(payload.settings)
        val restoredPrompts = if (BackupSections.PROMPTS in sections && payload.prompts.isNotEmpty()) {
            restorePrompts(payload.prompts)
        } else 0
        val selectedBooks = if (BackupSections.BOOKS !in sections) emptyList() else payload.books.filter { raw ->
            bookTitles == null || raw.title.trim() in bookTitles
        }
        val profileIndexes = BackupStyleSelection.restoreIndexes(payload, sections, bookTitles, selectedStyleProfileIndexes)
        val selectedProfiles = payload.styleProfiles.filterIndexed { index, _ -> index in profileIndexes }
        val createdCoverFiles = mutableListOf<File>()
        val replacedCoverPaths = mutableListOf<String>()
        val books = if (selectedBooks.isNotEmpty() || selectedProfiles.isNotEmpty()) {
            try {
                db.withTransaction {
                    val groups = groupDao.getAll().toMutableList()
                    val restoredStyles = restoreStyleProfiles(selectedProfiles)
                    val styleMap = restoredStyles.idMap
                    var created = 0
                    var replaced = 0
                    var skipped = 0
                    selectedBooks.forEach { raw ->
                        val title = raw.title.trim()
                        if (title.isBlank()) return@forEach
                        val existing = bookDao.findByTitle(title)
                        if (existing != null) {
                            if (!overwrite) {
                                skipped++
                                return@forEach
                            }
                            existing.coverPath?.let(replacedCoverPaths::add)
                            deleteBookRows(existing.id)
                            replaced++
                        } else {
                            created++
                        }
                        insertBook(raw.copy(title = title), groups, styleMap, payload.coverAssetPaths, createdCoverFiles)
                    }
                    RestoreResult(
                        created = created,
                        replaced = replaced,
                        skipped = skipped,
                        styleProfiles = restoredStyles.count
                    )
                }
            } catch (error: Throwable) {
                createdCoverFiles.forEach { it.delete() }
                throw error
            }
        } else {
            RestoreResult(created = 0, replaced = 0, skipped = 0)
        }
        // 复制书籍可能共用同一封面路径；覆盖一本书后仍被引用的图片必须保留。
        val referencedCovers = bookDao.getAll().mapNotNull { book ->
            book.coverPath?.let { runCatching { File(it).canonicalPath }.getOrNull() }
        }.toSet()
        replacedCoverPaths.distinct().forEach { path ->
            if (runCatching { File(path).canonicalPath }.getOrNull() !in referencedCovers) {
                deleteImportedCoverFile(path)
            }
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
    private data class RestoredStyles(val idMap: Map<Long, Long>, val count: Int)

    private suspend fun restoreStyleProfiles(profiles: List<BackupStyleProfile>): RestoredStyles {
        val idMap = mutableMapOf<Long, Long>()
        val restoredIds = mutableSetOf<Long>()
        profiles.forEach { raw ->
            val name = raw.name.trim()
            if (name.isBlank()) return@forEach
            val existing = styleDao.findByName(name)
            if (existing != null) {
                if (raw.id != 0L) idMap[raw.id] = existing.id
                restoredIds += existing.id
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
            restoredIds += newId
        }
        return RestoredStyles(idMap, restoredIds.size)
    }

    private suspend fun exportPayload(
        sections: Set<String>,
        selectedBookIds: Set<Long>?,
        requestedBookContentSections: Set<String>?,
        selectedStyleProfileIds: Set<Long>?
    ): BackupPayload {
        val includeBooks = BackupSections.BOOKS in sections
        val includePrompts = BackupSections.PROMPTS in sections
        val includeSettings = BackupSections.SETTINGS in sections
        val includeStyles = BackupSections.STYLES in sections
        val contentSections = (requestedBookContentSections ?: BackupBookContentSections.all)
            .intersect(BackupBookContentSections.all)
        val groupNames = groupDao.getAll().associate { it.id to it.name }
        val selectedBooks = if (!includeBooks) emptyList() else bookDao.getAll()
            .filter { selectedBookIds == null || it.id in selectedBookIds }
        val coverAssets = mutableMapOf<String, String>()
        var totalCoverBytes = 0L
        val books = selectedBooks.mapIndexed { bookIndex, book ->
            val volumes = volumeDao.getByBook(book.id).sortedBy { it.sortOrder }
            val volumeIndex = volumes.mapIndexed { index, volume -> volume.id to index }.toMap()
            val includeOutlines = BackupBookContentSections.OUTLINES in contentSections
            // A plan can archive multiple rows at once. Never mix pre- and post-commit identities in one export.
            val (outlines, archived, history) = if (includeOutlines) db.withTransaction {
                Triple(outlineDao.getByBook(book.id), outlineDao.archived(book.id),
                    versions.list(book.id).map { BackupOutlineVersion(it, versions.load(book.id, it.id)) })
            } else Triple(emptyList(), emptyList(), emptyList())
            // 分类标签 / 字段模板 / 常驻化标记按书籍 id 存在 DataStore，不随数据库行迁移，需一并导出
            val categories = if (includeOutlines) {
                (prefs.outlineCategories(book.id) ?: defaultOutlineKeys) + outlines.map { it.category }
            } else emptyList()
            val distinctCategories = categories.distinct()
            val fields = if (!includeOutlines) emptyMap() else distinctCategories.mapNotNull { category ->
                prefs.outlineFields(book.id, category)?.let { category to it }
            }.toMap()
            val pinnedCategories = if (includeOutlines) prefs.pinnedOutlineCategories(book.id) else emptySet()
            // 只导出有效章节：旧版本删分卷留下的孤儿章节不能被带进备份、在恢复后复活
            val validChapters = chapterDao.getValidByBook(book.id).sortedBy { it.sortOrder }
            val chapterIndex = validChapters.mapIndexed { index, chapter -> chapter.id to index }.toMap()
            val coverEntry = book.coverPath?.takeIf { it.isNotBlank() }?.let { path ->
                val coverRoot = File(context.filesDir, "covers").canonicalFile.path + File.separator
                val coverFile = File(path).canonicalFile
                if (!coverFile.isFile || !coverFile.path.startsWith(coverRoot)) {
                    throw IOException("《${book.title}》的导入封面文件不存在或不在应用封面目录中，无法完整备份")
                }
                val coverSize = coverFile.length()
                totalCoverBytes += coverSize
                if (coverSize > MAX_COVER_BYTES || totalCoverBytes > MAX_TOTAL_COVER_BYTES) {
                    throw IOException("所选书籍的封面附件过大，请减少所选书籍或更换较小的封面")
                }
                val entry = "covers/cover_${bookIndex}.img"
                coverAssets[entry] = coverFile.path
                entry
            }
            BackupBook(
                title = book.title,
                intro = book.intro,
                coverColor = book.coverColor,
                coverGlyph = book.coverGlyph,
                coverEnglish = book.coverEnglish,
                coverTitleMode = book.coverTitleMode,
                coverImageEntry = coverEntry,
                volumePrefix = book.volumePrefix,
                chapterPrefix = book.chapterPrefix,
                groupName = book.groupId?.let { groupNames[it] }.orEmpty(),
                createdAt = book.createdAt,
                updatedAt = book.updatedAt,
                volumes = volumes.map { BackupVolume(it.title, it.sortOrder, it.id) },
                // 卷章标题和顺序保留为关系骨架，正文与梗概按选项独立省略
                chapters = validChapters.map { chapter ->
                    BackupChapter(
                        title = chapter.title,
                        summary = chapter.summary.takeIf {
                            BackupBookContentSections.CHAPTER_SUMMARIES in contentSections
                        }.orEmpty(),
                        content = chapter.content.takeIf {
                            BackupBookContentSections.CHAPTER_CONTENT in contentSections
                        }.orEmpty(),
                        volumeIndex = chapter.volumeId?.let { volumeIndex[it] },
                        sortOrder = chapter.sortOrder,
                        createdAt = chapter.createdAt,
                        updatedAt = chapter.updatedAt,
                        sourceId = chapter.id
                    )
                },
                archivedOutlines = archived,
                outlines = outlines.map { item ->
                    BackupOutline(
                        category = item.category,
                        tag = item.tag,
                        title = item.title,
                        content = item.content,
                        sortOrder = item.sortOrder,
                        updatable = item.updatable,
                        pinned = item.pinned,
                        sourceId = item.id
                    )
                },
                outlineCategories = distinctCategories,
                pinnedOutlineCategories = pinnedCategories.toList(),
                outlineFields = fields,
                outlineVersions = history,
                styleId = book.styleId,
                volumeSummaries = if (BackupBookContentSections.VOLUME_SUMMARIES in contentSections) {
                    exportVolumeSummaries(volumes, volumeIndex, validChapters, chapterIndex)
                } else emptyList()
            )
        }
        val requiredStyleIds = books.map { it.styleId }.filter { it > 0L }.toSet()
        val profiles = styleDao.getAll().filter { profile ->
            profile.id in requiredStyleIds ||
                (includeStyles && (selectedStyleProfileIds == null || profile.id in selectedStyleProfileIds) &&
                    BackupStyleSelection.isAnalyzed(profile)) ||
                (includeBooks && !includeStyles && selectedBookIds == null && selectedStyleProfileIds == null)
        }
        val exportedSections = sections.filter { it in BackupSections.all }.toMutableSet()
        if (profiles.isNotEmpty()) exportedSections += BackupSections.STYLES
        return BackupPayload(
            exportedAt = System.currentTimeMillis(),
            appVersion = appVersionName(),
            sections = exportedSections.toList(),
            books = books,
            styleProfiles = profiles.map { profile ->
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
            settings = if (!includeSettings) emptyList() else prefs.exportSettings(),
            bookContentSections = contentSections.toList(),
            coverAssetPaths = coverAssets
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

    private fun restoreCoverFile(
        entryName: String?,
        coverAssetPaths: Map<String, String>,
        createdCoverFiles: MutableList<File>
    ): String? {
        if (entryName == null) return null
        require(COVER_ENTRY_REGEX.matches(entryName)) { "备份中的封面附件路径无效" }
        val source = File(coverAssetPaths[entryName] ?: throw IOException("备份中的封面附件缺失"))
        if (!source.isFile) throw IOException("备份中的封面附件不可读取")
        val coverDir = File(context.filesDir, "covers").apply { mkdirs() }
        val target = File(coverDir, "cover_restore_${UUID.randomUUID()}.jpg")
        source.copyTo(target, overwrite = false)
        createdCoverFiles += target
        return target.absolutePath
    }

    /** 仅删除由本应用 covers 目录管理的导入封面，避免触碰任意外部路径。 */
    private fun deleteImportedCoverFile(path: String) {
        runCatching {
            val coverRoot = File(context.filesDir, "covers").canonicalFile.path + File.separator
            val file = File(path).canonicalFile
            if (file.path.startsWith(coverRoot)) file.delete()
        }
    }

    private suspend fun insertBook(
        book: BackupBook,
        groups: MutableList<BookGroup>,
        styleMap: Map<Long, Long>,
        coverAssetPaths: Map<String, String>,
        createdCoverFiles: MutableList<File>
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
                coverPath = restoreCoverFile(book.coverImageEntry, coverAssetPaths, createdCoverFiles),
                coverColor = book.coverColor,
                coverGlyph = book.coverGlyph,
                coverEnglish = book.coverEnglish,
                coverTitleMode = book.coverTitleMode,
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
        val outlineIds = mutableMapOf<Long, Long>()
        book.outlines.forEach { item ->
            val newId = outlineDao.insert(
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
            if (item.sourceId > 0) require(outlineIds.put(item.sourceId, newId) == null) { "备份中存在重复的大纲标识" }
        }
        val activeIds = outlineIds.toMap()
        book.archivedOutlines.forEach { item ->
            val main = requireNotNull(item.archivedTo) { "归档状态缺失" }
            val newId = outlineDao.insert(item.copy(id = 0, bookId = bookId, archivedTo = activeIds[main] ?: 0L))
            require(item.id > 0 && outlineIds.put(item.id, newId) == null) { "备份中存在重复的归档标识" }
        }
        if (book.outlineVersions.isNotEmpty()) {
            restoreOutlineVersions(
                bookId, book.outlineVersions, outlineIds,
                volumes.map { it.sourceId }.zip(volumeIds).filter { it.first > 0 }.toMap(),
                chapters.map { it.sourceId }.zip(chapterIds).filter { it.first > 0 }.toMap()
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

    private suspend fun restoreOutlineVersions(
        bookId: Long,
        records: List<BackupOutlineVersion>,
        outlineIds: MutableMap<Long, Long>,
        volumeIds: Map<Long, Long>,
        chapterIds: Map<Long, Long>
    ) {
        // 删除过的卷保留独立分组。负值不会指向新卷，也不会被当作手动保存的版本。
        val missingVolumes = mutableMapOf<Long, Long>()
        records.sortedBy { it.info.id }.forEach { (info, snapshot) ->
            val volumeId = info.volumeId?.let { old ->
                volumeIds[old] ?: missingVolumes.getOrPut(old) { -(missingVolumes.size + 1L) }
            }
            val rows = snapshot.items.map { old ->
                require(old.id > 0) { "备份中的大纲标识无效" }
                // 只存在于旧版本的条目也要预留本库的新 ID，避免恢复时和其他书的条目冲突。
                val id = outlineIds.getOrPut(old.id) {
                    val reserved = outlineDao.insert(OutlineItem(bookId = bookId, title = ""))
                    outlineDao.deleteById(reserved)
                    reserved
                }
                old.copy(id = id, bookId = bookId)
            }
            versions.restore(
                info.copy(bookId = bookId, volumeId = volumeId),
                snapshot.copy(items = rows, volumeIds = snapshot.volumeIds.mapNotNull(volumeIds::get),
                    chapterIds = snapshot.chapterIds.mapNotNull(chapterIds::get))
            )
        }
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
        require(bytes.size <= MAX_MANIFEST_BYTES) { "备份内容过大，请分批选择书籍备份" }
        ZipOutputStream(out).use { zos ->
            zos.putNextEntry(ZipEntry(ENTRY_NAME))
            zos.write(bytes)
            zos.closeEntry()
            payload.coverAssetPaths.forEach { (entryName, rawPath) ->
                if (!COVER_ENTRY_REGEX.matches(entryName)) {
                    throw IOException("封面附件路径无效")
                }
                val cover = File(rawPath)
                if (!cover.isFile) throw IOException("导入封面文件已不存在")
                zos.putNextEntry(ZipEntry(entryName))
                cover.inputStream().use { input -> input.copyTo(zos) }
                zos.closeEntry()
            }
        }
    }

    /** 限制单个 ZIP 条目实际解压字节数，避免只信任不可靠的 ZipEntry.size。 */
    private fun readEntryLimited(input: InputStream, maxBytes: Int): ByteArray {
        val output = ByteArrayOutputStream(minOf(maxBytes, 16 * 1024))
        val buffer = ByteArray(8 * 1024)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            if (total > maxBytes) throw IllegalArgumentException("备份文件中的条目过大")
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private fun appVersionName(): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }.getOrDefault("")

    companion object {
        const val APP_ID = "lianwenlu"
        const val FORMAT_VERSION = 2
        const val ENTRY_NAME = "lianwenlu-backup.json"
        private const val MAX_MANIFEST_BYTES = 256 * 1024 * 1024
        private const val MAX_COVER_BYTES = 25 * 1024 * 1024
        private const val MAX_TOTAL_COVER_BYTES = 100L * 1024 * 1024
        private val COVER_ENTRY_REGEX = Regex("covers/cover_[0-9]+\\.img")
    }
}
