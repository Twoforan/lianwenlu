package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.LocalWindowLayout
import com.lianwenqi.app.data.entity.OutlineItem
import androidx.compose.ui.input.key.*
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Handyman
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.ui.appViewModel
import com.lianwenqi.app.util.ExportUtil
import com.lianwenqi.app.util.IMPORTED_FONT_PREFIX
import com.lianwenqi.app.util.NameGenerator
import com.lianwenqi.app.util.ReaderImport
import com.lianwenqi.app.util.TextTool
import com.lianwenqi.app.util.importedName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChapterEditorScreen(
    bookId: Long,
    chapterId: Long,
    onBack: () -> Unit,
    onPreview: (Long, Long) -> Unit,
    onOpenBookSearch: (Long) -> Unit
) {
    val vm = appViewModel(key = "editor-$bookId-$chapterId") {
        ChapterEditorViewModel(it, bookId, chapterId)
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val bodyFocusRequester = remember { FocusRequester() }
    val view = LocalView.current

    val book by vm.book.collectAsState()
    val chapters by vm.chapters.collectAsState()
    val volumes by vm.volumes.collectAsState()
    val filterMarkdown by vm.filterAiMarkdown.collectAsState(initial = true)
    val format by vm.format.collectAsState()
    val style by vm.style.collectAsState()
    val background by vm.background.collectAsState()
    val importImage = rememberBackgroundImagePicker { vm.addImportedImage(it) }
    val importedFonts by vm.importedFonts.collectAsState()
    val fontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val result = withContext(Dispatchers.IO) { ReaderImport.importFont(context, uri) }
                Toast.makeText(context, result.message, Toast.LENGTH_SHORT).show()
                val spec = result.entry ?: return@launch
                vm.addImportedFont(spec)
                vm.updateStyle {
                    it.copy(fontLabel = IMPORTED_FONT_PREFIX + importedName(spec))
                }
            }
        }
    }
    val keepScreenOn by vm.keepScreenOn.collectAsState()
    val outline by vm.outline.collectAsState()
    val oversizedChapter by vm.oversizedChapter.collectAsState()

    var currentId by rememberSaveable { mutableStateOf(chapterId) }
    var loaded by remember(currentId) { mutableStateOf(false) }
    val summaryTagFlow = remember(currentId) { vm.observeSummaryTags(currentId) }
    val summaryTags by summaryTagFlow.collectAsState(initial = emptyList())
    val profileTags by vm.summaryTagProfileTags.collectAsState()
    val userTags by vm.summaryTagUserTags.collectAsState()
    val summaryTagsExpanded by vm.summaryTagsExpanded.collectAsState()
    var title by remember(currentId) { mutableStateOf("") }
    var summary by remember(currentId) { mutableStateOf(TextFieldValue("")) }
    var content by remember(currentId) { mutableStateOf(TextFieldValue("")) }
    val undoStack = remember(currentId) { mutableStateListOf<TextFieldValue>() }
    val redoStack = remember(currentId) { mutableStateListOf<TextFieldValue>() }

    var panel by remember { mutableStateOf<String?>(null) }
    var findVisible by remember { mutableStateOf(false) }
    var findQuery by remember(currentId) { mutableStateOf("") }
    var replacement by remember(currentId) { mutableStateOf("") }
    var findJumpRequest by remember(currentId) { mutableIntStateOf(0) }
    var summaryExpanded by remember(currentId) { mutableStateOf(false) }
    var editingTitle by remember { mutableStateOf(false) }
    // 记住侧边 AI 的展开状态：进入预览/阅读页再返回时，原来展开的仍展开、原来关闭的仍关闭
    val layout = LocalWindowLayout.current
    var catalogOpen by rememberSaveable { mutableStateOf(true) }
    var aiPreference by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val aiOpen = aiPreference ?: layout.threePanes
    var focusMode by rememberSaveable { mutableStateOf(false) }
    var leftWidth by rememberSaveable { mutableStateOf(250f) }
    var rightWidth by rememberSaveable { mutableStateOf(410f) }
    var editingOutline by remember { mutableStateOf<OutlineItem?>(null) }
    val widths = layout.editorWidths(catalogOpen && !focusMode, aiOpen && !focusMode,
        leftWidth.toInt(), rightWidth.toInt())
    val showCatalog = widths.catalog > 0
    val docked = widths.assistant > 0
    fun toggleCatalog() {
        catalogOpen = !showCatalog
        if (catalogOpen && !layout.threePanes) aiPreference = false
    }
    fun toggleFocus() {
        panel = null
        findVisible = false
        focusMode = !focusMode
    }
    // 正文是否拿到了焦点：梗概输入框聚焦时不能按正文光标去「顶起」，否则会把视野拽到正文
    var bodyFocused by remember { mutableStateOf(false) }
    // 梗概输入框的焦点与布局：聚焦时按梗概光标顶起，与正文共用同一套「只顶起、不居中」策略
    var summaryFocused by remember { mutableStateOf(false) }
    var summaryLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    // 滚动 Column 与梗概输入框的布局坐标：在 effect 里用 localPositionOf 排除 Scroll 的
    // motion-frame 偏移，实时算出与 editorScroll.value 同系的 content 坐标。对象身份稳定，
    // 不依赖两个 positionInWindow 快照同帧，避免正反馈。
    var summaryColumnCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var summaryFieldCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    // 输入法高度（动画中每帧变化），用于输入法弹出时收起功能区
    val imeBottomPx = WindowInsets.ime.getBottom(LocalDensity.current)

    // 正文滚动状态：输入法弹出压缩可视区时，把光标行「顶」到键盘上方
    val editorScroll = rememberScrollState()
    // 快速滑动时右侧浮现的滚动条：平时隐藏，拖动可定位正文
    var fastScrollVisible by remember { mutableStateOf(false) }
    var fastScrollDragging by remember { mutableStateOf(false) }
    var fastScrollHideJob by remember { mutableStateOf<Job?>(null) }
    // 只在用户真实按住拖动后的短时间内允许浮现，避免进入页面时的程序化滚动触发
    var fastScrollReadyAt by remember { mutableLongStateOf(0L) }
    var editorLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var editorFieldTop by remember { mutableStateOf(0f) }
    val density = LocalDensity.current

    // 进入新章节 / 打开侧边栏或功能面板时，立即隐藏滚动条
    LaunchedEffect(currentId, aiOpen, panel) {
        if (aiOpen || panel != null) {
            fastScrollHideJob?.cancel()
            fastScrollVisible = false
            fastScrollDragging = false
        }
    }
    LaunchedEffect(currentId) {
        fastScrollHideJob?.cancel()
        fastScrollVisible = false
        fastScrollDragging = false
        fastScrollReadyAt = 0L
        // 忽略进入页面时的定位滚动，稍后才允许滚动条出现
        delay(700)
        fastScrollReadyAt = SystemClock.uptimeMillis()
    }

    // 滚动进行中显示滚动条，停止后延时隐藏；进入页面后的定位滚动由 fastScrollReadyAt 过滤
    LaunchedEffect(editorScroll) {
        snapshotFlow { editorScroll.isScrollInProgress }.collect { scrolling ->
            val now = SystemClock.uptimeMillis()
            if (scrolling && now >= fastScrollReadyAt && editorScroll.maxValue > 0) {
                fastScrollVisible = true
                fastScrollHideJob?.cancel()
            } else if (!scrolling && !fastScrollDragging) {
                fastScrollHideJob?.cancel()
                fastScrollHideJob = scope.launch {
                    delay(900)
                    fastScrollVisible = false
                }
            }
        }
    }

    // 输入法弹出会把下方工具栏顶起、同时压缩正文可视区，此时光标若落在可视区下方就会被键盘遮住。
    // 这里只做「顶起」：向上滚动到光标行正好贴在键盘上方（留一点余量），而不是把光标居中——
    // 居中方式在「进入章节后第一次点正文」时会因补首行缩进而改变正文，导致校正失效。
    // 以 imeBottomPx / viewportSize / maxValue 为 key，可在输入法动画的每一帧持续校正直至稳定。
    LaunchedEffect(bodyFocused, content.selection, imeBottomPx, editorLayout, editorScroll.viewportSize, editorScroll.maxValue) {
        if (imeBottomPx <= 0) return@LaunchedEffect // 键盘收起时不动，避免干扰「恢复上次光标」
        if (!bodyFocused || summaryFocused) return@LaunchedEffect // 与梗概顶起互斥：编辑梗概时不要按正文光标滚动
        val layout = editorLayout ?: return@LaunchedEffect
        val viewport = editorScroll.viewportSize
        if (viewport <= 0) return@LaunchedEffect
        val rect = layout.getCursorRect(content.selection.start.coerceIn(0, content.text.length))
        val cursorTop = editorFieldTop + rect.top
        val cursorBottom = editorFieldTop + rect.bottom
        val margin = with(density) { 12.dp.toPx() }
        val visibleTop = editorScroll.value.toFloat()
        val visibleBottom = visibleTop + viewport
        when {
            // 光标被键盘挡住：向上滚动，让光标行落在键盘上方
            cursorBottom > visibleBottom - margin -> editorScroll.scrollTo(
                (cursorBottom + margin - viewport).toInt().coerceIn(0, editorScroll.maxValue)
            )
            // 光标被顶到可视区上方之外：带回可视区
            cursorTop < visibleTop + margin -> editorScroll.scrollTo(
                (cursorTop - margin).toInt().coerceIn(0, editorScroll.maxValue)
            )
        }
    }

    // 待恢复的光标位置：进入章节时把上次退出的光标滚到可视区（快速定位），-1 表示无需处理。
    // 声明放在两个顶起 effect 之前：点梗概时要能清掉它，避免 IME 弹出改变 viewportSize 时
    // restore effect 重跑、按正文光标把视野拽到正文（表现为「点梗概却跳到正文」）。
    var restoreCursor by remember { mutableStateOf(-1) }

    // 梗概聚焦且键盘弹出时，复用正文的「只顶起、不居中」策略：把梗概光标行滚到键盘上方。
    // 梗概与正文共用 editorScroll 视口，用 localPositionOf 取输入框相对滚动内容的固定坐标
    // （排除 Scroll 的 motion-frame 偏移），与正文 editorFieldTop 同一坐标系。
    LaunchedEffect(
        summaryFocused, summary.selection, imeBottomPx, summaryLayout,
        editorScroll.viewportSize, editorScroll.maxValue
    ) {
        if (imeBottomPx <= 0) return@LaunchedEffect
        if (!summaryFocused || bodyFocused) return@LaunchedEffect
        val layout = summaryLayout ?: return@LaunchedEffect
        // 切章后 layout 可能还是上一章的，文本不一致时不要用陈旧布局算位置
        if (layout.layoutInput.text.text != summary.text) return@LaunchedEffect
        val column = summaryColumnCoords ?: return@LaunchedEffect
        val field = summaryFieldCoords ?: return@LaunchedEffect
        val viewport = editorScroll.viewportSize
        if (viewport <= 0) return@LaunchedEffect
        val rect = layout.getCursorRect(summary.selection.start.coerceIn(0, summary.text.length))
        // content 坐标：排除 Scroll 偏移，得到与 editorScroll.value 同系的固定顶部 Y
        val fieldTopInContent = column.localPositionOf(field, Offset.Zero, includeMotionFrameOfReference = false).y
        val cursorTop = fieldTopInContent + rect.top
        val cursorBottom = fieldTopInContent + rect.bottom
        val margin = with(density) { 12.dp.toPx() }
        val visibleTop = editorScroll.value.toFloat()
        val visibleBottom = visibleTop + viewport
        when {
            cursorBottom > visibleBottom - margin -> editorScroll.scrollTo(
                (cursorBottom + margin - viewport).toInt().coerceIn(0, editorScroll.maxValue)
            )
            cursorTop < visibleTop + margin -> editorScroll.scrollTo(
                (cursorTop - margin).toInt().coerceIn(0, editorScroll.maxValue)
            )
        }
    }

    LaunchedEffect(restoreCursor, editorLayout, editorScroll.viewportSize, editorScroll.maxValue) {
        val target = restoreCursor
        if (target < 0) return@LaunchedEffect
        // 焦点在梗概/正文输入框时不要按正文光标抢滚，避免点梗概被拽到正文
        if (summaryFocused || bodyFocused) return@LaunchedEffect
        val layout = editorLayout ?: return@LaunchedEffect
        // 布局结果必须已经是当前章节的正文，否则是上一章残留的布局
        if (layout.layoutInput.text.text != content.text) return@LaunchedEffect
        val viewport = editorScroll.viewportSize
        if (viewport <= 0) return@LaunchedEffect
        restoreCursor = -1
        val rect = layout.getCursorRect(target.coerceIn(0, content.text.length))
        val cursorTop = editorFieldTop + rect.top
        // 落在可视区上部 1/3 处，便于接着往下写
        editorScroll.scrollTo((cursorTop - viewport / 3f).toInt().coerceIn(0, editorScroll.maxValue))
    }

    // 返回键优先收起面板，而不是直接退出编辑页
    BackHandler(enabled = focusMode || aiOpen || findVisible || panel != null) {
        when {
            focusMode -> focusMode = false
            panel != null -> panel = null
            findVisible -> findVisible = false
            else -> aiPreference = false
        }
    }

    // 输入法弹出时收起功能区，两者不共存；工具栏上方的查找条与 AI 输入面板不受影响
    val imeVisible = imeBottomPx > 0
    LaunchedEffect(imeVisible) {
        if (imeVisible && (panel == "style" || panel == "format" ||
                panel == "view" || panel == "toolbox")
        ) {
            panel = null
        }
    }

    LaunchedEffect(currentId) {
        vm.switchChapter(currentId)
        // 书籍详情页据此默认展开上次在编辑页打开的章节
        vm.markOpened(currentId)
        val c = vm.loadChapter(currentId)
        if (c != null) {
            title = c.title
            summary = TextFieldValue(c.summary)
            val cursor = if (format.quickLocate) c.lastCursor.coerceIn(0, c.content.length) else 0
            content = TextFieldValue(c.content, TextRange(cursor))
            // 记住上次退出的光标：进入章节后滚到该处
            restoreCursor = if (cursor > 0) cursor else -1
            undoStack.clear(); redoStack.clear()
            loaded = true
        }
    }

    DisposableEffect(keepScreenOn) {
        view.keepScreenOn = keepScreenOn
        onDispose { view.keepScreenOn = false }
    }

    // 切换 / 新建章节时，把这一刻仍属于「当前章节」的缓冲区写回它自己的 id
    DisposableEffect(currentId) {
        val editingId = currentId
        onDispose {
            if (loaded) vm.saveChapter(editingId, title, summary.text, content.text, content.selection.start)
        }
    }

    fun pushChange(nv: TextFieldValue) {
        if (nv.text != content.text) {
            undoStack.add(content)
            if (undoStack.size > 200) undoStack.removeAt(0)
            redoStack.clear()
        }
        content = nv
        vm.onChange(title, summary.text, nv.text, nv.selection.start)
    }

    // 「写入当前章节」待确认的 AI 正文：本章已有正文时先弹窗询问，确认后再覆盖写入
    var pendingAiWrite by remember(currentId) { mutableStateOf<String?>(null) }
    var pendingAiSummary by remember(currentId) { mutableStateOf<String?>(null) }

    // 把「生成梗概」产出的梗概写回本章：更新本地缓冲后立即落库。
    // 必须改本地缓冲，否则切章 / 退出编辑页时的整章保存会用旧缓冲把新梗概覆盖回去。
    fun applyGeneratedSummary(text: String) {
        val next = text.trim()
        summary = TextFieldValue(next)
        summaryExpanded = true
        vm.saveNow(title, next, content.text, content.selection.start)
    }

    // 手动和自动写入都走编辑器的撤销栈，并立即保存，避免旧缓冲覆盖新正文。
    fun replaceChapterBody(formatted: String) {
        keyboard?.hide()
        pushChange(TextFieldValue(formatted, TextRange(formatted.length)))
        vm.saveNow(title, summary.text, formatted, formatted.length)
    }

    fun writeAiToChapter(text: String) {
        val body = com.lianwenqi.app.ai.aiChapterBody(text, filterMarkdown)
        replaceChapterBody(TextTool.oneKeyFormat(body, format))
    }

    DisposableEffect(vm, currentId, loaded) {
        val editor = if (loaded) com.lianwenqi.app.data.OpenChapterEditor(
            bookId, currentId, { title }, { content.text }, ::replaceChapterBody
        ) else null
        if (editor != null) vm.contentWrites.editor = editor
        onDispose {
            if (vm.contentWrites.editor === editor) vm.contentWrites.editor = null
        }
    }

    val chrome = bookDetailColors()
    BookDetailSystemBars(chrome)
    val wordCount = remember(content.text) { vm.wordCount(content.text) }
    val indentUnit = "　".repeat(format.indent.coerceAtLeast(0))

    /**
     * 智能标点：打完冒号立即跟随成对双引号「“”」，光标落在两个引号之间。
     * 仅处理全角冒号「：」，以及中文（CJK）之后的半角冒号，避免误伤时间、英文等场景。
     * 只在「刚插入一个字符」时触发，删除引号（长度 -1）时不再补回，保证可正常删除。
     */
    fun withColonQuote(tv: TextFieldValue): TextFieldValue {
        if (!format.colonFollowQuote || tv.composition != null) return tv
        if (tv.text.length - content.text.length != 1) return tv
        if (!tv.selection.collapsed) return tv
        val pos = tv.selection.start
        if (pos <= 0 || pos > tv.text.length) return tv
        val text = tv.text
        val prev = text[pos - 1]
        val isFullColon = prev == '：'
        val isCjkColon = prev == ':' && pos >= 2 && run {
            val c = text[pos - 2].code
            c in 0x4E00..0x9FFF || c in 0x3400..0x4DBF || c in 0x3040..0x30FF || c in 0xAC00..0xD7AF
        }
        if (!isFullColon && !isCjkColon) return tv
        // 冒号后面已经是引号时不重复插入
        if (pos < text.length && text[pos] in COLON_FOLLOW_SKIP) return tv
        return if (isCjkColon) {
            // 中文后的半角冒号：替换为全角冒号并补成对引号，光标落在两引号之间
            val cut = pos - 1
            val newText = text.substring(0, cut) + "：“”" + text.substring(pos)
            tv.copy(text = newText, selection = TextRange(cut + 2))
        } else {
            val newText = text.substring(0, pos) + "“”" + text.substring(pos)
            tv.copy(text = newText, selection = TextRange(pos + 1))
        }
    }

    fun paragraphStartOf(text: String, pos: Int): Int {
        if (pos <= 0) return 0
        val i = text.lastIndexOf('\n', pos - 1)
        return if (i < 0) 0 else i + 1
    }

    fun hasIndentAt(text: String, lineStart: Int): Boolean =
        indentUnit.isNotEmpty() && text.startsWith(indentUnit, lineStart)

    /** 光标在段首且该段尚未缩进时，立即补两格缩进（IME 组合中不打断） */
    fun ensureIndent(tv: TextFieldValue): TextFieldValue {
        if (indentUnit.isEmpty() || tv.composition != null) return tv
        val pos = tv.selection.start
        val lineStart = paragraphStartOf(tv.text, pos)
        if (pos != lineStart || hasIndentAt(tv.text, lineStart)) return tv
        return tv.copy(
            text = tv.text.substring(0, lineStart) + indentUnit + tv.text.substring(lineStart),
            selection = TextRange(pos + indentUnit.length)
        )
    }

    /** 输入处理：回车后新行立即带缩进；段首直接输入字符时兜底补缩进 */
    fun withAutoIndent(nv: TextFieldValue): TextFieldValue {
        if (indentUnit.isEmpty() || nv.composition != null) return nv
        val added = nv.text.length - content.text.length
        if (added <= 0) return nv
        val start = nv.selection.start - added
        if (start < 0 || start >= nv.text.length) return nv
        val inserted = nv.text.substring(start, nv.selection.start)
        if (!inserted.contains('\n')) return ensureIndent(nv)
        var text = nv.text
        var cursor = nv.selection.start
        var idx = inserted.lastIndexOf('\n')
        while (idx >= 0) {
            val abs = start + idx + 1
            if (!hasIndentAt(text, abs)) {
                text = text.substring(0, abs) + indentUnit + text.substring(abs)
                if (abs <= cursor) cursor += indentUnit.length
            }
            idx = inserted.lastIndexOf('\n', idx - 1)
        }
        return ensureIndent(TextFieldValue(text, TextRange(cursor)))
    }

    val findMatches = remember(content.text, findQuery) { findChapterMatches(content.text, findQuery) }
    val currentFindMatch = findMatches.indexOfFirst { it == content.selection }
    val activeFindRange = findMatches.getOrNull(currentFindMatch)

    fun selectFindMatch(range: TextRange?) {
        if (range == null) return
        restoreCursor = -1
        content = content.copy(selection = range, composition = null)
        // 单一匹配反复点击也应重新居中，不能仅依赖 selection 是否发生变化。
        findJumpRequest++
    }

    fun jumpToMatch(forward: Boolean) {
        selectFindMatch(nextChapterMatch(findMatches, content.selection, forward))
    }

    fun replaceMatch() {
        val range = activeFindRange ?: nextChapterMatch(findMatches, content.selection, true) ?: return
        val text = content.text.replaceRange(range.start, range.end, replacement)
        val cursor = range.start + replacement.length
        val remaining = findChapterMatches(text, findQuery)
        val next = remaining.firstOrNull { it.start >= cursor } ?: remaining.firstOrNull()
        pushChange(TextFieldValue(text, next ?: TextRange(cursor)))
        findJumpRequest++
    }

    fun replaceAllMatches() {
        if (findMatches.isEmpty()) return
        val text = content.text.replace(findQuery, replacement)
        pushChange(TextFieldValue(text, TextRange(content.selection.min.coerceAtMost(text.length))))
    }

    // 查找输入框保留焦点时，正文不会自动 bringIntoView；按实际可视高度主动居中。
    // 键盘、上拉面板和正文重排都会改变视口，因此布局稳定后继续校正同一匹配。
    LaunchedEffect(
        findVisible, activeFindRange, findJumpRequest, editorLayout, editorFieldTop,
        editorScroll.viewportSize, editorScroll.maxValue
    ) {
        if (!findVisible) return@LaunchedEffect
        val range = activeFindRange ?: return@LaunchedEffect
        val layout = editorLayout ?: return@LaunchedEffect
        if (layout.layoutInput.text.text != content.text) return@LaunchedEffect
        val viewport = editorScroll.viewportSize
        if (viewport <= 0) return@LaunchedEffect
        val first = layout.getCursorRect(range.start)
        val last = layout.getCursorRect((range.end - 1).coerceAtLeast(range.start))
        val matchCenter = editorFieldTop + (first.top + last.bottom) / 2f
        editorScroll.scrollTo((matchCenter - viewport / 2f).roundToInt().coerceIn(0, editorScroll.maxValue))
    }

    val highlightColor = appColors.accent
    val findHighlight = remember(highlightColor, findVisible, findMatches, currentFindMatch) {
        VisualTransformation { source ->
            val highlighted = buildAnnotatedString {
                append(source)
                if (findVisible) findMatches.forEachIndexed { index, range ->
                    addStyle(
                        SpanStyle(background = highlightColor.copy(alpha = if (index == currentFindMatch) 0.45f else 0.18f)),
                        range.start, range.end
                    )
                }
            }
            TransformedText(highlighted, OffsetMapping.Identity)
        }
    }

    val panelScrim = if (panel != null) Modifier.background(Color.Black.copy(alpha = 0.14f)) else Modifier
    val assistantChapterId = currentId
    val left = widths.catalog.dp
    val right = widths.assistant.dp
    Box(Modifier.fillMaxSize().onPreviewKeyEvent { event ->
        when {
            event.type != KeyEventType.KeyDown -> false
            focusMode && event.key == Key.Escape -> { toggleFocus(); true }
            layout.twoPanes && event.key == Key.F11 -> { toggleFocus(); true }
            layout.twoPanes && !focusMode && event.isCtrlPressed && event.key == Key.B -> { toggleCatalog(); true }
            else -> false
        }
    }) {
    if (showCatalog) {
        EditorCatalog(volumes, chapters, outline, currentId,
            onChapter = { target ->
                if (loaded) {
                    focusManager.clearFocus()
                    panel = null
                    findVisible = false
                    currentId = target
                }
            }, onEdit = { editingOutline = it }, modifier = Modifier.width(left - PaneGripWidth))
        PaneGrip("调整目录宽度", Modifier.padding(start = left - PaneGripWidth)) { delta ->
            leftWidth = (widths.catalog + delta).coerceIn(200f, 360f)
        }
    }
    Scaffold(
        modifier = Modifier.padding(start = left, end = right),
        containerColor = chrome.page,
        topBar = {
            if (!focusMode) ChapterEditorHeader(
                onToggleCatalog = if (layout.twoPanes) ::toggleCatalog else null,
                onFocusMode = if (layout.twoPanes) ::toggleFocus else null,
                title = title,
                bookTitle = book?.title.orEmpty(),
                wordCount = wordCount,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                compact = imeVisible || findVisible,
                onBack = {
                    focusManager.clearFocus()
                    keyboard?.hide()
                    findVisible = false
                    panel = null
                    aiPreference = false
                    onBack()
                },
                onEditTitle = { editingTitle = true },
                onNewChapter = {
                    vm.createChapter(null) { newId ->
                        currentId = newId
                        aiPreference = true
                    }
                },
                onUndo = {
                    val prev = undoStack.removeAt(undoStack.lastIndex)
                    redoStack.add(content)
                    content = prev
                    vm.onChange(title, summary.text, prev.text, prev.selection.start)
                },
                onRedo = {
                    val next = redoStack.removeAt(redoStack.lastIndex)
                    undoStack.add(content)
                    content = next
                    vm.onChange(title, summary.text, next.text, next.selection.start)
                },
                onPreview = { onPreview(bookId, currentId) },
                onScrollToTop = { scope.launch { editorScroll.animateScrollTo(0) } },
                onOpenAi = {
                    focusManager.clearFocus()
                    keyboard?.hide()
                    findVisible = false
                    panel = null
                    aiPreference = !aiOpen
                }
            )
        },
        bottomBar = {
            if (!focusMode) Column(Modifier.windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))) {
                if (findVisible) {
                    HorizontalDivider()
                    FindReplaceBar(
                        find = findQuery,
                        replace = replacement,
                        matchCount = findMatches.size,
                        currentMatch = currentFindMatch,
                        onFindChange = { findQuery = it },
                        onReplaceChange = { replacement = it },
                        onJump = { forward -> jumpToMatch(forward) },
                        onReplaceCurrent = { replaceMatch() },
                        onReplaceAll = { replaceAllMatches() },
                        onDismiss = {
                            findVisible = false
                            focusManager.clearFocus()
                            keyboard?.hide()
                        }
                    )
                }
                AnimatedContent(
                    targetState = if (findVisible) null else panel,
                    modifier = panelScrim,
                    transitionSpec = {
                        fadeIn() togetherWith fadeOut()
                    },
                    label = "chapter-editor-panel"
                ) { targetPanel ->
                    when (targetPanel) {
                    "style" -> EditorPanelSheet(
                        title = "样式",
                        icon = Icons.Filled.Brush,
                        onDismiss = { panel = null }
                    ) {
                        StylePanel(
                            style = style,
                            importedFonts = importedFonts,
                            background = background,
                            onBackground = { vm.setBackground(it) },
                            onImportImage = importImage,
                            onDeleteImage = { vm.removeImportedImage(it) },
                            onStyle = { vm.updateStyle(it) },
                            onDeleteFont = { vm.removeImportedFont(it) },
                            onImportFont = {
                                runCatching {
                                    fontPicker.launch(arrayOf("font/ttf", "font/otf", "application/octet-stream"))
                                }.onFailure {
                                    Toast.makeText(context, "无法打开字体选择器", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                    }
                    "format" -> EditorPanelSheet(
                        title = "排版",
                        icon = Icons.Filled.Settings,
                        onDismiss = { panel = null }
                    ) {
                        FormatPanel(
                            format = format,
                            onFormat = { vm.updateFormat(it) }
                        )
                    }
                    "view" -> EditorPanelSheet(
                        title = "查看",
                        icon = Icons.Filled.Search,
                        onDismiss = { panel = null }
                    ) {
                        ViewGridPanel(
                            wordCount = vm.wordCount(content.text),
                            onFindReplace = {
                                focusManager.clearFocus()
                                keyboard?.hide()
                                panel = null
                                findVisible = true
                            },
                            onBookSearch = {
                                keyboard?.hide()
                                panel = null
                                onOpenBookSearch(bookId)
                            },
                            onPaste = {
                                clipboard.getText()?.text?.takeIf { it.isNotEmpty() }?.let { pasted ->
                                    val selection = content.selection
                                    val start = selection.min.coerceIn(0, content.text.length)
                                    val end = selection.max.coerceIn(start, content.text.length)
                                    val nextText = content.text.replaceRange(start, end, pasted)
                                    pushChange(TextFieldValue(nextText, TextRange(start + pasted.length)))
                                }
                            },
                            onSelectAll = {
                                content = content.copy(selection = TextRange(0, content.text.length))
                                panel = null
                                scope.launch {
                                    bodyFocusRequester.requestFocus()
                                    keyboard?.show()
                                }
                            },
                            onClear = { pushChange(TextFieldValue("", TextRange(0))) }
                        )
                    }
                    "toolbox" -> EditorPanelSheet(
                        title = "工具箱",
                        icon = Icons.Filled.Handyman,
                        onDismiss = { panel = null }
                    ) {
                        ToolboxPanel(
                            keepScreenOn = keepScreenOn,
                            onKeepScreenOn = { vm.setKeepScreenOn(it) },
                            onShareImage = {
                                val b = book; if (b != null) scope.launch {
                                    val ch = vm.loadChapter(currentId) ?: return@launch
                                    val f = ExportUtil.chapterToImage(context, b, ch.copy(title = title, content = content.text))
                                    ExportUtil.shareFile(context, f, "image/png", "分享章节图片")
                                }
                            },
                            onShareTxt = {
                                val b = book; if (b != null) scope.launch {
                                    val ch = vm.loadChapter(currentId) ?: return@launch
                                    val f = ExportUtil.chapterToTxt(context, b, ch.copy(title = title, summary = summary.text, content = content.text))
                                    ExportUtil.shareFile(context, f, "text/plain", "分享章节")
                                }
                            },
                            onShareWord = {
                                val b = book; if (b != null) scope.launch {
                                    val ch = vm.loadChapter(currentId) ?: return@launch
                                    val f = ExportUtil.chapterToWord(context, b, ch.copy(title = title, summary = summary.text, content = content.text))
                                    ExportUtil.shareFile(context, f, "application/msword", "分享章节")
                                }
                            },
                            onSharePdf = {
                                val b = book; if (b != null) scope.launch {
                                    try {
                                        val ch = vm.loadChapter(currentId) ?: return@launch
                                        val snapshot = ch.copy(title = title, summary = summary.text, content = content.text)
                                        val file = withContext(Dispatchers.IO) { ExportUtil.chapterToPdf(context, b, snapshot) }
                                        ExportUtil.shareFile(context, file, "application/pdf", "分享章节 PDF")
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (_: Exception) {
                                        Toast.makeText(context, "PDF 导出失败，请稍后重试", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            onLocalPerson = { count, gender, length -> NameGenerator.personNames(count, gender, length) },
                            onLocalPlace = { count, length -> NameGenerator.placeNames(count, length) },
                            onAiGenerate = { prompt, cb -> vm.aiGenerate(prompt, cb) },
                            onInsert = { text -> pushChange(TextFieldValue(content.text + text, TextRange(content.text.length + text.length))) }
                        )
                    }
                    }
                }
                EditorBottomBar(
                    activePanel = panel,
                    compact = imeVisible || findVisible,
                    onOneKeyFormat = {
                        keyboard?.hide()
                        val formatted = TextTool.oneKeyFormat(content.text, format)
                        pushChange(TextFieldValue(formatted, TextRange(formatted.length)))
                        vm.saveNow(title, summary.text, formatted, formatted.length)
                    },
                    onOpen = { key ->
                        focusManager.clearFocus()
                        keyboard?.hide()
                        findVisible = false
                        panel = nextEditorPanel(panel, key)
                    }
                )
            }
        }
    ) { padding ->
        // 纸面固定在中央栏，延伸到面板圆角下方。滚动、打开样式面板时不重新裁切图片。
        Box(
            Modifier.fillMaxSize()
                .padding(top = padding.calculateTopPadding())
                .windowInsetsPadding(WindowInsets.navigationBars)
        ) {
            ReaderBackgroundLayer(style, background)
        }
        // 与正文共用 Scaffold 的可用区域；顶栏、底栏和输入法变化时同步调整高度。
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .then(if (focusMode) Modifier.imePadding() else Modifier)
                .testTag("chapter-editor-viewport")
        ) {
            Column(
                Modifier
                    .align(Alignment.TopCenter)
                    .then(if (focusMode) Modifier.widthIn(max = 760.dp)
                        .padding(top = if (layout.width < 856) 48.dp else 0.dp) else Modifier)
                    .fillMaxSize()
                    .verticalScroll(editorScroll)
                    .padding(horizontal = format.paddingHorizontal.dp)
                    .onGloballyPositioned { summaryColumnCoords = it }
            ) {
                Spacer(Modifier.height(12.dp))
                val summaryTagsPanel: @Composable () -> Unit = {
                    ChapterSummaryTagsSection(
                        tags = summaryTags,
                        summary = summary.text,
                        candidates = userTags + profileTags,
                        expanded = summaryTagsExpanded,
                        onToggleExpanded = { vm.setSummaryTagsExpanded(!summaryTagsExpanded) },
                        onDelete = { id -> vm.deleteSummaryTag(id) },
                        onSaveSegmentTags = { hash, segment, picked ->
                            vm.saveSegmentSummaryTags(hash, segment, picked)
                        }
                    )
                }
                ChapterSummaryCard(
                    summary = summary,
                    expanded = summaryExpanded,
                    onSummaryChange = {
                        summary = it
                        vm.onChange(title, summary.text, content.text, content.selection.start)
                    },
                    onExpandedChange = { expanded ->
                        summaryExpanded = expanded
                        if (!expanded && summaryTagsExpanded) vm.setSummaryTagsExpanded(false)
                    },
                    onSummaryFocusChanged = { focused ->
                        summaryFocused = focused
                        // 点梗概时清掉待恢复的正文光标，阻止 restore effect 把视野拽到正文
                        if (focused) restoreCursor = -1
                    },
                    onSummaryTextLayout = { summaryLayout = it },
                    onSummaryPositioned = { summaryFieldCoords = it },
                    modifier = Modifier.padding(horizontal = 7.dp)
                ) {
                    summaryTagsPanel()
                }
                Spacer(Modifier.height(24.dp))
                BasicTextField(
                    value = content,
                    enabled = loaded,
                    onValueChange = { pushChange(withColonQuote(withAutoIndent(it))) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 360.dp)
                        .testTag("chapter-editor-body")
                        .drawBehind {
                            if (format.textBaseline) {
                                editorLayout?.let { layout ->
                                    val stroke = 1.dp.toPx()
                                    for (line in 0 until layout.lineCount) {
                                        val y = (layout.getLineBottom(line) - stroke / 2f).coerceAtMost(size.height)
                                        drawLine(
                                            color = Color(style.textColor).copy(alpha = 0.16f),
                                            start = Offset(0f, y),
                                            end = Offset(size.width, y),
                                            strokeWidth = stroke
                                        )
                                    }
                                }
                            }
                        }
                        .onGloballyPositioned { editorFieldTop = it.positionInParent().y }
                        .focusRequester(bodyFocusRequester)
                        .onFocusChanged { focus ->
                            bodyFocused = focus.isFocused
                            if (focus.isFocused) {
                                summaryExpanded = false
                                if (summaryTagsExpanded) vm.setSummaryTagsExpanded(false)
                                // 点击进入正文时立即补齐首行缩进
                                val indented = ensureIndent(content)
                                if (indented.text != content.text) pushChange(indented)
                            }
                        },
                    onTextLayout = { editorLayout = it },
                    visualTransformation = findHighlight,
                    decorationBox = { inner ->
                        Box { inner() }
                    },
                    textStyle = TextStyle(
                        fontSize = style.fontSizeSp.sp,
                        fontFamily = style.fontFamily,
                        fontWeight = TextTool.weightOf(style.bold, style.thin),
                        fontStyle = if (style.italic) FontStyle.Italic else FontStyle.Normal,
                        textAlign = if (style.center) TextAlign.Center else TextAlign.Start,
                        color = Color(style.textColor),
                        lineHeight = (style.fontSizeSp * format.lineSpacing).sp
                    ),
                    cursorBrush = SolidColor(Color(style.textColor))
                )
                // 键盘弹出时在正文下方补一点余量，保证最后一行能滚到键盘上方（顶起），而不是贴住键盘边缘
                val bottomSpace = if (imeBottomPx > 0) format.paddingBottom.dp + 12.dp else format.paddingBottom.dp
                Spacer(Modifier.height(bottomSpace))
            }

            AnimatedVisibility(
                visible = (fastScrollVisible || fastScrollDragging) &&
                    (!aiOpen || docked || focusMode) && panel == null && editorScroll.maxValue > 0,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .padding(end = 2.dp)
            ) {
                ChapterEditorScrollBar(
                    progress = if (editorScroll.maxValue > 0) {
                        editorScroll.value.toFloat() / editorScroll.maxValue
                    } else {
                        0f
                    },
                    onDragStart = {
                        fastScrollDragging = true
                        fastScrollVisible = true
                        fastScrollHideJob?.cancel()
                    },
                    onDrag = { fraction ->
                        scope.launch {
                            editorScroll.scrollTo((fraction * editorScroll.maxValue).toInt())
                        }
                    },
                    onDragEnd = {
                        fastScrollDragging = false
                        fastScrollHideJob?.cancel()
                        fastScrollHideJob = scope.launch {
                            delay(900)
                            fastScrollVisible = false
                        }
                    }
                )
            }
            if (panel != null) {
                Box(
                    Modifier.fillMaxSize()
                        .then(panelScrim)
                        .clickable { panel = null }
                )
            }
        }
    }

        if (focusMode) {
            IconButton(onClick = ::toggleFocus, modifier = Modifier.align(Alignment.TopEnd).systemBarsPadding()) {
                Icon(Icons.Filled.FullscreenExit, "退出专注写作", tint = chrome.accent)
            }
        }
        if (docked) {
            PaneGrip("调整 AI 宽度", Modifier.align(Alignment.CenterEnd).padding(end = right - PaneGripWidth)) { delta ->
                rightWidth = (widths.assistant - delta).coerceIn(360f, 540f)
            }
        }
        AiAssistantDrawer(
            visible = aiOpen && !focusMode,
            contentWrites = vm.contentWrites,
            dockedWidth = if (layout.twoPanes) (right - PaneGripWidth).coerceAtLeast(0.dp) else null,
            bookId = bookId,
            chapterId = currentId,
            onDismiss = { aiPreference = false },
            onWriteToChapter = { text ->
                if (assistantChapterId != currentId || !loaded) return@AiAssistantDrawer
                if (content.text.isBlank()) writeAiToChapter(text) else pendingAiWrite = text
            },
            onGeneratedSummary = { text ->
                if (assistantChapterId != currentId || !loaded) return@AiAssistantDrawer
                if (summary.text.isBlank()) applyGeneratedSummary(text) else pendingAiSummary = text
            },
            onPrevChapter = {
                // 跳转本卷上一章节；已是本卷第一章时只提示，不跨卷
                val cur = chapters.firstOrNull { it.id == currentId }
                val ordered = chapters
                    .filter { it.volumeId == cur?.volumeId }
                    .sortedBy { it.sortOrder }
                val idx = ordered.indexOfFirst { it.id == currentId }
                val prev = if (idx > 0) ordered[idx - 1] else null
                if (prev != null) {
                    currentId = prev.id
                    aiPreference = true
                } else {
                    Toast.makeText(context, "已经是第一章了，没有上一章", Toast.LENGTH_SHORT).show()
                }
            },
            onNextChapter = {
                // 跳转本卷下一章节；没有下一章时先新建一章（落在本卷）再跳过去，并保持侧边 AI 对话栏打开
                val cur = chapters.firstOrNull { it.id == currentId }
                val ordered = chapters
                    .filter { it.volumeId == cur?.volumeId }
                    .sortedBy { it.sortOrder }
                val idx = ordered.indexOfFirst { it.id == currentId }
                val next = if (idx >= 0) ordered.getOrNull(idx + 1) else null
                if (next != null) {
                    currentId = next.id
                    aiPreference = true
                } else {
                    vm.createChapter(cur?.volumeId) { newId ->
                        currentId = newId
                        aiPreference = true
                    }
                }
            },
            onPreview = { onPreview(bookId, currentId) },
            onChapterRenamed = { id, name ->
                // 抽屉里改了本章名：同步本地缓冲，避免退出编辑页时用旧标题覆盖回数据库
                if (id == currentId) title = name
            }
        )

    }

    editingOutline?.let { item ->
        OutlineEditorDialog(
            categoryKey = item.category, categoryLabel = com.lianwenqi.app.data.entity.outlineCategoryLabel(item.category),
            references = outline,
            initial = item, loadFields = { vm.outlineFields(it) ?: defaultOutlineFields(it) },
            onSaveFields = { vm.saveOutlineFields(item.category, it) }, onDismiss = { editingOutline = null },
            onSave = { fields ->
                vm.saveOutline(item.copy(title = outlineTitleOf(fields), content = outlineContentOf(fields)))
                editingOutline = null
            }
        )
    }
    GeneratedContentWriteDialog(vm.contentWrites)
    // 本章已有内容时，正文与梗概共用覆盖确认样式。
    pendingAiWrite?.let { text ->
        ChapterOverwriteDialog(
            target = ChapterOverwriteTarget.CONTENT,
            chapterTitle = title,
            onDismiss = { pendingAiWrite = null },
            onConfirm = {
                writeAiToChapter(text)
                pendingAiWrite = null
            }
        )
    }
    pendingAiSummary?.let { text ->
        ChapterOverwriteDialog(
            target = ChapterOverwriteTarget.SUMMARY,
            chapterTitle = title,
            onDismiss = { pendingAiSummary = null },
            onConfirm = {
                applyGeneratedSummary(text)
                pendingAiSummary = null
            }
        )
    }

    // 点击顶栏标题修改章节标题
    if (editingTitle) {
        var draft by remember { mutableStateOf(title) }
        BookTitleRenameDialog(
            title = "修改章节标题",
            text = draft,
            onTextChange = { draft = it },
            onDismiss = { editingTitle = false },
            confirmEnabled = true,
            onConfirm = {
                title = draft
                vm.onChange(title, summary.text, content.text, content.selection.start)
                editingTitle = false
            }
        )
    }

    // 超长章节（单章正文超过游标窗口上限）无法整章载入编辑器：给出说明并只允许返回，
    // 保存入口在 ViewModel 里同步被拦截，避免空缓冲区把真正的正文覆盖掉。
    if (oversizedChapter) {
        Column(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                "本章正文过长，无法在编辑器中打开",
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(Modifier.height(12.dp))
            Text(
                "单章正文超过 20 万字时，整章读取会超出系统限制。为避免正文被覆盖丢失，" +
                    "编辑页暂不加载本章，请先拆分章节。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(24.dp))
            TextButton(onClick = onBack) { Text("返回") }
        }
    }
}

/** 冒号后面已经是这些引号时不再自动补双引号 */
private val COLON_FOLLOW_SKIP = setOf('“', '”', '"', '「')
