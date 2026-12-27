package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.data.LayoutMode
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.ui.LocalWindowLayout
import com.lianwenqi.app.ui.theme.appColors

internal val settingsTabs = listOf("模型与供应商", "提示词库", "通用")

@Composable
internal fun SettingsSideMenu(tab: Int, select: (Int) -> Unit) {
    Column(Modifier.width(184.dp).verticalScroll(rememberScrollState()).selectableGroup().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        settingsTabs.forEachIndexed { index, label ->
            SideItem(label, tab == index, onClick = { select(index) })
        }
    }
}

@Composable
internal fun LayoutModeDialog(onDismiss: () -> Unit, onSelect: (LayoutMode) -> Unit) {
    val current = LocalWindowLayout.current.mode
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text("界面布局") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                LayoutMode.entries.forEach { mode ->
                    Row(Modifier.fillMaxWidth().selectable(mode == current, role = Role.RadioButton) { onSelect(mode) }
                        .padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = mode == current, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Text(mode.label)
                    }
                }
                Text("自动适配会随旋转和分屏调整布局。强制平板布局会更早展开侧栏，窗口过窄时仍保留单栏。",
                    style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
internal fun SideItem(label: String, selected: Boolean, subtitle: String? = null, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
        .then(if (selected) Modifier.background(appColors.accentSoft) else Modifier)
        .selectable(selected, role = Role.Tab, onClick = onClick).heightIn(min = 48.dp)
        .padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.Center) {
        Text(label, color = if (selected) appColors.accent else appColors.text,
            fontSize = 14.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (!subtitle.isNullOrBlank()) Text(subtitle, color = appColors.muted, fontSize = 12.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Only the session list is conditional. The active conversation stays mounted on resize. */
@Composable
internal fun <T> ChatWorkspace(
    sessions: List<T>, currentId: Long?, books: List<Book>,
    id: (T) -> Long, title: (T) -> String, book: (T) -> Long?,
    onOpen: (Long) -> Unit, onManage: () -> Unit, content: @Composable () -> Unit
) {
    val layout = LocalWindowLayout.current
    Row(Modifier.fillMaxSize()) {
        if (layout.twoPanes) {
            val bookTitles = remember(books) { books.associate { it.id to it.title } }
            Column(Modifier.width((layout.width * .24f).coerceIn(210f, 300f).dp).fillMaxHeight()
                .testTag("session-pane").background(appColors.surface).systemBarsPadding().padding(horizontal = 10.dp)) {
                Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("会话", color = appColors.text, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f))
                    TextButton(onClick = onManage) { Text("管理", color = appColors.accent) }
                }
                if (sessions.isEmpty()) Text("暂无会话", color = appColors.muted, modifier = Modifier.padding(12.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                    items(sessions, key = { id(it) }) { session ->
                        val key = id(session)
                        SideItem(title(session).ifBlank { "新对话" }, key == currentId, bookTitles[book(session)]) {
                            if (key != currentId) onOpen(key)
                        }
                    }
                }
            }
            VerticalDivider(color = appColors.divider)
        }
        Box(Modifier.weight(1f)) { content() }
    }
}
