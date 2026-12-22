package com.lianwenqi.app.agent.ui

import com.lianwenqi.app.ui.theme.uiBorderStroke
import com.lianwenqi.app.ui.components.revealOnIme
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.agent.data.entity.AgentSession
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.BookGroup

/** 仅展示独立的 Agent 会话，不混入普通聊天。 */
@Composable
fun AgentHistoryScreen(
    sessions: List<AgentSession>,
    books: List<Book>,
    groups: List<BookGroup>,
    search: String,
    onSearchChange: (String) -> Unit,
    currentSessionId: Long?,
    onNew: () -> Unit,
    onOpen: (Long) -> Unit,
    onRename: (Long, String) -> Unit,
    onDelete: (Long) -> Unit,
    onDismiss: () -> Unit,
    fixedBookId: Long? = null,
    selectionEnabled: Boolean = false,
    selectedIds: Set<Long> = emptySet(),
    onToggleSelect: (Long) -> Unit = {},
    onSelectAll: () -> Unit = {},
    onSaveSelection: (() -> Unit)? = null
) {
    val colors = agentHistoryPalette()
    var renaming by remember { mutableStateOf<AgentSession?>(null) }
    var deleting by remember { mutableStateOf<AgentSession?>(null) }
    var actions by remember { mutableStateOf<AgentSession?>(null) }
    // null=全部书籍，-1=未分组，其余为分组 id。
    var filterGroupId by rememberSaveable { mutableStateOf<Long?>(null) }
    val bookById = remember(books) { books.associateBy { it.id } }
    val query = search.trim()
    val filtered = remember(sessions, fixedBookId, filterGroupId, bookById, query) {
        sessions.filter { session ->
            val book = bookById[session.bookId]
            (fixedBookId == null || session.bookId == fixedBookId) &&
                (fixedBookId != null || when (filterGroupId) {
                    null -> true
                    -1L -> book?.groupId == null
                    else -> book?.groupId == filterGroupId
                }) && (query.isEmpty() || session.title.contains(query, ignoreCase = true))
        }
    }
    val sections = remember(filtered, groups, bookById) {
        val groupNames = groups.associate { it.id to it.name }
        filtered.groupBy { session ->
            when {
                session.bookId == null -> "未绑定书籍"
                else -> bookById[session.bookId]?.groupId?.let { groupNames[it] } ?: "未分组"
            }
        }
    }

    AgentHistoryDialog(onDismiss = onDismiss) {
        Surface(color = colors.surface) {
            AgentHistoryHeading(
                "Agent 历史",
                if (selectionEnabled) "选择需要加入资料的历史会话" else "回顾任务记录，继续你的创作",
                onDismiss
            )
        }
        HorizontalDivider(color = colors.line)
        // 搜索、筛选和记录一起滚动，给键盘弹出后的矮窗口保留可访问空间。
        LazyColumn(
            Modifier.weight(1f, fill = false).fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            item(key = "filters") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp)) {
                        AgentHistorySearch(search, onSearchChange, "搜索 Agent 会话标题")
                    }
                    if (fixedBookId == null) {
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AgentHistoryPill("全部书籍", filterGroupId == null) { filterGroupId = null }
                            AgentHistoryPill("未分组", filterGroupId == -1L) { filterGroupId = -1L }
                            groups.forEach { group ->
                                AgentHistoryPill(group.name, filterGroupId == group.id) { filterGroupId = group.id }
                            }
                        }
                    } else {
                        Text(
                            "仅显示《${bookById[fixedBookId]?.title ?: "本书"}》的 Agent 会话",
                            Modifier.padding(horizontal = 18.dp), color = colors.muted, fontSize = 12.sp,
                            maxLines = 2, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            item(key = "records") {
                Row(
                    Modifier.fillMaxWidth().padding(start = 18.dp, end = 16.dp, top = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("会话记录", color = colors.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(7.dp))
                    Text("${filtered.size}", color = colors.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    if (selectionEnabled) {
                        AgentHistoryPill("全选", false, onSelectAll)
                    } else {
                        Surface(onClick = onNew, shape = RoundedCornerShape(10.dp), color = colors.soft) {
                            Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Add, null, Modifier.size(15.dp), tint = colors.accent)
                                Spacer(Modifier.width(4.dp))
                                Text("新建会话", color = colors.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
            if (filtered.isEmpty()) {
                item(key = "empty") {
                    AgentHistoryEmpty(query.isNotEmpty() || filterGroupId != null)
                }
            } else {
                sections.forEach { (section, rows) ->
                    if (fixedBookId == null) {
                        item(key = "header-$section") {
                            Text(
                                "$section · ${rows.size}", Modifier.padding(start = 18.dp, end = 16.dp, top = 8.dp, bottom = 2.dp),
                                color = colors.muted, fontSize = 11.sp, fontWeight = FontWeight.Medium
                            )
                        }
                    }
                    items(rows, key = { "session-${it.id}" }) { session ->
                        AgentSessionCard(
                            session, bookById[session.bookId]?.title, session.id == currentSessionId,
                            onOpen = { onOpen(session.id) }, onMore = { actions = session },
                            onRename = { renaming = session }, onDelete = { deleting = session }, selectionEnabled = selectionEnabled,
                            selected = session.id in selectedIds, onToggleSelect = { onToggleSelect(session.id) },
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    }
                }
            }
        }
        if (selectionEnabled && onSaveSelection != null) {
            HorizontalDivider(color = colors.line)
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AgentHistoryAction("取消", onDismiss, Modifier.weight(1f))
                AgentHistoryAction("保存（${selectedIds.size}）", { onSaveSelection(); onDismiss() }, Modifier.weight(1f), primary = true)
            }
        }
    }
    actions?.let { target ->
        AgentHistoryDialog(onDismiss = { actions = null }) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).testTag("agent-history-actions")) {
                AgentHistoryHeading("会话操作", target.title, { actions = null })
                HorizontalDivider(color = colors.line)
                Column(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    AgentHistoryMenuActionRow("打开", "继续这次 Agent 任务", Icons.AutoMirrored.Filled.ArrowForward) {
                        actions = null
                        onOpen(target.id)
                    }
                    AgentHistoryMenuActionRow("改名", "为任务设置更容易识别的名称", Icons.Filled.Edit) {
                        actions = null
                        renaming = target
                    }
                    AgentHistoryMenuActionRow(
                        "删除", "删除会话及其 Agent 消息", Icons.Filled.DeleteOutline, destructive = true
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
                AgentHistoryHeading("修改会话标题", "为这次创作起一个容易找到的名字", { renaming = null })
                HorizontalDivider(color = colors.line)
                OutlinedTextField(
                    value = title, onValueChange = { title = it }, singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.revealOnIme().fillMaxWidth().padding(16.dp)
                        .semantics { contentDescription = "会话标题" },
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
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AgentHistoryAction("取消", { renaming = null }, Modifier.weight(1f))
                AgentHistoryAction("保存", { onRename(target.id, title.trim()); renaming = null }, Modifier.weight(1f), primary = true, enabled = title.isNotBlank())
            }
        }
    }
    deleting?.let { target ->
        AgentHistoryDialog(onDismiss = { deleting = null }) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                AgentHistoryHeading("删除 Agent 会话", "删除后无法恢复，请确认后操作", { deleting = null })
                HorizontalDivider(color = colors.line)
                Text(
                    "将删除「${target.title}」及其 Agent 消息、资料引用。不会影响普通聊天、书籍、章节、大纲或文风数据。",
                    Modifier.padding(18.dp), color = colors.muted, fontSize = 13.sp, lineHeight = 21.sp
                )
            }
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AgentHistoryAction("取消", { deleting = null }, Modifier.weight(1f))
                AgentHistoryAction("删除", { onDelete(target.id); deleting = null }, Modifier.weight(1f), primary = true, destructive = true)
            }
        }
    }
}

@Composable
private fun AgentSessionCard(
    session: AgentSession,
    bookTitle: String?,
    isCurrent: Boolean,
    onOpen: () -> Unit,
    onMore: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    selectionEnabled: Boolean,
    selected: Boolean,
    onToggleSelect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = agentHistoryPalette()
    val border = if (isCurrent || selected) colors.accent.copy(alpha = 0.38f) else colors.line
    val content: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 13.dp, bottom = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            if (selectionEnabled) {
                AgentHistoryCheck(selected)
                Spacer(Modifier.width(12.dp))
            }
            AgentHistorySessionContent(session, bookTitle, isCurrent, Modifier.weight(1f))
            if (!selectionEnabled) {
                IconButton(onClick = onMore) {
                    Icon(Icons.Filled.MoreHoriz, "会话操作：${session.title}", Modifier.size(21.dp), tint = colors.muted)
                }
            } else Spacer(Modifier.width(12.dp))
        }
    }
    if (selectionEnabled) {
        Surface(
            modifier = modifier.fillMaxWidth().toggleable(value = selected, role = Role.Checkbox, onValueChange = { onToggleSelect() }),
            shape = RoundedCornerShape(15.dp), color = colors.surface, border = uiBorderStroke(1.dp, border), content = content
        )
    } else {
        Surface(
            onClick = onOpen, modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(15.dp),
            color = colors.surface, border = uiBorderStroke(1.dp, border), content = content
        )
    }
}

@Composable
private fun AgentHistoryMenuActionRow(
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
