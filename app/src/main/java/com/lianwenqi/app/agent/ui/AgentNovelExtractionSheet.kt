package com.lianwenqi.app.agent.ui

import android.view.WindowManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import com.lianwenqi.app.agent.novel.AgentNovelTarget
import com.lianwenqi.app.data.ChatAttachment

/**
 * 长文本拆书确认入口；仅显式点击开始才回传本次选择。
 * 关闭仅调用 [onDismiss]，输入内容由调用方保留，不会触发拆书或普通附件发送。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AgentNovelExtractionSheet(
    charCount: Long,
    bookTitle: String?,
    onStart: (Set<String>) -> Unit,
    onSendNormally: () -> Unit,
    onDismiss: () -> Unit,
    onChangeBook: () -> Unit = {},
    attachments: List<ChatAttachment> = emptyList(),
    ruleFilePaths: Set<String> = emptySet(),
    onRuleFilesChange: (Set<String>) -> Unit = {},
    errorMessage: String? = null,
    busy: Boolean = false
) {
    val colors = agentHistoryPalette()
    // File roles change the count, but must not clear the user's selected extraction targets.
    var selectedTargets by remember(attachments) { mutableStateOf(emptySet<String>()) }
    val files = attachments.filter { it.type == "file" }.distinctBy { it.path }
    val selectedRulePaths = ruleFilePaths.intersect(files.map { it.path }.toSet())
    val hasBook = !bookTitle.isNullOrBlank()
    val canStart = !busy && hasBook && selectedTargets.isNotEmpty()
    val currentBusy by rememberUpdatedState(busy)
    val accentContent = if (colors.surface.luminance() < 0.5f) Color(0xFF171722) else Color.White

    ModalBottomSheet(
        onDismissRequest = { if (!busy) onDismiss() },
        modifier = Modifier.testTag("agent_novel_extraction_sheet"),
        sheetState = rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
            confirmValueChange = { value -> !currentBusy || value != SheetValue.Hidden }
        ),
        sheetMaxWidth = 720.dp,
        shape = RoundedCornerShape(topStart = 15.dp, topEnd = 15.dp),
        containerColor = colors.page,
        tonalElevation = 0.dp,
        dragHandle = null
    ) {
        val sheetView = LocalView.current
        DisposableEffect(sheetView) {
            val window = (sheetView.parent as? DialogWindowProvider)?.window
            val originalMode = window?.attributes?.softInputMode
            // Match AgentClarificationSheet: Material 3 handles IME/navigation
            // padding once its dialog requests resize insets.
            @Suppress("DEPRECATION")
            if (window != null && originalMode != null) {
                window.setSoftInputMode(
                    (originalMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST.inv()) or
                        WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                )
            }
            onDispose {
                if (window != null && originalMode != null) window.setSoftInputMode(originalMode)
            }
        }
        Column(
            Modifier.fillMaxWidth().heightIn(max = 560.dp).padding(horizontal = 24.dp)
        ) {
            Box(
                Modifier
                    .padding(top = 14.dp, bottom = 10.dp)
                    .align(Alignment.CenterHorizontally)
                    .size(width = 34.dp, height = 5.dp)
                    .clip(CircleShape)
                    .background(colors.line)
            )
            Row(
                Modifier.fillMaxWidth().padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(37.dp).background(colors.soft, RoundedCornerShape(15.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.SmartToy, null, tint = colors.accent, modifier = Modifier.size(19.dp))
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    "是否执行拆书任务？",
                    modifier = Modifier.weight(1f),
                    color = colors.ink,
                    fontSize = 16.sp,
                    lineHeight = 23.sp,
                    fontWeight = FontWeight.Medium
                )
                IconButton(
                    onClick = onDismiss,
                    enabled = !busy,
                    modifier = Modifier.size(48.dp).testTag("agent_novel_dismiss")
                ) {
                    Icon(Icons.Filled.Close, "关闭拆书询问", tint = colors.muted, modifier = Modifier.size(18.dp))
                }
            }
            HorizontalDivider(color = colors.line)
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .testTag("agent_novel_body")
                    .padding(vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "检测到共 $charCount 字纯文字，将按批次处理并保存到绑定书籍。",
                    color = colors.muted,
                    fontSize = 14.sp,
                    lineHeight = 21.sp
                )
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !busy, onClick = onChangeBook)
                        .testTag("agent_novel_book_picker"),
                    shape = RoundedCornerShape(14.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.line)
                ) {
                    Row(
                        Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("绑定书籍", color = colors.muted, fontSize = 12.sp, lineHeight = 18.sp)
                            Text(
                                if (hasBook) bookTitle.orEmpty() else "尚未绑定书籍，请先绑定书籍再开始拆书。",
                                modifier = Modifier.testTag("agent_novel_book"),
                                color = if (hasBook) colors.ink else colors.accent,
                                fontSize = 14.sp,
                                lineHeight = 21.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Text("更换", color = colors.accent, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "更换绑定书籍",
                            tint = colors.muted,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
                if (files.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("文件用途", color = colors.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "文件默认作为小说原文。请选择哪些文件包含本次拆书规则；规则文件不会导入正文，也不计入原文字数。",
                            color = colors.muted, fontSize = 12.sp, lineHeight = 18.sp
                        )
                        files.forEachIndexed { index, attachment ->
                            AgentNovelFileRoleOption(
                                attachment = attachment,
                                index = index,
                                isRule = attachment.path in selectedRulePaths,
                                enabled = !busy,
                                onRuleChange = { isRule ->
                                    onRuleFilesChange(
                                        if (isRule) selectedRulePaths + attachment.path
                                        else selectedRulePaths - attachment.path
                                    )
                                }
                            )
                        }
                        Text(
                            "已选 ${files.size - selectedRulePaths.size} 份小说原文、${selectedRulePaths.size} 份规则文件。",
                            modifier = Modifier.testTag("agent_novel_file_roles_summary"),
                            color = colors.muted, fontSize = 12.sp, lineHeight = 18.sp
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "选择拆书内容（可多选）",
                        color = colors.ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text("至少选择一项后才能开始。", color = colors.muted, fontSize = 12.sp, lineHeight = 18.sp)
                    AgentNovelTargetOption(
                        target = AgentNovelTarget.CONTENT,
                        title = "正文",
                        description = "按原文分章导入",
                        selectedTargets = selectedTargets,
                        enabled = !busy,
                        onSelectionChange = { selectedTargets = it }
                    )
                    AgentNovelTargetOption(
                        target = AgentNovelTarget.WORLD,
                        title = "世界观",
                        description = "逐批补充书籍世界观",
                        selectedTargets = selectedTargets,
                        enabled = !busy,
                        onSelectionChange = { selectedTargets = it }
                    )
                    AgentNovelTargetOption(
                        target = AgentNovelTarget.CHARACTERS,
                        title = "人设",
                        description = "逐批补充书籍人设",
                        selectedTargets = selectedTargets,
                        enabled = !busy,
                        onSelectionChange = { selectedTargets = it }
                    )
                }
                Text(
                    "选择“作为普通附件”将不执行拆书，仅按普通附件预算提交前 20,000 字。关闭面板仅取消本次询问，输入将保留。",
                    color = colors.muted,
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
            }
            HorizontalDivider(color = colors.line)
            if (!errorMessage.isNullOrBlank()) {
                Text(
                    errorMessage,
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp).testTag("agent_novel_error"),
                    color = androidx.compose.material3.MaterialTheme.colorScheme.error,
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
            }
            // Keep both explicit decisions outside the scrolling content.
            Row(
                Modifier.fillMaxWidth().testTag("agent_novel_actions").padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onSendNormally,
                    enabled = !busy,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("agent_novel_send_normally"),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, colors.line),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.muted),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                ) { Text("作为普通附件", fontSize = 14.sp) }
                Button(
                    onClick = { if (canStart) onStart(selectedTargets.toSet()) },
                    enabled = canStart,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("agent_novel_start"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = accentContent,
                        disabledContainerColor = colors.accent.copy(alpha = 0.1f),
                        disabledContentColor = colors.muted
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                ) { Text("开始拆书", fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

@Composable
private fun AgentNovelFileRoleOption(
    attachment: ChatAttachment,
    index: Int,
    isRule: Boolean,
    enabled: Boolean,
    onRuleChange: (Boolean) -> Unit
) {
    val colors = agentHistoryPalette()
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.line)
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(attachment.name, color = colors.ink, fontSize = 13.sp, lineHeight = 20.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(false to "小说原文", true to "规则文件").forEach { (rule, label) ->
                    val selected = isRule == rule
                    Row(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) colors.soft else colors.surface)
                            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton) { onRuleChange(rule) }
                            .testTag("agent_novel_file_${index}_${if (rule) "rule" else "source"}")
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = null,
                            enabled = enabled,
                            colors = RadioButtonDefaults.colors(selectedColor = colors.accent, unselectedColor = colors.muted)
                        )
                        Text(label, color = colors.ink, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun AgentNovelTargetOption(
    target: String,
    title: String,
    description: String,
    selectedTargets: Set<String>,
    enabled: Boolean,
    onSelectionChange: (Set<String>) -> Unit
) {
    val colors = agentHistoryPalette()
    val selected = target in selectedTargets
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) colors.soft else colors.surface)
            .border(1.dp, if (selected) colors.accent.copy(alpha = 0.45f) else colors.line, shape)
            .toggleable(value = selected, enabled = enabled, role = Role.Checkbox) { checked ->
                onSelectionChange(if (checked) selectedTargets + target else selectedTargets - target)
            }
            .testTag("agent_novel_target_$target")
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = selected,
            onCheckedChange = null,
            enabled = enabled,
            colors = CheckboxDefaults.colors(
                checkedColor = colors.accent,
                uncheckedColor = colors.muted,
                checkmarkColor = if (colors.surface.luminance() < 0.5f) Color(0xFF171722) else Color.White
            )
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = colors.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium, lineHeight = 21.sp)
            Text(description, color = colors.muted, fontSize = 12.sp, lineHeight = 18.sp)
        }
    }
}
