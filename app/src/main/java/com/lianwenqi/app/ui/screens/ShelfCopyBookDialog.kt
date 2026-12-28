package com.lianwenqi.app.ui.screens

import android.widget.Toast
import com.lianwenqi.app.ui.theme.overlayColor
import com.lianwenqi.app.ui.theme.surfaceElevation
import com.lianwenqi.app.ui.theme.decorativeBorder
import com.lianwenqi.app.ui.theme.uiBorder
import com.lianwenqi.app.ui.theme.uiBorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.ui.theme.AppPalette
import com.lianwenqi.app.ui.theme.appPalette
import com.lianwenqi.app.ui.components.CenteredDialogLayout
import com.lianwenqi.app.ui.components.dialogContentTouchShield
import com.lianwenqi.app.data.OutlineVersionInfo
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.ui.components.BookCover
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 与书架分组弹窗保持一致，显式跟随书架的日 / 夜间模式。 */
private class CopyBookDialogColors(palette: AppPalette) {
    val surface = palette.surface
    val card = palette.page
    val border = palette.divider
    val title = palette.text
    val body = palette.muted
    val hint = palette.muted
    val accent = palette.accent
    val accentSoft = palette.accentSoft
    val onAccent = palette.onAccent
}

/** 书架默认使用当前大纲，大纲版本页传入正在查看的版本。 */
@Composable
internal fun ShelfCopyBookDialog(
    book: Book,
    vm: BookshelfViewModel,
    initialVersionId: Long? = null,
    onDismiss: () -> Unit,
    onCopied: (Long) -> Unit = {}
) {
    val context = LocalContext.current
    val night by vm.nightMode.collectAsState()
    val busy by vm.copyingBook.collectAsState()
    val versions by remember(vm, book.id) { vm.copyVersions(book.id) }.collectAsState(initial = null)
    var selectedId by rememberSaveable(book.id, initialVersionId) { mutableStateOf(initialVersionId) }
    ShelfCopyBookDialog(
        book = book, night = night, onDismiss = onDismiss,
        versions = versions?.getOrNull().orEmpty(), selectedVersionId = selectedId,
        onSelectVersion = { selectedId = it }, loading = versions == null,
        readFailed = versions?.isFailure == true, busy = busy,
        onCopy = { outline, summaries, content ->
            vm.copyBook(
                book.id, outline, summaries, content, selectedId.takeIf { outline },
                onError = { Toast.makeText(context, it, Toast.LENGTH_LONG).show() },
                onCopied = { newId ->
                    onDismiss()
                    Toast.makeText(context, "已复制为新书", Toast.LENGTH_SHORT).show()
                    onCopied(newId)
                }
            )
        }
    )
}

@Composable
internal fun ShelfCopyBookDialog(
    book: Book,
    night: Boolean,
    onDismiss: () -> Unit,
    versions: List<OutlineVersionInfo> = emptyList(),
    selectedVersionId: Long? = null,
    onSelectVersion: (Long?) -> Unit = {},
    loading: Boolean = false,
    readFailed: Boolean = false,
    busy: Boolean = false,
    onCopy: (copyOutline: Boolean, copySummaries: Boolean, copyContent: Boolean) -> Unit
) {
    var copyOutline by rememberSaveable(book.id) { mutableStateOf(true) }
    var copySummaries by rememberSaveable(book.id) { mutableStateOf(false) }
    var copyContent by rememberSaveable(book.id) { mutableStateOf(false) }
    var keepStory by rememberSaveable(book.id, selectedVersionId) { mutableStateOf(false) }
    val colors = CopyBookDialogColors(appPalette(night))
    val selected = versions.firstOrNull { it.id == selectedVersionId }
    val missing = copyOutline && selectedVersionId != null && selected == null
    val throughVolume = selected?.takeUnless { it.isOriginal }?.volumeId
    val branch = copyOutline && throughVolume != null
    val hasRange = throughVolume != null && throughVolume > 0L
    val summaries = if (branch) hasRange && keepStory else copySummaries
    val content = if (branch) hasRange && keepStory else copyContent
    val selectedCount = listOf(copyOutline, summaries, content).count { it }
    val canCopy = selectedCount > 0 && !busy && !missing && !(copyOutline && loading)
    val actionShape = RoundedCornerShape(12.dp)
    val dismiss = { if (!busy) onDismiss() }

    Dialog(
        onDismissRequest = dismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        CenteredDialogLayout(
            onDismissRequest = dismiss,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp)
        ) {
            Surface(
                modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth()
                    .heightIn(max = minOf(680.dp, maxHeight)).testTag("shelf-copy-dialog")
                    .dialogContentTouchShield(),
                shape = RoundedCornerShape(16.dp),
                color = overlayColor(colors.surface),
                contentColor = colors.title,
                border = uiBorderStroke(1.dp, colors.border),
                shadowElevation = surfaceElevation(18.dp)
            ) {
                Column {
                    Row(
                        Modifier.fillMaxWidth()
                            .padding(start = 16.dp, end = 6.dp, top = 14.dp, bottom = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(colors.accentSoft),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Outlined.ContentCopy, null, Modifier.size(22.dp), tint = colors.accent)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                "复制本书", modifier = Modifier.semantics { heading() },
                                fontSize = 18.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold
                            )
                            Text("选择内容，创建新的创作副本", color = colors.hint, fontSize = 11.sp, lineHeight = 16.sp)
                        }
                        IconButton(onClick = dismiss, enabled = !busy) {
                            Icon(Icons.Filled.Close, "关闭复制本书", Modifier.size(18.dp), tint = colors.hint)
                        }
                    }
                    HorizontalDivider(color = colors.border)

                    Column(
                        Modifier.weight(1f, fill = false).fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .background(colors.card).uiBorder(1.dp, colors.border, RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            BookCover(
                                book = book,
                                modifier = Modifier.size(width = 42.dp, height = 58.dp).clearAndSetSemantics { },
                                cornerRadius = 5.dp,
                                titleSize = 7
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("复制来源", color = colors.hint, fontSize = 10.sp, lineHeight = 15.sp)
                                Text(
                                    book.title.ifBlank { "未命名书籍" }, color = colors.title, fontSize = 14.sp, lineHeight = 20.sp,
                                    fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis
                                )
                                Text("保留书籍信息、分组与文风绑定", color = colors.body, fontSize = 10.sp, lineHeight = 15.sp)
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("复制内容", Modifier.weight(1f), fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
                            Text("已选 $selectedCount / 3 项", color = colors.accent, fontSize = 11.sp, lineHeight = 17.sp)
                        }
                        CopyBookOptionCard(
                            title = "本书大纲", description = "大纲条目、分类与字段模板",
                            icon = Icons.Outlined.AccountTree, checked = copyOutline, colors = colors, enabled = !busy,
                            modifier = Modifier.testTag("shelf-copy-outline"),
                            onCheckedChange = {
                                copyOutline = it
                                if (!it) onSelectVersion(null)
                            }
                        )
                        if (copyOutline && !loading && (versions.isNotEmpty() || missing)) {
                            CopyBookVersionPicker(versions, selected, missing, colors, enabled = !busy) { version ->
                                if (version?.volumeId != null) {
                                    copySummaries = false
                                    copyContent = false
                                }
                                onSelectVersion(version?.id)
                            }
                        }
                        if (branch) {
                            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                CopyBookOptionCard(
                                    title = "仅复制大纲", description = "从空白首卷首章重新写起",
                                    icon = Icons.Outlined.AccountTree, checked = !keepStory, colors = colors,
                                    modifier = Modifier.testTag("shelf-copy-outline-only"), radio = true, enabled = !busy,
                                    onCheckedChange = { keepStory = false }
                                )
                                if (hasRange) {
                                    CopyBookOptionCard(
                                        title = "保留到此卷的正文与梗概",
                                        description = "仅复制当时记录且仍在范围内的章节及生效卷梗概。含范围外章节的卷梗概会跳过。",
                                        icon = Icons.AutoMirrored.Outlined.MenuBook, checked = keepStory, colors = colors,
                                        modifier = Modifier.testTag("shelf-copy-through-volume"), radio = true, enabled = !busy,
                                        onCheckedChange = { keepStory = true }
                                    )
                                }
                            }
                        } else if (!missing) {
                            CopyBookOptionCard(
                                title = "所有梗概", description = "章节梗概与当前生效的卷梗概",
                                icon = Icons.Outlined.Description, checked = copySummaries, colors = colors,
                                modifier = Modifier.testTag("shelf-copy-summaries"), enabled = !busy,
                                onCheckedChange = { copySummaries = it }
                            )
                            CopyBookOptionCard(
                                title = "章节正文", description = "全部章节正文与目录结构",
                                icon = Icons.AutoMirrored.Outlined.MenuBook, checked = copyContent, colors = colors,
                                modifier = Modifier.testTag("shelf-copy-content"), enabled = !busy,
                                onCheckedChange = { copyContent = it }
                            )
                        }
                    }

                    HorizontalDivider(color = colors.border)
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            when {
                                busy -> "正在创建副本，请稍候…"
                                copyOutline && loading -> "正在读取大纲版本…"
                                copyOutline && readFailed -> "无法读取历史版本。可使用当前大纲，或关闭后重试。"
                                missing -> "所选版本已删除，请重新选择大纲。"
                                selectedCount == 0 -> "请至少选择一项复制内容"
                                branch && !hasRange -> "此版本没有可用的卷章范围，只能复制大纲。"
                                branch && keepStory -> "正文与梗概使用现有内容，不还原旧正文。原书不变。"
                                copyOutline && selected != null && (summaries || content) ->
                                    "勾选梗概或正文会带入原书现有剧情。原书不变。"
                                else -> "新书书名将自动添加序号，原书内容不会改变。"
                            },
                            color = if (canCopy) colors.hint else colors.accent,
                            fontSize = 11.sp, lineHeight = 17.sp,
                            modifier = Modifier.testTag("shelf-copy-hint")
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = dismiss,
                                enabled = !busy,
                                modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                                shape = actionShape,
                                border = uiBorderStroke(1.dp, colors.border),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.body),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp)
                            ) {
                                Text("取消", fontSize = 12.sp, lineHeight = 18.sp)
                            }
                            Button(
                                onClick = { if (canCopy) onCopy(copyOutline, summaries, content) },
                                enabled = canCopy,
                                modifier = Modifier.weight(1f).heightIn(min = 46.dp)
                                    .background(
                                        if (canCopy) colors.accent else colors.card,
                                        actionShape
                                    ).testTag("shelf-copy-confirm"),
                                shape = actionShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.Transparent, contentColor = appColors.onAccent,
                                    disabledContainerColor = Color.Transparent, disabledContentColor = colors.hint
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp)
                            ) {
                                Icon(Icons.Outlined.ContentCopy, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("开始复制", fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CopyBookVersionPicker(
    versions: List<OutlineVersionInfo>,
    selected: OutlineVersionInfo?,
    missing: Boolean,
    colors: CopyBookDialogColors,
    enabled: Boolean,
    onSelect: (OutlineVersionInfo?) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val format = remember { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA) }
    fun label(version: OutlineVersionInfo?) = when {
        version == null -> "当前大纲"
        version.isOriginal -> "原始大纲"
        version.volumeId == null -> if (version.name == "手动保存") version.name else "${version.name} · 手动保存"
        else -> "${version.name} · 更新后"
    }
    fun details(version: OutlineVersionInfo) = "${format.format(Date(version.createdAt))} · ${version.itemCount} 条"
    val shape = RoundedCornerShape(10.dp)
    Box(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().clip(shape).background(colors.card)
                .uiBorder(1.dp, colors.border, shape).testTag("shelf-copy-version")
                .clickable(enabled = enabled, role = Role.Button) { expanded = true }
                .padding(horizontal = 12.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("大纲版本", color = colors.body, fontSize = 12.sp)
            Column(Modifier.weight(1f)) {
                Text(
                    if (missing) "重新选择" else label(selected), color = colors.accent,
                    fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                if (selected != null) Text(details(selected), color = colors.body, fontSize = 11.sp)
            }
            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, tint = colors.body)
        }
        DropdownMenu(
            expanded = enabled && expanded, onDismissRequest = { expanded = false },
            modifier = Modifier.widthIn(max = 300.dp).heightIn(max = 340.dp),
            shape = shape, border = uiBorderStroke(1.dp, colors.border),
            containerColor = overlayColor(colors.surface), tonalElevation = 0.dp, shadowElevation = surfaceElevation(8.dp)
        ) {
            val options = listOf<OutlineVersionInfo?>(null) + versions
            options.forEach { version ->
                val active = !missing && version?.id == selected?.id
                DropdownMenuItem(
                    modifier = Modifier.testTag("shelf-copy-version-${version?.id ?: "current"}"),
                    text = {
                        Column {
                            Text(label(version), color = if (active) colors.accent else colors.title, fontSize = 13.sp)
                            if (version != null) Text(details(version), color = colors.body, fontSize = 11.sp)
                        }
                    },
                    trailingIcon = {
                        if (active) Icon(Icons.Filled.Check, contentDescription = "已选择", tint = colors.accent)
                    },
                    onClick = { expanded = false; onSelect(version) }
                )
            }
        }
    }
}

@Composable
private fun CopyBookOptionCard(
    title: String,
    description: String,
    icon: ImageVector,
    checked: Boolean,
    colors: CopyBookDialogColors,
    modifier: Modifier = Modifier,
    radio: Boolean = false,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    val select = if (radio) {
        Modifier.selectable(selected = checked, enabled = enabled, role = Role.RadioButton) { onCheckedChange(true) }
    } else {
        Modifier.toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange)
    }
    Row(
        modifier.fillMaxWidth().clip(shape)
            .background(if (checked) colors.accentSoft else colors.surface)
            .border(1.dp, if (checked) colors.accent.copy(alpha = 0.45f) else colors.border.decorativeBorder(), shape)
            .then(select)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            Modifier.size(36.dp).clip(RoundedCornerShape(10.dp))
                .background(if (checked) colors.surface else colors.card),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, Modifier.size(20.dp), tint = if (checked) colors.accent else colors.body)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = colors.title, fontSize = 13.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
            Text(description, color = colors.body, fontSize = 11.sp, lineHeight = 17.sp)
        }
        if (radio) {
            RadioButton(
                selected = checked, onClick = null,
                colors = RadioButtonDefaults.colors(selectedColor = colors.accent, unselectedColor = colors.hint)
            )
        } else Box(
            Modifier.size(21.dp).clip(RoundedCornerShape(6.dp))
                .background(if (checked) colors.accent else colors.surface)
                .border(1.dp, if (checked) colors.accent else colors.hint.copy(alpha = 0.55f), RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (checked) Icon(Icons.Filled.Check, null, Modifier.size(15.dp), tint = colors.onAccent)
        }
    }
}
