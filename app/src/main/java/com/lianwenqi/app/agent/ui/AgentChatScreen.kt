package com.lianwenqi.app.agent.ui

import com.lianwenqi.app.agent.data.entity.AgentTaskKind

import com.lianwenqi.app.ui.screens.ChatWorkspace

import com.lianwenqi.app.ui.theme.frostedBackdrop
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.lianwenqi.app.agent.data.agentJson
import com.lianwenqi.app.agent.data.selectAgentConversationMessages
import com.lianwenqi.app.agent.planning.AgentPromptLog
import com.lianwenqi.app.agent.data.entity.AgentMessage
import com.lianwenqi.app.agent.data.entity.AgentMessageKind
import com.lianwenqi.app.agent.data.entity.AgentMessageRole
import com.lianwenqi.app.agent.data.entity.AgentSession
import com.lianwenqi.app.agent.data.entity.AgentTask
import com.lianwenqi.app.agent.data.entity.AgentTaskStatus
import com.lianwenqi.app.agent.data.entity.AgentWorkMode
import com.lianwenqi.app.agent.data.entity.AgentWritePermissionPolicy
import com.lianwenqi.app.agent.data.entity.AgentReferenceMode
import com.lianwenqi.app.agent.preview.AgentContentPreview
import com.lianwenqi.app.agent.preview.AgentContentPreviewCodec
import com.lianwenqi.app.agent.preview.AgentContentPreviewType
import com.lianwenqi.app.agent.preview.AgentGenerationAction
import com.lianwenqi.app.agent.preview.AgentPreviewReaderTarget
import com.lianwenqi.app.agent.model.AgentPlan
import com.lianwenqi.app.agent.model.AgentRiskLevel
import com.lianwenqi.app.data.ChatAttachment
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.BookGroup
import com.lianwenqi.app.data.entity.outlineCategoryLabel
import com.lianwenqi.app.ui.appViewModel
import com.lianwenqi.app.ui.components.ChatToolOption
import com.lianwenqi.app.ui.components.ChatToolsDialog
import com.lianwenqi.app.ui.components.QuickPromptPanel
import com.lianwenqi.app.ui.components.ChatToolbar
import com.lianwenqi.app.ui.components.ChatToolbarAction
import com.lianwenqi.app.ui.components.GenerationOptionsMenu
import com.lianwenqi.app.ui.components.ModelSetupReminder
import com.lianwenqi.app.ui.components.PromptContextUsage
import com.lianwenqi.app.ui.components.PromptDetailDialog
import com.lianwenqi.app.ui.components.PromptDetailEmptyState
import com.lianwenqi.app.ui.components.PromptDetailText
import com.lianwenqi.app.ui.screens.AttachmentPreviewDialog
import com.lianwenqi.app.ui.screens.BookPickerDialog
import com.lianwenqi.app.ui.screens.ChatComposer
import com.lianwenqi.app.ui.screens.ChapterPickerDialog
import com.lianwenqi.app.ui.screens.ChapterOverwriteDialog
import com.lianwenqi.app.ui.screens.ChapterOverwriteTarget
import com.lianwenqi.app.ui.screens.OutlinePickerDialog
import com.lianwenqi.app.ui.screens.TEXT_FILE_MIME_TYPES
import com.lianwenqi.app.ui.screens.PendingAttachmentTray
import com.lianwenqi.app.ui.screens.displayNameOf
import coil.compose.AsyncImage
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** 自动化对话：直接执行任务，保留历史计划书及受控写入记录。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgentChatScreen(
    onModeChange: (String) -> Unit,
    active: Boolean = true,
    onPreviewBook: (Long, Long) -> Unit = { _, _ -> },
    onPreviewDraft: (AgentPreviewReaderTarget) -> Unit = { onPreviewBook(it.bookId, it.chapterId) }
) {
    val vm = appViewModel(key = "agent-main") { AgentChatViewModel(it) }
    val sessions by vm.sessions.collectAsState()
    val currentSession by vm.currentSession.collectAsState()
    val messageSnapshot by vm.messageSnapshot.collectAsState()
    val messages = messageSnapshot.second
    val messagesLoadedSessionId = messageSnapshot.first
    val agentBackgroundImage by vm.agentBackgroundImage.collectAsState()
    val planPublished by vm.planPublished.collectAsState()
    val tasks by vm.tasks.collectAsState()
    val currentTask by vm.currentTask.collectAsState()
    val currentTaskId by vm.currentTaskId.collectAsState()
    val currentPlan by vm.currentPlan.collectAsState()
    val historicalArtifacts by vm.historicalArtifacts.collectAsState()
    val agentTaskModelId by vm.agentTaskModelId.collectAsState()
    val agentContentModelId by vm.agentContentModelId.collectAsState()
    val preferenceRules by vm.preferenceRules.collectAsState()
    val planning by vm.planning.collectAsState()
    val sendingTask by vm.sendingTask.collectAsState()
    val planningTaskId by vm.planningTaskId.collectAsState()
    val planError by vm.planError.collectAsState()
    val planEditError by vm.planEditError.collectAsState()
    val executionNodes by vm.executionNodes.collectAsState()
    val toolExecutions by vm.toolExecutions.collectAsState()
    val activityModelRequests by vm.activityModelRequests.collectAsState()
    val answeredClarifications by vm.answeredClarifications.collectAsState()
    val executingTaskId by vm.executingTaskId.collectAsState()
    val executionError by vm.executionError.collectAsState()
    val liveAssistantResponse by vm.liveAssistantResponse.collectAsState()
    val writeOperations by vm.writeOperations.collectAsState()
    val writePolicy by vm.writePolicy.collectAsState()
    val writeNotice by vm.writeNotice.collectAsState()
    val pendingClarification by vm.pendingClarification.collectAsState()
    val input by vm.input.collectAsState()
    val collapsedMessageIds by vm.collapsedMessageIds.collectAsState()
    val allMessagesCollapsed by vm.allMessagesCollapsed.collectAsState()
    val expandedDuringAllCollapseMessageIds by vm.expandedDuringAllCollapseMessageIds.collectAsState()
    val generationNonStreaming by vm.generationNonStreaming.collectAsState()
    val generationAntiTruncation by vm.generationAntiTruncation.collectAsState()
    val thinkingExpanded by vm.thinkingExpanded.collectAsState()
    val books by vm.books.collectAsState()
    val models by vm.models.collectAsState()
    val providers by vm.providers.collectAsState()
    val providerKeys by vm.providerKeys.collectAsState()
    val modelId by vm.currentModelId.collectAsState()
    val search by vm.searchQuery.collectAsState()
    val filterBookId by vm.filterBookId.collectAsState()
    val currentSessionId by vm.currentSessionId.collectAsState()
    val inspectedTask by vm.inspectedTask.collectAsState()
    val inspectedSession by vm.inspectedSession.collectAsState()
    val inspectedNodes by vm.inspectedNodes.collectAsState()
    val inspectedWrites by vm.inspectedWrites.collectAsState()
    val inspectedRecoveryLogs by vm.inspectedRecoveryLogs.collectAsState()
    val inspectedModelRequests by vm.inspectedModelRequests.collectAsState()

    val prompts by vm.prompts.collectAsState()
    val pendingAttachments by vm.pendingAttachments.collectAsState()
    val novelExtractionOffer by vm.novelExtractionOffer.collectAsState()
    val groups by vm.groups.collectAsState()
    val styleLibrary by vm.styleLibrary.collectAsState()
    val chapters by vm.chapters.collectAsState()
    val volumes by vm.volumes.collectAsState()
    val outline by vm.outline.collectAsState()
    val activeVolumeSummaries by vm.activeVolumeSummaries.collectAsState()
    val selectedChapterSummaryIds by vm.selectedChapterSummaryIds.collectAsState()
    val selectedChapterContentIds by vm.selectedChapterContentIds.collectAsState()
    val selectedVolumeSummaryIds by vm.selectedVolumeSummaryIds.collectAsState()
    val selectedOutlineIds by vm.selectedOutlineIds.collectAsState()
    val contextModes by vm.contextModes.collectAsState()
    val historySelection by vm.historySelection.collectAsState()
    val savedHistoryIds by vm.savedHistoryIds.collectAsState()
    val selectedChapterCount =
        (selectedChapterSummaryIds + selectedChapterContentIds).size
    val scope = rememberCoroutineScope()
    // 聊天区滚动状态提升到页面级：输入框聚焦时也要能滚到最末尾
    val chatScroll = rememberScrollState()

    var showHistory by remember { mutableStateOf(false) }
    var showAgentSettings by remember { mutableStateOf(false) }
    var showPreferenceRules by remember { mutableStateOf(false) }
    var showBookPicker by remember { mutableStateOf(false) }
    var showChapterPicker by remember { mutableStateOf(false) }
    var showOutlinePicker by remember { mutableStateOf(false) }
    var showBookAgentHistory by remember { mutableStateOf(false) }
    var showReferences by remember { mutableStateOf(false) }
    var showWritePolicy by remember { mutableStateOf(false) }
    var showBatchConfirm by remember { mutableStateOf(false) }
    var previewWriteOperationId by remember { mutableStateOf<Long?>(null) }
    var contentPreviewId by remember(currentSessionId) { mutableStateOf<Long?>(null) }
    var previewSaving by remember(currentSessionId) { mutableStateOf(false) }
    var previewError by remember(currentSessionId) { mutableStateOf<String?>(null) }
    var knownPreviewMessageIds by remember(currentSessionId) { mutableStateOf<Set<Long>?>(null) }
    val context = LocalContext.current
    // 普通预览和写入提示只展示本次新增的消息。待确认草稿则以持久化状态为准。
    LaunchedEffect(currentSessionId, messagesLoadedSessionId, messages) {
        val sessionId = currentSessionId ?: return@LaunchedEffect
        if (messagesLoadedSessionId != sessionId) return@LaunchedEffect
        val previews = messages.filter { it.kind == AgentMessageKind.CONTENT_PREVIEW }
        val known = knownPreviewMessageIds
        knownPreviewMessageIds = previews.mapTo(mutableSetOf()) { it.id }
        if (known == null) return@LaunchedEffect
        for (message in previews) {
            if (message.id in known) continue
            val draft = AgentContentPreviewCodec.decode(message.content) ?: continue
            if (draft.type != AgentContentPreviewType.CONTENT) continue
            when (draft.generationAction) {
                AgentGenerationAction.PREVIEW -> if (contentPreviewId == null) contentPreviewId = message.id
                AgentGenerationAction.CONFIRM_OVERWRITE -> Unit
                AgentGenerationAction.WRITTEN -> if (active) android.widget.Toast.makeText(
                    context, "已自动写入《${draft.title}》正文", android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        }
    }
    var renaming by remember { mutableStateOf<AgentSession?>(null) }
    var editingMessageId by remember { mutableStateOf<Long?>(null) }
    var messageDraft by remember { mutableStateOf("") }
    var editingReplyId by remember { mutableStateOf<Long?>(null) }
    var replyDraft by remember { mutableStateOf("") }
    // 待确认删除的消息：点按聊天区域其他位置可取消
    var pendingDeleteId by remember { mutableStateOf<Long?>(null) }
    // 查看某条 Agent 回复提交给模型的完整输入
    var logMessage by remember { mutableStateOf<AgentMessage?>(null) }
    var dismissedClarificationId by remember { mutableStateOf<Long?>(null) }
    // 待确认写入改为弹窗；关闭后保留入口，出现新的写入时重新弹出
    var writeDialogDismissed by remember { mutableStateOf(false) }
    val unresolvedWrites = writeOperations.filter { it.unresolved }
    LaunchedEffect(unresolvedWrites.map { it.id }) {
        if (unresolvedWrites.isNotEmpty()) writeDialogDismissed = false
    }
    var planEditing by remember(currentTaskId) { mutableStateOf(false) }
    var planDraft by remember(currentTaskId) { mutableStateOf<AgentPlan?>(null) }

    // 输入栏：快捷提示词 / 工具列表 / 附件 / 链接
    var showPrompts by remember { mutableStateOf(false) }
    var showTools by remember { mutableStateOf(false) }
    var showWritePolicyMenu by remember { mutableStateOf(false) }
    var showLinkDialog by remember { mutableStateOf(false) }
    var linkInput by remember { mutableStateOf("") }
    var previewAttachment by remember { mutableStateOf<ChatAttachment?>(null) }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let { vm.attachImage(it, displayNameOf(context, it)) }
    }
    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { vm.attachFile(it, displayNameOf(context, it)) }
    }

    val session = currentSession?.takeIf { it.id == currentSessionId }
    val revisionMode by vm.revisionMode.collectAsState()
    val isRevision = currentTask?.taskKind == AgentTaskKind.OUTLINE_REVISION
    var reviewId by remember(currentSessionId) { mutableStateOf<Long?>(null) }
    var repeatAnalysis by remember(currentTaskId) { mutableStateOf<(() -> Unit)?>(null) }
    fun confirmRepeat(action: () -> Unit) { if (isRevision) repeatAnalysis = action else action() }
    repeatAnalysis?.let { action ->
        RevisionConfirmation("重新分析大纲？", "将按原任务的范围重新读取资料并请求模型，可能产生费用。旧清单不会自动写入。", "重新分析",
            { repeatAnalysis = null }, { repeatAnalysis = null; action() })
    }
    reviewId?.let { id -> RevisionReviewDialog(vm.revisions, id) { reviewId = null } }
    RevisionRetryDialog(vm)
    val selectedBookId = session?.bookId ?: filterBookId
    val selectedBookTitle = books.firstOrNull { it.id == selectedBookId }?.title
    val modelSelected = modelId > 0 && models.any { it.id == modelId }
    val executingCurrent = executingTaskId != null && executingTaskId == currentTask?.id
    val recoveringCurrent = currentTask?.status == AgentTaskStatus.RUNNING && !executingCurrent

    ChatWorkspace(
        sessions = sessions, currentId = currentSessionId, books = books,
        id = { it.id }, title = { it.title }, book = { it.bookId },
        onOpen = { vm.openSession(it) }, onManage = { showHistory = true }
    ) {
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = if (appColors.frosted) Color.Transparent else AgentPageBackground,
        topBar = {
            AgentPageHeader(
                bookTitle = selectedBookTitle,
                chapterCount = selectedChapterCount,
                outlineCount = selectedOutlineIds.size,
                hasBook = selectedBookId != null,
                onSettings = { showAgentSettings = true },
                onNewSession = { vm.newSession() },
                onHistory = { showHistory = true },
                onExitAgent = { onModeChange(AgentChatMode.NORMAL) },
                onBook = { showBookPicker = true },
                onChapters = { showChapterPicker = true },
                onOutline = { showOutlinePicker = true },
                onTaskHistory = {
                    val bookSessionIds = sessions
                        .filter { it.bookId == selectedBookId }
                        .map { it.id }.toSet()
                    vm.beginHistorySelection(bookSessionIds)
                    showBookAgentHistory = true
                }
            )
        }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .background(if (appColors.frosted) Color.Transparent else appColors.surface)
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
        ) {

            Box(
                Modifier.weight(1f).fillMaxWidth().background(if (appColors.frosted) Color.Transparent else AgentPageBackground)
            ) {
                if (!modelSelected && messages.isEmpty()) {
                    ModelSetupReminder(
                        message = if (models.isEmpty()) {
                            "还没有配置模型，没有办法开始喵"
                        } else {
                            "还没有选择任务模型，暂时没有办法开始喵"
                        },
                        modifier = Modifier.align(Alignment.Center)
                            .padding(horizontal = 24.dp).widthIn(max = 320.dp)
                            .fillMaxWidth()
                    )
                }
                if (session != null) {
                val autoMode = currentTask?.workMode == AgentWorkMode.AUTO
                // 消息与历史卡片统一按提问轮次选择一个版本。
                val branchMessages = continuousMessages(messages, tasks, currentTask)
                val tasksWithPreviews = branchMessages
                    .filter { it.kind == AgentMessageKind.CONTENT_PREVIEW }
                    .mapNotNull { it.taskId }.toSet()
                val visibleMessages = branchMessages
                    .filterNot { it.kind == AgentMessageKind.CONTENT_PREVIEW }
                    .filterNot { message ->
                        // Plan messages drive the plan card and are not rendered as conversation rows.
                        message.kind == AgentMessageKind.PLAN
                    }
                    .filterNot { message ->
                        // Plan mode has no final summary; hide legacy read-only execution results.
                        message.kind == AgentMessageKind.FINAL_ANSWER &&
                            message.taskId != null &&
                            message.taskId !in tasksWithPreviews &&
                            tasks.any {
                                it.id == message.taskId && it.workMode != AgentWorkMode.AUTO
                            }
                    }
                    .filterNot { message ->
                        // Automatic mode omits system notices.
                        autoMode && message.kind == AgentMessageKind.NOTICE
                    }
                    .filterNot { message ->
                        // Execution lifecycle notices are represented by the execution cards.
                        message.kind == AgentMessageKind.NOTICE &&
                            isExecutionLifecycleNotice(message.content)
                    }
                    .filterNot { message ->
                        // Clarification replies are shown in the thinking chain instead.
                        message.kind == AgentMessageKind.USER_INPUT &&
                            message.content.startsWith(CLARIFICATION_MESSAGE_PREFIX)
                    }
                val previewsByReply = agentPreviewsByReply(branchMessages, visibleMessages, tasks)
                val unansweredPreviews = agentUnansweredPreviewsByTask(branchMessages, visibleMessages, tasks)
                val task = currentTask
                // 同一提问的多个版本：在消息操作栏用 < n/m > 切换，不再单独弹窗展示分支
                val versionTasks = remember(tasks, task) {
                    val rootId = task?.let { it.rootTaskId ?: it.id }
                    if (rootId == null) {
                        emptyList()
                    } else {
                        tasks.filter { it.id == rootId || it.rootTaskId == rootId }
                            .sortedBy { it.createdAt }
                    }
                }
                val versionIndex = versionTasks.indexOfFirst { it.id == task?.id }
                val hasVersions = versionTasks.size > 1

                Box(
                    Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            // 点按聊天区域其他位置：取消待确认的删除
                            pendingDeleteId = null
                        }
                ) {
                    if (!appColors.frosted) agentBackgroundImage?.let { path ->
                        AsyncImage(
                            model = File(path),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(chatScroll)
                    ) {
                    val endedByUser = agentTaskEndedByUser(currentTask)
                    val hasPendingWrites = writeOperations.any { it.unresolved }
                    val recoveringCurrent = currentTask?.status == AgentTaskStatus.RUNNING &&
                        !executingCurrent
                    val activity = remember(
                        currentTask, executionNodes, toolExecutions, activityModelRequests,
                        answeredClarifications, pendingClarification, planning, recoveringCurrent,
                        writeOperations, executingCurrent
                    ) {
                        buildAgentActivityPresentation(
                            task = currentTask,
                            nodes = executionNodes,
                            tools = toolExecutions,
                            modelRequests = activityModelRequests,
                            clarifications = answeredClarifications,
                            pendingQuestion = pendingClarification?.question,
                            planning = planning,
                            recovering = recoveringCurrent,
                            pendingWriteCount = writeOperations.count { it.unresolved },
                            fallbackStatus = if (executingCurrent) "思考中" else null
                        )
                    }
                    val liveThinkingStatus = activity.title.takeIf {
                        activity.state == AgentActivityState.RUNNING ||
                            activity.state == AgentActivityState.WAITING
                    }

                    // 新消息 / 状态变化后自动滚到最下方（等一帧拿到最新内容高度）
                    LaunchedEffect(
                        visibleMessages.size,
                        liveThinkingStatus,
                        executionNodes.size,
                        toolExecutions.size,
                        activityModelRequests.size,
                        writeOperations.size,
                        pendingClarification?.id
                    ) {
                        withFrameNanos { }
                        if (chatScroll.maxValue > 0) {
                            chatScroll.animateScrollTo(chatScroll.maxValue)
                        }
                    }

                    // Agent 回复（最后一条非计划消息）下方提供与普通聊天一致的操作入口
                    val lastAgentReplyId = (
                        visibleMessages.lastOrNull {
                            it.role == AgentMessageRole.ASSISTANT &&
                                it.kind == AgentMessageKind.FINAL_ANSWER
                        } ?: visibleMessages.lastOrNull {
                            it.role == AgentMessageRole.ASSISTANT &&
                                it.kind != AgentMessageKind.PLAN &&
                                it.kind != AgentMessageKind.NOTICE
                        }
                        )?.id
                    // 本轮用户消息之后还没有 Agent 回复时，思考条应作为新一轮回复出现在下方，
                    // 而不是挂在上一条 Agent 回复上
                    val lastUserIndex = visibleMessages.indexOfLast {
                        it.role == AgentMessageRole.USER
                    }
                    val awaitingAgentReply = lastUserIndex >= 0 &&
                        visibleMessages.drop(lastUserIndex + 1)
                            .none { it.role == AgentMessageRole.ASSISTANT }
                    val thinkingUnderLastReply = if (awaitingAgentReply) null else {
                        lastAgentReplyId?.takeIf { replyId ->
                            visibleMessages.any { it.id == replyId && it.taskId == currentTask?.id }
                        }
                    }
                    val beginPlanEdit: () -> Unit = {
                        currentPlan?.let { pv ->
                            planDraft = pv.plan.copy(
                                steps = pv.plan.steps.map {
                                    it.copy(
                                        riskLevel = AgentRiskLevel.normalize(it.riskLevel)
                                    )
                                }
                            )
                            vm.clearPlanEditError()
                            planEditing = true
                        }
                    }
                    // 历史任务的计划书 / 执行过程按轮次插入到各自用户消息之后，默认收起
                    val historyBlocks = run {
                        val byTask = historicalArtifacts.associateBy { it.task.id }
                        val inserted = mutableSetOf<Long>()
                        val afterMessage = mutableMapOf<Int, AgentTaskArtifacts>()
                        visibleMessages.forEachIndexed { index, message ->
                            val taskId = message.taskId ?: return@forEachIndexed
                            if (taskId in inserted) return@forEachIndexed
                            val item = byTask[taskId] ?: return@forEachIndexed
                            val nextTaskId = visibleMessages.getOrNull(index + 1)?.taskId
                            if (nextTaskId != taskId) {
                                afterMessage[index] = item
                                inserted += taskId
                            }
                        }
                        afterMessage to historicalArtifacts.filter { it.task.id !in inserted }
                    }

                    visibleMessages.forEachIndexed { index, message ->
                        AgentMessageRow(
                            message = message,
                            editable = message.kind == AgentMessageKind.USER_INPUT &&
                                message.taskId == currentTask?.id && message.content == currentTask?.userGoal &&
                                !planning && !executingCurrent && !sendingTask,
                            editing = message.role != AgentMessageRole.USER &&
                                editingReplyId == message.id,
                            draft = if (message.role == AgentMessageRole.USER) {
                                messageDraft
                            } else {
                                replyDraft
                            },
                            onDraftChange = {
                                if (message.role == AgentMessageRole.USER) {
                                    messageDraft = it
                                } else {
                                    replyDraft = it
                                }
                            },
                            onCopy = { copyToClipboard(context, message.content) },
                            deletePending = pendingDeleteId == message.id,
                            onDeleteMessage = {
                                if (pendingDeleteId == message.id) {
                                    pendingDeleteId = null
                                    vm.deleteMessage(message.id)
                                } else {
                                    pendingDeleteId = message.id
                                }
                            },
                            onStartEdit = {
                                if (message.role == AgentMessageRole.USER) {
                                    // 用户提问回显到输入框编辑，可同时补充图片 / 文件 / 链接
                                    editingMessageId = message.id
                                    messageDraft = message.content
                                    vm.setInput(message.content)
                                } else {
                                    // 编辑回复使用独立草稿，保留底部尚未发送的提问
                                    editingReplyId = message.id
                                    replyDraft = message.content
                                }
                            },
                            onCancelEdit = {
                                if (message.role == AgentMessageRole.USER) {
                                    editingMessageId = null
                                } else {
                                    editingReplyId = null
                                }
                            },
                            onRegenerate = { confirmRepeat { vm.regenerateUserMessage(message.id) } },
                            onSubmitEdit = {
                                if (message.role == AgentMessageRole.USER) {
                                    confirmRepeat {
                                        vm.editUserMessageAndRegenerate(message.id, messageDraft) {
                                            editingMessageId = null
                                        }
                                    }
                                } else {
                                    vm.updateMessageContent(message.id, replyDraft)
                                    editingReplyId = null
                                }
                            },
                            showAssistantActions = message.id == lastAgentReplyId &&
                                currentTask != null && !planning,
                            canRegenerateAssistant = currentPlan != null && !executingCurrent,
                            canEditPlan = !isRevision && currentPlan != null &&
                                !executingCurrent && !planEditing,
                            onRegenerateAssistant = { confirmRepeat { vm.regeneratePlan() } },
                            onEditPlan = beginPlanEdit,
                            chatStyle = true,
                            showThinkingHeader = message.id == thinkingUnderLastReply,
                            thinkingStatus = if (message.id == thinkingUnderLastReply) {
                                liveThinkingStatus
                            } else {
                                null
                            },
                            thinkingExpanded = thinkingExpanded,
                            onToggleThinkingExpanded = vm::toggleThinkingExpanded,
                            collapsed = agentMessageIsCollapsed(
                                messageId = message.id,
                                allMessagesCollapsed = allMessagesCollapsed,
                                expandedDuringAllCollapseMessageIds = expandedDuringAllCollapseMessageIds,
                                collapsedMessageIds = collapsedMessageIds
                            ),
                            onToggleCollapsed = { vm.toggleMessageCollapsed(message.id) },
                            thinkingNodes = executionNodes,
                            thinkingTools = toolExecutions,
                            activity = activity,
                            onAnswerQuestion = if (pendingClarification != null) {
                                { dismissedClarificationId = null }
                            } else null,
                            onReviewWrites = if (hasPendingWrites) {
                                { writeDialogDismissed = false }
                            } else null,
                            showVersionSwitcher = hasVersions &&
                                message.taskId == task?.id &&
                                message.kind == AgentMessageKind.USER_INPUT,
                            versionIndex = versionIndex + 1,
                            versionCount = versionTasks.size,
                            onPrevVersion = {
                                versionTasks.getOrNull(versionIndex - 1)?.let { vm.openTask(it.id) }
                            },
                            onNextVersion = {
                                versionTasks.getOrNull(versionIndex + 1)?.let { vm.openTask(it.id) }
                            },
                            onViewLog = { logMessage = message },
                            modelName = if (message.role == AgentMessageRole.ASSISTANT &&
                                message.kind != AgentMessageKind.NOTICE
                            ) {
                                remember(message.promptLog, message.taskId, tasks, models) {
                                    agentMessageModelName(
                                        message,
                                        tasks.firstOrNull { it.id == message.taskId },
                                        models
                                    )
                                }
                            } else {
                                ""
                            }
                        )
                        if (message.kind == AgentMessageKind.FINAL_ANSWER && tasks.any {
                            it.id == message.taskId && it.taskKind == AgentTaskKind.OUTLINE_REVISION
                        }) {
                            message.taskId?.let { id -> RevisionReceipt(vm.revisions, id) { reviewId = id } }
                        }
                        AgentContentPreviewButtons(previewsByReply[message.id].orEmpty()) { messageId ->
                            previewError = null
                            contentPreviewId = messageId
                        }
                        historyBlocks.first[index]?.let { item ->
                            key(item.task.id) { AgentHistoryTaskBlock(item) }
                        }
                    }

                    // 没有可见消息的历史任务（例如补充信息已并入思维链）统一补在末尾
                    historyBlocks.second.forEach { item ->
                        key(item.task.id) { AgentHistoryTaskBlock(item) }
                    }

                    val pending = pendingClarification
                    if (pending == null && planning && !autoMode) {
                        AgentPlanningCard(
                            refining = currentPlan?.plan?.needsClarification == false,
                            onStop = vm::cancelPlanning
                        )
                    } else if (currentPlan == null && pending == null &&
                        (!autoMode || (!planning && currentTask?.status == AgentTaskStatus.PLANNING))
                    ) {
                        currentTask?.let { task ->
                            AgentTaskStateCard(
                                task = task,
                                onRetry = vm::retryPlanning,
                                onDelete = { vm.deleteTask(task.id) }
                            )
                        }
                    }

                    if (planError != null) {
                        AgentErrorCard(
                            message = planError ?: "",
                            canRetry = currentTask != null && !planning,
                            onRetry = vm::regeneratePlan,
                            onDismiss = vm::clearPlanError
                        )
                    }

                    val planView = currentPlan
                    val planTask = currentTask
                    if (planView != null && planTask != null &&
                        planTask.workMode != AgentWorkMode.AUTO &&
                        planPublished && pending == null && !planView.plan.needsClarification
                    ) {
                        AgentPlanCard(
                            planView = planView,
                            task = planTask,
                            planning = planning,
                            executing = executingCurrent,
                            hasPendingWrites = writeOperations.any { it.unresolved },
                            branchesAvailable = false,
                            planEditing = planEditing,
                            editingPlan = planDraft,
                            planEditError = planEditError,
                            onPlanChange = { planDraft = it },
                            onStartPlanEdit = beginPlanEdit,
                            onSavePlanEdit = {
                                planDraft?.let { draft ->
                                    vm.saveEditedPlan(draft) { planEditing = false }
                                }
                            },
                            onCancelPlanEdit = {
                                planEditing = false
                                planDraft = null
                                vm.clearPlanEditError()
                            },
                            onOpenBranches = {},
                            onRegenerate = vm::regeneratePlan,
                            onConfirm = vm::confirmPlan,
                            onStartExecution = vm::startReadOnlyExecution,
                            onPauseTask = { vm.pauseTask(planTask.id) },
                            onResumeTask = { vm.resumeTask(planTask.id) },
                            onCancelTask = { vm.cancelTask(planTask.id) },
                            onDeleteTask = { vm.deleteTask(planTask.id) }
                        )
                        // 计划模式没有独立回复气泡：把规划请求的 token / 缓存命中率回显在计划卡下方
                        val planMessage = messages.lastOrNull {
                            it.taskId == planTask.id && it.kind == AgentMessageKind.PLAN
                        }
                        if (planMessage != null) {
                            AgentUsageLine(
                                message = planMessage,
                                modifier = Modifier.padding(horizontal = 14.dp)
                            )
                        }
                    }

                    // 待确认写入改为弹窗展示，执行记录区不再插入提示卡片
                    if (autoMode) {
                        val taskFailed = currentTask?.status == AgentTaskStatus.FAILED
                        // 自动模式：本轮还没有最终回复时，用一张实时卡片回显思考状态
                        if (awaitingAgentReply &&
                            (executingCurrent || recoveringCurrent || planning || hasPendingWrites ||
                                pending != null || currentTask?.status == AgentTaskStatus.PAUSED ||
                                currentTask?.status == AgentTaskStatus.WAITING_CONFIRMATION ||
                                currentTask?.status == AgentTaskStatus.CANCELLED ||
                                currentTask?.status == AgentTaskStatus.COMPLETED ||
                                taskFailed || endedByUser)
                        ) {
                            AutoLiveAssistantCard(
                                status = liveThinkingStatus,
                                nodes = executionNodes,
                                tools = toolExecutions,
                                clarifications = answeredClarifications,
                                thinkingExpanded = thinkingExpanded,
                                onToggleThinkingExpanded = vm::toggleThinkingExpanded,
                                liveResponse = liveAssistantResponse,
                                error = executionError.orEmpty().ifBlank {
                                    if (taskFailed) currentTask?.errorMessage ?: "" else ""
                                },
                                canRecover = taskFailed && !executingCurrent,
                                endedByUser = endedByUser,
                                onRetry = {
                                    if (isRevision) confirmRepeat { vm.regeneratePlan() }
                                    else currentTask?.currentNodeId?.let(vm::retryFailedNode)
                                },
                                onEnd = vm::finishFailedTask,
                                activity = activity,
                                onAnswerQuestion = if (pending != null) {
                                    { dismissedClarificationId = null }
                                } else null,
                                onReviewWrites = if (hasPendingWrites) {
                                    { writeDialogDismissed = false }
                                } else null
                            )
                        }
                    } else {
                        AgentExecutionCard(
                            nodes = executionNodes,
                            toolExecutions = toolExecutions,
                            clarifications = answeredClarifications,
                            executing = executingCurrent,
                            error = executionError,
                            onCancel = vm::cancelExecution,
                            onDismissError = vm::clearExecutionError,
                            onRetryNode = vm::retryFailedNode,
                            onSkipNode = vm::skipFailedNode,
                            onEndTask = vm::finishFailedTask,
                            onContinueWaiting = vm::continueWaitingTask,
                            onEndWaiting = vm::endWaitingTask,
                            recoveryEnabled = currentTask?.status == AgentTaskStatus.FAILED &&
                                !executingCurrent,
                            currentNodeId = currentTask?.currentNodeId,
                            endedByUser = endedByUser
                        )
                    }

                    unansweredPreviews.forEach { (taskId, entries) ->
                        key("saved_previews_$taskId") {
                            Text(
                                text = "已保存的草稿 · ${tasks.firstOrNull { it.id == taskId }?.title.orEmpty()}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
                            )
                            AgentContentPreviewButtons(entries) { messageId ->
                                previewError = null
                                contentPreviewId = messageId
                            }
                        }
                    }

                    if (!modelSelected && messages.isNotEmpty()) {
                        ModelSetupReminder(
                            message = if (models.isEmpty()) {
                                "还没有配置模型，没有办法开始喵"
                            } else {
                                "还没有选择任务模型，暂时没有办法开始喵"
                            },
                            modifier = Modifier.fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 24.dp)
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                }
                if (chatScroll.maxValue > 0) {
                    // 右侧滚动条：显示当前阅读位置，可拖动快速翻阅对话
                    BoxWithConstraints(
                        Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .width(12.dp)
                    ) {
                        val viewport = constraints.maxHeight.toFloat()
                        val density = LocalDensity.current
                        // 约束可能是 Infinity（例如父级可滚动），此时不绘制滚动条，避免 NaN 偏移
                        if (viewport.isFinite() && viewport > 0f) {
                            val minThumb = with(density) { 40.dp.toPx() }
                            val contentHeight = viewport + chatScroll.maxValue.toFloat()
                            val thumbHeight = if (contentHeight > 0f) {
                                (viewport * viewport / contentHeight)
                                    .coerceIn(minThumb.coerceAtMost(viewport), viewport)
                            } else {
                                viewport
                            }
                            val progress = chatScroll.value.toFloat() / chatScroll.maxValue
                            val offsetY = (viewport - thumbHeight) * progress
                            if (offsetY.isFinite() && thumbHeight > 0f) {
                                Box(
                                    Modifier
                                        .offset { IntOffset(0, offsetY.roundToInt()) }
                                        .width(4.dp)
                                        .height(with(density) { thumbHeight.toDp() })
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(
                                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                        )
                                        .pointerInput(viewport, thumbHeight) {
                                            detectDragGestures { change, drag ->
                                                change.consume()
                                                val maxOffset =
                                                    (viewport - thumbHeight).coerceAtLeast(1f)
                                                val delta =
                                                    drag.y / maxOffset * chatScroll.maxValue
                                                scope.launch {
                                                    chatScroll.scrollTo(
                                                        (chatScroll.value + delta).roundToInt()
                                                            .coerceIn(0, chatScroll.maxValue)
                                                    )
                                                }
                                            }
                                        }
                                )
                            }
                        }
                    }
                }
                }
                }
                if (currentSessionId == null || session != null) AgentTaskPanel(
                    sessionId = session?.id ?: 0L,
                    title = session?.title ?: AgentSession.DEFAULT_TITLE,
                    revisionMode = revisionMode,
                    onRevisionMode = vm::setRevisionMode,
                    allCollapsed = allMessagesCollapsed,
                    onToggleAllMessages = {
                        vm.setAllMessagesCollapsed(!allMessagesCollapsed)
                    },
                    onRename = { scope.launch { renaming = vm.draftForMenu() } },
                    onOpenReferences = { scope.launch { if (vm.draftForMenu() != null) showReferences = true } }
                )
            }

            // 两种聊天共用功能栏；Agent 额外提供固定在右侧的写入权限入口。
            ChatToolbar(
                trailingContent = {
                    WritePermissionBadge(
                        policy = writePolicy,
                        onClick = { showWritePolicyMenu = true }
                    )
                }
            ) {
                    // 弹窗被关闭后，保留重新打开的入口
                    pendingClarification
                        ?.takeIf { dismissedClarificationId == it.id }
                        ?.let {
                            AssistChip(
                                onClick = { dismissedClarificationId = null },
                                label = { Text("回答问题") }
                            )
                        }
                    if (unresolvedWrites.isNotEmpty() && writeDialogDismissed) {
                        AgentPendingWritesNotice(
                            count = unresolvedWrites.size,
                            onClick = { writeDialogDismissed = false }
                        )
                    }
                    GenerationOptionsMenu(
                        nonStreaming = generationNonStreaming,
                        antiTruncation = generationAntiTruncation,
                        onNonStreamingChange = vm::setGenerationNonStreaming,
                        onAntiTruncationChange = vm::setGenerationAntiTruncation
                    )
                    ChatToolbarAction(R.drawable.ic_chat_shortcut, "常用提示词", selected = showPrompts) {
                        focusManager.clearFocus()
                        keyboard?.hide()
                        showPrompts = !showPrompts
                    }
                    ChatToolbarAction(R.drawable.ic_chat_tools, "Agent 工具（已全部启用）") {
                        showTools = true
                    }
                    ChatToolbarAction(R.drawable.ic_chat_image, "添加图片") {
                        imagePicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }
                    ChatToolbarAction(R.drawable.ic_chat_file, "添加文件") {
                        filePicker.launch(TEXT_FILE_MIME_TYPES)
                    }
                    ChatToolbarAction(R.drawable.ic_chat_link, "添加链接") {
                        linkInput = ""
                        showLinkDialog = true
                    }
            }

            // 与 AI 聊天共用快捷提示词回显，点选后追加到输入框。
            if (showPrompts) {
                QuickPromptPanel(
                    prompts = prompts,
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

            currentTask?.takeIf { isRevision && it.status in listOf(AgentTaskStatus.RUNNING, AgentTaskStatus.PAUSED) }?.let {
                RevisionProgressLine(vm.revisions, it)
            }
            if (revisionMode && editingMessageId == null) {
                val displayedScope by vm.displayedRevisionScope.collectAsState(null)
                RevisionScopeBar(vm, displayedScope?.takeIf { it.bookId == selectedBookId }, selectedBookTitle, outline, pendingAttachments, input) { showBookPicker = true }
            }
            PendingAttachmentTray(
                attachments = pendingAttachments,
                onPreview = { previewAttachment = it },
                onRemove = vm::removeAttachment
            )

            if (editingMessageId != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "正在编辑消息，发送后将生成新分支",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            editingMessageId = null
                            messageDraft = ""
                            vm.setInput("")
                        }
                    ) { Text("取消") }
                }
            }

            // 运行与暂停状态均使用停止响应式的紧凑图标文字操作。
            val pausedTaskId = currentTask?.takeIf { it.status == AgentTaskStatus.PAUSED }?.id
            if (planning || sendingTask || executingCurrent || recoveringCurrent || pausedTaskId != null) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AgentResponseControls(
                        paused = pausedTaskId != null,
                        onStop = { if (planning) vm.cancelPlanning() else vm.cancelExecution() },
                        onContinue = { pausedTaskId?.let(vm::resumeTask) },
                        onEnd = vm::endWaitingTask
                    )
                }
            }

            ChatComposer(
                value = input,
                onValueChange = vm::setInput,
                placeholder = if (revisionMode && editingMessageId == null) "填写整理要求，或直接使用默认要求" else "说点什么吧……",
                sendEnabled = !planning && !sendingTask && !executingCurrent && modelSelected &&
                    currentSession?.id == currentSessionId &&
                    (input.isNotBlank() || pendingAttachments.isNotEmpty() || (revisionMode && editingMessageId == null)),
                onSend = {
                    focusManager.clearFocus()
                    keyboard?.hide()
                    val editingId = editingMessageId
                    if (editingId != null) {
                        confirmRepeat {
                            vm.submitEditedMessage(editingId) {
                                editingMessageId = null
                                messageDraft = ""
                            }
                        }
                    } else {
                        vm.sendTask()
                    }
                },
                onFocus = {
                    // 点击输入框时滚到对话最末尾，避免停留在历史轮次
                    scope.launch {
                        withFrameNanos { }
                        if (chatScroll.maxValue > 0) {
                            chatScroll.animateScrollTo(chatScroll.maxValue)
                        }
                        // 软键盘弹出后可视区变矮，再补一次确保停在最末尾
                        delay(250)
                        if (chatScroll.maxValue > 0) {
                            chatScroll.animateScrollTo(chatScroll.maxValue)
                        }
                    }
                },
                modifier = Modifier.then(
                    if (appColors.frosted) Modifier.frostedBackdrop().background(appColors.surface) else Modifier
                ).padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }
    }
    }

    // 相邻页也会在拖动中参与绘制，确认写入和正文预览只能在聊天页停稳后弹出。
    if (!active) return

    // Room 按消息顺序提供待确认项，包括不在此页时由后台完成的生成。处理完一条再展示下一条。
    val selection = remember(currentSessionId, messageSnapshot, contentPreviewId) {
        if (messagesLoadedSessionId != currentSessionId) return@remember null
        val requested = contentPreviewId
        val pending = AgentGenerationAction.CONFIRM_OVERWRITE
        messages.firstNotNullOfOrNull { message ->
            if (message.sessionId != currentSessionId || message.kind != AgentMessageKind.CONTENT_PREVIEW ||
                message.role != AgentMessageRole.ASSISTANT) return@firstNotNullOfOrNull null
            if (requested != null && message.id != requested) return@firstNotNullOfOrNull null
            // 先跳过不含待确认标记的长正文，只有解码后的状态才决定是否弹窗。
            if (requested == null && pending.name !in message.content) return@firstNotNullOfOrNull null
            val draft = AgentContentPreviewCodec.decode(message.content) ?: return@firstNotNullOfOrNull null
            if (requested != null || draft.generationAction == pending) message to draft else null
        }
    }
    if (selection != null) {
        val (previewMessage, selectedPreview) = selection
        val previewSessionId = currentSessionId
        var previewSubtitle by remember(previewSessionId, previewMessage.id, selectedPreview.title) {
            mutableStateOf(selectedPreview.title)
        }
        LaunchedEffect(previewSessionId, previewMessage.id, selectedPreview.type, selectedPreview.title) {
            previewSubtitle = selectedPreview.title
            previewSessionId?.let { sessionId ->
                previewSubtitle = when (selectedPreview.type) {
                    com.lianwenqi.app.agent.preview.AgentContentPreviewType.CONTENT ->
                        vm.contentPreviewSubtitle(sessionId, previewMessage.id)
                    com.lianwenqi.app.agent.preview.AgentContentPreviewType.SYNOPSIS ->
                        vm.synopsisPreviewSubtitle(sessionId, previewMessage.id)
                    else -> null
                } ?: selectedPreview.title
            }
        }
        val id = previewMessage.id
        fun submitDraft(action: suspend (Long, Long) -> String?) {
            if (previewSaving) return
            val sessionId = previewMessage.sessionId
            previewSaving = true
            previewError = null
            scope.launch {
                try {
                    val error = action(sessionId, id)
                    if (currentSessionId == sessionId) {
                        previewError = error
                        contentPreviewId = if (error == null) null else id
                    }
                } finally {
                    if (currentSessionId == sessionId) previewSaving = false
                }
            }
        }
        fun writeDraft(edited: AgentContentPreview) = submitDraft { sessionId, messageId ->
            vm.writeContentPreview(sessionId, messageId, edited)
        }
        if (contentPreviewId == null && selectedPreview.generationAction == AgentGenerationAction.CONFIRM_OVERWRITE) key(id) {
            ChapterOverwriteDialog(
                target = ChapterOverwriteTarget.CONTENT,
                chapterTitle = previewSubtitle,
                formatContent = false,
                onDismiss = { submitDraft(vm::dismissContentOverwrite) },
                onConfirm = { writeDraft(selectedPreview) }
            )
        } else key(previewMessage.id) {
        AgentContentPreviewDialog(
            preview = selectedPreview,
            saving = previewSaving,
            error = previewError,
            onDismiss = { if (!previewSaving) contentPreviewId = null },
            onSave = { edited ->
                val sessionId = previewSessionId ?: return@AgentContentPreviewDialog
                if (!previewSaving) {
                    previewSaving = true
                    previewError = null
                    val savingId = previewMessage.id
                    scope.launch {
                        try {
                            val error = when (edited.type) {
                                com.lianwenqi.app.agent.preview.AgentContentPreviewType.OUTLINE ->
                                    vm.writeOutlinePreview(sessionId, savingId, edited)
                                else -> vm.saveContentPreview(sessionId, savingId, edited)
                            }
                            if (currentSessionId == sessionId && contentPreviewId == savingId) {
                                previewError = error
                                if (error == null) contentPreviewId = null
                            }
                        } finally {
                            if (currentSessionId == sessionId) previewSaving = false
                        }
                    }
                }
            },
            subtitle = previewSubtitle,
            onDeleteChapterContent = {
                val sessionId = previewSessionId ?: return@AgentContentPreviewDialog
                if (!previewSaving) {
                    previewSaving = true
                    previewError = null
                    val savingId = previewMessage.id
                    scope.launch {
                        try {
                            val error = vm.clearContentPreview(sessionId, savingId)
                            if (currentSessionId == sessionId && contentPreviewId == savingId) {
                                previewError = error
                                if (error == null) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
                                    if (currentSessionId == sessionId && contentPreviewId == savingId) {
                                        android.widget.Toast.makeText(
                                            context, "本章正文已清空", android.widget.Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            }
                        } finally {
                            if (currentSessionId == sessionId) previewSaving = false
                        }
                    }
                }
            },
            onWriteSynopsis = { edited ->
                val sessionId = previewSessionId ?: return@AgentContentPreviewDialog
                if (!previewSaving) {
                    previewSaving = true
                    previewError = null
                    val savingId = previewMessage.id
                    scope.launch {
                        try {
                            val error = vm.writeSynopsisPreview(sessionId, savingId, edited)
                            if (currentSessionId == sessionId && contentPreviewId == savingId) {
                                previewError = error
                                if (error == null) contentPreviewId = null
                            }
                        } finally {
                            if (currentSessionId == sessionId) previewSaving = false
                        }
                    }
                }
            },
            onDeleteSynopsis = {
                val sessionId = previewSessionId ?: return@AgentContentPreviewDialog
                if (!previewSaving) {
                    previewSaving = true
                    previewError = null
                    val savingId = previewMessage.id
                    scope.launch {
                        try {
                            val error = vm.clearSynopsisPreview(sessionId, savingId)
                            if (currentSessionId == sessionId && contentPreviewId == savingId) {
                                previewError = error
                                if (error == null) contentPreviewId = null
                            }
                        } finally {
                            if (currentSessionId == sessionId) previewSaving = false
                        }
                    }
                }
            },
            onWriteChapter = ::writeDraft,
            onPreviewChapter = { edited ->
                val sessionId = previewSessionId ?: return@AgentContentPreviewDialog
                if (!previewSaving) {
                    previewSaving = true
                    previewError = null
                    val savingId = previewMessage.id
                    scope.launch {
                        try {
                            val saveError = vm.saveContentPreview(sessionId, savingId, edited)
                            if (saveError != null) {
                                if (currentSessionId == sessionId && contentPreviewId == savingId) previewError = saveError
                                return@launch
                            }
                            val target = vm.contentPreviewReaderTarget(sessionId, savingId)
                            if (currentSessionId == sessionId && contentPreviewId == savingId) {
                                contentPreviewId = null
                                onPreviewDraft(target)
                            }
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            if (currentSessionId == sessionId && contentPreviewId == savingId) {
                                previewError = error.message ?: "暂时无法打开本章"
                            }
                        } finally {
                            if (currentSessionId == sessionId) previewSaving = false
                        }
                    }
                }
            }
        )
        }
    }

    novelExtractionOffer?.let { offer ->
        AgentNovelExtractionSheet(
            charCount = offer.charCount,
            bookTitle = selectedBookTitle,
            onStart = vm::startNovelExtraction,
            onSendNormally = vm::sendNovelAsNormalAttachment,
            onDismiss = vm::dismissNovelExtraction,
            onChangeBook = { showBookPicker = true },
            attachments = offer.attachments,
            errorMessage = planError,
            busy = sendingTask || planning
        )
    }

    val clarification = pendingClarification
    if (clarification != null && dismissedClarificationId != clarification.id) {
        AgentClarificationSheet(
            clarification = clarification,
            onDismiss = { dismissedClarificationId = clarification.id },
            onSubmit = { vm.answerClarification(it) }
        )
    }

    if (showLinkDialog) {
        AgentLinkInputDialog(
            value = linkInput,
            onValueChange = { linkInput = it },
            onDismiss = { showLinkDialog = false },
            onConfirm = {
                vm.attachLink(linkInput)
                showLinkDialog = false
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

    logMessage?.let { message ->
        AgentPromptLogDialog(
            content = message.promptLog,
            promptTokens = message.promptTokens,
            contextWindow = models.firstOrNull { it.id == modelId }?.contextWindow ?: 0,
            onDismiss = { logMessage = null }
        )
    }

    if (showTools) {
        AgentToolsDialog(tools = vm.agentTools, onDismiss = { showTools = false })
    }

    if (showWritePolicyMenu) {
        WritePermissionDialog(
            current = writePolicy,
            onSelect = {
                vm.setWritePolicy(it)
                showWritePolicyMenu = false
            },
            onDismiss = { showWritePolicyMenu = false }
        )
    }

    if (showHistory) {
        AgentHistoryScreen(
            sessions = sessions,
            books = books,
            groups = groups,
            search = search,
            onSearchChange = vm::setSearchQuery,
            currentSessionId = currentSessionId,
            onNew = {
                vm.newSession()
                showHistory = false
            },
            onOpen = {
                vm.openSession(it)
                showHistory = false
            },
            onRename = vm::renameSession,
            onDelete = vm::deleteSession,
            onDismiss = { showHistory = false }
        )
    }

    if (showAgentSettings && !showPreferenceRules) {
        AgentModelSettingsDialog(
            models = models,
            providers = providers,
            taskModelId = agentTaskModelId,
            contentModelId = agentContentModelId,
            onSelectTaskModel = vm::setAgentTaskModel,
            onSelectContentModel = vm::setAgentContentModel,
            preferenceRulesState = preferenceRules,
            onManagePreferenceRules = { showPreferenceRules = true },
            onDismiss = { showAgentSettings = false }
        )
    }
    if (showPreferenceRules) {
        AgentPreferenceRulesDialog(
            state = preferenceRules,
            onCreate = vm::createPreferenceRule,
            onUpdate = vm::updatePreferenceRule,
            onSetEnabled = vm::setPreferenceRulesEnabled,
            onDelete = vm::deletePreferenceRules,
            onClearError = vm::clearPreferenceRuleError,
            onRetry = vm::retryPreferenceRules,
            onDismiss = { showPreferenceRules = false }
        )
    }

    if (inspectedTask != null) {
        val inspectedBookTitle = inspectedSession?.bookId?.let { bookId ->
            books.firstOrNull { it.id == bookId }?.title
        }
        AgentTaskDetailDialog(
            task = inspectedTask,
            session = inspectedSession,
            bookTitle = inspectedBookTitle,
            nodes = inspectedNodes,
            writes = inspectedWrites,
            recoveryLogs = inspectedRecoveryLogs,
            modelRequests = inspectedModelRequests,
            onPause = { inspectedTask?.let { vm.pauseTask(it.id) } },
            onResume = { inspectedTask?.let { vm.resumeTask(it.id) } },
            onCancel = { inspectedTask?.let { vm.cancelTask(it.id) } },
            onDelete = {
                inspectedTask?.let { vm.deleteTask(it.id) }
                vm.closeTaskDetails()
            },
            onOpenInChat = vm::openInspectedTaskInChat,
            onDismiss = vm::closeTaskDetails
        )
    }

    if (showChapterPicker && selectedBookId != null) {
        // 仅显示绑定书籍的上下文选择：分卷 + 章节（梗概 / 正文 / 卷梗概）
        AgentChapterContextDialog(
            chapters = chapters,
            volumes = volumes,
            summarySelected = selectedChapterSummaryIds,
            contentSelected = selectedChapterContentIds,
            activeVolumeSummaries = activeVolumeSummaries,
            selectedVolumeSummaryIds = selectedVolumeSummaryIds,
            onToggleAll = vm::toggleAllChapters,
            onToggleSummary = vm::toggleAllSummary,
            onToggleContent = vm::toggleAllContent,
            onToggleVolumeSummaryAll = vm::toggleAllVolumeSummaries,
            onToggleChapterSummary = vm::toggleChapterSummary,
            onToggleChapterContent = vm::toggleChapterContent,
            onToggleVolumeSummary = vm::toggleVolumeSummary,
            onToggleVolumeContent = vm::toggleVolumeContent,
            onToggleVolumeSummaryAsset = vm::toggleVolumeSummaryAsset,
            onDismiss = { showChapterPicker = false }
        )
    }

    if (showOutlinePicker && selectedBookId != null) {
        // 复用普通聊天的大纲选择：搜索、分类筛选与固定底部操作。
        AgentOutlineDialog(
            items = outline,
            selected = selectedOutlineIds,
            onToggleAll = { ids -> vm.toggleAllOutlines(ids) },
            onToggle = vm::toggleOutline,
            onDismiss = { showOutlinePicker = false }
        )
    }

    if (showBookAgentHistory && selectedBookId != null) {
        val bookSessions = sessions.filter { it.bookId == selectedBookId }
        AgentHistorySelectDialog(
            sessions = bookSessions,
            selectedIds = historySelection,
            onToggle = vm::toggleHistorySelection,
            onSelectAll = vm::toggleAllHistorySelection,
            onSave = { vm.saveHistorySelection() },
            onDismiss = { showBookAgentHistory = false },
            bookTitle = books.firstOrNull { it.id == selectedBookId }?.title,
            currentSessionId = currentSessionId
        )
    }

    if (showBookPicker) {
        // 复用普通 AI 聊天的选书弹窗：分组筛选 / 搜索 / 新建书籍 / 现场建组
        BookPickerDialog(
            books = books,
            groups = groups,
            aiModels = models,
            aiProviders = providers,
            aiProviderKeys = providerKeys,
            selectedId = session?.bookId ?: filterBookId,
            onSelect = { bookId ->
                val sessionId = session?.id
                if (novelExtractionOffer != null) {
                    // 拆书确认期间换书只更新绑定，不新建会话或清空待发送正文/附件。
                    if (bookId != null) {
                        if (sessionId != null) vm.bindNovelExtractionBook(sessionId, bookId)
                        else vm.setFilterBook(bookId)
                    }
                } else if (sessionId != null) {
                    vm.bindBook(sessionId, bookId)
                } else {
                    vm.setFilterBook(bookId)
                }
                showBookPicker = false
            },
            onCreateBook = { result -> vm.createBookFull(result) },
            onPickCover = { uri, callback -> scope.launch { callback(vm.pickCover(uri)) } },
            onCreateGroup = { name -> vm.createGroupAndGet(name) },
            styleLibrary = styleLibrary,
            onRetryStyleProfiles = vm::retryStyleProfiles,
            onDismiss = { showBookPicker = false }
        )
    }

    if (showReferences && session != null) {
        val extraRows = buildList {
            chapters.forEach { chapter ->
                if (chapter.id in selectedChapterSummaryIds) {
                    val key = "cs-${chapter.id}"
                    add(
                        AgentSelectedExtraRow(
                            key = key,
                            group = "已选章节",
                            title = chapter.title,
                            detail = "梗概",
                            mode = contextModes[key] ?: AgentReferenceMode.CONTEXT,
                            content = chapter.summary
                        )
                    )
                }
                if (chapter.id in selectedChapterContentIds) {
                    val key = "cc-${chapter.id}"
                    add(
                        AgentSelectedExtraRow(
                            key = key,
                            group = "已选章节",
                            title = chapter.title,
                            detail = "正文",
                            mode = contextModes[key] ?: AgentReferenceMode.CONTEXT,
                            content = chapter.content
                        )
                    )
                }
            }
            activeVolumeSummaries
                .filter { it.id in selectedVolumeSummaryIds }
                .forEach { summary ->
                    val key = "vs-${summary.id}"
                    add(
                        AgentSelectedExtraRow(
                            key = key,
                            group = "已选卷梗概",
                            title = volumes.firstOrNull { it.id == summary.volumeId }?.title ?: "分卷",
                            detail = "卷梗概",
                            mode = contextModes[key] ?: AgentReferenceMode.CONTEXT,
                            content = summary.effectiveContent
                        )
                    )
                }
            outline
                .filter { it.id in selectedOutlineIds }
                .forEach { item ->
                    val key = "ol-${item.id}"
                    add(
                        AgentSelectedExtraRow(
                            key = key,
                            group = "已选大纲",
                            title = "[${outlineCategoryLabel(item.category)}] ${item.title}",
                            detail = "大纲",
                            mode = contextModes[key] ?: AgentReferenceMode.CONTEXT,
                            content = item.content
                        )
                    )
                }
            sessions
                .filter { it.bookId == selectedBookId && it.id in savedHistoryIds }
                .forEach { historySession ->
                    val key = "hist-${historySession.id}"
                    add(
                        AgentSelectedExtraRow(
                            key = key,
                            group = "历史 Agent",
                            title = historySession.title,
                            detail = "Agent 历史会话",
                            mode = contextModes[key] ?: AgentReferenceMode.CONTEXT,
                            content = "历史 Agent 会话：${historySession.title}\n\n" +
                                "当前仅登记会话来源，会话消息内容不注入上下文。"
                        )
                    )
                }
        }
        AgentReferenceScreen(
            sessionId = session.id,
            currentTaskId = currentTaskId,
            extraRows = extraRows,
            onToggleExtraMode = { row ->
                vm.setContextMode(
                    row.key,
                    if (row.mode == AgentReferenceMode.CONTEXT) {
                        AgentReferenceMode.REFERENCE_ONLY
                    } else {
                        AgentReferenceMode.CONTEXT
                    }
                )
            },
            onRemoveExtra = { row ->
                val id = row.key.substringAfter('-').toLongOrNull()
                if (id != null) {
                    when {
                        row.key.startsWith("cs-") -> vm.removeChapterSummary(id)
                        row.key.startsWith("cc-") -> vm.removeChapterContent(id)
                        row.key.startsWith("vs-") -> vm.removeVolumeSummary(id)
                        row.key.startsWith("ol-") -> vm.removeOutline(id)
                        row.key.startsWith("hist-") -> vm.removeSavedHistory(id)
                    }
                }
            },
            onSave = vm::saveContextSelection,
            onDismiss = { showReferences = false }
        )
    }

    if (showWritePolicy) {
        WritePermissionDialog(
            current = writePolicy,
            onSelect = {
                vm.setWritePolicy(it)
                showWritePolicy = false
            },
            onDismiss = { showWritePolicy = false }
        )
    }

    if (showBatchConfirm) {
        AgentWriteBatchConfirmDialog(
            operations = writeOperations,
            onConfirm = {
                vm.approveAllNormalWrites()
                showBatchConfirm = false
            },
            onDismiss = { showBatchConfirm = false }
        )
    }

    previewWriteOperationId?.let { operationId ->
        writeOperations.firstOrNull { it.id == operationId }?.let { operation ->
            AgentWritePreviewDialog(
                operation = operation,
                onApprove = { vm.approveWrite(operation.id) },
                onReject = { vm.rejectWrite(operation.id) },
                onRollback = { vm.rollbackWrite(operation.id) },
                onDismiss = { previewWriteOperationId = null }
            )
        }
    }

    // 待确认写入：弹窗展示；查看详情时让位给预览弹窗
    if (unresolvedWrites.isNotEmpty() && !writeDialogDismissed && previewWriteOperationId == null &&
        !showWritePolicy && !showBatchConfirm
    ) {
        AgentWriteConfirmationDialog(
            operations = unresolvedWrites,
            notice = writeNotice,
            policy = writePolicy,
            onApprove = vm::approveWrite,
            onReject = vm::rejectWrite,
            onApproveAllNormal = { showBatchConfirm = true },
            onOpen = { previewWriteOperationId = it.id },
            onOpenPolicy = { showWritePolicy = true },
            onDismissNotice = vm::clearWriteNotice,
            onDismiss = { writeDialogDismissed = true }
        )
    }

    renaming?.let { target ->
        var title by remember(target.id) { mutableStateOf(target.title) }
        AgentRenameSessionDialog(
            title = title,
            onTitleChange = { title = it },
            onDismiss = { renaming = null },
            onConfirm = {
                vm.renameSession(target.id, title)
                renaming = null
            }
        )
    }
}

/** 历史回复优先使用发送时的模型快照，不跟随当前设置冒充历史模型。 */
private fun agentMessageModelName(
    message: AgentMessage,
    task: AgentTask?,
    models: List<AiModel>
): String {
    val loggedName = runCatching {
        agentJson.decodeFromString(AgentPromptLog.serializer(), message.promptLog).modelName
    }.getOrNull()?.takeIf { it.isNotBlank() }
    if (loggedName != null) return loggedName
    return models.firstOrNull { it.id == task?.modelId }
        ?.let { it.alias.ifBlank { it.name } }
        ?.takeIf { it.isNotBlank() }
        ?: "未知"
}

/**
 * 历史任务的计划书与执行过程。
 *
 * 两张卡片都默认收起、可展开查看；不提供重新生成 / 执行 / 删除等操作。
 */
@Composable
private fun AgentHistoryTaskBlock(item: AgentTaskArtifacts) {
    AgentPlanCard(
        planView = item.planView,
        task = item.task,
        planning = false,
        executing = false,
        readOnly = true,
        onRegenerate = {},
        onConfirm = {},
        onStartExecution = {},
        onPauseTask = {},
        onResumeTask = {},
        onCancelTask = {},
        onDeleteTask = {}
    )
    AgentExecutionCard(
        nodes = item.nodes,
        toolExecutions = item.tools,
        clarifications = item.clarifications,
        executing = false,
        error = null,
        readOnly = true,
        onCancel = {},
        onDismissError = {},
        endedByUser = agentTaskEndedByUser(item.task)
    )
}

/** 每轮只展示所选版本；旧版本保留在存储中，通过版本切换查看。 */
internal fun continuousMessages(
    messages: List<AgentMessage>,
    tasks: List<AgentTask>,
    currentTask: AgentTask?
): List<AgentMessage> = selectAgentConversationMessages(messages, tasks, currentTask)

/** 保留 Agent 的原始日志快照，兼容规划摘要 JSON 与分步骤执行记录。 */
@Composable
private fun AgentPromptLogDialog(
    content: String,
    promptTokens: Int,
    contextWindow: Int,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    PromptDetailDialog(
        title = "提交日志",
        subtitle = "Agent 请求记录 · 长按可选择文字",
        icon = Icons.AutoMirrored.Filled.ReceiptLong,
        onDismiss = onDismiss,
        onCopy = if (content.isNotBlank()) ({ copyToClipboard(context, content) }) else null
    ) {
        PromptContextUsage(promptTokens, contextWindow)
        if (content.isBlank()) {
            PromptDetailEmptyState("本次回复没有记录提交日志")
        } else {
            key(content) {
                PromptDetailText(content)
            }
        }
    }
}

/** 节点级执行状态提示；这些内容统一在执行过程卡片中展示，不再作为对话消息出现 */
private val EXECUTION_NOTICE_PREFIXES = listOf(
    "执行失败（",
    "执行已暂停",
    "执行已取消",
    "执行完毕",
    "任务已取消",
    "任务已结束",
    "任务已从后台恢复，但仍有",
    "等待你确认 "
)

private fun isExecutionLifecycleNotice(content: String): Boolean =
    EXECUTION_NOTICE_PREFIXES.any { content.startsWith(it) }

/** 旧版本把澄清回答写成「补充信息：…」的用户消息，现改为思维链展示 */
private const val CLARIFICATION_MESSAGE_PREFIX = "补充信息："

private fun copyToClipboard(context: Context, text: String) {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        ?: return
    manager.setPrimaryClip(ClipData.newPlainText("Agent 提问", text))
}

/**
 * Agent 工具列表：执行引擎默认启用全部已注册工具，因此这里全部勾选且只读展示。
 * 不显示数字角标，避免与普通聊天的「已勾选工具数」混淆。
 */
@Composable
private fun AgentToolsDialog(tools: List<AgentToolInfo>, onDismiss: () -> Unit) {
    ChatToolsDialog(
        title = "Agent 工具",
        subtitle = "按任务需要自动调用，全部工具均已启用",
        summary = "默认启用全部工具（共 ${tools.size} 个）",
        tools = tools.map { tool ->
            ChatToolOption(
                id = tool.key,
                name = tool.name,
                description = when {
                    tool.key == "generate_chapter_content" -> AGENT_GENERATED_CONTENT_NOTICE
                    tool.key == "update_chapter_content" -> "覆盖章节正文前需逐项确认"
                    tool.generation -> "仅生成草稿，不自动写入"
                    tool.readOnly -> "只读"
                    else -> "按写入权限和操作风险处理"
                }
            )
        },
        selected = tools.mapTo(mutableSetOf()) { it.key },
        onDismiss = onDismiss,
        confirmText = "关闭"
    )
}

/** Agent 章节上下文选择弹窗：与普通 AI 聊天共用统一的选择章节 UI。 */
@Composable
private fun AgentChapterContextDialog(
    chapters: List<com.lianwenqi.app.data.entity.Chapter>,
    volumes: List<com.lianwenqi.app.data.entity.Volume>,
    summarySelected: Set<Long>,
    contentSelected: Set<Long>,
    activeVolumeSummaries: List<com.lianwenqi.app.data.entity.VolumeSummary>,
    selectedVolumeSummaryIds: Set<Long>,
    onToggleAll: () -> Unit,
    onToggleSummary: () -> Unit,
    onToggleContent: () -> Unit,
    onToggleVolumeSummaryAll: () -> Unit,
    onToggleChapterSummary: (Long) -> Unit,
    onToggleChapterContent: (Long) -> Unit,
    onToggleVolumeSummary: (List<Long>) -> Unit,
    onToggleVolumeContent: (List<Long>) -> Unit,
    onToggleVolumeSummaryAsset: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    ChapterPickerDialog(
        chapters = chapters,
        volumes = volumes,
        summarySelected = summarySelected,
        contentSelected = contentSelected,
        activeVolumeSummaries = activeVolumeSummaries,
        selectedVolumeSummaryIds = selectedVolumeSummaryIds,
        focusVolumeId = volumes.firstOrNull()?.id,
        onToggleAll = onToggleAll,
        onToggleSummary = onToggleSummary,
        onToggleContent = onToggleContent,
        onToggleVolumeSummaryAll = onToggleVolumeSummaryAll,
        onToggleChapterSummary = onToggleChapterSummary,
        onToggleChapterContent = onToggleChapterContent,
        onToggleVolumeSummary = { volumeId ->
            onToggleVolumeSummary(chapters.filter { it.volumeId == volumeId }.map { it.id })
        },
        onToggleVolumeContent = { volumeId ->
            onToggleVolumeContent(chapters.filter { it.volumeId == volumeId }.map { it.id })
        },
        onToggleVolumeSummaryAsset = onToggleVolumeSummaryAsset,
        onDismiss = onDismiss
    )
}

/** Agent 大纲选择弹窗：复用普通聊天的大纲选择 UI */
@Composable
private fun AgentOutlineDialog(
    items: List<com.lianwenqi.app.data.entity.OutlineItem>,
    selected: Set<Long>,
    onToggleAll: (Set<Long>) -> Unit,
    onToggle: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    // Agent 与普通聊天共用搜索、分类筛选及固定底部操作布局。
    OutlinePickerDialog(
        items = items,
        selected = selected,
        onToggle = onToggle,
        onToggleAll = onToggleAll,
        onDismiss = onDismiss
    )
}

/** 写入权限入口：沿用设计稿的三档盾牌，始终可在输入前调整。 */
@Composable
private fun WritePermissionBadge(policy: String, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(48.dp)
    ) {
        AgentPermissionIcon(policy, iconSize = 14.dp)
    }
}

@Composable
internal fun WritePermissionDialog(
    current: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AgentWritePolicyDialog(
        current = current,
        onSelect = onSelect,
        onDismiss = onDismiss
    )
}

