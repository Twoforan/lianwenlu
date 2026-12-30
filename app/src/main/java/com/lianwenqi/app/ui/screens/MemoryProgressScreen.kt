package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.theme.frostedBackdrop
import com.lianwenqi.app.ui.theme.uiBorder
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lianwenqi.app.AppContainer
import com.lianwenqi.app.data.BookRepository
import com.lianwenqi.app.data.GroupFilterPage
import com.lianwenqi.app.data.SortMode
import com.lianwenqi.app.data.VectorizeProgress
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.BookGroup
import com.lianwenqi.app.ui.appViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 单本书的向量化进度概览（仅统计正文） */
data class BookMemoryProgress(
    val book: Book,
    val totalChapters: Int,
    val doneChapters: Int,
    /** 最后已向量化章节所在的卷标题（无卷时为空） */
    val lastVolumeTitle: String,
    /** 最后已向量化章节的标题 */
    val lastChapterTitle: String,
    /** 正文改动后尚未重新向量化的章节数 */
    val outdatedChapters: Int = 0
)

/** 详情页里单个章节的向量化状态 */
data class ChapterMemoryStatus(
    val id: Long,
    val title: String,
    val vectorized: Boolean,
    /** 已有向量但正文已改动，需要重新向量化 */
    val outdated: Boolean = false
)

/** 详情页里的一卷（[volumeId] 为 null 表示未分卷章节） */
data class VolumeMemoryStatus(val volumeId: Long?, val title: String, val chapters: List<ChapterMemoryStatus>)

/** 某本书的向量化详情：按卷分组展示每章是否已向量化 */
data class BookMemoryDetail(val book: Book, val volumes: List<VolumeMemoryStatus>)

class MemoryProgressViewModel(private val container: AppContainer) : ViewModel() {
    private val bookRepo: BookRepository = container.bookRepository
    private val memory = container.memoryRepository

    val books: StateFlow<List<Book>> = bookRepo.observeBooks(SortMode.TIME, false)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val persistentGroupFilter = PersistentGroupFilter(
        viewModelScope,
        container.prefs.groupFilter(GroupFilterPage.MEMORY_PROGRESS, container.appScope),
        bookRepo.observeGroups()
    )

    /** 分组列表（横向标签筛选用） */
    val groups: StateFlow<List<BookGroup>> = persistentGroupFilter.groups

    private val _progress = MutableStateFlow<List<BookMemoryProgress>>(emptyList())
    val progress: StateFlow<List<BookMemoryProgress>> = _progress

    /** 当前打开的书籍向量化详情；为空表示停留在列表页 */
    private val _detail = MutableStateFlow<BookMemoryDetail?>(null)
    val detail: StateFlow<BookMemoryDetail?> = _detail

    /** 分组筛选：null = 全部书籍，-1 = 未分组，其余为分组 id；与书架独立保存。 */
    val selectedGroupId: StateFlow<Long?> = persistentGroupFilter.selectedGroupId

    /** 正在进行的向量化进度；为空表示空闲 */
    val vectorizing = MutableStateFlow<VectorizeProgress?>(null)

    private var job: Job? = null

    init {
        viewModelScope.launch {
            books.collectLatest { _progress.value = compute() }
        }
    }

    fun selectGroup(groupId: Long?) {
        persistentGroupFilter.select(groupId)
    }

    /** 打开某本书的向量化详情（每卷每章的已向量化状态） */
    fun openDetail(bookId: Long) {
        viewModelScope.launch { _detail.value = computeDetail(bookId) }
    }

    fun closeDetail() {
        _detail.value = null
    }

    /** 更新向量化：匹配章节是否有更新，仅对变化的章节重跑 */
    fun startVectorize(bookId: Long) = runVectorizeOp {
        memory.vectorize(bookId) { vectorizing.value = it }
    }

    /** 重新向量化：删除本书全部旧向量后全量重建 */
    fun revectorize(bookId: Long) = runVectorizeOp {
        memory.revectorize(bookId) { vectorizing.value = it }
    }

    /** 重新向量化单章：删除该章旧向量后重建这一章 */
    fun revectorizeChapter(bookId: Long, chapterId: Long) = runVectorizeOp {
        memory.revectorizeChapter(bookId, chapterId) { vectorizing.value = it }
    }

    /** 串行执行一次向量化任务，结束后同时刷新列表概览与详情页状态 */
    private fun runVectorizeOp(block: suspend () -> Unit) {
        if (job?.isActive == true) return
        job = viewModelScope.launch {
            try {
                block()
            } finally {
                _progress.value = compute()
                _detail.value?.let { _detail.value = computeDetail(it.book.id) }
                vectorizing.value = null
            }
        }
    }

    private suspend fun compute(): List<BookMemoryProgress> = books.value.map { book ->
        val chapters = bookRepo.getChapters(book.id)
        val volumeTitles = bookRepo.getVolumes(book.id).associate { it.id to it.title }
        // 「已向量化」以向量块记录的正文时间为准：正文改动后旧块仍在，但必须显示为未完成，
        // 否则用户会以为自动更新生效了，实际检索仍命中旧正文
        val times = memory.vectorizedTimes(book.id)
        fun upToDate(ch: com.lianwenqi.app.data.entity.Chapter) =
            ch.content.isNotBlank() && (times[ch.id] ?: 0L) >= ch.updatedAt
        val done = chapters.filter(::upToDate)
        val outdated = chapters.count { ch ->
            ch.content.isNotBlank() && (times[ch.id] ?: 0L) > 0L && (times[ch.id] ?: 0L) < ch.updatedAt
        }
        val last = done.lastOrNull()
        BookMemoryProgress(
            book = book,
            totalChapters = chapters.size,
            doneChapters = done.size,
            lastVolumeTitle = last?.volumeId?.let { volumeTitles[it] } ?: "",
            lastChapterTitle = last?.title ?: "",
            outdatedChapters = outdated
        )
    }

    private suspend fun computeDetail(bookId: Long): BookMemoryDetail? {
        val book = books.value.firstOrNull { it.id == bookId } ?: return null
        val chapters = bookRepo.getChapters(bookId)
        val times = memory.vectorizedTimes(bookId)
        fun status(ch: com.lianwenqi.app.data.entity.Chapter): ChapterMemoryStatus {
            val vectorizedAt = times[ch.id]
            val hasContent = ch.content.isNotBlank()
            return ChapterMemoryStatus(
                id = ch.id,
                title = ch.title,
                vectorized = hasContent && vectorizedAt != null,
                outdated = hasContent && vectorizedAt != null && vectorizedAt < ch.updatedAt
            )
        }
        val sections = ArrayList<VolumeMemoryStatus>()
        bookRepo.getVolumes(bookId).forEach { v ->
            sections += VolumeMemoryStatus(v.id, v.title, chapters.filter { it.volumeId == v.id }.map(::status))
        }
        val loose = chapters.filter { it.volumeId == null }
        if (loose.isNotEmpty()) sections += VolumeMemoryStatus(null, "未分卷", loose.map(::status))
        return BookMemoryDetail(book, sections)
    }
}

/** 向量化进度：横向分组标签 + 正文进度卡片；点击书籍查看逐章状态。 */
@Composable
fun MemoryProgressScreen(onBack: () -> Unit) {
    val vm = appViewModel { MemoryProgressViewModel(it) }
    val groups by vm.groups.collectAsState()
    val progress by vm.progress.collectAsState()
    val detail by vm.detail.collectAsState()
    val selectedGroupId by vm.selectedGroupId.collectAsState()
    val vectorizing by vm.vectorizing.collectAsState()
    val palette = memorySettingsPalette(MaterialTheme.colorScheme.background.luminance() < 0.45f)
    val listState = rememberLazyListState()
    val groupScrollState = rememberScrollState()
    var askUpdate by remember { mutableStateOf<Book?>(null) }
    var askRebuild by remember { mutableStateOf<Book?>(null) }
    val filtered = progress.filter { p ->
        when (selectedGroupId) {
            null -> true
            -1L -> p.book.groupId == null
            else -> p.book.groupId == selectedGroupId
        }
    }
    val groupNames = remember(groups) { groups.associate { it.id to it.name } }
    val groupLabel = when (selectedGroupId) {
        null -> "全部书籍"
        -1L -> "未分组"
        else -> groupNames[selectedGroupId] ?: "全部书籍"
    }
    LaunchedEffect(selectedGroupId) { listState.scrollToItem(0) }

    // 详情关闭后保留列表与分组栏的位置；系统返回键先回列表。
    BackHandler(enabled = detail != null) { vm.closeDetail() }
    val opened = detail
    if (opened != null) {
        MemoryDetailPage(
            detail = opened,
            vectorizing = vectorizing,
            palette = palette,
            onBack = { vm.closeDetail() },
            onRevertChapter = { cid -> vm.revectorizeChapter(opened.book.id, cid) }
        )
        return
    }

    MemoryProgressPage("向量化进度", "管理书籍正文的长期记忆", palette, onBack) {
        MemoryProgressGroups(groups, selectedGroupId, groupScrollState, palette, vm::selectGroup)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "summary") {
                MemoryProgressSummary(
                    total = filtered.sumOf { it.totalChapters },
                    done = filtered.sumOf { it.doneChapters },
                    outdated = filtered.sumOf { it.outdatedChapters },
                    caption = "当前分组共 ${filtered.size} 本书 · 仅统计正文",
                    palette = palette
                )
            }
            if (vectorizing != null) item(key = "running") { MemoryProgressStatus(vectorizing, palette) }
            item(key = "heading") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(groupLabel, color = palette.title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text("${filtered.size} 本书", color = palette.muted, fontSize = 11.sp, modifier = Modifier.padding(start = 8.dp))
                }
            }
            if (filtered.isEmpty()) {
                item(key = "empty") {
                    MemoryProgressEmpty(
                        title = if (selectedGroupId == null) "暂无书籍" else "此分组暂无书籍",
                        description = if (selectedGroupId == null) "在书架添加书籍后，可在这里查看进度" else "切换其他分组，查看书籍的向量化进度",
                        palette = palette
                    )
                }
            } else {
                items(filtered, key = { it.book.id }) { item ->
                    MemoryProgressBookCard(
                        item = item,
                        groupName = item.book.groupId?.let { groupNames[it] } ?: "未分组",
                        busy = vectorizing != null,
                        running = vectorizing?.bookId == item.book.id,
                        palette = palette,
                        onOpen = { vm.openDetail(item.book.id) },
                        onUpdate = { askUpdate = item.book },
                        onRebuild = { askRebuild = item.book }
                    )
                }
                item(key = "hint") {
                    MemoryProgressHint("点击书籍查看逐章进度。更新向量化仅处理有变化的章节；重新向量化会删除旧向量并全量重建。梗概与大纲不参与统计。", palette)
                }
            }
        }
    }

    askUpdate?.let { book ->
        MemoryProgressConfirmation(
            title = "更新向量化",
            text = "是否更新《${book.title}》的向量化？\n\n将对比章节内容，仅对已更新的章节重新向量化，未变化的章节会自动跳过。",
            palette = palette,
            onDismiss = { askUpdate = null },
            onConfirm = { askUpdate = null; vm.startVectorize(book.id) }
        )
    }
    askRebuild?.let { book ->
        MemoryProgressConfirmation(
            title = "重新向量化",
            text = "是否重新向量化《${book.title}》？\n\n将先删除该书已有的全部向量，再按当前向量源重新建立，全书章节都会被重跑。",
            palette = palette,
            onDismiss = { askRebuild = null },
            onConfirm = { askRebuild = null; vm.revectorize(book.id) }
        )
    }
}

/** 书籍向量化详情：分卷展示，保持单章重新向量化的确认流程。 */
@Composable
private fun MemoryDetailPage(
    detail: BookMemoryDetail,
    vectorizing: VectorizeProgress?,
    palette: MemorySettingsPalette,
    onBack: () -> Unit,
    onRevertChapter: (Long) -> Unit
) {
    var askChapter by remember { mutableStateOf<ChapterMemoryStatus?>(null) }
    var collapsedVolumes by remember(detail.book.id) { mutableStateOf(emptySet<String>()) }
    val total = detail.volumes.sumOf { it.chapters.size }
    val done = detail.volumes.sumOf { s -> s.chapters.count { it.vectorized && !it.outdated } }
    val outdated = detail.volumes.sumOf { s -> s.chapters.count { it.outdated } }
    MemoryProgressPage(detail.book.title, "章节向量化详情", palette, onBack) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "summary") { MemoryProgressSummary(total, done, outdated, "按卷查看各章节的记忆状态", palette) }
            if (vectorizing != null) item(key = "running") { MemoryProgressStatus(vectorizing, palette) }
            if (total == 0) {
                item(key = "empty") { MemoryProgressEmpty("本书暂无章节", "添加正文后即可建立章节记忆", palette) }
            } else {
                detail.volumes.filter { it.chapters.isNotEmpty() }.forEach { section ->
                    val sectionKey = section.volumeId?.toString() ?: "loose"
                    val expanded = sectionKey !in collapsedVolumes
                    item(key = "vol-$sectionKey") {
                        val shape = RoundedCornerShape(10.dp)
                        Row(
                            Modifier.fillMaxWidth()
                                .clip(shape)
                                .frostedBackdrop()
                                .background(palette.card)
                                .uiBorder(1.dp, palette.border, shape)
                                .clickable(
                                    role = Role.Button,
                                    onClickLabel = if (expanded) "折叠${section.title}" else "展开${section.title}"
                                ) {
                                    collapsedVolumes = if (expanded) collapsedVolumes + sectionKey else collapsedVolumes - sectionKey
                                }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(section.title, color = palette.title, fontSize = 13.sp, lineHeight = 19.sp,
                                fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 2,
                                overflow = TextOverflow.Ellipsis)
                            Text("${section.chapters.count { it.vectorized && !it.outdated }} / ${section.chapters.size} 章",
                                color = palette.muted, fontSize = 11.sp)
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = if (expanded) "折叠" else "展开",
                                tint = palette.muted,
                                modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = if (expanded) 90f else 0f }
                            )
                        }
                    }
                    if (expanded) {
                        items(section.chapters, key = { "ch-${it.id}" }) { chapter ->
                            val shape = RoundedCornerShape(10.dp)
                            Column(Modifier.clip(shape).frostedBackdrop().background(palette.card).uiBorder(1.dp, palette.border, shape)) {
                                MemoryChapterRow(chapter, vectorizing == null, palette) { askChapter = chapter }
                            }
                        }
                    }
                }
                item(key = "hint") { MemoryProgressHint("点击章节可重新建立该章的向量，确认后会删除原有向量并重建。", palette) }
            }
        }
    }
    askChapter?.let { chapter ->
        MemoryProgressConfirmation(
            title = "重新向量化「${chapter.title}」？",
            text = "将先删除该章已有的向量，再重新建立。",
            palette = palette,
            onDismiss = { askChapter = null },
            onConfirm = { askChapter = null; onRevertChapter(chapter.id) }
        )
    }
}
