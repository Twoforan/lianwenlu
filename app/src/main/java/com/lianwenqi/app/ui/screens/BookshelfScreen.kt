package com.lianwenqi.app.ui.screens

import android.widget.Toast

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VerticalAlignTop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.R
import com.lianwenqi.app.data.BookSummary
import com.lianwenqi.app.data.SortMode
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.BookGroup
import com.lianwenqi.app.ui.appViewModel
import com.lianwenqi.app.ui.components.BookCover
import com.lianwenqi.app.ui.components.BookFormDialog
import com.lianwenqi.app.ui.components.DeleteConfirmDialog
import com.lianwenqi.app.ui.components.EmptyHint
import com.lianwenqi.app.util.ExportUtil
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val timeFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA)

/**
 * 书架配色：浅色值与设计稿完全一致；夜间模式使用对应深色值，避免硬编码浅色在深色主题下不可读。
 */
private data class ShelfPalette(
    val page: Color,
    val card: Color,
    val cardBorder: Color,
    val mainText: Color,
    val secondaryText: Color,
    val chipBg: Color,
    val chipBorder: Color,
    val chipText: Color,
    val headerIcon: Color,
    val iconButtonBg: Color,
    val iconButtonBorder: Color,
    val accent: Color,
    val pinText: Color
)

private val LightShelfPalette = ShelfPalette(
    page = Color(0xFFF5F6FA),
    card = Color.White,
    cardBorder = Color(0xFFEAECF2),
    mainText = Color(0xFF000000),
    secondaryText = Color(0xFF939BAD),
    chipBg = Color.White,
    chipBorder = Color(0xFFE3E6EE),
    chipText = Color(0xFF000000),
    headerIcon = Color(0xFF000000),
    iconButtonBg = Color.White,
    iconButtonBorder = Color(0xFFE3E6EE),
    accent = Color(0xFF6658E8),
    pinText = Color(0xFF6658E8)
)

private val DarkShelfPalette = ShelfPalette(
    page = Color(0xFF17161C),
    card = Color(0xFF201F28),
    cardBorder = Color(0xFF2E2C38),
    mainText = Color(0xFFF2EFF7),
    secondaryText = Color(0xFF9C97A8),
    chipBg = Color(0xFF201F28),
    chipBorder = Color(0xFF34313F),
    chipText = Color(0xFFF2EFF7),
    headerIcon = Color(0xFFE4E0EC),
    iconButtonBg = Color(0xFF201F28),
    iconButtonBorder = Color(0xFF34313F),
    accent = Color(0xFF8677F0),
    pinText = Color(0xFF9F94FF)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookshelfScreen(
    onOpenBook: (Long) -> Unit,
    onPreviewBook: (Long, Long) -> Unit,
    onOpenAi: () -> Unit
) {
    val vm = appViewModel { BookshelfViewModel(it) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val shelfBooks by vm.shelfBooks.collectAsState()
    val groupFilter by vm.groupFilter.collectAsState()
    val books = shelfBooks?.books.orEmpty()
    val visibleBooks = remember(books, groupFilter) {
        when (groupFilter) {
            null -> books
            -1L -> books.filter { it.book.groupId == null }
            else -> books.filter { it.book.groupId == groupFilter }
        }
    }
    val previewMode by vm.previewMode.collectAsState()
    val listMode by vm.listMode.collectAsState()
    val night by vm.nightMode.collectAsState()
    /** 自定义书架背景图；null 时沿用默认纯色背景 */
    val shelfBackground by vm.shelfBackground.collectAsState()
    val sortMode by vm.sortMode.collectAsState()
    val sortAsc by vm.sortAsc.collectAsState()
    val groups by vm.groups.collectAsState()
    val styleLibrary by vm.styleLibrary.collectAsState()
    val aiModels by vm.aiModels.collectAsState()
    val aiProviders by vm.aiProviders.collectAsState()
    val aiProviderKeys by vm.aiProviderKeys.collectAsState()
    val palette = if (night) DarkShelfPalette else LightShelfPalette

    var showCreate by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var sheetBook by remember { mutableStateOf<BookSummary?>(null) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showGroupPicker by remember { mutableStateOf(false) }
    var showCreateGroup by remember { mutableStateOf(false) }
    var showGroupManagement by remember { mutableStateOf(false) }
    var deleteGroupTarget by remember { mutableStateOf<BookGroup?>(null) }
    var showGroupFilterMenu by remember { mutableStateOf(false) }
    var showBatchGroupPicker by remember { mutableStateOf(false) }
    var batchMode by remember { mutableStateOf(false) }
    // 待确认删除：单本 / 批量
    var deleteTarget by remember { mutableStateOf<Book?>(null) }
    var confirmBatchDelete by remember { mutableStateOf(false) }
    // 编辑目标书籍（更多菜单「编辑」）
    var editBookTarget by remember { mutableStateOf<Book?>(null) }
    val selected = remember { mutableStateOf(setOf<Long>()) }
    // 复制目标书籍：非空时展示「复制内容多选」弹窗
    var copyTarget by remember { mutableStateOf<BookSummary?>(null) }
    // 新增 / 复制成功后待定位的新书 id：列表刷新后滚动到该位置
    var locateBookId by remember { mutableStateOf<Long?>(null) }
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    val appliedSort = shelfBooks?.let { it.sortMode to it.sortAsc }
    var previousSort by remember { mutableStateOf(appliedSort) }

    // 等新排序结果进入同一帧后再回顶，覆盖 Lazy 容器按旧书籍 key 保持位置的行为。
    // 同时重置另一种布局，避免切换列表 / 图墙后回到旧的滚动位置；初次进入不干预恢复。
    LaunchedEffect(appliedSort, visibleBooks, locateBookId, listMode) {
        val current = appliedSort ?: return@LaunchedEffect
        if (previousSort != null && previousSort != current) {
            previousSort = current
            locateBookId = null
            listState.requestScrollToItem(0)
            gridState.requestScrollToItem(0)
            return@LaunchedEffect
        }
        previousSort = current
        val target = locateBookId ?: return@LaunchedEffect
        val index = visibleBooks.indexOfFirst { it.book.id == target }
        if (index >= 0) {
            if (listMode) listState.animateScrollToItem(index) else gridState.animateScrollToItem(index)
            locateBookId = null
        }
    }

    fun previewBook(bookId: Long) {
        scope.launch {
            val chapterId = vm.firstPreviewChapterId(bookId)
            if (chapterId == null) {
                Toast.makeText(context, "该书还没有章节", Toast.LENGTH_SHORT).show()
            } else {
                onPreviewBook(bookId, chapterId)
            }
        }
    }

    fun openBook(bookId: Long) {
        if (previewMode) previewBook(bookId) else onOpenBook(bookId)
    }

    // 批量管理下按返回键退出多选
    BackHandler(enabled = batchMode) {
        batchMode = false
        selected.value = emptySet()
    }

    // 自定义背景铺满整页（含顶部栏与状态栏区域）；无背景时保持原纯色页面
    val customBackground = shelfBackground
    Box(Modifier.fillMaxSize()) {
        if (customBackground != null) {
            AsyncImage(
                model = File(customBackground),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    Scaffold(
        containerColor = if (customBackground != null) Color.Transparent else palette.page,
        bottomBar = {
            if (batchMode) {
                ShelfBatchManagementPanel(
                    selectedCount = selected.value.size,
                    visibleCount = visibleBooks.size,
                    allSelected = visibleBooks.isNotEmpty() && visibleBooks.all { it.book.id in selected.value },
                    night = night,
                    onToggleAll = {
                        val allSelected = visibleBooks.all { it.book.id in selected.value }
                        selected.value = if (allSelected) emptySet() else visibleBooks.map { it.book.id }.toSet()
                    },
                    onMoveToGroup = { showBatchGroupPicker = true },
                    onDelete = { confirmBatchDelete = true },
                    onDismiss = {
                        batchMode = false
                        selected.value = emptySet()
                    }
                )
            }
        },
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (customBackground != null) Color.Transparent else palette.page
                    )
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 19.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(49.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (batchMode) "已选 ${selected.value.size} 本" else "书架",
                        color = palette.mainText,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SquareIconButton(
                            iconRes = if (night) R.drawable.ic_shelf_sunny else R.drawable.ic_shelf_moon,
                            description = if (night) "切换日间模式" else "切换夜间模式",
                            iconWidth = 20.dp,
                            iconHeight = 20.dp,
                            tint = palette.headerIcon,
                            background = palette.iconButtonBg,
                            borderColor = palette.iconButtonBorder
                        ) { vm.toggleNight() }
                        SquareIconButton(
                            iconRes = R.drawable.ic_shelf_add,
                            description = "新建书籍",
                            iconWidth = 12.dp,
                            iconHeight = 12.dp,
                            tint = Color.White,
                            background = palette.accent,
                            borderColor = null,
                            shape = RoundedCornerShape(13.dp),
                            shadowElevation = 7.dp
                        ) { showCreate = true }
                        Box {
                            SquareIconButton(
                                iconRes = R.drawable.ic_shelf_more_h,
                                description = "更多",
                                iconWidth = 18.dp,
                                iconHeight = 4.dp,
                                tint = palette.headerIcon,
                                background = palette.iconButtonBg,
                                borderColor = palette.iconButtonBorder
                            ) { showMoreMenu = true }
                            DropdownMenu(
                                expanded = showMoreMenu,
                                onDismissRequest = { showMoreMenu = false },
                                modifier = Modifier.width(131.dp),
                                offset = DpOffset(0.dp, 8.dp),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, palette.chipBorder),
                                containerColor = palette.card,
                                tonalElevation = 0.dp,
                                shadowElevation = 8.dp
                            ) {
                                ShelfMoreMenuItem(
                                    text = if (listMode) "图墙模式" else "列表模式",
                                    palette = palette,
                                    onClick = { vm.toggleListMode(); showMoreMenu = false }
                                )
                                HorizontalDivider(color = palette.chipBorder, thickness = 1.dp)
                                ShelfMoreMenuItem(
                                    text = if (batchMode) "退出批量管理" else "批量管理",
                                    palette = palette,
                                    onClick = {
                                        batchMode = !batchMode
                                        selected.value = emptySet()
                                        showMoreMenu = false
                                    }
                                )
                                HorizontalDivider(color = palette.chipBorder, thickness = 1.dp)
                                ShelfMoreMenuItem(
                                    text = "创建分组",
                                    palette = palette,
                                    onClick = { showCreateGroup = true; showMoreMenu = false }
                                )
                                HorizontalDivider(color = palette.chipBorder, thickness = 1.dp)
                                ShelfMoreMenuItem(
                                    text = "分组管理",
                                    palette = palette,
                                    onClick = { showGroupManagement = true; showMoreMenu = false }
                                )
                            }
                    }
                }
                }
                Spacer(Modifier.height(21.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().height(31.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "共${visibleBooks.size}本",
                        color = palette.secondaryText,
                        fontSize = 11.sp,
                        maxLines = 1
                    )
                    Spacer(Modifier.weight(1f))
                    // 分组筛选：只显示某个分组的书籍
                    Box {
                        ToolbarChip(
                            text = if (groupFilter == -1L) "未分组" else
                                groups.firstOrNull { it.id == groupFilter }?.name ?: "全部分组",
                            palette = palette,
                            onClick = { showGroupFilterMenu = true }
                        )
                        val menuContentDirection = LocalLayoutDirection.current
                        // 右沿对齐、向左展开；菜单条目保留原有文字方向。
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                            DropdownMenu(
                                expanded = showGroupFilterMenu,
                                onDismissRequest = { showGroupFilterMenu = false },
                                modifier = Modifier.width(131.dp),
                                offset = DpOffset(0.dp, 8.dp),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, palette.chipBorder),
                                containerColor = palette.card,
                                tonalElevation = 0.dp,
                                shadowElevation = 8.dp
                            ) {
                                CompositionLocalProvider(LocalLayoutDirection provides menuContentDirection) {
                                    ShelfMoreMenuItem(
                                        text = "全部分组",
                                        palette = palette,
                                        onClick = { vm.setGroupFilter(null); showGroupFilterMenu = false }
                                    )
                                    groups.forEach { g ->
                                        HorizontalDivider(color = palette.chipBorder, thickness = 1.dp)
                                        ShelfMoreMenuItem(
                                            text = g.name,
                                            palette = palette,
                                            onClick = { vm.setGroupFilter(g.id); showGroupFilterMenu = false }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Box {
                        SortButton(sortMode = sortMode, sortAsc = sortAsc, palette = palette) {
                            showSortMenu = true
                        }
                        DropdownMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false },
                            modifier = Modifier.width(131.dp),
                            offset = DpOffset(0.dp, 8.dp),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, palette.chipBorder),
                            containerColor = palette.card,
                            tonalElevation = 0.dp,
                            shadowElevation = 8.dp
                        ) {
                            ShelfMoreMenuItem(
                                text = "按时间",
                                palette = palette,
                                onClick = {
                                    vm.setSort(SortMode.TIME, sortAsc)
                                    showSortMenu = false
                                }
                            )
                            HorizontalDivider(color = palette.chipBorder, thickness = 1.dp)
                            ShelfMoreMenuItem(
                                text = "按名称",
                                palette = palette,
                                onClick = {
                                    vm.setSort(SortMode.NAME, sortAsc)
                                    showSortMenu = false
                                }
                            )
                            HorizontalDivider(color = palette.chipBorder, thickness = 1.dp)
                            ShelfMoreMenuItem(
                                text = "正序",
                                palette = palette,
                                onClick = {
                                    vm.setSort(SortMode.valueOf(sortMode), true)
                                    showSortMenu = false
                                }
                            )
                            HorizontalDivider(color = palette.chipBorder, thickness = 1.dp)
                            ShelfMoreMenuItem(
                                text = "倒序",
                                palette = palette,
                                onClick = {
                                    vm.setSort(SortMode.valueOf(sortMode), false)
                                    showSortMenu = false
                                }
                            )
                        }
                    }
                    Spacer(Modifier.width(11.dp))
                    ShelfModeButton(previewMode = previewMode, palette = palette) {
                        vm.togglePreviewMode()
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            Column(modifier = Modifier.fillMaxSize()) {

                if (visibleBooks.isEmpty()) {
                    EmptyHint(
                        if (books.isEmpty()) "还没有书籍，点击右上角 + 新建"
                        else "该分组下暂无书籍",
                        Modifier.fillMaxSize()
                    )
                } else if (listMode) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize().testTag("bookshelf-list"),
                        contentPadding = PaddingValues(start = 19.dp, end = 19.dp, bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(visibleBooks, key = { it.book.id }) { item ->
                            ShelfBookRow(
                                item = item,
                                checked = item.book.id in selected.value,
                                batchMode = batchMode,
                                palette = palette,
                                onToggleCheck = { toggleSelection(selected, item.book.id) },
                                onClick = { openBook(item.book.id) },
                                onMore = { sheetBook = item },
                                onPin = { vm.togglePin(item.book) }
                            )
                        }
                    }
                } else {
                    // 图墙模式：一行三本，封面 110×135，书名与置顶同一行
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        state = gridState,
                        modifier = Modifier.fillMaxSize().testTag("bookshelf-grid"),
                        contentPadding = PaddingValues(
                            start = 29.dp,
                            end = 29.dp,
                            top = 12.dp,
                            bottom = 12.dp
                        ),
                        horizontalArrangement = Arrangement.spacedBy(25.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        items(visibleBooks, key = { it.book.id }) { item ->
                            BookGridItem(
                                item = item,
                                batchMode = batchMode,
                                checked = item.book.id in selected.value,
                                palette = palette,
                                onToggleCheck = { toggleSelection(selected, item.book.id) },
                                onClick = { openBook(item.book.id) },
                                onMore = { sheetBook = item },
                                onPin = { vm.togglePin(item.book) }
                            )
                        }
                    }
                }
            }

        }
    }

    if (showCreate) {
        BookFormDialog(
            dialogTitle = "添加书籍",
            initial = null,
            groups = groups,
            styleLibrary = styleLibrary,
            aiModels = aiModels,
            aiProviders = aiProviders,
            aiProviderKeys = aiProviderKeys,
            onRetryStyleProfiles = vm::retryStyleProfiles,
            onPickCover = { uri, cb -> vm.pickCover(uri, cb) },
            onCreateGroup = { vm.createGroupAndGet(it) },
            onConfirm = { r ->
                // 创建成功后关闭弹窗并定位到书架里的新书；失败时保留弹窗并提示原因
                vm.createBook(
                    title = r.title,
                    intro = r.intro,
                    coverPath = r.coverPath,
                    coverColor = r.coverColor,
                    volumePrefix = r.volumePrefix,
                    chapterPrefix = r.chapterPrefix,
                    groupId = r.groupId,
                    styleId = r.styleId,
                    coverGlyph = r.coverGlyph,
                    coverEnglish = r.coverEnglish,
                    coverTitleMode = r.coverTitleMode,
                    aiModelId = r.aiModelId,
                    onCreated = { id ->
                        showCreate = false
                        locateBookId = id
                    },
                    onError = { message ->
                        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                    }
                )
            },
            onDismiss = { showCreate = false }
        )
    }

    // 编辑书籍：封面 / 书名 / 简介 / 分组 / 前缀 / 文风绑定（换绑或解除绑定）
    editBookTarget?.let { target ->
        BookFormDialog(
            dialogTitle = "编辑书籍",
            initial = target,
            groups = groups,
            styleLibrary = styleLibrary,
            aiModels = aiModels,
            aiProviders = aiProviders,
            aiProviderKeys = aiProviderKeys,
            onRetryStyleProfiles = vm::retryStyleProfiles,
            onPickCover = { uri, cb -> vm.pickCover(uri, cb) },
            onCreateGroup = { vm.createGroupAndGet(it) },
            onConfirm = { r ->
                // 保存成功后关闭弹窗；失败时保留弹窗与原绑定，并提示原因
                vm.updateBook(
                    bookId = target.id,
                    title = r.title,
                    intro = r.intro,
                    coverPath = r.coverPath,
                    coverColor = r.coverColor,
                    volumePrefix = r.volumePrefix,
                    chapterPrefix = r.chapterPrefix,
                    groupId = r.groupId,
                    styleId = r.styleId,
                    coverGlyph = r.coverGlyph,
                    coverEnglish = r.coverEnglish,
                    coverTitleMode = r.coverTitleMode,
                    aiModelId = r.aiModelId,
                    onUpdated = {
                        editBookTarget = null
                        // 文风块在会话前缀里冻结：换绑 / 解绑只影响之后新建的对话
                        if (r.styleId != target.styleId) {
                            val message = if (r.styleId == 0L) {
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
            onDismiss = { editBookTarget = null }
        )
    }
    }

    if (showGroupManagement) {
        ShelfGroupManagementDialog(
            night = night,
            groups = groups,
            bookCounts = groups.associate { group -> group.id to books.count { it.book.groupId == group.id } },
            onDismiss = { showGroupManagement = false },
            onSelect = { group ->
                vm.setGroupFilter(group.id)
                showGroupManagement = false
            },
            onCreate = {
                showGroupManagement = false
                showCreateGroup = true
            },
            onDelete = { group -> deleteGroupTarget = group }
        )
    }

    if (showCreateGroup) {
        ShelfCreateGroupDialog(
            night = night,
            onDismiss = { showCreateGroup = false },
            onCreate = { name -> vm.createGroupAndGet(name) }
        )
    }

    deleteGroupTarget?.let { group ->
        ShelfDeleteGroupDialog(
            night = night,
            groupName = group.name,
            bookCount = books.count { it.book.groupId == group.id },
            onDismiss = { deleteGroupTarget = null },
            onConfirm = {
                vm.deleteGroup(group.id)
                deleteGroupTarget = null
            }
        )
    }

    sheetBook?.let { item ->
        ShelfBookMoreSheet(
            item = item,
            night = night,
            onDismiss = { sheetBook = null },
            actions = listOf(
                ShelfBookAction(
                    Icons.Filled.MenuBook,
                    if (previewMode) "进入详情" else "预览本书"
                ) {
                    sheetBook = null
                    if (previewMode) onOpenBook(item.book.id) else previewBook(item.book.id)
                },
                ShelfBookAction(Icons.Filled.Edit, "编辑本书") {
                    editBookTarget = item.book
                    sheetBook = null
                },
                ShelfBookAction(Icons.Filled.FileDownload, "导出书籍") { showExportDialog = true },
                ShelfBookAction(Icons.Filled.DriveFileMove, "移至分组") { showGroupPicker = true },
                ShelfBookAction(Icons.Filled.Share, "分享本书") {
                    sheetBook = null
                    scope.launch {
                        val chapters = vm.chaptersOf(item.book.id)
                        val volumes = vm.volumesOf(item.book.id)
                        val f = ExportUtil.bookToTxt(context, item.book, volumes, chapters, singleFile = true)
                        ExportUtil.shareFile(context, f, "text/plain", "分享书籍")
                    }
                },
                ShelfBookAction(Icons.Filled.VerticalAlignTop, if (item.book.pinned) "取消置顶" else "置顶本书") {
                    vm.togglePin(item.book); sheetBook = null
                },
                ShelfBookAction(Icons.Filled.ContentCopy, "复制本书") {
                    copyTarget = item
                    sheetBook = null
                },
                ShelfBookAction(Icons.Filled.DeleteOutline, "删除本书", danger = true) {
                    deleteTarget = item.book
                    sheetBook = null
                }
            )
        )
    }

    // 复制本书：仅替换弹窗展示，沿用原有复制与定位逻辑。
    copyTarget?.let { target ->
        ShelfCopyBookDialog(
            book = target.book,
            night = night,
            onDismiss = { copyTarget = null },
            onCopy = { copyOutline, copySummaries, copyContent ->
                copyTarget = null
                vm.copyBook(target.book.id, copyOutline, copySummaries, copyContent) { newId ->
                    if (newId > 0) {
                        Toast.makeText(context, "已复制为新书", Toast.LENGTH_SHORT).show()
                        locateBookId = newId
                    } else {
                        Toast.makeText(context, "复制失败", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }

    // 单本删除确认
    deleteTarget?.let { b ->
        DeleteConfirmDialog(
            type = "书籍",
            name = "《${b.title}》",
            note = "该书的全部章节、大纲与对话数据将一并删除，且无法恢复。",
            onConfirm = {
                vm.deleteBook(b.id)
                deleteTarget = null
            },
            onDismiss = { deleteTarget = null }
        )
    }

    // 批量删除确认
    if (confirmBatchDelete) {
        val count = selected.value.size
        DeleteConfirmDialog(
            type = "书籍",
            name = "已选的 $count 本",
            note = "所选书籍的全部章节、大纲与对话数据将一并删除，且无法恢复。",
            onConfirm = {
                vm.deleteBooks(selected.value)
                selected.value = emptySet()
                batchMode = false
                confirmBatchDelete = false
            },
            onDismiss = { confirmBatchDelete = false }
        )
    }

    if (showExportDialog) {
        val book = sheetBook?.book
        AlertDialog(
            onDismissRequest = { showExportDialog = false },
            title = { Text("导出书籍") },
            text = {
                Column {
                    ExportOption("导出整本为单个 txt") {
                        doExport(scope, context, vm, book, ExportKind.BOOK_TXT_SINGLE)
                        showExportDialog = false; sheetBook = null
                    }
                    ExportOption("导出所有章节为 txt") {
                        doExport(scope, context, vm, book, ExportKind.BOOK_TXT_ALL)
                        showExportDialog = false; sheetBook = null
                    }
                    ExportOption("导出整本为单个 word") {
                        doExport(scope, context, vm, book, ExportKind.BOOK_DOC_SINGLE)
                        showExportDialog = false; sheetBook = null
                    }
                    ExportOption("导出所有章节为 word") {
                        doExport(scope, context, vm, book, ExportKind.BOOK_DOC_ALL)
                        showExportDialog = false; sheetBook = null
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showExportDialog = false }) { Text("关闭") } }
        )
    }

    if (showGroupPicker) {
        val target = sheetBook
        ShelfMoveGroupDialog(
            night = night,
            groups = groups,
            title = "移动到分组",
            subtitle = target?.let { "选择《${it.book.title}》的新分组。" } ?: "选择书籍的新分组。",
            initialGroupId = target?.book?.groupId,
            hasInitialSelection = target != null,
            onDismiss = { showGroupPicker = false },
            onMove = { groupId ->
                target?.let { vm.moveToGroup(it.book.id, groupId) }
                showGroupPicker = false
                sheetBook = null
            }
        )
    }

    if (showBatchGroupPicker) {
        val selectedIds = selected.value
        val selectedGroupIds = books.filter { it.book.id in selectedIds }.map { it.book.groupId }.distinct()
        val hasSingleCurrentGroup = selectedIds.isNotEmpty() && selectedGroupIds.size == 1
        ShelfMoveGroupDialog(
            night = night,
            groups = groups,
            title = "移动到分组",
            subtitle = "为已选的 ${selectedIds.size} 本书选择目标分组。",
            initialGroupId = selectedGroupIds.firstOrNull(),
            hasInitialSelection = hasSingleCurrentGroup,
            onDismiss = { showBatchGroupPicker = false },
            onMove = { groupId ->
                vm.moveBooksToGroup(selectedIds, groupId)
                showBatchGroupPicker = false
                selected.value = emptySet()
                batchMode = false
            }
        )
    }
}

/** 批量管理下切换某本书的勾选状态 */
private fun toggleSelection(selected: androidx.compose.runtime.MutableState<Set<Long>>, id: Long) {
    selected.value =
        if (id in selected.value) selected.value - id else selected.value + id
}

private enum class ExportKind { BOOK_TXT_SINGLE, BOOK_TXT_ALL, BOOK_DOC_SINGLE, BOOK_DOC_ALL }

private fun doExport(
    scope: kotlinx.coroutines.CoroutineScope,
    context: android.content.Context,
    vm: BookshelfViewModel,
    book: Book?,
    kind: ExportKind
) {
    if (book == null) return
    scope.launch {
        val chapters = vm.chaptersOf(book.id)
        when (kind) {
            ExportKind.BOOK_TXT_SINGLE -> {
                val f = ExportUtil.bookToTxt(context, book, vm.volumesOf(book.id), chapters, true)
                ExportUtil.shareFile(context, f, "text/plain")
            }
            ExportKind.BOOK_TXT_ALL -> {
                val f = ExportUtil.bookToTxt(context, book, vm.volumesOf(book.id), chapters, false)
                ExportUtil.shareFile(context, f, "text/plain")
            }
            ExportKind.BOOK_DOC_SINGLE -> {
                val f = ExportUtil.bookToWord(context, book, chapters, true)
                ExportUtil.shareFile(context, f, "application/msword")
            }
            ExportKind.BOOK_DOC_ALL -> {
                val f = ExportUtil.bookToWord(context, book, chapters, false)
                ExportUtil.shareFile(context, f, "application/msword")
            }
        }
    }
}

@Composable
private fun ExportOption(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp)
    )
}

/** 参考书架设计稿的紧凑菜单行：34dp 高、12sp 黑体、左右 15dp 内边距 */
@Composable
private fun ShelfMoreMenuItem(
    text: String,
    palette: ShelfPalette,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 15.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(
            text = text,
            color = palette.mainText,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** 顶部方形图标按钮：36dp 白底描边 / 紫色新建按钮共用 */
@Composable
private fun SquareIconButton(
    iconRes: Int,
    description: String,
    iconWidth: Dp,
    iconHeight: Dp,
    tint: Color,
    background: Color,
    borderColor: Color?,
    shape: RoundedCornerShape = RoundedCornerShape(10.dp),
    shadowElevation: Dp = 0.dp,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier.size(36.dp),
        shape = shape,
        color = background,
        border = borderColor?.let { BorderStroke(1.dp, it) },
        shadowElevation = shadowElevation
    ) {
        Box(
            modifier = Modifier.fillMaxSize().clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(iconRes),
                contentDescription = description,
                colorFilter = ColorFilter.tint(tint),
                modifier = Modifier.size(width = iconWidth, height = iconHeight)
            )
        }
    }
}

/** 第二行白色胶囊：分组筛选 */
@Composable
private fun ToolbarChip(text: String, palette: ShelfPalette, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .height(31.dp)
            .widthIn(min = 75.dp, max = 150.dp)
            .testTag("bookshelf-group-filter")
            .clip(RoundedCornerShape(10.dp))
            .background(palette.chipBg)
            .border(1.dp, palette.chipBorder, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            color = palette.chipText,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** 第二行描边排序按钮：图标随当前排序方式与正倒序变化。 */
@Composable
private fun SortButton(
    sortMode: String,
    sortAsc: Boolean,
    palette: ShelfPalette,
    onClick: () -> Unit
) {
    val iconRes = when {
        sortMode == "TIME" && sortAsc -> R.drawable.ic_sort_time_asc
        sortMode == "TIME" -> R.drawable.ic_sort_time_desc
        sortAsc -> R.drawable.ic_sort_name_asc
        else -> R.drawable.ic_sort_name_desc
    }
    Surface(
        modifier = Modifier.size(31.dp),
        shape = RoundedCornerShape(10.dp),
        color = palette.iconButtonBg,
        border = BorderStroke(1.dp, palette.iconButtonBorder)
    ) {
        Box(
            modifier = Modifier.fillMaxSize().clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(iconRes),
                contentDescription = "排序方式",
                colorFilter = ColorFilter.tint(palette.headerIcon),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/** 当前入口模式：编辑用参考稿白色铅笔，预览用白色眼睛。 */
@Composable
private fun ShelfModeButton(previewMode: Boolean, palette: ShelfPalette, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.size(31.dp),
        shape = RoundedCornerShape(10.dp),
        color = palette.accent,
        shadowElevation = 5.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .semantics { stateDescription = if (previewMode) "预览模式" else "编辑模式" }
                .clickable(role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(
                    if (previewMode) R.drawable.ic_shelf_preview_mode else R.drawable.ic_shelf_edit_mode
                ),
                contentDescription = if (previewMode) "切换到编辑模式" else "切换到预览模式",
                colorFilter = ColorFilter.tint(Color.White),
                modifier = if (previewMode) Modifier.size(17.dp)
                    else Modifier.size(width = 14.dp, height = 13.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ShelfBookRow(
    item: BookSummary,
    checked: Boolean,
    batchMode: Boolean,
    palette: ShelfPalette,
    onToggleCheck: () -> Unit,
    onClick: () -> Unit,
    onMore: () -> Unit,
    onPin: () -> Unit
) {
    val highlighted = batchMode && checked
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(128.dp)
            .combinedClickable(
                onClick = { if (batchMode) onToggleCheck() else onClick() },
                onLongClick = onMore
            ),
        shape = RoundedCornerShape(15.dp),
        color = palette.card,
        border = BorderStroke(
            if (highlighted) 1.5.dp else 1.dp,
            if (highlighted) palette.accent else palette.cardBorder
        ),
        shadowElevation = 2.dp
    ) {
        Box(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 10.dp, top = 11.dp, end = 10.dp, bottom = 10.dp)
            ) {
                Box {
                    BookCover(
                        book = item.book,
                        modifier = Modifier.width(78.dp).height(107.dp),
                        cornerRadius = 9.dp,
                        titleSize = 10
                    )
                    if (batchMode) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(4.dp)
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(if (checked) palette.accent else Color.White.copy(alpha = 0.92f))
                                .border(
                                    1.dp,
                                    if (checked) palette.accent else Color.Gray.copy(alpha = 0.45f),
                                    CircleShape
                                )
                                .toggleable(
                                    value = checked,
                                    role = Role.Checkbox,
                                    onValueChange = { onToggleCheck() }
                                )
                                .semantics { contentDescription = "选择《${item.book.title}》" },
                            contentAlignment = Alignment.Center
                        ) {
                            if (checked) {
                                Icon(
                                    Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.width(11.dp))

                Column(Modifier.weight(1f).fillMaxHeight()) {
                    Text(
                        text = item.book.title,
                        color = palette.mainText,
                        fontSize = 16.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 6.dp, end = 26.dp)
                    )
                    Spacer(Modifier.height(15.dp))
                    Text(
                        text = if (item.chapterCount == 0) "暂未创建正文"
                        else "${item.wordCount}字·${item.chapterCount}章",
                        color = palette.secondaryText,
                        fontSize = 10.sp,
                        lineHeight = 15.sp,
                        maxLines = 1
                    )
                    Text(
                        text = item.book.lastChapterTitle?.let {
                            "上次编辑：$it\n修改 ${timeFmt.format(Date(item.book.updatedAt))}"
                        } ?: "修改 ${timeFmt.format(Date(item.book.updatedAt))}",
                        color = palette.secondaryText,
                        fontSize = 10.sp,
                        lineHeight = 15.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "创建 ${timeFmt.format(Date(item.book.createdAt))}",
                        color = palette.secondaryText,
                        fontSize = 10.sp,
                        lineHeight = 15.sp,
                        maxLines = 1
                    )
                }
            }

            // 右上角更多
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 9.dp, end = 10.dp)
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onMore),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_shelf_more_h),
                    contentDescription = "更多",
                    colorFilter = ColorFilter.tint(palette.mainText),
                    modifier = Modifier.size(width = 18.dp, height = 4.dp)
                )
            }

            // 右下角置顶
            Text(
                text = "置顶",
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 14.dp, bottom = 10.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onPin)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                color = if (item.book.pinned) palette.pinText else palette.secondaryText,
                fontSize = 10.sp,
                fontWeight = if (item.book.pinned) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookGridItem(
    item: BookSummary,
    batchMode: Boolean,
    checked: Boolean,
    palette: ShelfPalette,
    onToggleCheck: () -> Unit,
    onClick: () -> Unit,
    onMore: () -> Unit,
    onPin: () -> Unit
) {
    Column(
        modifier = Modifier.combinedClickable(
            onClick = { if (batchMode) onToggleCheck() else onClick() },
            onLongClick = onMore
        ),
        horizontalAlignment = Alignment.Start
    ) {
        Box(Modifier.fillMaxWidth()) {
            BookCover(
                book = item.book,
                modifier = Modifier.fillMaxWidth().aspectRatio(110f / 135f),
                cornerRadius = 10.dp,
                titleSize = 10
            )
            if (batchMode) {
                androidx.compose.material3.Checkbox(
                    checked = checked,
                    onCheckedChange = { onToggleCheck() },
                    modifier = Modifier.align(Alignment.TopEnd)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                item.book.title,
                color = palette.mainText,
                fontSize = 10.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                "置顶",
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable(onClick = onPin)
                    .padding(horizontal = 2.dp, vertical = 1.dp),
                color = if (item.book.pinned) palette.pinText else palette.secondaryText,
                fontSize = 7.sp,
                fontWeight = if (item.book.pinned) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1
            )
        }
    }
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
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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
