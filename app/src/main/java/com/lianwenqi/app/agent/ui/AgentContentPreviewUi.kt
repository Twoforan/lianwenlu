package com.lianwenqi.app.agent.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lianwenqi.app.agent.preview.AgentContentPreview
import com.lianwenqi.app.agent.preview.AgentContentPreviewType
import com.lianwenqi.app.agent.preview.AgentPreviewOutlineItem
import com.lianwenqi.app.appContainer
import com.lianwenqi.app.data.OUTLINE_HEAD_LABEL
import com.lianwenqi.app.data.isStructuredOutlineContent
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.app.data.entity.outlineCategoryLabel
import com.lianwenqi.app.ui.screens.BookDetailWorkspaceDialog
import com.lianwenqi.app.ui.screens.OutlineField
import com.lianwenqi.app.ui.screens.OutlineRow
import com.lianwenqi.app.ui.screens.PagedReader
import com.lianwenqi.app.ui.screens.ReaderBackgroundLayer
import com.lianwenqi.app.ui.screens.ScrollReader
import com.lianwenqi.app.ui.screens.bookDetailColors
import com.lianwenqi.app.ui.screens.outlineContentOf
import com.lianwenqi.app.ui.screens.outlineTitleOf
import com.lianwenqi.app.ui.screens.parseOutlineFields
import com.lianwenqi.app.util.FormatSettings
import com.lianwenqi.app.util.ReaderPageStyle
import com.lianwenqi.app.util.ReaderSettings
import com.lianwenqi.app.util.StyleSettings
import com.lianwenqi.app.util.readerFontFamily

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
    if (preview.type == AgentContentPreviewType.CONTENT) {
        AgentChapterPreview(preview = preview, onBack = onDismiss)
        return
    }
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
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = dismiss,
                        enabled = !saving,
                        modifier = Modifier.testTag("agent_preview_cancel")
                    ) { Text("取消") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { onSave(draft) },
                        enabled = !saving && if (outline) draft.outlineItems.isNotEmpty() else draft.text.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
                        modifier = Modifier.testTag("agent_preview_save")
                    ) {
                        if (saving) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(if (saving) "保存中" else "保存修改")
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
                    .verticalScroll(rememberScrollState()).padding(16.dp)
                    .testTag("agent_preview_synopsis")
            ) {
                OutlinedTextField(
                    value = draft.text,
                    onValueChange = { draft = draft.copy(text = it) },
                    enabled = !saving,
                    label = { Text("梗概") },
                    minLines = 8,
                    modifier = Modifier.fillMaxWidth().testTag("agent_preview_synopsis_text"),
                    textStyle = MaterialTheme.typography.bodyMedium
                )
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

/** 全屏草稿阅读窗口；Agent 仍保留在原 composition，关闭后输入和滚动位置不丢失。 */
@Composable
internal fun AgentChapterPreview(preview: AgentContentPreview, onBack: () -> Unit) {
    val prefs = LocalContext.current.appContainer.prefs
    val rawStyle by prefs.readerStyle.collectAsState(initial = StyleSettings())
    val format by prefs.readerFormat.collectAsState(initial = FormatSettings())
    val settings by prefs.readerSettings.collectAsState(initial = ReaderSettings())
    val fontFamily = remember(rawStyle.fontLabel, settings.importedFonts) {
        readerFontFamily(rawStyle.fontLabel, settings.importedFonts)
    }
    val style = remember(rawStyle, fontFamily) { rawStyle.copy(fontFamily = fontFamily) }
    val chapter = remember(preview) {
        Chapter(id = 1L, bookId = 0L, title = preview.title, content = preview.text)
    }
    var progress by remember(preview) { mutableStateOf(0f to 1) }
    Dialog(
        onDismissRequest = onBack,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = false
        )
    ) {
        Box(Modifier.fillMaxSize().testTag("agent_chapter_preview")) {
            ReaderBackgroundLayer(style = style, reader = settings)
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Row(
                    Modifier.fillMaxWidth().height(56.dp)
                        .background(Color(style.backgroundColor).copy(alpha = 0.96f)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack,
                        modifier = Modifier.testTag("agent_chapter_preview_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回 Agent",
                            tint = Color(style.textColor))
                    }
                    Text(preview.title, Modifier.weight(1f), color = Color(style.textColor),
                        fontSize = 16.sp, fontWeight = FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("草稿预览", Modifier.padding(horizontal = 16.dp),
                        color = Color(style.textColor).copy(alpha = 0.65f), fontSize = 11.sp)
                }
                HorizontalDivider(color = Color(style.textColor).copy(alpha = 0.12f))
                Box(Modifier.fillMaxWidth().weight(1f).testTag("agent_chapter_preview_content")) {
                    key(preview) {
                        if (settings.pageStyle == ReaderPageStyle.SCROLL) {
                            ScrollReader(
                                chapters = listOf(chapter), initialIndex = 0, jumpIndex = 0,
                                jumpTick = 0, navTick = 0, navDir = 0, seekProgress = 0f, seekTick = 0,
                                style = style, format = format,
                                onToggleMenu = {}, onCurrentIndex = {},
                                onProgress = { fraction, pages -> progress = fraction to pages }
                            )
                        } else {
                            PagedReader(
                                chapter = chapter, style = style, format = format,
                                reader = settings, pageStyle = settings.pageStyle,
                                navTick = 0, navDir = 0, seekProgress = 0f, seekTick = 0,
                                previousChapterData = null, nextChapterData = null,
                                onToggleMenu = {}, onPrevChapter = {}, onNextChapter = {},
                                onProgress = { fraction, pages -> progress = fraction to pages }
                            )
                        }
                    }
                    Text(
                        "${(progress.first * 100).toInt()}% · ${progress.second} 页",
                        modifier = Modifier.align(Alignment.BottomEnd)
                            .padding(end = 20.dp, bottom = 28.dp)
                            .testTag("agent_chapter_preview_progress"),
                        color = Color(style.textColor).copy(alpha = 0.6f), fontSize = 10.sp
                    )
                }
            }
        }
    }
}
