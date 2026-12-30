package com.lianwenqi.app.ui.screens

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lianwenqi.app.AppContainer
import com.lianwenqi.app.data.BookSummary
import com.lianwenqi.app.data.GroupFilterPage
import com.lianwenqi.app.data.OutlineVersionRepository
import com.lianwenqi.app.data.SortMode
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.BookGroup
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.Provider
import com.lianwenqi.app.data.entity.ProviderKey
import com.lianwenqi.app.data.style.StyleLibraryState
import com.lianwenqi.app.data.style.StyleProfileRow
import com.lianwenqi.app.data.style.StyleProfileSummaryReader
import com.lianwenqi.app.util.FileUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

/** 将排序条件与该条件实际产出的书籍列表一起交给界面，避免在旧列表上提前回顶。 */
data class ShelfBooksState(
    val books: List<BookSummary>,
    val sortMode: SortMode,
    val sortAsc: Boolean
)

@OptIn(ExperimentalCoroutinesApi::class)
class BookshelfViewModel(private val container: AppContainer) : ViewModel() {

    companion object {
        const val STYLE_UNAVAILABLE_MESSAGE = "所选文风档案已不存在，请重新选择或改为「不使用文风」"
        const val AI_MODEL_UNAVAILABLE_MESSAGE = "所选 AI 模型已不存在，请重新选择或改为「不绑定」"
        private const val BOOK_UNAVAILABLE_MESSAGE = "书籍已不存在或已被删除，无法保存修改"
    }

    private val bookRepository = container.bookRepository
    private val styleRepository = container.styleRepository
    private val configRepository = container.configRepository
    private val prefs = container.prefs

    private val styleRetry = MutableStateFlow(0)

    /**
     * 新建书籍时可选的文风档案：直接订阅 F1 的持久化档案，不使用示例数据。
     * 读取失败时为错误状态（不伪装成空列表），可由 [retryStyleProfiles] 重新订阅。
     */
    val styleLibrary: StateFlow<StyleLibraryState> = styleRetry
        .flatMapLatest {
            styleRepository.observeProfiles()
                .map { profiles ->
                    StyleLibraryState(
                        loading = false,
                        rows = profiles.map { profile ->
                            StyleProfileRow(profile, StyleProfileSummaryReader.read(profile))
                        }
                    )
                }
                // 放在内层：读取失败不终止外层重试流，重新订阅时仍会重新查询
                .catch { error ->
                    emit(
                        StyleLibraryState(
                            loading = false,
                            error = "读取文风档案失败：${error.message ?: "未知错误"}"
                        )
                    )
                }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StyleLibraryState())

    /** 重新订阅文风档案列表（加载失败或档案被删除后刷新） */
    fun retryStyleProfiles() {
        styleRetry.value++
    }

    val nightMode: StateFlow<Boolean> =
        prefs.nightMode.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** 书架背景图路径；文件不存在时视为未设置，使用默认背景 */
    val shelfBackground: StateFlow<String?> = prefs.shelfBackgroundImage
        .map { path -> path?.takeIf { File(it).isFile && File(it).length() > 0 } }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val listMode: StateFlow<Boolean> =
        prefs.listMode.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val previewMode: StateFlow<Boolean> =
        prefs.shelfPreviewMode.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val sortMode: StateFlow<String> =
        prefs.sortMode.stateIn(viewModelScope, SharingStarted.Eagerly, "TIME")

    val sortAsc: StateFlow<Boolean> =
        prefs.sortAsc.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val persistentGroupFilter = PersistentGroupFilter(
        viewModelScope,
        prefs.groupFilter(GroupFilterPage.BOOKSHELF, container.appScope),
        bookRepository.observeGroups()
    )
    val groups: StateFlow<List<BookGroup>> = persistentGroupFilter.groups

    val aiModels: StateFlow<List<AiModel>> =
        configRepository.observeModels().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val aiProviders: StateFlow<List<Provider>> =
        configRepository.observeProviders().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val aiProviderKeys: StateFlow<List<ProviderKey>> =
        configRepository.observeProviderKeys().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val shelfBooks: StateFlow<ShelfBooksState?> =
        combine(prefs.sortMode, prefs.sortAsc) { mode, asc -> SortMode.valueOf(mode) to asc }
            .distinctUntilChanged()
            .flatMapLatest { (mode, asc) ->
                bookRepository.observeBookSummaries(mode, asc).map { books ->
                    ShelfBooksState(books, mode, asc)
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** 当前筛选的分组 id，null 表示全部；按页面持久化并在分组确实删除后回退。 */
    val groupFilter: StateFlow<Long?> = persistentGroupFilter.selectedGroupId

    fun setGroupFilter(groupId: Long?) {
        persistentGroupFilter.select(groupId)
    }

    fun toggleNight() = viewModelScope.launch { prefs.setNightMode(!nightMode.value) }

    fun toggleListMode() = viewModelScope.launch { prefs.setListMode(!listMode.value) }

    fun togglePreviewMode() = viewModelScope.launch { prefs.setShelfPreviewMode(!previewMode.value) }

    fun setSort(mode: SortMode, asc: Boolean) = viewModelScope.launch {
        prefs.setSortMode(mode.name)
        prefs.setSortAsc(asc)
    }

    fun pickCover(uri: Uri, onPicked: (String?) -> Unit) {
        viewModelScope.launch {
            val path = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                FileUtil.copyToInternal(container.context, uri)
            }
            onPicked(path)
        }
    }

    /**
     * 新建书籍并保存文风绑定。
     * 先经 StyleRepository 确认所选档案仍存在；创建后回读书籍记录确认 styleId 已正确落库。
     * 失败时不回调 [onCreated]（界面不会显示创建成功），并给出明确原因。
     */
    fun createBook(
        title: String,
        intro: String,
        coverPath: String?,
        coverColor: Int,
        volumePrefix: String,
        chapterPrefix: String,
        groupId: Long?,
        styleId: Long,
        coverGlyph: String? = null,
        coverEnglish: String = "LIANWENLU",
        coverTitleMode: Int = 0,
        aiModelId: Long = 0,
        onCreated: (Long) -> Unit,
        onError: (String) -> Unit
    ) = viewModelScope.launch {
        try {
            if (styleId != 0L && styleRepository.getProfile(styleId) == null) {
                retryStyleProfiles()
                onError(STYLE_UNAVAILABLE_MESSAGE)
                return@launch
            }
            val id = bookRepository.createBook(
                title, intro, coverPath, coverColor, volumePrefix, chapterPrefix, groupId, styleId,
                coverGlyph, coverEnglish, coverTitleMode, aiModelId
            )
            val saved = bookRepository.getBook(id)
            if (saved == null || saved.styleId != styleId) {
                onError("书籍已创建，但文风绑定未能确认，请重新打开书籍检查")
                return@launch
            }
            if (saved.aiModelId != aiModelId) {
                onError("书籍已创建，但 AI 绑定未能确认，请重新打开书籍检查")
                return@launch
            }
            onCreated(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IllegalArgumentException) {
            if (e.message?.contains("文风档案") == true) {
                // 事务内档案存在性校验失败（选择后档案恰好被删除）
                retryStyleProfiles()
                onError(STYLE_UNAVAILABLE_MESSAGE)
            } else {
                onError(e.message ?: AI_MODEL_UNAVAILABLE_MESSAGE)
            }
        } catch (e: Exception) {
            onError("创建书籍失败：${e.message ?: "未知错误"}")
        }
    }

    /** 正在保存的书籍 id：避免重复点击「保存」时并发写入互相覆盖 */
    private val savingBookIds = mutableSetOf<Long>()

    /**
     * 保存书籍编辑结果（含文风换绑 / 解绑）。
     * 先读取数据库最新记录再合并表单字段，避免用打开弹窗时的旧快照覆盖其他已保存字段；
     * 由 Repository 在事务内校验书籍与目标档案仍然存在，保存后回读确认 styleId 已落库。
     * 成功才回调 [onUpdated]，失败回调 [onError] 且不关闭编辑界面，原有绑定保持不变。
     */
    fun updateBook(
        bookId: Long,
        title: String,
        intro: String,
        coverPath: String?,
        coverColor: Int,
        volumePrefix: String,
        chapterPrefix: String,
        groupId: Long?,
        styleId: Long,
        coverGlyph: String? = null,
        coverEnglish: String = "LIANWENLU",
        coverTitleMode: Int = 0,
        aiModelId: Long = 0,
        onUpdated: () -> Unit,
        onError: (String) -> Unit
    ) {
        if (bookId in savingBookIds) return
        savingBookIds += bookId
        viewModelScope.launch {
            try {
                val latest = bookRepository.getBook(bookId)
                if (latest == null) {
                    onError(BOOK_UNAVAILABLE_MESSAGE)
                    return@launch
                }
                val saved = bookRepository.updateBook(
                    latest.copy(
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
                if (!saved) {
                    onError(BOOK_UNAVAILABLE_MESSAGE)
                    return@launch
                }
                // 回读确认：以数据库中的真实结果为准，避免只改了界面状态
                val confirmed = bookRepository.getBook(bookId)
                when {
                    confirmed == null -> onError(BOOK_UNAVAILABLE_MESSAGE)
                    confirmed.styleId != styleId ->
                        onError("书籍已保存，但文风绑定未能确认，请重新打开书籍设置检查")
                    confirmed.aiModelId != aiModelId ->
                        onError("书籍已保存，但 AI 绑定未能确认，请重新打开书籍设置检查")
                    else -> onUpdated()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalArgumentException) {
                if (e.message?.contains("文风档案") == true) {
                    // 保存过程中目标档案被删除：事务已回滚，原绑定保留
                    retryStyleProfiles()
                    onError(STYLE_UNAVAILABLE_MESSAGE)
                } else {
                    onError(e.message ?: AI_MODEL_UNAVAILABLE_MESSAGE)
                }
            } catch (e: Exception) {
                onError("保存书籍失败：${e.message ?: "未知错误"}")
            } finally {
                savingBookIds -= bookId
            }
        }
    }

    fun togglePin(book: Book) = viewModelScope.launch { bookRepository.setPinned(book.id, !book.pinned) }

    fun deleteBook(bookId: Long) = viewModelScope.launch { bookRepository.deleteBook(bookId) }

    /** 批量删除所选书籍 */
    fun deleteBooks(ids: Set<Long>) = viewModelScope.launch { ids.forEach { bookRepository.deleteBook(it) } }

    private val copying = MutableStateFlow(false)
    val copyingBook: StateFlow<Boolean> = copying

    fun copyVersions(bookId: Long) = OutlineVersionRepository(container.database, prefs).observe(bookId)
        .map { Result.success(it) }
        .catch { emit(Result.failure(it)) }

    /** 书架和大纲详情共用同一复制流程。版本和分类模板在复制时一起读取。 */
    fun copyBook(
        bookId: Long,
        copyOutline: Boolean,
        copySummaries: Boolean,
        copyContent: Boolean,
        outlineVersionId: Long?,
        onError: (String) -> Unit,
        onCopied: (Long) -> Unit
    ) = viewModelScope.launch {
        if (!copying.compareAndSet(expect = false, update = true)) return@launch
        val newId = try {
            bookRepository.copyBook(bookId, copyOutline, copySummaries, copyContent, outlineVersionId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onError(if (e is IllegalArgumentException) e.message ?: "复制失败" else "复制失败，请重试")
            return@launch
        } finally {
            copying.value = false
        }
        if (newId > 0) onCopied(newId) else onError("原书已不存在，无法复制")
    }

    fun moveToGroup(bookId: Long, groupId: Long?) = viewModelScope.launch {
        bookRepository.moveToGroup(bookId, groupId)
    }

    /** 批量把所选书籍纳入分组 */
    fun moveBooksToGroup(ids: Set<Long>, groupId: Long?) = viewModelScope.launch {
        ids.forEach { bookRepository.moveToGroup(it, groupId) }
    }

    fun createGroup(name: String) = viewModelScope.launch { bookRepository.createGroup(name) }

    fun deleteGroup(id: Long) = viewModelScope.launch { bookRepository.deleteGroup(id) }

    /** 新建分组并返回新分组 id（创建书籍表单内现场建组用） */
    suspend fun createGroupAndGet(name: String): Long = bookRepository.createGroup(name)

    /** 复用阅读器的安全截断查询与分卷顺序，入口不整书载入完整正文。 */
    suspend fun firstPreviewChapterId(bookId: Long): Long? = readerOrderedChapters(
        bookRepository.observeChapters(bookId).first(),
        bookRepository.getVolumes(bookId)
    ).firstOrNull()?.id

    suspend fun chaptersOf(bookId: Long): List<Chapter> = bookRepository.getChapters(bookId)

    suspend fun volumesOf(bookId: Long) = bookRepository.getVolumes(bookId)

    suspend fun outlinesOf(bookId: Long) = container.outlineRepository.getOutline(bookId)
}
