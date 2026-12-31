package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.theme.overlayColor
import com.lianwenqi.app.ui.theme.surfaceElevation
import androidx.compose.foundation.border
import com.lianwenqi.app.ui.theme.decorativeBorder
import com.lianwenqi.app.ui.theme.uiBorder
import com.lianwenqi.app.ui.theme.uiBorderStroke
import com.lianwenqi.app.ui.components.revealOnIme
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.data.StyleSampleStyleStats
import com.lianwenqi.app.data.entity.StyleProfile
import com.lianwenqi.app.data.entity.StyleSampleRecord
import com.lianwenqi.app.ui.components.CenteredDialogLayout
import com.lianwenqi.app.ui.components.dialogContentTouchShield

/** 样本页沿用档案页的白色浮卡、紫色图标底座及日夜间配色。 */
@Composable
internal fun StyleSamplesTab(
    profiles: List<StyleProfile>,
    samples: List<StyleSampleRecord>,
    sampleStats: Map<Long, StyleSampleStyleStats>,
    palette: StyleSettingsPalette,
    onImport: () -> Unit,
    onManage: () -> Unit,
    onOpenSampleStyle: (Long) -> Unit,
    onBindSample: (StyleSampleRecord) -> Unit
) {
    val profileNames = remember(profiles) { profiles.associate { it.id to it.name } }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("我的文风样本", color = palette.title, fontSize = 18.sp, lineHeight = 25.sp,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.semantics { heading() })
                Text("收集喜欢的文字，积累创作的语感。", color = palette.secondary,
                    fontSize = 12.sp, lineHeight = 17.sp)
            }
            Surface(shape = RoundedCornerShape(50), color = palette.tile) {
                Text("${samples.size} 个样本", Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    color = palette.accent, fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        SampleEntryCard(
            title = "导入文风样本", subtitle = "选择文件或粘贴文本，保存喜欢的文字",
            icon = Icons.Outlined.UploadFile, palette = palette, onClick = onImport,
            modifier = Modifier.testTag("style-samples-import")
        )
        SampleEntryCard(
            title = "管理档案样本", subtitle = "按档案绑定样本、分析标签与预览片段",
            icon = Icons.AutoMirrored.Outlined.MenuBook, palette = palette, onClick = onManage,
            modifier = Modifier.testTag("style-samples-manage")
        )
        SampleInfo("导入后默认未绑定、未分析；绑定档案后才会参与文风检索。", palette)
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("全部样本", Modifier.weight(1f).semantics { heading() }, color = palette.title,
                fontSize = 13.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
            if (samples.isNotEmpty()) {
                val unbound = samples.count { it.styleProfileId == null }
                Text("已绑定 ${samples.size - unbound} · 未绑定 $unbound", color = palette.secondary,
                    fontSize = 11.sp, lineHeight = 16.sp)
            }
        }
        if (samples.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth().testTag("style-samples-empty"),
                color = palette.card, shape = RoundedCornerShape(12.dp), border = uiBorderStroke(1.dp, palette.border)
            ) {
                Column(Modifier.padding(horizontal = 22.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    SampleIconTile(Icons.Outlined.Description, palette, large = true)
                    Spacer(Modifier.height(14.dp))
                    Text("还没有文风样本", color = palette.title, fontSize = 14.sp, lineHeight = 21.sp,
                        fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(5.dp))
                    Text("从一段喜欢的文字开始，建立你的样本库。", color = palette.secondary,
                        fontSize = 11.sp, lineHeight = 18.sp)
                    Spacer(Modifier.height(12.dp))
                    SamplePrimaryButton("导入第一个样本", palette, onImport)
                }
            }
        } else {
            samples.forEach { sample ->
                StyleSampleStyleCard(
                    sample = sample, profileName = sample.styleProfileId?.let { profileNames[it] },
                    stats = sampleStats[sample.id], onClick = { onOpenSampleStyle(sample.id) },
                    onBindClick = { onBindSample(sample) }
                )
            }
        }
    }
}

@Composable
private fun SampleEntryCard(
    title: String, subtitle: String, icon: ImageVector, palette: StyleSettingsPalette,
    onClick: () -> Unit, modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier.fillMaxWidth().shadow(surfaceElevation(2.dp), shape).clip(shape).background(palette.card)
            .uiBorder(1.dp, palette.border, shape).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SampleIconTile(icon, palette)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = palette.title, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = palette.secondary, fontSize = 11.sp, lineHeight = 16.sp)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp), tint = palette.accent)
    }
}

@Composable
private fun SampleIconTile(icon: ImageVector, palette: StyleSettingsPalette, large: Boolean = false) {
    Box(Modifier.size(if (large) 54.dp else 42.dp).clip(RoundedCornerShape(if (large) 16.dp else 10.dp))
        .background(palette.tile), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(if (large) 27.dp else 21.dp), tint = palette.accent)
    }
}

@Composable
internal fun StyleSampleStyleCard(
    sample: StyleSampleRecord, profileName: String?, stats: StyleSampleStyleStats?,
    onClick: () -> Unit, onBindClick: () -> Unit
) {
    val palette = rememberStyleSettingsPalette()
    val shape = RoundedCornerShape(12.dp)
    Surface(
        modifier = Modifier.fillMaxWidth().shadow(surfaceElevation(2.dp), shape).clip(shape)
            .clickable(role = Role.Button, onClick = onClick).testTag("style-sample-${sample.id}"),
        shape = shape, color = palette.card, border = uiBorderStroke(1.dp, palette.border)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                SampleIconTile(Icons.Outlined.Description, palette)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(sample.fileName, color = palette.title, fontSize = 14.sp, lineHeight = 20.sp,
                        fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("${sample.format} · ${sample.charCount} 字符" +
                        (stats?.let { " · ${it.chunkCount} 个片段" } ?: " · 统计读取中…"),
                        color = palette.secondary, fontSize = 11.sp, lineHeight = 16.sp)
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "查看样本样式", Modifier.size(20.dp), tint = palette.secondary)
            }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(palette.page)
                .padding(horizontal = 10.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        stats == null -> "正在读取标签统计…"
                        stats.markedChunkCount == 0 -> "尚未分析标签"
                        else -> "已标记 ${stats.markedChunkCount} / ${stats.chunkCount} 段"
                    }, Modifier.weight(1f), color = if ((stats?.markedChunkCount ?: 0) > 0) palette.accent else palette.secondary,
                    fontSize = 11.sp, lineHeight = 16.sp
                )
                if (stats != null) Text("${stats.tagCount} 个标签", color = palette.secondary, fontSize = 11.sp, lineHeight = 16.sp)
            }
            HorizontalDivider(color = palette.border)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("所属档案", color = palette.secondary, fontSize = 11.sp)
                Spacer(Modifier.width(10.dp))
                Spacer(Modifier.weight(1f))
                Row(
                    Modifier.widthIn(max = 220.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp))
                        .background(palette.tile).clickable(role = Role.Button, onClick = onBindClick)
                        .padding(horizontal = 10.dp, vertical = 8.dp).testTag("style-sample-bind-${sample.id}"),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(Icons.Outlined.Link, null, Modifier.size(15.dp), tint = palette.accent)
                    Text(profileName ?: if (sample.styleProfileId != null) "档案不可用" else "未绑定",
                        Modifier.weight(1f, fill = false), color = palette.accent, fontSize = 11.sp, lineHeight = 16.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Icon(Icons.Filled.KeyboardArrowDown, "选择所属档案", Modifier.size(16.dp), tint = palette.accent)
                }
            }
        }
    }
}

@Composable
private fun SampleInfo(text: String, palette: StyleSettingsPalette) {
    Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.Top) {
        Icon(Icons.Outlined.Info, null, Modifier.padding(top = 2.dp).size(14.dp), tint = palette.secondary)
        Text(text, color = palette.secondary, fontSize = 11.sp, lineHeight = 17.sp)
    }
}

/** 文件选择与粘贴保留原有回调；表单在切换及重建时保留，处理期间不可重复提交。 */
@Composable
internal fun ImportSampleDialog(
    busy: Boolean, onPickFile: () -> Unit, onPaste: (String, String) -> Unit, onDismiss: () -> Unit,
    targetProfileName: String? = null
) {
    val palette = rememberStyleSettingsPalette()
    var name by rememberSaveable { mutableStateOf("") }
    var text by rememberSaveable { mutableStateOf("") }
    SampleDialog(
        title = "导入文风样本", subtitle = "文件导入，或直接粘贴一段文字", icon = Icons.Outlined.UploadFile,
        palette = palette, onDismiss = onDismiss, dismissEnabled = !busy,
        tag = "style-sample-import-dialog",
        footer = {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                if (busy) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(Modifier.size(15.dp), color = palette.accent, strokeWidth = 2.dp)
                        Text("正在解析样本并生成片段向量，请稍候…", color = palette.secondary, fontSize = 11.sp, lineHeight = 17.sp)
                    }
                }
                SamplePrimaryButton("导入粘贴文本", palette, {
                    if (!busy && text.isNotBlank()) {
                        onPaste(name, text)
                        onDismiss()
                    }
                }, enabled = !busy && text.isNotBlank(), modifier = Modifier.fillMaxWidth().testTag("style-sample-paste-submit"))
            }
        }
    ) {
        SampleInfo("使用在线向量服务时，导入会将样本片段发给服务商，可能产生费用。请确认你有权发送这些内容。", palette)
        val shape = RoundedCornerShape(12.dp)
        Row(Modifier.fillMaxWidth().clip(shape).background(palette.tile)
            .clickable(enabled = !busy, role = Role.Button, onClick = onPickFile)
            .padding(14.dp).testTag("style-sample-pick-file"), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Outlined.FolderOpen, null, Modifier.size(24.dp), tint = palette.accent)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("选择文件", color = palette.accent, fontSize = 13.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
                Text("支持 TXT、DOCX、EPUB 等文本格式", color = palette.secondary, fontSize = 10.sp, lineHeight = 16.sp)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp), tint = palette.accent)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HorizontalDivider(Modifier.weight(1f), color = palette.border)
            Text("或粘贴文本", color = palette.secondary, fontSize = 11.sp, lineHeight = 17.sp)
            HorizontalDivider(Modifier.weight(1f), color = palette.border)
        }
        val fieldColors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = palette.title, unfocusedTextColor = palette.title,
            focusedBorderColor = palette.accent, unfocusedBorderColor = palette.border,
            focusedLabelColor = palette.accent, unfocusedLabelColor = palette.secondary,
            cursorColor = palette.accent
        )
        OutlinedTextField(
            value = name, onValueChange = { name = it }, enabled = !busy, singleLine = true,
            label = { Text("样本名称（可选）", fontSize = 12.sp) },
            placeholder = { Text("留空时使用「粘贴文本」", fontSize = 12.sp) },
            modifier = Modifier.revealOnIme().fillMaxWidth().testTag("style-sample-name"), shape = shape, colors = fieldColors
        )
        OutlinedTextField(
            value = text, onValueChange = { text = it }, enabled = !busy,
            label = { Text("样本文本", fontSize = 12.sp) },
            placeholder = { Text("粘贴希望保存的文字片段…", fontSize = 12.sp) },
            minLines = 5, maxLines = 8,
            supportingText = { Text("${text.length} 字符", fontSize = 10.sp, color = palette.secondary) },
            modifier = Modifier.revealOnIme().fillMaxWidth().testTag("style-sample-text"), shape = shape, colors = fieldColors
        )
        SampleInfo("样本按约 200 字、优先句末标点切片并生成向量。" +
            if (targetProfileName == null) "导入后为「未绑定 / 未分析」，可稍后绑定档案。"
            else "导入后自动绑定「$targetProfileName」，标签可稍后分析。", palette)
    }
}

@Composable
internal fun StyleBindProfileDialog(
    profiles: List<StyleProfile>, currentProfileId: Long?, onPick: (Long?) -> Unit, onDismiss: () -> Unit
) {
    val palette = rememberStyleSettingsPalette()
    SampleDialog(
        title = "选择所属档案", subtitle = "绑定档案，让样本参与对应文风检索", icon = Icons.Outlined.Link,
        palette = palette, onDismiss = onDismiss, tag = "style-sample-bind-dialog"
    ) {
        SampleProfileOption("未绑定", "保留原文、片段、向量与标签，不参与文风检索",
            selected = currentProfileId == null, palette = palette, onClick = { onPick(null) })
        if (profiles.isEmpty()) {
            SampleInfo("还没有文风档案，请先在「档案」页签新建。", palette)
        } else {
            Text("文风档案", color = palette.secondary, fontSize = 11.sp, lineHeight = 17.sp)
            profiles.forEach { profile ->
                SampleProfileOption(profile.name, "使用该档案的标签与样本检索", currentProfileId == profile.id,
                    palette, onClick = { onPick(profile.id) })
            }
        }
    }
}

@Composable
internal fun StyleProfileActionDialog(
    title: String, subtitle: String, profiles: List<StyleProfile>, onPick: (Long) -> Unit, onDismiss: () -> Unit
) {
    val palette = rememberStyleSettingsPalette()
    SampleDialog(title, "选择要管理的文风档案", Icons.AutoMirrored.Outlined.MenuBook, palette, onDismiss,
        tag = "style-sample-manage-dialog") {
        SampleInfo(subtitle, palette)
        if (profiles.isEmpty()) {
            Text("还没有文风档案", color = palette.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text("请先在「档案」页签新建，再为档案添加样本。", color = palette.secondary, fontSize = 12.sp, lineHeight = 19.sp)
        } else {
            profiles.forEach { profile ->
                SampleProfileOption(profile.name, "绑定 / 解绑 · 标签分析 · 片段预览", false, palette,
                    onClick = { onPick(profile.id) }, showArrow = true)
            }
        }
    }
}

@Composable
private fun SampleProfileOption(
    title: String, subtitle: String, selected: Boolean, palette: StyleSettingsPalette,
    onClick: () -> Unit, showArrow: Boolean = false
) {
    val shape = RoundedCornerShape(12.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(if (selected) palette.tile else palette.card)
        .border(1.dp, if (selected) palette.accent.copy(alpha = 0.45f) else palette.border.decorativeBorder(), shape)
        .then(if (showArrow) Modifier.clickable(role = Role.Button, onClick = onClick)
            else Modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onClick))
        .padding(13.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(Icons.AutoMirrored.Outlined.MenuBook, null, Modifier.size(21.dp), tint = palette.accent)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = palette.title, fontSize = 13.sp, lineHeight = 19.sp,
                fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = palette.secondary, fontSize = 11.sp, lineHeight = 17.sp)
        }
        if (selected) Icon(Icons.Filled.Check, "当前所属档案", Modifier.size(19.dp), tint = palette.accent)
        if (showArrow) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp), tint = palette.secondary)
    }
}

@Composable
private fun SamplePrimaryButton(
    text: String, palette: StyleSettingsPalette, onClick: () -> Unit,
    modifier: Modifier = Modifier, enabled: Boolean = true
) {
    Button(onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = 46.dp),
        shape = RoundedCornerShape(10.dp), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 11.dp),
        colors = ButtonDefaults.buttonColors(containerColor = palette.accent,
            contentColor = appColors.onAccent,
            disabledContainerColor = palette.tile, disabledContentColor = palette.secondary)) {
        Text(text, fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
    }
}

/** 固定标题和操作区，内容可滚动；窄屏、横屏及键盘打开时均受可用高度约束。 */
@Composable
private fun SampleDialog(
    title: String, subtitle: String, icon: ImageVector, palette: StyleSettingsPalette,
    onDismiss: () -> Unit, dismissEnabled: Boolean = true, tag: String,
    footer: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit
) {
    Dialog(onDismissRequest = { if (dismissEnabled) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
            dismissOnBackPress = dismissEnabled, dismissOnClickOutside = dismissEnabled)) {
        CenteredDialogLayout(
            onDismissRequest = { if (dismissEnabled) onDismiss() },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp)
        ) {
            Surface(
                Modifier.widthIn(max = 460.dp).fillMaxWidth().heightIn(max = minOf(720.dp, maxHeight))
                    .testTag(tag).dialogContentTouchShield(),
                shape = RoundedCornerShape(16.dp), color = overlayColor(palette.card), contentColor = palette.title,
                border = uiBorderStroke(1.dp, palette.border), shadowElevation = surfaceElevation(18.dp)
            ) {
                Column {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 14.dp, bottom = 14.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                        SampleIconTile(icon, palette)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(title, color = palette.title, fontSize = 17.sp, lineHeight = 24.sp,
                                fontWeight = FontWeight.SemiBold, modifier = Modifier.semantics { heading() })
                            Text(subtitle, color = palette.secondary, fontSize = 11.sp, lineHeight = 17.sp)
                        }
                        IconButton(onClick = onDismiss, enabled = dismissEnabled) {
                            Icon(Icons.Filled.Close, "关闭$title", Modifier.size(18.dp), tint = palette.secondary)
                        }
                    }
                    HorizontalDivider(color = palette.border)
                    Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(16.dp), verticalArrangement = Arrangement.spacedBy(13.dp), content = content)
                    if (footer != null) {
                        HorizontalDivider(color = palette.border)
                        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) { footer() }
                    }
                }
            }
        }
    }
}
