package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Article
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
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
import com.lianwenqi.app.data.entity.Prompt
import com.lianwenqi.app.data.entity.PromptType
import com.lianwenqi.app.ui.components.DialogOutsideDismissLayer
import com.lianwenqi.app.ui.components.dialogContentTouchShield

private class ModelPromptColors(dark: Boolean) {
    val surface = if (dark) Color(0xFF201F28) else Color.White
    val card = if (dark) Color(0xFF292733) else Color(0xFFF7F7FB)
    val line = if (dark) Color(0xFF383543) else Color(0xFFEBEEF4)
    val title = if (dark) Color(0xFFF2EFF7) else Color(0xFF202126)
    val body = if (dark) Color(0xFFB1ACBD) else Color(0xFF70788A)
    val hint = if (dark) Color(0xFF9C97A8) else Color(0xFF8B93A5)
    val accent = if (dark) Color(0xFFB0A7FF) else Color(0xFF6658E8)
    val soft = if (dark) Color(0xFF37304F) else Color(0xFFF3F1FF)
    val onAccent = if (dark) Color(0xFF231A54) else Color.White
}

@Composable
private fun modelPromptColors() = ModelPromptColors(MaterialTheme.colorScheme.surface.luminance() < 0.5f)

/** MODEL 类型防御过滤位于组件内部，避免其他入口传入快捷提示词后被误套用。 */
@Composable
internal fun ModelPromptPickerDialog(
    prompts: List<Prompt>,
    onDismiss: () -> Unit,
    onPick: (Prompt) -> Unit
) {
    val colors = modelPromptColors()
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var query by rememberSaveable { mutableStateOf("") }
    val modelPrompts = remember(prompts) { prompts.filter { it.type == PromptType.MODEL } }
    val keyword = query.trim()
    val shown = remember(modelPrompts, keyword) {
        modelPrompts.filter {
            keyword.isEmpty() || it.title.contains(keyword, ignoreCase = true) || it.content.contains(keyword, ignoreCase = true)
        }
    }
    val dismiss: () -> Unit = {
        focusManager.clearFocus()
        keyboard?.hide()
        onDismiss()
    }

    ModelPromptDialogFrame(dismiss, "model-prompt-picker") {
        // 标题、搜索和卡片共享滚动区；键盘或大字体压缩高度时，底部关闭按钮始终独立可达。
        LazyColumn(
            modifier = Modifier.weight(1f, fill = false).fillMaxWidth().testTag("model-prompt-list"),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "heading") {
                ModelPromptHeading("浏览提示词库", "选择一条模型提示词，应用到当前模型", colors, dismiss)
            }
            item(key = "search") {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                        .testTag("model-prompt-search")
                        .semantics { contentDescription = "搜索模型提示词标题或正文" },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 20.sp),
                    placeholder = { Text("搜索标题或正文", color = colors.hint, fontSize = 12.sp) },
                    leadingIcon = { Icon(Icons.Outlined.Search, null, Modifier.size(20.dp), tint = colors.hint) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }, modifier = Modifier.testTag("model-prompt-search-clear")) {
                                Icon(Icons.Filled.Close, "清空搜索", Modifier.size(18.dp), tint = colors.hint)
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        focusManager.clearFocus()
                        keyboard?.hide()
                    }),
                    colors = modelPromptFieldColors(colors)
                )
            }
            item(key = "count") {
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = colors.soft
                ) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            if (keyword.isEmpty()) "模型提示词 · ${modelPrompts.size} 条" else "找到 ${shown.size} 条 · 共 ${modelPrompts.size} 条模型提示词",
                            color = colors.accent, fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold
                        )
                        Text("点选卡片即可应用；长内容可先展开预览。", color = colors.body, fontSize = 11.sp, lineHeight = 17.sp)
                    }
                }
            }
            if (shown.isEmpty()) {
                item(key = "empty") {
                    ModelPromptEmptyState(
                        hasModelPrompts = modelPrompts.isNotEmpty(),
                        colors = colors,
                        onClearSearch = { query = "" }
                    )
                }
            } else {
                // 加上下标兼容内存预览、新建模板等 id 同为 0 的情况。
                itemsIndexed(shown, key = { index, prompt -> "prompt-$index-${prompt.id}" }) { index, prompt ->
                    ModelPromptPreviewCard(
                        prompt = prompt,
                        itemKey = "${prompt.id}-$index",
                        colors = colors,
                        modifier = Modifier.padding(horizontal = 16.dp).testTag("model-prompt-card-${prompt.id}-$index"),
                        onPick = {
                            focusManager.clearFocus()
                            keyboard?.hide()
                            onPick(prompt)
                        }
                    )
                }
            }
        }
        HorizontalDivider(color = colors.line)
        ModelPromptAction(
            "关闭", dismiss,
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).testTag("model-prompt-picker-close"),
            colors = colors
        )
    }
}

@Composable
private fun ModelPromptPreviewCard(
    prompt: Prompt,
    itemKey: String,
    colors: ModelPromptColors,
    modifier: Modifier = Modifier,
    onPick: () -> Unit
) {
    var expanded by rememberSaveable(prompt.id, prompt.title, prompt.content) { mutableStateOf(false) }
    var hasOverflow by remember(prompt.content) { mutableStateOf(false) }
    Surface(
        onClick = onPick,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.card,
        border = BorderStroke(1.dp, colors.line)
    ) {
        Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ModelPromptIcon(colors)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        prompt.title.ifBlank { "未命名模型提示词" }, color = colors.title,
                        fontSize = 13.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold
                    )
                    Text("${prompt.content.length} 字 · 点选应用", color = colors.hint, fontSize = 11.sp, lineHeight = 17.sp)
                }
                Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(17.dp), tint = colors.accent)
            }
            Text(
                prompt.content, modifier = Modifier.testTag("model-prompt-preview-$itemKey"),
                color = colors.body, fontSize = 12.sp, lineHeight = 19.sp,
                maxLines = if (expanded) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { if (!expanded) hasOverflow = it.hasVisualOverflow }
            )
            if (expanded || hasOverflow) {
                TextButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.heightIn(min = 44.dp).testTag("model-prompt-expand-$itemKey"),
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.accent),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                ) {
                    Text(if (expanded) "收起全文" else "展开全文", fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun ModelPromptEmptyState(
    hasModelPrompts: Boolean,
    colors: ModelPromptColors,
    onClearSearch: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("model-prompt-empty"),
        shape = RoundedCornerShape(16.dp),
        color = colors.card,
        border = BorderStroke(1.dp, colors.line)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(Modifier.size(44.dp).background(colors.soft, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                Icon(if (hasModelPrompts) Icons.Outlined.Search else Icons.Outlined.Article, null, Modifier.size(22.dp), tint = colors.accent)
            }
            Text(
                if (hasModelPrompts) "没有找到匹配的提示词" else "还没有模型提示词",
                color = colors.title, fontSize = 13.sp, lineHeight = 20.sp,
                fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center
            )
            Text(
                if (hasModelPrompts) "试试其他标题或正文关键词，或清空搜索查看全部。"
                else "前往「提示词库 → 模型提示词」添加后，即可回到这里选择。你也可以关闭此窗口，直接编辑当前模型的预设提示词。",
                color = colors.body, fontSize = 12.sp, lineHeight = 19.sp, textAlign = TextAlign.Center
            )
            if (hasModelPrompts) {
                TextButton(
                    onClick = onClearSearch,
                    modifier = Modifier.heightIn(min = 44.dp).testTag("model-prompt-empty-clear"),
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.accent)
                ) { Text("清空搜索", fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

@Composable
private fun ModelPromptDialogFrame(
    onDismiss: () -> Unit,
    tag: String,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = modelPromptColors()
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        BoxWithConstraints(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.union(WindowInsets.ime)),
            contentAlignment = Alignment.Center
        ) {
            DialogOutsideDismissLayer(onDismiss)
            Surface(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp)
                    .widthIn(max = 480.dp).fillMaxWidth()
                    .heightIn(max = (maxHeight - 32.dp).coerceAtLeast(1.dp).coerceAtMost(720.dp))
                    .testTag(tag).dialogContentTouchShield(),
                shape = RoundedCornerShape(16.dp),
                color = colors.surface,
                contentColor = colors.title,
                border = BorderStroke(1.dp, colors.line),
                shadowElevation = 18.dp
            ) { Column(content = content) }
        }
    }
}

@Composable
private fun ModelPromptHeading(title: String, subtitle: String, colors: ModelPromptColors, onDismiss: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 14.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ModelPromptIcon(colors)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, Modifier.semantics { heading() }, color = colors.title, fontSize = 18.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = colors.hint, fontSize = 11.sp, lineHeight = 17.sp)
        }
        IconButton(onClick = onDismiss) {
            Icon(Icons.Filled.Close, "关闭$title", Modifier.size(18.dp), tint = colors.hint)
        }
    }
}

@Composable
private fun ModelPromptIcon(colors: ModelPromptColors) {
    Box(Modifier.size(44.dp).background(colors.soft, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
        Icon(Icons.Outlined.Article, null, Modifier.size(22.dp), tint = colors.accent)
    }
}

@Composable
private fun ModelPromptAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier,
    colors: ModelPromptColors,
    primary: Boolean = false
) {
    val shape = RoundedCornerShape(12.dp)
    val padding = PaddingValues(horizontal = 6.dp, vertical = 12.dp)
    if (primary) {
        Button(
            onClick = onClick, modifier = modifier.heightIn(min = 46.dp), shape = shape,
            colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
            contentPadding = padding
        ) { Text(label, fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center) }
    } else {
        OutlinedButton(
            onClick = onClick, modifier = modifier.heightIn(min = 46.dp), shape = shape,
            border = BorderStroke(1.dp, colors.line),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.body),
            contentPadding = padding
        ) { Text(label, fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center) }
    }
}

@Composable
private fun modelPromptFieldColors(colors: ModelPromptColors) = OutlinedTextFieldDefaults.colors(
    focusedTextColor = colors.title,
    unfocusedTextColor = colors.title,
    focusedContainerColor = colors.card,
    unfocusedContainerColor = colors.card,
    focusedBorderColor = colors.accent,
    unfocusedBorderColor = colors.line,
    cursorColor = colors.accent,
    selectionColors = androidx.compose.foundation.text.selection.TextSelectionColors(
        handleColor = colors.accent,
        backgroundColor = colors.accent.copy(alpha = 0.2f)
    )
)
