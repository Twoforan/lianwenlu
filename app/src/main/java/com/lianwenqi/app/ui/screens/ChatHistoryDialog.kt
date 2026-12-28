package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.BorderStroke
import com.lianwenqi.app.ui.theme.decorativeBorder
import com.lianwenqi.app.ui.theme.uiBorderStroke
import com.lianwenqi.app.ui.components.revealOnIme
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.agent.ui.AgentHistoryAction
import com.lianwenqi.app.agent.ui.AgentHistoryDialog
import com.lianwenqi.app.agent.ui.AgentHistoryHeading
import com.lianwenqi.app.agent.ui.AgentHistoryPill
import com.lianwenqi.app.agent.ui.AgentHistorySearch
import com.lianwenqi.app.agent.ui.agentHistoryPalette
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.BookGroup
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.ChatSession
import com.lianwenqi.app.data.entity.Volume
import com.lianwenqi.app.ui.components.HistoryBookFilter
import com.lianwenqi.app.ui.components.HistoryBookFilters
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 普通聊天沿用 Agent 历史的视觉组件，保留自己的会话和四级筛选。 */
@Composable
internal fun ChatHistoryDialog(
    sessions: List<ChatSession>,
    books: List<Book>,
    groups: List<BookGroup>,
    currentSessionId: Long?,
    filterVolumes: List<Volume>,
    filterChapters: List<Chapter>,
    onLoadFilterContext: (Long?) -> Unit,
    onNew: () -> Unit,
    onOpen: (Long) -> Unit,
    onRename: (Long, String) -> Unit,
    onRebind: (Long, Long, Boolean, Boolean) -> Unit,
    onDelete: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = agentHistoryPalette()
    var search by rememberSaveable { mutableStateOf("") }
    var groupId by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectedBookId by rememberSaveable(groupId) { mutableStateOf<Long?>(null) }
    val bookFilter = remember(groups, books, groupId, selectedBookId) {
        HistoryBookFilter(groups, books, groupId, selectedBookId)
    }
    val bookId = bookFilter.boundBookId
    var volumeId by rememberSaveable(bookId) { mutableStateOf<Long?>(null) }
    var chapterId by rememberSaveable(bookId, volumeId) { mutableStateOf<Long?>(null) }
    var deleting by remember { mutableStateOf<ChatSession?>(null) }
    var actions by remember { mutableStateOf<ChatSession?>(null) }
    var renaming by remember { mutableStateOf<ChatSession?>(null) }
    var pickingBook by remember { mutableStateOf<ChatSession?>(null) }
    val bookById = remember(books) { books.associateBy { it.id } }
    val query = search.trim()
    // 切书加载完成前不展示上一本文本的分卷和章节。
    val volumes = filterVolumes.filter { it.bookId == bookId }
    val chapters = filterChapters.filter { it.bookId == bookId }
    val chapterById = remember(chapters) { chapters.associateBy { it.id } }
    LaunchedEffect(bookId) { onLoadFilterContext(bookId) }
    val filtered = remember(sessions, query, bookFilter, volumeId, chapterId, chapterById) {
        sessions.filter { session ->
            bookFilter.matches(session.bookId) &&
                (volumeId == null || chapterById[session.chapterId]?.volumeId == volumeId) &&
                (chapterId == null || session.chapterId == chapterId) &&
                (query.isEmpty() || session.title.contains(query, ignoreCase = true))
        }
    }

    AgentHistoryDialog(onDismiss = onDismiss) {
        Surface(color = colors.surface) {
            AgentHistoryHeading("历史会话", "回顾对话记录，继续你的创作", onDismiss)
        }
        HorizontalDivider(color = colors.line)
        // 筛选与记录共用一个有界列表，矮屏、大字体或键盘弹出时仍可滚动访问。
        LazyColumn(
            Modifier.weight(1f, fill = false).fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            item(key = "filters") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp)) {
                        AgentHistorySearch(search, { search = it }, "搜索会话标题")
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        HistoryBookFilters(
                            bookFilter, onSelectGroup = { groupId = it }, onSelectBook = { selectedBookId = it }
                        )
                        if (bookId != null) {
                            ChatHistoryFilter(
                                "筛选分卷",
                                listOf<Pair<Long?, String>>(null to "全部分卷") + volumes.map { it.id to it.title },
                                volumeId, onSelect = { volumeId = it }
                            )
                            ChatHistoryFilter(
                                "筛选章节",
                                listOf<Pair<Long?, String>>(null to "全部章节") +
                                    chapters.filter { volumeId == null || it.volumeId == volumeId }.map { it.id to it.title },
                                chapterId, onSelect = { chapterId = it }
                            )
                        }
                    }
                }
            }
            item(key = "records") {
                Column(Modifier.padding(start = 18.dp, end = 16.dp, top = 3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("会话记录", color = colors.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.width(7.dp))
                        Text("${filtered.size}", color = colors.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.weight(1f))
                        Surface(onClick = onNew, shape = RoundedCornerShape(10.dp), color = colors.soft) {
                            Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Add, null, Modifier.size(15.dp), tint = colors.accent)
                                Spacer(Modifier.width(4.dp))
                                Text("新建会话", color = colors.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
            if (filtered.isEmpty()) {
                item(key = "empty") {
                    ChatHistoryEmpty(query.isNotEmpty() || bookFilter.active)
                }
            } else {
                items(filtered, key = { "session-${it.id}" }) { session ->
                    ChatHistoryCard(
                        session, bookById[session.bookId]?.title, session.id == currentSessionId,
                        onOpen = { onOpen(session.id) },
                        onMore = { actions = session },
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }
        }
    }
    actions?.let { target ->
        AgentHistoryDialog(onDismiss = { actions = null }) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                AgentHistoryHeading("会话操作", target.title, { actions = null })
                HorizontalDivider(color = colors.line)
                Column(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    ChatHistoryActionRow("修改名称", "为会话设置更容易识别的名称", Icons.Filled.Edit) {
                        actions = null
                        renaming = target
                    }
                    ChatHistoryActionRow("切换绑定书籍", "更改这段对话关联的书籍", Icons.Filled.SwapHoriz) {
                        actions = null
                        pickingBook = target
                    }
                    ChatHistoryActionRow(
                        "删除", "删除会话及其聊天记录", Icons.Filled.DeleteOutline, destructive = true
                    ) {
                        actions = null
                        deleting = target
                    }
                }
            }
            AgentHistoryAction("取消", { actions = null }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp))
        }
    }
    renaming?.let { target ->
        var title by rememberSaveable(target.id) { mutableStateOf(target.title) }
        AgentHistoryDialog(onDismiss = { renaming = null }) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                AgentHistoryHeading("修改会话名称", "为这次对话起一个容易找到的名字", { renaming = null })
                HorizontalDivider(color = colors.line)
                OutlinedTextField(
                    value = title, onValueChange = { title = it }, singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.revealOnIme().fillMaxWidth().padding(16.dp)
                        .semantics { contentDescription = "会话名称" },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = colors.ink,
                        unfocusedTextColor = colors.ink,
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.line,
                        cursorColor = colors.accent,
                        focusedContainerColor = colors.surface,
                        unfocusedContainerColor = colors.surface
                    )
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AgentHistoryAction("取消", { renaming = null }, Modifier.weight(1f))
                AgentHistoryAction(
                    "保存", { onRename(target.id, title.trim()); renaming = null }, Modifier.weight(1f),
                    primary = true, enabled = title.isNotBlank()
                )
            }
        }
    }
    pickingBook?.let { target ->
        AgentHistoryDialog(onDismiss = { pickingBook = null }) {
            Surface(color = colors.surface) {
                AgentHistoryHeading("切换绑定书籍", "选择「${target.title}」要关联的书籍", { pickingBook = null })
            }
            HorizontalDivider(color = colors.line)
            if (books.isEmpty()) {
                Column(
                    Modifier.weight(1f, fill = false).fillMaxWidth().padding(vertical = 30.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.AutoMirrored.Filled.MenuBook, null, Modifier.size(30.dp), tint = colors.accent)
                    Spacer(Modifier.height(10.dp))
                    Text("暂无可绑定书籍", color = colors.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            } else {
                LazyColumn(
                    Modifier.weight(1f, fill = false).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(books, key = { "bind-book-${it.id}" }) { book ->
                        val isCurrent = target.bookId == book.id
                        Surface(
                            modifier = Modifier.testTag("chat-history-bind-book-${book.id}"),
                            onClick = {
                                if (!isCurrent) onRebind(target.id, book.id, true, false)
                                pickingBook = null
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = if (isCurrent) colors.soft else colors.surface,
                            border = BorderStroke(1.dp, if (isCurrent) colors.accent.copy(alpha = 0.35f) else colors.line.decorativeBorder())
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.AutoMirrored.Filled.MenuBook, null, Modifier.size(18.dp), tint = if (isCurrent) colors.accent else colors.muted)
                                Spacer(Modifier.width(10.dp))
                                Text(book.title, Modifier.weight(1f), color = colors.ink, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (isCurrent) Text("当前", color = colors.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
            AgentHistoryAction("取消", { pickingBook = null }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp))
        }
    }
    deleting?.let { target ->
        AgentHistoryDialog(onDismiss = { deleting = null }) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                AgentHistoryHeading("删除会话", "删除后无法恢复，请确认后操作", { deleting = null })
                HorizontalDivider(color = colors.line)
                Text("将删除「${target.title}」及其聊天记录。", Modifier.padding(18.dp), color = colors.muted, fontSize = 13.sp, lineHeight = 21.sp)
            }
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AgentHistoryAction("取消", { deleting = null }, Modifier.weight(1f))
                AgentHistoryAction("删除", { onDelete(target.id); deleting = null }, Modifier.weight(1f), primary = true, destructive = true)
            }
        }
    }
}

@Composable
private fun ChatHistoryFilter(
    description: String,
    options: List<Pair<Long?, String>>,
    selectedId: Long?,
    onSelect: (Long?) -> Unit
) {
    // 分卷和章节沿用横向标签，选项较多时可以左右滑动。
    Row(
        Modifier
            .fillMaxWidth()
            .semantics { contentDescription = description }
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (id, title) ->
            AgentHistoryPill(title, selectedId == id) { onSelect(id) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatHistoryCard(
    session: ChatSession,
    bookTitle: String?,
    isCurrent: Boolean,
    onOpen: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = agentHistoryPalette()
    val date = remember(session.updatedAt) { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(session.updatedAt)) }
    Surface(
        modifier = modifier.fillMaxWidth().combinedClickable(
            role = Role.Button,
            onClickLabel = "打开会话",
            onLongClickLabel = "会话操作",
            onClick = onOpen,
            onLongClick = onMore
        ).semantics { selected = isCurrent },
        shape = RoundedCornerShape(15.dp), color = colors.surface,
        border = BorderStroke(1.dp, if (isCurrent) colors.accent.copy(alpha = 0.38f) else colors.line.decorativeBorder())
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 13.dp, bottom = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(session.title, color = colors.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Icon(Icons.AutoMirrored.Filled.MenuBook, null, Modifier.size(12.dp), tint = colors.muted)
                    Text(
                        buildString {
                            append(bookTitle ?: if (session.bookId == null) "未绑定书籍" else "原书已删除")
                            if (session.bookId != null) append(if (session.chapterId != null) " · 跟章节" else " · 跟书")
                        },
                        color = colors.muted, fontSize = 11.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(date, color = colors.muted, fontSize = 10.sp)
                    if (isCurrent) {
                        Text(
                            "当前会话", Modifier.background(colors.soft, RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                            color = colors.accent, fontSize = 10.sp, fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
            IconButton(onClick = onMore) {
                Icon(Icons.Filled.MoreHoriz, "会话操作：${session.title}", Modifier.size(21.dp), tint = colors.muted)
            }
        }
    }
}

@Composable
private fun ChatHistoryActionRow(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    destructive: Boolean = false,
    onClick: () -> Unit
) {
    val colors = agentHistoryPalette()
    val tint = if (destructive) MaterialTheme.colorScheme.error else colors.accent
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(13.dp),
        color = colors.surface,
        border = uiBorderStroke(1.dp, colors.line)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(38.dp).background(colors.soft, RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(19.dp), tint = tint)
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = if (destructive) tint else colors.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = colors.muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ChatHistoryEmpty(filtered: Boolean, modifier: Modifier = Modifier) {
    val colors = agentHistoryPalette()
    Column(
        modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 34.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Box(Modifier.size(64.dp).background(colors.soft, RoundedCornerShape(20.dp)), contentAlignment = Alignment.Center) {
            Icon(if (filtered) Icons.Filled.Search else Icons.Filled.History, null, Modifier.size(30.dp), tint = colors.accent)
        }
        Spacer(Modifier.height(16.dp))
        Text(if (filtered) "没有找到匹配的会话" else "暂无聊天会话", color = colors.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(7.dp))
        Text(if (filtered) "试试其他关键词或筛选条件" else "开始一次对话后，会话会保存在这里", color = colors.muted, fontSize = 12.sp, textAlign = TextAlign.Center)
    }
}
