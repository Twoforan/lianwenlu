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
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import com.lianwenqi.app.data.isStructuredOutlineContent
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.app.data.entity.outlineCategoryLabel
import com.lianwenqi.app.ui.screens.BookDetailWorkspaceDialog
import com.lianwenqi.app.ui.screens.OutlineCategoryTab
import com.lianwenqi.app.ui.screens.OutlineEditorDialog
import com.lianwenqi.app.ui.screens.OutlineRow
import com.lianwenqi.app.ui.screens.bookDetailColors
import com.lianwenqi.app.ui.screens.outlineContentOf
import com.lianwenqi.app.ui.screens.outlineTitleOf

/** 独立于 AI 回复正文和卡片操作栏，点击后由页面选择相应的预览窗口。 */
@Composable
internal fun AgentContentPreviewButton(
    messageId: Long,
    preview: AgentContentPreview,
    onClick: () -> Unit
) {
    val accent = bookDetailColors().accent
    val label = when (preview.type) {
        AgentContentPreviewType.CONTENT -> "预览本章"
        AgentContentPreviewType.OUTLINE -> "预览大纲"
        else -> "预览梗概"
    }
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        OutlinedButton(
            onClick = onClick,
            modifier = Modifier.testTag("agent_preview_button_$messageId"),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, accent),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = Color.White,
                contentColor = accent
            )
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
    onWriteChapter: ((AgentContentPreview) -> Unit)? = null,
    onPreviewChapter: ((AgentContentPreview) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    require(preview.type != AgentContentPreviewType.CONTENT ||
        (onWriteChapter != null && onPreviewChapter != null)) {
        "正文草稿预览需要显式的写入与阅读预览操作"
    }
    var draft by remember(preview) { mutableStateOf(preview) }
    var category by remember(preview) { mutableStateOf<String?>(null) }
    var editingIndex by remember(preview) { mutableStateOf<Int?>(null) }
    val colors = bookDetailColors()
    val outline = preview.type == AgentContentPreviewType.OUTLINE
    val dismiss = { if (!saving) onDismiss() }
    BookDetailWorkspaceDialog(
        title = when (preview.type) {
            AgentContentPreviewType.CONTENT -> "正文草稿预览"
            else -> if (outline) "大纲预览" else "梗概预览"
        },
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
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (preview.type == AgentContentPreviewType.CONTENT) {
                        OutlinedButton(
                            onClick = dismiss,
                            enabled = !saving,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, colors.divider),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.text),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp),
                            modifier = Modifier.weight(0.75f).heightIn(min = 48.dp).testTag("agent_preview_cancel")
                        ) { Text("取消", fontSize = 12.sp) }
                        OutlinedButton(
                            onClick = { onPreviewChapter?.invoke(draft) },
                            enabled = !saving && draft.text.isNotBlank() && draft.chapterId != null,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, colors.accent),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.accent),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp),
                            modifier = Modifier.weight(1.05f).heightIn(min = 48.dp).testTag("agent_preview_open_reader")
                        ) {
                            Icon(Icons.Filled.Visibility, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (saving) "处理中" else "预览", fontSize = 12.sp, maxLines = 1)
                        }
                        Button(
                            onClick = { onWriteChapter?.invoke(draft) },
                            enabled = !saving && draft.text.isNotBlank() && draft.chapterId != null,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accent,
                                contentColor = if (colors.page.luminance() < 0.5f) colors.page else Color.White,
                                disabledContainerColor = colors.accent.copy(alpha = 0.1f),
                                disabledContentColor = colors.secondary
                            ),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp),
                            modifier = Modifier.weight(1.3f).heightIn(min = 48.dp).testTag("agent_preview_write_chapter")
                        ) {
                            if (saving) {
                                CircularProgressIndicator(Modifier.size(15.dp), strokeWidth = 2.dp,
                                    color = colors.secondary)
                                Spacer(Modifier.width(4.dp))
                            } else {
                                Icon(Icons.Outlined.Save, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                            }
                            Text(if (saving) "处理中" else "写入本章", fontSize = 12.sp, maxLines = 1,
                                fontWeight = FontWeight.SemiBold)
                        }
                    } else {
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
                    OutlineCategoryTab(
                        label = "全部",
                        count = draft.outlineItems.size,
                        selected = category == null,
                        onClick = { category = null },
                        onLongClick = {},
                        modifier = Modifier.testTag("agent_preview_category_all")
                    )
                    categories.forEach { key ->
                        OutlineCategoryTab(
                            label = outlineCategoryLabel(key),
                            count = draft.outlineItems.count { it.category == key },
                            selected = category == key,
                            onClick = { category = key },
                            onLongClick = {},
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
        } else if (preview.type == AgentContentPreviewType.CONTENT) {
            Column(
                Modifier.fillMaxWidth().weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()).padding(20.dp)
                    .testTag("agent_preview_content"),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Outlined.Description, null,
                        Modifier.clip(RoundedCornerShape(12.dp))
                            .background(colors.accent.copy(alpha = 0.08f)).padding(10.dp).size(22.dp),
                        tint = colors.accent)
                    Column {
                        Text("本章正文草稿", color = colors.text, fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold, lineHeight = 22.sp)
                        Text("可编辑；阅读预览不会写入章节，点击“写入本章”后才保存。",
                            color = colors.secondary, fontSize = 12.sp, lineHeight = 20.sp)
                    }
                }
                OutlinedTextField(
                    value = draft.text,
                    onValueChange = { draft = draft.copy(text = it) },
                    enabled = !saving,
                    label = { Text("章节正文") },
                    minLines = 12,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = colors.text, unfocusedTextColor = colors.text,
                        disabledTextColor = colors.text.copy(alpha = 0.65f),
                        focusedLabelColor = colors.accent, unfocusedLabelColor = colors.secondary,
                        focusedBorderColor = colors.accent, unfocusedBorderColor = colors.divider,
                        focusedContainerColor = colors.page, unfocusedContainerColor = colors.page,
                        disabledContainerColor = colors.page, cursorColor = colors.accent
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("agent_preview_content_text"),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(lineHeight = 24.sp)
                )
                Text("${draft.text.length} 字", color = colors.secondary, fontSize = 12.sp,
                    modifier = Modifier.align(Alignment.End).testTag("agent_preview_content_count"))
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
            OutlineEditorDialog(
                categoryKey = item.category,
                categoryLabel = outlineCategoryLabel(item.category),
                initial = OutlineItem(
                    id = index.toLong() + 1L,
                    bookId = 0L,
                    category = item.category,
                    title = item.title,
                    content = item.content
                ),
                loadFields = { emptyList() },
                onSaveFields = {},
                onDismiss = { editingIndex = null },
                onSave = { fields ->
                    val remainsLegacyText = !isStructuredOutlineContent(item.content) && fields.size <= 2
                    val edited = item.copy(
                        title = outlineTitleOf(fields),
                        content = if (remainsLegacyText) fields.getOrNull(1)?.value.orEmpty()
                        else outlineContentOf(fields)
                    )
                    draft = draft.copy(outlineItems = draft.outlineItems.mapIndexed { i, existing ->
                        if (i == index) edited else existing
                    })
                    editingIndex = null
                },
                showTemplateAction = false,
                testTagPrefix = "agent_preview_outline"
            )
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
