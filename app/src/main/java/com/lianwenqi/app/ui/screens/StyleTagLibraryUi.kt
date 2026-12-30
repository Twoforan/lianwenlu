package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.theme.overlayColor
import com.lianwenqi.app.ui.theme.surfaceElevation
import com.lianwenqi.app.ui.theme.uiBorderStroke
import com.lianwenqi.app.ui.components.revealOnIme
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.data.StyleTagRules
import com.lianwenqi.app.data.entity.StyleSampleChunk
import com.lianwenqi.app.data.entity.StyleTag
import com.lianwenqi.app.data.entity.StyleTagSource
import com.lianwenqi.app.ui.components.CenteredDialogLayout
import com.lianwenqi.app.ui.components.dialogContentTouchShield

/** 与文风管理共用配色；业务状态与数据库操作由调用方持有。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StyleTagLibraryPage(
    title: String,
    subtitle: String,
    isGlobal: Boolean,
    tags: List<StyleTag>,
    usage: Map<Long, Int>,
    query: String,
    onQueryChange: (String) -> Unit,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (StyleTag) -> Unit,
    onDelete: (StyleTag) -> Unit,
    onOpenUsage: (StyleTag) -> Unit
) {
    val palette = rememberStyleSettingsPalette()
    val filtered = remember(tags, query) {
        val term = query.trim()
        tags.filter { term.isEmpty() || it.name.contains(term, true) || it.description.contains(term, true) }
    }
    Scaffold(
        containerColor = palette.page,
        topBar = {
            TopAppBar(
                title = {
                    Text(title, color = palette.title, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = palette.title)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = palette.page)
            )
        }
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).testTag("style-tag-library"),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "overview") {
                TagLibraryCard {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            TagLibraryIcon(Icons.AutoMirrored.Filled.Label, palette)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(if (isGlobal) "共用的写作特征" else "档案的专属标签",
                                    color = palette.title, fontSize = 14.sp, lineHeight = 20.sp,
                                    fontWeight = FontWeight.SemiBold)
                                Text(subtitle, color = palette.secondary, fontSize = 11.sp, lineHeight = 17.sp)
                            }
                        }
                        HorizontalDivider(color = palette.border)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("${tags.size}", color = palette.accent, fontSize = 22.sp,
                                lineHeight = 28.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.width(7.dp))
                            Text("个标签", color = palette.secondary, fontSize = 11.sp)
                            Spacer(Modifier.weight(1f))
                            TagLibraryPrimaryButton("新增标签", onAdd, Modifier.testTag("style-tag-add"), showAddIcon = true)
                        }
                    }
                }
            }
            item(key = "search") {
                OutlinedTextField(
                    value = query, onValueChange = onQueryChange,
                    modifier = Modifier.revealOnIme().fillMaxWidth().testTag("style-tag-search"),
                    placeholder = { Text("搜索标签名称或说明", fontSize = 12.sp) },
                    leadingIcon = { Icon(Icons.Outlined.Search, null, Modifier.size(20.dp)) },
                    trailingIcon = {
                        if (query.isNotEmpty()) IconButton(onClick = { onQueryChange("") }) {
                            Icon(Icons.Filled.Close, "清空搜索", Modifier.size(18.dp))
                        }
                    },
                    singleLine = true, shape = RoundedCornerShape(12.dp),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                    colors = tagLibraryFieldColors(palette)
                )
            }
            item(key = "section") {
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (query.isBlank()) "全部标签" else "搜索结果",
                        Modifier.weight(1f).semantics { heading() }, color = palette.title,
                        fontSize = 13.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
                    Text(if (query.isBlank()) "点击标签查看使用片段" else "找到 ${filtered.size} 个标签",
                        color = palette.secondary, fontSize = 11.sp, lineHeight = 16.sp)
                }
            }
            if (filtered.isEmpty()) {
                item(key = "empty") {
                    TagLibraryCard(Modifier.testTag("style-tag-empty")) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            TagLibraryIcon(if (tags.isEmpty()) Icons.AutoMirrored.Filled.Label else Icons.Outlined.Search, palette)
                            Text(if (tags.isEmpty()) "还没有标签" else "没有匹配的标签", color = palette.title,
                                fontSize = 14.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
                            Text(if (tags.isEmpty()) "添加常用的写作特征，让样本标注更有章可循。"
                                else "试试其他关键词，或清空搜索查看全部标签。",
                                color = palette.secondary, fontSize = 12.sp, lineHeight = 18.sp,
                                textAlign = TextAlign.Center)
                            if (tags.isEmpty()) {
                                TagLibraryPrimaryButton("新增第一个标签", onAdd, showAddIcon = true)
                            } else {
                                TextButton(onClick = { onQueryChange("") }) {
                                    Text("清空搜索", color = palette.accent, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            } else {
                items(filtered, key = { "tag-${it.id}" }) { tag ->
                    StyleTagLibraryCard(tag, usage[tag.id], palette,
                        onEdit = { onEdit(tag) }, onDelete = { onDelete(tag) },
                        onOpenUsage = { onOpenUsage(tag) })
                }
            }
            item(key = "note") {
                TagLibraryNote("清晰的名称与说明，有助于 AI 更准确地理解标签、标注样本。", palette)
            }
        }
    }
}

@Composable
private fun StyleTagLibraryCard(
    tag: StyleTag, usage: Int?, palette: StyleSettingsPalette,
    onEdit: () -> Unit, onDelete: () -> Unit, onOpenUsage: () -> Unit
) {
    TagLibraryCard(Modifier.clip(RoundedCornerShape(12.dp))
        .clickable(role = Role.Button, onClick = onOpenUsage).testTag("style-tag-${tag.id}")) {
        Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp)) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tag.name, Modifier.weight(1f), color = palette.title, fontSize = 14.sp,
                    lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
                Surface(shape = RoundedCornerShape(5.dp), color = palette.tile) {
                    Text(if (tag.source == StyleTagSource.AI) "AI 创建" else "用户创建",
                        Modifier.padding(horizontal = 7.dp, vertical = 3.dp), color = palette.accent,
                        fontSize = 10.sp, lineHeight = 15.sp)
                }
            }
            Spacer(Modifier.height(5.dp))
            Text(tag.description.ifBlank { "暂无说明，可编辑补充标签的使用场景。" },
                color = palette.secondary, fontSize = 12.sp, lineHeight = 19.sp,
                maxLines = 3, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = palette.border)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Description, null, Modifier.size(15.dp), tint = palette.accent)
                Spacer(Modifier.width(6.dp))
                Text(when (usage) {
                    null -> "读取使用情况…"
                    0 -> "尚无片段使用"
                    else -> "$usage 个片段使用"
                }, Modifier.weight(1f), color = palette.secondary, fontSize = 11.sp, lineHeight = 16.sp)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(16.dp), tint = palette.secondary)
                IconButton(onClick = onEdit, modifier = Modifier.testTag("style-tag-edit-${tag.id}")) {
                    Icon(Icons.Outlined.Edit, "编辑 ${tag.name}", Modifier.size(18.dp), tint = palette.accent)
                }
                IconButton(onClick = onDelete, modifier = Modifier.testTag("style-tag-delete-${tag.id}")) {
                    Icon(Icons.Outlined.DeleteOutline, "删除 ${tag.name}", Modifier.size(18.dp), tint = palette.secondary)
                }
            }
        }
    }
}

internal data class TagDraft(val category: String, val name: String = "", val description: String = "")

/** 沿用样本弹窗的标题栏、分区和固定操作区；表单随可用高度滚动。 */
@Composable
internal fun TagEditDialog(
    title: String, initial: TagDraft, isGlobal: Boolean,
    onDismiss: () -> Unit, onConfirm: (TagDraft) -> Unit
) {
    val palette = rememberStyleSettingsPalette()
    var name by rememberSaveable(initial) { mutableStateOf(initial.name) }
    var description by rememberSaveable(initial) { mutableStateOf(initial.description) }
    val normalizedName = StyleTagRules.normalizeName(name)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        CenteredDialogLayout(
            onDismissRequest = onDismiss,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp)
        ) {
            Surface(
                modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth()
                    .heightIn(max = minOf(640.dp, maxHeight)).testTag("style-tag-edit-dialog")
                    .dialogContentTouchShield(),
                shape = RoundedCornerShape(16.dp), color = overlayColor(palette.card), contentColor = palette.title,
                border = uiBorderStroke(1.dp, palette.border), shadowElevation = surfaceElevation(18.dp)
            ) {
                Column {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 14.dp, bottom = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(11.dp)
                    ) {
                        TagLibraryIcon(Icons.AutoMirrored.Filled.Label, palette)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(title, color = palette.title, fontSize = 17.sp, lineHeight = 24.sp,
                                fontWeight = FontWeight.SemiBold, modifier = Modifier.semantics { heading() })
                            Text(if (isGlobal) "全局标签 · 所有档案共用" else "档案标签 · 仅当前档案使用",
                                color = palette.secondary, fontSize = 11.sp, lineHeight = 17.sp)
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Filled.Close, "关闭$title", Modifier.size(18.dp), tint = palette.secondary)
                        }
                    }
                    HorizontalDivider(color = palette.border)
                    Column(
                        Modifier.weight(1f, fill = false).fillMaxWidth()
                            .verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("标签名称", Modifier.weight(1f), color = palette.title, fontSize = 12.sp,
                                    lineHeight = 18.sp, fontWeight = FontWeight.Medium)
                                Text("必填", color = palette.secondary, fontSize = 10.sp, lineHeight = 16.sp)
                            }
                            OutlinedTextField(
                                value = name, onValueChange = { name = it },
                                placeholder = { Text("例如：短句叙事", fontSize = 12.sp) }, singleLine = true,
                                modifier = Modifier.revealOnIme().fillMaxWidth().testTag("style-tag-name")
                                    .semantics { contentDescription = "标签名称" },
                                textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 20.sp),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                shape = RoundedCornerShape(10.dp), colors = tagLibraryFieldColors(palette)
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("定义 / 说明（可选）", color = palette.title, fontSize = 12.sp,
                                lineHeight = 18.sp, fontWeight = FontWeight.Medium)
                            OutlinedTextField(
                                value = description, onValueChange = { description = it },
                                placeholder = { Text("描述这个标签代表的写作特征", fontSize = 12.sp) },
                                minLines = 3, maxLines = 5,
                                modifier = Modifier.revealOnIme().fillMaxWidth().testTag("style-tag-description")
                                    .semantics { contentDescription = "定义 / 说明（可选）" },
                                textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 20.sp),
                                shape = RoundedCornerShape(10.dp), colors = tagLibraryFieldColors(palette)
                            )
                        }
                        Surface(shape = RoundedCornerShape(10.dp), color = palette.tile) {
                            Box(Modifier.fillMaxWidth().padding(12.dp)) {
                                TagLibraryNote(if (isGlobal) "保存到全局标签库，所有文风档案均可使用。"
                                    else "保存到当前档案，不影响全局标签库。", palette)
                            }
                        }
                    }
                    HorizontalDivider(color = palette.border)
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("style-tag-cancel"),
                            shape = RoundedCornerShape(10.dp), border = uiBorderStroke(1.dp, palette.border),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.secondary),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                        ) { Text("取消", fontSize = 12.sp, lineHeight = 18.sp) }
                        TagLibraryPrimaryButton("保存", onClick = {
                            if (normalizedName.isNotBlank()) {
                                onConfirm(TagDraft(initial.category.trim(), normalizedName, description.trim()))
                            }
                        }, modifier = Modifier.weight(1f).testTag("style-tag-save"), enabled = normalizedName.isNotBlank())
                    }
                }
            }
        }
    }
}

/** 按需加载的样本片段列表；长列表使用 LazyColumn，原文可完整滚动阅读。 */
@Composable
internal fun StyleTagUsageDialog(tag: StyleTag, chunks: List<StyleSampleChunk>?, onDismiss: () -> Unit) {
    val palette = rememberStyleSettingsPalette()
    AlertDialog(
        modifier = Modifier.testTag("style-tag-usage-dialog"),
        onDismissRequest = onDismiss, containerColor = overlayColor(palette.card), shape = RoundedCornerShape(16.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                TagLibraryIcon(Icons.Outlined.Description, palette)
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("标签使用片段", color = palette.title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text(tag.name, color = palette.accent, fontSize = 12.sp, lineHeight = 18.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        },
        text = {
            when {
                chunks == null -> Row(Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = palette.accent, strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("正在读取片段…", color = palette.secondary, fontSize = 12.sp)
                }
                chunks.isEmpty() -> Column(Modifier.fillMaxWidth().padding(vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("还没有片段使用该标签", color = palette.title, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text("分析样本并使用此标签后，相关片段会显示在这里。", color = palette.secondary,
                        fontSize = 12.sp, lineHeight = 19.sp, textAlign = TextAlign.Center)
                }
                else -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item { Text("共 ${chunks.size} 个片段", color = palette.secondary, fontSize = 11.sp) }
                    items(chunks, key = { it.id }) { chunk ->
                        Surface(shape = RoundedCornerShape(10.dp), color = palette.page) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Text("第 ${chunk.chunkIndex + 1} 段", color = palette.accent, fontSize = 11.sp,
                                    lineHeight = 16.sp, fontWeight = FontWeight.SemiBold)
                                Text(chunk.text, color = palette.title, fontSize = 12.sp, lineHeight = 21.sp)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭", color = palette.accent) } }
    )
}

@Composable
private fun TagLibraryCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val palette = rememberStyleSettingsPalette()
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), color = palette.card,
        border = uiBorderStroke(1.dp, palette.border), shadowElevation = surfaceElevation(2.dp), content = content)
}

@Composable
private fun TagLibraryIcon(icon: ImageVector, palette: StyleSettingsPalette) {
    Box(Modifier.size(42.dp).clip(RoundedCornerShape(10.dp)).background(palette.tile),
        contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(21.dp), tint = palette.accent)
    }
}

@Composable
private fun TagLibraryNote(text: String, palette: StyleSettingsPalette) {
    Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.Top) {
        Icon(Icons.Outlined.Info, null, Modifier.padding(top = 2.dp).size(14.dp), tint = palette.secondary)
        Text(text, color = palette.secondary, fontSize = 11.sp, lineHeight = 17.sp)
    }
}

@Composable
private fun TagLibraryPrimaryButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    showAddIcon: Boolean = false
) {
    val palette = rememberStyleSettingsPalette()
    Button(onClick = onClick, modifier = modifier.heightIn(min = 48.dp), enabled = enabled,
        shape = RoundedCornerShape(10.dp), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        colors = ButtonDefaults.buttonColors(containerColor = palette.accent,
            contentColor = appColors.onAccent,
            disabledContainerColor = palette.tile, disabledContentColor = palette.secondary)) {
        if (showAddIcon) {
            Icon(Icons.Filled.Add, null, Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(text, fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun tagLibraryFieldColors(palette: StyleSettingsPalette) = OutlinedTextFieldDefaults.colors(
    focusedTextColor = palette.title, unfocusedTextColor = palette.title,
    focusedContainerColor = palette.card, unfocusedContainerColor = palette.card,
    focusedBorderColor = palette.accent, unfocusedBorderColor = palette.border,
    focusedLabelColor = palette.accent, unfocusedLabelColor = palette.secondary,
    unfocusedPlaceholderColor = palette.secondary, cursorColor = palette.accent,
    focusedLeadingIconColor = palette.accent, unfocusedLeadingIconColor = palette.secondary,
    focusedTrailingIconColor = palette.accent, unfocusedTrailingIconColor = palette.secondary
)
