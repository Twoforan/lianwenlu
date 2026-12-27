package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.app.ui.LocalWindowLayout

import com.lianwenqi.app.ui.theme.overlayColor
import com.lianwenqi.app.ui.theme.surfaceElevation
import com.lianwenqi.app.ui.theme.uiBorder
import com.lianwenqi.app.ui.theme.uiBorderStroke
import com.lianwenqi.app.ui.components.revealOnIme
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Label
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.ui.components.CenteredDialogLayout
import com.lianwenqi.app.ui.components.dialogContentTouchShield

/** 只负责表单呈现；字段载入、模板保存与大纲写入仍由原编辑器处理。 */
@Composable
internal fun OutlineCreationForm(
    categoryLabel: String,
    editing: Boolean,
    fields: List<OutlineField>,
    renameIndex: Int?,
    scrollState: ScrollState,
    onFieldsChange: (List<OutlineField>) -> Unit,
    onRenameIndexChange: (Int?) -> Unit,
    onDeleteField: (Int) -> Unit,
    onSaveTemplate: () -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    showTemplateAction: Boolean = true,
    testTagPrefix: String? = null,
    references: List<OutlineItem> = emptyList()
) {
    val colors = bookDetailColors()
    val canSave = fields.firstOrNull()?.value?.isNotBlank() == true
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        // 先扣除系统栏、刘海和软键盘，再按实际可用空间测量弹窗；长表单只在正文区滚动。
        CenteredDialogLayout(
            onDismissRequest = onDismiss,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            val compact = maxHeight < 360.dp
            val split = LocalWindowLayout.current.twoPanes && maxWidth >= 720.dp && references.isNotEmpty()
            Row(Modifier.widthIn(max = if (split) 960.dp else 560.dp).fillMaxWidth()
                .heightIn(max = 720.dp).dialogContentTouchShield(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (split) OutlineReferencePane(references, Modifier.weight(.42f))
            Surface(
                modifier = Modifier.weight(.58f).widthIn(max = 560.dp).fillMaxWidth()
                    .testTag("outline-creation-dialog")
                    .dialogContentTouchShield(),
                shape = RoundedCornerShape(14.dp),
                color = overlayColor(colors.page),
                contentColor = colors.text,
                border = uiBorderStroke(1.dp, colors.divider),
                shadowElevation = surfaceElevation(16.dp)
            ) {
                Column {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp,
                            top = if (compact) 6.dp else 16.dp, bottom = if (compact) 6.dp else 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier.size(if (compact) 36.dp else 44.dp)
                                .background(appColors.accentSoft, RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Outlined.BookmarkBorder, null, Modifier.size(22.dp), tint = colors.accent)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (editing) "编辑$categoryLabel" else "新建$categoryLabel",
                                fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            if (!compact) Text(
                                "大纲资料 · ${fields.size} 个字段", color = colors.secondary,
                                fontSize = 10.sp, lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Filled.Close, "关闭", Modifier.size(18.dp), tint = colors.secondary)
                        }
                    }
                    HorizontalDivider(color = colors.divider)
                    Column(
                        Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(scrollState)
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(width = 3.dp, height = 12.dp)
                                .background(colors.accent, RoundedCornerShape(2.dp)))
                            Text("大纲信息", Modifier.padding(start = 6.dp), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        }
                        fields.forEachIndexed { index, field ->
                            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        field.name, Modifier.weight(1f), color = colors.secondary, fontSize = 11.sp,
                                        lineHeight = 17.sp, fontWeight = FontWeight.Medium,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis
                                    )
                                    if (index == 0) {
                                        Text("必填", Modifier.padding(start = 8.dp), color = colors.accent, fontSize = 10.sp)
                                    } else {
                                        IconButton(onClick = { onRenameIndexChange(index) }) {
                                            Icon(Icons.Outlined.Edit, "修改项名", Modifier.size(16.dp), tint = colors.secondary)
                                        }
                                        IconButton(onClick = { onDeleteField(index) }) {
                                            Icon(Icons.Outlined.DeleteOutline, "删除该项", Modifier.size(17.dp), tint = colors.secondary)
                                        }
                                    }
                                }
                                if (index > 0 && renameIndex == index) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        OutlineFormInput(
                                            value = field.name,
                                            onValueChange = { value ->
                                                onFieldsChange(fields.toMutableList().also { it[index] = field.copy(name = value) })
                                            },
                                            label = "字段名称", placeholder = "输入字段名称", colors = colors,
                                            modifier = Modifier.weight(1f), singleLine = true,
                                            onDone = { onRenameIndexChange(null) }
                                        )
                                        IconButton(onClick = { onRenameIndexChange(null) }) {
                                            Icon(Icons.Filled.Check, "完成", Modifier.size(20.dp), tint = colors.accent)
                                        }
                                    }
                                }
                                OutlineFormInput(
                                    value = field.value,
                                    onValueChange = { value ->
                                        onFieldsChange(fields.toMutableList().also { it[index] = field.copy(value = value) })
                                    },
                                    label = field.name,
                                    placeholder = if (index == 0) "输入条目在列表中显示的标题" else "请输入${field.name}",
                                    colors = colors,
                                    modifier = testTagPrefix?.let { Modifier.testTag("${it}_field_$index") } ?: Modifier,
                                    minLines = 1,
                                    maxLines = if (index == 0) 3 else 6
                                )
                                if (index == 0) Text(
                                    "作为大纲列表中的显示标题。", color = colors.secondary.copy(alpha = 0.85f),
                                    fontSize = 10.sp, lineHeight = 16.sp
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = { onFieldsChange(fields + OutlineField("新增项", "")) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, colors.accent.copy(alpha = 0.3f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = appColors.accentSoft, contentColor = colors.accent
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Filled.Add, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("新增项+", fontSize = 12.sp)
                        }
                        if (showTemplateAction) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                TextButton(
                                    onClick = onSaveTemplate,
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.textButtonColors(contentColor = colors.accent)
                                ) {
                                    Icon(Icons.Outlined.Save, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("保存当前表", fontSize = 12.sp)
                                }
                                Text(
                                    "保存为模板后，下次新建${categoryLabel}时沿用这些字段。",
                                    color = colors.secondary, fontSize = 10.sp, lineHeight = 17.sp
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = colors.divider)
                    // 固定操作区只保留一行，键盘弹出和小屏下仍可取消或保存。
                    Row(
                        Modifier.fillMaxWidth().padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                                .then(testTagPrefix?.let { Modifier.testTag("${it}_edit_cancel") } ?: Modifier),
                            shape = RoundedCornerShape(13.dp), border = uiBorderStroke(1.dp, colors.divider),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.secondary),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                        ) { Text("取消", fontSize = 12.sp) }
                        Button(
                            onClick = onSave, enabled = canSave,
                            modifier = Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(13.dp))
                                .background(colors.accent.copy(alpha = if (canSave) 1f else 0.45f))
                                .then(testTagPrefix?.let { Modifier.testTag("${it}_edit_apply") } ?: Modifier),
                            shape = RoundedCornerShape(13.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.Transparent, contentColor = appColors.onAccent,
                                disabledContainerColor = Color.Transparent,
                                disabledContentColor = appColors.onAccent.copy(alpha = 0.8f)
                            ),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                        ) {
                            Text("保存", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(14.dp))
                        }
                    }
                }
            }
            }
        }
    }
}

/** 与模型、密钥弹窗一致的外置标签输入框；多行内容限制可见行数，不限制实际文本。 */
@Composable
private fun OutlineFormInput(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    colors: BookDetailColors,
    modifier: Modifier = Modifier,
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = 6,
    onDone: () -> Unit = {}
) {
    val inputStyle = LocalTextStyle.current.copy(color = colors.text, fontSize = 13.sp, lineHeight = 21.sp)
    val visibleMinLines = if (singleLine) 1 else minLines
    val minContentHeight = with(LocalDensity.current) { (inputStyle.lineHeight * visibleMinLines).toDp() }
    BasicTextField(
        value = value, onValueChange = onValueChange,
        modifier = modifier.revealOnIme().fillMaxWidth().semantics { contentDescription = label },
        singleLine = singleLine, minLines = visibleMinLines, maxLines = if (singleLine) 1 else maxLines,
        textStyle = inputStyle,
        cursorBrush = SolidColor(colors.accent),
        keyboardOptions = KeyboardOptions(imeAction = if (singleLine) ImeAction.Done else ImeAction.Default),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        decorationBox = { inner ->
            Box(
                Modifier.fillMaxWidth().heightIn(min = if (visibleMinLines > 1) 96.dp else 44.dp)
                    .clip(RoundedCornerShape(10.dp)).background(colors.page)
                    .uiBorder(1.dp, colors.divider, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 11.dp),
                contentAlignment = Alignment.TopStart
            ) {
                // 中文提示和空输入的字体回退度量可能不同，按实际首行基线对齐。
                Layout(
                    modifier = Modifier.fillMaxWidth().heightIn(min = minContentHeight),
                    content = {
                        if (value.isEmpty()) Text(
                            placeholder, style = inputStyle.copy(color = colors.secondary.copy(alpha = 0.7f)),
                            maxLines = 2, overflow = TextOverflow.Ellipsis
                        )
                        Box(Modifier.testTag("outline-input-text-$label")) { inner() }
                    }
                ) { measurables, constraints ->
                    val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
                    val input = measurables.last().measure(childConstraints)
                    val hint = if (value.isEmpty()) measurables.first().measure(childConstraints) else null
                    val hintY = hint?.let { input[FirstBaseline] - it[FirstBaseline] } ?: 0
                    val height = maxOf(input.height, hint?.let { it.height + hintY } ?: 0)
                        .coerceIn(constraints.minHeight, constraints.maxHeight)
                    layout(constraints.maxWidth, height) {
                        hint?.placeRelative(0, hintY)
                        input.placeRelative(0, 0)
                    }
                }
            }
        }
    )
}

/** 单个标签使用紧凑输入窗，头部、输入和提交区与大纲编辑保持一致。 */
@Composable
internal fun OutlineLabelCreationDialog(
    text: String,
    onTextChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val colors = bookDetailColors()
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        CenteredDialogLayout(
            onDismissRequest = onDismiss,
            modifier = Modifier.padding(24.dp)
        ) {
            Surface(
                Modifier.widthIn(max = 480.dp).fillMaxWidth().dialogContentTouchShield(),
                color = overlayColor(colors.page), contentColor = colors.text,
                shape = RoundedCornerShape(24.dp)
            ) {
                Column {
                    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 16.dp, bottom = 14.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Outlined.Label, null, Modifier.clip(RoundedCornerShape(12.dp))
                            .background(appColors.accentSoft).padding(10.dp).size(22.dp), tint = colors.accent)
                        Column(Modifier.weight(1f)) {
                            Text("新增标签", fontSize = 20.sp, fontWeight = FontWeight.Bold, lineHeight = 28.sp)
                            Text("为大纲内容创建分类", color = colors.secondary, fontSize = 12.sp, lineHeight = 20.sp)
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Filled.Close, "关闭新增标签", Modifier.size(20.dp), tint = colors.secondary)
                        }
                    }
                    HorizontalDivider(color = colors.divider)
                    Column(
                        Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedTextField(
                            value = text, onValueChange = onTextChange,
                            modifier = Modifier.revealOnIme().fillMaxWidth().semantics { contentDescription = "标签名称" },
                            placeholder = { Text("输入新的分类名称") },
                            singleLine = true, shape = RoundedCornerShape(12.dp), colors = outlineCreationTextFieldColors(),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { if (text.isNotBlank()) onConfirm() })
                        )
                        Text("例如：设定、伏笔、时间线", color = colors.secondary, fontSize = 12.sp, lineHeight = 20.sp)
                    }
                    HorizontalDivider(color = colors.divider)
                    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(
                            onClick = onDismiss, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            shape = RoundedCornerShape(12.dp), border = uiBorderStroke(1.dp, colors.divider),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.text)
                        ) { Text("取消", fontSize = 14.sp) }
                        Button(
                            onClick = onConfirm, enabled = text.isNotBlank(), modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accent, contentColor = appColors.onAccent,
                                disabledContainerColor = appColors.accentSoft, disabledContentColor = colors.secondary
                            )
                        ) { Text("添加", fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
        }
    }
}

@Composable
private fun outlineCreationTextFieldColors() = bookDetailColors().let { colors ->
    OutlinedTextFieldDefaults.colors(
        focusedTextColor = colors.text, unfocusedTextColor = colors.text,
        focusedLabelColor = colors.accent, unfocusedLabelColor = colors.secondary,
        focusedBorderColor = colors.accent, unfocusedBorderColor = colors.divider,
        focusedPlaceholderColor = colors.secondary, unfocusedPlaceholderColor = colors.secondary,
        focusedContainerColor = colors.page, unfocusedContainerColor = colors.page, cursorColor = colors.accent
    )
}
