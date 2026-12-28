package com.lianwenqi.app.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lianwenqi.app.AppContainer
import com.lianwenqi.app.data.OutlineSnapshot
import com.lianwenqi.app.data.OutlineVersionEdits
import com.lianwenqi.app.data.OutlineVersionRepository
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.app.data.entity.Volume
import com.lianwenqi.app.data.entity.defaultOutlineKeys
import com.lianwenqi.app.util.TextTool
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class BookDetailViewModel(
    private val container: AppContainer,
    private val bookId: Long
) : ViewModel() {

    private val bookRepository = container.bookRepository
    private val outlineRepository = container.outlineRepository
    internal val versions = OutlineVersionRepository(container.database, container.prefs)
    internal val versionList = versions.observe(bookId)

    internal suspend fun restoreOutlineVersion(id: Long, expected: OutlineSnapshot) = categoryMutex.withLock {
        OutlineVersionEdits(container.database, container.prefs).restoreCurrent(bookId, id, expected)
        refreshCategories()
    }

    val book: StateFlow<Book?> =
        bookRepository.observeBook(bookId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val volumes: StateFlow<List<Volume>> =
        bookRepository.observeVolumes(bookId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val chapters: StateFlow<List<Chapter>> =
        bookRepository.observeChapters(bookId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** 正文只在章节快照更新时后台扫描，页签切换、分卷展开和列表重组直接复用结果。 */
    val chapterWordCounts: StateFlow<Map<Long, Int>> = chapters
        .map { items -> items.associate { it.id to TextTool.countWords(it.content) } }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val outline: StateFlow<List<OutlineItem>> =
        outlineRepository.observeOutline(bookId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** 当前书籍已展开的大纲条目；页面离开或 LazyColumn 回收后仍可恢复。 */
    val expandedOutlineIds: StateFlow<Set<Long>> =
        container.prefs.outlineExpandedItems(bookId)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    fun setOutlineExpanded(itemId: Long, expanded: Boolean) = viewModelScope.launch {
        container.prefs.setOutlineItemExpanded(bookId, itemId, expanded)
    }

    /** 上次在章节编辑页打开的章节（按书籍分别记录）；用于目录展开对应分卷 */
    val lastOpenedChapterId: StateFlow<Long?> =
        container.prefs.detailLastChapterId(bookId)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun updateBookDetails(title: String, intro: String) = viewModelScope.launch {
        if (title.isBlank()) return@launch
        // 读取最新记录，只修改当前表单负责的字段，保留封面、分组和文风绑定。
        val current = bookRepository.getBook(bookId) ?: return@launch
        bookRepository.updateBook(current.copy(title = title.trim(), intro = intro.trim()))
    }

    fun createVolume() = viewModelScope.launch { bookRepository.createVolume(bookId) }

    fun createChapter(volumeId: Long? = null, onCreated: (Long) -> Unit = {}) = viewModelScope.launch {
        val id = bookRepository.createChapter(bookId, volumeId)
        onCreated(id)
    }

    fun deleteChapter(chapterId: Long) = viewModelScope.launch { bookRepository.deleteChapter(bookId, chapterId) }

    fun deleteVolume(volumeId: Long) = viewModelScope.launch { bookRepository.deleteVolume(volumeId) }

    fun renameVolume(volume: Volume, title: String) =
        viewModelScope.launch { bookRepository.renameVolume(volume, title) }

    fun renameChapter(chapter: Chapter, title: String) = viewModelScope.launch {
        bookRepository.saveChapter(chapter.copy(title = title))
    }

    fun saveOutline(item: OutlineItem) = viewModelScope.launch { outlineRepository.saveOutline(item) }

    /** 大纲字段表：未保存过时返回 null，由界面套用默认字段 */
    suspend fun outlineFields(category: String): List<String>? =
        container.prefs.outlineFields(bookId, category)

    fun saveOutlineFields(category: String, names: List<String>) = viewModelScope.launch {
        container.prefs.setOutlineFields(bookId, category, names)
    }

    fun deleteOutline(id: Long) = viewModelScope.launch {
        outlineRepository.deleteOutline(id)
        container.prefs.setOutlineItemExpanded(bookId, id, expanded = false)
    }

    /** 由多选界面等待事务完成，失败时保留选择并允许重试。 */
    suspend fun deleteOutlineItems(ids: List<Long>) {
        outlineRepository.deleteOutlines(bookId, ids)
        container.prefs.removeOutlineItemsExpanded(bookId, ids.toSet())
    }

    suspend fun moveOutlineItems(ids: List<Long>, category: String) {
        val current = container.prefs.outlineCategories(bookId) ?: defaultOutlineKeys
        require(category in current) { "目标分类已不存在，请重新选择" }
        outlineRepository.moveOutlines(bookId, ids, category)
    }

    /** 切换条目的「可更新」标记；「仅可更新大纲」只处理带闪电标记的条目 */
    fun toggleOutlineUpdatable(item: OutlineItem) = viewModelScope.launch {
        outlineRepository.setOutlineUpdatable(item.id, !item.updatable)
    }

    /** 切换条目的「常驻化」标记 */
    fun toggleOutlinePinned(item: OutlineItem) = viewModelScope.launch {
        outlineRepository.setOutlinePinned(item.id, !item.pinned)
    }

    /** 整类切换「可更新」：未全部开启时全部开启，否则全部关闭 */
    fun toggleCategoryUpdatable(category: String) = viewModelScope.launch {
        val items = outlineRepository.getOutline(bookId).filter { it.category == category }
        if (items.isEmpty()) return@launch
        outlineRepository.setCategoryUpdatable(bookId, category, !items.all { it.updatable })
    }

    /** 整类切换「常驻化」：未全部开启时全部开启，否则全部关闭 */
    fun toggleCategoryPinned(category: String) = viewModelScope.launch {
        val items = outlineRepository.getOutline(bookId).filter { it.category == category }
        if (items.isEmpty()) return@launch
        outlineRepository.setCategoryPinned(bookId, category, !items.all { it.pinned })
    }

    /** 把某个大纲条目移动到另一个分类标签下 */
    fun moveOutline(item: OutlineItem, category: String) = viewModelScope.launch {
        if (category == item.category) return@launch
        outlineRepository.saveOutline(item.copy(category = category))
    }

    // ---------------- 大纲分类标签 ----------------

    /** 当前书籍的大纲分类标签（存储值有序列表） */
    private val _categories = MutableStateFlow(defaultOutlineKeys)
    val categories: StateFlow<List<String>> = _categories.asStateFlow()
    private val categoryMutex = Mutex()

    init {
        viewModelScope.launch {
            // 外部写入大纲后，存活的书籍页也要补齐新分类；正文和标记变化无需重复刷新。
            outlineRepository.observeOutline(bookId)
                .map { items -> items.map { it.category }.toSet() }
                .distinctUntilChanged()
                .collect { categoryMutex.withLock { refreshCategories() } }
        }
    }

    /** 调用方持有 categoryMutex，避免分类删除/重命名尚未完成时补回旧分类。 */
    private suspend fun refreshCategories() {
        val stored = container.prefs.outlineCategories(bookId) ?: defaultOutlineKeys
        // 兼容历史/异常数据：数据库里已有、但标签列表缺失的分类自动补回，避免条目不可见
        val missing = outlineRepository.getOutline(bookId)
            .map { it.category }
            .filter { it.isNotBlank() && it !in stored }
            .distinct()
        if (missing.isEmpty()) {
            _categories.value = stored
        } else {
            val merged = stored + missing
            container.prefs.setOutlineCategories(bookId, merged)
            _categories.value = merged
        }
    }

    fun addCategory(label: String) = viewModelScope.launch {
        categoryMutex.withLock {
            val name = label.trim()
            if (name.isEmpty()) return@withLock
            val current = container.prefs.outlineCategories(bookId) ?: defaultOutlineKeys
            if (name in current) return@withLock
            container.prefs.setOutlineCategories(bookId, current + name)
            refreshCategories()
        }
    }

    /** 删除一个分类标签，并移除该标签下的全部条目 */
    fun deleteCategory(key: String) = viewModelScope.launch {
        categoryMutex.withLock {
            val current = container.prefs.outlineCategories(bookId) ?: defaultOutlineKeys
            val deletedItemIds = outlineRepository.getOutline(bookId)
                .filter { it.category == key }
                .map { it.id }
                .toSet()
            container.prefs.setOutlineCategories(bookId, current - key)
            outlineRepository.deleteOutlineByCategory(bookId, key)
            container.prefs.removeOutlineItemsExpanded(bookId, deletedItemIds)
            refreshCategories()
        }
    }

    /** 重命名一个分类标签，同步迁移该标签下的条目并保留字段模板 */
    fun renameCategory(oldKey: String, newLabel: String) = viewModelScope.launch {
        categoryMutex.withLock {
            val name = newLabel.trim()
            val current = container.prefs.outlineCategories(bookId) ?: defaultOutlineKeys
            if (name.isEmpty() || name == oldKey || name in current) return@withLock
            container.prefs.setOutlineCategories(bookId, current.map { if (it == oldKey) name else it })
            // 字段模板跟随新分类名，避免重命名后新增条目回落到默认字段
            val fields = container.prefs.outlineFields(bookId, oldKey) ?: defaultOutlineFields(oldKey)
            container.prefs.setOutlineFields(bookId, name, fields)
            outlineRepository.renameOutlineCategory(bookId, oldKey, name)
            refreshCategories()
        }
    }

    /** 排序：按传入的 id 顺序重排分卷 */
    fun reorderVolumeIds(ids: List<Long>) = viewModelScope.launch {
        val byId = volumes.value.associateBy { it.id }
        val ordered = ids.mapNotNull { byId[it] }
        if (ordered.size >= 2) bookRepository.reorderVolumes(ordered)
    }

    /** 排序：按传入的 id 顺序重排章节 */
    fun reorderChapterIds(ids: List<Long>) = viewModelScope.launch {
        if (ids.size >= 2) bookRepository.reorderChapters(ids)
    }

    // ---------------- 章节批量管理 ----------------

    /** 批量删除所选章节 */
    fun deleteChapters(ids: List<Long>) = viewModelScope.launch {
        if (ids.isNotEmpty()) bookRepository.deleteChapters(bookId, ids)
    }

    /** 把所选章节移动到指定分卷（volumeId 为 null 表示未分卷） */
    fun moveChaptersToVolume(ids: List<Long>, volumeId: Long?) = viewModelScope.launch {
        if (ids.isNotEmpty()) bookRepository.moveChaptersToVolume(bookId, ids, volumeId)
    }

    /** 新建分卷并把所选章节移入 */
    fun createVolumeAndMoveChapters(ids: List<Long>) = viewModelScope.launch {
        val vid = bookRepository.createVolume(bookId)
        if (ids.isNotEmpty()) bookRepository.moveChaptersToVolume(bookId, ids, vid)
    }

    /** 把所选章节按顺序合并为一章 */
    fun mergeChapters(ids: List<Long>) = viewModelScope.launch {
        if (ids.size >= 2) bookRepository.mergeChapters(bookId, ids)
    }

    /** 章节序号重排：只重排 [volumeId] 所在分卷（null 表示未分卷章节） */
    fun renumberChapters(volumeId: Long?) = viewModelScope.launch {
        bookRepository.renumberChapters(bookId, volumeId)
    }
}
