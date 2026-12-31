package com.lianwenqi.desktop

import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.newId
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.Base64
import java.util.zip.*
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

@Serializable
internal data class BackupBook(val book: BookDraft, val meta: ShelfMeta, val group: String?, val cover: String? = null)

@Serializable
internal data class BackupPreferences(val theme: String, val night: Boolean, val policy: AssistantPromptPolicy,
                                      val compression: CompressionSettings)

@Serializable
internal data class DesktopBackup(
    val version: Int, val books: List<BackupBook>, val styles: Map<String, String>,
    val samples: StyleSampleLibrary, val templates: List<AiTemplate>, val preferences: BackupPreferences?,
    val styleReports: Map<String,String> = emptyMap()
) {
    fun selected(ids: Set<String>, names: Set<String>, prompts: Boolean, settings: Boolean,
                 outlines: Boolean, summaries: Boolean, body: Boolean): DesktopBackup {
        require(ids.isEmpty() || outlines || summaries || body) { "请至少勾选一种书稿内容。" }
        val selected = books.filter { it.book.id in ids }.map { entry ->
            val book = entry.book
            val meta = entry.meta
            entry.copy(book = book.copy(
                outlines = if (outlines) book.outlines else emptyList(),
                chapters = book.chapters.map { it.copy(summary = if (summaries) it.summary else "", content = if (body) it.content else "") }
            ), meta = meta.copy(
                outlineHistory = if (outlines) meta.outlineHistory else OutlineHistory(),
                revisionJournal = if (outlines) meta.revisionJournal.withoutApprovals() else RevisionJournal(),
                outlineTemplates = if (outlines) meta.outlineTemplates else emptyMap(),
                outlineCategoryOrder = if (outlines) meta.outlineCategoryOrder else emptyList(),
                volumeSummaries = if (summaries) meta.volumeSummaries else emptyMap(),
                summaryTags = if (summaries) meta.summaryTags else emptyMap(),
                style = meta.style.takeIf { it in names }.orEmpty()
            ))
        }
        val result = copy(books = selected, styleReports=styleReports.filterKeys{it in names}, styles = styles.filterKeys { it in names },
            samples = if (names.isEmpty()) StyleSampleLibrary() else samples.copy(samples = samples.samples.filter { it.profile in names }, definitions=samples.definitions.filter{it.profile.isBlank() || it.profile in names}),
            templates = if (prompts) templates else emptyList(), preferences = preferences.takeIf { settings })
        require(result.books.isNotEmpty() || result.styles.isNotEmpty() || result.samples.samples.isNotEmpty() ||
            result.templates.isNotEmpty() || result.preferences != null) { "请至少选择一项。" }
        return result
    }
}

internal fun backupSnapshot(library: Library, ai: AiSettings?): DesktopBackup = synchronized(library) {
    val data = library.shelfData
    val state = data.state
    val books = library.shelf().map { book ->
        val meta = data.meta(book.id)
        BackupBook(book, meta.copy(groupId = null, coverPath = null, model = "", chapterCursors = emptyMap(),
            revisionJournal = meta.revisionJournal.withoutApprovals()),
            state.groups.find { it.id == meta.groupId }?.name)
    }
    DesktopBackup(1, books, state.styles, AssistantStyles(library.root).load(), ai?.catalog?.templates.orEmpty(),
        BackupPreferences(state.themeId, state.nightMode, state.prefixPolicy, state.compression),
        state.syncedStyles.mapNotNull{(key,bound)->bound.analysis?.takeIf{bound.text==state.styles[key]}?.let{key to it}}.toMap())
}

private const val ENTRY = "lianwenlu-desktop.json"
private const val MAX_BYTES = 256L * 1024 * 1024
private fun checkSize(bytes: Long) = require(bytes <= MAX_BYTES) { "备份解压后超过 256 MiB，请分批备份。" }

@OptIn(ExperimentalSerializationApi::class)
internal fun writeBackup(path: Path, snapshot: DesktopBackup, data: ShelfData) {
    val target = path.toAbsolutePath()
    require(Files.notExists(target, java.nio.file.LinkOption.NOFOLLOW_LINKS)) { "文件已存在，请换一个名称。" }
    val temp = Files.createTempFile(target.parent, ".lwl-", ".tmp")
    try {
        var coverBytes = 0L
        val entries = snapshot.books.map { entry ->
            val cover = data.imagePath(data.meta(entry.book.id).coverPath)?.let {
                coverBytes += Files.size(it)
                checkSize(coverBytes * 4 / 3)
                Base64.getEncoder().encodeToString(Files.readAllBytes(it))
            }
            entry.copy(cover = cover)
        }
        ZipOutputStream(Files.newOutputStream(temp).buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(ENTRY))
            val output = object : FilterOutputStream(zip) {
                var count = 0L
                override fun write(b: Int) { checkSize(++count); out.write(b) }
                override fun write(b: ByteArray, off: Int, len: Int) {
                    count += len
                    checkSize(count)
                    out.write(b, off, len)
                }
            }
            Json.encodeToStream(snapshot.copy(books = entries), output)
            zip.closeEntry()
        }
        Files.move(temp, target)
    } finally { Files.deleteIfExists(temp) }
}

@OptIn(ExperimentalSerializationApi::class)
internal fun readBackup(path: Path): DesktopBackup = ZipInputStream(Files.newInputStream(path).buffered()).use { zip ->
    require(zip.nextEntry?.name == ENTRY) { "请选择炼文炉电脑端导出的备份 ZIP。" }
    val input = object : FilterInputStream(zip) {
        var count = 0L
        override fun read(): Int = super.read().also { if (it >= 0) checkSize(++count) }
        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also {
            if (it > 0) { count += it; checkSize(count) }
        }
    }
    val archive = Json.decodeFromStream<DesktopBackup>(input)
    require(input.read() == -1 && zip.nextEntry == null && archive.version == 1) { "备份版本或内容不受支持。" }
    require(archive.books.distinctBy { it.book.id }.size == archive.books.size) { "备份里有重复书稿。" }
    archive.books.forEach { it.meta.revisionJournal.checkArchives(it.book.validated()) }
    ProfileCatalog(templates = archive.templates).normalized()
    archive
}

internal fun restoreBackup(library: Library, ai: AiSettings?, backup: DesktopBackup) = synchronized(library) {
    val data = library.shelfData
    val sampleStore = AssistantStyles(library.root)
    val oldSamples = if (backup.samples != StyleSampleLibrary()) sampleStore.load() else null
    val used = (data.state.styles.keys + oldSamples?.samples.orEmpty().map { it.profile }).toMutableSet()
    fun available(name: String, names: MutableSet<String>): String {
        var key = name
        var i = 1
        while (!names.add(key)) key = "$name（" + i++ + "）"
        return key
    }
    val renamed = (backup.styles.keys + backup.samples.samples.map { it.profile }).associateWith { if(it.isBlank()) "" else available(it, used) }
    val prepared = backup.books.map { entry ->
        val cover = entry.cover?.let { data.saveSyncedCover(it, 4096) }
        entry.copy(meta = entry.meta.copy(coverPath = cover, groupId = null, model = "",
            style = renamed[entry.meta.style]?.takeIf { entry.meta.style in backup.styles }.orEmpty()))
    }
    if (backup.templates.isNotEmpty()) {
        requireNotNull(ai) { "模型配置不可用，无法恢复提示词。" }
        val titles = TemplateType.entries.associateWith { type ->
            ai.catalog.templates.filter { it.type == type }.mapTo(hashSetOf()) { it.title }
        }
        val additions = backup.templates.map { it.copy(id = newId(), title = available(it.title, titles.getValue(it.type))) }
        ai.update(ai.catalog.copy(templates = ai.catalog.templates + additions))
    }
    if (oldSamples != null) sampleStore.save(StyleSampleLibrary(
        (oldSamples.tags + backup.samples.tags).distinct(),
        oldSamples.samples + backup.samples.samples.map { it.copy(id = newId(), profile = renamed.getValue(it.profile)) },
        (oldSamples.definitions+backup.samples.definitions.map{it.copy(profile=renamed[it.profile].orEmpty())}).distinctBy{it.profile to it.name}
    ))
    data.update { state ->
        val styles = backup.styles.mapKeys { renamed.getValue(it.key) }
        val reports=backup.styleReports.mapNotNull{(key,raw)->
            val mapped=renamed[key] ?: return@mapNotNull null
            val text=styles[mapped] ?: return@mapNotNull null
            mapped to com.lianwenqi.sync.BoundStyle(mapped,text,raw)
        }.toMap()
        state.copy(styles = state.styles + styles,syncedStyles=state.syncedStyles+reports)
    }
    for (entry in prepared) {
        val group = entry.group?.let { name -> data.state.groups.find { it.name.equals(name, true) }?.id ?: data.addGroup(name) }
        data.copyDraft(entry.book, entry.meta.copy(groupId = group), true, true, true, restoring = true)
    }
    backup.preferences?.let { p ->
        data.update { it.copy(themeId = DesktopTheme.byId(p.theme).id, nightMode = p.night,
            prefixPolicy = p.policy, compression = p.compression) }
    }
}
