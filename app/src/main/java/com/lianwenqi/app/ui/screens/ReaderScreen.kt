package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.LocalWindowLayout
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxHeight

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.util.Log
import android.view.View
import android.view.ViewTreeObserver
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.onConsumedWindowInsetsChanged
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.AppContainer
import com.lianwenqi.app.agent.preview.AgentPreviewReaderTarget
import com.lianwenqi.app.data.ReaderBookmarkRepository
import com.lianwenqi.app.data.ReaderNoteRepository
import com.lianwenqi.app.data.ReaderNoteTextCapacity
import com.lianwenqi.app.data.entity.ReaderNote
import com.lianwenqi.app.data.ReaderProgress
import com.lianwenqi.app.data.entity.ReaderBookmark
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.Volume
import com.lianwenqi.app.ui.appViewModel
import com.lianwenqi.app.ui.components.DeleteConfirmDialog
import com.lianwenqi.app.util.FormatSettings
import com.lianwenqi.app.util.IMPORTED_IMAGE_PREFIX
import com.lianwenqi.app.util.ReaderBackgroundType
import com.lianwenqi.app.util.ReaderImport
import com.lianwenqi.app.util.ReaderPageStyle
import com.lianwenqi.app.util.ReaderSettings
import com.lianwenqi.app.util.StyleSettings
import com.lianwenqi.app.util.TextTool
import com.lianwenqi.app.util.importedName
import com.lianwenqi.app.util.importedPath
import com.lianwenqi.app.util.readerFontFamily
import com.lianwenqi.app.util.volumeKeyNavDirection
import io.legado.app.feature.reader.core.transition.ReaderTurnDirection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.pager.PagerDefaults
import com.lianwenqi.app.util.ReaderTapGrid
import com.lianwenqi.app.util.TapAction
import com.lianwenqi.app.util.PageTurnSpeed
import kotlin.math.abs
import kotlin.math.roundToInt

/** 正文底部为常驻页脚预留的额外间距（dp） */
private const val READER_FOOTER_SPACE = 22

/** 分页模式下触发切章所需的横 / 纵向滑动距离（px / dp） */
private const val CHAPTER_SWIPE_PX = 140f
private const val CHAPTER_SWIPE_DP = 56

private const val TURN_FLICK_PX = 70f

/** 一次性章内定位请求；每次创建新实例，以支持重复定位到同一进度。 */
internal class ReaderSeekRequest(
    val chapterId: Long,
    val fraction: Float,
    val characterOffset: Int? = null,
    val excerpt: String? = null,
    // 分页模式恢复同一导航页时使用，包含标题与排版空行的坐标。
    val layoutOffset: Int? = null,
    // 滚动列表已恢复像素位置时，只在原文离开视口后重新定位。
    val keepIfVisible: Boolean = false
)

/** 进度面板 / 目录里的一个分卷分组；[volumeId] 为 null 表示未分卷章节 */
internal data class ReaderVolumeGroup(
    val volumeId: Long?,
    val title: String,
    val chapters: List<Chapter>
)

/** 按分卷把章节分组（未分卷或卷已被删除的章节归入「未分卷」） */
internal fun readerVolumeGroups(chapters: List<Chapter>, volumes: List<Volume>): List<ReaderVolumeGroup> {
    val known = volumes.map { it.id }.toSet()
    val byVolume = chapters.groupBy { it.volumeId }
    val grouped = volumes.mapNotNull { v ->
        byVolume[v.id]?.takeIf { it.isNotEmpty() }?.let { ReaderVolumeGroup(v.id, v.title, it) }
    }
    val orphans = chapters.filter { it.volumeId == null || it.volumeId !in known }
    return if (orphans.isEmpty()) grouped else listOf(ReaderVolumeGroup(null, "未分卷", orphans)) + grouped
}

/**
 * 阅读器内部使用的全书顺序：先未分卷章节，再按分卷顺序、卷内按 sortOrder。
 * 章节在分卷间移动后，数据库的全局 sortOrder 可能与分卷展示顺序不一致，
 * 直接用它翻页会出现「读完本卷第 2 章跳到下一卷」的问题。
 */
internal fun readerOrderedChapters(chapters: List<Chapter>, volumes: List<Volume>): List<Chapter> {
    if (volumes.isEmpty()) return chapters
    val known = volumes.map { it.id }.toSet()
    val byVolume = chapters.groupBy { it.volumeId }
    val result = ArrayList<Chapter>(chapters.size)
    chapters.filter { it.volumeId == null || it.volumeId !in known }.forEach { result.add(it) }
    volumes.sortedBy { it.sortOrder }.forEach { v ->
        byVolume[v.id]?.sortedBy { it.sortOrder }?.let { result.addAll(it) }
    }
    return result
}

/** 页脚章号沿用目录的全书顺序，跨卷时连续编号。 */
internal fun readerFooterText(bookTitle: String, chapterIndex: Int, chapterCount: Int): String {
    if (chapterIndex !in 0 until chapterCount) return bookTitle
    val position = "第${chapterIndex + 1}/${chapterCount}章"
    return if (bookTitle.isBlank()) position else "$position·$bookTitle"
}

/** 页脚、进度面板和跳页都按章内首尾页换算，页码从 1 开始。 */
internal fun readerPageNumber(progress: Float, pageCount: Int): Int =
    (progress.coerceIn(0f, 1f) * (pageCount.coerceAtLeast(1) - 1)).roundToInt() + 1

/**
 * 按「段距」重组正文：正文按自然段切分（丢弃段与段之间已有的空行），
 * 再用「段距」指定的空行数重新拼接，段落之间的距离完全由该设置控制。
 */
private fun applyParagraphSpacing(content: String, blankLines: Int): String {
    val paragraphs = content.replace("\r\n", "\n")
        .split('\n')
        .filter { it.isNotBlank() }
    if (paragraphs.isEmpty()) return content
    val gap = "\n".repeat(blankLines.coerceAtLeast(0) + 1)
    return paragraphs.joinToString(gap)
}

class ReaderViewModel(container: AppContainer, private val bookId: Long) : ViewModel() {
    private val bookRepository = container.bookRepository
    private val bookmarkRepository = ReaderBookmarkRepository(container.database)
    private val noteRepository = ReaderNoteRepository(container.database)
    private val prefs = container.prefs
    private val agentPreviews = container.agentPreviewRepository

    val bookmarks: StateFlow<List<ReaderBookmark>?> = bookmarkRepository.observeBookmarks(bookId)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    suspend fun saveBookmark(bookmark: ReaderBookmark, note: String, content: String) =
        bookmarkRepository.saveBookmark(
            bookId, bookmark.chapterId, bookmark.characterOffset, bookmark.fraction, note, content
        )

    suspend fun deleteBookmark(bookmark: ReaderBookmark) =
        bookmarkRepository.deleteBookmark(bookId, bookmark.id)

    val book: StateFlow<Book?> =
        bookRepository.observeBook(bookId).stateIn(viewModelScope, SharingStarted.Eagerly, null)
    // null 区分尚未加载与书籍确实没有章节，恢复进度前不能使用空列表占位值。
    val chapters: StateFlow<List<Chapter>?> =
        bookRepository.observeChapters(bookId).stateIn(viewModelScope, SharingStarted.Eagerly, null)
    internal val notes = combine(noteRepository.observeNotes(bookId), chapters.filterNotNull(), ::ReaderNotes)
        .flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, null)
    internal val noteStyle = prefs.readerNoteStyle.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    internal var noteEditor by mutableStateOf<ReaderNoteEditor?>(null)
        private set

    internal fun editNote(note: ReaderNote, anchor: Rect? = null) {
        if (note.bookId != bookId || noteEditor != null) return
        noteEditor = ReaderNoteEditor(note, anchor, viewModelScope, save = { draft ->
            val saved = noteRepository.saveNote(draft)
            if (noteStyle.value != (saved.style to saved.color)) {
                try {
                    prefs.setReaderNoteStyle(saved.style, saved.color)
                } catch (_: java.io.IOException) {
                    // 笔记已落库，上次使用的配色未写入不影响笔记本身。
                }
            }
            saved
        }, delete = ::deleteNote, close = { noteEditor = null })
        noteEditor?.start()
    }

    internal suspend fun deleteNote(note: ReaderNote) = noteRepository.deleteNote(bookId, note.id)

    val volumes: StateFlow<List<Volume>> =
        bookRepository.observeVolumes(bookId).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    // 字数在章节快照变化时后台计算，目录折叠、排序和阅读翻页直接复用。
    val chapterWordCounts: StateFlow<Map<Long, Int>> = chapters
        .map { items -> items.orEmpty().associate { it.id to TextTool.countWords(it.content) } }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())
    // 阅读页样式与排版独立于编辑页，互不影响
    val style: StateFlow<StyleSettings?> =
        prefs.readerStyle.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val format: StateFlow<FormatSettings?> =
        prefs.readerFormat.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val settings: StateFlow<ReaderSettings?> =
        prefs.readerSettings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    // null 表示尚未读到持久化设置，避免用默认值决定菜单初始状态。
    val immersive: StateFlow<Boolean?> =
        prefs.readerImmersive.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    // 菜单栏初始状态同样等持久化设置，避免先显示再隐藏。
    val hideMenuBar: StateFlow<Boolean?> =
        prefs.readerHideMenuBar.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    suspend fun agentPreviewTarget(sessionId: Long, messageId: Long): AgentPreviewReaderTarget {
        val target = agentPreviews.readerTarget(sessionId, messageId)
        require(target.bookId == bookId) { "正文草稿不属于当前阅读书籍" }
        return target
    }

    fun updateStyle(block: (StyleSettings) -> StyleSettings) = viewModelScope.launch {
        prefs.updateReaderStyle(block)
    }

    fun updateFormat(block: (FormatSettings) -> FormatSettings) = viewModelScope.launch {
        prefs.updateReaderFormat(block)
    }

    fun updateSettings(block: (ReaderSettings) -> ReaderSettings) = viewModelScope.launch {
        prefs.updateReaderSettings(block)
    }

    fun addImportedFont(spec: String) = viewModelScope.launch { prefs.addImportedFont(spec) }

    fun removeImportedFont(spec: String) = viewModelScope.launch { prefs.removeImportedFont(spec) }

    fun addImportedImage(spec: String) = viewModelScope.launch { prefs.addImportedImage(spec) }

    fun removeImportedImage(spec: String) = viewModelScope.launch { prefs.removeImportedImage(spec) }

    fun setImmersive(on: Boolean) = viewModelScope.launch { prefs.setReaderImmersive(on) }

    fun setHideMenuBar(on: Boolean) = viewModelScope.launch { prefs.setReaderHideMenuBar(on) }

    /** 记住读到哪一章，便于下次继续 */
    fun rememberProgress(chapterId: Long) = viewModelScope.launch {
        prefs.setLastOpened(bookId, chapterId)
    }

    /** 全书预览的阅读位置（章节 + 章内比例） */
    fun readerProgress(): Flow<ReaderProgress?> = prefs.readerProgress(bookId)

    private val progressScope = container.appScope
    private var pendingProgress: ReaderProgress? = null

    internal fun stageProgress(chapterId: Long, fraction: Float) {
        if (chapterId > 0L) pendingProgress = ReaderProgress(chapterId, fraction)
    }

    internal fun flushProgress() {
        val position = pendingProgress ?: return
        pendingProgress = null
        // 导航退出时 ViewModel 可能已清理。按调用顺序提交给 DataStore，磁盘写入由应用作用域完成。
        progressScope.launch(Dispatchers.Main.immediate) {
            try {
                prefs.setReaderProgress(bookId, position.chapterId, position.fraction)
            } catch (failure: java.io.IOException) {
                Log.w("ReaderProgress", "保存阅读进度失败", failure)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    bookId: Long,
    chapterId: Long,
    resume: Boolean = false,
    agentPreviewSessionId: Long? = null,
    agentPreviewMessageId: Long? = null,
    entering: Boolean = false,
    onReady: () -> Unit = {},
    onBack: () -> Unit
) {
    val vm = appViewModel(key = "reader-$bookId") { ReaderViewModel(it, bookId) }
    val book by vm.book.collectAsState()
    val rawChapters by vm.chapters.collectAsState()
    val volumes by vm.volumes.collectAsState()
    val chapterWordCounts by vm.chapterWordCounts.collectAsState()
    val savedBookmarks by vm.bookmarks.collectAsState()
    val savedNotes by vm.notes.collectAsState()
    val noteStyle by vm.noteStyle.collectAsState()
    val bookmarks = savedBookmarks.orEmpty()
    val savedStyle by vm.style.collectAsState()
    val savedFormat by vm.format.collectAsState()
    val savedSettings by vm.settings.collectAsState()
    val savedImmersive by vm.immersive.collectAsState()
    val savedHideMenuBar by vm.hideMenuBar.collectAsState()
    val isAgentDraftPreview = agentPreviewSessionId != null || agentPreviewMessageId != null
    var agentPreviewTarget by remember(agentPreviewSessionId, agentPreviewMessageId) {
        mutableStateOf<AgentPreviewReaderTarget?>(null)
    }
    var agentPreviewLoading by remember(agentPreviewSessionId, agentPreviewMessageId) {
        mutableStateOf(isAgentDraftPreview)
    }
    var agentPreviewError by remember(agentPreviewSessionId, agentPreviewMessageId) {
        mutableStateOf<String?>(null)
    }
    LaunchedEffect(bookId, chapterId, agentPreviewSessionId, agentPreviewMessageId) {
        if (!isAgentDraftPreview) return@LaunchedEffect
        agentPreviewLoading = true
        agentPreviewError = null
        try {
            val sessionId = requireNotNull(agentPreviewSessionId) { "正文预览会话参数缺失" }
            val messageId = requireNotNull(agentPreviewMessageId) { "正文预览消息参数缺失" }
            require(sessionId > 0L && messageId > 0L) { "正文预览路由参数不合法" }
            val target = vm.agentPreviewTarget(sessionId, messageId)
            require(target.chapterId == chapterId) { "正文预览章节与导航目标不一致" }
            agentPreviewTarget = target
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            agentPreviewError = error.message ?: "无法加载正文草稿预览"
        } finally {
            agentPreviewLoading = false
        }
    }
    // 设置加载完成后才创建阅读界面，首次进入也按已保存的全屏选项初始化。
    val immersive = savedImmersive ?: return
    val hideMenuBar = savedHideMenuBar ?: return
    val rawStyle = savedStyle ?: return
    val format = savedFormat ?: return
    val settings = savedSettings ?: return
    if (isAgentDraftPreview && agentPreviewLoading) {
        Column(Modifier.fillMaxSize().background(appColors.surface).padding(24.dp),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("正在校验正文草稿预览…", style = MaterialTheme.typography.bodyLarge)
            TextButton(onClick = onBack) { Text("返回 Agent") }
        }
        return
    }
    if (isAgentDraftPreview && !agentPreviewError.isNullOrBlank()) {
        Column(Modifier.fillMaxSize().background(appColors.surface).padding(24.dp).readerFirstFrame(true, onReady),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(agentPreviewError.orEmpty(), color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onBack) { Text("返回 Agent") }
        }
        return
    }
    // 阅读顺序按「分卷顺序 + 卷内顺序」重排；草稿只替换内存中的目标章节内容。
    val chapters = remember(rawChapters, volumes, agentPreviewTarget) {
        val ordered = readerOrderedChapters(rawChapters.orEmpty(), volumes)
        val target = agentPreviewTarget
        if (target == null) ordered else ordered.map { chapter ->
            if (chapter.id == target.chapterId) chapter.copy(
                title = target.preview.title,
                content = target.preview.text
            ) else chapter
        }
    }

    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val context = LocalContext.current

    // 内置楷体 / 宋体与导入字体在这里统一解析为实际可渲染的 FontFamily
    val fontFamily = remember(rawStyle.fontLabel, settings.importedFonts) {
        readerFontFamily(rawStyle.fontLabel, settings.importedFonts)
    }
    val style = remember(rawStyle, fontFamily) { rawStyle.copy(fontFamily = fontFamily) }

    var currentId by remember { mutableStateOf(chapterId) }
    var chapterPageCount by remember { mutableIntStateOf(0) }
    // 菜单栏初始状态只跟随「隐藏菜单栏」。
    var menuVisible by remember { mutableStateOf(!hideMenuBar) }
    // 进入阅读页之前就按下的点击会在加载卡顿后穿透到正文区域，这里按事件时间识别并忽略。
    val enteredAtUptime = remember { android.os.SystemClock.uptimeMillis() }
    val lastDownUptime = remember { longArrayOf(0L) }
    var panel by remember { mutableStateOf<String?>(null) }
    ReaderSystemBars(menuVisible = menuVisible, readingBackground = Color(style.backgroundColor))
    // 目录：右上角入口，从右侧滑出的抽屉
    var catalogOpen by remember { mutableStateOf(false) }
    var chapterProgress by remember { mutableStateOf(0f) }
    var visiblePage by remember(bookId) { mutableStateOf<ReaderVisiblePage?>(null) }
    var bookmarkEditor by remember(bookId) { mutableStateOf<ReaderBookmark?>(null) }
    val notes = savedNotes.takeUnless { isAgentDraftPreview }
    val noteEditor = vm.noteEditor.takeUnless { isAgentDraftPreview }
    var noteToDelete by remember(bookId) { mutableStateOf<ReaderNote?>(null) }
    var missingNote by remember(bookId) { mutableStateOf<ReaderNote?>(null) }
    val hasDialog = noteEditor != null || noteToDelete != null || missingNote != null
    var bookmarkSaving by remember { mutableStateOf(false) }
    var bookmarkError by remember { mutableStateOf<String?>(null) }
    var bookmarkToDelete by remember { mutableStateOf<ReaderBookmark?>(null) }
    val currentPageBookmark = visiblePage?.takeIf { it.chapterId == currentId }?.let { page ->
        bookmarks.firstOrNull { it.chapterId == page.chapterId && page.contains(it.characterOffset) }
    }
    // 章内定位请求执行后即清空，避免切章或重新分页时重放旧进度。
    var seekRequest by remember { mutableStateOf<ReaderSeekRequest?>(null) }
    // 入口只读取一次保存快照，避免本次阅读的自动保存反过来改写恢复目标。
    var savedProgress by remember(bookId) { mutableStateOf<ReaderProgress?>(null) }
    var savedLoaded by remember(bookId) { mutableStateOf(false) }
    var startChapterId by remember { mutableStateOf(chapterId) }
    var entryResolved by remember { mutableStateOf(false) }
    var initialPositionReady by remember { mutableStateOf(false) }
    // 跨应用时系统可能回收 Activity。只保存当前导航页的章节号和阅读锚点，不把正文放进 Bundle。
    var returnChapter by rememberSaveable(bookId, chapterId, settings.pageStyle) { mutableStateOf<Long?>(null) }
    var returnOffset by rememberSaveable(bookId, chapterId, settings.pageStyle) { mutableIntStateOf(0) }
    LaunchedEffect(bookId, resume, isAgentDraftPreview) {
        savedProgress = if (resume && !isAgentDraftPreview) vm.readerProgress().first() else null
        savedLoaded = true
    }
    // 连续滚动模式下的外部跳转请求（上一章 / 下一章 / 目录）
    var jumpIndex by remember { mutableIntStateOf(0) }
    var jumpTick by remember { mutableIntStateOf(0) }
    // 音量键翻页：只发信号，具体翻页由各阅读布局处理
    var navTick by remember { mutableIntStateOf(0) }
    var navDir by remember { mutableIntStateOf(1) }
    val focusRequester = remember { FocusRequester() }

    val index = chapters.indexOfFirst { it.id == currentId }
    val chapter = chapters.getOrNull(index)
    // 进入阅读器时要定位到的章节（全书预览时优先恢复上次章节）
    val initialIndex = chapters.indexOfFirst { it.id == startChapterId }

    // 页脚百分比和进度面板共用卷内、全书进度。
    val progressGroups = remember(chapters, volumes) { readerVolumeGroups(chapters, volumes) }
    val progressGroup = progressGroups
        .firstOrNull { g -> g.chapters.any { it.id == currentId } }
        ?.takeIf { it.volumeId != null }
    val progressInGroupIndex =
        progressGroup?.chapters?.indexOfFirst { it.id == currentId } ?: -1
    val chapterFraction = chapterProgress.coerceIn(0f, 1f)
    val volumeProgress = progressGroup?.let { (progressInGroupIndex + chapterFraction) / it.chapters.size }
    val bookProgress = if (index < 0) 0f else (index + chapterFraction) / chapters.size

    // 旧版 Android 默认会在显示状态栏时缩小应用窗口。全屏阅读期间让菜单覆盖在书页上。
    DisposableEffect(view, immersive) {
        val window = if (immersive && Build.VERSION.SDK_INT < 35) view.context.findActivity()?.window else null
        window?.let { WindowCompat.setDecorFitsSystemWindows(it, false) }
        onDispose { window?.let { WindowCompat.setDecorFitsSystemWindows(it, true) } }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    val systemBarsSynchronizer = remember(view) {
        ReaderSystemBarsSynchronizer { mode ->
            val controller = view.context.findActivity()?.window
                ?.let { WindowCompat.getInsetsController(it, view) }
                ?: return@ReaderSystemBarsSynchronizer
            controller.systemBarsBehavior = if (mode == ReaderSystemBarsMode.VISIBLE) {
                WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            } else {
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
            when (mode) {
                ReaderSystemBarsMode.VISIBLE -> controller.show(WindowInsetsCompat.Type.systemBars())
                ReaderSystemBarsMode.STATUS_ONLY -> {
                    controller.hide(WindowInsetsCompat.Type.navigationBars())
                    controller.show(WindowInsetsCompat.Type.statusBars())
                }
                ReaderSystemBarsMode.HIDDEN -> controller.hide(WindowInsetsCompat.Type.systemBars())
            }
        }
    }
    SideEffect { systemBarsSynchronizer.setDesired(immersive, menuVisible) }

    DisposableEffect(view, lifecycleOwner, systemBarsSynchronizer) {
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) systemBarsSynchronizer.onResume()
        }
        val windowFocusListener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
            systemBarsSynchronizer.onWindowFocusChanged(hasFocus)
        }
        var observedTree: ViewTreeObserver? = null
        fun observeWindowFocus() {
            val currentTree = view.viewTreeObserver
            if (!currentTree.isAlive || currentTree === observedTree) return
            observedTree?.takeIf { it.isAlive }?.removeOnWindowFocusChangeListener(windowFocusListener)
            currentTree.addOnWindowFocusChangeListener(windowFocusListener)
            observedTree = currentTree
        }
        val attachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(attachedView: View) {
                observeWindowFocus()
                if (attachedView.hasWindowFocus()) systemBarsSynchronizer.onWindowFocusChanged(true)
            }

            override fun onViewDetachedFromWindow(detachedView: View) {
                observedTree?.takeIf { it.isAlive }?.removeOnWindowFocusChangeListener(windowFocusListener)
                observedTree = null
            }
        }
        // 从编辑页进入时同步收起输入法，避免正文出现后再因键盘退出而扩大视口。
        view.context.findActivity()?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).hide(WindowInsetsCompat.Type.ime())
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        view.addOnAttachStateChangeListener(attachListener)
        observeWindowFocus()
        if (view.hasWindowFocus()) systemBarsSynchronizer.onWindowFocusChanged(true)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            view.removeOnAttachStateChangeListener(attachListener)
            observedTree?.takeIf { it.isAlive }?.removeOnWindowFocusChangeListener(windowFocusListener)
            view.context.findActivity()?.window?.let { window ->
                WindowCompat.getInsetsController(window, view).show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    var entryViewportSize by remember { mutableStateOf(IntSize.Zero) }
    val entryReady = rememberReaderEntryReady(immersive, entryViewportSize, menuVisible)
    val selection = remember(bookId, chapters, style, format, settings.pageStyle, entryViewportSize) {
        ReaderSelectionState()
    }
    LaunchedEffect(selection.active) {
        if (selection.active) {
            selection.revealed = null
            panel = null
            menuVisible = false
        }
    }
    LaunchedEffect(selection.revealed, seekRequest) {
        if (selection.revealed != null && seekRequest == null) {
            delay(2200)
            selection.revealed = null
        }
    }
    val canBookmark = !isAgentDraftPreview && savedBookmarks != null
    val bookmarkSelection: ((ReaderExcerpt) -> Unit)? = if (canBookmark) {
        { excerpt ->
            bookmarkError = null
            bookmarkEditor = excerpt.bookmarkDraft(bookId, bookmarks)
        }
    } else null
    val noteSelection: ((ReaderExcerpt, Rect) -> Unit)? = if (notes != null && noteStyle != null) {
        { excerpt, anchor ->
            try {
                val selectedChapter = requireNotNull(chapters.firstOrNull { it.id == excerpt.chapterId }) {
                    "选文所在章节已不存在"
                }
                val (effect, color) = requireNotNull(noteStyle)
                val draft = notes.find(excerpt) ?: excerpt.noteDraft(selectedChapter, effect, color)
                ReaderNoteTextCapacity.requireFits(draft)
                vm.editNote(draft, anchor)
            } catch (error: IllegalArgumentException) {
                Toast.makeText(context, error.message, Toast.LENGTH_SHORT).show()
            }
        }
    } else null

    val canRecord = LocalWindowInfo.current.isWindowFocused && !hasDialog && bookmarkEditor == null &&
        bookmarkToDelete == null && !isAgentDraftPreview
    LaunchedEffect(currentId, entryResolved, canRecord) {
        if (entryResolved && canRecord) vm.rememberProgress(currentId)
    }

    // 章节与保存快照都就绪后一次性确定落点，正文首次布局直接消费定位请求。
    LaunchedEffect(savedLoaded, rawChapters, chapters, resume, isAgentDraftPreview) {
        if (!savedLoaded || rawChapters == null || initialPositionReady) return@LaunchedEffect
        val pendingChapter = seekRequest?.chapterId
        if (entryResolved && (pendingChapter == null || chapters.any { it.id == pendingChapter })) {
            return@LaunchedEffect
        }
        val returning = returnChapter?.takeIf { id -> chapters.any { it.id == id } }
        val target = returning?.let { ReaderProgress(it, 0f) } ?: resolveReaderEntryProgress(
            chapters, chapterId, savedProgress.takeIf { resume && !isAgentDraftPreview }
        )
        if (target != null) {
            currentId = target.chapterId
            startChapterId = target.chapterId
            chapterProgress = target.fraction
            seekRequest = if (returning != null && settings.pageStyle == ReaderPageStyle.SCROLL) {
                ReaderSeekRequest(returning, 0f, characterOffset = returnOffset, keepIfVisible = true)
            } else {
                ReaderSeekRequest(target.chapterId, target.fraction,
                    layoutOffset = returnOffset.takeIf { returning != null })
            }
        } else {
            seekRequest = null
            initialPositionReady = true
        }
        entryResolved = true
    }

    // 菜单 / 面板开合后重新拿回按键焦点，保证音量键翻页一直可用
    LaunchedEffect(entryReady, initialPositionReady, menuVisible, panel, catalogOpen, bookmarkEditor, bookmarkToDelete, hasDialog) {
        if (entryReady && initialPositionReady && bookmarkEditor == null && bookmarkToDelete == null && !hasDialog) {
            focusRequester.requestFocus()
        }
    }

    BackHandler(enabled = !entering && (isAgentDraftPreview || menuVisible || panel != null || catalogOpen)) {
        when {
            catalogOpen -> catalogOpen = false
            panel != null -> panel = null
            isAgentDraftPreview -> onBack()
            else -> menuVisible = false
        }
    }

    /** 跳转到指定章节：更新当前章节并请求滚动列表定位 */
    fun jumpTo(target: Int) {
        if (target in chapters.indices) {
            if (!isAgentDraftPreview && resume) vm.flushProgress()
            seekRequest = null
            chapterProgress = 0f
            chapterPageCount = 0
            visiblePage = null
            jumpIndex = target
            jumpTick++
            currentId = chapters[target].id
        }
    }

    fun goChapter(delta: Int) {
        val from = if (index >= 0) index else initialIndex
        jumpTo(from + delta)
    }

    fun selectChapter(id: Long) {
        // 再次点当前章时也要发出定位请求，否则章节未变，分页器不会重报可见正文。
        if (id == currentId) seekRequest = ReaderSeekRequest(id, 0f)
        else jumpTo(chapters.indexOfFirst { it.id == id })
        panel = null
        menuVisible = false
        catalogOpen = false
    }

    /** 底部进度条拖动：先本地反映，再请求阅读器跳到本章对应位置 */
    fun seekTo(fraction: Float) {
        val f = fraction.coerceIn(0f, 1f)
        chapterProgress = f
        seekRequest = ReaderSeekRequest(currentId, f)
    }

    fun selectExcerpt(request: ReaderSeekRequest) {
        val target = chapters.indexOfFirst { it.id == request.chapterId }
        if (target < 0) {
            Toast.makeText(context, "原文所在章节已不存在", Toast.LENGTH_SHORT).show()
            return
        }
        jumpTo(target)
        selection.revealed = request
        chapterProgress = request.fraction
        seekRequest = request
        panel = null
        menuVisible = false
        catalogOpen = false
    }

    fun selectNote(note: ReaderNote, offset: Int) {
        val length = chapters.firstOrNull { it.id == note.chapterId }?.content?.length ?: 0
        val position = offset.coerceIn(0, length)
        selectExcerpt(ReaderSeekRequest(note.chapterId, position.toFloat() / length.coerceAtLeast(1), position, note.content))
    }

    // 失焦、弹窗或退出前提交最后一个有效页面，不能丢掉尚在防抖等待中的翻页。
    DisposableEffect(vm, resume, canRecord) {
        onDispose { if (resume && canRecord) vm.flushProgress() }
    }
    // 只保存已完成定位的有效页面，加载中的章首页不能覆盖持久化进度。
    LaunchedEffect(entryReady, initialPositionReady, resume, canRecord, currentId, chapterProgress, visiblePage, seekRequest) {
        if (!entryReady || !initialPositionReady || !canRecord || !resume ||
            seekRequest != null || visiblePage?.chapterId != currentId || chapter == null
        ) return@LaunchedEffect
        vm.stageProgress(currentId, chapterProgress)
        delay(700)
        vm.flushProgress()
    }

    fun togglePanel(key: String) {
        panel = if (panel == key) null else key
    }

    // 点击正文空白处：收起菜单（连同已展开的面板）
    fun toggleMenu() {
        val downUptime = lastDownUptime[0]
        if (downUptime in 1 until enteredAtUptime) return
        if (menuVisible) {
            menuVisible = false
            panel = null
        } else {
            menuVisible = true
        }
    }

    // 字体导入 / 背景导入：系统文件选择器 -> 复制到应用私有目录 -> 校验 -> 持久化
    val fontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val result = withContext(Dispatchers.IO) { ReaderImport.importFont(context, uri) }
                Toast.makeText(context, result.message, Toast.LENGTH_SHORT).show()
                if (result.ok) {
                    val spec = result.entry!!
                    vm.addImportedFont(spec)
                    vm.updateStyle {
                        it.copy(fontLabel = com.lianwenqi.app.util.IMPORTED_FONT_PREFIX + importedName(spec))
                    }
                }
            }
        }
    }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val result = withContext(Dispatchers.IO) { ReaderImport.importImage(context, uri) }
                Toast.makeText(context, result.message, Toast.LENGTH_SHORT).show()
                if (result.ok) {
                    val spec = result.entry!!
                    vm.addImportedImage(spec)
                    vm.updateSettings {
                        it.copy(
                            backgroundType = com.lianwenqi.app.util.ReaderBackgroundType.IMAGE,
                            backgroundImage = com.lianwenqi.app.util.IMPORTED_IMAGE_PREFIX +
                                importedName(spec)
                        )
                    }
                }
            }
        }
    }

    var backgroundReady by remember(style.backgroundColor, settings.pageStyle, settings.backgroundType, settings.backgroundImage, settings.importedImages) {
        mutableStateOf(settings.backgroundType != ReaderBackgroundType.IMAGE)
    }
    val ime = WindowInsets.ime
    Box(
        Modifier.fillMaxSize().layout { measurable, constraints ->
            // 字典在独立窗口避让键盘。抵消导航容器给底层书页加的键盘留白，
            // 避免输入或收起键盘时重新分页、丢失选区。旋转和正常调整窗口仍重新测量。
            val previous = entryViewportSize
            val lostHeight = previous.height - constraints.maxHeight
            val keepPage = selection.active && previous.width == constraints.maxWidth &&
                lostHeight > 0 && lostHeight <= ime.getBottom(this)
            val page = measurable.measure(if (keepPage) {
                constraints.copy(minHeight = previous.height, maxHeight = previous.height)
            } else constraints)
            layout(page.width, minOf(page.height, constraints.maxHeight)) { page.place(0, 0) }
        }.background(Color(style.backgroundColor))
            .onSizeChanged { entryViewportSize = it }
            .readerFirstFrame(entryReady && entryResolved && initialPositionReady && backgroundReady, onReady)
    ) {
    if (!entryReady || !entryResolved) return@Box
    // 定位期间保留正文测量与布局，由最上层背景遮住过渡页面。
    Box(
        Modifier
            .fillMaxSize()
            .focusRequester(focusRequester)
            .onPreviewKeyEvent { event ->
                if (!initialPositionReady) return@onPreviewKeyEvent true
                if (!settings.volumeKeys) return@onPreviewKeyEvent false
                val keyCode = event.nativeKeyEvent.keyCode
                // 产品口径：音量加键 = 上一页（-1），音量减键 = 下一页（+1）
                val direction = volumeKeyNavDirection(keyCode) ?: return@onPreviewKeyEvent false
                if (selection.active || catalogOpen || hasDialog || bookmarkEditor != null || bookmarkToDelete != null) {
                    return@onPreviewKeyEvent true
                }
                if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                    navDir = direction
                    navTick++
                    Log.d(
                        "ReaderVolumeKeys",
                        "keyCode=$keyCode -> navDir=$direction (${if (direction > 0) "下一页" else "上一页"})"
                    )
                }
                // 开关键都消费掉，避免系统音量条弹出
                true
            }
            .focusable()
    ) {
        // 仿真和覆盖翻页由每张纸绘制整屏背景，避免在系统栏下方再叠一张图。
        if (settings.pageStyle != ReaderPageStyle.SIMULATION && settings.pageStyle != ReaderPageStyle.COVER) {
            ReaderBackgroundLayer(style, settings, onReady = { backgroundReady = true })
        }

        // 从最近任务返回时，系统可能短暂恢复导航栏。全屏书页和页脚保持原位，
        // 只有菜单随系统栏避让。分屏等多窗口下仍为系统常驻的导航栏留出空间。
        val inMultiWindow = remember(view, LocalConfiguration.current) {
            view.context.findActivity()?.isInMultiWindowMode == true
        }
        val navigationInsets = if (immersive && !inMultiWindow) WindowInsets(0) else WindowInsets.navigationBars
        val pageInsets = if (immersive) navigationInsets else WindowInsets.statusBars.union(navigationInsets)
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            event.changes.firstOrNull { it.changedToDown() }
                                ?.let { lastDownUptime[0] = it.uptimeMillis }
                        }
                    }
                }
        ) {
            when (settings.pageStyle) {
                ReaderPageStyle.SCROLL -> ScrollReader(
                    systemBars = pageInsets,
                    notes = notes, onNoteTap = vm::editNote,
                    selection = selection,
                    onBookmarkSelection = bookmarkSelection,
                    onNoteSelection = noteSelection,
                    tapGrid = settings.tapGrid,
                    turnSpeed = settings.pageTurnSpeed,
                    chapters = chapters,
                    initialIndex = initialIndex,
                    jumpIndex = jumpIndex,
                    jumpTick = jumpTick,
                    navTick = navTick,
                    navDir = navDir,
                    seekRequest = seekRequest,
                    onSeekApplied = { applied ->
                        if (seekRequest === applied) {
                            seekRequest = null
                            initialPositionReady = true
                        }
                    },
                    style = style,
                    format = format,
                    onToggleMenu = { toggleMenu() },
                    onCurrentIndex = { idx ->
                        chapters.getOrNull(idx)?.let {
                            val requestedChapter = seekRequest?.chapterId
                            if (requestedChapter == null || requestedChapter == it.id) currentId = it.id
                        }
                    },
                    onProgress = { fraction, pageCount ->
                        chapterProgress = fraction
                        chapterPageCount = pageCount
                    },
                    onVisiblePage = {
                        visiblePage = it
                        returnChapter = it.chapterId
                        returnOffset = it.startOffset
                    }
                )

                else -> PagedReader(
                    systemBars = pageInsets,
                    onPageAnchor = { id, offset ->
                        returnChapter = id
                        returnOffset = offset
                    },
                    notes = notes, onNoteTap = vm::editNote,
                    selection = selection,
                    onBookmarkSelection = bookmarkSelection,
                    onNoteSelection = noteSelection,
                    chapter = chapter,
                    style = style,
                    format = format,
                    reader = settings,
                    pageStyle = settings.pageStyle,
                    navTick = navTick,
                    navDir = navDir,
                    seekRequest = seekRequest,
                    onSeekApplied = { applied ->
                        if (seekRequest === applied) {
                            seekRequest = null
                            initialPositionReady = true
                        }
                    },
                    previousChapterData = if (index > 0) chapters.getOrNull(index - 1) else null,
                    nextChapterData = if (index >= 0 && index < chapters.lastIndex) chapters.getOrNull(index + 1) else null,
                    onToggleMenu = { toggleMenu() },
                    onPrevChapter = { goChapter(-1) },
                    onNextChapter = { goChapter(1) },
                    onBackgroundReady = { backgroundReady = true },
                    onProgress = { fraction, pageCount ->
                        chapterProgress = fraction
                        chapterPageCount = pageCount
                    },
                    onVisiblePage = { visiblePage = it }
                )
            }

            // 常驻页脚：左侧为目录章号和书名，右侧为章内页码和本卷（未分卷时为全书）进度。
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .windowInsetsPadding(navigationInsets)
                    .padding(
                        start = format.readerPadStart.dp,
                        end = format.readerPadEnd.dp,
                        bottom = 6.dp
                    ),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val progress = volumeProgress ?: bookProgress
                val footerStyle = MaterialTheme.typography.labelSmall
                val footerColor = Color(style.textColor).copy(alpha = 0.6f)
                Text(
                    readerFooterText(book?.title.orEmpty(), index, chapters.size),
                    modifier = Modifier.weight(1f).alignByBaseline(),
                    style = footerStyle,
                    color = footerColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (chapter != null && chapterPageCount > 0) {
                    Text(
                        "${readerPageNumber(chapterFraction, chapterPageCount)}/${chapterPageCount}页",
                        modifier = Modifier.alignByBaseline(),
                        style = footerStyle,
                        color = footerColor,
                        maxLines = 1
                    )
                }
                Text(
                    "${(progress * 100).toInt()}%",
                    modifier = Modifier.alignByBaseline(),
                    style = footerStyle,
                    color = footerColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (menuVisible && (panel == READER_PANEL_SETTINGS || panel == READER_PANEL_STYLE)) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.17f))
                    .clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null
                    ) { panel = null }
            )
        }

        AnimatedVisibility(
            visible = menuVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            ReaderTopBar(
                bookTitle = book?.title.orEmpty(),
                chapterTitle = chapter?.title.orEmpty(),
                onBack = onBack,
                bookmarked = currentPageBookmark != null,
                bookmarkEnabled = canBookmark && visiblePage?.chapterId == currentId,
                onBookmark = {
                    val page = visiblePage?.takeIf { it.chapterId == currentId } ?: return@ReaderTopBar
                    bookmarkError = null
                    bookmarkEditor = currentPageBookmark ?: ReaderBookmark(
                        bookId = bookId, chapterId = page.chapterId,
                        characterOffset = page.startOffset, fraction = chapterProgress,
                        note = "", content = page.content, createdAt = System.currentTimeMillis()
                    )
                },
                onCatalog = {
                    focusRequester.requestFocus()
                    catalogOpen = true
                }
            )
        }

        AnimatedVisibility(
            visible = menuVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(Modifier.fillMaxWidth()) {
                when (panel) {
                    READER_PANEL_SETTINGS -> ReaderSettingsPanel(
                        style = style,
                        format = format,
                        reader = settings,
                        immersive = immersive,
                        hideMenuBar = hideMenuBar,
                        onStyle = { vm.updateStyle(it) },
                        onFormat = { vm.updateFormat(it) },
                        onImmersive = { vm.setImmersive(it) },
                        onHideMenuBar = { vm.setHideMenuBar(it) },
                        onReader = { vm.updateSettings(it) },
                        onDismiss = { panel = null }
                    )

                    READER_PANEL_PROGRESS -> ReaderProgressPanel(
                        volumeTitle = progressGroup?.title ?: "未分卷",
                        chapterTitle = chapter?.title.orEmpty(),
                        chapterPosition = when {
                            progressGroup != null && progressInGroupIndex >= 0 ->
                                "第 ${progressInGroupIndex + 1}/${progressGroup.chapters.size} 章"

                            index >= 0 -> "第 ${index + 1}/${chapters.size} 章"
                            else -> "—"
                        },
                        progress = chapterProgress,
                        totalPages = chapterPageCount,
                        volumeProgress = volumeProgress,
                        bookProgress = bookProgress,
                        onSeek = { seekTo(it) }
                    )

                    READER_PANEL_STYLE -> ReaderStylePanel(
                        style = style,
                        reader = settings,
                        onStyle = { vm.updateStyle(it) },
                        onReader = { vm.updateSettings(it) },
                        onImportFont = {
                            runCatching {
                                fontPicker.launch(arrayOf("font/ttf", "font/otf", "application/octet-stream"))
                            }.onFailure {
                                Toast.makeText(context, "无法打开字体选择器", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onImportImage = {
                            runCatching { imagePicker.launch(arrayOf("image/*")) }.onFailure {
                                Toast.makeText(context, "无法打开图片选择器", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onDeleteImage = { spec ->
                            val name = importedName(spec)
                            val path = importedPath(spec)
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    path.takeIf { it.isNotBlank() }?.let { p ->
                                        runCatching { java.io.File(p).delete() }
                                    }
                                }
                                vm.removeImportedImage(spec)
                                if (settings.backgroundImage == IMPORTED_IMAGE_PREFIX + name) {
                                    vm.updateSettings {
                                        it.copy(
                                            backgroundType = ReaderBackgroundType.COLOR,
                                            backgroundImage = ""
                                        )
                                    }
                                }
                            }
                        },
                        onDismiss = { panel = null }
                    )
                }
                ReaderBottomBar(
                    panel = panel,
                    hasPrev = index > 0,
                    hasNext = index in 0 until chapters.size - 1,
                    onPrevChapter = { goChapter(-1) },
                    onNextChapter = { goChapter(1) },
                    onEntry = { entry -> togglePanel(entry) }
                )
            }
        }
    }
        ReaderCatalogDrawer(
            visible = catalogOpen,
            book = book,
            chapters = chapters,
            volumes = volumes,
            currentId = currentId,
            wordCounts = chapterWordCounts,
            onSelect = { id -> selectChapter(id) },
            onDismiss = { catalogOpen = false },
            bookmarks = bookmarks,
            bookmarksEnabled = !isAgentDraftPreview,
            onSelectBookmark = { selectExcerpt(ReaderSeekRequest(it.chapterId, it.fraction, it.characterOffset, it.content)) },
            onEditBookmark = { bookmarkError = null; bookmarkEditor = it },
            onDeleteBookmark = { bookmarkToDelete = it },
            notes = notes?.all.orEmpty(),
            onSelectNote = { note ->
                val offset = notes?.location(note)
                if (offset == null) missingNote = note else selectNote(note, offset)
            },
            onEditNote = { vm.editNote(it) },
            onDeleteNote = { noteToDelete = it },
            modifier = Modifier.zIndex(2f)
        )
        noteEditor?.let { editor ->
            ReaderNoteEditorDialog(editor, notes?.all.orEmpty())
        }
        noteToDelete?.let { deleting ->
            ReaderNoteDeleteDialog(deleting, onDismiss = { noteToDelete = null }, onDelete = { vm.deleteNote(it) })
        }
        missingNote?.let { note ->
            ReaderNoteLocationDialog(onDismiss = { missingNote = null }, onConfirm = {
                missingNote = null
                selectNote(note, note.characterOffset)
            })
        }
        bookmarkEditor?.let { editing ->
            ReaderBookmarkDialog(
                bookmark = editing.takeIf { it.id > 0 },
                initialContent = editing.content,
                saving = bookmarkSaving,
                error = bookmarkError,
                onSave = { note, content ->
                    if (!bookmarkSaving) scope.launch {
                        bookmarkSaving = true
                        bookmarkError = null
                        try {
                            vm.saveBookmark(editing, note, content)
                            bookmarkEditor = null
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            bookmarkError = error.message ?: "书签保存失败，请重试"
                        } finally {
                            bookmarkSaving = false
                        }
                    }
                },
                onDismiss = { if (!bookmarkSaving) bookmarkEditor = null }
            )
        }
        bookmarkToDelete?.let { deleting ->
            DeleteConfirmDialog(
                type = "书签",
                name = deleting.note.ifBlank { "这条书签" },
                note = "删除后不可恢复，章节正文不受影响。",
                confirmLabel = if (bookmarkSaving) "删除中…" else "删除",
                confirmEnabled = !bookmarkSaving,
                onDismiss = { if (!bookmarkSaving) bookmarkToDelete = null },
                onConfirm = {
                    if (!bookmarkSaving) {
                        bookmarkSaving = true
                        scope.launch {
                            try {
                                vm.deleteBookmark(deleting)
                                bookmarkToDelete = null
                            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                Toast.makeText(context, error.message ?: "书签删除失败，请重试", Toast.LENGTH_SHORT).show()
                            } finally {
                                bookmarkSaving = false
                            }
                        }
                    }
                }
            )
        }
        if (!initialPositionReady) {
            Box(
                Modifier.fillMaxSize().zIndex(3f)
                    .background(Color(style.backgroundColor))
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                            }
                        }
                    }
            )
        }
    }
}

/**
 * 上下滚动模式：把整本书按章节依次渲染成一条连续列表，
 * 读完一章继续滑动，下一章正文自然接在下方；反向滑动即可回到上一章。
 */
@Composable
internal fun ScrollReader(
    tapGrid: ReaderTapGrid = ReaderTapGrid.Default,
    turnSpeed: PageTurnSpeed = PageTurnSpeed.MODERATE,
    chapters: List<Chapter>,
    initialIndex: Int,
    jumpIndex: Int,
    jumpTick: Int,
    navTick: Int,
    navDir: Int,
    seekRequest: ReaderSeekRequest?,
    onSeekApplied: (ReaderSeekRequest) -> Unit,
    style: StyleSettings,
    format: FormatSettings,
    onToggleMenu: () -> Unit,
    onCurrentIndex: (Int) -> Unit,
    onProgress: (Float, Int) -> Unit,
    onVisiblePage: (ReaderVisiblePage) -> Unit = {},
    selection: ReaderSelectionState = remember { ReaderSelectionState() },
    onBookmarkSelection: ((ReaderExcerpt) -> Unit)? = null,
    onNoteSelection: ((ReaderExcerpt, Rect) -> Unit)? = null,
    notes: ReaderNotes? = null,
    onNoteTap: ((ReaderNote, Rect) -> Unit)? = null,
    systemBars: WindowInsets = WindowInsets.statusBars.union(WindowInsets.navigationBars)
) {
    BoxWithConstraints(
        Modifier.fillMaxSize().windowInsetsPadding(systemBars)
            .then(if (LocalWindowLayout.current.twoPanes) Modifier.wrapContentWidth().widthIn(max = 760.dp) else Modifier)
    ) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex.coerceAtLeast(0))
    val textStyle = readerTextStyle(style, format)
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val textWidth = with(density) {
        (constraints.maxWidth - format.readerPadStart.dp.roundToPx() - format.readerPadEnd.dp.roundToPx())
            .coerceAtLeast(0)
    }
    // Text 可在父层宽度状态更新前先完成新测量；按章节保存真实结果，再核对其输入，
    // 避免把新结果放进旧宽度键后丢弃，而相同结果又不触发第二次 onTextLayout。
    val textLayouts = remember { mutableStateMapOf<Long, TextLayoutResult>() }
    val chapterTexts = remember(chapters, style, format) { mutableMapOf<Long, AnnotatedString>() }
    fun chapterText(chapter: Chapter) = chapterTexts.getOrPut(chapter.id) {
        readerChapterText(chapter, style, format)
    }
    fun matchingLayout(chapter: Chapter): TextLayoutResult? = textLayouts[chapter.id]?.takeIf { layout ->
        val input = layout.layoutInput
        val actualStyle = input.style
        // 笔记只追加前景色和背景色，不改变段落排版。
        input.constraints.maxWidth == textWidth && input.text.text == chapterText(chapter).text &&
            input.text.paragraphStyles == chapterText(chapter).paragraphStyles &&
            input.density.density == density.density && input.density.fontScale == density.fontScale &&
            actualStyle.fontSize == textStyle.fontSize && actualStyle.fontFamily == textStyle.fontFamily &&
            actualStyle.fontWeight == textStyle.fontWeight && actualStyle.fontStyle == textStyle.fontStyle &&
            actualStyle.lineHeight == textStyle.lineHeight && actualStyle.textAlign == textStyle.textAlign
    }
    val sourceMaps = remember(chapters, format.blankLines) { mutableMapOf<Long, ReaderBookmarkTextMap>() }
    val precedingSpacePx = with(density) { 28.dp.toPx() }
    var preferredBookmark by remember { mutableStateOf<ReaderSeekRequest?>(null) }

    // 初始章节由 LazyListState 直接初始化；后续章节重排不能重放入口定位。

    // 外部跳转（上一章 / 下一章 / 目录）直接定位，不播放长距离滚动动画
    LaunchedEffect(jumpTick) {
        if (jumpTick > 0 && jumpIndex in chapters.indices) {
            listState.scrollToItem(jumpIndex)
        }
    }

    val tapScope = rememberCoroutineScope()
    fun scrollPage(direction: Int) {
        val viewport = listState.layoutInfo.viewportSize.height
        if (viewport > 0) tapScope.launch {
            listState.animateScrollBy(direction * viewport * 0.9f, tween(turnSpeed.millis))
        }
    }

    // 音量键：滚动模式按一屏滚动
    LaunchedEffect(navTick) {
        if (navTick <= 0) return@LaunchedEffect
        val viewport = listState.layoutInfo.viewportSize.height
        if (viewport > 0) listState.animateScrollBy(navDir * viewport * 0.9f, tween(turnSpeed.millis))
    }

    // 当前章节 = 可视区中线所在的章节项
    val centerIndex by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val items = info.visibleItemsInfo
            if (items.isEmpty()) -1 else {
                val center = (info.viewportStartOffset + info.viewportEndOffset) / 2
                items.firstOrNull { center >= it.offset && center < it.offset + it.size }?.index
                    ?: items.minByOrNull { abs(center - (it.offset + it.size / 2)) }?.index
                    ?: -1
            }
        }
    }

    val visiblePages by remember(chapters, sourceMaps, precedingSpacePx, style, format, textWidth, density) {
        derivedStateOf {
            val info = listState.layoutInfo
            buildMap {
                info.visibleItemsInfo.forEach { item ->
                    val visibleChapter = chapters.getOrNull(item.index) ?: return@forEach
                    val layout = matchingLayout(visibleChapter) ?: return@forEach
                    if (layout.lineCount == 0) return@forEach
                    val textTop = item.offset + if (item.index > 0) precedingSpacePx else 0f
                    val startY = (info.viewportStartOffset - textTop).coerceAtLeast(0f)
                    val endY = (info.viewportEndOffset - textTop).coerceAtMost(layout.size.height.toFloat())
                    if (endY <= startY) return@forEach
                    val firstLine = layout.getLineForVerticalPosition(startY)
                    val lastLine = layout.getLineForVerticalPosition((endY - 1f).coerceAtLeast(startY))
                    put(item.index, sourceMaps.getOrPut(visibleChapter.id) {
                        ReaderBookmarkTextMap(visibleChapter.title, visibleChapter.content, format.blankLines)
                    }.visiblePage(visibleChapter.id, layout.getLineStart(firstLine), layout.getLineEnd(lastLine)))
                }
            }
        }
    }
    // 短章书签可能在视口上方而中线已经进入下一章；目标仍可见时统一上报目标章。
    val preferredIndex = preferredBookmark?.let { request ->
        visiblePages.entries.firstOrNull { (_, page) ->
            page.chapterId == request.chapterId && request.characterOffset?.let { page.contains(it) } == true
        }?.key
    }
    val displayIndex = preferredIndex ?: centerIndex
    val currentVisiblePage = visiblePages[displayIndex]
    LaunchedEffect(jumpTick) { preferredBookmark = null }

    // 滚动模式按当前有效章节的排版高度和一屏可用高度估算页数。
    val readingPosition by remember(displayIndex) {
        derivedStateOf {
            val info = listState.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.index == displayIndex }
            if (item == null) 0f to 1 else {
                val center = (info.viewportStartOffset + info.viewportEndOffset) / 2
                val fraction = ((center - item.offset).toFloat() / item.size.coerceAtLeast(1))
                    .coerceIn(0f, 1f)
                val viewport = (info.viewportEndOffset - info.viewportStartOffset -
                    info.beforeContentPadding - info.afterContentPadding).coerceAtLeast(1)
                val pageCount = ((item.size + viewport - 1) / viewport).coerceAtLeast(1)
                fraction to pageCount
            }
        }
    }

    val currentIndex by rememberUpdatedState(onCurrentIndex)
    val currentProgress by rememberUpdatedState(onProgress)
    val reportVisiblePage by rememberUpdatedState(onVisiblePage)
    // 消费定位请求后重报同一有效章，解除父层对过渡中旧章节回调的过滤。
    LaunchedEffect(displayIndex, seekRequest) {
        if (displayIndex >= 0 && seekRequest == null) currentIndex(displayIndex)
    }
    LaunchedEffect(displayIndex, readingPosition, seekRequest) {
        if (displayIndex >= 0 && seekRequest == null) {
            currentProgress(readingPosition.first, readingPosition.second)
        }
    }
    LaunchedEffect(currentVisiblePage, seekRequest) {
        if (seekRequest == null) currentVisiblePage?.let { reportVisiblePage(it) }
    }

    // 书签可跨章定位；等待目标正文完成布局后再按源字符定位，不复用旧章的屏幕比例。
    LaunchedEffect(seekRequest, chapters, format, style, textWidth, density) {
        val request = seekRequest ?: return@LaunchedEffect
        val targetIndex = chapters.indexOfFirst { it.id == request.chapterId }
        if (targetIndex < 0 || textWidth <= 0) return@LaunchedEffect
        preferredBookmark = null
        val targetChapter = chapters[targetIndex]
        if (listState.layoutInfo.visibleItemsInfo.none { it.index == targetIndex && it.key == request.chapterId }) {
            listState.scrollToItem(targetIndex)
        }
        val layout = snapshotFlow {
            matchingLayout(targetChapter)?.takeIf {
                listState.layoutInfo.visibleItemsInfo.any { item ->
                    item.index == targetIndex && item.key == request.chapterId
                }
            }
        }.first { it != null } ?: return@LaunchedEffect
        val info = listState.layoutInfo
        val item = info.visibleItemsInfo.firstOrNull {
            it.index == targetIndex && it.key == request.chapterId
        } ?: return@LaunchedEffect
        val offset = request.characterOffset
        if (request.keepIfVisible && offset != null && visiblePages[targetIndex]?.contains(offset) == true) {
            // 同尺寸恢复保留 LazyListState 的行内像素偏移，宽度或字号变化时再按源字符找回。
            onSeekApplied(request)
            return@LaunchedEffect
        }
        if (offset != null) {
            val sourceMap = sourceMaps.getOrPut(targetChapter.id) {
                ReaderBookmarkTextMap(targetChapter.title, targetChapter.content, format.blankLines)
            }
            val renderedOffset = sourceMap.renderedOffset(offset, request.excerpt).coerceIn(0, layout.layoutInput.text.length)
            val line = layout.getLineForOffset(renderedOffset)
            val target = item.offset + (if (targetIndex > 0) precedingSpacePx else 0f) + layout.getLineTop(line)
            listState.scrollBy(target - info.viewportStartOffset)
        } else if (request.fraction <= 0f) {
            listState.scrollToItem(targetIndex)
        } else {
            val center = (info.viewportStartOffset + info.viewportEndOffset) / 2f
            val target = item.offset + item.size * request.fraction.coerceIn(0f, 0.98f)
            listState.scrollBy(target - center)
        }
        preferredBookmark = request.takeIf { it.characterOffset != null }
        onSeekApplied(request)
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .readerTapZones(tapGrid, { scrollPage(-1) }, { scrollPage(1) }, onToggleMenu)
            // contentPadding 只在列表末尾留白，常驻页脚需要在滚动视口外预留空间。
            .padding(bottom = READER_FOOTER_SPACE.dp),
        contentPadding = PaddingValues(
            start = format.readerPadStart.dp,
            end = format.readerPadEnd.dp,
            top = format.readerPadTop.dp,
            bottom = format.readerPadBottom.dp
        )
    ) {
        itemsIndexed(chapters, key = { _, ch -> ch.id }) { i, ch ->
            Column(Modifier.fillMaxWidth()) {
                if (i > 0) Spacer(Modifier.height(28.dp))
                val annotated = chapterText(ch)
                DisposableEffect(ch.id) { onDispose { textLayouts.remove(ch.id) } }
                ReaderSelectableText(
                    text = annotated, style = textStyle, chapterId = ch.id, pageStart = 0,
                    selection = selection, notes = notes, onNoteTap = onNoteTap,
                    sourceMap = { sourceMaps.getOrPut(ch.id) {
                        ReaderBookmarkTextMap(ch.title, ch.content, format.blankLines)
                    } },
                    onTextLayout = { textLayouts[ch.id] = it }
                )
                Spacer(Modifier.height(24.dp))
            }
        }
    }
    ReaderSelectionOverlay(selection, onBookmarkSelection, onNoteSelection)
    }
}

/** 一页正文：记录本页在整章文本中的起始偏移，用于排版变化后恢复位置 */
internal data class ReaderPage(val startChar: Int, val text: AnnotatedString, val right: AnnotatedString? = null) {
    val endChar get() = startChar + text.length + (right?.length ?: 0)
}

/** 两页共用一次翻页，选文和笔记仍分别使用各栏在整章中的字符偏移。 */
internal fun List<ReaderPage>.asSpreads(enabled: Boolean): List<ReaderPage> =
    if (!enabled) this else chunked(2) { pair -> pair.first().copy(right = pair.getOrNull(1)?.text) }

/**
 * 分页阅读：同一套页面数据支持四种翻页动画。
 * [ReaderPageStyle.SLIDE] 纵向滑动；[ReaderPageStyle.SIMULATION] 3D 纸张翻动；
 * [ReaderPageStyle.NONE] 直接切换；[ReaderPageStyle.COVER] 新页滑入覆盖旧页。
 */
@Composable
internal fun PagedReader(
    chapter: Chapter?,
    style: StyleSettings,
    format: FormatSettings,
    reader: ReaderSettings,
    pageStyle: String,
    navTick: Int,
    navDir: Int,
    seekRequest: ReaderSeekRequest?,
    onSeekApplied: (ReaderSeekRequest) -> Unit,
    previousChapterData: Chapter?,
    nextChapterData: Chapter?,
    onToggleMenu: () -> Unit,
    onPrevChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onProgress: (Float, Int) -> Unit,
    onVisiblePage: (ReaderVisiblePage) -> Unit = {},
    onBackgroundReady: () -> Unit = {},
    selection: ReaderSelectionState = remember { ReaderSelectionState() },
    onBookmarkSelection: ((ReaderExcerpt) -> Unit)? = null,
    onNoteSelection: ((ReaderExcerpt, Rect) -> Unit)? = null,
    notes: ReaderNotes? = null,
    onNoteTap: ((ReaderNote, Rect) -> Unit)? = null,
    onPageAnchor: (Long, Int) -> Unit = { _, _ -> },
    systemBars: WindowInsets = WindowInsets.statusBars.union(WindowInsets.navigationBars)
) {
    val measurer = rememberTextMeasurer()
    val textStyle = readerTextStyle(style, format)
    val pageScope = rememberCoroutineScope()

    val full = remember(chapter?.id, chapter?.title, chapter?.content, style, format) {
        readerChapterText(chapter, style, format)
    }
    val sourceMap = remember(chapter?.id, chapter?.title, chapter?.content, format.blankLines) {
        ReaderBookmarkTextMap(chapter?.title.orEmpty(), chapter?.content.orEmpty(), format.blankLines)
    }

    var consumedInsets by remember { mutableStateOf(WindowInsets(0)) }
    BoxWithConstraints(Modifier.fillMaxSize().onConsumedWindowInsetsChanged { consumedInsets = it }) {
        val localDensity = LocalDensity.current
        val direction = LocalLayoutDirection.current
        // 纸张和翻页截图始终铺满窗口。分页测量和正文只扣除父布局尚未处理的系统栏。
        val safeViewport = Modifier.fillMaxSize().windowInsetsPadding(systemBars)
        val insets = systemBars.exclude(consumedInsets)
        val safeWidth = with(localDensity) {
            constraints.maxWidth - insets.getLeft(this, direction) - insets.getRight(this, direction)
        }
        val pagePadding = PaddingValues(
            start = format.readerPadStart.dp,
            end = format.readerPadEnd.dp,
            top = format.readerPadTop.dp,
            bottom = (format.readerPadBottom + READER_FOOTER_SPACE).dp
        )
        val twoPages = LocalWindowLayout.current.twoPanes && reader.twoPageSpreads &&
            with(localDensity) { safeWidth.toDp() >= 760.dp }
        val gutter = 32.dp
        val targetWidthPx = with(localDensity) {
            val inner = safeWidth - pagePadding.calculateLeftPadding(direction).roundToPx() -
                pagePadding.calculateRightPadding(direction).roundToPx()
            if (twoPages) (inner - gutter.roundToPx()) / 2 else inner
        }
        val targetHeightPx = with(localDensity) {
            val safeHeight = constraints.maxHeight - insets.getTop(this) - insets.getBottom(this)
            safeHeight - pagePadding.calculateTopPadding().roundToPx() - pagePadding.calculateBottomPadding().roundToPx()
        }
        // 系统栏动画 / 首次布局会让可用宽高在连续几帧内反复变化（实测 2400→2407→2442→2454）。
        // 若每帧都重新分页，一次进入阅读器就要把当前章与前后章各排几遍，
        // 长章节会明显卡顿甚至 ANR。这里等尺寸稳定一小段时间后再排版，只排一次。
        val targetSize = Triple(targetWidthPx, targetHeightPx, twoPages)
        var stableSize by remember { mutableStateOf(targetSize) }
        // 键盘出现时父容器也会消费导航栏高度，选区所在的书页应沿用原来的分页。
        val selectionIme = selection.active && WindowInsets.ime.getBottom(localDensity) > 0
        LaunchedEffect(targetSize, selectionIme) {
            if (selectionIme) return@LaunchedEffect
            delay(120)
            stableSize = targetSize
        }
        val spread = stableSize.third
        val widthPx = stableSize.first
        val heightPx = stableSize.second

        // 已排版过的章节页缓存：跨章翻页动画需要取到上一章末页 / 下一章首页
        val chapterPageCache = remember(stableSize, textStyle) {
            mutableMapOf<Long, List<ReaderPage>>()
        }
        val chapterHeadCache = remember(stableSize, textStyle) {
            mutableMapOf<Long, ReaderPage>()
        }
        val lineHeightPx = with(localDensity) {
            if (textStyle.lineHeight.value.isNaN()) {
                // lineHeight 未指定时按字号估算，仅用于跨章首页的排版行数上限
                (textStyle.fontSize * 1.6f).toPx()
            } else {
                textStyle.lineHeight.toPx()
            }
        }

        val pages = remember(chapter?.id, full, stableSize, textStyle) {
            paginate(measurer, full, textStyle, widthPx, heightPx).asSpreads(spread).also { computed ->
                chapter?.id?.let { id ->
                    chapterPageCache[id] = computed
                    if (chapterPageCache.size > 5) {
                        chapterPageCache.keys.firstOrNull { key ->
                            key != id && key != previousChapterData?.id && key != nextChapterData?.id
                        }?.let(chapterPageCache::remove)
                    }
                }
            }
        }
        // 上一章末页：作为左侧跨章页。上一章本次没读过时在这里补排版一次（并写入缓存），
        // 保证「往回翻进上一章」同样有翻页动画，而不是直接跳章
        val previousTail = remember(pages, previousChapterData?.id, stableSize, textStyle) {
            previousChapterData?.let { prev ->
                val computed = chapterPageCache[prev.id] ?: paginate(
                    measurer,
                    readerChapterText(prev, style, format),
                    textStyle,
                    widthPx,
                    heightPx
                ).asSpreads(spread).also { chapterPageCache[prev.id] = it }
                computed.lastOrNull()
            }
        }
        // 下一章首页（排版量很小）：作为右侧跨章页，翻到它之后真正切章
        val nextHead = remember(nextChapterData?.id, stableSize, textStyle) {
            nextChapterData?.let { next ->
                chapterHeadCache.getOrPut(next.id) {
                    val nextText = readerChapterText(next, style, format)
                    val first = paginateHead(measurer, nextText, textStyle, widthPx, heightPx, lineHeightPx)
                    if (!spread || first.endChar >= nextText.length) first else first.copy(
                        right = paginateHead(measurer, nextText.subSequence(first.endChar, nextText.length),
                            textStyle, widthPx, heightPx, lineHeightPx).text
                    )
                }
            }
        }
        // 仿真 / 覆盖模式用于翻页的页序列（可能包含前后章的跨章页）
        val flipPages = remember(pages, previousTail, nextHead) {
            buildList {
                previousTail?.let { add(it) }
                addAll(pages)
                nextHead?.let { add(it) }
            }
        }
        val pageBase = if (previousTail != null) 1 else 0

        // 切章落点由所有翻页入口共用：上一章末页，下一章首页。
        var enterAtEnd by remember { mutableStateOf(false) }
        val prevChapter by rememberUpdatedState<() -> Unit> {
            if (previousChapterData != null) {
                enterAtEnd = true
                onPrevChapter()
            }
        }
        val nextChapter by rememberUpdatedState<() -> Unit> {
            if (nextChapterData != null) {
                enterAtEnd = false
                onNextChapter()
            }
        }

        fun pageContaining(offset: Int) = pages.indexOfLast { it.startChar <= offset }.coerceAtLeast(0)

        fun seekAnchor(request: ReaderSeekRequest): Int {
            request.layoutOffset?.let { return it.coerceIn(0, full.length) }
            request.characterOffset?.let { return sourceMap.renderedOffset(it, request.excerpt) }
            return pages[readerPageNumber(request.fraction, pages.size) - 1].startChar
        }

        // 初始请求在首次 composition 就决定页码，不等 effect 从首页跳转。
        val initialPage = remember(chapter?.id) {
            seekRequest?.takeIf { it.chapterId == chapter?.id }?.let { pageContaining(seekAnchor(it)) }
                ?: if (enterAtEnd) pages.lastIndex.coerceAtLeast(0) else 0
        }
        // 只在换章、明确定位或实际翻页时改变。临时视口的页首不能覆盖原阅读位置。
        var anchorChar by remember(chapter?.id) {
            mutableIntStateOf(pages.getOrNull(initialPage)?.startChar ?: 0)
        }
        var simplePage by remember(chapter?.id) { mutableIntStateOf(initialPage) }
        val pagerState = rememberPagerState(initialPage = initialPage, pageCount = { pages.size })

        // 仿真 / 覆盖翻页：手势直接驱动翻页进度，targetPage 为 -1 表示当前没有进行中的翻页
        var turnIndex by remember(chapter?.id) { mutableIntStateOf(initialPage) }
        var targetPage by remember { mutableIntStateOf(-1) }
        var coverTurn by remember { mutableStateOf(ReaderTurnDirection.NEXT) }
        var turnProgress by remember { mutableFloatStateOf(0f) }
        var turnJob by remember { mutableStateOf<Job?>(null) }

        /** 当前章页在 flipPages 中的下标 */
        fun flipIndex(): Int = (pageBase + turnIndex).coerceIn(0, flipPages.lastIndex)

        /** 翻页落点：跨章页触发切章，普通页直接更新页码 */
        fun commitFlip(destination: Int) {
            when {
                destination < pageBase -> prevChapter()
                destination >= pageBase + pages.size -> nextChapter()
                else -> turnIndex = (destination - pageBase).coerceIn(0, pages.lastIndex)
            }
        }

        val toggleMenu by rememberUpdatedState(onToggleMenu)
        val reportPage by rememberUpdatedState<(Int) -> Unit> { pageIndex ->
            val currentPage = pageIndex.coerceIn(0, pages.lastIndex.coerceAtLeast(0))
            onProgress(if (pages.size <= 1) 1f else currentPage.toFloat() / pages.lastIndex, pages.size)
            if (chapter != null) pages.getOrNull(currentPage)?.let { page ->
                onPageAnchor(chapter.id, anchorChar)
                onVisiblePage(sourceMap.visiblePage(chapter.id, page.startChar, page.endChar))
            }
        }

        /** 松手后把翻页进度补到 1（完成翻页）或退回 0（放弃翻页） */
        fun settleTurn(commit: Boolean) {
            val destination = targetPage
            if (destination < 0) return
            turnJob = pageScope.launch {
                try {
                    animate(
                        initialValue = turnProgress,
                        targetValue = if (commit) 1f else 0f,
                        animationSpec = tween((reader.pageTurnSpeed.millis * abs((if (commit) 1f else 0f) - turnProgress)).toInt())
                    ) { value, _ -> turnProgress = value }
                    if (commit) {
                        commitFlip(destination)
                    }
                } finally {
                    targetPage = -1
                    turnProgress = 0f
                }
            }
        }

        /** 点击或音量键触发完整的覆盖翻页。跨章落点只看页序。 */
        fun turnPage(turn: ReaderTurnDirection) {
            if (targetPage >= 0) return
            val destination = flipIndex() + turn.step
            if (destination !in flipPages.indices) {
                if (turn.step > 0) nextChapter() else prevChapter()
                return
            }
            coverTurn = turn
            targetPage = destination
            turnProgress = 0f
            settleTurn(commit = true)
        }

        // 旧动画的目标下标仅适用于原先的分页结果，重排后不能回写旧页码。
        LaunchedEffect(chapter?.id, flipPages, pageStyle) {
            turnJob?.cancel()
            targetPage = -1
            turnProgress = 0f
            enterAtEnd = false
        }

        // 系统栏或软键盘可能使视口先缩小再恢复。先用同一个锚点完成重排，再观察用户翻页。
        // 纵向 Pager 的 scrollToPage 也必须完成后才开始观察，避免把调整中的旧页码当成翻页。
        LaunchedEffect(chapter?.id, pages, pageStyle, seekRequest) {
            if (chapter == null || seekRequest?.chapterId == chapter.id) return@LaunchedEffect
            val target = pageContaining(anchorChar)
            when (pageStyle) {
                ReaderPageStyle.NONE -> simplePage = target
                ReaderPageStyle.SLIDE -> if (pagerState.currentPage != target) {
                    // 用户正在拖动时 Pager 可能取消程序定位，不能连带取消之后的翻页监听。
                    launch { pagerState.scrollToPage(target) }.join()
                }
                else -> turnIndex = target
            }
            var previous = target
            snapshotFlow {
                when (pageStyle) {
                    ReaderPageStyle.NONE -> simplePage
                    ReaderPageStyle.SLIDE -> pagerState.currentPage
                    else -> turnIndex
                }
            }.collect { current ->
                if (current != previous) {
                    pages.getOrNull(current)?.let { anchorChar = it.startChar }
                    previous = current
                }
                reportPage(current)
            }
        }

        // 底部进度条定位是一次性请求，切章或重新分页不能再次套用旧比例。
        LaunchedEffect(seekRequest, chapter?.id, pages, widthPx, heightPx) {
            val request = seekRequest ?: return@LaunchedEffect
            if (chapter?.id != request.chapterId || pages.isEmpty() || widthPx <= 0 || heightPx <= 0) {
                return@LaunchedEffect
            }
            val requestedAnchor = seekAnchor(request)
            val target = pageContaining(requestedAnchor)
            turnJob?.cancel()
            targetPage = -1
            turnProgress = 0f
            when (pageStyle) {
                ReaderPageStyle.NONE -> simplePage = target
                ReaderPageStyle.SLIDE -> {
                    // 正在进行的拖动比程序滚动优先，等它结束再消费显式定位请求。
                    snapshotFlow { pagerState.isScrollInProgress }.first { !it }
                    pagerState.scrollToPage(target)
                }
                else -> turnIndex = target
            }
            anchorChar = requestedAnchor
            reportPage(target)
            onSeekApplied(request)
        }

        fun nextPage() {
            when (pageStyle) {
                ReaderPageStyle.NONE ->
                    if (simplePage < pages.lastIndex) simplePage++ else nextChapter()
                ReaderPageStyle.SLIDE ->
                    if (pagerState.currentPage < pages.lastIndex) {
                        pageScope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1, animationSpec = tween(reader.pageTurnSpeed.millis)) }
                    } else {
                        nextChapter()
                    }
                else -> turnPage(ReaderTurnDirection.NEXT)
            }
        }

        fun prevPage() {
            when (pageStyle) {
                ReaderPageStyle.NONE ->
                    if (simplePage > 0) simplePage-- else prevChapter()
                ReaderPageStyle.SLIDE ->
                    if (pagerState.currentPage > 0) {
                        pageScope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1, animationSpec = tween(reader.pageTurnSpeed.millis)) }
                    } else {
                        prevChapter()
                    }
                else -> turnPage(ReaderTurnDirection.PREVIOUS)
            }
        }

        // 音量键翻页：加键上一页、减键下一页。
        LaunchedEffect(navTick) {
            if (navTick <= 0) return@LaunchedEffect
            // 仿真翻页的动画由翻页组件内部驱动（CurlFlipReader 会处理音量键）
            if (pageStyle == ReaderPageStyle.SIMULATION) return@LaunchedEffect
            if (navDir > 0) nextPage() else prevPage()
        }

        @Composable
        fun columnText(page: ReaderPage, current: Boolean, owner: Chapter?) {
            if (owner == null || (!current && notes?.byChapter?.containsKey(owner.id) != true)) {
                Text(text = page.text, style = textStyle)
                return
            }
            val ownerMap = if (owner === chapter) sourceMap else remember(owner, format.blankLines) {
                ReaderBookmarkTextMap(owner.title, owner.content, format.blankLines)
            }
            ReaderSelectableText(
                text = page.text, style = textStyle, chapterId = owner.id, selectable = current,
                pageStart = page.startChar, selection = selection, sourceMap = { ownerMap },
                notes = notes, onNoteTap = onNoteTap
            )
        }

        @Composable
        fun pageText(page: ReaderPage?, current: Boolean, owner: Chapter? = chapter) {
            if (page == null) return
            if (!spread) {
                columnText(page, current, owner)
                return
            }
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f)) { columnText(page, current, owner) }
                Box(Modifier.width(gutter).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    Box(Modifier.width(1.dp).fillMaxHeight().background(Color(style.textColor).copy(alpha = .14f)))
                }
                Box(Modifier.weight(1f)) {
                    page.right?.let { columnText(ReaderPage(page.startChar + page.text.length, it), current, owner) }
                }
            }
        }

        /** 单页内容：纸张背景 + 正文；仿真与覆盖翻页共用同一份页面 */
        @Composable
        fun pageSurface(index: Int) {
            Box(Modifier.fillMaxSize()) {
                // 纸张背景随页面一起翻动，否则只有文字在动
                ReaderBackgroundLayer(style, reader, onReady = {
                    if (index == flipIndex()) onBackgroundReady()
                })
                Box(safeViewport.padding(pagePadding)) {
                    val owner = when {
                        index < pageBase -> previousChapterData
                        index >= pageBase + pages.size -> nextChapterData
                        else -> chapter
                    }
                    pageText(flipPages.getOrNull(index), index == flipIndex() && targetPage < 0, owner)
                }
            }
        }

        if (pageStyle == ReaderPageStyle.NONE) {
            Box(
                safeViewport
                    .pointerInput(chapter?.id, pages.size) {
                        var acc = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { acc = 0f },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                acc += dragAmount
                            },
                            onDragEnd = {
                                val threshold = CHAPTER_SWIPE_DP.dp.toPx()
                                if (abs(acc) > threshold) {
                                    if (acc < 0f) nextPage() else prevPage()
                                }
                            }
                        )
                    }
                    .readerTapZones(
                        grid = reader.tapGrid,
                        onPrev = { prevPage() },
                        onNext = { nextPage() },
                        onToggleMenu = { toggleMenu() }
                    )
            ) {
                Box(Modifier.fillMaxSize().padding(pagePadding)) {
                    pageText(pages.getOrNull(simplePage), true)
                }
            }
        } else if (pageStyle == ReaderPageStyle.SLIDE) {
            VerticalPager(
                state = pagerState,
                userScrollEnabled = seekRequest == null,
                flingBehavior = PagerDefaults.flingBehavior(
                    state = pagerState,
                    snapAnimationSpec = tween(reader.pageTurnSpeed.millis)
                ),
                modifier = safeViewport
                    // 纵向越界切章：末页继续上滑进下一章、首页继续下滑回上一章
                    .pointerInput(selection) {
                        val threshold = CHAPTER_SWIPE_PX
                        awaitPointerEventScope {
                            while (true) {
                                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                val startPage = pagerState.currentPage
                                val lastPage = pagerState.pageCount - 1
                                var dx = 0f
                                var dy = 0f
                                var pressed = true
                                while (pressed) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    dx += change.positionChange().x
                                    dy += change.positionChange().y
                                    pressed = change.pressed
                                }
                                if (!selection.active && abs(dy) > threshold && abs(dy) > abs(dx) * 1.5f) {
                                    if (dy < 0f && startPage >= lastPage) nextChapter()
                                    else if (dy > 0f && startPage <= 0) prevChapter()
                                }
                            }
                        }
                    }
            ) { page ->
                Box(
                    Modifier
                        .fillMaxSize()
                        .readerTapZones(
                            grid = reader.tapGrid,
                            onPrev = { prevPage() },
                            onNext = { nextPage() },
                            onToggleMenu = { toggleMenu() }
                        )
                ) {
                    Box(Modifier.fillMaxSize().padding(pagePadding)) {
                        pageText(pages.getOrNull(page), page == pagerState.currentPage)
                    }
                }
            }
        } else if (pageStyle == ReaderPageStyle.SIMULATION) {
            CurlFlipReader(
                reader = reader,
                pageColor = Color(style.backgroundColor),
                pageCount = flipPages.size,
                contentKey = flipPages,
                currentPage = flipIndex(),
                navTick = navTick,
                navDir = navDir,
                onPageChange = { display -> commitFlip(display) },
                onPrevChapter = { prevChapter() },
                onNextChapter = { nextChapter() },
                onToggleMenu = { toggleMenu() },
                pageContent = { index -> pageSurface(index) }
            )
        } else {
            // 覆盖：旧页不动，新页连同背景一起滑入。
            val pageWidthPx = with(localDensity) { maxWidth.toPx() }
            val animating = targetPage >= 0

            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(chapter?.id, flipPages.size, reader.pageTurnSpeed) {
                        var acc = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { acc = 0f },
                            onHorizontalDrag = { change, delta ->
                                change.consume()
                                acc += delta
                                if (targetPage < 0) {
                                    // 拖动一小段后锁定方向与目标页，随后进度直接跟手
                                    if (abs(acc) > 3f) {
                                        val turn = if (acc < 0f) ReaderTurnDirection.NEXT else ReaderTurnDirection.PREVIOUS
                                        val destination = flipIndex() + turn.step
                                        if (destination in flipPages.indices) {
                                            coverTurn = turn
                                            targetPage = destination
                                        }
                                    }
                                } else {
                                    // 朝翻页方向的位移映射成进度；拖回起点则退回到 0
                                    val signed = -acc * coverTurn.step
                                    turnProgress =
                                        (signed / size.width.toFloat().coerceAtLeast(1f))
                                            .coerceIn(0f, 1f)
                                }
                            },
                            onDragEnd = {
                                when {
                                    targetPage >= 0 -> settleTurn(commit = turnProgress > 0.25f)
                                    // 本章首 / 末页：拖动距离够就直接切章
                                    abs(acc) > TURN_FLICK_PX ->
                                        if (acc < 0f) nextChapter() else prevChapter()
                                }
                                acc = 0f
                            },
                            onDragCancel = {
                                if (targetPage >= 0) settleTurn(commit = false)
                                acc = 0f
                            }
                        )
                    }
                    .readerTapZones(
                        grid = reader.tapGrid,
                        onPrev = { prevPage() },
                        onNext = { nextPage() },
                        onToggleMenu = { toggleMenu() }
                    )
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .zIndex(0f)
                ) {
                    pageSurface(flipIndex())
                }
                if (animating) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .zIndex(1f)
                            .graphicsLayer {
                                // 位移在图层里算，拖动时不触发重组。
                                translationX = coverTurn.step * pageWidthPx * (1f - turnProgress)
                                shadowElevation = 10.dp.toPx()
                                shape = RectangleShape
                            }
                    ) {
                        pageSurface(targetPage)
                    }
                }
            }
        }
        if (selection.active) {
            Box(safeViewport) { ReaderSelectionOverlay(selection, onBookmarkSelection, onNoteSelection) }
        }
    }
}

@Composable
private fun Modifier.readerTapZones(
    grid: ReaderTapGrid,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onToggleMenu: () -> Unit
): Modifier {
    val latestPrev by rememberUpdatedState(onPrev)
    val latestNext by rememberUpdatedState(onNext)
    val latestMenu by rememberUpdatedState(onToggleMenu)
    return pointerInput(grid) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.singleOrNull() ?: return@awaitEachGesture
                if (change.id != down.id || change.isConsumed ||
                    (change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                    return@awaitEachGesture
                }
                if (!change.pressed) {
                    // 长按中途重新排版会取消子层选文手势，父层仍不能把抬手解释成翻页。
                    if (change.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis) {
                        return@awaitEachGesture
                    }
                    break
                }
            }
            when (grid.actionAt(down.position.x, down.position.y, size.width, size.height)) {
                TapAction.PREVIOUS -> latestPrev()
                TapAction.NEXT -> latestNext()
                TapAction.MENU -> latestMenu()
                TapAction.NONE -> Unit
            }
        }
    }
}

/** 超长章节每次追加测量的字符数，另保留上一块尚未排完的一页。 */
private const val PAGINATE_CHUNK_CHARS = 8000

/**
 * 把整章文本按可视高度切成若干页，切分点落在行边界上，并记录每页起始偏移。
 * 章节过长时分段排版：一次性排版几十万字既会长时间占用主线程，也容易 OOM 崩溃。
 */
private fun paginate(
    measurer: TextMeasurer,
    text: AnnotatedString,
    style: TextStyle,
    widthPx: Int,
    heightPx: Int
): List<ReaderPage> {
    if (text.isEmpty() || widthPx <= 0 || heightPx <= 0) return listOf(ReaderPage(0, text))
    val pages = mutableListOf<ReaderPage>()
    val constraints = Constraints(maxWidth = widthPx)
    var pageStart = 0
    var chunkEnd = if (text.length <= PAGINATE_CHUNK_CHARS * 3) text.length else PAGINATE_CHUNK_CHARS
    while (true) {
        if (chunkEnd < text.length && text[chunkEnd - 1].isHighSurrogate()) chunkEnd--
        val chunkStart = pageStart
        val layout = measurer.measure(
            text = text.subSequence(chunkStart, chunkEnd),
            style = style,
            constraints = constraints
        )
        var line = 0
        while (line < layout.lineCount) {
            val top = layout.getLineTop(line)
            line++ // 即使视口不足一行，也至少显示一行。
            while (line < layout.lineCount && layout.getLineBottom(line) - top <= heightPx) line++
            // 只有看到下一行放不下，才确定当前页的结束位置。
            if (line == layout.lineCount) break
            val nextStart = chunkStart + layout.getLineStart(line)
            pages.add(ReaderPage(pageStart, text.subSequence(pageStart, nextStart)))
            pageStart = nextStart
        }
        if (chunkEnd == text.length) break
        // 从未完成的页首重排，测量终点始终前进，即使整块都能放进一页。
        chunkEnd = (chunkEnd + PAGINATE_CHUNK_CHARS).coerceAtMost(text.length)
    }
    if (pageStart < text.length) pages.add(ReaderPage(pageStart, text.subSequence(pageStart, text.length)))
    return pages
}

/**
 * 只排版下一页的首页：跨章翻页动画需要把它作为右侧跨章页，
 * 通过限制 maxLines 把排版量压在一两页内，避免为动画排版整章。
 */
private fun paginateHead(
    measurer: TextMeasurer,
    text: AnnotatedString,
    style: TextStyle,
    widthPx: Int,
    heightPx: Int,
    lineHeightPx: Float
): ReaderPage {
    if (text.isEmpty() || widthPx <= 0 || heightPx <= 0) return ReaderPage(0, text)
    val maxLines = if (lineHeightPx > 0f) {
        ((heightPx / lineHeightPx).toInt() * 2 + 4).coerceAtLeast(8)
    } else {
        40
    }
    val layout = measurer.measure(
        text = text,
        style = style,
        maxLines = maxLines,
        constraints = Constraints(maxWidth = widthPx)
    )
    if (layout.lineCount == 0) return ReaderPage(0, text)
    val limit = heightPx.toFloat()
    val top = layout.getLineTop(0)
    var end = 0
    while (end < layout.lineCount && layout.getLineBottom(end) - top <= limit) end++
    if (end == 0) end = 1
    val endChar = if (end >= layout.lineCount) text.length else layout.getLineStart(end)
    return ReaderPage(0, text.subSequence(0, endChar))
}

/**
 * 组装一章的正文：标题不缩进，正文每个自然段通过 ParagraphStyle 的首行缩进真正生效，
 * 而不是在整篇开头塞空格。
 */
private fun readerChapterText(
    chapter: Chapter?,
    style: StyleSettings,
    format: FormatSettings
): AnnotatedString = buildAnnotatedString {
    val title = chapter?.title.orEmpty()
    if (title.isNotBlank()) {
        pushStyle(
            SpanStyle(
                fontSize = (style.fontSizeSp + 4).sp,
                fontWeight = FontWeight.Bold
            )
        )
        append(title)
        pop()
        append("\n\n")
    }
    val body = applyParagraphSpacing(
        chapter?.content.orEmpty().ifBlank { "（本章暂无正文）" },
        format.blankLines
    )
    val bodyStart = length
    append(body)
    val indent = format.indent.coerceAtLeast(0)
    if (indent > 0 && bodyStart < length) {
        addStyle(
            ParagraphStyle(
                textIndent = TextIndent(firstLine = (style.fontSizeSp * indent).sp)
            ),
            bodyStart,
            length
        )
    }
}

private fun readerTextStyle(style: StyleSettings, format: FormatSettings): TextStyle = TextStyle(
    fontSize = style.fontSizeSp.sp,
    fontFamily = style.fontFamily,
    fontWeight = TextTool.weightOf(style.bold, style.thin),
    fontStyle = if (style.italic) FontStyle.Italic else FontStyle.Normal,
    textAlign = if (style.center) TextAlign.Center else TextAlign.Start,
    color = Color(style.textColor),
    lineHeight = (style.fontSizeSp * format.lineSpacing).sp
)

private fun Context.findActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}
