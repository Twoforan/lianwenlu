package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.theme.overlayColor
import com.lianwenqi.app.ui.theme.decorativeBorder
import com.lianwenqi.app.ui.theme.uiBorderStroke
import com.lianwenqi.app.ui.components.revealOnIme
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.data.decodeOutlineFields
import com.lianwenqi.app.data.encodeOutlineFields
import com.lianwenqi.app.data.entity.VolumeOutlineSuggestion
import com.lianwenqi.app.data.entity.VolumeOutlineUpdate
import com.lianwenqi.app.data.entity.outlineCategoryLabel
import com.lianwenqi.app.data.volume.OutlineApplySummary
import com.lianwenqi.app.data.volume.OutlineOperation
import com.lianwenqi.app.data.volume.OutlineScopeResolved
import com.lianwenqi.app.data.volume.OutlineSuggestionStatus
import com.lianwenqi.app.data.volume.OutlineUpdateStatus
import com.lianwenqi.app.data.volume.outlineContentIsFieldJson
import kotlinx.coroutines.launch

/**
 * 大纲差异预览。所有建议都已经过范围 / 冲突 / 格式校验；
 * 冲突与无效项可见但不可勾选，DELETE 默认不选且写入前需要二次确认。
 *
 * 建议默认折叠，点标题行展开后可逐条修改「新内容」；
 * 底部为确认 / 后台运行 / 放弃，右上角 X 与「后台运行」等价：分析在应用级作用域执行，
 * 关闭弹窗只是隐藏界面，不会中断正在进行的差异分析，结果会保存下来供稍后查看。
 */
@Composable
fun OutlineDiffDialog(
    sessionId: Long,
    update: VolumeOutlineUpdate?,
    suggestions: List<VolumeOutlineSuggestion>,
    onApply: suspend (List<Long>) -> OutlineApplySummary,
    onEditContent: suspend (Long, String) -> Unit,
    onRetry: () -> Unit,
    onLater: () -> Unit,
    onDiscard: suspend () -> Unit
) {
    val scope = rememberCoroutineScope()
    var selectedIds by remember(update?.id) { mutableStateOf<Set<Long>>(emptySet()) }
    var applying by remember { mutableStateOf(false) }
    var result by remember(update?.id) { mutableStateOf<OutlineApplySummary?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var discarding by remember { mutableStateOf(false) }
    /** 展开编辑后尚未确认的草稿：suggestionId → 新内容 */
    val editedContents = remember(update?.id) { mutableStateMapOf<Long, String>() }

    fun commitAndApply() {
        applying = true
        scope.launch {
            // 先落库编辑结果，再按最新内容写入
            editedContents.toMap().forEach { (id, content) ->
                runCatching { onEditContent(id, content) }
            }
            editedContents.clear()
            result = onApply(selectedIds.toList())
            selectedIds = emptySet()
            applying = false
        }
    }

    LaunchedEffect(suggestions) {
        // 状态变化后（例如写入冲突 / 自动写入完成）自动移除已不可选的勾选
        selectedIds = selectedIds.filter { id ->
            suggestions.firstOrNull { it.id == id }?.status in OutlineSuggestionStatus.selectable
        }.toSet()
    }

    val selectable = suggestions.filter {
        it.status in OutlineSuggestionStatus.selectable
    }
    val safeSelectAll = selectable.filter {
        it.operation != OutlineOperation.DELETE && it.operation != OutlineOperation.UNKNOWN
    }
    val selectedDeletes = selectable.filter {
        it.id in selectedIds && it.operation == OutlineOperation.DELETE
    }
    val ready = update?.status == OutlineUpdateStatus.READY
    val analyzing = update == null || update.status == OutlineUpdateStatus.ANALYZING
    val failed = update?.status == OutlineUpdateStatus.FAILED
    val colors = bookDetailColors()
    var showRawResponse by remember(update?.id) { mutableStateOf(false) }

    BookDetailWorkspaceDialog(
        title = "确认大纲差异",
        subtitle = "逐项核对原始内容与建议，确认后写入大纲",
        onDismissRequest = { if (!applying && !discarding) onLater() },
        footer = {
            Column(
                Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (ready) {
                    Text(
                        "已选择 ${selectedIds.size} 条 · 未勾选的建议不会写入",
                        color = colors.secondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                when {
                    failed -> Button(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        enabled = !applying,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = colors.page
                        ),
                        shape = RoundedCornerShape(12.dp),
                        onClick = onRetry
                    ) { Text("重新分析") }

                    // 关闭弹窗不取消任务，等同于转到后台继续。
                    analyzing -> Button(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        enabled = !applying && !discarding,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = colors.page
                        ),
                        shape = RoundedCornerShape(12.dp),
                        onClick = onLater
                    ) { Text("后台运行") }

                    else -> Button(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        enabled = ready && !applying && !discarding && selectedIds.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = colors.page
                        ),
                        shape = RoundedCornerShape(12.dp),
                        onClick = {
                            if (selectedDeletes.isNotEmpty()) {
                                confirmDelete = true
                            } else {
                                commitAndApply()
                            }
                        }
                    ) {
                        Text(if (applying) "正在写入…" else "确认（${selectedIds.size}）")
                    }
                }
                // 分析中只保留上方一个「后台运行」入口。
                if (!analyzing) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextButton(
                            modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                            enabled = !applying && !discarding,
                            colors = ButtonDefaults.textButtonColors(contentColor = colors.secondary),
                            onClick = onLater
                        ) { Text(if (failed) "关闭" else "后台运行") }
                        if (ready || discarding) {
                            TextButton(
                                modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                                enabled = ready && !applying && !discarding,
                                colors = ButtonDefaults.textButtonColors(contentColor = colors.secondary),
                                onClick = {
                                    discarding = true
                                    scope.launch {
                                        onDiscard()
                                        discarding = false
                                        onLater()
                                    }
                                }
                            ) { Text(if (discarding) "正在放弃…" else "放弃") }
                        }
                    }
                }
            }
        }
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            OutlineInfoPanel(
                title = "仅写入你确认的内容",
                message = "只有勾选并确认的条目才会写入；卷梗概的确认不等于同意修改大纲。"
            )
            if (update != null) {
                val scopeCount = OutlineScopeResolved.decodeIds(update.scopeIds).size
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "目标范围：${update.scopeLabel.ifBlank { "$scopeCount 条" }}",
                        color = colors.text,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "更新模式：${modeLabel(update.mode)}",
                        color = colors.secondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            when {
                failed -> OutlineInfoPanel(
                    title = "大纲差异分析失败",
                    message = update?.errorMessage?.ifBlank { "大纲差异分析失败" }
                        ?: "大纲差异分析失败",
                    tone = MaterialTheme.colorScheme.error
                )

                analyzing -> Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = colors.page,
                    border = uiBorderStroke(1.dp, colors.divider),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(
                        Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = colors.accent,
                                strokeWidth = 2.dp
                            )
                            Text(
                                "正在分析大纲差异…",
                                color = colors.text,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(
                            "结果会自动保存。可点右上角 × 或「后台运行」，分析会在后台继续，稍后回来查看即可。",
                            color = colors.secondary,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }

                ready -> {
                    if (update?.note?.isNotBlank() == true) {
                        OutlineInfoPanel(title = "分析说明", message = update.note)
                    }
                    if (suggestions.isEmpty()) {
                        OutlineInfoPanel(
                            title = "暂无待同步建议",
                            message = "本卷没有产生需要同步的大纲建议。"
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    "差异建议",
                                    Modifier.weight(1f),
                                    color = colors.text,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                OutlineStatusTag("共 ${suggestions.size} 条", colors.secondary)
                            }
                            Text(
                                "展开卡片核对或编辑建议内容；删除项需单独勾选，并再次确认。",
                                color = colors.secondary,
                                style = MaterialTheme.typography.bodySmall
                            )
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                TextButton(
                                    modifier = Modifier.weight(1f),
                                    enabled = !applying && safeSelectAll.isNotEmpty(),
                                    colors = ButtonDefaults.textButtonColors(contentColor = colors.accent),
                                    onClick = {
                                        selectedIds = safeSelectAll
                                            .filter { it.status == OutlineSuggestionStatus.PENDING }
                                            .map { it.id }.toSet()
                                    }
                                ) { Text("全选（不含删除）") }
                                TextButton(
                                    modifier = Modifier.weight(1f),
                                    enabled = !applying && selectedIds.isNotEmpty(),
                                    colors = ButtonDefaults.textButtonColors(contentColor = colors.secondary),
                                    onClick = { selectedIds = emptySet() }
                                ) { Text("全部取消") }
                            }
                            suggestions.forEach { suggestion ->
                                OutlineSuggestionRow(
                                    suggestion = suggestion,
                                    checked = suggestion.id in selectedIds,
                                    enabled = !applying,
                                    draftContent = editedContents[suggestion.id],
                                    onCheckedChange = { checked ->
                                        selectedIds = if (checked) {
                                            selectedIds + suggestion.id
                                        } else {
                                            selectedIds - suggestion.id
                                        }
                                    },
                                    onDraftChange = { content ->
                                        editedContents[suggestion.id] = content
                                    },
                                    onPersistDraft = { content ->
                                        onEditContent(suggestion.id, content)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            if (result != null) {
                OutlineInfoPanel(
                    title = "本次处理结果",
                    message = buildString {
                        append("已写入 ").append(result!!.applied).append(" 条")
                        if (result!!.conflicts > 0) append("；冲突 ").append(result!!.conflicts).append(" 条")
                        if (result!!.invalid > 0) append("；无效 ").append(result!!.invalid).append(" 条")
                        if (result!!.failed > 0) append("；失败 ").append(result!!.failed).append(" 条")
                        if (result!!.messages.isNotEmpty()) {
                            append("\n").append(result!!.messages.take(4).joinToString("\n"))
                        }
                    }
                )
            }
            if (update?.rawResponse?.isNotBlank() == true) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = colors.page,
                    border = uiBorderStroke(1.dp, colors.divider),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column {
                        Row(
                            Modifier.fillMaxWidth().clickable { showRawResponse = !showRawResponse }
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "查看分析原文",
                                Modifier.weight(1f),
                                color = colors.secondary,
                                style = MaterialTheme.typography.labelLarge
                            )
                            Icon(
                                if (showRawResponse) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                contentDescription = if (showRawResponse) "收起原始响应" else "展开原始响应",
                                tint = colors.secondary
                            )
                        }
                        if (showRawResponse) {
                            HorizontalDivider(color = colors.divider)
                            SelectionContainer {
                                Text(
                                    update.rawResponse,
                                    Modifier.fillMaxWidth().heightIn(max = 240.dp)
                                        .verticalScroll(rememberScrollState()).padding(14.dp),
                                    color = colors.secondary,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }
            if (discarding) {
                Text("正在放弃…", color = colors.secondary, style = MaterialTheme.typography.bodySmall)
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = overlayColor(colors.page),
            titleContentColor = colors.text,
            textContentColor = colors.secondary,
            shape = RoundedCornerShape(20.dp),
            title = {
                Text(
                    "确认删除 ${selectedDeletes.size} 条大纲？",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Text(
                    selectedDeletes.joinToString("\n") { "· ${it.title.ifBlank { "条目 ${it.targetOutlineItemId}" }}" } +
                        "\n\n删除后无法从大纲中恢复。即使更新模式为「自动」，删除也必须由你在这里明确确认。",
                    modifier = Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        confirmDelete = false
                        commitAndApply()
                    }
                ) { Text("确认删除并写入") }
            },
            dismissButton = {
                TextButton(
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.secondary),
                    onClick = { confirmDelete = false }
                ) { Text("取消") }
            }
        )
    }
}

@Composable
private fun OutlineSuggestionRow(
    suggestion: VolumeOutlineSuggestion,
    checked: Boolean,
    enabled: Boolean,
    draftContent: String?,
    onCheckedChange: (Boolean) -> Unit,
    onDraftChange: (String) -> Unit,
    onPersistDraft: suspend (String) -> Unit
) {
    val selectable = suggestion.status in OutlineSuggestionStatus.selectable
    val editable = enabled && selectable && suggestion.operation != OutlineOperation.DELETE
    val color = operationColor(suggestion.operation)
    val colors = bookDetailColors()
    val statusColor = when {
        suggestion.status == OutlineSuggestionStatus.APPLIED ||
            suggestion.status == OutlineSuggestionStatus.AUTO_APPLIED -> colors.accent
        selectable || suggestion.status == OutlineSuggestionStatus.UNCHANGED -> colors.secondary
        else -> MaterialTheme.colorScheme.error
    }
    val rowScope = rememberCoroutineScope()
    var expanded by remember(suggestion.id) { mutableStateOf(false) }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.page,
        border = BorderStroke(1.dp, if (checked) colors.accent else colors.divider.decorativeBorder()),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth().clickable {
                    // 收起时把未保存的草稿落库，保证「稍后处理」后回来还能看到修改
                    if (expanded) {
                        draftContent
                            ?.takeIf { it != suggestion.newContent }
                            ?.let { content -> rowScope.launch { onPersistDraft(content) } }
                    }
                    expanded = !expanded
                }.padding(start = 2.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.Top
            ) {
                Checkbox(
                    checked = checked,
                    enabled = enabled && selectable,
                    colors = CheckboxDefaults.colors(
                        checkedColor = colors.accent,
                        checkmarkColor = colors.page,
                        uncheckedColor = colors.secondary
                    ),
                    onCheckedChange = onCheckedChange
                )
                Column(
                    Modifier.weight(1f).padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlineStatusTag(OutlineOperation.label(suggestion.operation), color)
                        OutlineStatusTag(OutlineSuggestionStatus.label(suggestion.status), statusColor)
                    }
                    Text(
                        suggestion.title.ifBlank { "（未命名）" },
                        color = colors.text,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = if (expanded) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${outlineCategoryLabel(suggestion.category)} · 置信度 ${(suggestion.confidence * 100).toInt()}%",
                        color = colors.secondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = if (expanded) "收起" else "展开",
                    modifier = Modifier.padding(start = 8.dp, top = 16.dp).size(20.dp),
                    tint = colors.secondary
                )
            }
            Column(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (suggestion.operation == OutlineOperation.DELETE) {
                    Text(
                        "默认不选 · 删除需再次确认",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                if (suggestion.status != OutlineSuggestionStatus.PENDING) {
                    Text(
                        suggestion.statusMessage.ifBlank {
                            if (suggestion.status == OutlineSuggestionStatus.APPLIED ||
                                suggestion.status == OutlineSuggestionStatus.AUTO_APPLIED
                            ) "已写入" else "不可写入"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = statusColor
                    )
                }
                val fieldChanges = remember(suggestion.oldContent, suggestion.newContent) {
                    changedFieldNames(suggestion.oldContent, suggestion.newContent)
                }
                if (fieldChanges.isNotEmpty()) {
                    Text(
                        "更新字段：${fieldChanges.joinToString("、")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.accent
                    )
                }
                if (expanded) {
                    HorizontalDivider(color = colors.divider)
                    if (suggestion.reason.isNotBlank()) {
                        OutlineInfoPanel(title = "建议理由", message = suggestion.reason)
                    }
                    if (suggestion.relatedEvents.isNotBlank()) {
                        Text(
                            "相关事件：${suggestion.relatedEvents.replace('\n', '、')}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.secondary
                        )
                    }
                    if (suggestion.operation != OutlineOperation.DELETE) {
                        OutlineContentEditor(
                            suggestionId = suggestion.id,
                            oldContent = suggestion.oldContent,
                            initialDraft = draftContent ?: suggestion.newContent,
                            editable = editable,
                            onDraftChange = onDraftChange
                        )
                    } else {
                        OutlineOriginalContent(
                            value = suggestion.oldContent.ifBlank { "（无原始内容）" },
                            title = "将删除的原始内容"
                        )
                    }
                } else {
                    Text(
                        if (editable) "展开对比并编辑建议" else "展开查看差异详情",
                        color = colors.secondary,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
    }
}

/**
 * 展开后的可编辑内容：只展示本次真正变化的字段（含将被移除的字段），
 * 每个字段旁提供「还原」，把该字段恢复为旧值后不再写入；
 * 纯文本则回落到「修改前 / 修改后」单框编辑。
 */
@Composable
private fun OutlineContentEditor(
    suggestionId: Long,
    oldContent: String,
    initialDraft: String,
    editable: Boolean,
    onDraftChange: (String) -> Unit
) {
    val colors = bookDetailColors()
    if (outlineContentIsFieldJson(initialDraft)) {
        val oldFields = runCatching { decodeOutlineFields(oldContent) }.getOrNull().orEmpty()
        val initialFields = remember(suggestionId) {
            runCatching { decodeOutlineFields(initialDraft) }.getOrNull().orEmpty()
        }
        var fields by remember(suggestionId) { mutableStateOf(initialFields) }
        // 已还原字段的还原前取值；存在即表示该字段当前处于「已还原」状态
        val revertedValues = remember(suggestionId) { mutableStateMapOf<String, String?>() }
        // 变化字段集合在首次展开时固定，避免还原后该字段整行消失
        val changedLabels = remember(suggestionId) {
            (initialFields.map { it.first } + oldFields.map { it.first }).distinct()
                .filter { label ->
                    oldFields.firstOrNull { it.first == label }?.second !=
                        initialFields.firstOrNull { it.first == label }?.second
                }
        }
        if (changedLabels.isEmpty()) {
            Text(
                "本次没有字段变化。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.secondary
            )
            return
        }
        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            changedLabels.forEach { label ->
                val oldValue = oldFields.firstOrNull { it.first == label }?.second
                val current = fields.firstOrNull { it.first == label }?.second
                val reverted = revertedValues.containsKey(label)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            label,
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.text
                        )
                        if (reverted) {
                            TextButton(
                                enabled = editable,
                                colors = ButtonDefaults.textButtonColors(contentColor = colors.accent),
                                onClick = {
                                    val previous = revertedValues.remove(label)
                                    val next = fields.toMutableList()
                                    val index = next.indexOfFirst { it.first == label }
                                    when {
                                        previous == null -> if (index >= 0) next.removeAt(index)
                                        index >= 0 -> next[index] = label to previous
                                        else -> next.add(label to previous)
                                    }
                                    fields = next
                                    onDraftChange(encodeOutlineFields(next))
                                }
                            ) { Text("撤销还原") }
                        } else if (oldValue != null) {
                            TextButton(
                                enabled = editable,
                                colors = ButtonDefaults.textButtonColors(contentColor = colors.accent),
                                onClick = {
                                    val next = restoreField(fields, oldFields, label, oldValue)
                                    revertedValues[label] = current
                                    fields = next
                                    onDraftChange(encodeOutlineFields(next))
                                }
                            ) { Text("还原") }
                        }
                    }
                    if (reverted) {
                        OutlineStatusTag("已还原为原始内容", colors.secondary)
                    }
                    OutlineContentComparison(
                        before = {
                            OutlineOriginalContent(value = oldValue?.ifBlank { "（空）" } ?: "（新增字段）")
                        },
                        after = {
                            OutlineSuggestedContent(
                                value = current,
                                editable = editable,
                                onValueChange = { changed ->
                                    revertedValues.remove(label)
                                    val next = fields.toMutableList().apply {
                                        val index = indexOfFirst { it.first == label }
                                        if (index >= 0) this[index] = label to changed else add(label to changed)
                                    }
                                    fields = next
                                    onDraftChange(encodeOutlineFields(next))
                                }
                            )
                        }
                    )
                }
            }
        }
    } else {
        var text by remember(suggestionId) { mutableStateOf(initialDraft) }
        OutlineContentComparison(
            before = {
                OutlineOriginalContent(value = oldContent.ifBlank { "（新增条目，无修改前内容）" })
            },
            after = {
                OutlineSuggestedContent(
                    value = text,
                    editable = editable,
                    onValueChange = { changed ->
                        text = changed
                        onDraftChange(changed)
                    }
                )
            }
        )
    }
}

/** 宽屏并排比较；手机和大字号下顺序展示，给正文与编辑区留足宽度。 */
@Composable
private fun OutlineContentComparison(
    before: @Composable () -> Unit,
    after: @Composable () -> Unit
) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 520.dp && fontScale <= 1.2f) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) { before() }
                Column(Modifier.weight(1f)) { after() }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                before()
                after()
            }
        }
    }
}

@Composable
private fun OutlineOriginalContent(value: String, title: String = "原始内容") {
    val colors = bookDetailColors()
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.secondary.copy(alpha = 0.055f),
        border = uiBorderStroke(1.dp, colors.divider),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                title,
                color = colors.secondary,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold
            )
            SelectionContainer {
                Text(value, color = colors.text, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun OutlineSuggestedContent(
    value: String?,
    editable: Boolean,
    onValueChange: (String) -> Unit
) {
    val colors = bookDetailColors()
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = appColors.accentSoft,
        border = BorderStroke(1.dp, colors.accent.copy(alpha = 0.28f)),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                if (editable && value != null) "建议内容 · 可编辑" else "建议内容",
                color = colors.accent,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold
            )
            if (value != null) {
                OutlinedTextField(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = Modifier.revealOnIme().fillMaxWidth(),
                    enabled = editable,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.divider,
                        disabledBorderColor = colors.divider,
                        focusedTextColor = colors.text,
                        unfocusedTextColor = colors.text,
                        disabledTextColor = colors.text,
                        cursorColor = colors.accent
                    ),
                    textStyle = MaterialTheme.typography.bodySmall,
                    minLines = 2,
                    maxLines = 10
                )
            } else {
                Text(
                    "（该字段将被移除）",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun OutlineInfoPanel(title: String, message: String, tone: Color? = null) {
    val colors = bookDetailColors()
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = tone?.copy(alpha = 0.045f) ?: colors.secondary.copy(alpha = 0.045f),
        border = uiBorderStroke(1.dp, tone?.copy(alpha = 0.22f) ?: colors.divider),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                title,
                color = tone ?: colors.text,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            Text(message, color = tone ?: colors.secondary, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun OutlineStatusTag(text: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.16f)),
        shape = RoundedCornerShape(12.dp)
    ) {
        Text(
            text,
            Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            color = color,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium
        )
    }
}

/** 把某个字段恢复为旧值；该字段已被移除时按旧字段顺序插回 */
private fun restoreField(
    fields: List<Pair<String, String>>,
    oldFields: List<Pair<String, String>>,
    label: String,
    oldValue: String
): List<Pair<String, String>> {
    val next = fields.toMutableList()
    val index = next.indexOfFirst { it.first == label }
    if (index >= 0) {
        next[index] = label to oldValue
        return next
    }
    val oldIndex = oldFields.indexOfFirst { it.first == label }
    val before = oldFields.take(oldIndex.coerceAtLeast(0)).map { it.first }.toSet()
    val insertAt = next.indexOfLast { it.first in before }.let { if (it >= 0) it + 1 else next.size }
    next.add(insertAt, label to oldValue)
    return next
}

/** 本次实际变化的字段名（新增、修改、移除都算） */
private fun changedFieldNames(oldContent: String, newContent: String): List<String> {
    if (oldContent.isBlank() || !outlineContentIsFieldJson(newContent)) return emptyList()
    val oldFields = runCatching { decodeOutlineFields(oldContent) }.getOrNull().orEmpty()
    val newFields = runCatching { decodeOutlineFields(newContent) }.getOrNull().orEmpty()
    return (newFields.map { it.first } + oldFields.map { it.first }).distinct()
        .filter { label ->
            oldFields.firstOrNull { it.first == label }?.second !=
                newFields.firstOrNull { it.first == label }?.second
        }
}

@Composable
private fun operationColor(operation: String) = when (operation) {
    OutlineOperation.ADD -> bookDetailColors().accent
    OutlineOperation.DELETE -> MaterialTheme.colorScheme.error
    else -> bookDetailColors().accent
}

private fun modeLabel(mode: String): String =
    com.lianwenqi.app.data.CompressionOutlineUpdateMode.label(mode)
