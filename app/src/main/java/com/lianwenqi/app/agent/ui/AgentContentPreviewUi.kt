package com.lianwenqi.app.agent.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.agent.preview.AgentContentPreview
import com.lianwenqi.app.agent.preview.AgentContentPreviewType
import com.lianwenqi.app.agent.preview.AgentPreviewOutlineItem
import com.lianwenqi.app.data.OUTLINE_HEAD_LABEL
import com.lianwenqi.app.data.isStructuredOutlineContent
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.app.data.entity.outlineCategoryLabel
import com.lianwenqi.app.ui.screens.BookDetailWorkspaceDialog
import com.lianwenqi.app.ui.screens.OutlineField
import com.lianwenqi.app.ui.screens.OutlineRow
import com.lianwenqi.app.ui.screens.bookDetailColors
import com.lianwenqi.app.ui.screens.outlineContentOf
import com.lianwenqi.app.ui.screens.outlineTitleOf
import com.lianwenqi.app.ui.screens.parseOutlineFields

/** 独立于 AI 回复正文和卡片操作栏，点击后由页面选择相应的预览窗口。 */
@Composable
internal fun AgentContentPreviewButton(
    messageId: Long,
    preview: AgentContentPreview,
    onClick: () -> Unit
) {
    val label = when (preview.type) {
        AgentContentPreviewType.CONTENT -> "预览本章"
        AgentContentPreviewType.OUTLINE -> "预览大纲"
        else -> "预览梗概"
    }
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        OutlinedButton(
            onClick = onClick,
            modifier = Modifier.testTag("agent_preview_button_$messageId"),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(Icons.Filled.Visibility, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(label)
        }
    }
}

/** 保存只回传预览草稿；不创建章节，也不覆盖书籍的大纲或梗概。 */
@Composable
internal fun AgentContentPreviewDialog(
    preview: AgentContentPreview,
    saving: Boolean,
    error: String?,
    onSave: (AgentContentPreview) -> Unit,
    onDismiss: () -> Unit
) {
    // 正文必须由页面先校验真实章节，再进入现有阅读路由；不在这里构造临时章节。
    require(preview.type != AgentContentPreviewType.CONTENT) { "正文预览请使用现有阅读页" }
    var draft by remember(preview) { mutableStateOf(preview) }
    var category by remember(preview) { mutableStateOf<String?>(null) }
    var editingIndex by remember(preview) { mutableStateOf<Int?>(null) }
    val colors = bookDetailColors()
    val outline = preview.type == AgentContentPreviewType.OUTLINE
    val dismiss = { if (!saving) onDismiss() }
    BookDetailWorkspaceDialog(
        title = if (outline) "大纲预览" else "梗概预览",
        subtitle = preview.title,
        onDismissRequest = dismiss,
        footer = {
            Column(Modifier.testTag("agent_preview_footer")) {
                if (!error.isNullOrBlank()) {
                    Text(
                        error,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                            .testTag("agent_preview_error"),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = dismiss,
                        enabled = !saving,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, colors.divider),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.text),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("agent_preview_cancel")
                    ) { Text("取消") }
                    Button(
                        onClick = { onSave(draft) },
                        enabled = !saving && if (outline) draft.outlineItems.isNotEmpty() else draft.text.isNotBlank(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = if (colors.page.luminance() < 0.5f) colors.page else Color.White,
                            disabledContainerColor = colors.accent.copy(alpha = 0.1f),
                            disabledContentColor = colors.secondary
                        ),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("agent_preview_save")
                    ) {
                        if (saving) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp,
                                color = colors.secondary)
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(if (saving) "保存中" else "保存修改", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    ) {
        if (outline) {
            val categories = draft.outlineItems.map { it.category }.distinct()
            Column(Modifier.fillMaxWidth().testTag("agent_preview_outline")) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = category == null,
                        onClick = { category = null },
                        label = { Text("全部 ${draft.outlineItems.size}") },
                        modifier = Modifier.testTag("agent_preview_category_all")
                    )
                    categories.forEach { key ->
                        FilterChip(
                            selected = category == key,
                            onClick = { category = key },
                            label = { Text(outlineCategoryLabel(key)) },
                            modifier = Modifier.testTag("agent_preview_category_$key")
                        )
                    }
                }
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = false)
                        .testTag("agent_preview_outline_list"),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)
                ) {
                    val visible = draft.outlineItems.withIndex()
                        .filter { category == null || it.value.category == category }
                    items(visible, key = { it.index }) { indexed ->
                        val item = indexed.value
                        Column(Modifier.testTag("agent_preview_outline_item_${indexed.index}")) {
                            if (category == null) {
                                Text(outlineCategoryLabel(item.category), color = colors.secondary,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(bottom = 6.dp))
                            }
                            OutlineRow(
                                item = OutlineItem(
                                    id = indexed.index.toLong() + 1L, bookId = 0L,
                                    category = item.category, title = item.title, content = item.content
                                ),
                                onEdit = { if (!saving) editingIndex = indexed.index },
                                onMove = {}, onDelete = {}, onTogglePinned = {}, onToggleUpdatable = {},
                                showManagementActions = false
                            )
                        }
                    }
                }
            }
        } else {
            Column(
                Modifier.fillMaxWidth().weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()).padding(20.dp)
                    .testTag("agent_preview_synopsis"),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Outlined.Description, null,
                        Modifier.clip(RoundedCornerShape(12.dp))
                            .background(colors.accent.copy(alpha = 0.08f)).padding(10.dp).size(22.dp),
                        tint = colors.accent)
                    Column {
                        Text("本章梗概", color = colors.text, fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold, lineHeight = 22.sp)
                        Text("可直接编辑，保存后更新本次预览", color = colors.secondary,
                            fontSize = 12.sp, lineHeight = 20.sp)
                    }
                }
                OutlinedTextField(
                    value = draft.text,
                    onValueChange = { draft = draft.copy(text = it) },
                    enabled = !saving,
                    label = { Text("梗概") },
                    minLines = 8,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = colors.text, unfocusedTextColor = colors.text,
                        disabledTextColor = colors.text.copy(alpha = 0.65f),
                        focusedLabelColor = colors.accent, unfocusedLabelColor = colors.secondary,
                        focusedBorderColor = colors.accent, unfocusedBorderColor = colors.divider,
                        focusedContainerColor = colors.page, unfocusedContainerColor = colors.page,
                        disabledContainerColor = colors.page, cursorColor = colors.accent
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("agent_preview_synopsis_text"),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(lineHeight = 24.sp)
                )
                Text("${draft.text.length} 字", color = colors.secondary, fontSize = 12.sp,
                    modifier = Modifier.align(Alignment.End).testTag("agent_preview_synopsis_count"))
            }
        }
    }
    editingIndex?.let { index ->
        draft.outlineItems.getOrNull(index)?.let { item ->
            AgentPreviewOutlineEditor(
                item = item,
                onDismiss = { editingIndex = null },
                onSave = { edited ->
                    draft = draft.copy(outlineItems = draft.outlineItems.mapIndexed { i, existing ->
                        if (i == index) edited else existing
                    })
                    editingIndex = null
                }
            )
        }
    }
}

/** 复用大纲字段编解码，避免把结构化 JSON 直接交给用户编辑。 */
@Composable
private fun AgentPreviewOutlineEditor(
    item: AgentPreviewOutlineItem,
    onSave: (AgentPreviewOutlineItem) -> Unit,
    onDismiss: () -> Unit
) {
    val structured = remember(item) { isStructuredOutlineContent(item.content) }
    var fields by remember(item) {
        mutableStateOf(
            if (structured) {
                parseOutlineFields(item.content).mapIndexed { index, pair ->
                    OutlineField(if (index == 0) OUTLINE_HEAD_LABEL else pair.first, pair.second)
                }.ifEmpty { listOf(OutlineField(OUTLINE_HEAD_LABEL, item.title)) }
            } else {
                listOf(OutlineField(OUTLINE_HEAD_LABEL, item.title), OutlineField("内容", item.content))
            }
        )
    }
    BookDetailWorkspaceDialog(
        title = "编辑${outlineCategoryLabel(item.category)}",
        subtitle = item.title,
        onDismissRequest = onDismiss,
        footer = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss,
                    modifier = Modifier.testTag("agent_preview_outline_edit_cancel")) { Text("取消") }
                Button(
                    onClick = {
                        onSave(item.copy(
                            title = outlineTitleOf(fields),
                            content = if (structured) outlineContentOf(fields) else fields.getOrNull(1)?.value.orEmpty()
                        ))
                    },
                    enabled = fields.firstOrNull()?.value?.isNotBlank() == true &&
                        fields.drop(1).any { it.value.isNotBlank() },
                    modifier = Modifier.testTag("agent_preview_outline_edit_apply")
                ) { Text("应用修改") }
            }
        }
    ) {
        Column(Modifier.fillMaxWidth().weight(1f, fill = false)
            .verticalScroll(rememberScrollState()).padding(16.dp)
            .testTag("agent_preview_outline_editor"),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            fields.forEachIndexed { index, field ->
                OutlinedTextField(
                    value = field.value,
                    onValueChange = { value ->
                        fields = fields.mapIndexed { i, existing ->
                            if (i == index) existing.copy(value = value) else existing
                        }
                    },
                    label = { Text(field.name) },
                    minLines = if (index == 0) 1 else 3,
                    modifier = Modifier.fillMaxWidth().testTag("agent_preview_outline_field_$index")
                )
            }
        }
    }
}

/** 仅显示打开现有阅读页的校验状态；正文不在 Agent 内另建阅读页面。 */
@Composable
internal fun AgentChapterPreviewStatus(
    title: String,
    loading: Boolean,
    error: String?,
    onDismiss: () -> Unit
) {
    val colors = bookDetailColors()
    BookDetailWorkspaceDialog(
        title = if (loading) "正在打开本章" else "暂时无法预览",
        subtitle = title,
        onDismissRequest = onDismiss,
        footer = {
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()
                .heightIn(min = 48.dp).testTag("agent_chapter_preview_close"),
                colors = ButtonDefaults.textButtonColors(contentColor = colors.accent)) { Text("关闭") }
        }
    ) {
        Row(Modifier.fillMaxWidth().padding(20.dp).testTag("agent_chapter_preview_status"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (loading) CircularProgressIndicator(Modifier.size(20.dp), color = colors.accent, strokeWidth = 2.dp)
            Text(if (loading) "正在核对已保存的正文…" else error.orEmpty(),
                color = colors.secondary, fontSize = 14.sp, lineHeight = 24.sp,
                modifier = Modifier.testTag("agent_chapter_preview_status_text"))
        }
    }
}
