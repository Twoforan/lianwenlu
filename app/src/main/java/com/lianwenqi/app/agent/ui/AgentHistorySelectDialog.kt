package com.lianwenqi.app.agent.ui

import com.lianwenqi.app.ui.theme.uiBorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.agent.data.entity.AgentSession

/** 仅在保存时将选择加入资料；搜索和全选只作用于当前弹窗。 */
@Composable
internal fun AgentHistorySelectDialog(
    sessions: List<AgentSession>,
    selectedIds: Set<Long>,
    onToggle: (Long) -> Unit,
    onSelectAll: (Set<Long>) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
    bookTitle: String? = null,
    currentSessionId: Long? = null
) {
    val colors = agentHistoryPalette()
    var search by rememberSaveable { mutableStateOf("") }
    val query = search.trim()
    val filtered = remember(sessions, query) {
        sessions.filter { query.isEmpty() || it.title.contains(query, ignoreCase = true) }
    }
    val visibleIds = remember(filtered) { filtered.map { it.id }.toSet() }
    val allSelected = visibleIds.isNotEmpty() && visibleIds.all { it in selectedIds }
    val selectedCount = sessions.count { it.id in selectedIds }

    AgentHistoryDialog(onDismiss) {
        // 矮窗口或键盘弹出时，主体可整体滚动，底部操作仍保持可见。
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
        AgentHistoryHeading("历史任务", "选择历史 Agent 会话，保存后加入资料", onDismiss)
        HorizontalDivider(color = colors.line)
        Box(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            AgentHistorySearch(search, { search = it }, "搜索历史会话标题")
        }
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(shape = RoundedCornerShape(14.dp), color = colors.surface, border = uiBorderStroke(1.dp, colors.line)) {
                Column {
                    Row(
                        Modifier.fillMaxWidth().background(colors.soft)
                            .toggleable(
                                value = allSelected, enabled = visibleIds.isNotEmpty(), role = Role.Checkbox,
                                onValueChange = { onSelectAll(visibleIds) }
                            ).padding(horizontal = 13.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AgentHistoryCheck(allSelected)
                        Spacer(Modifier.width(10.dp))
                        Text("全选当前结果", color = colors.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Text("${filtered.count { it.id in selectedIds }} / ${filtered.size}", color = colors.muted, fontSize = 11.sp)
                    }
                    HorizontalDivider(color = colors.line)
                    if (filtered.isEmpty()) {
                        AgentHistoryEmpty(query.isNotEmpty())
                    } else {
                        LazyColumn(Modifier.heightIn(max = 360.dp)) {
                            items(filtered, key = { it.id }) { session ->
                                Row(
                                    Modifier.fillMaxWidth()
                                        .background(if (session.id in selectedIds) colors.soft.copy(alpha = 0.45f) else colors.surface)
                                        .toggleable(value = session.id in selectedIds, role = Role.Checkbox, onValueChange = { onToggle(session.id) })
                                        .padding(horizontal = 13.dp, vertical = 13.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AgentHistoryCheck(session.id in selectedIds)
                                    Spacer(Modifier.width(11.dp))
                                    AgentHistorySessionContent(session, bookTitle, session.id == currentSessionId, Modifier.weight(1f))
                                }
                                HorizontalDivider(color = colors.line, modifier = Modifier.padding(start = 45.dp))
                            }
                        }
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("已选 $selectedCount 个会话", color = colors.accent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.weight(1f))
            Text("保存后生效", color = colors.muted, fontSize = 11.sp)
        }
        }
        HorizontalDivider(color = colors.line)
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AgentHistoryAction("取消", onDismiss, Modifier.weight(1f))
            AgentHistoryAction("保存（$selectedCount）", { onSave(); onDismiss() }, Modifier.weight(1f), primary = true)
        }
    }
}
