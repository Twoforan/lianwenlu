package com.lianwenqi.app.agent.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.agent.preview.AgentContentPreview
import com.lianwenqi.app.agent.preview.AgentPreviewOutlineItem
import com.lianwenqi.app.data.entity.OutlineCategory
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.app.data.entity.outlineCategoryLabel
import com.lianwenqi.app.data.isStructuredOutlineContent
import com.lianwenqi.app.ui.components.CenteredDialog
import com.lianwenqi.app.ui.components.dialogContentTouchShield
import com.lianwenqi.app.ui.screens.BookDetailActionMenu
import com.lianwenqi.app.ui.screens.BookDetailWorkspaceDialog
import com.lianwenqi.app.ui.screens.OutlineEditorDialog
import com.lianwenqi.app.ui.screens.OutlineRow
import com.lianwenqi.app.ui.screens.bookDetailColors
import com.lianwenqi.app.ui.screens.outlineContentOf
import com.lianwenqi.app.ui.screens.outlineTitleOf

/** 大纲草稿使用独立的固定头尾弹窗，分类和节点编辑都只作用于本次预览。 */
@Composable
internal fun AgentOutlinePreviewDialog(
    preview: AgentContentPreview,
    saving: Boolean,
    error: String?,
    onConfirmWrite: (AgentContentPreview) -> Unit,
    onDismiss: () -> Unit
) {
    // 本地 key 不随删除后的列表下标变化，避免把展开状态转移给下一张卡片。
    var draftItems by remember(preview) {
        mutableStateOf(preview.outlineItems.mapIndexed { index, item -> index to item })
    }
    val categories = remember(preview) {
        (preview.outlineItems.map { it.category } + OutlineCategory.entries.map { it.name }).distinct()
    }
    var category by remember(preview) { mutableStateOf<String?>(null) }
    var editingKey by remember(preview) { mutableStateOf<Int?>(null) }
    var movingKey by remember(preview) { mutableStateOf<Int?>(null) }
    var deletingKey by remember(preview) { mutableStateOf<Int?>(null) }
    fun updateItem(key: Int, transform: (AgentPreviewOutlineItem) -> AgentPreviewOutlineItem) {
        if (!saving) draftItems = draftItems.map { (id, item) ->
            id to if (id == key) transform(item) else item
        }
    }
    val colors = bookDetailColors()
    val dark = colors.page.luminance() < 0.5f
    val density = LocalDensity.current
    val fontScale = density.fontScale.coerceIn(1f, 1.5f)
    val actionHeight = maxOf(48.dp, with(density) { 18.sp.toDp() } + 24.dp)
    val categoryCounts = remember(draftItems) {
        draftItems.groupingBy { it.second.category }.eachCount()
    }
    val visibleItems = remember(draftItems, category) {
        draftItems.filter { category == null || it.second.category == category }
    }
    val dismiss = { if (!saving) onDismiss() }
    val canWrite = !saving && draftItems.isNotEmpty()
    val onAccent = if (dark) colors.page else Color.White
    val buttonShape = RoundedCornerShape(13.dp)

    CenteredDialog(
        onDismissRequest = dismiss,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
    ) {
        val compact = maxHeight < 420.dp
        Surface(
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth()
                .height(minOf(maxHeight, (604 * fontScale).dp))
                .dialogContentTouchShield().testTag("agent_preview_outline_dialog"),
            shape = RoundedCornerShape(10.dp),
            color = colors.page,
            contentColor = colors.text,
            border = BorderStroke(1.dp, colors.divider)
        ) {
            Column {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = if (compact) 67.dp else 79.dp)
                        .padding(start = 15.dp, top = if (compact) 8.dp else 14.dp,
                            end = 4.dp, bottom = if (compact) 8.dp else 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        Modifier.size(if (compact) 40.dp else 48.dp).background(
                            Brush.linearGradient(
                                if (dark) listOf(Color(0xFF38304E), Color(0xFF302A4D))
                                else listOf(Color(0xFFEEEAFF), Color(0xFFE5E2FF))
                            ),
                            RoundedCornerShape(15.dp)
                        ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.FormatListBulleted, null,
                            Modifier.size(24.dp), tint = colors.accent)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("大纲预览", color = colors.text, fontSize = 21.sp, lineHeight = 30.sp,
                            fontWeight = FontWeight.Bold)
                        Text(preview.title, Modifier.padding(top = 3.dp),
                            color = if (dark) colors.secondary else Color(0xFF8B93A5),
                            fontSize = 10.sp, lineHeight = 16.sp, maxLines = 2,
                            overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = dismiss, enabled = !saving,
                        modifier = Modifier.testTag("agent_preview_outline_close")) {
                        Icon(Icons.Outlined.Close, "关闭", Modifier.size(18.dp), tint = colors.secondary)
                    }
                }
                HorizontalDivider(color = colors.divider)
                Column(Modifier.fillMaxWidth().weight(1f).testTag("agent_preview_outline")) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                            .selectableGroup().padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AgentOutlinePreviewCategory(
                            label = "全部", count = draftItems.size,
                            selected = category == null, onClick = { category = null },
                            modifier = Modifier.testTag("agent_preview_category_all")
                        )
                        categories.forEach { key ->
                            AgentOutlinePreviewCategory(
                                label = outlineCategoryLabel(key), count = categoryCounts[key] ?: 0,
                                selected = category == key, onClick = { category = key },
                                modifier = Modifier.testTag("agent_preview_category_$key")
                            )
                        }
                    }
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f)
                            .testTag("agent_preview_outline_list"),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 16.dp)
                    ) {
                        if (visibleItems.isEmpty()) {
                            item(key = "empty") {
                                Box(Modifier.fillMaxWidth().padding(vertical = 36.dp)
                                    .testTag("agent_preview_outline_empty"), contentAlignment = Alignment.Center) {
                                    Text(if (draftItems.isEmpty()) "暂无大纲条目，可取消预览" else "该标签下暂无大纲条目",
                                        color = colors.secondary, fontSize = 12.sp)
                                }
                            }
                        }
                        items(visibleItems, key = { it.first }) { (key, item) ->
                            Box(Modifier.testTag("agent_preview_outline_item_$key")) {
                                OutlineRow(
                                    item = OutlineItem(
                                        id = key.toLong() + 1L, bookId = 0L,
                                        category = item.category, title = item.title, content = item.content,
                                        pinned = item.pinned, updatable = item.updatable
                                    ),
                                    onEdit = { if (!saving) editingKey = key },
                                    onMove = { if (!saving) movingKey = key },
                                    onDelete = { if (!saving) deletingKey = key },
                                    onTogglePinned = { updateItem(key) { it.copy(pinned = !it.pinned) } },
                                    onToggleUpdatable = { updateItem(key) { it.copy(updatable = !it.updatable) } }
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(color = colors.divider)
                BoxWithConstraints(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp,
                        bottom = if (compact) 8.dp else 22.dp)
                        .testTag("agent_preview_footer")
                ) {
                    // 先给操作行和分类/列表留空间，长错误只能占用剩余高度。
                    val errorHeight = (maxHeight - actionHeight - if (compact) 80.dp else 120.dp)
                        .coerceIn(0.dp, 88.dp)
                    Column {
                        if (!error.isNullOrBlank() && errorHeight > 0.dp) {
                            Text(error,
                                modifier = Modifier.fillMaxWidth().heightIn(max = errorHeight)
                                    .verticalScroll(rememberScrollState()).padding(bottom = 8.dp)
                                    .testTag("agent_preview_error"),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall)
                        }
                        Row(Modifier.fillMaxWidth().heightIn(min = actionHeight),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(
                                onClick = dismiss, enabled = !saving,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("agent_preview_cancel"),
                                shape = buttonShape,
                                border = BorderStroke(1.dp, colors.divider),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = if (dark) colors.secondary else Color(0xFF70788A)
                                ),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp)
                            ) { Text("取消", fontSize = 12.sp, lineHeight = 18.sp) }
                            Button(
                                onClick = { onConfirmWrite(preview.copy(outlineItems = draftItems.map { it.second })) }, enabled = canWrite,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                    .shadow(if (canWrite) 7.dp else 0.dp, buttonShape,
                                        ambientColor = colors.accent.copy(alpha = 0.23f),
                                        spotColor = colors.accent.copy(alpha = 0.23f))
                                    .clip(buttonShape)
                                    .background(
                                        Brush.linearGradient(listOf(colors.accent,
                                            if (dark) Color(0xFFB3A9FF) else Color(0xFF8376F1))),
                                        alpha = if (canWrite) 1f else 0.45f
                                    ).testTag("agent_preview_save"),
                                shape = buttonShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.Transparent, contentColor = onAccent,
                                    disabledContainerColor = Color.Transparent,
                                    disabledContentColor = onAccent.copy(alpha = 0.8f)
                                ),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp)
                            ) {
                                Text(if (saving) "写入中" else "确认写入", fontSize = 12.sp, lineHeight = 18.sp)
                                Spacer(Modifier.width(6.dp))
                                if (saving) CircularProgressIndicator(Modifier.size(14.dp), color = onAccent, strokeWidth = 2.dp)
                                else Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(15.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    movingKey?.let { key ->
        draftItems.firstOrNull { it.first == key }?.second?.let { item ->
            BookDetailActionMenu(
                title = "移动「${item.title}」到其他标签",
                actions = categories.filter { it != item.category }.map { target ->
                    outlineCategoryLabel(target) to {
                        updateItem(key) { it.copy(category = target) }
                        if (category != null) category = target
                        movingKey = null
                    }
                },
                onDismiss = { movingKey = null }
            )
        }
    }

    deletingKey?.let { key ->
        draftItems.firstOrNull { it.first == key }?.second?.let { item ->
            BookDetailWorkspaceDialog(
                title = "删除大纲条目",
                subtitle = item.title,
                onDismissRequest = { deletingKey = null },
                footer = {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = { deletingKey = null }, enabled = !saving,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                .testTag("agent_preview_outline_delete_cancel")) { Text("取消") }
                        Button(onClick = {
                            if (!saving) draftItems = draftItems.filterNot { it.first == key }
                            deletingKey = null
                        }, enabled = !saving,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                .testTag("agent_preview_outline_delete_confirm")) { Text("删除") }
                    }
                }
            ) {
                Text("从本次草稿中删除「${item.title}」？确认写入时仅写入剩余条目，取消预览可放弃本次删除。",
                    Modifier.fillMaxWidth().weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()).padding(20.dp), color = colors.secondary)
            }
        }
    }

    editingKey?.let { key ->
        draftItems.firstOrNull { it.first == key }?.second?.let { item ->
            OutlineEditorDialog(
                categoryKey = item.category,
                categoryLabel = outlineCategoryLabel(item.category),
                initial = OutlineItem(
                    id = key.toLong() + 1L, bookId = 0L,
                    category = item.category, title = item.title, content = item.content,
                    pinned = item.pinned, updatable = item.updatable
                ),
                loadFields = { emptyList() },
                onSaveFields = {},
                onDismiss = { editingKey = null },
                onSave = { fields ->
                    val remainsLegacyText = !isStructuredOutlineContent(item.content) && fields.size <= 2
                    updateItem(key) { existing ->
                        existing.copy(
                            title = outlineTitleOf(fields),
                            content = if (remainsLegacyText) fields.getOrNull(1)?.value.orEmpty()
                            else outlineContentOf(fields)
                        )
                    }
                    editingKey = null
                },
                showTemplateAction = false,
                testTagPrefix = "agent_preview_outline"
            )
        }
    }
}

/** 分类保留 48dp 点击区，只有选中项显示设计稿中的浅紫色胶囊。 */
@Composable
private fun AgentOutlinePreviewCategory(
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = bookDetailColors()
    val dark = colors.page.luminance() < 0.5f
    val shape = RoundedCornerShape(10.dp)
    val foreground = if (selected) colors.accent else colors.secondary
    Box(
        modifier.heightIn(min = 48.dp).clip(shape)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Row(
            Modifier.widthIn(min = 62.dp, max = 180.dp).heightIn(min = 34.dp)
                .background(if (selected) {
                    if (dark) Color(0xFF302A4D) else Color(0xFFF0EFFF)
                } else Color.Transparent, shape)
                .border(1.dp, if (selected) {
                    if (dark) colors.accent.copy(alpha = 0.3f) else Color(0xFFE6E3FF)
                } else Color.Transparent, shape)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, Modifier.weight(1f, fill = false), color = foreground, fontSize = 14.sp,
                lineHeight = 21.sp, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(count.toString(), color = foreground, fontSize = 9.sp, lineHeight = 14.sp,
                maxLines = 1)
        }
    }
}
