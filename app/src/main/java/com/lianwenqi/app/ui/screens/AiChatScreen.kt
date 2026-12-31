package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.theme.overlayColor
import com.lianwenqi.app.ui.theme.surfaceElevation
import com.lianwenqi.app.ui.theme.decorativeBorder
import com.lianwenqi.app.ui.theme.uiBorder
import com.lianwenqi.app.ui.theme.uiBorderStroke
import com.lianwenqi.app.ui.theme.frostedBackdrop
import com.lianwenqi.app.ui.components.revealOnIme
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import java.io.File
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Article
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.R
import com.lianwenqi.app.ui.components.CenteredDialogLayout
import com.lianwenqi.app.ui.components.CollapsedUsageLine
import com.lianwenqi.app.ui.components.formatCollapsedUsage
import com.lianwenqi.app.ui.components.PromptContextUsage
import com.lianwenqi.app.ui.components.PromptDetailDialog
import com.lianwenqi.app.ui.components.PromptDetailEmptyState
import com.lianwenqi.app.ui.components.PromptDetailNode as LogNode
import com.lianwenqi.app.ui.components.PromptDetailSectionTitle as LogSectionTitle
import com.lianwenqi.app.ui.components.PromptDetailText
import com.lianwenqi.app.ui.components.dialogContentTouchShield
import com.lianwenqi.app.ui.components.ChatToolOption
import com.lianwenqi.app.ui.components.ChatToolsDialog
import com.lianwenqi.app.ui.components.QuickPromptPanel
import com.lianwenqi.app.ui.components.ReplyEditorDialog
import com.lianwenqi.app.agent.ui.AgentChatMode
import com.lianwenqi.app.agent.ui.AgentChatScreen
import com.lianwenqi.app.agent.preview.AgentPreviewReaderTarget
import com.lianwenqi.app.ai.CacheRateCalculator
import com.lianwenqi.app.ai.describe
import com.lianwenqi.app.ai.GenerationDialog
import com.lianwenqi.app.ai.MemoryScopePick
import com.lianwenqi.app.ai.RefreshRetrievalChoice
import com.lianwenqi.app.ai.SummaryFailureChoice
import com.lianwenqi.app.data.AttachmentStore
import com.lianwenqi.app.data.ChatAttachment
import com.lianwenqi.app.data.GEN_KIND_SUMMARY
import com.lianwenqi.app.data.PromptLog
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.BookGroup
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.ChatMessage
import com.lianwenqi.app.data.entity.ChatRole
import com.lianwenqi.app.data.entity.ChatSession
import com.lianwenqi.app.data.entity.ContextSnapshot
import com.lianwenqi.app.data.entity.decodeContextSnapshot
import com.lianwenqi.app.data.CompressionSourceMode
import com.lianwenqi.app.data.decodeOutlineFields
import com.lianwenqi.app.data.isStructuredOutlineContent
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.app.data.entity.Prompt
import com.lianwenqi.app.data.entity.outlineCategoryLabel
import com.lianwenqi.app.data.entity.Provider
import com.lianwenqi.app.data.entity.ProviderKey
import com.lianwenqi.app.data.entity.Volume
import com.lianwenqi.app.data.entity.VolumeSummary
import com.lianwenqi.app.data.style.StyleLibraryState
import com.lianwenqi.app.ui.appViewModel
import com.lianwenqi.app.ui.components.BookFormResult
import com.lianwenqi.app.ui.components.BookFormDialog
import com.lianwenqi.app.ui.components.BookCover
import com.lianwenqi.app.ui.components.ChatToolbar
import com.lianwenqi.app.ui.components.ChatToolbarAction
import com.lianwenqi.app.ui.components.GenerationOptionsMenu
import com.lianwenqi.app.ui.components.ModelSetupReminder
import com.lianwenqi.app.util.AI_TOOLS
import com.lianwenqi.app.util.AI_TOOL_IMPORT_CHAPTER
import com.lianwenqi.app.util.AI_TOOL_WRITE_OUTLINE
import com.lianwenqi.app.util.AiToolInfo
import com.lianwenqi.app.util.TextTool
import com.lianwenqi.app.util.detectImportKindHint
import com.lianwenqi.app.appContainer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * AI 聊天页入口：按模式分发到普通聊天或 Agent 模式。
 *
 * 模式只保存在 DataStore 偏好里，不修改任何会话数据；
 * 普通模式仍由原来的 [NormalAiChatScreen] 承载，行为保持不变。
 */
@Composable
fun AiChatScreen(
    initialBookId: Long?,
    active: Boolean = true,
    onPreviewBook: (bookId: Long, chapterId: Long) -> Unit = { _, _ -> },
    onPreviewDraft: (AgentPreviewReaderTarget) -> Unit = { onPreviewBook(it.bookId, it.chapterId) }
) {
    val vm = appViewModel(key = "ai-mode") { AiChatModeViewModel(it.prefs) }
    val savedMode by vm.mode.collectAsState()
    val mode = savedMode ?: return
    val onModeChange: (String) -> Unit = vm::setMode
    if (mode == AgentChatMode.AGENT) {
        AgentChatScreen(
            active = active,
            onModeChange = onModeChange,
            onPreviewBook = onPreviewBook,
            onPreviewDraft = onPreviewDraft
        )
    } else {
        NormalAiChatScreen(
            initialBookId = initialBookId,
            active = active,
            mode = mode,
            onModeChange = onModeChange
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NormalAiChatScreen(
    initialBookId: Long?,
    mode: String,
    onModeChange: (String) -> Unit,
    vm: AiChatViewModel = appViewModel(key = "ai-main") { AiChatViewModel(it, initialBookId) },
    active: Boolean = true
) {
    LaunchedEffect(initialBookId) {
        initialBookId?.let(vm::selectBook)
    }
    val models by vm.models.collectAsState()
    val providers by vm.providers.collectAsState()
    val providerKeys by vm.providerKeys.collectAsState()
    val books by vm.books.collectAsState()
    val sessions by vm.sessions.collectAsState()
    val messages by vm.messages.collectAsState()
    val sessionId by vm.sessionId.collectAsState()
    val input by vm.input.collectAsState()
    val sending by vm.sending.collectAsState()
    val activeModelId by vm.activeModelId.collectAsState()
    val quickPrompts by vm.quickPrompts.collectAsState()
    val chapters by vm.chapters.collectAsState()
    val outline by vm.outline.collectAsState()
    val volumes by vm.volumes.collectAsState()
    val groups by vm.groups.collectAsState()
    val styleLibrary by vm.styleLibrary.collectAsState()
    val selBooks by vm.selectedBookIds.collectAsState()
    val selChapters by vm.selectedChapterIds.collectAsState()
    val selSummary by vm.summaryChapterIds.collectAsState()
    val selContent by vm.contentChapterIds.collectAsState()
    val selOutline by vm.selectedOutlineIds.collectAsState()
    val selVolumeSummaries by vm.selectedVolumeSummaryIds.collectAsState()
    val activeVolumeSummaries by vm.activeVolumeSummaries.collectAsState()
    val summaryAll by vm.summaryAllSelected.collectAsState()
    val contentAll by vm.contentAllSelected.collectAsState()
    val errorMsg by vm.errorMessage.collectAsState()
    val editingUserMsgId by vm.editingUserMessageId.collectAsState()
    val pendingReplyTo by vm.pendingReplyToId.collectAsState()
    val streamingContent by vm.streamingContent.collectAsState()
    val streamingReasoning by vm.streamingReasoning.collectAsState()
    val chatTools by vm.chatTools.collectAsState()
    val outlineToolEnabled by vm.outlineToolEnabled.collectAsState()
    val chapterToolEnabled by vm.chapterToolEnabled.collectAsState()
    val pendingImports by vm.pendingImports.collectAsState()
    val manualImportLoading by vm.manualImportLoading.collectAsState()
    val importToast by vm.importToast.collectAsState()
    val memoryRetrieval by vm.memoryRetrievalEnabled.collectAsState()
    val memorySearch by vm.memorySearchState.collectAsState()
    val memoryVectorizing by vm.memoryVectorizing.collectAsState()
    val memoryEmptyAsk by vm.pendingEmptyVectorizeAsk.collectAsState()
    val memoryScopePick by vm.pendingMemoryScopePick.collectAsState()
    val memoryToastMsg by vm.memoryToast.collectAsState()
    val memoryToolReady by vm.memoryToolConfigured.collectAsState()
    // 对话分组的展开状态：默认全部收起，用户点开 / 收起后记住，下次进入沿用
    val expandedGroups by vm.expandedChatGroups.collectAsState()
    val generationNonStreaming by vm.generationNonStreaming.collectAsState()
    val generationAntiTruncation by vm.generationAntiTruncation.collectAsState()
    val genContentTailEnabled by vm.genContentTailEnabled.collectAsState()
    val genContentTailParagraphs by vm.genContentTailParagraphs.collectAsState()

    if (active) VolumeSummaryDialogs(vm)

    var showBooks by remember { mutableStateOf(false) }
    var showChapters by remember { mutableStateOf(false) }
    var showOutline by remember { mutableStateOf(false) }
    var showAiTools by remember { mutableStateOf(false) }
    // 手动导入的降级入口：选中的回答 + 弹窗里的导入类型选择
    var manualImportTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var showSessions by remember { mutableStateOf(false) }
    var renamingChapterId by remember { mutableStateOf<Long?>(null) }
    // 长按未绑定章节的「第X轮对话」分组标题后改名：目标消息 id + 当前显示名
    var renamingRound by remember { mutableStateOf<Pair<Long, String>?>(null) }
    var showPrompts by remember { mutableStateOf(false) }
    var manifestState by remember { mutableIntStateOf(0) }

    // 附件与联网搜索：待发送附件列表、联网搜索开关、链接输入弹窗、附件预览
    val pendingAttachments by vm.pendingAttachments.collectAsState()
    val webSearchOn by vm.webSearchEnabled.collectAsState()
    var showLinkDialog by remember { mutableStateOf(false) }
    var linkInput by remember { mutableStateOf("") }
    var previewAttachment by remember { mutableStateOf<ChatAttachment?>(null) }
    val attachContext = LocalContext.current
    val aiChatBackgroundPath by attachContext.appContainer.prefs.aiChatBackgroundImage
        .collectAsState(initial = null)
    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let { vm.attachImage(it, displayNameOf(attachContext, it)) }
    }
    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { vm.attachFile(it, displayNameOf(attachContext, it)) }
    }

    val clipboard = LocalClipboardManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val ui = remember(sessionId) { MessageUiState() }
    val modelName = models.firstOrNull { it.id == activeModelId }?.displayName ?: "未选择模型"
    val modelSelected = models.any { it.id == activeModelId }
    val modelSetupMessage = if (models.isEmpty()) {
        "还没有配置模型，没有办法开始喵"
    } else {
        "还没有选择模型，暂时没有办法开始喵"
    }
    // 当前模型是否标记了「支持联网搜索」：只有标记过才显示搜索按钮
    val activeModelWebSearch =
        models.firstOrNull { it.id == activeModelId }?.webSearchEnabled == true
    // 「导入」按钮：仅当至少一个导入工具在导航栏 AI 中真正生效时显示
    val importOutlineOn = AI_TOOL_WRITE_OUTLINE in chatTools && outlineToolEnabled
    val importChapterOn = AI_TOOL_IMPORT_CHAPTER in chatTools && chapterToolEnabled
    if (active) ChatReplyEditor(ui, vm)

    ChatWorkspace(
        sessions = sessions, currentId = sessionId, books = books,
        id = { it.id }, title = { it.title }, book = { it.bookId },
        onOpen = vm::openSession, onManage = { showSessions = true }
    ) {
    Scaffold(
        // 顶部内边距交给双层顶部栏，底部由 union(navigationBars, ime) 统一处理
        containerColor = if (appColors.frosted) Color.Transparent else appColors.page,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            BoxWithConstraints(
                Modifier
                    .fillMaxWidth()
                    .frostedBackdrop()
                    .background(if (appColors.frosted) appColors.surface else appColors.page)
                    .windowInsetsPadding(WindowInsets.statusBars)
            ) {
                val modelLabelWidth = (maxWidth - 276.dp).coerceIn(32.dp, 88.dp)
                val contextSpacing = if (maxWidth < 360.dp) 8.dp else if (maxWidth < 400.dp) 12.dp else 20.dp
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("AI聊天", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = appColors.text)
                        Spacer(Modifier.weight(1f))
                        ModelSelectorChip(
                            models = models,
                            providers = providers,
                            activeId = activeModelId,
                            maxLabelWidth = modelLabelWidth,
                            onSelect = { vm.setModel(it) }
                        )
                        ChatHeaderAction(
                            iconRes = R.drawable.ic_chat_history,
                            description = "会话历史",
                            onClick = { showSessions = true }
                        )
                        ChatHeaderAction(
                            iconRes = R.drawable.ic_chat_new,
                            description = "新对话",
                            iconSize = 10.dp,
                            onClick = { vm.newSession() }
                        )
                        ChatHeaderAction(
                            iconRes = R.drawable.ic_chat_agent,
                            description = "切换 Agent",
                            onClick = { onModeChange(AgentChatMode.AGENT) }
                        )
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(55.dp)
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(contextSpacing),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val selectedBook = selBooks.singleOrNull()?.let { id -> books.firstOrNull { it.id == id } }
                        ChatContextPill(
                            label = selectedBook?.title ?: "选择书籍",
                            modifier = Modifier.weight(1.5f),
                            iconRes = R.drawable.ic_chat_book,
                            enabled = true,
                            onClick = { showBooks = true }
                        )
                        ChatContextPill(
                            label = "章节",
                            modifier = Modifier.weight(1f),
                            count = selChapters.size,
                            enabled = selBooks.isNotEmpty(),
                            onClick = { showChapters = true }
                        )
                        ChatContextPill(
                            label = "大纲",
                            modifier = Modifier.weight(1f),
                            count = selOutline.size,
                            enabled = selBooks.isNotEmpty(),
                            onClick = { showOutline = true }
                        )
                    }
                }
            }
        }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                // 底部取「导航栏 / 输入法」较大者，避免两者叠加产生空白
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
        ) {
            val entries = remember(messages) { buildChatEntries(messages) }
            // 按「消息所属章节」连续分组：每一组都整组包裹（含最后一组，这样最后一章的对话也有章节抬头、可收起）。
            // 未绑定章节的对话则按「一轮对话」各自成块（标题为「第X轮对话」，可长按改名）。
            val chapterGroups = remember(entries) { buildChapterGroups(entries) }
            val listState = rememberLazyListState()
            RevealPendingReply(chapterGroups, expandedGroups, listState, vm, pendingReplyTo, streamingContent.isNotEmpty())
            // 「查看日志 / 查看本轮提示词」的目标消息（为空表示弹窗关闭）
            var logTarget by remember { mutableStateOf<ChatMessage?>(null) }
            var promptTarget by remember { mutableStateOf<ChatMessage?>(null) }
            // 一条对话的渲染：被章节分组包裹与不包裹都复用同一份
            val renderEntry: @Composable (ChatEntry) -> Unit = { entry ->
                ChatMessageItem(
                    entry = entry,
                    modelName = modelName,
                    sending = sending,
                    pendingReplyToId = pendingReplyTo,
                    streamingContent = streamingContent,
                    streamingReasoning = streamingReasoning,
                    ui = ui,
                    chapters = chapters,
                    outline = outline,
                    volumeSummaryLabels = activeVolumeSummaries.associate { s ->
                        s.id to "${volumes.firstOrNull { it.id == s.volumeId }?.title ?: "分卷"} · 整卷梗概"
                    },
                    previewFor = { vm.previewFor(it) },
                    onEditUser = { vm.beginEditUserMessage(it) },
                    onRegenerate = { vm.regenerate(it) },
                    onCopy = { clipboard.setText(AnnotatedString(it)) },
                    onDelete = { vm.deleteMessage(it) },
                    onSwitchVariant = { uid, mid -> vm.switchVariant(uid, mid) },
                    onSetContentCollapsed = { id, collapsed -> vm.setContentCollapsed(id, collapsed) },
                    onViewLog = { logTarget = it },
                    onViewPrompt = { promptTarget = it },
                    onStop = { vm.stopCurrentWork() },
                    onManualImport = if (importOutlineOn || importChapterOn) {
                        { manualImportTarget = it }
                    } else null
                )
            }
            // 进入会话 / 切换会话 / 用户发起新一轮对话时，自动停在最新对话处（滚到真正的底部，而不是最后一条的开头）。
            // 只统计「用户消息」条数作为锚点：回答落库时条数不变，因此生成结束不会再把视图拉到末尾，
            // 用户停在哪里就保持在哪里；必须先等 LazyColumn 完成一次布局（layoutInfo 有内容）再滚动。
            val userEntryCount = entries.count { it is ChatEntry.User }
            var positionedSessionId by remember { mutableStateOf<Long?>(null) }
            LaunchedEffect(sessionId, userEntryCount, pendingReplyTo) {
                if (entries.isEmpty()) return@LaunchedEffect
                snapshotFlow { listState.layoutInfo.totalItemsCount }.first { it > 0 }
                when {
                    positionedSessionId != sessionId -> {
                        listState.scrollToBottom()
                        positionedSessionId = sessionId
                    }
                    pendingReplyTo > 0L -> listState.scrollToBottom()
                }
            }
            if (entries.isNotEmpty()) FollowComposerIme(ui, listState)
            // 流式输出到达时：只有用户仍停在底部才向下补滚一次；
            // 用户已上滑阅读时视角保持不动，且不再「先滚到条目顶部再滚到底部」造成抖动
            val followSlop = with(LocalDensity.current) { 48.dp.toPx() }
            LaunchedEffect(pendingReplyTo, streamingContent.length, streamingReasoning.length) {
                if (pendingReplyTo > 0L) listState.followStreaming(followSlop)
            }
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        ui.pendingDeleteId = null
                        // 点按别处：取消文本选中状态（重建所有 SelectionContainer）
                        ui.selectionReset++
                    }
            ) {
                if (!appColors.frosted) aiChatBackgroundPath?.let { path ->
                    AsyncImage(
                        model = File(path),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(chapterGroups.size, key = { chapterGroups[it].key }) { gi ->
                        val group = chapterGroups[gi]
                        // 每组都整组包裹：绑定章节的组显示章节名抬头，未绑定章节的组包成「第X轮对话」卡片；
                        // 历史组沿用上次的展开状态。
                        val collapsed = group.key !in expandedGroups
                        val bound = groupBoundToChapter(group, chapters)
                        val title = groupTitle(group, chapters)
                        ChapterGroupCard(
                            title = title,
                            rounds = group.entries.size,
                            words = group.replyWords,
                            lastReply = group.lastReply(pendingReplyTo),
                            preview = groupPreview(group),
                            collapsed = collapsed,
                            onToggle = { vm.setChatGroupExpanded(group.key, collapsed) },
                            // 章节已删除时视为「解除映射」，长按改为改「本轮对话」名（只改消息，不同步书籍）
                            onLongPressTitle = if (bound) {
                                { renamingChapterId = group.chapterId }
                            } else {
                                { renamingRound = group.anchorMessageId() to title }
                            }
                        ) {
                            if (!collapsed) group.entries.forEach { renderEntry(it) }
                        }
                    }
                    if (!modelSelected && messages.isNotEmpty()) {
                        item(key = "model-setup-reminder") {
                            Box(
                                Modifier.fillMaxWidth().padding(vertical = 24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                ModelSetupReminder(
                                    message = modelSetupMessage,
                                    modifier = Modifier
                                        .padding(horizontal = 24.dp)
                                        .widthIn(max = 320.dp)
                                        .fillMaxWidth()
                                )
                            }
                        }
                    }
                }

                if (!modelSelected && messages.isEmpty()) {
                    ModelSetupReminder(
                        message = modelSetupMessage,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 24.dp)
                            .widthIn(max = 320.dp)
                            .fillMaxWidth()
                    )
                }

                // 工具条上方的冒泡提示：检索中（浮在对话区底部，不占用工具条宽度）
                if (memorySearch == MemorySearchState.SEARCHING && memoryRetrieval) {
                    FloatingStatusBubble(
                        text = "搜索中",
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp)
                    )
                }
            }

            // 「查看日志」：分「预设 / 上下文 / 本轮」三部分回显本轮发送时的提示词（默认收起，逐层展开）
            logTarget?.let { msg ->
                PromptLogDialog(
                    log = PromptLog.decode(msg.promptLog),
                    promptTokens = msg.promptTokens,
                    contextWindow = models.firstOrNull { it.id == activeModelId }?.contextWindow ?: 0,
                    onClose = { logTarget = null }
                )
            }
            // 「查看本轮提示词」：回显本轮实际发送的完整提示词
            promptTarget?.let { msg ->
                PromptTextDialog(
                    log = PromptLog.decode(msg.promptLog),
                    onCopy = { clipboard.setText(AnnotatedString(it)) },
                    onClose = { promptTarget = null }
                )
            }

            GenerationDraftRecovery(vm)
            errorMsg?.takeIf { modelSelected }?.let {
                Text(it, color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 12.dp))
            }

            // 当前上下文快照，用于底部「文件清单」回显
            val manifestChapters = selChapters.map { id ->
                ManifestChapterRow(
                    title = chapters.firstOrNull { it.id == id }?.title ?: "（章节已删除）",
                    summary = summaryAll || id in selSummary,
                    content = contentAll || id in selContent
                )
            }
            val manifestOutline = selOutline.map { id ->
                outline.firstOrNull { it.id == id }
                    ?.let { "${outlineCategoryLabel(it.category)}·${it.title}" } ?: "（大纲已删除）"
            }
            val manifestVolumeSummaries = selVolumeSummaries.map { id ->
                activeVolumeSummaries.firstOrNull { it.id == id }
                    ?.let { s -> "${volumes.firstOrNull { it.id == s.volumeId }?.title ?: "分卷"} · 整卷梗概" }
                    ?: "（卷梗概已失效）"
            }
            val manifestCount =
                manifestChapters.size + manifestOutline.size + manifestVolumeSummaries.size

            // 底部工具条：常用提示词 / AI工具 / 图片 / 文件 / 链接 / 联网搜索，右侧文件清单
            ChatToolbar {
                GenerationOptionsMenu(
                    nonStreaming = generationNonStreaming,
                    antiTruncation = generationAntiTruncation,
                    onNonStreamingChange = vm::setGenerationNonStreaming,
                    onAntiTruncationChange = vm::setGenerationAntiTruncation,
                    tailEnabled = genContentTailEnabled,
                    tailParagraphs = genContentTailParagraphs,
                    onTailEnabledChange = vm::setGenContentTailEnabled
                )
                ChatQuickPromptAction(
                    pinned = quickPrompts.pinned,
                    expanded = showPrompts,
                    onExpandedChange = { showPrompts = it; manifestState = 0 },
                    onSend = { vm.send(overrideText = it.content) }
                )
                // AI 工具多选（被工具页关闭的工具不出现在列表里）；右上角角标显示已勾选数量
                if (outlineToolEnabled || chapterToolEnabled) {
                    ChatToolbarAction(
                        iconRes = R.drawable.ic_chat_tools,
                        description = "AI工具，已勾选 ${chatTools.size} 个",
                        selected = chatTools.isNotEmpty(),
                        badge = {
                            if (chatTools.isNotEmpty()) {
                                Badge { Text("${chatTools.size}") }
                            }
                        },
                        onClick = { showAiTools = true }
                    )
                }
                // 图片：相册选图后按多模态直传
                ChatToolbarAction(
                    iconRes = R.drawable.ic_chat_image,
                    description = "添加图片",
                    onClick = {
                        imagePicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }
                )
                // 文件：只收纯文本类，读取后作为参考资料注入
                ChatToolbarAction(
                    iconRes = R.drawable.ic_chat_file,
                    description = "添加文件",
                    onClick = { filePicker.launch(TEXT_FILE_MIME_TYPES) }
                )
                // 链接：抓取网页正文
                ChatToolbarAction(
                    iconRes = R.drawable.ic_chat_link,
                    description = "添加链接",
                    onClick = {
                        linkInput = ""
                        showLinkDialog = true
                    }
                )
                // 联网搜索：仅模型标记支持内置搜索时显示
                if (activeModelWebSearch) {
                    ChatToolbarAction(
                        iconRes = R.drawable.ic_chat_web,
                        description = "联网搜索",
                        selected = webSearchOn,
                        onClick = { vm.toggleWebSearch() }
                    )
                }
                if (manifestCount > 0) {
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                manifestState = if (manifestState == 0) 1 else 0
                                if (manifestState != 0) showPrompts = false
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.Description,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("文件清单（$manifestCount）", style = MaterialTheme.typography.bodySmall)
                        Icon(
                            if (manifestState == 0) Icons.Filled.KeyboardArrowDown
                            else Icons.Filled.KeyboardArrowUp,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 当前上下文与消息中的清单共用同一张卡片及顶部操作行。
            if (manifestState != 0) {
                ContextManifestCard(
                    state = manifestState,
                    onStateChange = { manifestState = it },
                    chapterRows = manifestChapters,
                    outlineRows = manifestOutline,
                    volumeSummaryRows = manifestVolumeSummaries,
                    preview = { vm.contextPreview() },
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
            }

            // 与 Agent 共用快捷提示词回显，点选后追加到输入框。
            if (showPrompts) {
                QuickPromptPanel(
                    prompts = quickPrompts.items,
                    onSelect = { prompt ->
                        focusManager.clearFocus()
                        keyboard?.hide()
                        showPrompts = false
                        vm.appendPrompt(prompt)
                    },
                    onDismiss = { showPrompts = false },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }

            if (editingUserMsgId > 0L) {
                EditPromptBanner(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    onCancel = { vm.cancelEditUserMessage() }
                )
            }

            PendingAttachmentTray(
                attachments = pendingAttachments,
                onPreview = { previewAttachment = it },
                onRemove = vm::removeAttachment
            )

            ChatComposer(
                value = input,
                onValueChange = { vm.input.value = it },
                placeholder = "说点什么吧……",
                inputInteraction = ui.composerInteraction,
                sendEnabled = modelSelected && !sending &&
                    (input.isNotBlank() || pendingAttachments.isNotEmpty()),
                onSend = {
                    focusManager.clearFocus()
                    keyboard?.hide()
                    vm.send()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .frostedBackdrop()
                    .background(appColors.surface)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }
    }
    }

    // 预览相邻标签时只绘制聊天内容，等页面停稳后再处理弹窗和一次性提示。
    if (!active) return

    if (showLinkDialog) {
        AlertDialog(
            onDismissRequest = { showLinkDialog = false },
            title = { Text("添加链接") },
            text = {
                OutlinedTextField(
                    modifier = Modifier.revealOnIme(),
                    value = linkInput,
                    onValueChange = { linkInput = it },
                    placeholder = { Text("https://…") },
                    supportingText = { Text("添加时即会访问该网站读取网页正文。") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    enabled = linkInput.isNotBlank(),
                    onClick = {
                        vm.attachLink(linkInput)
                        showLinkDialog = false
                    }
                ) { Text("添加") }
            },
            dismissButton = {
                TextButton(onClick = { showLinkDialog = false }) { Text("取消") }
            }
        )
    }

    previewAttachment?.let { attachment ->
        AttachmentPreviewDialog(
            attachment = attachment,
            onDismiss = { previewAttachment = null },
            onDelete = {
                vm.removeAttachment(attachment)
                previewAttachment = null
            }
        )
    }

    if (showBooks) {
        BookPickerDialog(
            books = books,
            groups = groups,
            aiModels = models,
            aiProviders = providers,
            aiProviderKeys = providerKeys,
            selectedId = selBooks.singleOrNull(),
            onSelect = { vm.selectBook(it) },
            onCreateBook = { r ->
                vm.createBookFull(
                    r.title, r.intro, r.coverPath, r.coverColor,
                    r.volumePrefix, r.chapterPrefix, r.groupId, r.styleId, r.aiModelId
                )
            },
            onPickCover = { uri, cb -> scope.launch { cb(vm.pickCover(uri)) } },
            onCreateGroup = { vm.createGroupAndGet(it) },
            styleLibrary = styleLibrary,
            onRetryStyleProfiles = vm::retryStyleProfiles,
            onDismiss = { showBooks = false }
        )
    }
    if (showChapters) {
        ChapterPickerDialog(
            chapters = chapters,
            volumes = volumes,
            summarySelected = selSummary,
            contentSelected = selContent,
            activeVolumeSummaries = activeVolumeSummaries,
            selectedVolumeSummaryIds = selVolumeSummaries,
            focusVolumeId = volumes.firstOrNull()?.id,
            onToggleAll = { vm.selectAllChapters() },
            onToggleSummary = { vm.selectAllSummary() },
            onToggleContent = { vm.selectAllContent() },
            onToggleVolumeSummaryAll = { vm.toggleAllVolumeSummaryAssets() },
            onToggleChapterSummary = { vm.toggleChapterSummary(it) },
            onToggleChapterContent = { vm.toggleChapterContent(it) },
            onToggleVolumeSummary = { vm.toggleVolumeSummary(it) },
            onToggleVolumeContent = { vm.toggleVolumeContent(it) },
            onToggleVolumeSummaryAsset = { vm.toggleVolumeSummaryContext(it) },
            onDismiss = { showChapters = false }
        )
    }
    if (showOutline) {
        OutlinePickerDialog(
            items = outline,
            selected = selOutline,
            onToggle = { vm.toggleOutline(it) },
            onToggleAll = { vm.toggleOutlines(it) },
            onDismiss = { showOutline = false }
        )
    }
    if (showAiTools) {
        AiToolsPickerDialog(
            tools = AI_TOOLS.filter {
                (it.id == AI_TOOL_WRITE_OUTLINE && outlineToolEnabled) ||
                    (it.id == AI_TOOL_IMPORT_CHAPTER && chapterToolEnabled)
            },
            selected = chatTools,
            onToggle = { vm.toggleChatTool(it) },
            onDismiss = { showAiTools = false }
        )
    }
    // AI 工具：回答里解析出可导入内容时，挨个询问是否导入（大纲 / 章节梗概）
    pendingImports.firstOrNull()?.let { head ->
        key(head) {
            when (head) {
                is PendingImport.Outline -> ImportConfirmDialog(
                    title = "写入大纲",
                    message = "AI 生成了 ${head.blocks.size} 个大纲区块，勾选要写入的条目后可切换目标书籍。",
                    confirmText = "写入大纲",
                    books = books,
                    groups = groups,
                    aiModels = models,
                    aiProviders = providers,
                    aiProviderKeys = providerKeys,
                    resolveTarget = { vm.importTargetBookId() },
                    onCreateBook = { r ->
                        vm.createBookFull(
                            r.title, r.intro, r.coverPath, r.coverColor,
                            r.volumePrefix, r.chapterPrefix, r.groupId, r.styleId, r.aiModelId
                        )
                    },
                    onPickCover = { uri, cb -> scope.launch { cb(vm.pickCover(uri)) } },
                    onCreateGroup = { vm.createGroupAndGet(it) },
                    styleLibrary = styleLibrary,
                    onRetryStyleProfiles = vm::retryStyleProfiles,
                    items = head.blocks.map {
                        ImportPreviewItem(
                            label = "${it.type} · ${it.name}（${it.fields.size} 个字段）",
                            key = "${it.type.trim()}\u0000${it.name.trim()}"
                        )
                    },
                    resolveExisting = { vm.existingImportKeys(it, outline = true) },
                    onConfirm = { bookId, selected -> vm.confirmOutlineImport(bookId, selected) },
                    onDismiss = { vm.dismissPendingImport() }
                )
                is PendingImport.Chapters -> ImportConfirmDialog(
                    title = "导入章节梗概",
                    message = "AI 生成了 ${head.blocks.size} 条章节梗概，勾选要写入的条目后可切换目标书籍。同名章节将覆盖梗概。",
                    confirmText = "导入",
                    books = books,
                    groups = groups,
                    aiModels = models,
                    aiProviders = providers,
                    aiProviderKeys = providerKeys,
                    resolveTarget = { vm.importTargetBookId() },
                    onCreateBook = { r ->
                        vm.createBookFull(
                            r.title, r.intro, r.coverPath, r.coverColor,
                            r.volumePrefix, r.chapterPrefix, r.groupId, r.styleId, r.aiModelId
                        )
                    },
                    onPickCover = { uri, cb -> scope.launch { cb(vm.pickCover(uri)) } },
                    onCreateGroup = { vm.createGroupAndGet(it) },
                    styleLibrary = styleLibrary,
                    onRetryStyleProfiles = vm::retryStyleProfiles,
                    items = head.blocks.map {
                        ImportPreviewItem(
                            label = "${it.volume.ifBlank { "默认分卷" }} · ${it.chapterName}",
                            key = "${it.volume.trim()}\u0000${it.chapterName.trim()}"
                        )
                    },
                    resolveExisting = { vm.existingImportKeys(it, outline = false) },
                    onConfirm = { bookId, selected -> vm.confirmChapterImport(bookId, selected) },
                    onDismiss = { vm.dismissPendingImport() }
                )
            }
        }
    }
    // 导入结果 Toast
    val toastContext = LocalContext.current
    LaunchedEffect(importToast) {
        importToast?.let {
            Toast.makeText(toastContext, it, Toast.LENGTH_LONG).show()
            vm.clearImportToast()
        }
    }
    // 手动导入（模型不支持工具调用时）：选择类型 → 二次解析 → 弹预览确认
    manualImportTarget?.let { msg ->
        val kindHint = remember(msg.id, msg.content) { detectImportKindHint(msg.content) }
        LaunchedEffect(pendingImports, manualImportLoading) {
            if (!manualImportLoading && pendingImports.isNotEmpty()) manualImportTarget = null
        }
        ManualImportDialog(
            // 只像章节梗概的回答不再提供「写入大纲」，避免章节梗概被转成大纲条目
            outlineAvailable = importOutlineOn && !kindHint.chapterOnly,
            chapterAvailable = importChapterOn,
            loading = manualImportLoading,
            onPick = { toolId -> vm.manualImport(msg.id, toolId) },
            onDismiss = { if (!manualImportLoading) manualImportTarget = null }
        )
    }
    // 向量化进行中的轻提示（避免等待时界面看起来卡住）。
    // 只以书籍为键：一轮向量化只提示一次，不再随每章进度重复弹出一串 toast
    LaunchedEffect(memoryVectorizing?.bookId) {
        memoryVectorizing?.let { p ->
            val where = listOf(p.volumeTitle, p.chapterTitle).filter { it.isNotBlank() }.joinToString(" ")
            Toast.makeText(
                toastContext,
                if (where.isBlank()) "正在向量化中…" else "正在向量化中：$where（${p.done}/${p.total}）",
                Toast.LENGTH_SHORT
            ).show()
        }
    }
    // 开启「记忆检索是否限定范围」时，勾选记忆检索后先选择检索章节
    memoryScopePick?.let { pick ->
        MemoryScopePickerDialog(
            pick = pick,
            onDismiss = { vm.cancelMemoryScope() },
            onConfirm = { ids -> vm.confirmMemoryScope(ids) }
        )
    }
    // 本书从未向量化时勾选记忆检索：先问是否向量化全书，再决定是否勾选
    if (memoryEmptyAsk) {
        EmptyVectorizeAskDialog(
            onDismiss = { vm.resolveEmptyVectorizeAsk(false) },
            onEnable = { vm.resolveEmptyVectorizeAsk(true) }
        )
    }
    // 记忆检索相关提示（如未选择书籍）
    LaunchedEffect(memoryToastMsg) {
        memoryToastMsg?.let {
            Toast.makeText(toastContext, it, Toast.LENGTH_SHORT).show()
            vm.clearMemoryToast()
        }
    }
    // 生成流程的选择型弹窗 + 生成提示：会话里含「生成正文 / 生成梗概」轮次时，
    // 在这里点「重新生成」同样需要弹窗（限定梗概范围 / 记忆范围 / 梗概失败 / 提示），缺了会一直卡在收集阶段
    GenerationDialogHost(vm = vm, outline = outline)
    GeneratedContentWriteDialog(vm.contentWrites)
    if (showSessions) {
        val filterVolumes by vm.filterVolumes.collectAsState()
        val filterChapters by vm.filterChapters.collectAsState()
        ChatHistoryDialog(
            sessions = sessions,
            books = books,
            groups = groups,
            currentSessionId = sessionId,
            filterVolumes = filterVolumes,
            filterChapters = filterChapters,
            onLoadFilterContext = vm::loadFilterContext,
            onNew = { vm.newSession(); showSessions = false },
            onOpen = { vm.openSession(it); showSessions = false },
            onRename = { id, title -> vm.renameSession(id, title) },
            onRebind = { id, bookId, keepHistory, keepPreset -> vm.rebindSession(id, bookId, keepHistory, keepPreset) },
            onDelete = vm::deleteSession,
            onDismiss = { showSessions = false }
        )
    }
    renamingChapterId?.let { target ->
        ChapterRenameDialog(
            chapterId = target,
            chapters = chapters,
            onConfirm = { vm.renameChapter(target, it); renamingChapterId = null },
            onDismiss = { renamingChapterId = null }
        )
    }
    renamingRound?.let { (targetId, current) ->
        RoundRenameDialog(
            initialName = current,
            onConfirm = { vm.renameRound(targetId, it); renamingRound = null },
            onDismiss = { renamingRound = null }
        )
    }
}

/** 编辑器内的 AI 助手：从右侧滑出的抽屉 */
@Composable
fun AiAssistantDrawer(
    visible: Boolean,
    bookId: Long,
    chapterId: Long,
    onDismiss: () -> Unit,
    /** 把某条 AI 回答的正文写入当前章节（覆盖 + 一键排版） */
    onWriteToChapter: (String) -> Unit,
    /** 把「生成梗概」产出的梗概写回当前章节的梗概（经编辑器本地缓冲，避免被整章保存覆盖） */
    onGeneratedSummary: (String) -> Unit,
    /** 跳转到本卷上一章节；没有上一章时提示 */
    onPrevChapter: () -> Unit,
    /** 跳转到本卷下一章节；没有下一章时新建章节再跳转 */
    onNextChapter: () -> Unit,
    /** 进入当前章节的阅读预览 */
    onPreview: () -> Unit,
    /** 抽屉里改章节名后通知编辑器同步本地标题缓冲，避免退出编辑页时用旧标题覆盖回去 */
    onChapterRenamed: (Long, String) -> Unit,
    dockedWidth: Dp? = null,
    contentWrites: GeneratedContentWrites? = null
) {
    if (visible && dockedWidth == null) BookDetailSystemBars(bookDetailColors())
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // 在 440dp 画布上保留 16dp 遮罩；宽屏下侧栏最多扩展至 480dp。
        val panelWidth = dockedWidth ?: (maxWidth - 16.dp).coerceAtLeast(0.dp).coerceAtMost(480.dp)
        if (dockedWidth == null) AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.17f))
                    .clickable(onClick = onDismiss)
            )
        }
        AnimatedVisibility(
            visible = visible,
            enter = if (dockedWidth == null) slideInHorizontally(initialOffsetX = { it }) else androidx.compose.animation.EnterTransition.None,
            exit = if (dockedWidth == null) slideOutHorizontally(targetOffsetX = { it }) else androidx.compose.animation.ExitTransition.None,
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            AiAssistantPanel(
                bookId, chapterId, onDismiss, onWriteToChapter, onGeneratedSummary,
                onPrevChapter, onNextChapter, onPreview, onChapterRenamed,
                contentWrites = contentWrites,
                modifier = Modifier.width(panelWidth)
            )
        }
    }
}

/** 需要读取纯文本的附件 MIME 类型（普通聊天与 Agent 输入栏共用） */
internal val TEXT_FILE_MIME_TYPES = arrayOf(
    "text/*",
    "application/json",
    "application/xml",
    "application/x-yaml",
    "application/javascript"
)

/** 从 Uri 查询展示名，取不到时回落到路径末段 */
internal fun displayNameOf(context: Context, uri: Uri): String {
    val name = runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
        }
    }.getOrNull()
    return name?.takeIf { it.isNotBlank() }
        ?: uri.lastPathSegment?.substringAfterLast('/').orEmpty().ifBlank { "附件" }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AiAssistantPanel(
    bookId: Long,
    chapterId: Long,
    onDismiss: () -> Unit,
    onWriteToChapter: (String) -> Unit,
    onGeneratedSummary: (String) -> Unit,
    onPrevChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onPreview: () -> Unit,
    onChapterRenamed: (Long, String) -> Unit,
    contentWrites: GeneratedContentWrites?,
    modifier: Modifier = Modifier
) {
    val vm = appViewModel(key = "ai-quick-$bookId-$chapterId") {
        // 侧边 AI 助手：不启用 AI 工具（工具提示词不随请求发送，也不解析工具区块）
        AiChatViewModel(it, bookId, chapterId, enableAiTools = false,
            contentWrites = contentWrites ?: GeneratedContentWrites(it))
    }
    if (contentWrites == null) GeneratedContentWriteDialog(vm.contentWrites)
    val messages by vm.messages.collectAsState()
    val input by vm.input.collectAsState()
    val sending by vm.sending.collectAsState()
    val models by vm.models.collectAsState()
    val providers by vm.providers.collectAsState()
    val activeModelId by vm.activeModelId.collectAsState()
    val quickPrompts by vm.quickPrompts.collectAsState()
    val chapters by vm.chapters.collectAsState()
    val volumes by vm.volumes.collectAsState()
    val outline by vm.outline.collectAsState()
    val selChapters by vm.selectedChapterIds.collectAsState()
    val selSummary by vm.summaryChapterIds.collectAsState()
    val selContent by vm.contentChapterIds.collectAsState()
    val selOutline by vm.selectedOutlineIds.collectAsState()
    val selVolumeSummaries by vm.selectedVolumeSummaryIds.collectAsState()
    val activeVolumeSummaries by vm.activeVolumeSummaries.collectAsState()
    val chapterAll by vm.chapterAllSelected.collectAsState()
    val summaryAll by vm.summaryAllSelected.collectAsState()
    val contentAll by vm.contentAllSelected.collectAsState()
    val errorMsg by vm.errorMessage.collectAsState()
    val editingUserMsgId by vm.editingUserMessageId.collectAsState()
    val pendingReplyTo by vm.pendingReplyToId.collectAsState()
    val streamingContent by vm.streamingContent.collectAsState()
    val streamingReasoning by vm.streamingReasoning.collectAsState()
    val memoryRetrieval by vm.memoryRetrievalEnabled.collectAsState()
    val styleEnabled by vm.styleEnabled.collectAsState()
    val memoryEmptyAsk by vm.pendingEmptyVectorizeAsk.collectAsState()
    val memoryScopePick by vm.pendingMemoryScopePick.collectAsState()
    val memoryToastMsg by vm.memoryToast.collectAsState()
    val memoryVectorizing by vm.memoryVectorizing.collectAsState()
    val memorySearch by vm.memorySearchState.collectAsState()
    val memoryToolReady by vm.memoryToolConfigured.collectAsState()
    val generationRunning by vm.generationRunning.collectAsState()
    val generationStage by vm.generationStage.collectAsState()
    // 对话分组的展开状态：默认全部收起，用户点开 / 收起后记住，下次进入沿用
    val expandedGroups by vm.expandedChatGroups.collectAsState()
    val generationNonStreaming by vm.generationNonStreaming.collectAsState()
    val generationAntiTruncation by vm.generationAntiTruncation.collectAsState()
    val genContentTailEnabled by vm.genContentTailEnabled.collectAsState()
    val genContentTailParagraphs by vm.genContentTailParagraphs.collectAsState()

    // 卷梗概的来源询问 / 候选确认 / 提示（导航栏与侧边面板共用同一套状态机）
    VolumeSummaryDialogs(vm)

    // 当前打开的章节同样可以选入上下文（梗概 / 正文都按需勾选）
    val contextChapters = chapters
    val modelName = models.firstOrNull { it.id == activeModelId }?.displayName ?: "未选择模型"

    // 底部按钮对应的展开面板：context / outline / prompt
    var openPanel by remember { mutableStateOf<String?>(null) }
    var showGenerationPreferences by rememberSaveable { mutableStateOf(false) }
    // 文件清单在弹窗中显示（0 关闭 / 1 表格 / 2 TXT）
    var manifestState by remember { mutableIntStateOf(0) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val clipboard = LocalClipboardManager.current
    val ui = remember(bookId, chapterId) { MessageUiState() }
    // 「查看日志 / 查看本轮提示词」的目标消息（为空表示弹窗关闭）
    var logTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var promptTarget by remember { mutableStateOf<ChatMessage?>(null) }
    // 长按章节分组标题后可编辑章节名（为空表示弹窗关闭）
    var renamingChapterId by remember { mutableStateOf<Long?>(null) }
    // 长按未绑定章节的「第X轮对话」分组标题后可改名（目标消息 id + 当前显示名）
    var renamingRound by remember { mutableStateOf<Pair<Long, String>?>(null) }

    ChatReplyEditor(ui, vm)

    val colors = bookDetailColors()
    // 只为抽屉提供白 / 灰 / 紫及对应夜间色，不改变普通 AI 页的主题。
    MaterialTheme(
        colorScheme = MaterialTheme.colorScheme.copy(
            primary = colors.accent,
            onPrimary = appColors.onAccent,
            surface = colors.page,
            onSurface = colors.text,
            surfaceVariant = colors.statusBar,
            onSurfaceVariant = colors.secondary,
            outline = colors.divider,
            outlineVariant = colors.divider
        )
    ) {
    Surface(
        modifier = modifier
            .fillMaxHeight()
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
        shape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp),
        color = colors.statusBar,
        border = uiBorderStroke(1.dp, colors.divider),
        shadowElevation = surfaceElevation(8.dp)
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
        // 设计稿顶部是紧凑的 AI / 模型 / 操作行，聊天区从章节胶囊下方开始。
        val headerMaxHeight = (maxHeight * 0.3f).coerceAtMost(176.dp)
        val footerMaxHeight = maxHeight * 0.5f
        val expandedPanelMaxHeight = (maxHeight * 0.42f).coerceAtMost(300.dp)
        Column(Modifier.fillMaxSize().background(colors.statusBar)) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = headerMaxHeight)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Box(
                        Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(appColors.accentSoft),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("AI", color = colors.accent, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(Modifier.weight(1f)) {
                        ModelSelectorChip(
                            models = models,
                            providers = providers,
                            activeId = activeModelId,
                            maxLabelWidth = 112.dp,
                            onSelect = { vm.setModel(it) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    ReferenceAssistantIconButton(
                        icon = Icons.Filled.Visibility,
                        contentDescription = "预览",
                        tint = colors.text,
                        onClick = {
                            focusManager.clearFocus()
                            keyboard?.hide()
                            onPreview()
                        }
                    )
                    ReferenceAssistantIconButton(
                        icon = Icons.Filled.Add,
                        contentDescription = "新开对话",
                        tint = colors.text,
                        onClick = {
                            focusManager.clearFocus()
                            keyboard?.hide()
                            openPanel = null
                            manifestState = 0
                            vm.newSession()
                        }
                    )
                    ReferenceAssistantIconButton(
                        icon = Icons.Filled.Close,
                        contentDescription = "关闭",
                        tint = appColors.onAccent,
                        filled = true,
                        onClick = onDismiss
                    )
                }
                val currentChapterTitle = chapters.firstOrNull { it.id == chapterId }?.title.orEmpty()
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        Modifier
                            .widthIn(max = 245.dp)
                            .height(31.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(colors.page)
                            .uiBorder(1.dp, colors.divider, RoundedCornerShape(18.dp))
                            .combinedClickable(
                                onClick = { renamingChapterId = chapterId },
                                onLongClickLabel = "修改章节名",
                                onLongClick = { renamingChapterId = chapterId }
                            )
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.MenuBook,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = colors.secondary
                        )
                        Text(
                            "当前章节：${currentChapterTitle.ifBlank { "未命名章节" }}",
                            modifier = Modifier.weight(1f),
                            color = colors.text,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(Icons.Filled.Edit, contentDescription = "修改章节名", modifier = Modifier.size(14.dp), tint = colors.secondary)
                    }
                    Spacer(Modifier.weight(1f))
                    ChapterSwitchArrow(
                        icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        desc = "上一章",
                        onClick = onPrevChapter
                    )
                    Spacer(Modifier.width(8.dp))
                    ChapterSwitchArrow(
                        icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        desc = "下一章",
                        onClick = onNextChapter
                    )
                }
            }

            val entries = remember(messages) { buildChatEntries(messages) }
            // 侧边栏按「所属章节」分组收起：未绑定章节的对话同样按「一轮对话」成块。
            val chapterGroups = remember(entries) { buildChapterGroups(entries) }
            val listState = rememberLazyListState()
            RevealPendingReply(chapterGroups, expandedGroups, listState, vm, pendingReplyTo, streamingContent.isNotEmpty())
            // 焦点分组：优先「当前绑定章节」对应的对话（打开抽屉即滚到它），否则取最后一组；
            // 展开状态不再由焦点决定 —— 默认全部收起，只沿用用户上次手动展开的分组
            val focusGroup = chapterGroups.lastOrNull { it.chapterId == chapterId }
                ?: chapterGroups.lastOrNull()
            val focusIndex = chapterGroups.indexOf(focusGroup)
            val focusIsBound = (focusGroup?.chapterId ?: 0L) > 0
            // 打开抽屉 / 切换章节时定位一次：绑定章节则滚到该章节对话处，否则滚到最后一条对话的末端；
            // 用户发起新一轮对话（pendingReplyTo 出现）时贴底跟随，让流式输出始终可见。
            // 回答落库不改动「用户消息」条数，本效果不会再跑，生成结束不会把视图拉回末尾，
            // 用户停在哪里就保持在哪里。
            val userEntryCount = entries.count { it is ChatEntry.User }
            var positionedChapterId by remember { mutableStateOf<Long?>(null) }
            LaunchedEffect(chapterId, userEntryCount, pendingReplyTo) {
                if (entries.isEmpty()) return@LaunchedEffect
                snapshotFlow { listState.layoutInfo.totalItemsCount }.first { it > 0 }
                when {
                    positionedChapterId != chapterId -> {
                        if (pendingReplyTo > 0L || !focusIsBound || focusIndex < 0) listState.scrollToBottom()
                        else listState.scrollToItem(focusIndex)
                        positionedChapterId = chapterId
                    }
                    pendingReplyTo > 0L -> listState.scrollToBottom()
                }
            }
            // 流式增量到达时跟随：只有用户仍停在底部才向下补滚一次（单次滚动，不再来回跳），
            // 用户上滑阅读时停留位置保持不变
            val followSlop = with(LocalDensity.current) { 48.dp.toPx() }
            LaunchedEffect(pendingReplyTo, streamingContent.length, streamingReasoning.length) {
                if (pendingReplyTo > 0L) listState.followStreaming(followSlop)
            }
            if (entries.isNotEmpty()) FollowComposerIme(ui, listState)
            // 一条对话的渲染（侧边栏专属：回答可一键写入当前章节）
            val renderEntry: @Composable (ChatEntry) -> Unit = { entry ->
                ChatMessageItem(
                    entry = entry,
                    modelName = modelName,
                    sending = sending,
                    pendingReplyToId = pendingReplyTo,
                    streamingContent = streamingContent,
                    streamingReasoning = streamingReasoning,
                    ui = ui,
                    chapters = chapters,
                    outline = outline,
                    volumeSummaryLabels = activeVolumeSummaries.associate { s ->
                        s.id to "${volumes.firstOrNull { it.id == s.volumeId }?.title ?: "分卷"} · 整卷梗概"
                    },
                    previewFor = { vm.previewFor(it) },
                    onEditUser = { vm.beginEditUserMessage(it) },
                    onRegenerate = { vm.regenerate(it, onGeneratedSummary) },
                    onCopy = { clipboard.setText(AnnotatedString(it)) },
                    onDelete = { vm.deleteMessage(it) },
                    onSwitchVariant = { uid, mid -> vm.switchVariant(uid, mid) },
                    onSetContentCollapsed = { id, collapsed -> vm.setContentCollapsed(id, collapsed) },
                    onViewLog = { logTarget = it },
                    onViewPrompt = { promptTarget = it },
                    onStop = { vm.stopCurrentWork() },
                    generationStage = generationStage,
                    bodyTextColor = appColors.text,
                    // 「重新生成」识别出生成轮次时，生成的梗概同样可一键写回本章
                    onWriteToChapter = onWriteToChapter,
                    // 「写入梗概」只对本章的回答生效，避免在别的章节的抽屉里误写到当前章节
                    onWriteSummary = { target -> if (target.chapterId == chapterId) onGeneratedSummary(target.content) }
                )
            }
            // 对话与选材面板共享剩余高度，底部操作区始终处于独立的有界容器内。
            Column(Modifier.weight(1f).fillMaxWidth().background(colors.statusBar)) {
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        ui.pendingDeleteId = null
                        // 点按别处：取消文本选中状态（重建所有 SelectionContainer）
                        ui.selectionReset++
                    }
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(chapterGroups.size, key = { chapterGroups[it].key }) { gi ->
                        val group = chapterGroups[gi]
                        // 默认全部收起，仅用户上次手动展开过的分组保持展开
                        val collapsed = group.key !in expandedGroups
                        val bound = groupBoundToChapter(group, chapters)
                        val title = groupTitle(group, chapters)
                        ChapterGroupCard(
                            title = title,
                            rounds = group.entries.size,
                            words = group.replyWords,
                            lastReply = group.lastReply(pendingReplyTo),
                            preview = groupPreview(group),
                            collapsed = collapsed,
                            // 当前收起时点击 → 展开；当前展开时点击 → 收起
                            onToggle = { vm.setChatGroupExpanded(group.key, collapsed) },
                            // 章节已删除时视为「解除映射」，长按改为改「本轮对话」名（只改消息，不同步书籍）
                            onLongPressTitle = if (bound) {
                                { renamingChapterId = group.chapterId }
                            } else {
                                { renamingRound = group.anchorMessageId() to title }
                            }
                        ) {
                            if (!collapsed) group.entries.forEach { renderEntry(it) }
                        }
                    }
                }

                // 工具条上方的冒泡提示：按阶段显示（生成梗概中 / 分析梗概中 / 记忆检索中 / 生成文本中）
                val busyText = when {
                    generationRunning -> generationStage ?: "生成中"
                    memorySearch == MemorySearchState.SEARCHING && memoryRetrieval -> "搜索中"
                    else -> null
                }
                // 选材卡片浮在对话上，圆角和边距外仍显示原来的消息。
                Column(Modifier.align(Alignment.BottomCenter), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (busyText != null) {
                        FloatingStatusBubble(
                            text = busyText,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                    }
                    if (openPanel == "context" || openPanel == "outline") {
                        Box(Modifier.fillMaxWidth().heightIn(max = expandedPanelMaxHeight)) {
                            when (openPanel) {
                                "context" -> ContextPicker(
                                    chapters = contextChapters,
                                    volumes = volumes,
                                    selected = selChapters,
                                    summarySelected = selSummary,
                                    contentSelected = selContent,
                                    activeVolumeSummaries = activeVolumeSummaries,
                                    selectedVolumeSummaryIds = selVolumeSummaries,
                                    onToggleVolumeSummaryAsset = { vm.toggleVolumeSummaryContext(it) },
                                    // 默认只展开当前章节所在的分卷
                                    focusVolumeId = chapters.firstOrNull { it.id == chapterId }?.volumeId,
                                    // 「全选」= 梗概与正文两列都全选
                                    allSelected = summaryAll && contentAll,
                                    summaryAll = summaryAll,
                                    contentAll = contentAll,
                                    volumeSummaryAll = activeVolumeSummaries.isNotEmpty() &&
                                        activeVolumeSummaries.all { it.id in selVolumeSummaries },
                                    onToggleAll = { vm.selectAllChapters() },
                                    onToggleSummary = { vm.selectAllSummary() },
                                    onToggleContent = { vm.selectAllContent() },
                                    onToggleVolumeSummaryAll = { vm.toggleAllVolumeSummaryAssets() },
                                    onToggleChapterSummary = { vm.toggleChapterSummary(it) },
                                    onToggleChapterContent = { vm.toggleChapterContent(it) },
                                    onToggleVolumeSummary = { vm.toggleVolumeSummary(it) },
                                    onToggleVolumeContent = { vm.toggleVolumeContent(it) }
                                )

                                "outline" -> {
                                    // 打开面板时重新读取大纲：书籍大纲页刚改过的「可更新 / 常驻化」标记要立即反映在这里
                                    LaunchedEffect(Unit) { vm.loadBookContext() }
                                    OutlinePicker(
                                        items = outline,
                                        selected = selOutline,
                                        onToggleAll = { vm.toggleOutlines(it) },
                                        onToggle = { vm.toggleOutline(it) },
                                        onToggleCategory = { vm.toggleOutlineCategory(it) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            GenerationDraftRecovery(vm)
            errorMsg?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }

            if (openPanel == "prompt") {
                Box(Modifier.fillMaxWidth().heightIn(max = expandedPanelMaxHeight)) {
                    QuickPromptPanel(
                        prompts = quickPrompts.items,
                        onSelect = { prompt ->
                            focusManager.clearFocus()
                            keyboard?.hide()
                            openPanel = null
                            vm.appendPrompt(prompt)
                        },
                        onDismiss = { openPanel = null },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        maxHeight = expandedPanelMaxHeight
                    )
                }
            }
            }

            HorizontalDivider(color = colors.divider)
            Column(
                Modifier.fillMaxWidth().heightIn(max = footerMaxHeight)
                    .background(appColors.surface)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 12.dp, end = 12.dp, top = 26.dp, bottom = 12.dp)
            ) {
            // 四个选择项等分当前宽度，避免窄屏时按钮被横向裁切。
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SelectorButton("上下文", openPanel == "context", modifier = Modifier.weight(1f)) {
                    openPanel = if (openPanel == "context") null else "context"
                    manifestState = 0
                }
                SelectorButton("大纲", openPanel == "outline", modifier = Modifier.weight(1f)) {
                    openPanel = if (openPanel == "outline") null else "outline"
                    manifestState = 0
                }
                SmallChip(
                    "长期记忆", memoryRetrieval, { vm.toggleMemoryRetrieval() },
                    enabled = memoryToolReady && memoryVectorizing == null,
                    modifier = Modifier.weight(1f)
                )
                SmallChip(
                    "文风样本", styleEnabled, { vm.toggleStyleEnabled() },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(18.dp))

            if (editingUserMsgId > 0L) {
                EditPromptBanner(
                    modifier = Modifier.padding(bottom = 10.dp),
                    onCancel = { vm.cancelEditUserMessage() }
                )
            }

            val manifestChapters = selChapters.map { id ->
                ManifestChapterRow(
                    title = chapters.firstOrNull { it.id == id }?.title ?: "（章节已删除）",
                    summary = summaryAll || id in selSummary,
                    content = contentAll || id in selContent
                )
            }
            val manifestOutline = selOutline.map { id ->
                outline.firstOrNull { it.id == id }
                    ?.let { "${outlineCategoryLabel(it.category)}·${it.title}" } ?: "（大纲已删除）"
            }
            val manifestVolumeSummaries = selVolumeSummaries.map { id ->
                activeVolumeSummaries.firstOrNull { it.id == id }
                    ?.let { s -> "${volumes.firstOrNull { it.id == s.volumeId }?.title ?: "分卷"} · 整卷梗概" }
                    ?: "（卷梗概已失效）"
            }
            val manifestCount = manifestChapters.size + manifestOutline.size + manifestVolumeSummaries.size

            // 输入框旁仅保留轻量清单入口，清单内容按需放入弹窗展示。
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ChatComposer(
                    value = input,
                    onValueChange = { vm.input.value = it },
                    placeholder = "说点什么吧……",
                    inputInteraction = ui.composerInteraction,
                    // 侧栏发送统一由底部操作栏提供，输入框内不重复显示发送图标。
                    showSend = false,
                    sendEnabled = !sending && input.isNotBlank(),
                    onSend = {
                        focusManager.clearFocus()
                        keyboard?.hide()
                        vm.send()
                    },
                    modifier = Modifier.weight(1f).uiBorder(
                        1.dp,
                        colors.divider,
                        RoundedCornerShape(10.dp)
                    ),
                    containerColor = appColors.page,
                    contentColor = colors.text,
                    placeholderColor = colors.secondary,
                    cursorColor = colors.accent
                )
                if (manifestCount > 0) {
                    Box(
                        Modifier
                            .padding(bottom = 5.dp)
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(appColors.accentSoft)
                            .clickable {
                                focusManager.clearFocus()
                                keyboard?.hide()
                                manifestState = if (manifestState == 0) 1 else 0
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.ReceiptLong,
                            contentDescription = "查看文件清单（${manifestCount}项）",
                            modifier = Modifier.size(19.dp),
                            tint = colors.accent
                        )
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            if (manifestState != 0 && manifestCount > 0) {
                ContextManifestDialog(
                    state = manifestState,
                    onStateChange = { manifestState = it },
                    chapterRows = manifestChapters,
                    outlineRows = manifestOutline,
                    volumeSummaryRows = manifestVolumeSummaries,
                    preview = { vm.contextPreview() },
                    onDismiss = { manifestState = 0 }
                )
            }

            // 四个常用动作等分工具栏宽度，窄屏也无需横向滚动。
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    GenerationOptionsMenu(
                        nonStreaming = generationNonStreaming,
                        antiTruncation = generationAntiTruncation,
                        onNonStreamingChange = vm::setGenerationNonStreaming,
                        onAntiTruncationChange = vm::setGenerationAntiTruncation,
                        tailEnabled = genContentTailEnabled,
                        tailParagraphs = genContentTailParagraphs,
                        onTailEnabledChange = vm::setGenContentTailEnabled,
                        onMoreClick = {
                            focusManager.clearFocus()
                            keyboard?.hide()
                            showGenerationPreferences = true
                        }
                    )
                }
                ChatQuickPromptAction(
                    modifier = Modifier.weight(1f),
                    sidebar = true,
                    pinned = quickPrompts.pinned,
                    expanded = openPanel == "prompt",
                    onExpandedChange = {
                        openPanel = if (it) "prompt" else null
                        manifestState = 0
                    },
                    onSend = { vm.send(overrideText = it.content) }
                )
                AssistantBarAction(
                    modifier = Modifier.weight(1f),
                    enabled = !generationRunning && !sending,
                    onClick = {
                        focusManager.clearFocus()
                        keyboard?.hide()
                        openPanel = null
                        manifestState = 0
                        vm.startGenerateSummary()
                    },
                    icon = SummarizeIcon,
                    contentDescription = "生成梗概",
                    label = "梗概"
                )
                AssistantBarAction(
                    modifier = Modifier.weight(1f),
                    enabled = !generationRunning && !sending,
                    onClick = {
                        focusManager.clearFocus()
                        keyboard?.hide()
                        openPanel = null
                        manifestState = 0
                        vm.startGenerateContent(onGeneratedSummary)
                    },
                    icon = Icons.Filled.EditNote,
                    contentDescription = "生成正文",
                    label = "正文"
                )
                AssistantBarAction(
                    modifier = Modifier.weight(1f),
                    primary = true,
                    enabled = !sending && input.isNotBlank(),
                    onClick = {
                        focusManager.clearFocus()
                        keyboard?.hide()
                        vm.send()
                    },
                    icon = Icons.AutoMirrored.Filled.Send,
                    iconSize = 13.dp,
                    contentDescription = "发送",
                    label = "发送"
                )
            }
            // 独立停止入口不挤压四个常用动作，也保留原有发送按钮及启用条件。
            if (generationRunning) {
                AssistantBarAction(
                    modifier = Modifier.fillMaxWidth(),
                    selected = true,
                    onClick = { vm.cancelGeneration() },
                    icon = Icons.Filled.Close,
                    contentDescription = "停止生成",
                    label = "停止生成"
                )
            }
            }
        }
        }
    }
    }

    if (showGenerationPreferences) {
        GenerationPreferencesDialog(onDismiss = { showGenerationPreferences = false })
    }

    // 本书从未向量化时勾选记忆检索：先问是否向量化全书，再决定是否勾选
    val panelContext = LocalContext.current
    // 开启「记忆检索是否限定范围」时，勾选记忆检索后先选择检索章节
    memoryScopePick?.let { pick ->
        MemoryScopePickerDialog(
            pick = pick,
            onDismiss = { vm.cancelMemoryScope() },
            onConfirm = { ids -> vm.confirmMemoryScope(ids) }
        )
    }
    if (memoryEmptyAsk) {
        EmptyVectorizeAskDialog(
            onDismiss = { vm.resolveEmptyVectorizeAsk(false) },
            onEnable = { vm.resolveEmptyVectorizeAsk(true) }
        )
    }
    // 记忆检索相关提示（如未选择书籍）
    LaunchedEffect(memoryToastMsg) {
        memoryToastMsg?.let {
            Toast.makeText(panelContext, it, Toast.LENGTH_SHORT).show()
            vm.clearMemoryToast()
        }
    }
    // 向量化进行中的轻提示（只以书籍为键，一轮只提示一次）
    LaunchedEffect(memoryVectorizing?.bookId) {
        memoryVectorizing?.let { p ->
            val where = listOf(p.volumeTitle, p.chapterTitle).filter { it.isNotBlank() }.joinToString(" ")
            Toast.makeText(
                panelContext,
                if (where.isBlank()) "正在向量化中…" else "正在向量化中：$where（${p.done}/${p.total}）",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    // 生成流程的选择型弹窗 + 生成提示（导航栏 AI 与侧边 AI 助手共用同一份实现）
    GenerationDialogHost(vm = vm, outline = outline)

    // 「查看日志」：分「预设 / 上下文 / 本轮」三部分回显本轮发送时的提示词（默认收起，逐层展开）
    logTarget?.let { msg ->
        PromptLogDialog(
            log = PromptLog.decode(msg.promptLog),
            promptTokens = msg.promptTokens,
            contextWindow = models.firstOrNull { it.id == activeModelId }?.contextWindow ?: 0,
            onClose = { logTarget = null }
        )
    }
    // 「查看本轮提示词」：回显本轮实际发送的完整提示词
    promptTarget?.let { msg ->
        PromptTextDialog(
            log = PromptLog.decode(msg.promptLog),
            onCopy = { clipboard.setText(AnnotatedString(it)) },
            onClose = { promptTarget = null }
        )
    }
    // 长按章节分组标题 → 修改章节名（保存后同步到书籍）
    renamingChapterId?.let { target ->
        ChapterRenameDialog(
            chapterId = target,
            chapters = chapters,
            onConfirm = {
                vm.renameChapter(target, it)
                // 同步编辑器本地标题缓冲，避免退出编辑页时把新名字覆盖回旧名字
                onChapterRenamed(target, it.trim())
                renamingChapterId = null
            },
            onDismiss = { renamingChapterId = null }
        )
    }
    // 长按「第X轮对话」分组标题 → 改本轮显示名（只改界面，不同步书籍）
    renamingRound?.let { (targetId, current) ->
        RoundRenameDialog(
            initialName = current,
            onConfirm = { vm.renameRound(targetId, it); renamingRound = null },
            onDismiss = { renamingRound = null }
        )
    }
}

/** 点击或长按当前章节后弹出的「修改章节名」弹窗：保存后写回书籍中的章节标题 */
@Composable
private fun ChapterRenameDialog(
    chapterId: Long,
    chapters: List<Chapter>,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember(chapterId) {
        mutableStateOf(chapters.firstOrNull { it.id == chapterId }?.title.orEmpty())
    }
    BookTitleRenameDialog(
        title = "修改章节名",
        text = title,
        onTextChange = { title = it },
        onDismiss = onDismiss,
        onConfirm = { onConfirm(title.trim()) },
        isVolume = false,
        confirmEnabled = title.isNotBlank()
    )
}

/**
 * 长按未绑定章节的「第X轮对话」分组标题后弹出的「修改本轮对话名称」弹窗。
 * 只改这条对话在界面的显示名，不会推送到书籍章节。
 */
@Composable
private fun RoundRenameDialog(
    initialName: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    val colors = bookDetailColors()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("修改本轮对话名称") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                modifier = Modifier.revealOnIme().fillMaxWidth().semantics { contentDescription = "本轮对话名称" },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.accent,
                    cursorColor = colors.accent
                )
            )
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onConfirm(name) }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

/** 底部选择按钮（仅保留文字，如 [上下文] [大纲]）；展开时高亮 */
@Composable
private fun SelectorButton(label: String, open: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = bookDetailColors()
    val shape = RoundedCornerShape(24.dp)
    Row(
        modifier.height(32.dp)
            .clip(shape)
            .background(if (open) appColors.accentSoft else colors.page)
            .border(1.dp, if (open) colors.accent.copy(alpha = 0.45f) else colors.divider.decorativeBorder(), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Text(
            label, fontSize = 10.sp, lineHeight = 13.sp, letterSpacing = 0.sp,
            color = if (open) colors.accent else colors.text,
            maxLines = 1, softWrap = false
        )
        Icon(
            if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
            null, Modifier.size(10.dp), tint = if (open) colors.accent else colors.secondary
        )
    }
}

/**
 * 「本章梗概」用的梗概图标：一页文稿 + 三行文字（右上角折角）。
 * 线稿矢量，跟随 Icon 的 tint 着色，生成设置页的「生成梗概」图标也复用它。
 */
internal val SummarizeIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "Summarize",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            // 页身：右上角留出折角
            moveTo(14.2f, 3.6f)
            horizontalLineTo(7.2f)
            curveTo(6.1f, 3.6f, 5.2f, 4.5f, 5.2f, 5.6f)
            verticalLineTo(18.4f)
            curveTo(5.2f, 19.5f, 6.1f, 20.4f, 7.2f, 20.4f)
            horizontalLineTo(16.8f)
            curveTo(17.9f, 20.4f, 18.8f, 19.5f, 18.8f, 18.4f)
            verticalLineTo(8.2f)
            close()
            // 折角
            moveTo(14.2f, 3.6f)
            verticalLineTo(7.3f)
            curveTo(14.2f, 7.8f, 14.6f, 8.2f, 15.1f, 8.2f)
            horizontalLineTo(18.8f)
            // 正文三行（末行短）
            moveTo(8.4f, 11.2f)
            horizontalLineTo(15.6f)
            moveTo(8.4f, 14.2f)
            horizontalLineTo(15.6f)
            moveTo(8.4f, 17.2f)
            horizontalLineTo(12.4f)
        }
    }.build()
}

/** 两个普通聊天入口共用手势；长按始终只打开原来的填词面板。 */
@Composable
internal fun ChatQuickPromptAction(
    pinned: Prompt?,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onSend: (Prompt) -> Unit,
    modifier: Modifier = Modifier,
    sidebar: Boolean = false
) {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    fun showPanel(show: Boolean) {
        focusManager.clearFocus()
        keyboard?.hide()
        onExpandedChange(show)
    }
    val onClick = {
        showPanel(pinned == null && !expanded)
        if (pinned != null) onSend(pinned)
    }
    val onLongClick = { showPanel(true) }
    val longClickLabel = "选择快捷提示词"
    val description = pinned?.let { "发送快捷提示词：${it.title}" }
    if (sidebar) {
        AssistantBarAction(
            modifier = modifier,
            selected = expanded || pinned != null,
            onClick = onClick,
            onLongClick = onLongClick,
            onLongClickLabel = longClickLabel,
            iconRes = R.drawable.ic_chat_shortcut,
            iconSize = 13.dp,
            contentDescription = description ?: "快捷提示词",
            label = if (pinned == null) "快捷" else "直发"
        )
    } else {
        ChatToolbarAction(
            iconRes = R.drawable.ic_chat_shortcut,
            description = description ?: "常用提示词",
            selected = expanded || pinned != null,
            badge = if (pinned == null) null else {
                { Icon(Icons.Filled.PushPin, null, Modifier.size(11.dp), tint = appColors.accent) }
            },
            onLongClickLabel = longClickLabel,
            onLongClick = onLongClick,
            onClick = onClick
        )
    }
}

/** 侧边 AI 抽屉底部操作行的一个动作：参考稿使用 36dp 高的横向胶囊按钮。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AssistantBarAction(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    enabled: Boolean = true,
    selected: Boolean = false,
    primary: Boolean = false,
    icon: ImageVector? = null,
    iconRes: Int? = null,
    iconSize: Dp = 14.dp,
    contentDescription: String? = null,
    label: String? = null
) {
    val colors = bookDetailColors()
    val tint = when {
        primary -> appColors.onAccent.copy(alpha = if (enabled) 1f else 0.7f)
        !enabled -> colors.secondary.copy(alpha = 0.4f)
        selected -> colors.accent
        else -> colors.text
    }
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = modifier
            .height(32.dp)
            .clip(shape)
            .background(
                when {
                    primary -> colors.accent.copy(alpha = if (enabled) 1f else 0.35f)
                    selected -> appColors.accentSoft
                    else -> colors.page
                }
            )
            .border(
                0.5.dp,
                when {
                    primary -> Color.Transparent
                    selected -> colors.accent.copy(alpha = 0.45f)
                    else -> colors.divider
                },
                shape
            )
            .combinedClickable(
                enabled = enabled, onClick = onClick,
                onLongClick = onLongClick, onLongClickLabel = onLongClickLabel
            )
            .padding(horizontal = if (label == null) 0.dp else 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (iconRes != null) {
            Icon(painterResource(iconRes), contentDescription = contentDescription, tint = tint, modifier = Modifier.size(iconSize))
        } else {
            icon?.let {
                Icon(it, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(iconSize))
            }
        }
        if (label != null) {
            Spacer(Modifier.width(2.dp))
            Text(label, color = tint, fontSize = 9.sp, maxLines = 1, softWrap = false)
        }
    }
}

/** 参考稿顶部的 36dp 方形操作按钮。 */
@Composable
private fun ReferenceAssistantIconButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    filled: Boolean = false,
    onClick: () -> Unit
) {
    val colors = bookDetailColors()
    val shape = RoundedCornerShape(10.dp)
    Box(
        Modifier
            .size(36.dp)
            .clip(shape)
            .background(if (filled) colors.accent else colors.page)
            .border(1.dp, if (filled) Color.Transparent else colors.divider.decorativeBorder(), shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = contentDescription, modifier = Modifier.size(17.dp), tint = tint)
    }
}

/** 侧边 AI 抽屉「当前章节」栏里的切章箭头（上一章 / 下一章） */
@Composable
private fun ChapterSwitchArrow(icon: ImageVector, desc: String, onClick: () -> Unit) {
    val colors = bookDetailColors()
    Box(
        Modifier
            .size(31.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(colors.page)
            .uiBorder(1.dp, colors.divider, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = desc, modifier = Modifier.size(18.dp), tint = colors.text)
    }
}

/** 侧栏开关按钮：点击后以颜色高亮选中状态。 */
@Composable
private fun SmallChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val colors = bookDetailColors()
    val shape = RoundedCornerShape(24.dp)
    Row(
        modifier.height(32.dp)
            .clip(shape)
            .background(if (selected) appColors.accentSoft else colors.page)
            .border(1.dp, if (selected) colors.accent.copy(alpha = 0.45f) else colors.divider.decorativeBorder(), shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Text(
            label, fontSize = 10.sp, lineHeight = 13.sp, letterSpacing = 0.sp,
            color = if (enabled && selected) colors.accent else colors.secondary.copy(alpha = if (enabled) 1f else 0.38f),
            maxLines = 1, softWrap = false
        )
    }
}

@Composable
private fun EmptyVectorizeAskDialog(
    onDismiss: () -> Unit,
    onEnable: () -> Unit
) {
    val shape = RoundedCornerShape(24.dp)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        CenteredDialogLayout(onDismissRequest = onDismiss) {
            Column(
                Modifier
                    .widthIn(max = 440.dp)
                    .fillMaxWidth()
                    .heightIn(max = maxHeight * 0.9f)
                    .padding(horizontal = 20.dp)
                    .clip(shape)
                    .background(appColors.overlay)
                    .border(1.dp, appColors.accentSoft, shape)
                    .dialogContentTouchShield()
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 16.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).background(appColors.accentSoft),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.MenuBook,
                            contentDescription = null,
                            tint = appColors.accent,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "当前书本没有向量化",
                            color = appColors.text,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text("开启记忆检索", color = appColors.muted, fontSize = 12.sp)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "关闭", tint = appColors.muted)
                    }
                }
                HorizontalDivider(color = appColors.divider)
                Column(
                    Modifier.weight(1f, fill = false).fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        "现在为全书建立向量索引吗？完成后即可使用记忆检索；如果开启了范围限定，接下来还可以选择检索章节。",
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                        color = appColors.text,
                        fontSize = 14.sp,
                        lineHeight = 21.sp
                    )
                    Text(
                        "暂不开启会取消本次记忆检索。",
                        modifier = Modifier.padding(start = 18.dp, end = 18.dp, bottom = 14.dp),
                        color = appColors.muted,
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )
                }
                HorizontalDivider(color = appColors.divider)
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(15.dp))
                            .background(appColors.surface)
                            .border(1.dp, appColors.accentSoft, RoundedCornerShape(15.dp))
                            .clickable(onClick = onDismiss)
                            .padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("暂不开启", color = appColors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(15.dp))
                            .background(appColors.accent)
                            .clickable(onClick = onEnable)
                            .padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("开启向量化", color = appColors.onAccent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

// ── 选择面板 / 弹窗配色（对齐四份设计稿：纸白底 + 淡紫点缀） ──

/** 设计稿里的圆角方形勾选框（淡紫填充 + 白色对勾） */
@Composable
private fun GenCheckbox(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    boxSize: Dp = 20.dp
) {
    val shape = RoundedCornerShape(boxSize / 4)
    Box(
        modifier
            .size(boxSize)
            .clip(shape)
            .background(if (checked) appColors.accent else appColors.surface)
            .border(1.6.dp, if (checked) appColors.accent else appColors.muted, shape)
            .clickable { onCheckedChange(!checked) },
        contentAlignment = Alignment.Center
    ) {
        if (checked) {
            Icon(
                Icons.Filled.Check,
                contentDescription = null,
                tint = appColors.onAccent,
                modifier = Modifier.size(boxSize * 0.6f)
            )
        }
    }
}

/** 设计稿里的药丸筛选标签：选中态淡紫底 + 紫色文字 */
@Composable
private fun GenPill(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier
            .clip(shape)
            .background(if (selected) appColors.accentSoft else appColors.surface)
            .border(1.dp, appColors.accentSoft, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(
            label,
            color = if (selected) appColors.accent else appColors.muted,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * 工具条上方的冒泡小弹窗：检索中 / 生成中等耗时过程的轻量提示。
 * 带阴影的药丸浮在对话区底部，避免挤占工具条宽度（尤其不再占用勾选框所在的那一行）。
 */
@Composable
private fun FloatingStatusBubble(text: String, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier
            .shadow(surfaceElevation(6.dp), shape)
            .clip(shape)
            .background(appColors.surface)
            .border(1.dp, appColors.accentSoft, shape)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(13.dp),
            strokeWidth = 2.dp,
            color = appColors.accent
        )
        Text(text, color = appColors.accent, fontSize = 13.sp, maxLines = 1, softWrap = false)
    }
}

/**
 * F7：卷梗概自动压缩的两个弹窗（来源询问 / 候选确认）+ 一次性提示。
 * 候选只有「确认使用」才写入当前选择；取消或重新压缩都不会加入请求上下文。
 */
@Composable
private fun VolumeSummaryDialogs(vm: AiChatViewModel) {
    val ask by vm.volumeSummaryAsk.collectAsState()
    val candidate by vm.volumeSummaryCandidate.collectAsState()
    val message by vm.volumeSummaryMessage.collectAsState()
    val context = LocalContext.current
    LaunchedEffect(message) {
        message?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            vm.clearVolumeSummaryMessage()
        }
    }
    ask?.let { pending ->
        AlertDialog(
            onDismissRequest = { vm.cancelVolumeSummaryAsk() },
            title = { Text("生成整卷梗概") },
            text = {
                Column {
                    Text(
                        "「${pending.volumeTitle}」尚未生成整卷梗概，请选择压缩依据：",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(8.dp))
                    listOf(CompressionSourceMode.SYNOPSIS, CompressionSourceMode.CONTENT)
                        .forEach { source ->
                            TextButton(
                                onClick = { vm.chooseVolumeSummarySource(pending.volumeId, source) }
                            ) {
                                Text(CompressionSourceMode.label(source))
                            }
                        }
                    Text(
                        "将按当前压缩设置后台执行，完成后需你确认才会加入上下文。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { vm.cancelVolumeSummaryAsk() }) { Text("取消") }
            }
        )
    }
    candidate?.let { pending ->
        var edited by remember(pending.summaryId) { mutableStateOf(pending.content) }
        AlertDialog(
            onDismissRequest = { vm.discardVolumeSummaryCandidate() },
            title = { Text("确认「${pending.volumeTitle}」整卷梗概") },
            text = {
                Column {
                    Text(
                        "确认后才会把该卷梗概加入本轮上下文；取消不会加入。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = edited,
                        onValueChange = { edited = it },
                        modifier = Modifier.revealOnIme().fillMaxWidth().heightIn(max = 220.dp)
                    )
                    TextButton(
                        onClick = {
                            vm.discardVolumeSummaryCandidate()
                            vm.manualCompressVolumeSummary(pending.volumeId)
                        }
                    ) { Text("重新压缩") }
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.confirmVolumeSummaryCandidate(edited) }) {
                    Text("确认使用")
                }
            },
            dismissButton = {
                TextButton(onClick = { vm.discardVolumeSummaryCandidate() }) { Text("取消") }
            }
        )
    }
}

/** 「梗概 / 正文」两列的固定宽度，保证分卷行与章节行左右对齐 */
private val ContextColumnWidth = 56.dp

@Composable
private fun Modifier.sidebarPickerCard(): Modifier {
    val shape = RoundedCornerShape(18.dp)
    return fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 6.dp)
        .clip(shape)
        .background(overlayColor(appColors.surface))
        .border(1.dp, appColors.accent.copy(alpha = 0.55f), shape)
        .dialogContentTouchShield()
        .padding(bottom = 14.dp)
}

/** 上下文选择（对齐设计稿）：全选 / 梗概 / 正文 + 分卷章节树（章节 / 梗概 / 正文 三列） */
@Composable
internal fun ContextPicker(
    chapters: List<Chapter>,
    volumes: List<Volume>,
    title: String = "选择上下文",
    selected: Set<Long>,
    summarySelected: Set<Long>,
    contentSelected: Set<Long>,
    /** 生效卷梗概（每卷最多一条） */
    activeVolumeSummaries: List<VolumeSummary>,
    /** 已确认选中的卷梗概版本 id，与章节材料彼此独立 */
    selectedVolumeSummaryIds: Set<Long>,
    onToggleVolumeSummaryAsset: (Long) -> Unit,
    /** 默认展开的分卷（当前章节所在卷），其余分卷默认收起 */
    focusVolumeId: Long?,
    allSelected: Boolean,
    summaryAll: Boolean,
    contentAll: Boolean,
    /** 所有已生成的整卷梗概是否已全部勾选 */
    volumeSummaryAll: Boolean,
    onToggleAll: () -> Unit,
    onToggleSummary: () -> Unit,
    onToggleContent: () -> Unit,
    onToggleVolumeSummaryAll: () -> Unit,
    onToggleChapterSummary: (Long) -> Unit,
    onToggleChapterContent: (Long) -> Unit,
    onToggleVolumeSummary: (Long) -> Unit,
    onToggleVolumeContent: (Long) -> Unit,
    /** 弹窗中由外层提供标题时隐藏内嵌标题栏 */
    showHeader: Boolean = true,
    /** 在独立弹窗中嵌入时使用外层卡片样式 */
    embedded: Boolean = false,
    modifier: Modifier = Modifier
) {
    // 各分卷的展开状态：默认只展开当前章节所在的分卷
    val expandedState = remember { mutableStateMapOf<Long, Boolean>() }
    val contentModifier = if (embedded) {
        Modifier.fillMaxWidth()
    } else {
        Modifier.sidebarPickerCard()
    }
    Column(contentModifier.then(modifier)) {
        if (showHeader) {
            // 头部：图标 + 标题 + 已选数量
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(appColors.accentSoft),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.Description,
                        contentDescription = null,
                        tint = appColors.accent,
                        modifier = Modifier.size(17.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(title, color = appColors.text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Text(
                    "已选 ${selectedVolumeSummaryIds.size} 卷 · ${selected.size} 章",
                    color = appColors.muted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    softWrap = false
                )
            }
            HorizontalDivider(color = appColors.divider)
        }
        // 弹窗版工具栏按参考稿使用方形选择控件；内嵌面板维持原有快捷标签样式。
        if (embedded) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 8.dp)
                    .height(52.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(appColors.surface)
                    .uiBorder(1.dp, appColors.divider, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GenCheckbox(checked = allSelected, onCheckedChange = { onToggleAll() }, boxSize = 17.dp)
                Spacer(Modifier.width(6.dp))
                Text("全选", color = appColors.text, fontSize = 11.sp)
                Spacer(Modifier.weight(1f))
                ContextQuickFilter("卷梗概", volumeSummaryAll, onToggleVolumeSummaryAll)
                Spacer(Modifier.width(6.dp))
                ContextQuickFilter("梗概", summaryAll, onToggleSummary)
                Spacer(Modifier.width(6.dp))
                ContextQuickFilter("正文", contentAll, onToggleContent)
            }
        } else {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GenPill("全选", allSelected) { onToggleAll() }
                GenPill("卷梗概", volumeSummaryAll) { onToggleVolumeSummaryAll() }
                GenPill("梗概", summaryAll) { onToggleSummary() }
                GenPill("正文", contentAll) { onToggleContent() }
            }
        }
        // 表格卡片：章节树与卷梗概 / 梗概 / 正文列按设计稿对齐。
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = if (embedded) 18.dp else 0.dp)
                .heightIn(max = if (embedded) 293.dp else 300.dp)
                .then(
                    if (embedded) Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(appColors.surface)
                        .uiBorder(1.dp, appColors.divider, RoundedCornerShape(10.dp))
                    else Modifier
                )
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(if (embedded) appColors.page else Color.Transparent)
                    .padding(start = 14.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("章节", color = appColors.muted, fontSize = 11.sp, modifier = Modifier.weight(1f))
                GenColumnLabel("卷梗概")
                GenColumnLabel("梗概")
                GenColumnLabel("正文")
            }
            if (embedded) HorizontalDivider(color = appColors.divider)
            Column(
                Modifier
                    .heightIn(max = if (embedded) 245.dp else 300.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                if (chapters.isEmpty()) {
                    Text("暂无可选章节", Modifier.padding(14.dp), color = appColors.muted, fontSize = 13.sp)
                }
                volumes.forEach { v ->
                    val list = chapters.filter { it.volumeId == v.id }
                    if (list.isNotEmpty()) {
                        val expanded = expandedState[v.id] ?: (v.id == focusVolumeId)
                        val activeSummary = activeVolumeSummaries.firstOrNull { it.volumeId == v.id }
                        GenVolumeRow(
                            label = v.title,
                            picked = list.count { it.id in selected },
                            total = list.size,
                            expanded = expanded,
                            onToggleExpand = { expandedState[v.id] = !expanded },
                            volumeSummarySelected =
                                activeSummary != null && activeSummary.id in selectedVolumeSummaryIds,
                            onToggleVolumeSummary = { onToggleVolumeSummaryAsset(v.id) },
                            summarySelected = list.all { it.id in summarySelected },
                            contentSelected = list.all { it.id in contentSelected },
                            onToggleSummary = { onToggleVolumeSummary(v.id) },
                            onToggleContent = { onToggleVolumeContent(v.id) },
                            compact = embedded
                        )
                        if (embedded) HorizontalDivider(color = appColors.divider)
                        if (expanded) {
                            list.forEach { ch ->
                                GenChapterRow(
                                    label = ch.title,
                                    summary = ch.id in summarySelected,
                                    content = ch.id in contentSelected,
                                    indented = true,
                                    onToggleSummary = { onToggleChapterSummary(ch.id) },
                                    onToggleContent = { onToggleChapterContent(ch.id) },
                                    compact = embedded
                                )
                                if (embedded) HorizontalDivider(color = appColors.divider)
                            }
                        }
                    }
                }
                chapters.filter { it.volumeId == null }.forEach { ch ->
                    GenChapterRow(
                        label = ch.title,
                        summary = ch.id in summarySelected,
                        content = ch.id in contentSelected,
                        indented = false,
                        onToggleSummary = { onToggleChapterSummary(ch.id) },
                        onToggleContent = { onToggleChapterContent(ch.id) },
                        compact = embedded
                    )
                    if (embedded) HorizontalDivider(color = appColors.divider)
                }
            }
        }
    }
}

/** 表头列名（固定宽度、居中） */
@Composable
private fun GenColumnLabel(text: String) {
    Box(Modifier.width(ContextColumnWidth), contentAlignment = Alignment.Center) {
        Text(text, color = appColors.muted, fontSize = 12.sp)
    }
}

/** 「梗概 / 正文」列的勾选框：固定宽度、居中，保证跨行对齐 */
@Composable
private fun GenColumnCheckbox(checked: Boolean, onToggle: () -> Unit) {
    Box(Modifier.width(ContextColumnWidth), contentAlignment = Alignment.Center) {
        GenCheckbox(checked = checked, onCheckedChange = { onToggle() })
    }
}

@Composable
private fun ContextQuickFilter(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier
            .height(28.dp)
            .widthIn(min = 37.dp)
            .clip(shape)
            .background(if (selected) appColors.accentSoft else appColors.surface)
            .border(1.dp, if (selected) appColors.accentSoft else appColors.divider.decorativeBorder(), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (selected) appColors.accent else appColors.muted,
            fontSize = 11.sp,
            maxLines = 1,
            softWrap = false
        )
    }
}

/** 上下文里的分卷行（对齐设计稿）：折叠箭头 + 名称 + 已选数 + 卷梗概 / 正文 / 梗概三列 */
@Composable
private fun GenVolumeRow(
    label: String,
    picked: Int,
    total: Int,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    volumeSummarySelected: Boolean,
    onToggleVolumeSummary: () -> Unit,
    summarySelected: Boolean,
    contentSelected: Boolean,
    onToggleSummary: () -> Unit,
    onToggleContent: () -> Unit,
    compact: Boolean = false
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (compact) appColors.page else appColors.accentSoft)
            .padding(
                start = if (compact) 2.dp else 4.dp,
                end = 12.dp,
                top = if (compact) 6.dp else 6.dp,
                bottom = if (compact) 6.dp else 6.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onToggleExpand, modifier = Modifier.size(if (compact) 20.dp else 26.dp)) {
            Icon(
                if (expanded) Icons.Filled.KeyboardArrowDown
                else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = if (expanded) "收起" else "展开",
                modifier = Modifier.size(18.dp),
                tint = appColors.muted
            )
        }
        Spacer(Modifier.width(4.dp))
        Text(
            label,
            color = appColors.text,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (!compact) {
            Spacer(Modifier.width(6.dp))
            Text("$picked/$total", color = appColors.muted, fontSize = 12.sp, maxLines = 1, softWrap = false)
        }
        GenColumnCheckbox(volumeSummarySelected, onToggleVolumeSummary)
        GenColumnCheckbox(summarySelected, onToggleSummary)
        GenColumnCheckbox(contentSelected, onToggleContent)
    }
}

/** 上下文里的章节行：章节名 + 空卷梗概列 + 正文 / 梗概两列（任一列勾选即自动纳入该章） */
@Composable
private fun GenChapterRow(
    label: String,
    summary: Boolean,
    content: Boolean,
    indented: Boolean,
    onToggleSummary: () -> Unit,
    onToggleContent: () -> Unit,
    compact: Boolean = false
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (compact) appColors.surface else Color.Transparent)
            .padding(
                start = if (indented) 22.dp else 12.dp,
                end = 12.dp,
                top = if (compact) 10.dp else 6.dp,
                bottom = if (compact) 10.dp else 6.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            color = appColors.text,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        // 与分卷行三列对齐：卷梗概只作用于分卷，章节行留空
        Spacer(Modifier.width(ContextColumnWidth))
        GenColumnCheckbox(summary, onToggleSummary)
        GenColumnCheckbox(content, onToggleContent)
    }
}

/** 大纲内容选择（对齐设计稿）：按分类（人设 / 世界观 / 故事大纲 / 灵感库 / 自定义标签）分组整组勾选 */
@Composable
internal fun OutlinePicker(
    items: List<OutlineItem>,
    selected: Set<Long>,
    onToggleAll: (Set<Long>) -> Unit,
    onToggle: (Long) -> Unit,
    onToggleCategory: (String) -> Unit
) {
    // 各分类（人设 / 世界观 / 故事大纲 / 灵感库 / 自定义标签）的收起状态（默认展开）
    val collapsed = remember { mutableStateMapOf<String, Boolean>() }
    // 常驻 / 普通大纲筛选：0=全部，1=常驻，2=普通
    var scopeFilter by remember { mutableIntStateOf(0) }
    val visible = items.filter {
        when (scopeFilter) {
            1 -> it.pinned
            2 -> !it.pinned
            else -> true
        }
    }
    val visibleIds = visible.map { it.id }.toSet()
    val visibleAllSelected = visibleIds.isNotEmpty() && visibleIds.all { it in selected }
    Column(Modifier.sidebarPickerCard()) {
        // 头部：图标 + 标题 + 已选数量
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(appColors.accentSoft),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.ReceiptLong,
                    contentDescription = null,
                    tint = appColors.accent,
                    modifier = Modifier.size(17.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Text("选择大纲", color = appColors.text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text(
                "已选 ${selected.size} 项",
                color = appColors.muted,
                fontSize = 12.sp,
                maxLines = 1,
                softWrap = false
            )
        }
        HorizontalDivider(color = appColors.divider)
        // 筛选：全选 / 全部大纲 / 常驻大纲 / 普通大纲
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GenPill("全选", visibleAllSelected) { onToggleAll(visibleIds) }
            GenPill("全部大纲", scopeFilter == 0) { scopeFilter = 0 }
            GenPill("常驻大纲", scopeFilter == 1) { scopeFilter = 1 }
            GenPill("普通大纲", scopeFilter == 2) { scopeFilter = 2 }
        }
        Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
            if (visible.isEmpty()) {
                Text("暂无可选大纲", Modifier.padding(14.dp), color = appColors.muted, fontSize = 13.sp)
            }
            visible.groupBy { it.category }.forEach { (category, list) ->
                val expanded = collapsed[category] != true
                GenGroupRow(
                    label = outlineCategoryLabel(category),
                    picked = list.count { it.id in selected },
                    total = list.size,
                    expanded = expanded,
                    onToggleExpand = { collapsed[category] = expanded },
                    onToggle = { onToggleCategory(category) }
                )
                if (expanded) {
                    list.forEach { item ->
                        GenEntryRow(
                            label = item.title,
                            selected = item.id in selected,
                            onToggle = { onToggle(item.id) }
                        )
                    }
                }
            }
        }
    }
}

/** 大纲分类分组行：折叠箭头 + 整组勾选 + 分类名 + 已选数 */
@Composable
private fun GenGroupRow(
    label: String,
    picked: Int,
    total: Int,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onToggle: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(appColors.accentSoft)
            .padding(start = 4.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onToggleExpand, modifier = Modifier.size(26.dp)) {
            Icon(
                if (expanded) Icons.Filled.KeyboardArrowDown
                else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = if (expanded) "收起" else "展开",
                modifier = Modifier.size(18.dp),
                tint = appColors.muted
            )
        }
        GenCheckbox(checked = total > 0 && picked == total, onCheckedChange = { onToggle() })
        Spacer(Modifier.width(10.dp))
        Text(
            label,
            color = appColors.text,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text("$picked/$total", color = appColors.muted, fontSize = 12.sp, maxLines = 1, softWrap = false)
    }
}

/** 大纲条目行：点击勾选（常驻化 / 可更新标记不在此处展示） */
@Composable
private fun GenEntryRow(
    label: String,
    selected: Boolean,
    onToggle: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(start = 40.dp, end = 12.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GenCheckbox(checked = selected, onCheckedChange = { onToggle() })
        Spacer(Modifier.width(10.dp))
        Text(
            label,
            color = appColors.text,
            fontSize = 14.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

/** 顶栏操作按钮，与模型框使用相同的圆角、边框和底色。 */
@Composable
private fun ChatHeaderAction(
    iconRes: Int,
    description: String,
    iconSize: Dp = 16.dp,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        Modifier
            .size(36.dp)
            .clip(shape)
            .background(appColors.surface)
            .uiBorder(1.dp, appColors.divider, shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painterResource(iconRes),
            contentDescription = description,
            modifier = Modifier.size(iconSize),
            tint = appColors.text
        )
    }
}

/** 书籍 / 章节 / 大纲入口：圆角胶囊，选择数量单独显示在右侧。 */
@Composable
private fun ChatContextPill(
    label: String,
    modifier: Modifier = Modifier,
    iconRes: Int? = null,
    count: Int? = null,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val foreground = if (enabled) appColors.text else appColors.muted
    val shape = RoundedCornerShape(20.dp)
    Surface(
        modifier = modifier
            .height(31.dp)
            .clip(shape)
            .clickable(enabled = enabled, onClick = onClick),
        shape = shape,
        color = appColors.surface,
        border = uiBorderStroke(1.dp, appColors.divider)
    ) {
        Row(
            Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                Modifier
                    .weight(1f)
                    .padding(start = if (iconRes != null) 13.dp else 12.dp, end = if (count != null) 6.dp else 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (count != null) 4.dp else 7.dp)
            ) {
                iconRes?.let {
                    Icon(
                        painterResource(it),
                        contentDescription = null,
                        modifier = Modifier.size(11.dp),
                        tint = appColors.muted
                    )
                }
                Text(
                    label,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = foreground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    painterResource(R.drawable.ic_chat_dropdown),
                    contentDescription = null,
                    modifier = Modifier.size(width = 5.dp, height = 4.dp),
                    tint = foreground
                )
            }
            if (count != null) {
                Spacer(Modifier.width(1.dp).height(29.dp).background(appColors.divider))
                Box(Modifier.width(26.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .size(16.dp)
                            .background(appColors.accentSoft, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            count.toString(),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = appColors.accent,
                            lineHeight = 13.sp,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/** 对话列表中的一项：用户消息（含其回答的多个版本）或独立的助手消息 */
private sealed interface ChatEntry {
    val activeReply: ChatMessage?

    data class User(
        val msg: ChatMessage,
        val variants: List<ChatMessage>,
        val activeIndex: Int
    ) : ChatEntry {
        override val activeReply get() = variants.getOrNull(activeIndex)
    }

    data class Assistant(val msg: ChatMessage, val replyToUserId: Long) : ChatEntry {
        override val activeReply get() = msg
    }
}

/**
 * 滚动到列表最底部（最后一条消息的末尾）。
 * 直接 scrollToItem(最后一条) 只会把最后一条顶到视口顶部，长回答时看到的是它的开头而非结尾，
 * 这里再往上滚满，落到真正的底部。
 */
private suspend fun LazyListState.scrollToBottom() {
    val last = layoutInfo.totalItemsCount - 1
    if (last < 0) return
    scrollToItem(last)
    // 用足够大但有限的像素值：Float.MAX_VALUE 参与内部累加会溢出成 Infinity/NaN，反而滚不到底部
    scrollBy(100_000f)
}

/**
 * 流式输出时的「贴底跟随」：只滚动一次，且只有用户本来看向底部时才生效。
 * - 不再先 scrollToItem(最后一条) 再滚到底：那是两次滚动，逐字刷新时视角会在
 *   「条目顶部 / 列表底部」之间来回跳，表现为对话窗口一直抖动；
 * - 用户上滑离开底部（距底部超过 [slopPx]）后不再拉回，停留位置保持不变。
 */
private suspend fun LazyListState.followStreaming(slopPx: Float) {
    val info = layoutInfo
    val last = info.visibleItemsInfo.lastOrNull() ?: return
    if (last.index != info.totalItemsCount - 1) return
    // 还能向下滚动的距离（含列表尾部内边距）；用户停在底部时该值很小
    val gapPx = (last.offset + last.size - info.viewportEndOffset).toFloat()
    if (gapPx <= slopPx) scrollBy(100_000f)
}

/** 把扁平的消息列表折叠成「用户消息 + 其回答版本」的展示列表 */
private fun buildChatEntries(messages: List<ChatMessage>): List<ChatEntry> {
    val variants = messages
        .filter { it.role == ChatRole.ASSISTANT && it.replyToId != 0L }
        .groupBy { it.replyToId }
    val entries = mutableListOf<ChatEntry>()
    var lastUserId = 0L
    messages.forEach { m ->
        when {
            m.role == ChatRole.USER -> {
                lastUserId = m.id
                val vs = variants[m.id].orEmpty().sortedBy { it.variantIndex }
                val idx = vs.indexOfFirst { it.active }.let { if (it < 0) 0 else it }
                entries += ChatEntry.User(m, vs, idx)
            }
            m.role == ChatRole.ASSISTANT && m.replyToId == 0L ->
                entries += ChatEntry.Assistant(m, lastUserId)
            // 其它助手消息作为某个用户消息的版本随该用户消息一起展示
        }
    }
    return entries
}

/**
 * 生成流程的选择型弹窗 + 生成提示（导航栏 AI 与侧边 AI 助手共用）。
 * 收集阶段的每个决策（限定梗概范围 / 记忆范围 / 梗概失败 / 纯提示）都在这里弹完，
 * 任一取消（含点遮罩 / 返回键）即终止整个流程。两个界面都必须渲染它：
 * 少一处，那里的「重新生成」遇到弹窗就会永远停在收集阶段。
 */
@Composable
private fun GenerationDialogHost(
    vm: AiChatViewModel,
    outline: List<OutlineItem>
) {
    val memoryAsk by vm.pendingMemoryAsk.collectAsState()
    // A3 关闭时：正文有更新，发送前询问是否向量化到最新章节
    memoryAsk?.let {
        AlertDialog(
            onDismissRequest = { vm.resolveMemoryAsk(false) },
            title = { Text("正文有更新") },
            text = {
                Text(
                    "本书正文比已向量化的进度更新，是否向量化到最新章节？\n\n" +
                        "选「是」：先续跑向量化，再用最新进度检索参考资料；\n" +
                        "选「否」：只用之前已向量化的进度检索。\n\n" +
                        "检索结果只作为本轮临时参考资料，不写入会话前缀、不在对话中显示。"
                )
            },
            confirmButton = { TextButton(onClick = { vm.resolveMemoryAsk(true) }) { Text("是") } },
            dismissButton = { TextButton(onClick = { vm.resolveMemoryAsk(false) }) { Text("否") } }
        )
    }
    val dialog by vm.generationDialog.collectAsState()
    // 生成相关提示（超上限已截断 / 略短 / 失败 / 正在生成中 等）
    val message by vm.generationMessage.collectAsState()
    val context = LocalContext.current
    LaunchedEffect(message) {
        message?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            vm.clearGenerationMessage()
        }
    }
    when (val d = dialog) {
        GenerationDialog.PickSummaryOutlines -> {
            var picked by remember { mutableStateOf(emptySet<Long>()) }
            OutlinePickerDialog(
                items = outline,
                selected = picked,
                onToggle = { id -> picked = if (id in picked) picked - id else picked + id },
                onToggleAll = { ids -> picked = if (ids.all { it in picked }) picked - ids else picked + ids },
                onDismiss = { vm.cancelGeneration() },
                confirmText = "确定",
                onConfirm = { vm.confirmSummaryOutlines(picked.toList()) },
                showCancel = true
            )
        }

        is GenerationDialog.PickMemoryScope -> MemoryScopePickerDialog(
            pick = d.pick,
            onDismiss = { vm.cancelGeneration() },
            onConfirm = { ids -> vm.confirmGenerationMemoryScope(ids) }
        )

        // 编辑 / 重新生成：是否重新做记忆检索与文风抽样
        is GenerationDialog.AskRefreshRetrieval -> AlertDialog(
            onDismissRequest = { vm.resolveRefreshRetrieval(RefreshRetrievalChoice.CANCEL) },
            title = { Text("是否重新检索") },
            text = {
                Column {
                    Text("这是对已有轮次的编辑 / 重新生成，上一轮已经注入过以下内容：")
                    Spacer(Modifier.height(6.dp))
                    if (d.memory) Text("· 记忆检索：从本书正文召回的参考片段")
                    if (d.style) Text("· 文风样本：用于模仿表达方式的样本片段")
                    Spacer(Modifier.height(6.dp))
                    Text("重新检索会重新执行上面各项；沿用上次则完全使用上一轮的内容，不再重新检索与抽样。")
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.resolveRefreshRetrieval(RefreshRetrievalChoice.REFRESH) }) {
                    Text("重新检索")
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { vm.resolveRefreshRetrieval(RefreshRetrievalChoice.REUSE) }) {
                        Text("沿用上次")
                    }
                    TextButton(onClick = { vm.resolveRefreshRetrieval(RefreshRetrievalChoice.CANCEL) }) {
                        Text("取消")
                    }
                }
            }
        )

        is GenerationDialog.SummaryFailed -> AlertDialog(
            onDismissRequest = { vm.resolveSummaryFailed(SummaryFailureChoice.CANCEL) },
            title = { Text("梗概生成失败") },
            text = {
                Text(
                    if (d.hasExisting) {
                        "本章梗概未能生成。可以重试，或直接使用本章已有的梗概继续生成正文。"
                    } else {
                        "本章梗概未能生成，且本章暂无可用梗概。请重试，或取消本次生成。"
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = { vm.resolveSummaryFailed(SummaryFailureChoice.RETRY) }) { Text("重试梗概") }
            },
            dismissButton = {
                Row {
                    if (d.hasExisting) {
                        TextButton(onClick = {
                            vm.resolveSummaryFailed(SummaryFailureChoice.USE_EXISTING)
                        }) { Text("使用已有梗概") }
                    }
                    TextButton(onClick = { vm.resolveSummaryFailed(SummaryFailureChoice.CANCEL) }) { Text("取消") }
                }
            }
        )

        is GenerationDialog.Notice -> AlertDialog(
            onDismissRequest = { vm.cancelGeneration() },
            title = { Text("无法生成") },
            text = { Text(d.text, modifier = Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton(onClick = { vm.cancelGeneration() }) { Text("确定") } }
        )

        null -> Unit
    }
}

/** 对话展示项所属的消息 id（用于生成稳定分组键） */
private fun messageIdOf(entry: ChatEntry): Long = when (entry) {
    is ChatEntry.User -> entry.msg.id
    is ChatEntry.Assistant -> entry.msg.id
}

/** 对话展示项发生时所在的章节 id（0 表示未绑定章节） */
private fun chapterIdOf(entry: ChatEntry): Long = when (entry) {
    is ChatEntry.User -> entry.msg.chapterId
    is ChatEntry.Assistant -> entry.msg.chapterId
}

/** 对话展示项上记录的自定义轮次名（仅未绑定章节的对话会用到） */
private fun roundNameOf(entry: ChatEntry): String = when (entry) {
    is ChatEntry.User -> entry.msg.roundName
    is ChatEntry.Assistant -> entry.msg.roundName
}

/**
 * 对话列表分组后的一个块。[chapterId] 为 0 表示未绑定章节，此时每一轮对话各自成组。
 * [key] 是折叠状态用的稳定键，可保证同章节反复出现时也不重复（取首条消息 id）。
 */
private class ChatChapterGroup(
    val chapterId: Long,
    val entries: List<ChatEntry>,
    val key: String,
    /** 未绑定章节时：本轮序号（从 1 开始）；绑定章节时为 0 */
    val roundIndex: Int = 0
) {
    val replyWords get() = entries.sumOf { it.activeReply?.content?.length ?: 0 }

    // 末轮尚未回答或正在重新生成时，不借用上一轮或旧版本的用量。
    fun lastReply(pendingReplyTo: Long): ChatMessage? {
        val last = entries.last()
        if (last is ChatEntry.User && last.msg.id == pendingReplyTo) return null
        return last.activeReply
    }
}

/**
 * 把展示项分组：
 * - 绑定章节的对话：同一章节内连续的一问一答归入同一组（章节变化即开新组）；
 * - 未绑定章节（chapterId = 0）的对话：每一轮（一问一答）各自成组，供「第X轮对话」成块收起。
 */
private fun buildChapterGroups(entries: List<ChatEntry>): List<ChatChapterGroup> {
    val groups = mutableListOf<ChatChapterGroup>()
    var roundIndex = 0
    entries.forEach { e ->
        val id = chapterIdOf(e)
        if (id > 0) {
            val last = groups.lastOrNull()
            if (last != null && last.chapterId == id) {
                groups[groups.lastIndex] =
                    ChatChapterGroup(id, last.entries + e, last.key)
            } else {
                groups += ChatChapterGroup(id, listOf(e), "c:$id:${messageIdOf(e)}")
            }
        } else {
            roundIndex += 1
            groups += ChatChapterGroup(0, listOf(e), "r:${messageIdOf(e)}", roundIndex)
        }
    }
    return groups
}

/** 等待 Room 提供本轮所在分组。每轮只展开一次，后续增量和落库刷新保留用户的手动收起。 */
@Composable
private fun RevealPendingReply(
    groups: List<ChatChapterGroup>,
    expandedGroups: Set<String>,
    listState: LazyListState,
    vm: AiChatViewModel,
    pendingReplyTo: Long,
    hasStreamingText: Boolean
) {
    val userId = vm.replyToReveal.collectAsState().value
    var awaitingText by remember(vm) { mutableStateOf(0L) }
    if (userId > 0L) {
        LaunchedEffect(vm, userId, groups) {
            val group = groups.firstOrNull { group ->
                group.entries.any { it is ChatEntry.User && it.msg.id == userId }
            } ?: return@LaunchedEffect
            vm.revealReplyGroup(userId, group.key)
            awaitingText = userId
        }
    }
    // 展开前贴底只会滚到折叠标题。等最新一轮首段正文完成布局，再补滚一次。
    // 用户开始拖动就放弃这次定位，后续增量仍由 followStreaming 判断是否贴底。
    if (awaitingText <= 0L) return
    val lastGroup = groups.lastOrNull() ?: return
    val last = lastGroup.entries.lastOrNull() as? ChatEntry.User ?: return
    if (last.msg.id != awaitingText) return
    LaunchedEffect(listState, awaitingText) {
        listState.interactionSource.interactions.first { it is DragInteraction.Start }
        awaitingText = 0L
    }
    val ready = if (pendingReplyTo == awaitingText) hasStreamingText else last.activeReply != null
    if (ready && lastGroup.key in expandedGroups) {
        LaunchedEffect(listState, awaitingText) {
            withFrameNanos { }
            if (awaitingText > 0L && !listState.isScrollInProgress) listState.scrollBy(100_000f)
            awaitingText = 0L
        }
    }
}

/** 未绑定章节分组的标题：优先用自定义轮次名，否则按序号显示「第X轮对话」 */
private fun ChatChapterGroup.roundTitle(): String =
    roundNameOf(entries.first()).ifBlank { "第${roundIndex}轮对话" }

/** 未绑定章节分组的长按改名目标（该组首条消息的 id） */
private fun ChatChapterGroup.anchorMessageId(): Long = messageIdOf(entries.first())

/**
 * 分组抬头：绑定且章节仍存在的显示章节名；绑定章节已被删除的视为「解除映射」，
 * 改显示该组自定义名（无则回落「（章节已删除）」）；未绑定章节的显示「第X轮对话」。
 */
private fun groupTitle(group: ChatChapterGroup, chapters: List<Chapter>): String {
    val chapter = chapters.firstOrNull { it.id == group.chapterId }
    return when {
        group.chapterId > 0 && chapter != null -> chapter.title
        group.chapterId > 0 ->
            roundNameOf(group.entries.first()).ifBlank { "（章节已删除）" }
        else -> group.roundTitle()
    }
}

/** 该分组是否仍「绑定」在现存章节上：为真时抬头改名同步书籍章节，否则只改本轮对话名 */
private fun groupBoundToChapter(group: ChatChapterGroup, chapters: List<Chapter>): Boolean =
    group.chapterId > 0 && chapters.any { it.id == group.chapterId }

/** 分组预览：收起时展示本组首条内容摘要（单行省略），让折叠态也能看出这轮聊了什么 */
private fun groupPreview(group: ChatChapterGroup): String {
    val text = when (val first = group.entries.firstOrNull()) {
        is ChatEntry.User -> first.msg.content
        is ChatEntry.Assistant -> first.msg.content
        else -> ""
    }
    return text.replace('\n', ' ').trim()
}

/**
 * 章节会话卡片：白底描边外壳，头部统计、收起预览与展开内容共用相同的左右边距。
 * 背景、描边和阴影直接绘制，避免长章节整体裁剪产生超大图层，导致底部收起入口失效。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ChapterGroupCard(
    title: String,
    rounds: Int,
    words: Int,
    preview: String,
    collapsed: Boolean,
    onToggle: () -> Unit,
    onLongPressTitle: (() -> Unit)? = null,
    lastReply: ChatMessage? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val background = if (dark && !appColors.frosted) MaterialTheme.colorScheme.surface else appColors.surface
    val border = if (dark && !appColors.frosted) MaterialTheme.colorScheme.outlineVariant else appColors.rim
    val muted = if (dark) MaterialTheme.colorScheme.onSurfaceVariant else appColors.muted
    val shape = RoundedCornerShape(15.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                val radius = CornerRadius(15.dp.toPx())
                drawRoundRect(
                    color = Color.Black.copy(alpha = 0.04f),
                    topLeft = Offset(0f, 4.dp.toPx()),
                    size = size,
                    cornerRadius = radius
                )
                drawRoundRect(
                    color = Color.Black.copy(alpha = 0.04f),
                    topLeft = Offset(0f, 2.dp.toPx()),
                    size = size,
                    cornerRadius = radius
                )
            }
            .frostedBackdrop(15.dp)
            .background(background, shape)
            .uiBorder(1.dp, border, shape)
            .padding(horizontal = 14.dp)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClickLabel = if (collapsed) "展开会话" else "收起会话",
                    onLongClickLabel = if (onLongPressTitle != null) "重命名" else null,
                    onClick = onToggle,
                    onLongClick = onLongPressTitle
                )
                .padding(start = 2.dp, end = 6.dp, top = 12.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                Modifier.weight(1f).padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    title,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Normal,
                    color = if (dark) MaterialTheme.colorScheme.onSurface else appColors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "共${rounds}条对话·约${words}字",
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                Modifier
                    .size(20.dp)
                    .background(background, RoundedCornerShape(5.dp))
                    .uiBorder(1.dp, border, RoundedCornerShape(5.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (collapsed) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = if (collapsed) "展开会话" else "收起会话",
                    modifier = Modifier.size(14.dp),
                    tint = muted
                )
            }
        }
        HorizontalDivider(color = border)
        if (collapsed) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clickable(onClickLabel = "展开会话", onClick = onToggle)
                    .padding(start = 2.dp, end = 2.dp, top = 5.dp, bottom = 10.dp)
            ) {
                Text(
                    preview,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (lastReply != null) {
                    CollapsedUsageLine(lastReply.collapsedUsageLabels(), showLastRound = rounds > 1)
                }
            }
        } else {
            Column(
                Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content
            )
            HorizontalDivider(color = border)
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(32.dp)
                    .clickable(onClickLabel = "收起会话", onClick = onToggle),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painterResource(R.drawable.ic_chat_collapse_paw),
                    contentDescription = "收起会话",
                    modifier = Modifier.size(16.dp),
                    tint = muted
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** 日志弹窗中的纯文本节点：保留默认收起，并支持长按选择正文。 */
@Composable
private fun LogTextNode(title: String, text: String) {
    LogNode(title) {
        PromptDetailText(text.ifBlank { "（空）" })
    }
}

/**
 * 历史梗概 / 历史正文按章节拆成「第N章梗概 / 第N章正文」节点。
 * 日志块以「【章节】标题」开头、章与章之间以空行分隔，但梗概 / 正文内部也可能自带空行，
 * 因此按行扫描章节抬头切分，而不是按空行切分；找不到章节抬头时整体作为一个节点。
 */
private fun splitHistoryChapterNodes(text: String, label: String): List<Pair<String, String>> {
    val nodes = mutableListOf<Pair<String, String>>()
    var chapter: String? = null
    val body = StringBuilder()
    fun flush() {
        val title = chapter ?: return
        nodes += title to body.toString().trim()
        body.clear()
    }
    text.lineSequence().forEach { line ->
        if (line.startsWith("【章节】")) {
            flush()
            chapter = line.removePrefix("【章节】").trim().ifBlank { "未命名章节" }
        } else if (chapter != null) {
            body.appendLine(line)
        }
    }
    flush()
    return if (nodes.isEmpty()) {
        listOf("历史$label" to text.trim())
    } else {
        nodes.map { (title, content) -> "${title}$label" to content }
    }
}

/**
 * 「查看日志」弹窗（标题「提交日志」）：按「预设日志 → 上下文日志 → 本轮提示词日志」
 * 三层回显本轮发送时的提示词，所有节点默认收起、逐层展开。
 */
@Composable
private fun PromptLogDialog(
    log: PromptLog?,
    promptTokens: Int,
    contextWindow: Int,
    onClose: () -> Unit
) {
    PromptDetailDialog(
        title = "提交日志",
        subtitle = "查看本轮提交内容，点击条目逐层展开",
        icon = Icons.Filled.ReceiptLong,
        onDismiss = onClose
    ) {
        PromptContextUsage(promptTokens, contextWindow)
        if (log == null) {
            PromptDetailEmptyState("本轮没有记录提示词日志（旧消息或未发送成功）")
        } else {
            // 一、预设日志：会话建立时冻结、每轮复用
            LogSectionTitle("预设日志")
            LogTextNode("预设提示词", log.systemPrompt)
            LogTextNode("自定义前缀", log.customPrefix)
            LogNode("大纲内容") {
                if (log.outlines.isEmpty()) {
                    PromptDetailText("（未勾选大纲）")
                } else {
                    log.outlines.forEach { node ->
                        LogTextNode(node.title.ifBlank { "大纲条目" }, node.text)
                    }
                }
            }
            LogTextNode("上下文内容", log.context.ifBlank { "（未勾选章节梗概 / 正文）" })

            // 二、上下文日志：按实际注入顺序展示各章梗概、正文与历史对话
            LogSectionTitle("上下文日志")
            if (log.historySummary.isNotBlank()) {
                splitHistoryChapterNodes(log.historySummary, "梗概").forEach { (title, content) ->
                    LogTextNode(title, content)
                }
            }
            if (log.historyContent.isNotBlank()) {
                splitHistoryChapterNodes(log.historyContent, "正文").forEach { (title, content) ->
                    LogTextNode(title, content)
                }
            }
            if (log.historyDialogue.isNotBlank()) LogTextNode("历史对话", log.historyDialogue)
            if (log.historySummary.isBlank() &&
                log.historyContent.isBlank() &&
                log.historyDialogue.isBlank()
            ) {
                PromptDetailText("（无历史内容）")
            }

            // 三、本轮提示词日志：本轮新拼入的部分
            LogSectionTitle("本轮提示词日志")
            LogTextNode("本章梗概", log.summary)
            if (log.memory.isNotBlank()) LogTextNode("记忆检索参考资料", log.memory)
            if (log.autoOutline.isNotBlank()) LogTextNode("新增大纲参考资料", log.autoOutline)
            // 文风样本只在当轮请求中使用，这里仅回显本轮实际提交的内容
            if (log.styleSamples.isNotBlank()) LogTextNode("文风样本", log.styleSamples)
            if (log.tailContext.isNotBlank()) LogTextNode("尾部衔接", log.tailContext)
            LogTextNode("用户提示词部分", log.userPrompt)

            // 四、工具与响应日志：排查「工具没触发 / 工具写成正文」一类问题
            if (log.tools.isNotEmpty() || log.rawResponse.isNotBlank()) {
                LogSectionTitle("工具日志")
                if (log.tools.isNotEmpty()) {
                    LogTextNode("本轮工具", log.tools.joinToString("、"))
                }
                if (log.rawResponse.isNotBlank()) {
                    LogTextNode("原始响应摘要", log.rawResponse)
                }
            }
        }
    }
}

/** 「查看本轮提示词」弹窗：只回显本轮实际发送的完整提示词，可整段复制 */
@Composable
private fun PromptTextDialog(log: PromptLog?, onCopy: (String) -> Unit, onClose: () -> Unit) {
    val text = log?.fullPrompt.orEmpty()
    PromptDetailDialog(
        title = "本轮提示词",
        subtitle = if (text.isBlank()) "查看本轮实际发送的提示词" else "共 ${text.length} 字符 · 长按可选择文字",
        icon = Icons.Filled.Article,
        onDismiss = onClose,
        onCopy = if (text.isNotBlank()) ({ onCopy(text) }) else null
    ) {
        if (text.isBlank()) {
            PromptDetailEmptyState("本轮没有记录提示词（旧消息或未发送成功）")
        } else {
            key(text) {
                PromptDetailText(text)
            }
        }
    }
}

/** 对话项上的临时 UI 状态：待确认删除的消息、正在编辑的回答 */
@Stable
private class MessageUiState {
    var pendingDeleteId by mutableStateOf<Long?>(null)
    var editingReply by mutableStateOf<ReplyEdit?>(null)
    val composerInteraction = MutableInteractionSource()
    /**
     * 文本选择重置计数：点击消息区空白处时 +1，
     * 通过 key() 重建 SelectionContainer 来取消已选中的文本。
     */
    var selectionReset by mutableIntStateOf(0)
}

/** 只跟随提问框自己的键盘；回复编辑器打开或收起键盘时，保持正在阅读的轮次。 */
@Composable
private fun FollowComposerIme(ui: MessageUiState, listState: LazyListState) {
    val focused by ui.composerInteraction.collectIsFocusedAsState()
    if (!focused || ui.editingReply != null) return
    val imeBottomPx = WindowInsets.ime.getBottom(LocalDensity.current)
    LaunchedEffect(imeBottomPx) {
        if (imeBottomPx <= 0) return@LaunchedEffect
        // 抽屉在 BoxWithConstraints 测量期间重组，等本帧布局完成后再请求列表滚动。
        withFrameNanos { }
        listState.scrollToBottom()
    }
}

private data class ReplyEdit(val id: Long, val userMessageId: Long, val original: String)

/** 编辑器不挂在 LazyColumn 的条目上，键盘改变可视范围时也不会回收正在编辑的草稿。 */
@Composable
private fun ChatReplyEditor(ui: MessageUiState, vm: AiChatViewModel) {
    val reply = ui.editingReply ?: return
    var draft by remember(reply) { mutableStateOf(reply.original) }
    ReplyEditorDialog(
        value = draft,
        onValueChange = { draft = it },
        onDismiss = { ui.editingReply = null },
        onSave = {
            vm.updateMessage(reply.id, draft)
            ui.editingReply = null
        },
        onSaveAndSend = {
            vm.saveAndContinue(reply.id, draft, reply.userMessageId)
            ui.editingReply = null
        }
    )
}

/** 编辑历史提示词的状态卡片：沿用侧栏灰底描边、紫色图标与胶囊操作。 */
@Composable
private fun EditPromptBanner(modifier: Modifier = Modifier, onCancel: () -> Unit) {
    val colors = bookDetailColors()
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = colors.statusBar,
        border = uiBorderStroke(1.dp, colors.divider)
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(appColors.accentSoft),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.EditNote,
                    contentDescription = null,
                    modifier = Modifier.size(17.dp),
                    tint = colors.accent
                )
            }
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    "正在编辑历史提示词",
                    color = colors.text,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    "发送后将重新生成",
                    color = colors.secondary,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
            }
            Surface(
                onClick = onCancel,
                modifier = Modifier.widthIn(min = 48.dp),
                shape = RoundedCornerShape(24.dp),
                color = colors.page,
                contentColor = colors.accent,
                border = uiBorderStroke(1.dp, colors.divider)
            ) {
                Box(
                    Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "取消",
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

/** 聊天消息：用户为描边方框 + 操作行（含版本翻页），助手为纯文本 + 模型信息 */
@Composable
private fun ChatMessageItem(
    entry: ChatEntry,
    modelName: String,
    sending: Boolean,
    /** 正在生成回答的用户消息 id：命中时把该条的回答区就地换成“正在生成” */
    pendingReplyToId: Long,
    /** 正在流式生成的正文 / 思考内容（实时显示） */
    streamingContent: String,
    streamingReasoning: String,
    bodyTextColor: Color? = null,
    /** 生成正文的阶段提示；为空时回退成「正在生成」 */
    generationStage: String? = null,
    ui: MessageUiState,
    chapters: List<Chapter>,
    outline: List<OutlineItem>,
    /** 卷梗概 id → 展示名；历史消息里的旧版本失效时显示占位 */
    volumeSummaryLabels: Map<Long, String> = emptyMap(),
    previewFor: suspend (ContextSnapshot) -> String,
    onEditUser: (ChatMessage) -> Unit,
    onRegenerate: (Long) -> Unit,
    onCopy: (String) -> Unit,
    onDelete: (Long) -> Unit,
    onSwitchVariant: (Long, Long) -> Unit,
    /** 单条消息的展开 / 收起沿用消息表中的状态，分组或列表重建时不重置 */
    onSetContentCollapsed: (Long, Boolean) -> Unit,
    /** 「查看日志」：弹出本轮提示词日志（预设 / 上下文 / 本轮三部分） */
    onViewLog: (ChatMessage) -> Unit,
    /** 「查看本轮提示词」：弹出本轮实际发送的完整提示词 */
    onViewPrompt: (ChatMessage) -> Unit,
    onStop: () -> Unit,
    /** 侧边栏 AI 助手专属：把这条回答的正文写入当前章节；为空则不显示该操作（如导航栏 AI 对话页） */
    onWriteToChapter: ((String) -> Unit)? = null,
    /** 侧边栏 AI 助手专属：把「生成梗概」产出的回答写入当前章节梗概；为空则不显示该操作 */
    onWriteSummary: ((ChatMessage) -> Unit)? = null,
    /** 导航栏 AI 专属：模型不支持工具调用时的降级入口（回答操作栏「导入」）；为空则不显示 */
    onManualImport: ((ChatMessage) -> Unit)? = null
) {
    when (entry) {
        is ChatEntry.User -> {
            val msg = entry.msg
            val generating = pendingReplyToId == msg.id
            // 单条消息的「小收起」随消息持久化，不受列表回收或整组收起影响
            val collapsed = msg.contentCollapsed
            // 顶部 AI 按钮与回答操作栏共用当前回复版本的收起状态
            val activeReply = entry.activeReply
            val replyCollapsed = activeReply?.contentCollapsed ?: false
            // 「用户气泡 → 文件清单 → AI 回答」收进同一条块，块内间距收紧；
            // 外层 14dp 的分组间距只负责分隔不同轮次，避免清单与回答之间被撑出大片空白
            Column(
                Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MessageCard(
                    ai = false,
                    tools = {
                        MessageAction(Icons.Filled.Refresh, "重新生成", enabled = !sending) {
                            ui.pendingDeleteId = null
                            onRegenerate(msg.id)
                        }
                        MessageAction(Icons.Filled.Edit, "编辑") {
                            ui.pendingDeleteId = null
                            onEditUser(msg)
                        }
                        MessageAction(Icons.Filled.ContentCopy, "复制") {
                            ui.pendingDeleteId = null
                            onCopy(msg.content)
                        }
                        DeleteAction(msg.id, ui, onDelete)
                        // 小收起：只折叠当前这条用户消息
                        MessageAction(
                            if (collapsed) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowUp,
                            if (collapsed) "展开" else "收起"
                        ) {
                            ui.pendingDeleteId = null
                            onSetContentCollapsed(msg.id, !collapsed)
                        }
                        Spacer(Modifier.weight(1f))
                        // 生成中把翻页器翻到“新的一页”，生成完成后即可在历史版本间回看
                        val total = entry.variants.size + if (generating) 1 else 0
                        if (total > 1) {
                            VariantPager(
                                index = if (generating) entry.variants.size else entry.activeIndex,
                                total = total,
                                enabled = !generating,
                                onPrev = {
                                    entry.variants.getOrNull(entry.activeIndex - 1)
                                        ?.let { onSwitchVariant(msg.id, it.id) }
                                },
                                onNext = {
                                    entry.variants.getOrNull(entry.activeIndex + 1)
                                        ?.let { onSwitchVariant(msg.id, it.id) }
                                }
                            )
                        }
                    },
                    topEndAction = if (activeReply != null && !generating) {
                        {
                            AiReplyCollapseAction(
                                collapsed = replyCollapsed,
                                onClick = {
                                    ui.pendingDeleteId = null
                                    onSetContentCollapsed(activeReply.id, !replyCollapsed)
                                }
                            )
                        }
                    } else null
                ) {
                    // 本轮附件：只在气泡上方显示文件名，图片与文件正文本身随请求发送
                    val attachCtx = LocalContext.current
                    val attachmentNames = remember(msg.attachments) {
                        if (msg.attachments.isBlank()) {
                            emptyList()
                        } else {
                            AttachmentStore(attachCtx)
                                .decode(msg.attachments)
                                .map { it.name }
                        }
                    }
                    if (attachmentNames.isNotEmpty() && !collapsed) {
                        Text(
                            text = attachmentNames.joinToString("　") { "📎 $it" },
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (collapsed) {
                        // 小收起：只显示一行内容预览，点操作栏的展开图标恢复
                        Text(
                            text = msg.content.replace('\n', ' ').trim(),
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = bodyTextColor ?: MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        // 长按可选中并复制消息内容；key 随 selectionReset 变化时重建以取消选中
                        key(ui.selectionReset) {
                            SelectionContainer {
                                Text(
                                    text = msg.content,
                                    modifier = Modifier.fillMaxWidth(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = bodyTextColor ?: MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
                // 这条消息发送时选好的上下文（文件清单）
                val snapshot = remember(msg.contextSnapshot) { decodeContextSnapshot(msg.contextSnapshot) }
                ContextManifest(
                    snapshot = snapshot,
                    chapters = chapters,
                    outline = outline,
                    volumeSummaryLabels = volumeSummaryLabels,
                    preview = { previewFor(snapshot) }
                )
                if (generating) {
                    RespondingBlock(
                        content = streamingContent,
                        reasoning = streamingReasoning,
                        modelName = modelName,
                        stage = generationStage,
                        bodyTextColor = bodyTextColor,
                        onStop = onStop
                    )
                } else {
                    activeReply?.let { active ->
                        AssistantBlock(
                            msg = active,
                            userMessageId = msg.id,
                            modelName = modelName,
                            sending = sending,
                            ui = ui,
                            collapsed = replyCollapsed,
                            bodyTextColor = bodyTextColor,
                            onToggleCollapsed = { onSetContentCollapsed(active.id, !replyCollapsed) },
                            onRegenerate = onRegenerate,
                            onCopy = onCopy,
                            onDelete = onDelete,
                            onViewLog = onViewLog,
                            onViewPrompt = onViewPrompt,
                            onWriteToChapter = onWriteToChapter,
                            onWriteSummary = onWriteSummary,
                            onManualImport = onManualImport
                        )
                    }
                }
            }
        }

        is ChatEntry.Assistant -> {
            val collapsed = entry.msg.contentCollapsed
            AssistantBlock(
                msg = entry.msg,
                userMessageId = entry.replyToUserId,
                modelName = modelName,
                sending = sending,
                ui = ui,
                collapsed = collapsed,
                bodyTextColor = bodyTextColor,
                onToggleCollapsed = { onSetContentCollapsed(entry.msg.id, !collapsed) },
                onRegenerate = onRegenerate,
                onCopy = onCopy,
                onDelete = onDelete,
                onViewLog = onViewLog,
                onViewPrompt = onViewPrompt,
                onWriteToChapter = onWriteToChapter,
                onWriteSummary = onWriteSummary,
                onManualImport = onManualImport
            )
        }
    }
}

/** 助手回答：深度思考（可选）+ 正文 + 操作行 */
@Composable
private fun AssistantBlock(
    msg: ChatMessage,
    userMessageId: Long,
    modelName: String,
    sending: Boolean,
    ui: MessageUiState,
    collapsed: Boolean,
    bodyTextColor: Color?,
    onToggleCollapsed: () -> Unit,
    onRegenerate: (Long) -> Unit,
    onCopy: (String) -> Unit,
    onDelete: (Long) -> Unit,
    onViewLog: (ChatMessage) -> Unit,
    onViewPrompt: (ChatMessage) -> Unit,
    onWriteToChapter: ((String) -> Unit)? = null,
    /** 侧边栏 AI 助手专属：把「生成梗概」产出的回答写入当前章节梗概；为空则不显示该操作 */
    onWriteSummary: ((ChatMessage) -> Unit)? = null,
    /** 导航栏 AI 专属：模型不支持工具调用时的降级入口（回答操作栏「导入」）；为空则不显示 */
    onManualImport: ((ChatMessage) -> Unit)? = null
) {
    MessageCard(
        ai = true,
        tools = {
            MessageAction(
                Icons.Filled.Refresh, "重新生成",
                enabled = !sending && userMessageId > 0
            ) {
                ui.pendingDeleteId = null
                onRegenerate(userMessageId)
            }
            MessageAction(Icons.Filled.Edit, "编辑") {
                ui.pendingDeleteId = null
                ui.editingReply = ReplyEdit(msg.id, userMessageId, msg.content)
            }
            MessageAction(Icons.Filled.ContentCopy, "复制") {
                ui.pendingDeleteId = null
                onCopy(msg.content)
            }
            // 「查看日志」：分预设 / 上下文 / 本轮三部分回显本次发送的提示词
            MessageAction(Icons.Filled.ReceiptLong, "查看日志") {
                ui.pendingDeleteId = null
                onViewLog(msg)
            }
            // 「查看本轮提示词」：只看本轮真正发给 AI 的提示词
            MessageAction(Icons.Filled.Article, "查看本轮提示词") {
                ui.pendingDeleteId = null
                onViewPrompt(msg)
            }
            // 手动导入（模型不支持工具调用时的降级入口）
            onManualImport?.let { import ->
                MessageAction(Icons.Filled.UploadFile, "导入") {
                    ui.pendingDeleteId = null
                    import(msg)
                }
            }
            // 侧边栏专属：把本条回答正文写入当前章节（覆盖 + 一键排版）
            onWriteToChapter?.let { write ->
                MessageAction(Icons.Filled.EditNote, "写入当前章节") {
                    ui.pendingDeleteId = null
                    write(msg.content)
                }
            }
            // 单独「生成梗概」产出的回答：写入本章梗概改由用户点此图标触发（不再自动写回）
            onWriteSummary?.let { write ->
                if (PromptLog.decode(msg.promptLog)?.genKind == GEN_KIND_SUMMARY) {
                    MessageAction(Icons.Filled.NoteAdd, "写入梗概") {
                        ui.pendingDeleteId = null
                        write(msg)
                    }
                }
            }
            DeleteAction(msg.id, ui, onDelete)
            // 小收起：只折叠当前这条回答
            MessageAction(
                if (collapsed) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowUp,
                if (collapsed) "展开" else "收起"
            ) {
                ui.pendingDeleteId = null
                onToggleCollapsed()
            }
        }
    ) {
        if (collapsed) {
            // 只折叠正文和思考过程，用量仍随当前版本显示。
            Text(
                text = msg.content.replace('\n', ' ').trim(),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = bodyTextColor ?: MaterialTheme.colorScheme.onSurfaceVariant
            )
            CollapsedUsageLine(msg.collapsedUsageLabels())
        } else {
            if (msg.reasoning.isNotBlank()) {
                ThinkingBlock(msg.reasoning)
                Spacer(Modifier.height(6.dp))
            }
            // 回答正文：整条折叠由操作栏的「小收起」负责，章节级折叠见 ChapterGroupCard
            AnswerBlock(
                content = msg.content,
                resetKey = ui.selectionReset,
                bodyTextColor = bodyTextColor
            )
            Spacer(Modifier.height(6.dp))
            // 模型独占一行；token 消耗与缓存命中率另起一行，避免和模型名挤在一起
            Text(
                "model: $modelName",
                style = MaterialTheme.typography.labelSmall,
                color = appColors.muted
            )
            val promptKnown = msg.promptTokens >= 0
            val tokens = (if (promptKnown) msg.promptTokens else 0) + msg.completionTokens
            if (msg.hasUsageStats) {
                Spacer(Modifier.height(2.dp))
                Text(
                    buildString {
                        append(
                            "消耗 $tokens tokens（输入 ${
                                if (promptKnown) msg.promptTokens else "未知"
                            } / 输出 ${msg.completionTokens}）"
                        )
                        // 缓存三态 + 分母三态：未知不显示成 0%，分母未知不计算百分比
                        val rate = CacheRateCalculator.of(msg.promptTokens, msg.cachedTokens)
                        append(" · ").append(
                            rate.describe(msg.promptTokens, msg.cachedTokens)
                        )
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = appColors.muted
                )
            }
        }
    }
}

// 旧记录三个字段全为 0 时没有可展示的用量。负数哨兵表示供应商未提供该项。
private val ChatMessage.hasUsageStats: Boolean
    get() = promptTokens != 0 || completionTokens > 0 || cachedTokens != 0

internal fun ChatMessage.collapsedUsageLabels(): List<String> =
    if (hasUsageStats) formatCollapsedUsage(promptTokens, completionTokens, cachedTokens) else emptyList()

/**
 * 对话气泡卡片：正文 + 分隔线 + 操作栏。
 * 用户消息为纸白底，AI 消息为淡紫底；操作栏与正文之间用一条细分隔线分开（参照原型）。
 * 抬头不再显示时间与「分卷 · 章节名」——章节归属由分组卡片标题体现。
 */
@Composable
internal fun MessageCard(
    ai: Boolean,
    tools: @Composable RowScope.() -> Unit,
    topEndAction: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(10.dp)
    val background = if (ai) appColors.reply else appColors.surface
    val borderColor = appColors.rim
    Column(
        Modifier
            .fillMaxWidth()
            // 不整卡 clip：长回答的圆角裁剪会生成一块超大图形层，超出平台图层尺寸上限后
            // 卡片下半部分（AI 操作行）既不绘制也点不到 —— 表现为「AI 功能区点按没反应」。
            // 背景/描边自带圆角，无需裁剪即可正确显示圆角。
            .frostedBackdrop(10.dp)
            .background(background, shape)
            .uiBorder(1.dp, borderColor, shape)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 15.dp, end = 13.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Column(Modifier.weight(1f), content = content)
            if (topEndAction != null) {
                Spacer(Modifier.width(8.dp))
                topEndAction()
            }
        }
        HorizontalDivider(color = borderColor)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).widthIn(min = maxWidth)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = tools
            )
        }
    }
}

/**
 * 输入框与发送按钮并排，圆角容器只包住输入内容。
 * 输入行随内容高度自适应，最多 5 行。
 * 侧边 AI 抽屉通过 [showSend] = false 隐藏这里的发送按钮，输入框仍占满整行。
 */
@Composable
internal fun ChatComposer(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    showSend: Boolean = true,
    sendEnabled: Boolean,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
    /** 输入框获得焦点时回调，例如让聊天列表跳到最末尾 */
    onFocus: () -> Unit = {},
    /** 抽屉可适配夜间配色；默认值保持普通聊天输入框原样。 */
    containerColor: Color = appColors.page,
    contentColor: Color = appColors.text,
    placeholderColor: Color = appColors.muted,
    cursorColor: Color = appColors.accent,
    inputInteraction: MutableInteractionSource = remember { MutableInteractionSource() }
) {
    // 每次点按输入框都回到底部（已获得焦点时不会再触发 onFocusChanged）
    LaunchedEffect(inputInteraction) {
        inputInteraction.interactions.collect { interaction ->
            if (interaction is PressInteraction.Release) onFocus()
        }
    }
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(10.dp),
            color = containerColor
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.revealOnIme()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .heightIn(min = 38.dp, max = 120.dp)
                    .onFocusChanged { if (it.isFocused) onFocus() },
                interactionSource = inputInteraction,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = contentColor),
                cursorBrush = SolidColor(cursorColor),
                maxLines = 5,
                decorationBox = { innerTextField ->
                    Box(
                        Modifier.fillMaxWidth().padding(vertical = 7.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (value.isEmpty()) {
                            Text(placeholder, color = placeholderColor, fontSize = 12.sp)
                        }
                        innerTextField()
                    }
                }
            )
        }
        if (showSend) {
            Box(
                Modifier
                    .padding(bottom = 5.dp)
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (sendEnabled) appColors.accent else appColors.accentSoft)
                    .clickable(enabled = sendEnabled, onClick = onSend),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painterResource(R.drawable.ic_chat_send),
                    contentDescription = "发送",
                    modifier = Modifier.size(20.dp),
                    tint = if (sendEnabled) appColors.onAccent else appColors.muted
                )
            }
        }
    }
}

/** 删除按钮：首次点击变为红色对勾，再次点击才真正删除 */
@Composable
private fun DeleteAction(id: Long, ui: MessageUiState, onDelete: (Long) -> Unit) {
    val pending = ui.pendingDeleteId == id
    IconButton(
        onClick = {
            if (pending) {
                ui.pendingDeleteId = null
                onDelete(id)
            } else {
                ui.pendingDeleteId = id
            }
        },
        modifier = Modifier.size(30.dp)
    ) {
        Icon(
            if (pending) Icons.Filled.Check else Icons.Filled.Delete,
            contentDescription = if (pending) "确认删除" else "删除",
            modifier = Modifier.size(16.dp),
            tint = if (pending) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.primary
        )
    }
}

/** 回答版本翻页：< 2/3 > */
@Composable
private fun VariantPager(
    index: Int,
    total: Int,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    enabled: Boolean = true
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val canPrev = enabled && index > 0
        IconButton(onClick = onPrev, enabled = canPrev, modifier = Modifier.size(26.dp)) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = "上一个版本",
                modifier = Modifier.size(18.dp),
                tint = if (canPrev) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
            )
        }
        Text(
            "${index + 1}/$total",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        val canNext = enabled && index < total - 1
        IconButton(onClick = onNext, enabled = canNext, modifier = Modifier.size(26.dp)) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "下一个版本",
                modifier = Modifier.size(18.dp),
                tint = if (canNext) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
            )
        }
    }
}

@Composable
private fun MessageAction(
    icon: ImageVector,
    desc: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(30.dp)) {
        Icon(
            icon,
            contentDescription = desc,
            modifier = Modifier.size(16.dp),
            tint = if (enabled) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
        )
    }
}

/** AI 回复专用收起按钮：「AI」字母 + 箭头，与普通用户消息的收起图标区分 */
@Composable
private fun AiReplyCollapseAction(collapsed: Boolean, onClick: () -> Unit) {
    val tint = MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 5.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "AI",
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            fontWeight = FontWeight.Bold
        )
        Icon(
            if (collapsed) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowUp,
            contentDescription = if (collapsed) "展开AI回复" else "收起AI回复",
            modifier = Modifier.size(16.dp),
            tint = tint
        )
    }
}

/** 深度思考块：只有模型返回了思考内容时才展示 */
@Composable
private fun ThinkingBlock(reasoning: String) {
    var expanded by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable { expanded = !expanded }
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "深度思考",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.weight(1f))
            Icon(
                if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (expanded) {
            Spacer(Modifier.height(6.dp))
            Text(
                reasoning,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * 回答正文：与灰色「深度思考」块区分开，始终是纯文本（保持旧版外观）。
 * 正文不再单独收起：历史对话由所属章节分组统一收起（见 [ChapterGroupCard]）。
 */
@Composable
private fun AnswerBlock(content: String, resetKey: Int, bodyTextColor: Color? = null) {
    // 长按可选中并复制回答内容；key 随 resetKey 变化时重建以取消选中
    key(resetKey) {
        SelectionContainer {
            Text(
                content,
                style = MaterialTheme.typography.bodyMedium,
                color = bodyTextColor ?: MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

/** 正在响应中：就地显示在目标回答的位置，实时流式显示内容，操作行可随时「停止响应」 */
@Composable
private fun RespondingBlock(
    content: String,
    reasoning: String,
    modelName: String,
    stage: String?,
    bodyTextColor: Color? = null,
    onStop: () -> Unit
) {
    var dots by remember { mutableIntStateOf(1) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(400)
            dots = if (dots >= 3) 1 else dots + 1
        }
    }
    // 与生成完成后的 AssistantBlock 使用同一张 MessageCard 外壳（淡紫底 + 分隔线 + 操作行），
    // 生成中与生成完的 UI 保持一致，只有最后一行换成「正在生成…」提示。
    MessageCard(
        ai = true,
        tools = {
            TextButton(onClick = onStop) {
                Text("停止响应", style = MaterialTheme.typography.labelMedium)
            }
        }
    ) {
        if (reasoning.isNotBlank()) {
            ThinkingBlock(reasoning)
            Spacer(Modifier.height(6.dp))
        }
        if (content.isNotBlank()) {
            AnswerBlock(
                content = content,
                resetKey = 0,
                bodyTextColor = bodyTextColor
            )
            Spacer(Modifier.height(6.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "model: $modelName",
                style = MaterialTheme.typography.labelSmall,
                color = appColors.muted
            )
            Spacer(Modifier.weight(1f))
            Text(
                (stage ?: "正在生成") + "…".repeat(dots),
                style = MaterialTheme.typography.labelSmall,
                color = appColors.muted
            )
        }
    }
}

/**
 * 「复制」小按钮：把整份生成的上下文 txt 复制到剪贴板。
 * [text] 为惰性求值（生成 txt 需要查库），点击后再取。
 */
@Composable
private fun CopyContextAction(
    text: suspend () -> String,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Text(
        "复制",
        style = MaterialTheme.typography.labelSmall.copy(
            fontSize = if (compact) 12.sp else 11.sp,
            lineHeight = if (compact) 18.sp else 16.sp
        ),
        color = if (compact && MaterialTheme.colorScheme.surface.luminance() >= 0.5f) {
            appColors.accent
        } else MaterialTheme.colorScheme.primary,
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable {
                scope.launch {
                    val t = text()
                    if (t.isBlank()) {
                        Toast.makeText(context, "暂无可复制的内容", Toast.LENGTH_SHORT).show()
                    } else {
                        clipboard.setText(AnnotatedString(t))
                        Toast.makeText(context, "已复制全部内容", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

/**
 * 文件清单：对「这条消息用了哪些上下文」的回显。
 * 点击清单行：展开清单表格（含是否仅梗概 / 是否仅正文），再次点击合上；
 * 只有点击「查看txt」才会显示生成的上下文文本。表格与 txt 都可以滑动查看。
 */
@Composable
internal fun ContextManifest(
    snapshot: ContextSnapshot,
    chapters: List<Chapter>,
    outline: List<OutlineItem>,
    /** 卷梗概 id → 「分卷标题 · 整卷梗概」，用于把快照里的卷梗概还原成文件清单行 */
    volumeSummaryLabels: Map<Long, String> = emptyMap(),
    modifier: Modifier = Modifier,
    /** 外部受控的展开状态（0 收起 / 1 表格 / 2 txt）；为空时组件自管 */
    expandedState: Int? = null,
    onExpandedChange: ((Int) -> Unit)? = null,
    /** 抽屉底栏使用紧凑胶囊外观；无资料时由 [showWhenEmpty] 决定是否保留入口 */
    compactAssistant: Boolean = false,
    showWhenEmpty: Boolean = false,
    preview: suspend () -> String
) {
    val chapterRows = snapshot.chapterIds.map { id ->
        ManifestChapterRow(
            title = chapters.firstOrNull { it.id == id }?.title ?: "（章节已删除）",
            summary = snapshot.summaryAll || id in snapshot.summaryChapterIds,
            content = snapshot.contentAll || id in snapshot.contentChapterIds
        )
    }
    val outlineRows = snapshot.outlineIds.map { id ->
        outline.firstOrNull { it.id == id }
            ?.let { "${outlineCategoryLabel(it.category)}·${it.title}" } ?: "（大纲已删除）"
    }
    val volumeSummaryRows = snapshot.volumeSummaryIds.map { id ->
        volumeSummaryLabels[id] ?: "（卷梗概已失效）"
    }
    val total = chapterRows.size + outlineRows.size + volumeSummaryRows.size
    var innerState by remember { mutableIntStateOf(0) }
    val state = expandedState ?: innerState
    val setState: (Int) -> Unit = { v ->
        if (onExpandedChange != null) onExpandedChange(v) else innerState = v
    }
    if (total == 0 && !showWhenEmpty) return

    ContextManifestCard(
        state = state,
        onStateChange = setState,
        chapterRows = chapterRows,
        outlineRows = outlineRows,
        volumeSummaryRows = volumeSummaryRows,
        preview = preview,
        compactAssistant = compactAssistant,
        showWhenEmpty = showWhenEmpty,
        modifier = modifier
    )
}

/** 侧边栏 AI 的上下文清单弹窗；清单与 TXT 预览共用同一份实际上下文。 */
@Composable
private fun ContextManifestDialog(
    state: Int,
    onStateChange: (Int) -> Unit,
    chapterRows: List<ManifestChapterRow>,
    outlineRows: List<String>,
    volumeSummaryRows: List<String>,
    preview: suspend () -> String,
    onDismiss: () -> Unit
) {
    val total = chapterRows.size + outlineRows.size + volumeSummaryRows.size
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        CenteredDialogLayout(
            onDismissRequest = onDismiss,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            val maxCardHeight = (maxHeight - 24.dp).coerceAtLeast(240.dp)
            val contentMaxHeight = (maxCardHeight - 140.dp).coerceAtLeast(100.dp).coerceAtMost(520.dp)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 480.dp)
                    .heightIn(max = maxCardHeight)
                    .dialogContentTouchShield(),
                shape = RoundedCornerShape(16.dp),
                color = overlayColor(MaterialTheme.colorScheme.surface),
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = uiBorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shadowElevation = surfaceElevation(18.dp)
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 14.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("文件清单", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "共 $total 项上下文内容",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Filled.Close, contentDescription = "关闭文件清单")
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = state == 1,
                            onClick = { onStateChange(1) },
                            label = { Text("清单") }
                        )
                        FilterChip(
                            selected = state == 2,
                            onClick = { onStateChange(2) },
                            label = { Text("查看 TXT") }
                        )
                        Spacer(Modifier.weight(1f))
                        CopyContextAction(text = preview, compact = true)
                    }
                    ContextManifestContent(
                        state = state,
                        chapterRows = chapterRows,
                        outlineRows = outlineRows,
                        volumeSummaryRows = volumeSummaryRows,
                        preview = preview,
                        maxContentHeight = contentMaxHeight
                    )
                }
            }
        }
    }
}

/** 表格与 TXT 共用设计稿中的浅灰外壳，操作行始终保留在卡片顶部。 */
@Composable
private fun ContextManifestCard(
    state: Int,
    onStateChange: (Int) -> Unit,
    chapterRows: List<ManifestChapterRow>,
    outlineRows: List<String>,
    volumeSummaryRows: List<String>,
    preview: suspend () -> String,
    compactAssistant: Boolean = false,
    showWhenEmpty: Boolean = false,
    modifier: Modifier = Modifier
) {
    val total = chapterRows.size + outlineRows.size + volumeSummaryRows.size
    if (total == 0 && !showWhenEmpty) return
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val accent = if (dark) MaterialTheme.colorScheme.primary else appColors.accent
    val shape = RoundedCornerShape(if (compactAssistant) 18.dp else 5.dp)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (dark) MaterialTheme.colorScheme.surfaceVariant else appColors.page)
            .uiBorder(
                1.dp,
                if (dark) MaterialTheme.colorScheme.outlineVariant
                else appColors.divider,
                shape
            )
    ) {
        if (compactAssistant) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 36.dp)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "文件清单",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = if (dark) MaterialTheme.colorScheme.onSurface else appColors.text,
                    maxLines = 1,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(enabled = total > 0) {
                            onStateChange(if (state == 0) 1 else 0)
                        }
                        .padding(vertical = 6.dp)
                )
                if (total > 0) {
                    Text(
                        "${total}项",
                        modifier = Modifier
                            .background(
                                appColors.accentSoft,
                                RoundedCornerShape(3.dp)
                            )
                            .padding(horizontal = 4.dp, vertical = 1.dp),
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = accent,
                        maxLines = 1
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "清单",
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable { onStateChange(1) }
                            .padding(horizontal = 3.dp, vertical = 5.dp),
                        fontSize = 11.sp,
                        color = accent,
                        maxLines = 1
                    )
                    Text(
                        "查看TXT",
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable { onStateChange(2) }
                            .padding(horizontal = 3.dp, vertical = 5.dp),
                        fontSize = 11.sp,
                        color = accent,
                        maxLines = 1
                    )
                    CopyContextAction(text = preview, compact = true)
                }
            }
        } else {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 36.dp)
                    .clickable { onStateChange(if (state == 0) 1 else 0) }
                    .padding(horizontal = 7.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    "文件清单",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "${total}项",
                    modifier = Modifier
                        .background(
                            appColors.accentSoft,
                            RoundedCornerShape(3.dp)
                        )
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = accent,
                    maxLines = 1
                )
                Text(
                    if (state == 0) "展开" else "收起",
                    modifier = Modifier
                        .clip(RoundedCornerShape(3.dp))
                        .clickable { onStateChange(if (state == 0) 1 else 0) }
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    maxLines = 1,
                    color = accent
                )
                Text(
                    "查看TXT",
                    modifier = Modifier
                        .clip(RoundedCornerShape(3.dp))
                        .clickable { onStateChange(if (state == 2) 0 else 2) }
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    maxLines = 1,
                    color = accent
                )
                CopyContextAction(text = preview, compact = true)
            }
        }

        ContextManifestContent(
            state = state,
            chapterRows = chapterRows,
            outlineRows = outlineRows,
            volumeSummaryRows = volumeSummaryRows,
            preview = preview
        )
    }
}

/** 文件清单里的一个章节行：标题 + 是否纳入梗概 / 正文 */
private data class ManifestChapterRow(val title: String, val summary: Boolean, val content: Boolean)

/** 文件清单内容区：state=1 显示清单表格，state=2 显示生成的 txt，其余不渲染 */
@Composable
private fun ContextManifestContent(
    state: Int,
    chapterRows: List<ManifestChapterRow>,
    outlineRows: List<String>,
    volumeSummaryRows: List<String>,
    preview: suspend () -> String,
    modifier: Modifier = Modifier,
    maxContentHeight: Dp = 160.dp
) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val muted = if (dark) MaterialTheme.colorScheme.onSurfaceVariant else appColors.muted
    val divider = if (dark) MaterialTheme.colorScheme.outlineVariant else appColors.divider
    when (state) {
        1 -> Column(
            modifier
                .fillMaxWidth()
                .padding(start = 7.dp, end = 7.dp, top = 6.dp, bottom = 8.dp)
                .heightIn(max = maxContentHeight)
                .verticalScroll(rememberScrollState())
        ) {
            if (volumeSummaryRows.isNotEmpty()) {
                ManifestTextSection("整卷梗概", volumeSummaryRows, muted, divider)
            }
            if (chapterRows.isNotEmpty()) {
                if (volumeSummaryRows.isNotEmpty()) Spacer(Modifier.height(6.dp))
                ManifestChapterLine("章节", "仅梗概", "仅正文", muted, muted)
                chapterRows.forEach { row ->
                    HorizontalDivider(color = divider)
                    ManifestChapterLine(
                        title = row.title,
                        summary = if (row.summary) "✔" else "—",
                        content = if (row.content) "✔" else "—",
                        titleColor = MaterialTheme.colorScheme.onSurface,
                        statusColor = muted
                    )
                }
            }
            if (outlineRows.isNotEmpty()) {
                if (chapterRows.isNotEmpty() || volumeSummaryRows.isNotEmpty()) Spacer(Modifier.height(6.dp))
                ManifestTextSection("大纲", outlineRows, muted, divider)
            }
        }

        2 -> {
            var text by remember(chapterRows, outlineRows, volumeSummaryRows) { mutableStateOf<String?>(null) }
            LaunchedEffect(chapterRows, outlineRows, volumeSummaryRows) { text = preview() }
            val shape = RoundedCornerShape(5.dp)
            Box(
                modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 12.dp)
                    .clip(shape)
                    .background(if (dark) MaterialTheme.colorScheme.surface else appColors.surface)
                    .uiBorder(1.dp, if (dark) MaterialTheme.colorScheme.outlineVariant else appColors.divider, shape)
                    .heightIn(min = 72.dp, max = maxContentHeight)
                    .verticalScroll(rememberScrollState())
            ) {
                SelectionContainer {
                    Text(
                        text = text?.ifBlank { "（暂无可生成的上下文）" } ?: "正在生成TXT…",
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.fillMaxWidth().padding(10.dp)
                    )
                }
            }
        }
    }
}

/** 三列共用相同的比例，窄窗口下梗概、正文状态仍与表头对齐。 */
@Composable
private fun ManifestChapterLine(
    title: String,
    summary: String,
    content: String,
    titleColor: Color,
    statusColor: Color
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 3.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = titleColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(0.65f)
        )
        Text(
            text = summary,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = statusColor,
            maxLines = 1,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.weight(0.175f)
        )
        Text(
            text = content,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = statusColor,
            maxLines = 1,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.weight(0.175f)
        )
    }
}

@Composable
private fun ManifestTextSection(title: String, rows: List<String>, muted: Color, divider: Color) {
    Text(
        title,
        fontSize = 12.sp,
        lineHeight = 18.sp,
        color = muted,
        modifier = Modifier.padding(horizontal = 3.dp, vertical = 6.dp)
    )
    rows.forEach { label ->
        HorizontalDivider(color = divider)
        Text(
            label,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 3.dp, vertical = 6.dp)
        )
    }
}

@Composable
internal fun BookPickerDialog(
    books: List<Book>,
    groups: List<BookGroup>,
    selectedId: Long?,
    /** 单选：选中新书时回调新书 id；再次点击已选中的书时回调 null（取消选择） */
    onSelect: (Long?) -> Unit,
    /** 完整新建书籍表单提交，返回新书 id（创建后自动选中） */
    onCreateBook: suspend (BookFormResult) -> Long,
    onPickCover: (android.net.Uri, (String?) -> Unit) -> Unit,
    onCreateGroup: suspend (String) -> Long,
    /** 新建书籍表单里的文风档案：与书架新建弹窗保持一致 */
    styleLibrary: StyleLibraryState? = null,
    onRetryStyleProfiles: () -> Unit = {},
    onDismiss: () -> Unit,
    aiModels: List<AiModel> = emptyList(),
    aiProviders: List<Provider> = emptyList(),
    aiProviderKeys: List<ProviderKey> = emptyList()
) {
    var search by remember { mutableStateOf("") }
    // 分组筛选：null=全部，-1=未分组，其余为分组 id
    var groupFilter by remember { mutableStateOf<Long?>(null) }
    var showCreate by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val query = search.trim()
    val filtered = remember(books, groups, groupFilter, query) {
        books.filter { book ->
            val matchGroup = when (groupFilter) {
                null -> true
                -1L -> book.groupId == null
                else -> book.groupId == groupFilter
            }
            val matchSearch = query.isBlank() ||
                book.title.contains(query, ignoreCase = true) ||
                book.intro.contains(query, ignoreCase = true)
            matchGroup && matchSearch
        }
    }
    val selectedBook = books.firstOrNull { it.id == selectedId }
    val groupNameById = remember(groups) { groups.associateBy { it.id } }

    fun onBookClick(book: Book) {
        if (book.id == selectedId) onSelect(null)
        else {
            onSelect(book.id)
            onDismiss()
        }
    }

    Dialog(
        onDismissRequest = {
            if (showCreate) showCreate = false else onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        CenteredDialogLayout(onDismissRequest = {
            if (showCreate) showCreate = false else onDismiss()
        }) {
            val maxCardHeight = (maxHeight - 24.dp).coerceAtLeast(300.dp)
            Column(
                Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .padding(horizontal = 16.dp)
                    .heightIn(max = maxCardHeight)
                    .clip(RoundedCornerShape(16.dp))
                    .background(overlayColor(appColors.surface))
                    .uiBorder(1.dp, appColors.divider, RoundedCornerShape(16.dp))
                    .dialogContentTouchShield()
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(48.dp).clip(RoundedCornerShape(15.dp)).background(appColors.accentSoft),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.MenuBook,
                            contentDescription = null,
                            tint = appColors.accent,
                            modifier = Modifier.size(25.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("选择书籍", color = appColors.text, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            selectedBook?.let { "当前：${it.title}" } ?: "选择要使用的创作书籍",
                            color = appColors.muted,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                HorizontalDivider(color = appColors.divider)

                PickerSearchField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = "搜索书名或简介"
                )

                // 与选择大纲一致：横向标签筛选；没有自建分组时仍保留全部 / 未分组。
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GenPill("全部书籍", groupFilter == null) { groupFilter = null }
                    GenPill("未分组", groupFilter == -1L) { groupFilter = -1L }
                    groups.forEach { group ->
                        GenPill(group.name, groupFilter == group.id) { groupFilter = group.id }
                    }
                }

                Column(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(appColors.surface)
                        .border(1.dp, appColors.accentSoft, RoundedCornerShape(16.dp))
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(appColors.accentSoft)
                            .clickable { showCreate = true }
                            .padding(horizontal = 13.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier.size(22.dp).clip(RoundedCornerShape(7.dp)).background(appColors.accentSoft),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, tint = appColors.accent, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("新建书籍", color = appColors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text("创建后自动切换到新书", color = appColors.muted, fontSize = 11.sp)
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = appColors.muted, modifier = Modifier.size(18.dp))
                    }
                    HorizontalDivider(color = appColors.divider)
                    if (filtered.isEmpty()) {
                        Box(Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
                            Text("没有找到匹配的书籍", color = appColors.muted, fontSize = 13.sp)
                        }
                    } else {
                        LazyColumn(Modifier.heightIn(max = 330.dp)) {
                            items(filtered, key = { it.id }) { book ->
                                val groupName = book.groupId?.let { groupNameById[it]?.name }
                                val isSelected = book.id == selectedId
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable { onBookClick(book) }
                                        .padding(horizontal = 13.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    BookCover(
                                        book = book,
                                        modifier = Modifier.size(width = 42.dp, height = 58.dp),
                                        cornerRadius = 7.dp,
                                        titleSize = 8
                                    )
                                    Spacer(Modifier.width(11.dp))
                                    Column(Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                book.title,
                                                color = appColors.text,
                                                fontSize = 14.sp,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (book.pinned) {
                                                Spacer(Modifier.width(6.dp))
                                                Box(
                                                    Modifier.clip(RoundedCornerShape(5.dp)).background(appColors.accentSoft)
                                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                                ) {
                                                    Text("置顶", color = appColors.accent, fontSize = 10.sp, maxLines = 1)
                                                }
                                            }
                                        }
                                        if (groupName != null) {
                                            Spacer(Modifier.height(4.dp))
                                            Text(groupName, color = appColors.accent, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        val intro = book.intro.trim()
                                        if (intro.isNotBlank()) {
                                            Spacer(Modifier.height(3.dp))
                                            Text(intro, color = appColors.muted, fontSize = 11.sp, lineHeight = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Box(
                                        Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(if (isSelected) appColors.accent else appColors.surface)
                                            .border(1.6.dp, if (isSelected) appColors.accent else appColors.muted, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isSelected) {
                                            Icon(Icons.Filled.Check, contentDescription = null, tint = appColors.onAccent, modifier = Modifier.size(14.dp))
                                        }
                                    }
                                }
                                HorizontalDivider(color = appColors.divider)
                            }
                        }
                    }
                }

                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Box(
                        Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(appColors.surface)
                            .uiBorder(1.dp, appColors.divider, RoundedCornerShape(13.dp))
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("取消", color = appColors.muted, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    }
                    Box(
                        Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(appColors.accent)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(if (selectedId == null) "暂不选择" else "完成", color = appColors.onAccent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            if (showCreate) {
                // 表单是页面覆盖层，必须放在选书 Dialog 内，才能显示在选书卡片上方。
                BookFormDialog(
                    dialogTitle = "新建书籍",
                    initial = null,
                    groups = groups,
                    aiModels = aiModels,
                    aiProviders = aiProviders,
                    aiProviderKeys = aiProviderKeys,
                    styleLibrary = styleLibrary,
                    onRetryStyleProfiles = onRetryStyleProfiles,
                    onPickCover = onPickCover,
                    onCreateGroup = onCreateGroup,
                    onConfirm = { result ->
                        scope.launch {
                            val id = onCreateBook(result)
                            if (id > 0) {
                                showCreate = false
                                onSelect(id)
                                onDismiss()
                            } else {
                                Toast.makeText(context, "新建书籍失败，请检查书籍设置后重试", Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    onDismiss = { showCreate = false }
                )
            }
        }
    }
}

/** 选择弹窗的搜索框：提示、输入文字和光标共用字体度量与居中布局。 */
@Composable
private fun PickerSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String
) {
    val textStyle = MaterialTheme.typography.bodySmall.copy(
        color = appColors.text,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.None
        ),
        platformStyle = PlatformTextStyle(includeFontPadding = false)
    )
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(appColors.accentSoft)
            .border(1.dp, appColors.accentSoft, RoundedCornerShape(12.dp))
            .padding(start = 11.dp, end = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Search, contentDescription = null, tint = appColors.muted, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(8.dp))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = textStyle,
            cursorBrush = SolidColor(appColors.accent),
            modifier = Modifier.revealOnIme().weight(1f).padding(vertical = 9.dp),
            decorationBox = { innerTextField ->
                // 输入区域独立测量，避免图标、清空按钮改变文字与光标的对齐基准。
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text(
                            placeholder,
                            style = textStyle.copy(color = appColors.muted),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    innerTextField()
                }
            }
        )
        if (value.isNotEmpty()) {
            Box(
                Modifier.size(26.dp).clickable { onValueChange("") },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Close, contentDescription = "清空搜索", tint = appColors.muted, modifier = Modifier.size(15.dp))
            }
        }
    }
}

/** 章节上下文选择弹窗：对齐选择章节设计稿，并保留标题 / 内容搜索。 */
@Composable
internal fun ChapterPickerDialog(
    chapters: List<Chapter>,
    volumes: List<Volume>,
    summarySelected: Set<Long>,
    contentSelected: Set<Long>,
    activeVolumeSummaries: List<VolumeSummary>,
    selectedVolumeSummaryIds: Set<Long>,
    focusVolumeId: Long?,
    onToggleAll: () -> Unit,
    onToggleSummary: () -> Unit,
    onToggleContent: () -> Unit,
    onToggleVolumeSummaryAll: () -> Unit,
    onToggleChapterSummary: (Long) -> Unit,
    onToggleChapterContent: (Long) -> Unit,
    onToggleVolumeSummary: (Long) -> Unit,
    onToggleVolumeContent: (Long) -> Unit,
    onToggleVolumeSummaryAsset: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    var search by remember { mutableStateOf("") }
    val selected = summarySelected + contentSelected
    val query = search.trim()
    val visibleChapters = remember(chapters, query) {
        if (query.isBlank()) chapters else chapters.filter { chapter ->
            chapter.title.contains(query, ignoreCase = true) ||
                chapter.summary.contains(query, ignoreCase = true) ||
                chapter.content.contains(query, ignoreCase = true)
        }
    }
    val allIds = chapters.map { it.id }.toSet()
    val allSelected = allIds.isNotEmpty() &&
        allIds.all { it in summarySelected && it in contentSelected }
    val summaryAll = allIds.isNotEmpty() && allIds.all { it in summarySelected }
    val contentAll = allIds.isNotEmpty() && allIds.all { it in contentSelected }
    val volumeSummaryAll = activeVolumeSummaries.isNotEmpty() &&
        activeVolumeSummaries.all { it.id in selectedVolumeSummaryIds }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        CenteredDialogLayout(onDismissRequest = onDismiss) {
            val maxCardHeight = (maxHeight - 24.dp).coerceAtLeast(240.dp)
            Column(
                Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .padding(horizontal = 16.dp)
                    .heightIn(max = maxCardHeight)
                    .clip(RoundedCornerShape(14.dp))
                    .background(overlayColor(appColors.surface))
                    .uiBorder(1.dp, appColors.divider, RoundedCornerShape(14.dp))
                    .dialogContentTouchShield()
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 16.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(48.dp).clip(RoundedCornerShape(15.dp)).background(appColors.accentSoft),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.MenuBook,
                            contentDescription = null,
                            tint = appColors.accent,
                            modifier = Modifier.size(25.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("选择章节", color = appColors.text, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(2.dp))
                        Text("选择需要加入上下文的内容", color = appColors.muted, fontSize = 12.sp)
                    }
                }
                HorizontalDivider(color = appColors.divider)
                PickerSearchField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = "搜索章节标题 / 内容 / 梗概"
                )
                ContextPicker(
                    chapters = visibleChapters,
                    volumes = volumes,
                    title = "选择章节",
                    selected = selected,
                    summarySelected = summarySelected,
                    contentSelected = contentSelected,
                    activeVolumeSummaries = activeVolumeSummaries,
                    selectedVolumeSummaryIds = selectedVolumeSummaryIds,
                    onToggleVolumeSummaryAsset = onToggleVolumeSummaryAsset,
                    focusVolumeId = focusVolumeId,
                    allSelected = allSelected,
                    summaryAll = summaryAll,
                    contentAll = contentAll,
                    volumeSummaryAll = volumeSummaryAll,
                    onToggleAll = onToggleAll,
                    onToggleSummary = onToggleSummary,
                    onToggleContent = onToggleContent,
                    onToggleVolumeSummaryAll = onToggleVolumeSummaryAll,
                    onToggleChapterSummary = onToggleChapterSummary,
                    onToggleChapterContent = onToggleChapterContent,
                    onToggleVolumeSummary = onToggleVolumeSummary,
                    onToggleVolumeContent = onToggleVolumeContent,
                    showHeader = false,
                    embedded = true,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(appColors.surface)
                            .uiBorder(1.dp, appColors.divider, RoundedCornerShape(13.dp))
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("取消", color = appColors.muted, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    }
                    Box(
                        Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(appColors.accent)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("完成（${selected.size}）", color = appColors.onAccent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

/** 大纲多选弹窗：沿用章节选择的分区、搜索与固定底部操作布局。 */
@Composable
internal fun OutlinePickerDialog(
    items: List<OutlineItem>,
    selected: Set<Long>,
    onToggle: (Long) -> Unit,
    onToggleAll: (Set<Long>) -> Unit,
    onDismiss: () -> Unit,
    /** 「确定」按钮文案；与 [onConfirm] 一起用于需要「取消 / 确定」语义的场景（如生成梗概的范围选择） */
    confirmText: String = "完成",
    onConfirm: () -> Unit = onDismiss,
    /** 显示「取消」按钮（关闭 / 点击遮罩仍走 [onDismiss]，语义为取消） */
    showCancel: Boolean = true
) {
    var search by remember { mutableStateOf("") }
    // 分类标签筛选：null=全部，否则为分类存储值
    var categoryFilter by remember { mutableStateOf<String?>(null) }
    val categories = items.map { it.category }.distinct()
    val q = search.trim()
    val filtered = items.filter { item ->
        val matchCategory = categoryFilter == null || item.category == categoryFilter
        val matchSearch = q.isBlank() ||
            item.title.contains(q, ignoreCase = true) ||
            item.content.contains(q, ignoreCase = true)
        matchCategory && matchSearch
    }
    val filteredIds = filtered.map { it.id }.toSet()
    val filteredAllSelected = filteredIds.isNotEmpty() && filteredIds.all { it in selected }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        // 卡片限制在屏幕可用高度内，列表独立滚动，底部操作始终可见。
        CenteredDialogLayout(onDismissRequest = onDismiss) {
            val maxCardHeight = (maxHeight - 24.dp).coerceAtLeast(200.dp)
            Column(
                Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .padding(horizontal = 16.dp)
                    .heightIn(max = maxCardHeight)
                    .clip(RoundedCornerShape(16.dp))
                    .background(overlayColor(appColors.surface))
                    .uiBorder(1.dp, appColors.divider, RoundedCornerShape(16.dp))
                    .dialogContentTouchShield()
            ) {
                // 标题与说明。
                Row(
                    Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(48.dp).clip(RoundedCornerShape(15.dp)).background(appColors.accentSoft),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.MenuBook,
                            contentDescription = null,
                            tint = appColors.accent,
                            modifier = Modifier.size(25.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("选择大纲", color = appColors.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(2.dp))
                        Text("选择需要加入上下文的内容", color = appColors.muted, fontSize = 12.sp)
                    }
                }
                HorizontalDivider(color = appColors.divider)

                // 搜索标题或内容；输入后可一键清空。
                PickerSearchField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = "搜索大纲标题 / 内容"
                )

                // 分类标签横向滚动，筛选时全选只作用于当前结果。
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GenPill("全部大纲", categoryFilter == null) { categoryFilter = null }
                    categories.forEach { category ->
                        GenPill(outlineCategoryLabel(category), categoryFilter == category) {
                            categoryFilter = category
                        }
                    }
                }

                // 列表卡：全选当前结果 + 条目；列表内容独立滚动。
                Column(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(appColors.surface)
                        .border(1.dp, appColors.accentSoft, RoundedCornerShape(16.dp))
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(appColors.accentSoft)
                            .clickable(enabled = filteredIds.isNotEmpty()) { onToggleAll(filteredIds) }
                            .padding(horizontal = 13.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GenCheckbox(
                            checked = filteredAllSelected,
                            onCheckedChange = { onToggleAll(filteredIds) },
                            boxSize = 20.dp
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("全选当前结果", color = appColors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.weight(1f))
                        Text(
                            "${filtered.count { it.id in selected }} / ${filtered.size}",
                            color = appColors.muted,
                            fontSize = 11.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    HorizontalDivider(color = appColors.divider)
                    if (filtered.isEmpty()) {
                        Text("没有找到匹配的大纲", Modifier.padding(16.dp), color = appColors.muted, fontSize = 13.sp)
                    } else {
                        LazyColumn(Modifier.heightIn(max = 340.dp)) {
                            items(filtered, key = { it.id }) { item ->
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable { onToggle(item.id) }
                                        .padding(horizontal = 13.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    GenCheckbox(
                                        checked = item.id in selected,
                                        onCheckedChange = { onToggle(item.id) },
                                        modifier = Modifier.padding(top = 1.dp),
                                        boxSize = 20.dp
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                item.title,
                                                color = appColors.text,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (item.pinned) {
                                                Spacer(Modifier.width(6.dp))
                                                Box(
                                                    Modifier
                                                        .clip(RoundedCornerShape(5.dp))
                                                        .background(appColors.accentSoft)
                                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                                ) {
                                                    Text("常驻", color = appColors.accent, fontSize = 10.sp, maxLines = 1)
                                                }
                                            }
                                        }
                                        Spacer(Modifier.height(3.dp))
                                        Text(
                                            outlineCategoryLabel(item.category),
                                            color = appColors.accent,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val preview = outlinePreviewOf(item)
                                        if (preview.isNotBlank()) {
                                            Spacer(Modifier.height(3.dp))
                                            Text(
                                                preview,
                                                color = appColors.muted,
                                                fontSize = 11.sp,
                                                lineHeight = 16.sp,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                HorizontalDivider(color = appColors.divider)
                            }
                        }
                    }
                }

                // 底部按钮固定，不随大纲列表滚动。
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    if (showCancel) {
                        Box(
                            Modifier
                                .weight(1f)
                                .height(44.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .background(appColors.surface)
                                .uiBorder(1.dp, appColors.divider, RoundedCornerShape(13.dp))
                                .clickable(onClick = onDismiss),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("取消", color = appColors.muted, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                    Box(
                        Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(appColors.accent)
                            .clickable(onClick = onConfirm),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (confirmText == "完成") "$confirmText（${selected.size}）" else confirmText,
                            color = appColors.onAccent,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

/**
 * 记忆检索范围选择弹窗：默认全部章节，章节按分卷折叠。
 * 与大纲选择弹窗一致 —— 整卡按可用高度收紧，列表内部滚动，底部「取消 / 确定」始终留在屏幕内。
 */
@Composable
private fun MemoryScopePickerDialog(
    pick: MemoryScopePick,
    onDismiss: () -> Unit,
    onConfirm: (Set<Long>) -> Unit
) {
    var selected by remember(pick) { mutableStateOf(pick.selected) }
    // 分卷默认全部折叠，用户展开后保持展开
    var expandedVolumes by remember(pick) { mutableStateOf(emptySet<Long>()) }
    val allIds = pick.chapters.map { it.id }.toSet()
    val allSelected = allIds.isNotEmpty() && allIds.all { it in selected }
    val volumeIds = pick.volumes.map { it.id }.toSet()
    val chapterByVolume = pick.chapters.filter { it.volumeId in volumeIds }.groupBy { it.volumeId!! }
    val looseChapters = pick.chapters.filter { it.volumeId == null || it.volumeId !in volumeIds }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        CenteredDialogLayout(onDismissRequest = onDismiss) {
            val maxCardHeight = (maxHeight - 24.dp).coerceAtLeast(200.dp)
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .heightIn(max = maxCardHeight)
                    .clip(RoundedCornerShape(24.dp))
                    .background(overlayColor(appColors.surface))
                    .dialogContentTouchShield()
            ) {
                // 头部：圆形图标 + 标题 + 已选数量 + 关闭
                Row(
                    Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).background(appColors.accentSoft),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.FilterAlt,
                            contentDescription = null,
                            tint = appColors.accent,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Text("选择检索范围", color = appColors.text, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "（已选 ${selected.size}）",
                        color = appColors.muted,
                        fontSize = 14.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "关闭", tint = appColors.muted)
                    }
                }
                Text(
                    "仅显示已向量化的章节；默认全部勾选，分卷已折叠，可整卷勾选，也可单独选择章节。",
                    color = appColors.muted,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                )
                // 列表卡：全选全部章节 + 分卷 / 章节（占满剩余高度，矮屏时自动收缩并内部滚动）
                Column(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .padding(horizontal = 18.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(appColors.surface)
                        .border(1.dp, appColors.accentSoft, RoundedCornerShape(18.dp))
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(appColors.accentSoft)
                            .clickable {
                                selected = if (allSelected) emptySet() else allIds
                            }
                            .padding(horizontal = 14.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GenCheckbox(
                            checked = allSelected,
                            onCheckedChange = { selected = if (allSelected) emptySet() else allIds },
                            boxSize = 22.dp
                        )
                        Spacer(Modifier.width(12.dp))
                        Text("全部章节", color = appColors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.weight(1f))
                        Text(
                            "${selected.size}/${allIds.size}",
                            color = appColors.muted,
                            fontSize = 12.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    HorizontalDivider(color = appColors.divider)
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        pick.volumes.forEach { volume ->
                            val ids = chapterByVolume[volume.id].orEmpty()
                            if (ids.isEmpty()) return@forEach
                            item(key = "v-${volume.id}") {
                                val volumeAll = ids.all { it.id in selected }
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            expandedVolumes = if (volume.id in expandedVolumes) {
                                                expandedVolumes - volume.id
                                            } else {
                                                expandedVolumes + volume.id
                                            }
                                        }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    GenCheckbox(
                                        checked = volumeAll,
                                        onCheckedChange = {
                                            selected = if (volumeAll) {
                                                selected - ids.map { it.id }.toSet()
                                            } else {
                                                selected + ids.map { it.id }
                                            }
                                        },
                                        boxSize = 22.dp
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        volume.title.ifBlank { "未命名分卷" },
                                        color = appColors.text,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "${ids.count { it.id in selected }}/${ids.size}",
                                        color = appColors.muted,
                                        fontSize = 12.sp
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Icon(
                                        if (volume.id in expandedVolumes) Icons.Filled.KeyboardArrowUp
                                        else Icons.Filled.KeyboardArrowDown,
                                        contentDescription = if (volume.id in expandedVolumes) "收起" else "展开",
                                        tint = appColors.muted,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                HorizontalDivider(color = appColors.divider)
                            }
                            if (volume.id in expandedVolumes) {
                                items(ids, key = { "c-${it.id}" }) { chapter ->
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                selected = if (chapter.id in selected) {
                                                    selected - chapter.id
                                                } else {
                                                    selected + chapter.id
                                                }
                                            }
                                            .padding(start = 50.dp, end = 14.dp, top = 11.dp, bottom = 11.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        GenCheckbox(
                                            checked = chapter.id in selected,
                                            onCheckedChange = { checked ->
                                                selected = if (checked) selected + chapter.id
                                                else selected - chapter.id
                                            },
                                            boxSize = 20.dp
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Text(
                                            chapter.title.ifBlank { "未命名章节" },
                                            color = appColors.text,
                                            fontSize = 14.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    HorizontalDivider(color = appColors.divider)
                                }
                            }
                        }
                        looseChapters.forEach { chapter ->
                            item(key = "c-${chapter.id}") {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            selected = if (chapter.id in selected) {
                                                selected - chapter.id
                                            } else {
                                                selected + chapter.id
                                            }
                                        }
                                        .padding(horizontal = 14.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    GenCheckbox(
                                        checked = chapter.id in selected,
                                        onCheckedChange = { checked ->
                                            selected = if (checked) selected + chapter.id
                                            else selected - chapter.id
                                        },
                                        boxSize = 22.dp
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        chapter.title.ifBlank { "未命名章节" },
                                        color = appColors.text,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                HorizontalDivider(color = appColors.divider)
                            }
                        }
                    }
                }
                // 底部：取消 / 确定（未选任何章节时确定置灰）
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(15.dp))
                            .border(1.dp, appColors.accentSoft, RoundedCornerShape(15.dp))
                            .clickable(onClick = onDismiss)
                            .padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("取消", color = appColors.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(15.dp))
                            .background(
                                if (selected.isEmpty()) appColors.accentSoft else appColors.accent
                            )
                            .clickable(enabled = selected.isNotEmpty()) { onConfirm(selected) }
                            .padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("确定", color = if (selected.isEmpty()) appColors.muted else appColors.onAccent, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

/**
 * 大纲条目的预览文本：内容以结构化 JSON 存库，这里解析成「字段名：值」多行文本，
 * 避免把 [OutlineItem.content] 的原始 JSON（形如 [{"n":…,"v":…}]）直接显示给用户。
 * 首项即条目的「显示标签」，已由标题展示，这里只列其余字段。
 */
private fun outlinePreviewOf(item: OutlineItem): String =
    if (isStructuredOutlineContent(item.content)) {
        decodeOutlineFields(item.content)
            .drop(1)
            .joinToString("\n") { (key, value) -> "$key：$value" }
    } else {
        // 旧版纯文本内容整体作为正文预览，不再按冒号硬拆
        item.content.trim()
    }

/** 普通聊天工具多选；选择即沿用现有回调保存，完成按钮仅关闭弹窗。 */
@Composable
private fun AiToolsPickerDialog(
    tools: List<AiToolInfo>,
    selected: Set<String>,
    onToggle: (String) -> Unit,
    onDismiss: () -> Unit
) {
    ChatToolsDialog(
        title = "AI 工具",
        subtitle = "选择允许 AI 在对话中调用的工具",
        summary = "已选择 ${tools.count { it.id in selected }} / ${tools.size} 个工具，选择后自动保存",
        tools = tools.map { ChatToolOption(it.id, it.name, it.description) },
        selected = selected,
        onToggle = onToggle,
        onDismiss = onDismiss,
        confirmText = "完成"
    )
}

/** 导入预览里的一条：[label] 为展示文本，[key] 用于与目标书籍已有条目比对（相同则标注将覆盖） */
private data class ImportPreviewItem(val label: String, val key: String)

/**
 * 手动导入的类型选择弹窗：把当前回答做一次二次解析（旧标记提示词），成功后进入预览确认。
 * 用于模型不支持工具调用、或工具调用失败时的降级。
 */
@Composable
private fun ManualImportDialog(
    outlineAvailable: Boolean,
    chapterAvailable: Boolean,
    loading: Boolean,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("导入") },
        text = {
            Column {
                Text("把这条回答转换成结构化数据，预览确认后再写入。")
                Spacer(Modifier.height(10.dp))
                if (loading) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("正在解析…")
                    }
                } else {
                    if (outlineAvailable) {
                        OutlinedButton(
                            onClick = { onPick(AI_TOOL_WRITE_OUTLINE) },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("写入大纲") }
                        Spacer(Modifier.height(8.dp))
                    }
                    if (chapterAvailable) {
                        OutlinedButton(
                            onClick = { onPick(AI_TOOL_IMPORT_CHAPTER) },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("批量写入章节梗概") }
                    }
                }
            }
        },
        confirmButton = { TextButton(enabled = !loading, onClick = onDismiss) { Text("取消") } }
    )
}

/** 通用导入确认弹窗（写入大纲 / 导入章节梗概共用）：默认写入唯一勾选 / 会话绑定的书；可换书，也可现场新建书籍 */
@Composable
private fun ImportConfirmDialog(
    title: String,
    message: String,
    confirmText: String,
    books: List<Book>,
    groups: List<BookGroup>,
    resolveTarget: suspend () -> Long?,
    onCreateBook: suspend (BookFormResult) -> Long,
    onPickCover: (android.net.Uri, (String?) -> Unit) -> Unit,
    onCreateGroup: suspend (String) -> Long,
    styleLibrary: StyleLibraryState? = null,
    onRetryStyleProfiles: () -> Unit = {},
    items: List<ImportPreviewItem>,
    resolveExisting: suspend (Long) -> Set<String>,
    onConfirm: (Long, Set<Int>) -> Unit,
    onDismiss: () -> Unit,
    aiModels: List<AiModel> = emptyList(),
    aiProviders: List<Provider> = emptyList(),
    aiProviderKeys: List<ProviderKey> = emptyList()
) {
    var targetBookId by remember { mutableStateOf<Long?>(null) }
    var showBookPicker by remember { mutableStateOf(false) }
    var selected by remember(items) { mutableStateOf(items.indices.toSet()) }
    var existingKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(Unit) { targetBookId = resolveTarget() }
    LaunchedEffect(targetBookId, items) {
        existingKeys = targetBookId?.let { resolveExisting(it) } ?: emptySet()
    }
    val targetBook = books.firstOrNull { it.id == targetBookId }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(
                    message,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { showBookPicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        targetBook?.let { "写入到：《${it.title}》" } ?: "选择要写入的书籍",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (items.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "共 ${items.size} 条，已选 ${selected.size} 条",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = {
                            selected = if (selected.size == items.size) emptySet() else items.indices.toSet()
                        }) { Text(if (selected.size == items.size) "全不选" else "全选") }
                    }
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 200.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        items.forEachIndexed { i, item ->
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = i in selected,
                                    onCheckedChange = { on ->
                                        selected = if (on) selected + i else selected - i
                                    }
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        item.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (item.key in existingKeys) {
                                        Text(
                                            "将覆盖同名条目",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = targetBookId != null && selected.isNotEmpty(),
                onClick = { targetBookId?.let { onConfirm(it, selected) } }
            ) { Text(confirmText) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )

    if (showBookPicker) {
        BookPickerDialog(
            books = books,
            groups = groups,
            selectedId = targetBookId,
            aiModels = aiModels,
            aiProviders = aiProviders,
            aiProviderKeys = aiProviderKeys,
            onSelect = { targetBookId = it },
            onCreateBook = onCreateBook,
            onPickCover = onPickCover,
            onCreateGroup = onCreateGroup,
            styleLibrary = styleLibrary,
            onRetryStyleProfiles = onRetryStyleProfiles,
            onDismiss = { showBookPicker = false }
        )
    }
}
