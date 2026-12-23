package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.theme.overlayColor
import com.lianwenqi.app.ui.theme.surfaceElevation
import androidx.compose.foundation.BorderStroke
import com.lianwenqi.app.ui.theme.decorativeBorder
import com.lianwenqi.app.ui.theme.uiBorderStroke
import com.lianwenqi.app.ui.components.revealOnIme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.data.entity.StyleProfile
import com.lianwenqi.app.data.style.StyleDistillationTask
import com.lianwenqi.app.ui.components.CenteredDialog
import com.lianwenqi.app.ui.components.dialogContentTouchShield

/** The task argument is the immutable checkpoint shown when the user opened the dialog. */
@Composable
internal fun StyleDistillationSnapshotDialog(
    snapshot: StyleDistillationTask,
    initialName: String,
    busy: Boolean,
    newerResultAvailable: Boolean,
    error: String? = null,
    retryPendingSave: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (String, Boolean) -> Unit
) {
    val palette = rememberStyleSettingsPalette()
    val hasSaved = snapshot.lastSavedProfileId > 0L
    var updateExisting by remember(snapshot) { mutableStateOf<Boolean?>(if (hasSaved) null else false) }
    var name by remember(snapshot) { mutableStateOf(initialName) }
    val validName = name.trim().isNotEmpty() && name.trim().length <= StyleProfile.MAX_NAME_LENGTH
    val finalResult = snapshot.finalAnalysis != null
    val confirmLabel = when (updateExisting) {
        true -> "确认更新文风"
        false -> if (hasSaved) "另存新文风" else "保存文风"
        null -> "请选择保存方式"
    }
    DistillationCommandDialog(
        title = "保存当前文风",
        subtitle = if (finalResult) "保存已整理的文风结果" else "保存成功批次的阶段结果",
        icon = Icons.Filled.Save,
        tag = "style-distillation-snapshot-dialog",
        confirmLabel = if (busy) "正在保存…" else if (retryPendingSave) "重试保存" else confirmLabel,
        enabled = !busy && (retryPendingSave || (validName && updateExisting != null && snapshot.canSaveCurrent)),
        busy = busy,
        onDismiss = onDismiss,
        onConfirm = { onConfirm(name.trim(), updateExisting == true) }
    ) {
        DistillationDialogSection {
            Text(
                if (finalResult) {
                    if (snapshot.skippedBatches.isEmpty()) "最终整理已完成" else "最终整理已完成 · 部分覆盖"
                } else "阶段结果 · 尚未最终整理",
                color = palette.accent, fontSize = 13.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold
            )
            Text("成功 ${snapshot.successfulBatches} / ${snapshot.totalBatches} 批 · ${snapshot.completedChars} / ${snapshot.totalChars} 字",
                color = palette.title, fontSize = 12.sp, lineHeight = 20.sp)
            Text("已跳过 ${snapshot.skippedBatches.size} 批 · 未处理 ${(snapshot.totalBatches - snapshot.processedBatches).coerceAtLeast(0)} 批",
                color = palette.secondary, fontSize = 12.sp, lineHeight = 20.sp)
            Text("只保存以上成功批次的分析结果；跳过和未处理的原文不计入覆盖范围。",
                color = palette.secondary, fontSize = 11.sp, lineHeight = 18.sp)
        }
        Text(
            when {
                finalResult -> "保存最终档案后将结束本次任务，并清理临时源样本；保存不会额外调用模型。"
                snapshot.isActive -> "保存不会停止任务，也不会额外调用模型。后台蒸馏会继续，之后可再保存新成果。"
                else -> "保存不会重跑模型；任务与源样本会保留，可稍后继续蒸馏。"
            },
            color = palette.secondary, fontSize = 12.sp, lineHeight = 20.sp
        )
        if (!error.isNullOrBlank()) {
            Text(error, color = palette.title, fontSize = 12.sp, lineHeight = 20.sp,
                modifier = Modifier.fillMaxWidth().testTag("style-snapshot-save-error"))
        }
        if (newerResultAvailable) {
            Text("后台已有新的进度；本次保存仍使用打开弹窗时显示的结果。",
                color = palette.accent, fontSize = 11.sp, lineHeight = 18.sp)
        }
        if (hasSaved) {
            Text("上次保存：${snapshot.lastSavedProfileName}", color = palette.title,
                fontSize = 12.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DistillationSaveChoice(
                    label = "更新已保存文风", selected = updateExisting == true, enabled = !busy,
                    onClick = { updateExisting = true; name = snapshot.lastSavedProfileName }
                )
                DistillationSaveChoice(
                    label = "另存为新文风", selected = updateExisting == false, enabled = !busy,
                    onClick = {
                        if (updateExisting != false) name = initialName.take(StyleProfile.MAX_NAME_LENGTH - 3) + "·副本"
                        updateExisting = false
                    }
                )
            }
            if (updateExisting == true) {
                Text("将更新「${snapshot.lastSavedProfileName}」；原有书籍绑定保持。若档案已被另行编辑，系统会保留原档案并提示另存。",
                    color = palette.secondary, fontSize = 11.sp, lineHeight = 18.sp)
            }
        }
        OutlinedTextField(
            value = name, onValueChange = { name = it },
            enabled = !busy && updateExisting != true,
            label = { Text("档案名称") }, singleLine = false, minLines = 1, maxLines = 3,
            modifier = Modifier.revealOnIme().fillMaxWidth().testTag("style-snapshot-name"),
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = palette.title, unfocusedTextColor = palette.title,
                focusedContainerColor = palette.card, unfocusedContainerColor = palette.card,
                focusedBorderColor = palette.accent, unfocusedBorderColor = palette.border,
                cursorColor = palette.accent
            ),
            isError = name.trim().length > StyleProfile.MAX_NAME_LENGTH
        )
        if (name.trim().length > StyleProfile.MAX_NAME_LENGTH) {
            Text("档案名称不能超过 ${StyleProfile.MAX_NAME_LENGTH} 字", color = palette.accent,
                fontSize = 11.sp, lineHeight = 18.sp)
        }
    }
}

@Composable
internal fun StyleDistillationSkipDialog(
    task: StyleDistillationTask,
    sources: List<String>,
    charCount: Int?,
    busy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val palette = rememberStyleSettingsPalette()
    DistillationCommandDialog(
        title = "跳过第 ${task.processedBatches + 1} 批？",
        subtitle = "保留成功结果，从后续批次继续",
        icon = Icons.Filled.SkipNext,
        tag = "style-distillation-skip-dialog",
        confirmLabel = "确认跳过并继续",
        enabled = !busy && task.canSkipBatch,
        busy = busy, onDismiss = onDismiss, onConfirm = onConfirm
    ) {
        DistillationDialogSection {
            Text("本批来源", color = palette.title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            if (sources.isEmpty()) {
                Text("来源范围暂不可用", color = palette.secondary, fontSize = 12.sp, lineHeight = 20.sp)
            } else sources.forEach { source ->
                Text(source, color = palette.secondary, fontSize = 12.sp, lineHeight = 20.sp)
            }
            charCount?.let { Text("共 $it 字", color = palette.secondary, fontSize = 12.sp, lineHeight = 20.sp) }
        }
        Text("这一批不会纳入文风结果。已成功 ${task.successfulBatches} 批的累计结果会保留，后续基于这些成果继续蒸馏。",
            color = palette.title, fontSize = 12.sp, lineHeight = 21.sp)
        Text("跳过记录和实际覆盖范围会随任务保存。返回或取消只关闭弹窗。",
            color = palette.secondary, fontSize = 11.sp, lineHeight = 18.sp)
    }
}

@Composable
private fun DistillationSaveChoice(label: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val palette = rememberStyleSettingsPalette()
    OutlinedButton(
        onClick = onClick, enabled = enabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (selected) palette.accent else palette.border.decorativeBorder()),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (selected) palette.tile else Color.Transparent,
            contentColor = if (selected) palette.accent else palette.title
        )
    ) { Text(label, fontSize = 13.sp, lineHeight = 20.sp, textAlign = TextAlign.Center) }
}

@Composable
private fun DistillationDialogSection(content: @Composable ColumnScope.() -> Unit) {
    val palette = rememberStyleSettingsPalette()
    Surface(color = palette.tile, shape = RoundedCornerShape(12.dp), border = uiBorderStroke(1.dp, palette.border)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
    }
}

@Composable
private fun DistillationCommandDialog(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tag: String,
    confirmLabel: String,
    enabled: Boolean,
    busy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = rememberStyleSettingsPalette()
    val contentDensity = LocalDensity.current
    CenteredDialog(onDismissRequest = onDismiss, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
        CompositionLocalProvider(LocalDensity provides contentDensity) {
            Surface(
                modifier = Modifier.widthIn(max = 500.dp).fillMaxWidth().heightIn(max = maxHeight)
                    .testTag(tag).dialogContentTouchShield(),
                color = overlayColor(palette.card), contentColor = palette.title,
                shape = RoundedCornerShape(24.dp), border = uiBorderStroke(1.dp, palette.border), shadowElevation = surfaceElevation(18.dp)
            ) {
                Column {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 14.dp, bottom = 14.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(40.dp).background(palette.tile, RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center) {
                            Icon(icon, null, Modifier.size(21.dp), tint = palette.accent)
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(title, Modifier.fillMaxWidth().semantics { heading() },
                                fontSize = 18.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold)
                            Text(subtitle, color = palette.secondary, fontSize = 11.sp, lineHeight = 17.sp)
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Filled.Close, "关闭$title", Modifier.size(20.dp), tint = palette.secondary)
                        }
                    }
                    HorizontalDivider(color = palette.border)
                    Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
                    HorizontalDivider(color = palette.border)
                    val stacked = contentDensity.fontScale >= 1.35f
                    @Composable fun CancelButton(modifier: Modifier) {
                        OutlinedButton(
                            onClick = onDismiss, modifier = modifier.heightIn(min = 48.dp),
                            shape = RoundedCornerShape(12.dp), border = uiBorderStroke(1.dp, palette.border),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.title),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                        ) { Text("取消", Modifier.fillMaxWidth(), fontSize = 13.sp, lineHeight = 20.sp, textAlign = TextAlign.Center) }
                    }
                    @Composable fun ConfirmButton(modifier: Modifier) {
                        Button(
                            onClick = onConfirm, enabled = enabled, modifier = modifier.heightIn(min = 48.dp)
                                .testTag("$tag-confirm"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent,
                                contentColor = appColors.onAccent),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                        ) { Text(confirmLabel, Modifier.fillMaxWidth(), fontSize = 13.sp, lineHeight = 20.sp,
                            fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center) }
                    }
                    if (stacked) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ConfirmButton(Modifier.fillMaxWidth())
                            CancelButton(Modifier.fillMaxWidth())
                        }
                    } else {
                        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CancelButton(Modifier.weight(1f))
                            ConfirmButton(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}
