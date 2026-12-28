package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.theme.overlayColor
import com.lianwenqi.app.ui.theme.surfaceElevation
import androidx.compose.foundation.BorderStroke
import com.lianwenqi.app.ui.theme.decorativeBorder
import com.lianwenqi.app.ui.theme.uiBorder
import com.lianwenqi.app.ui.theme.uiBorderStroke
import com.lianwenqi.app.ui.components.revealOnIme
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.R
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.OutlineCategory
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.app.data.OUTLINE_HEAD_LABEL
import com.lianwenqi.app.data.decodeOutlineFields
import com.lianwenqi.app.data.encodeOutlineFields
import com.lianwenqi.app.data.isStructuredOutlineContent
import com.lianwenqi.app.data.outlineDisplayName
import com.lianwenqi.app.data.entity.Volume
import com.lianwenqi.app.data.entity.VolumeCompressionStatus
import com.lianwenqi.app.data.entity.outlineCategoryLabel
import com.lianwenqi.app.data.volume.hasOpenSuggestions
import com.lianwenqi.app.ui.appViewModel
import com.lianwenqi.app.ui.components.BookCover
import com.lianwenqi.app.ui.components.BookFormDialog
import com.lianwenqi.app.ui.components.DeleteConfirmDialog
import com.lianwenqi.app.util.ExportUtil
import com.lianwenqi.app.util.TextTool
import kotlinx.coroutines.launch

/** 全屏排序页的排序对象 */
private sealed interface SortTarget {
    object Volumes : SortTarget
    data class Chapters(val volumeId: Long?, val volumeTitle: String) : SortTarget
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun BookDetailScreen(
    bookId: Long,
    onBack: () -> Unit,
    onOpenChapter: (Long) -> Unit
) {
    val vm = appViewModel(key = "book-$bookId") { BookDetailViewModel(it, bookId) }
    val shelfVm = appViewModel { BookshelfViewModel(it) }
    val context = LocalContext.current
    val book by vm.book.collectAsState()
    val bookGroups by shelfVm.groups.collectAsState()
    val styleLibrary by shelfVm.styleLibrary.collectAsState()
    val aiModels by shelfVm.aiModels.collectAsState()
    val aiProviders by shelfVm.aiProviders.collectAsState()
    val aiProviderKeys by shelfVm.aiProviderKeys.collectAsState()
    val volumes by vm.volumes.collectAsState()
    val chapters by vm.chapters.collectAsState()
    val chapterWordCounts by vm.chapterWordCounts.collectAsState()
    val totalWords = remember(chapterWordCounts) { chapterWordCounts.values.sum() }
    val outline by vm.outline.collectAsState()
    val expandedOutlineIds by vm.expandedOutlineIds.collectAsState()
    val categories by vm.categories.collectAsState()
    val lastOpenedChapterId by vm.lastOpenedChapterId.collectAsState()

    // 整卷压缩：任务状态、候选与生效版都来自 F1 / F5 数据层，UI 不自行猜测
    val compressionVm = appViewModel(key = "compression-$bookId") {
        VolumeCompressionViewModel(it, bookId)
    }
    val compressionSessions by compressionVm.sessions.collectAsState()
    val activeSummaries by compressionVm.activeSummaries.collectAsState()
    val compressionFreshness by compressionVm.freshness.collectAsState()
    val compressionOutlineUpdates by compressionVm.outlineUpdates.collectAsState()
    val compressionOutlineSuggestions by compressionVm.outlineSuggestionsByBook.collectAsState()
    var compressionTarget by remember { mutableStateOf<Volume?>(null) }
    // 后台压缩跑完（进度弹窗可能已关闭）自动弹出候选结果，避免用户错过确认
    val seenCompressionStatus = remember { mutableStateMapOf<Long, String>() }
    LaunchedEffect(compressionSessions) {
        compressionSessions.forEach { session ->
            val status = session.statusEnumValue
            val previous = seenCompressionStatus[session.id]
            // 仍有任务在跑（例如刚点了重试）时不弹旧候选，等真正跑完再弹
            val running = compressionSessions.any {
                it.statusEnumValue == VolumeCompressionStatus.RUNNING ||
                    it.statusEnumValue == VolumeCompressionStatus.PENDING
            }
            if (previous != null && previous != status &&
                status == VolumeCompressionStatus.AWAITING_CONFIRMATION &&
                compressionTarget == null && !running
            ) {
                volumes.firstOrNull { it.id == session.volumeId }?.let { compressionTarget = it }
            }
            seenCompressionStatus[session.id] = status
        }
    }

    var desc by remember { mutableStateOf(false) }
    val detailPagerState = rememberPagerState(pageCount = { 2 })
    var sortTarget by remember { mutableStateOf<SortTarget?>(null) }
    var batchManage by remember { mutableStateOf(false) }
    // 批量管理只作用于触发它的那一卷（null 表示未分卷章节），其他卷不参与
    var batchVolumeId by remember { mutableStateOf<Long?>(null) }
    var showNewChapter by remember { mutableStateOf(false) }

    val target = sortTarget
    if (target != null) {
        val rows: List<Pair<Long, String>> = when (target) {
            is SortTarget.Volumes -> volumes.map { it.id to it.title }
            is SortTarget.Chapters -> chapters.filter { it.volumeId == target.volumeId }.map { it.id to it.title }
        }
        val title = when (target) {
            is SortTarget.Volumes -> "排序分卷"
            is SortTarget.Chapters -> "排序章节 · ${target.volumeTitle}"
        }
        SortPage(
            title = title,
            rows = rows,
            onBack = { sortTarget = null },
            onCommit = { ids ->
                when (target) {
                    is SortTarget.Volumes -> vm.reorderVolumeIds(ids)
                    is SortTarget.Chapters -> vm.reorderChapterIds(ids)
                }
            }
        )
        return
    }

    // 章节批量管理：全屏页，只管理触发它的那一卷下的章节
    if (batchManage) {
        BatchManagePage(
            book = book,
            volumes = volumes,
            chapters = chapters.filter { it.volumeId == batchVolumeId },
            volumeTitle = volumes.firstOrNull { it.id == batchVolumeId }?.title ?: "未分卷",
            onBack = { batchManage = false },
            onReorder = { vm.reorderChapterIds(it) },
            onMoveToVolume = { ids, vid -> vm.moveChaptersToVolume(ids, vid) },
            onMoveToNewVolume = { ids -> vm.createVolumeAndMoveChapters(ids) },
            onDelete = { ids -> vm.deleteChapters(ids) },
            onMerge = { ids -> vm.mergeChapters(ids) },
            onRenumber = { vm.renumberChapters(batchVolumeId) }
        )
        return
    }

    var showEditBook by remember { mutableStateOf(false) }
    var showOutlineVersions by remember(bookId) { mutableStateOf(false) }
    val detailColors = bookDetailColors()
    // 保持“继续上次”现有语义：进入最近编辑的章节。
    val lastChapter = remember(chapters) { chapters.maxByOrNull { it.updatedAt } }
    Scaffold(
        containerColor = detailColors.page,
        contentColor = detailColors.text,
        topBar = {
            BookDetailHeader(
                onBack = onBack,
                descending = desc,
                onSort = { sortTarget = SortTarget.Volumes },
                onToggleOrder = { desc = !desc }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            book?.let { b ->
                BookDetailSummary(
                    book = b,
                    chapterCount = chapters.size,
                    wordCount = totalWords,
                    canContinue = lastChapter != null,
                    onEdit = { showEditBook = true },
                    // 有分卷时先让用户选择新建到哪一卷。
                    onNewChapter = { if (volumes.isEmpty()) vm.createChapter() else showNewChapter = true },
                    onNewVolume = { vm.createVolume() },
                    onContinue = { lastChapter?.let { onOpenChapter(it.id) } }
                )
            }

            BookDetailTabs(
                modifier = Modifier.weight(1f),
                pagerState = detailPagerState,
                catalogContent = {
                    CatalogTab(
                        bookId = bookId,
                        volumes = volumes,
                        chapters = chapters,
                        chapterWordCounts = chapterWordCounts,
                        desc = desc,
                        lastChapterId = lastOpenedChapterId,
                        onOpenChapter = onOpenChapter,
                        onNewChapter = { vid -> vm.createChapter(vid) },
                        onDeleteChapter = { vm.deleteChapter(it) },
                        onDeleteVolume = { vm.deleteVolume(it) },
                        onRenameVolume = { v, t -> vm.renameVolume(v, t) },
                        onRenameChapter = { c, t -> vm.renameChapter(c, t) },
                        onSortVolumes = { sortTarget = SortTarget.Volumes },
                        onBatchManage = { vid -> batchVolumeId = vid; batchManage = true },
                        compressionLabel = { volumeId ->
                            val summary = activeSummaries.firstOrNull { it.volumeId == volumeId }
                            val volumeSessions = compressionSessions
                                .filter { it.volumeId == volumeId }
                                .sortedByDescending { it.createdAt }
                            val latest = volumeSessions.firstOrNull()
                            val active = volumeSessions.firstOrNull {
                                it.statusEnumValue in listOf(
                                    VolumeCompressionStatus.PENDING,
                                    VolumeCompressionStatus.RUNNING,
                                    VolumeCompressionStatus.AWAITING_CONFIRMATION
                                )
                            }
                            volumeCompressionLabel(
                                CompressionUiSeed(
                                    active,
                                    summary,
                                    latest,
                                    latest?.let { l ->
                                        compressionOutlineUpdates.firstOrNull { it.sessionId == l.id }
                                    },
                                    latest != null && compressionOutlineSuggestions
                                        .filter { it.sessionId == latest.id }
                                        .hasOpenSuggestions()
                                ),
                                summary?.let { compressionFreshness[it.id] }
                            )
                        },
                        onCompressVolume = { compressionTarget = it }
                    )
                },
                outlineContent = {
                    OutlineTab(
                        bookId = bookId,
                        isActive = detailPagerState.currentPage == 1,
                        onShowVersions = { showOutlineVersions = true },
                        outline = outline,
                        expandedItemIds = expandedOutlineIds,
                        onToggleExpanded = { id, expanded -> vm.setOutlineExpanded(id, expanded) },
                        categories = categories,
                        loadFields = { c -> vm.outlineFields(c) ?: defaultOutlineFields(c) },
                        onSaveFields = { c, names -> vm.saveOutlineFields(c, names) },
                        onAddCategory = { vm.addCategory(it) },
                        onDeleteCategory = { vm.deleteCategory(it) },
                        onRenameCategory = { k, n -> vm.renameCategory(k, n) },
                        onToggleCategoryPinned = { vm.toggleCategoryPinned(it) },
                        onToggleCategoryUpdatable = { vm.toggleCategoryUpdatable(it) },
                        onSave = { vm.saveOutline(it) },
                        onDelete = { vm.deleteOutline(it) },
                        onMove = { item, cat -> vm.moveOutline(item, cat) },
                        onToggleUpdatable = { vm.toggleOutlineUpdatable(it) },
                        onTogglePinned = { vm.toggleOutlinePinned(it) },
                        onDeleteSelected = { vm.deleteOutlineItems(it) },
                        onMoveSelected = { ids, destination -> vm.moveOutlineItems(ids, destination) }
                    )
                }
            )
        }
    }

    if (showOutlineVersions) {
        book?.let { current ->
            OutlineVersionsDialog(current, vm, shelfVm) { showOutlineVersions = false }
        }
    }
    if (showEditBook) {
        book?.let { current ->
            BookFormDialog(
                dialogTitle = "编辑书籍",
                initial = current,
                groups = bookGroups,
                styleLibrary = styleLibrary,
                aiModels = aiModels,
                aiProviders = aiProviders,
                aiProviderKeys = aiProviderKeys,
                onRetryStyleProfiles = shelfVm::retryStyleProfiles,
                onPickCover = { uri, callback -> shelfVm.pickCover(uri, callback) },
                onCreateGroup = { shelfVm.createGroupAndGet(it) },
                onConfirm = { result ->
                    shelfVm.updateBook(
                        bookId = current.id,
                        title = result.title,
                        intro = result.intro,
                        coverPath = result.coverPath,
                        coverColor = result.coverColor,
                        volumePrefix = result.volumePrefix,
                        chapterPrefix = result.chapterPrefix,
                        groupId = result.groupId,
                        styleId = result.styleId,
                        coverGlyph = result.coverGlyph,
                        coverEnglish = result.coverEnglish,
                        coverTitleMode = result.coverTitleMode,
                        aiModelId = result.aiModelId,
                        onUpdated = {
                            showEditBook = false
                            if (result.styleId != current.styleId) {
                                val message = if (result.styleId == 0L) {
                                    "文风已解绑，需新建对话后才会生效"
                                } else {
                                    "文风已换绑，需新建对话后才会生效"
                                }
                                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                            }
                        },
                        onError = { message ->
                            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                        }
                    )
                },
                onDismiss = { showEditBook = false }
            )
        }
    }

    // 新建章节：选择放入哪一卷
    if (showNewChapter) {
        ActionMenuDialog(
            title = "新建章节 · 选择分卷",
            actions = volumes.map { v -> v.title to { vm.createChapter(v.id); showNewChapter = false } },
            onDismiss = { showNewChapter = false }
        )
    }

    // 分卷整卷压缩入口：配置 → 进度 → 候选 → 整卷梗概页
    compressionTarget?.let { volume ->
        VolumeCompressionHost(
            volume = volume,
            chapters = chapters.filter { it.volumeId == volume.id },
            vm = compressionVm,
            onDismiss = { compressionTarget = null }
        )
    }
}

internal fun catalogChapterItemIndex(
    chapterId: Long?,
    volumes: List<Volume>,
    chaptersByVolume: Map<Long?, List<Chapter>>,
    collapsedVolumeIds: Set<Long>,
    looseChapters: List<Chapter>
): Int? {
    if (chapterId == null) return null
    var index = 0
    volumes.forEach { volume ->
        index++ // 分卷标题
        if (volume.id !in collapsedVolumeIds) {
            val volumeChapters = chaptersByVolume[volume.id].orEmpty()
            val chapterOffset = volumeChapters.indexOfFirst { it.id == chapterId }
            if (chapterOffset >= 0) return index + chapterOffset
            index += volumeChapters.size + 1 // 章节行 +「新建章节」行
        }
    }
    if (looseChapters.isNotEmpty()) {
        index++ // 「未分卷」标题
        val chapterOffset = looseChapters.indexOfFirst { it.id == chapterId }
        if (chapterOffset >= 0) return index + chapterOffset
    }
    return null
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CatalogTab(
    bookId: Long,
    volumes: List<Volume>,
    chapters: List<Chapter>,
    chapterWordCounts: Map<Long, Int>,
    desc: Boolean,
    lastChapterId: Long?,
    onOpenChapter: (Long) -> Unit,
    onNewChapter: (Long) -> Unit,
    onDeleteChapter: (Long) -> Unit,
    onDeleteVolume: (Long) -> Unit,
    onRenameVolume: (Volume, String) -> Unit,
    onRenameChapter: (Chapter, String) -> Unit,
    onSortVolumes: () -> Unit,
    /** 批量管理：传入触发章节所属分卷 id（null 表示未分卷），只管理该卷章节 */
    onBatchManage: (Long?) -> Unit,
    /** 分卷菜单里的整卷梗概标签（由真实状态映射） */
    compressionLabel: (Long) -> String,
    onCompressVolume: (Volume) -> Unit
) {
    // 默认只展开「上次在编辑页打开的章节」所属的分卷，其他分卷收起；
    // 还没有有效记录时展开第一章所在分卷。手动展开 / 收起后记入 collapsedOverride。
    val defaultCollapsed = remember(volumes, chapters, lastChapterId) {
        val rememberedId = lastChapterId?.takeIf { id -> chapters.any { it.id == id } }
        val lastId = rememberedId
            ?: chapters.minByOrNull { it.sortOrder }?.id
            ?: chapters.firstOrNull()?.id
        val lastVolumeId = chapters.firstOrNull { it.id == lastId }?.volumeId
        volumes.map { it.id }.filter { it != lastVolumeId }.toSet()
    }
    // 打开章节后，新的「上次章节」记忆优先于本次页面生命周期内的手动覆盖状态。
    var collapsedOverride by remember(bookId, lastChapterId) { mutableStateOf<Set<Long>?>(null) }
    val collapsed = collapsedOverride ?: defaultCollapsed
    var menuTarget by remember { mutableStateOf<Any?>(null) }
    var renameTarget by remember { mutableStateOf<Any?>(null) }
    var deleteChapterTarget by remember { mutableStateOf<Chapter?>(null) }
    var deleteVolumeTarget by remember { mutableStateOf<Volume?>(null) }

    val volumeList = remember(volumes, desc) { if (desc) volumes.reversed() else volumes }
    val chaptersByVolume = remember(chapters, desc) {
        chapters.groupBy { it.volumeId }.mapValues { (_, items) ->
            if (desc) items.reversed() else items
        }
    }
    val volumeWordCounts = remember(chaptersByVolume, chapterWordCounts) {
        chaptersByVolume.mapValues { (_, items) ->
            items.sumOf { chapterWordCounts[it.id] ?: 0 }
        }
    }
    val looseChapters = remember(chapters) { chapters.filter { it.volumeId == null } }
    val listState = rememberLazyListState()
    val restoredChapterIndex = remember(lastChapterId, volumeList, chaptersByVolume, collapsed, looseChapters) {
        catalogChapterItemIndex(lastChapterId, volumeList, chaptersByVolume, collapsed, looseChapters)
    }
    LaunchedEffect(bookId, lastChapterId, restoredChapterIndex) {
        if (lastChapterId != null && restoredChapterIndex != null) {
            listState.scrollToItem(restoredChapterIndex)
        }
    }

    val detailColors = bookDetailColors()
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        volumeList.forEach { volume ->
            val vChapters = chaptersByVolume[volume.id].orEmpty()
            val isOpen = volume.id !in collapsed
            item(key = "v-${volume.id}") {
                CatalogVolumeRow(
                    title = volume.title,
                    chapterCount = vChapters.size,
                    wordCount = volumeWordCounts[volume.id] ?: 0,
                    expanded = isOpen,
                    onToggle = {
                        collapsedOverride = if (isOpen) collapsed + volume.id else collapsed - volume.id
                    },
                    onMenu = { menuTarget = volume }
                )
            }
            if (isOpen) {
                items(vChapters, key = { "c-${it.id}" }) { chapter ->
                    ChapterRow(
                        chapter = chapter,
                        wordCount = chapterWordCounts[chapter.id] ?: 0,
                        onClick = { onOpenChapter(chapter.id) },
                        onLongClick = { menuTarget = chapter }
                    )
                }
                item(key = "new-${volume.id}") {
                    TextButton(
                        onClick = {
                            // 在收起的分卷里新建章节时，顺手展开该卷，避免看不到新章节
                            collapsedOverride = collapsed - volume.id
                            onNewChapter(volume.id)
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 57.dp),
                        colors = ButtonDefaults.textButtonColors(contentColor = detailColors.secondary)
                    ) {
                        Text("+ 新建章节", fontSize = 16.sp, fontWeight = FontWeight.Normal)
                    }
                    HorizontalDivider(thickness = 1.dp, color = detailColors.divider)
                }
            }
        }
        if (looseChapters.isNotEmpty()) {
            item {
                Text(
                    "未分卷",
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 57.dp)
                        .padding(start = 36.dp, top = 16.dp, bottom = 16.dp),
                    color = detailColors.text,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            items(looseChapters, key = { "c-${it.id}" }) { chapter ->
                ChapterRow(
                    chapter = chapter,
                    wordCount = chapterWordCounts[chapter.id] ?: 0,
                    onClick = { onOpenChapter(chapter.id) },
                    onLongClick = { menuTarget = chapter }
                )
            }
        }
    }

    // 长按 / 操作 菜单
    when (val target = menuTarget) {
        is Volume -> ActionMenuDialog(
            title = target.title,
            subtitle = "分卷管理 · ${chaptersByVolume[target.id].orEmpty().size} 章 · ${volumeWordCounts[target.id] ?: 0} 字",
            icons = listOf(Icons.Outlined.Description, Icons.AutoMirrored.Filled.Sort, Icons.Outlined.Edit, Icons.Outlined.DeleteOutline),
            descriptions = listOf("查看梗概与当前生成状态", "调整分卷在目录中的顺序", "修改分卷标题", "删除分卷及其下的章节"),
            destructiveIndices = setOf(3),
            actions = listOf(
                compressionLabel(target.id) to {
                    onCompressVolume(target)
                    menuTarget = null
                },
                "排序" to { onSortVolumes(); menuTarget = null },
                "重命名" to { renameTarget = target; menuTarget = null },
                "删除分卷" to { deleteVolumeTarget = target; menuTarget = null }
            ),
            onDismiss = { menuTarget = null }
        )
        is Chapter -> ActionMenuDialog(
            title = target.title,
            subtitle = "章节管理 · ${chapterWordCounts[target.id] ?: 0} 字",
            headerIcon = Icons.Outlined.Article,
            icons = listOf(Icons.Outlined.Checklist, Icons.Outlined.Edit, Icons.Outlined.DeleteOutline),
            descriptions = listOf("管理本卷章节，支持多选与排序", "修改章节标题", "删除本章正文与梗概"),
            destructiveIndices = setOf(2),
            actions = listOf(
                "批量管理" to { onBatchManage(target.volumeId); menuTarget = null },
                "重命名" to { renameTarget = target; menuTarget = null },
                "删除章节" to { deleteChapterTarget = target; menuTarget = null }
            ),
            onDismiss = { menuTarget = null }
        )
        else -> Unit
    }

    // 重命名弹窗
    when (val target = renameTarget) {
        is Volume -> {
            var draft by remember(target.id) { mutableStateOf(target.title) }
            BookTitleRenameDialog(
                title = "重命名分卷",
                text = draft,
                onTextChange = { draft = it },
                isVolume = true,
                onDismiss = { renameTarget = null },
                onConfirm = { onRenameVolume(target, draft.trim()); renameTarget = null }
            )
        }
        is Chapter -> {
            var draft by remember(target.id) { mutableStateOf(target.title) }
            BookTitleRenameDialog(
                title = "重命名章节",
                text = draft,
                onTextChange = { draft = it },
                onDismiss = { renameTarget = null },
                onConfirm = { onRenameChapter(target, draft.trim()); renameTarget = null }
            )
        }
        else -> Unit
    }

    // 删除确认
    deleteChapterTarget?.let { c ->
        DeleteConfirmDialog(
            type = "章节",
            name = c.title,
            note = "删除后该章节的正文与梗概将无法恢复。",
            onConfirm = {
                onDeleteChapter(c.id)
                deleteChapterTarget = null
            },
            onDismiss = { deleteChapterTarget = null }
        )
    }
    deleteVolumeTarget?.let { v ->
        val count = chapters.count { it.volumeId == v.id }
        DeleteConfirmDialog(
            type = "分卷",
            name = v.title,
            note = if (count > 0) "该分卷下的 $count 个章节也会被一并删除。" else "该分卷下暂无章节。",
            onConfirm = {
                onDeleteVolume(v.id)
                deleteVolumeTarget = null
            },
            onDismiss = { deleteVolumeTarget = null }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChapterRow(chapter: Chapter, wordCount: Int, onClick: () -> Unit, onLongClick: () -> Unit) {
    CatalogChapterRow(chapter = chapter, wordCount = wordCount, onClick = onClick, onLongClick = onLongClick)
}

private val OUTLINE_CATEGORY_TAB_HEIGHT = 36.dp

@Composable
internal fun OutlineTab(
    bookId: Long,
    outline: List<OutlineItem>,
    categories: List<String>,
    loadFields: suspend (String) -> List<String>,
    onSaveFields: (String, List<String>) -> Unit,
    onAddCategory: (String) -> Unit,
    onDeleteCategory: (String) -> Unit,
    onRenameCategory: (String, String) -> Unit,
    onToggleCategoryPinned: (String) -> Unit,
    onToggleCategoryUpdatable: (String) -> Unit,
    onSave: (OutlineItem) -> Unit,
    onDelete: (Long) -> Unit,
    onMove: (OutlineItem, String) -> Unit,
    onToggleUpdatable: (OutlineItem) -> Unit,
    onTogglePinned: (OutlineItem) -> Unit,
    expandedItemIds: Set<Long> = emptySet(),
    onToggleExpanded: ((Long, Boolean) -> Unit)? = null,
    onDeleteSelected: (suspend (List<Long>) -> Unit)? = null,
    onMoveSelected: (suspend (List<Long>, String) -> Unit)? = null,
    onShowVersions: (() -> Unit)? = null,
    isActive: Boolean = true
) {
    var category by remember(bookId) { mutableStateOf<String?>(null) }
    // 多选严格限于当前标签；切换标签时同步清空，不把其他标签的条目带入操作。
    var selectionMode by remember(bookId, category) { mutableStateOf(false) }
    var selectedIds by remember(bookId, category) { mutableStateOf(emptySet<Long>()) }
    var pendingDeleteIds by remember(bookId, category) { mutableStateOf<List<Long>?>(null) }
    var choosingMoveCategory by remember(bookId, category) { mutableStateOf(false) }
    var batchBusy by remember(bookId) { mutableStateOf(false) }
    val selectionScope = rememberCoroutineScope()
    val selectionContext = LocalContext.current
    fun exitSelection() {
        selectedIds = emptySet()
        pendingDeleteIds = null
        choosingMoveCategory = false
        selectionMode = false
    }
    fun performSelectedAction(ids: List<Long>, destination: String? = null) {
        if (batchBusy) return
        val currentIds = outline.asSequence()
            .filter { category == null || it.category == category }
            .map { it.id }.toSet()
        val scopedIds = ids.filter { it in currentIds }.distinct()
        if (scopedIds.isEmpty()) return
        batchBusy = true
        selectionScope.launch {
            try {
                if (destination == null) {
                    if (onDeleteSelected != null) onDeleteSelected(scopedIds) else scopedIds.forEach(onDelete)
                } else {
                    if (onMoveSelected != null) onMoveSelected(scopedIds, destination)
                    else outline.filter { it.id in scopedIds }.forEach { onMove(it, destination) }
                }
                exitSelection()
                Toast.makeText(
                    selectionContext,
                    if (destination == null) "已删除 ${scopedIds.size} 条大纲" else "已移动 ${scopedIds.size} 条大纲",
                    Toast.LENGTH_SHORT
                ).show()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(selectionContext, e.message ?: "操作失败，请重试", Toast.LENGTH_LONG).show()
            } finally {
                batchBusy = false
            }
        }
    }
    BackHandler(enabled = selectionMode && isActive) { if (!batchBusy) exitSelection() }
    var editing by remember { mutableStateOf<OutlineItem?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var showAddLabel by remember { mutableStateOf(false) }
    var choosingCategoryForNew by remember { mutableStateOf(false) }
    // 长按标签后弹出的菜单 / 编辑名称 / 删除确认
    var labelMenu by remember { mutableStateOf<String?>(null) }
    var labelToRename by remember { mutableStateOf<String?>(null) }
    var labelToDelete by remember { mutableStateOf<String?>(null) }
    var itemToDelete by remember { mutableStateOf<OutlineItem?>(null) }
    // 待移动到其他标签的条目
    var itemToMove by remember { mutableStateOf<OutlineItem?>(null) }

    // 分类的常驻化 / 可更新状态：用于长按菜单中的整类批量切换文案
    val pinnedCategories = remember(outline) {
        outline.groupBy { it.category }
            .filterValues { list -> list.isNotEmpty() && list.all { it.pinned } }
            .keys
    }
    val updatableCategories = remember(outline) {
        outline.groupBy { it.category }
            .filterValues { list -> list.isNotEmpty() && list.all { it.updatable } }
            .keys
    }

    // 标签被删除后，回落到“全部”筛选
    LaunchedEffect(categories) {
        if (category != null && category !in categories) category = null
    }

    val colors = bookDetailColors()
    val visibleItems = outline.filter { category == null || it.category == category }
    val selectedItems = visibleItems.filter { it.id in selectedIds }
    val pinnedCount = outline.count { it.pinned }
    LaunchedEffect(outline) {
        selectedIds = selectedIds.intersect(visibleItems.mapTo(mutableSetOf()) { it.id })
    }

    Column(Modifier.fillMaxSize().background(colors.page)) {
        if (selectionMode) {
            OutlineSelectionToolbar(
                selectedCount = selectedItems.size,
                allVisibleSelected = visibleItems.isNotEmpty() && selectedItems.size == visibleItems.size,
                hasVisibleItems = visibleItems.isNotEmpty(),
                busy = batchBusy,
                onToggleAll = {
                    selectedIds = if (selectedItems.size == visibleItems.size) emptySet()
                    else visibleItems.mapTo(mutableSetOf()) { it.id }
                },
                onExit = ::exitSelection
            )
        }
        if (!selectionMode) {
            Row(
                Modifier.fillMaxWidth().height(56.dp).padding(start = 20.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlineCategoryTab(
                        label = "全部", count = outline.size, selected = category == null,
                        onClick = { if (!batchBusy) category = null }, onLongClick = {}
                    )
                    categories.forEach { key ->
                        val count = outline.count { it.category == key }
                        Box {
                            OutlineCategoryTab(
                                label = outlineCategoryLabel(key), count = count,
                                selected = key == category,
                                pinned = key in pinnedCategories,
                                updatable = key in updatableCategories,
                                onClick = { if (!batchBusy) category = key },
                                onLongClick = { if (!selectionMode && !batchBusy) labelMenu = key },
                                modifier = Modifier.testTag("outline-category-$key")
                            )
                            OutlineCategoryMenu(
                                expanded = labelMenu == key,
                                pinned = key in pinnedCategories,
                                updatable = key in updatableCategories,
                                onDismiss = { labelMenu = null },
                                onTogglePinned = {
                                    labelMenu = null
                                    onToggleCategoryPinned(key)
                                },
                                onToggleUpdatable = {
                                    labelMenu = null
                                    onToggleCategoryUpdatable(key)
                                },
                                onRename = {
                                    labelMenu = null
                                    labelToRename = key
                                },
                                onDelete = {
                                    labelMenu = null
                                    labelToDelete = key
                                }
                            )
                        }
                    }
                }
                Box(
                    Modifier.padding(start = 6.dp).size(OUTLINE_CATEGORY_TAB_HEIGHT).clip(RoundedCornerShape(10.dp))
                        .background(colors.page).uiBorder(1.dp, colors.divider, RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button, onClick = { showAddLabel = true }),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "新增标签", Modifier.size(20.dp), tint = colors.accent)
                }
            }
        }

        if (categories.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("点右上角「＋」新增一个标签", color = colors.secondary)
            }
        } else {
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 16.dp)
            ) {
                if (visibleItems.isEmpty()) {
                    item(key = "empty") {
                        Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                            Text("暂无内容", color = colors.secondary)
                        }
                    }
                }
                items(visibleItems, key = { it.id }) { item ->
                    OutlineRow(
                        item = item,
                        expanded = if (onToggleExpanded != null) item.id in expandedItemIds else null,
                        onToggleExpanded = onToggleExpanded?.let { toggle ->
                            { expanded -> toggle(item.id, expanded) }
                        },
                        onEdit = { category = item.category; editing = item; showEditor = true },
                        onMove = { itemToMove = item },
                        onDelete = { itemToDelete = item },
                        onTogglePinned = { onTogglePinned(item) },
                        onToggleUpdatable = { onToggleUpdatable(item) },
                        selectionMode = selectionMode,
                        selected = item.id in selectedIds,
                        selectionEnabled = !batchBusy,
                        onToggleSelected = {
                            selectedIds = if (item.id in selectedIds) selectedIds - item.id else selectedIds + item.id
                        },
                        onStartSelection = {
                            if (!batchBusy) {
                                labelMenu = null
                                selectedIds = selectedIds + item.id
                                selectionMode = true
                            }
                        }
                    )
                }
            }
        }

        OutlineFooter(
            itemCount = outline.size,
            categoryCount = categories.size,
            pinnedCount = pinnedCount,
            onShowVersions = onShowVersions,
            selectionMode = selectionMode,
            selectedCount = selectedItems.size,
            busy = batchBusy,
            onStartSelection = {
                if (visibleItems.isNotEmpty() && !batchBusy) {
                    labelMenu = null
                    selectionMode = true
                }
            },
            onDeleteSelected = { pendingDeleteIds = selectedItems.map { it.id } },
            onMoveSelected = { choosingMoveCategory = true },
            onNewOutline = {
                if (categories.isEmpty()) {
                    showAddLabel = true
                } else if (category != null) {
                    editing = null
                    showEditor = true
                } else if (categories.size == 1) {
                    category = categories.first()
                    editing = null
                    showEditor = true
                } else {
                    choosingCategoryForNew = true
                }
            }
        )
    }

    pendingDeleteIds?.let { ids ->
        DeleteConfirmDialog(
            type = "大纲",
            name = "选中的 ${ids.size} 条大纲",
            note = "删除后无法恢复。",
            confirmEnabled = !batchBusy,
            confirmLabel = if (batchBusy) "删除中…" else "删除",
            onConfirm = { performSelectedAction(ids) },
            onDismiss = { if (!batchBusy) pendingDeleteIds = null }
        )
    }

    if (choosingMoveCategory) {
        val selected = selectedItems.map { it.id }
        val targets = categories.filter { key -> selectedItems.any { it.category != key } }
        ActionMenuDialog(
            title = "移动选中的 ${selected.size} 条大纲",
            subtitle = if (targets.isEmpty()) "暂无其他分类，请先新增标签。" else "选择目标分类",
            actions = targets.map { key ->
                outlineCategoryLabel(key) to {
                    if (!batchBusy) {
                        choosingMoveCategory = false
                        performSelectedAction(selected, key)
                    }
                }
            },
            onDismiss = { if (!batchBusy) choosingMoveCategory = false }
        )
    }

    if (showAddLabel) {
        AddLabelDialog(
            onDismiss = { showAddLabel = false },
            onConfirm = { onAddCategory(it); showAddLabel = false }
        )
    }

    labelToRename?.let { key ->
        NameInputDialog(
            title = "编辑标签名称",
            initial = outlineCategoryLabel(key),
            onDismiss = { labelToRename = null },
            onConfirm = {
                onRenameCategory(key, it)
                labelToRename = null
            }
        )
    }

    labelToDelete?.let { key ->
        val count = outline.count { it.category == key }
        DeleteConfirmDialog(
            type = "标签",
            name = outlineCategoryLabel(key),
            note = if (count > 0) "该标签下的 $count 条内容也会被一并删除。" else "该标签下暂无内容。",
            onConfirm = {
                onDeleteCategory(key)
                labelToDelete = null
            },
            onDismiss = { labelToDelete = null }
        )
    }

    itemToDelete?.let { item ->
        DeleteConfirmDialog(
            type = "大纲条目",
            name = item.title.ifBlank { "该条目" },
            note = "删除后无法恢复。",
            onConfirm = {
                onDelete(item.id)
                itemToDelete = null
            },
            onDismiss = { itemToDelete = null }
        )
    }

    // 移动条目到其他标签：列出除当前标签外的全部分类
    itemToMove?.let { item ->
        val others = categories.filter { it != item.category }
        ActionMenuDialog(
            title = "移动「${item.title.ifBlank { "该条目" }}」到其他标签",
            actions = if (others.isEmpty()) emptyList()
            else others.map { key ->
                outlineCategoryLabel(key) to {
                    onMove(item, key)
                    itemToMove = null
                }
            },
            onDismiss = { itemToMove = null }
        )
    }

    if (choosingCategoryForNew) {
        ActionMenuDialog(
            title = "选择大纲分类",
            actions = categories.map { key ->
                outlineCategoryLabel(key) to {
                    category = key
                    editing = null
                    choosingCategoryForNew = false
                    showEditor = true
                }
            },
            onDismiss = { choosingCategoryForNew = false }
        )
    }

    if (showEditor) {
        val editorCategory = category ?: categories.firstOrNull().orEmpty()
        OutlineEditorDialog(
            categoryKey = editorCategory,
            references = outline,
            categoryLabel = outlineCategoryLabel(editorCategory),
            initial = editing,
            loadFields = loadFields,
            onSaveFields = { onSaveFields(editorCategory, it) },
            onDismiss = { showEditor = false; editing = null },
            onSave = { fs ->
                onSave(
                    (editing ?: OutlineItem(bookId = bookId, category = editorCategory, title = ""))
                        .copy(
                            category = editorCategory,
                            title = outlineTitleOf(fs),
                            content = outlineContentOf(fs)
                        )
                )
                showEditor = false
                editing = null
            }
        )
    }
}

/** 可点选筛选、长按管理的分类统计胶囊。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun OutlineCategoryTab(
    label: String,
    count: Int,
    selected: Boolean,
    pinned: Boolean = false,
    updatable: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = bookDetailColors()
    val background = if (selected) appColors.accentSoft else colors.page
    val foreground = if (selected) colors.accent else colors.secondary
    Row(
        modifier
            .widthIn(min = 62.dp, max = 128.dp)
            .height(OUTLINE_CATEGORY_TAB_HEIGHT)
            .clip(RoundedCornerShape(10.dp))
            .background(background)
            .border(1.dp, if (selected) colors.accent.copy(alpha = 0.22f) else colors.divider.decorativeBorder(), RoundedCornerShape(10.dp))
            .semantics { this.selected = selected }
            .combinedClickable(role = Role.Tab, onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (pinned) {
            Icon(painterResource(R.drawable.ic_outline_pin), "整类已常驻化", Modifier.size(12.dp), tint = colors.accent)
        }
        if (updatable) {
            Icon(painterResource(R.drawable.ic_outline_update), "整类可更新", Modifier.size(12.dp), tint = colors.accent)
        }
        Text(
            label, fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = foreground, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        Text(count.toString(), fontSize = 10.sp, color = foreground.copy(alpha = 0.78f), maxLines = 1)
    }
}

/** 大纲条目卡片：长按选中并进入多选，普通点击保留内容展开。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun OutlineRow(
    item: OutlineItem,
    onEdit: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
    onTogglePinned: () -> Unit,
    onToggleUpdatable: () -> Unit,
    expanded: Boolean? = null,
    onToggleExpanded: ((Boolean) -> Unit)? = null,
    showManagementActions: Boolean = true,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    selectionEnabled: Boolean = true,
    onToggleSelected: () -> Unit = {},
    onStartSelection: (() -> Unit)? = null
) {
    val structured = remember(item.content) { isStructuredOutlineContent(item.content) }
    val pairs = remember(item.content, structured) {
        if (structured) parseOutlineFields(item.content).drop(1) else emptyList()
    }
    val label = remember(item.id, item.title, item.content) {
        outlineDisplayName(item.title, item.content)
    }
    val legacyText = remember(item.content, structured) {
        if (structured) "" else item.content.trim()
    }
    val blocks = remember(legacyText) {
        if (legacyText.isBlank()) emptyList() else buildOutlineBlocks(legacyText)
    }
    var localExpanded by remember(item.id) { mutableStateOf(false) }
    val isExpanded = expanded ?: localExpanded
    val toggleExpanded: (Boolean) -> Unit = { next ->
        if (expanded == null) localExpanded = next
        onToggleExpanded?.invoke(next)
    }
    var overflowed by remember(item.id, item.content) { mutableStateOf(false) }
    val canExpand = isExpanded || (if (structured) pairs.size > 2 || overflowed else blocks.size > OUTLINE_PREVIEW_BLOCKS)
    val detailColors = bookDetailColors()
    // 两字字段沿用设计稿的29dp间距，较长的自定义字段适当加宽。
    val fieldWidth = ((pairs.maxOfOrNull { it.first.length } ?: 2).coerceIn(2, 6) * 11 + 7).dp

    Surface(
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp).testTag("outline-item-${item.id}")
            .then(
                if (selectionMode) Modifier.toggleable(
                    value = selected, enabled = selectionEnabled, role = Role.Checkbox,
                    onValueChange = { onToggleSelected() }
                ) else if (onStartSelection != null) Modifier.combinedClickable(
                    enabled = selectionEnabled,
                    onClick = { if (canExpand) toggleExpanded(!isExpanded) },
                    onClickLabel = if (canExpand) {
                        if (isExpanded) "收起大纲条目" else "展开大纲条目"
                    } else null,
                    onLongClickLabel = "选中并进入大纲多选",
                    onLongClick = onStartSelection
                ) else Modifier
            ),
        shape = RoundedCornerShape(10.dp),
        color = if (selectionMode && selected) appColors.accentSoft else detailColors.page,
        border = BorderStroke(1.dp, if (selectionMode && selected) detailColors.accent else detailColors.divider.decorativeBorder()),
        shadowElevation = if (selectionMode) 0.dp else surfaceElevation(2.dp)
    ) {
        Column {
            Column(
                Modifier.fillMaxWidth().heightIn(min = 124.dp)
                    .then(
                        if (canExpand && !selectionMode && onStartSelection == null) Modifier.clickable(
                            role = Role.Button,
                            onClickLabel = if (isExpanded) "收起大纲条目" else "展开大纲条目"
                        ) { toggleExpanded(!isExpanded) } else Modifier
                    )
                    .padding(start = 13.dp, end = 5.dp, top = 8.dp, bottom = 5.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (selectionMode) {
                        Box(
                            Modifier.padding(end = 8.dp).size(22.dp).clip(CircleShape)
                                .background(if (selected) detailColors.accent else detailColors.page)
                                .border(1.5.dp, detailColors.accent, CircleShape)
                                .clearAndSetSemantics {},
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Icon(Icons.Filled.Check, null, Modifier.size(14.dp), tint = appColors.onAccent)
                            }
                        }
                    }
                    OutlineItemHeader(
                        label = label,
                        onMove = onMove,
                        onDelete = onDelete,
                        showManagementActions = showManagementActions && !selectionMode
                    )
                }

                if (structured && pairs.isNotEmpty()) {
                    Column(
                        Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp, top = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        val shownPairs = if (isExpanded) pairs else pairs.take(2)
                        shownPairs.forEach { (field, value) ->
                            Row(verticalAlignment = Alignment.Top) {
                                Text(
                                    field, Modifier.width(fieldWidth), fontSize = 11.sp, lineHeight = 18.sp,
                                    color = detailColors.secondary.copy(alpha = 0.65f),
                                    maxLines = if (isExpanded) Int.MAX_VALUE else 1,
                                    overflow = TextOverflow.Ellipsis,
                                    onTextLayout = { if (it.hasVisualOverflow) overflowed = true }
                                )
                                Text(
                                    value, Modifier.weight(1f), fontSize = 12.sp, lineHeight = 18.sp,
                                    color = appColors.muted, maxLines = if (isExpanded) Int.MAX_VALUE else 1,
                                    overflow = TextOverflow.Ellipsis,
                                    onTextLayout = { if (it.hasVisualOverflow) overflowed = true }
                                )
                            }
                        }
                    }
                } else if (!structured && blocks.isNotEmpty()) {
                    Column(
                        Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp, top = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        val shown = if (isExpanded) blocks else blocks.take(OUTLINE_PREVIEW_BLOCKS)
                        shown.forEach { block -> OutlineContentBlockView(block) }
                    }
                }

                if (canExpand) {
                    Row(
                        Modifier.fillMaxWidth().padding(end = 22.dp).heightIn(min = 24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.End
                    ) {
                        Text(if (isExpanded) "收起" else "点击展开全部", color = detailColors.secondary, fontSize = 9.sp)
                        Icon(
                            Icons.Filled.KeyboardArrowDown, null,
                            Modifier.padding(start = 2.dp).size(12.dp).rotate(if (isExpanded) 180f else 0f),
                            tint = detailColors.secondary
                        )
                    }
                }
            }

            if (!selectionMode) {
                HorizontalDivider(thickness = 1.dp, color = detailColors.divider)
                OutlineItemActions(
                    pinned = item.pinned,
                    updatable = item.updatable,
                    onTogglePinned = onTogglePinned,
                    onToggleUpdatable = onToggleUpdatable,
                    onEdit = onEdit,
                    showManagementActions = showManagementActions
                )
            }
        }
    }
}

private const val OUTLINE_PREVIEW_BLOCKS = 3

/** 大纲正文的渲染块：普通文本行或 Markdown 表格 */
private sealed interface OutlineContentBlock {
    data class TextBlock(val value: String) : OutlineContentBlock
    data class TableBlock(val rows: List<List<String>>) : OutlineContentBlock
}

/** 把旧版纯文本大纲拆成文本行与表格块，表格不再以原始竖线文本显示 */
private fun buildOutlineBlocks(text: String): List<OutlineContentBlock> {
    val lines = text.lines()
    val blocks = mutableListOf<OutlineContentBlock>()
    var index = 0
    while (index < lines.size) {
        val line = lines[index]
        if (isMarkdownTableLine(line)) {
            val rows = mutableListOf<List<String>>()
            while (index < lines.size && isMarkdownTableLine(lines[index])) {
                if (!isMarkdownTableSeparator(lines[index])) {
                    rows += splitMarkdownRow(lines[index])
                }
                index++
            }
            if (rows.isNotEmpty()) blocks += OutlineContentBlock.TableBlock(rows)
        } else {
            if (line.isNotBlank()) blocks += OutlineContentBlock.TextBlock(line.trim())
            index++
        }
    }
    return blocks
}

private fun isMarkdownTableLine(line: String): Boolean {
    val trimmed = line.trim()
    return trimmed.startsWith("|") && trimmed.count { it == '|' } >= 2
}

private fun isMarkdownTableSeparator(line: String): Boolean {
    val cells = splitMarkdownRow(line)
    return cells.isNotEmpty() && cells.all { it.matches(Regex("^:?-{2,}:?$")) }
}

private fun splitMarkdownRow(line: String): List<String> =
    line.trim().removePrefix("|").removeSuffix("|").split("|").map { it.trim() }

@Composable
private fun OutlineContentBlockView(block: OutlineContentBlock) {
    when (block) {
        is OutlineContentBlock.TextBlock -> Text(
            block.value,
            style = MaterialTheme.typography.bodySmall,
            color = appColors.muted
        )

        is OutlineContentBlock.TableBlock -> {
            val columns = block.rows.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .uiBorder(
                        0.5.dp,
                        MaterialTheme.colorScheme.outlineVariant,
                        RoundedCornerShape(6.dp)
                    )
            ) {
                block.rows.forEachIndexed { rowIndex, row ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(
                                if (rowIndex == 0) {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                                } else {
                                    Color.Transparent
                                }
                            )
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        repeat(columns) { columnIndex ->
                            Text(
                                row.getOrElse(columnIndex) { "" },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (rowIndex == 0) Color.Unspecified else appColors.muted,
                                fontWeight = if (rowIndex == 0) FontWeight.SemiBold else null,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = if (columnIndex < columns - 1) 8.dp else 0.dp)
                            )
                        }
                    }
                    if (rowIndex < block.rows.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }
}

/** 各分类未保存过「表」时的默认字段；第一项固定为只读的「显示标签」 */
internal fun defaultOutlineFields(key: String): List<String> = when (key) {
    OutlineCategory.STORY.name -> listOf(OUTLINE_HEAD_LABEL, "梗概")
    OutlineCategory.CHARACTER.name -> listOf(OUTLINE_HEAD_LABEL, "性别", "身份", "经历")
    OutlineCategory.WORLD.name -> listOf(OUTLINE_HEAD_LABEL, "类型", "描述")
    OutlineCategory.INSPIRATION.name -> listOf(OUTLINE_HEAD_LABEL, "内容")
    else -> listOf(OUTLINE_HEAD_LABEL, "内容")
}

/**
 * 把大纲内容解析成「字段名 → 值」列表。
 * 内容按结构化存储，字段值里的冒号 / 换行都会原样保留，不会被自动拆成新项；
 * 新增项完全由用户通过「新增项+」决定。
 */
internal fun parseOutlineFields(content: String): List<Pair<String, String>> =
    decodeOutlineFields(content)

/** 把表单字段序列化成大纲内容（结构化存储，字段值中的冒号与换行原样保留） */
internal fun outlineContentOf(fields: List<OutlineField>): String =
    encodeOutlineFields(fields.map { it.name to it.value })

/** 大纲条目标题取第一个字段值的首行，避免多行值把标题撑成多行 */
internal fun outlineTitleOf(fields: List<OutlineField>): String {
    val first = fields.firstOrNull { it.name.isNotBlank() } ?: return ""
    val firstLine = first.value.lineSequence().firstOrNull()?.trim().orEmpty()
    return firstLine.ifBlank { first.name }
}

@Composable
internal fun OutlineEditorDialog(
    categoryKey: String,
    categoryLabel: String,
    initial: OutlineItem?,
    loadFields: suspend (String) -> List<String>,
    onSaveFields: (List<String>) -> Unit,
    onDismiss: () -> Unit,
    onSave: (List<OutlineField>) -> Unit,
    showTemplateAction: Boolean = true,
    testTagPrefix: String? = null,
    references: List<OutlineItem> = emptyList()
) {
    val context = LocalContext.current
    var fields by remember { mutableStateOf<List<OutlineField>>(emptyList()) }
    // 正在内联改名的项下标
    var renameIndex by remember { mutableStateOf<Int?>(null) }
    var deleteIndex by remember { mutableStateOf<Int?>(null) }
    val scrollState = rememberScrollState()

    LaunchedEffect(categoryKey, initial?.id) {
        val content = initial?.content.orEmpty()
        fields = when {
            // 结构化内容：首项统一为只读的「显示标签」
            initial != null && isStructuredOutlineContent(content) -> {
                val existing = parseOutlineFields(content)
                if (existing.isEmpty()) {
                    listOf(OutlineField(OUTLINE_HEAD_LABEL, initial.title))
                } else {
                    existing.mapIndexed { index, pair ->
                        OutlineField(if (index == 0) OUTLINE_HEAD_LABEL else pair.first, pair.second)
                    }
                }
            }

            // 旧版纯文本内容：标题只认条目自身的 title，正文整体作为一个「内容」字段，
            // 不再按冒号硬拆、也不从「-」开头的行推测标题
            initial != null -> buildList {
                add(OutlineField(OUTLINE_HEAD_LABEL, initial.title))
                if (content.isNotBlank()) add(OutlineField("内容", content.trim()))
            }

            else -> loadFields(categoryKey).mapIndexed { index, name ->
                OutlineField(
                    if (index == 0) OUTLINE_HEAD_LABEL else name,
                    if (index == 0) initial?.title.orEmpty() else ""
                )
            }
        }
    }

    OutlineCreationForm(
        references = references,
        categoryLabel = categoryLabel,
        editing = initial != null,
        fields = fields,
        renameIndex = renameIndex,
        scrollState = scrollState,
        onFieldsChange = { fields = it },
        onRenameIndexChange = { renameIndex = it },
        onDeleteField = { deleteIndex = it },
        onSaveTemplate = {
            onSaveFields(fields.map { it.name })
            Toast.makeText(context, "已保存当前表", Toast.LENGTH_SHORT).show()
        },
        onDismiss = onDismiss,
        onSave = { onSave(fields) },
        showTemplateAction = showTemplateAction,
        testTagPrefix = testTagPrefix
    )

    deleteIndex?.let { index ->
        DeleteConfirmDialog(
            type = "字段",
            name = fields.getOrNull(index)?.name.orEmpty(),
            note = "该项将从当前表格中移除。",
            onConfirm = {
                fields = fields.filterIndexed { i, _ -> i != index }
                deleteIndex = null
            },
            onDismiss = { deleteIndex = null }
        )
    }
}

/** 大纲表中的一个字段：字段名 + 值 */
internal data class OutlineField(val name: String, val value: String)

/** 简易竖向滚动条 */
@Composable
private fun ThinScrollbar(scrollState: ScrollState, modifier: Modifier = Modifier) {
    val max = scrollState.maxValue
    val viewport = scrollState.viewportSize
    if (max <= 0 || viewport <= 0) return
    val fraction = (viewport.toFloat() / (max + viewport).toFloat()).coerceIn(0.12f, 1f)
    BoxWithConstraints(modifier) {
        val trackPx = constraints.maxHeight.toFloat()
        val thumbPx = (trackPx * fraction).coerceAtLeast(24f)
        val scrollable = (trackPx - thumbPx).coerceAtLeast(0f)
        val offsetPx = scrollable * (scrollState.value.toFloat() / max.toFloat())
        Box(
            Modifier
                .offset { IntOffset(0, offsetPx.toInt()) }
                .width(4.dp)
                .height(with(LocalDensity.current) { thumbPx.toDp() })
                .clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.outline)
        )
    }
}

/** 全屏拖拽排序页面 */
@Composable
private fun SortPage(
    title: String,
    rows: List<Pair<Long, String>>,
    onBack: () -> Unit,
    onCommit: (List<Long>) -> Unit
) {
    val colors = bookDetailColors()
    val order = remember { mutableStateListOf<Pair<Long, String>>().apply { addAll(rows) } }
    val listState = rememberLazyListState()
    var draggingIndex by remember { mutableStateOf(-1) }
    var dragOffset by remember { mutableStateOf(0f) }
    val finish: () -> Unit = {
        onCommit(order.map { it.first })
        onBack()
    }
    BackHandler(onBack = finish)

    Column(Modifier.fillMaxSize().background(colors.page)) {
        BookDetailManagementHeader(title = title, onBack = finish, subtitle = "共 ${order.size} 项 · 调整后即时保存") {
            Button(
                onClick = finish, shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = appColors.onAccent),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)
            ) { Text("完成", fontSize = 13.sp) }
        }
        BookDetailManagementHint("长按并拖动可调整顺序", "调整后的顺序会同步到目录", "${order.size} 项")
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .windowInsetsPadding(WindowInsets.navigationBars),
            contentPadding = PaddingValues(vertical = 6.dp)
        ) {
            itemsIndexed(order, key = { _, r -> r.first }) { index, row ->
                val currentIndex by rememberUpdatedState(index)
                Row(
                    Modifier
                        .padding(horizontal = 20.dp, vertical = 4.dp)
                        .fillMaxWidth()
                        .zIndex(if (index == draggingIndex) 1f else 0f)
                        .graphicsLayer {
                            translationY = if (index == draggingIndex) dragOffset else 0f
                            shadowElevation = if (index == draggingIndex) 8.dp.toPx() else 0f
                            shape = RoundedCornerShape(14.dp)
                        }
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (index == draggingIndex) appColors.accentSoft else colors.page)
                        .border(1.dp, if (index == draggingIndex) colors.accent.copy(alpha = 0.4f) else colors.divider.decorativeBorder(),
                            RoundedCornerShape(14.dp))
                        .pointerInput(Unit) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    draggingIndex = currentIndex
                                    dragOffset = 0f
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    dragOffset += amount.y
                                    val info = listState.layoutInfo.visibleItemsInfo
                                        .firstOrNull { it.index == draggingIndex } ?: return@detectDragGesturesAfterLongPress
                                    val center = info.offset + dragOffset + info.size / 2f
                                    val target = listState.layoutInfo.visibleItemsInfo
                                        .firstOrNull { center >= it.offset && center <= it.offset + it.size }
                                        ?: return@detectDragGesturesAfterLongPress
                                    if (target.index != draggingIndex) {
                                        val moved = order.removeAt(draggingIndex)
                                        order.add(target.index, moved)
                                        dragOffset = info.offset + dragOffset - target.offset
                                        draggingIndex = target.index
                                    }
                                },
                                onDragEnd = {
                                    draggingIndex = -1
                                    dragOffset = 0f
                                    onCommit(order.map { it.first })
                                },
                                onDragCancel = {
                                    draggingIndex = -1
                                    dragOffset = 0f
                                }
                            )
                        }
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${index + 1}".padStart(2, '0'),
                        Modifier.clip(RoundedCornerShape(9.dp)).background(appColors.accentSoft)
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        color = colors.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.width(14.dp))
                    Text(
                        row.second,
                        modifier = Modifier.weight(1f),
                        color = colors.text, fontSize = 15.sp, lineHeight = 23.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.width(12.dp))
                    Icon(
                        Icons.Filled.DragHandle, contentDescription = "长按拖动排序",
                        tint = if (index == draggingIndex) colors.accent else colors.secondary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            if (order.isEmpty()) {
                item {
                    Column(Modifier.fillMaxWidth().padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.FolderOpen, null, Modifier.size(36.dp), tint = colors.secondary)
                        Text("暂无可排序的内容", Modifier.padding(top = 12.dp), color = colors.secondary, fontSize = 14.sp)
                    }
                }
            }
        }
    }
}

/** 批量操作区的一个文字按钮 */
private data class BatchAction(
    val label: String,
    val enabled: Boolean = true,
    val danger: Boolean = false,
    val onClick: () -> Unit
)

/**
 * 全屏章节批量管理页：多选 + 拖拽排序 + 批量操作（移动 / 删除 / 合并 / 导出 / 序号重排）。
 * 与 [SortPage] 一样是 Screen 内的全屏覆盖层，返回即退出批量模式。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BatchManagePage(
    book: Book?,
    volumes: List<Volume>,
    chapters: List<Chapter>,
    volumeTitle: String,
    onBack: () -> Unit,
    onReorder: (List<Long>) -> Unit,
    onMoveToVolume: (List<Long>, Long?) -> Unit,
    onMoveToNewVolume: (List<Long>) -> Unit,
    onDelete: (List<Long>) -> Unit,
    onMerge: (List<Long>) -> Unit,
    onRenumber: () -> Unit
) {
    val colors = bookDetailColors()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val order = remember { mutableStateListOf<Chapter>() }
    val selected = remember { mutableStateOf(setOf<Long>()) }
    val listState = rememberLazyListState()
    var draggingIndex by remember { mutableStateOf(-1) }
    var dragOffset by remember { mutableStateOf(0f) }
    var showMovePicker by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmMerge by remember { mutableStateOf(false) }

    BackHandler(onBack = onBack)

    // 以数据库顺序为准重建列表，并剔除已不存在的选中项
    LaunchedEffect(chapters) {
        order.clear()
        order.addAll(chapters)
        selected.value = selected.value.intersect(chapters.map { it.id }.toSet())
    }

    val allSelected = order.isNotEmpty() && order.all { it.id in selected.value }
    val selectedIds = order.filter { it.id in selected.value }.map { it.id }

    Column(Modifier.fillMaxSize().background(colors.page)) {
        BookDetailManagementHeader(
            title = "批量管理(${selected.value.size})", subtitle = volumeTitle, onBack = onBack
        ) {
            TextButton(
                enabled = order.isNotEmpty(),
                colors = ButtonDefaults.textButtonColors(contentColor = colors.accent),
                onClick = { selected.value = if (allSelected) emptySet() else order.map { it.id }.toSet() }
            ) { Text(if (allSelected) "取消全选" else "全选", fontSize = 13.sp) }
        }
        BookDetailManagementHint("点击章节多选，拖动右侧手柄排序", "批量操作仅作用于当前分卷", "${selected.value.size}/${order.size} 章")

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(vertical = 4.dp)
        ) {
            itemsIndexed(order, key = { _, c -> c.id }) { index, chapter ->
                val currentIndex by rememberUpdatedState(index)
                val checked = chapter.id in selected.value
                Row(
                    Modifier
                        .padding(horizontal = 20.dp, vertical = 4.dp)
                        .fillMaxWidth()
                        .zIndex(if (index == draggingIndex) 1f else 0f)
                        .graphicsLayer { translationY = if (index == draggingIndex) dragOffset else 0f }
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (checked || index == draggingIndex) appColors.accentSoft else colors.page)
                        .border(1.dp, if (checked) colors.accent.copy(alpha = 0.4f) else colors.divider.decorativeBorder(), RoundedCornerShape(14.dp))
                        .selectable(selected = checked, role = Role.Checkbox, onClick = {
                            selected.value = if (checked) selected.value - chapter.id else selected.value + chapter.id
                        })
                        .heightIn(min = 76.dp)
                        .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(22.dp).clip(CircleShape)
                            .background(if (checked) colors.accent else Color.Transparent)
                            .border(1.5.dp, if (checked) colors.accent else colors.secondary.copy(alpha = 0.6f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (checked) Icon(Icons.Filled.Check, null, Modifier.size(14.dp), tint = appColors.onAccent)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f).padding(vertical = 2.dp)) {
                        Text(chapter.title, color = colors.text, fontSize = 15.sp, lineHeight = 23.sp,
                            fontWeight = if (checked) FontWeight.Medium else FontWeight.Normal,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("${TextTool.countWords(chapter.content)}字", Modifier.padding(top = 4.dp),
                            color = colors.secondary, fontSize = 12.sp, lineHeight = 18.sp)
                    }
                    // 拖拽手柄：按住即可拖动调整顺序（拖动结束即时落库）
                    Box(
                        Modifier
                            .size(40.dp)
                            .pointerInput(Unit) {
                                detectDragGestures(
                                    onDragStart = {
                                        draggingIndex = currentIndex
                                        dragOffset = 0f
                                    },
                                    onDrag = { change, amount ->
                                        change.consume()
                                        dragOffset += amount.y
                                        val info = listState.layoutInfo.visibleItemsInfo
                                            .firstOrNull { it.index == draggingIndex }
                                            ?: return@detectDragGestures
                                        val center = info.offset + dragOffset + info.size / 2f
                                        val targetItem = listState.layoutInfo.visibleItemsInfo
                                            .firstOrNull { center >= it.offset && center <= it.offset + it.size }
                                            ?: return@detectDragGestures
                                        if (targetItem.index != draggingIndex) {
                                            val moved = order.removeAt(draggingIndex)
                                            order.add(targetItem.index, moved)
                                            dragOffset = info.offset + dragOffset - targetItem.offset
                                            draggingIndex = targetItem.index
                                        }
                                    },
                                    onDragEnd = {
                                        draggingIndex = -1
                                        dragOffset = 0f
                                        onReorder(order.map { it.id })
                                    },
                                    onDragCancel = {
                                        draggingIndex = -1
                                        dragOffset = 0f
                                    }
                                )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.DragHandle,
                            contentDescription = "拖动排序",
                            tint = colors.secondary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
            if (order.isEmpty()) {
                item {
                    Column(Modifier.fillMaxWidth().padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.Article, null, Modifier.size(36.dp), tint = colors.secondary)
                        Text("本卷暂无章节", Modifier.padding(top = 12.dp), color = colors.secondary, fontSize = 14.sp)
                    }
                }
            }
        }

        // 底部批量操作区：两行三列
        Surface(
            color = overlayColor(colors.page),
            contentColor = colors.text,
            border = uiBorderStroke(1.dp, colors.divider),
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            shadowElevation = surfaceElevation(8.dp)
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 12.dp, vertical = 12.dp)
            ) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("已选 ${selectedIds.size} 章", Modifier.weight(1f), color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text("共 ${order.size} 章", color = colors.secondary, fontSize = 12.sp)
                }
                Spacer(Modifier.height(6.dp))
                BatchActionRow(
                    listOf(
                        BatchAction("移动至", enabled = selectedIds.isNotEmpty()) { showMovePicker = true },
                        BatchAction("删除所选", enabled = selectedIds.isNotEmpty(), danger = true) {
                            confirmDelete = true
                        },
                        BatchAction("合并为单章", enabled = selectedIds.size >= 2) { confirmMerge = true }
                    )
                )
                BatchActionRow(
                    listOf(
                        BatchAction("合并生成TXT", enabled = selectedIds.isNotEmpty()) {
                            book?.let { b ->
                                val sel = order.filter { it.id in selected.value }
                                scope.launch {
                                    val f = ExportUtil.chaptersToTxt(context, b, sel)
                                    ExportUtil.shareFile(context, f, "text/plain", "分享章节")
                                }
                            }
                        },
                        BatchAction("合并生成WORD", enabled = selectedIds.isNotEmpty()) {
                            book?.let { b ->
                                val sel = order.filter { it.id in selected.value }
                                scope.launch {
                                    val f = ExportUtil.bookToWord(context, b, sel, singleFile = true)
                                    ExportUtil.shareFile(context, f, "application/msword", "分享章节")
                                }
                            }
                        },
                        BatchAction("章节序号重排", enabled = order.isNotEmpty()) { onRenumber() }
                    )
                )
            }
        }
    }

    // 移动至：选择目标分卷（含新建分卷）
    if (showMovePicker) {
        val ids = selectedIds
        ActionMenuDialog(
            title = "移动至分卷（已选 ${ids.size} 章）",
            actions = buildList {
                add("（未分卷）" to { onMoveToVolume(ids, null); showMovePicker = false })
                volumes.forEach { v -> add(v.title to { onMoveToVolume(ids, v.id); showMovePicker = false }) }
                add("新建分卷并移入" to { onMoveToNewVolume(ids); showMovePicker = false })
            },
            onDismiss = { showMovePicker = false }
        )
    }

    if (confirmDelete) {
        val count = selectedIds.size
        DeleteConfirmDialog(
            type = "章节",
            name = "已选的 $count 个章节",
            note = "所选章节的正文与梗概将无法恢复。",
            onConfirm = {
                onDelete(selectedIds)
                confirmDelete = false
            },
            onDismiss = { confirmDelete = false }
        )
    }

    if (confirmMerge) {
        val count = selectedIds.size
        ConfirmDialog(
            title = "将已选的 $count 个章节合并为单章？",
            message = "合并后原章节将被删除，合并结果无法自动拆分。",
            confirmText = "合并",
            onConfirm = { onMerge(selectedIds) },
            onDismiss = { confirmMerge = false }
        )
    }
}

/** 批量操作区的一行：三个等宽文字按钮 */
@Composable
private fun BatchActionRow(buttons: List<BatchAction>) {
    val colors = bookDetailColors()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        buttons.forEach { b ->
            val icon = when (b.label) {
                "移动至" -> Icons.Outlined.DriveFileMove
                "删除所选" -> Icons.Outlined.DeleteOutline
                "合并为单章" -> Icons.Outlined.MergeType
                "章节序号重排" -> Icons.Outlined.FormatListNumbered
                else -> Icons.Outlined.FileDownload
            }
            TextButton(
                onClick = b.onClick,
                enabled = b.enabled,
                modifier = Modifier.weight(1f).heightIn(min = 68.dp),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 10.dp),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = if (b.danger) MaterialTheme.colorScheme.error else colors.accent,
                    containerColor = if (b.danger) MaterialTheme.colorScheme.error.copy(alpha = 0.05f) else appColors.accentSoft,
                    disabledContentColor = colors.secondary.copy(alpha = 0.5f)
                )
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(icon, null, Modifier.size(21.dp))
                    Text(b.label, fontSize = 11.sp, lineHeight = 16.sp, maxLines = 2, textAlign = TextAlign.Center)
                }
            }
        }
    }
    Spacer(Modifier.height(6.dp))
}

/** 统一样式的操作菜单弹窗 */
@Composable
private fun ActionMenuDialog(
    title: String,
    actions: List<Pair<String, () -> Unit>>,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    headerIcon: ImageVector = Icons.Outlined.FolderOpen,
    icons: List<ImageVector> = emptyList(),
    descriptions: List<String> = emptyList(),
    destructiveIndices: Set<Int> = emptySet()
) {
    BookDetailActionMenu(title, actions, onDismiss, subtitle, headerIcon, icons, descriptions, destructiveIndices)
}

/** 统一样式的二次确认弹窗（删除等破坏性操作） */
@Composable
private fun ConfirmDialog(
    title: String,
    message: String,
    confirmText: String = "删除",
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        icon = {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.errorContainer) {
                Icon(
                    Icons.Filled.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(8.dp).size(20.dp)
                )
            }
        },
        title = {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        },
        text = {
            Text(message, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(); onDismiss() },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) { Text(confirmText) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

/** 统一样式的新增标签弹窗 */
@Composable
internal fun AddLabelDialog(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    OutlineLabelCreationDialog(
        text = text,
        onTextChange = { text = it },
        onDismiss = onDismiss,
        onConfirm = { onConfirm(text.trim()) }
    )
}

@Composable
internal fun NameInputDialog(
    title: String,
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.revealOnIme().fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                enabled = text.isNotBlank(),
                onClick = { onConfirm(text.trim()) },
                shape = RoundedCornerShape(12.dp)
            ) { Text("确定") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}
