package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.components.revealOnIme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FindReplace
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.ui.theme.appColors

/** Literal, non-overlapping matches shared by navigation, highlighting and replacement. */
internal fun findChapterMatches(text: String, query: String): List<TextRange> {
    if (query.isEmpty()) return emptyList()
    return buildList {
        var start = text.indexOf(query)
        while (start >= 0) {
            add(TextRange(start, start + query.length))
            start = text.indexOf(query, start + query.length)
        }
    }
}

internal fun nextChapterMatch(
    matches: List<TextRange>,
    selection: TextRange,
    forward: Boolean
): TextRange? {
    if (matches.isEmpty()) return null
    val current = matches.indexOfFirst { it == selection }
    if (current >= 0) {
        return matches[(current + if (forward) 1 else matches.size - 1) % matches.size]
    }
    return if (forward) {
        matches.firstOrNull { it.start >= selection.max } ?: matches.first()
    } else {
        matches.lastOrNull { it.end <= selection.min } ?: matches.last()
    }
}

/** Remains above the keyboard while the editor viewport is free to show the selected match. */
@Composable
internal fun FindReplaceBar(
    find: String,
    replace: String,
    matchCount: Int,
    currentMatch: Int,
    onFindChange: (String) -> Unit,
    onReplaceChange: (String) -> Unit,
    onJump: (Boolean) -> Unit,
    onReplaceCurrent: () -> Unit,
    onReplaceAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val accent = appColors.accent
    val muted = appColors.muted
    val field = appColors.page
    val shape = RoundedCornerShape(12.dp)
    val hasMatches = matchCount > 0
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = appColors.text,
        unfocusedTextColor = appColors.text,
        focusedContainerColor = field,
        unfocusedContainerColor = field,
        focusedBorderColor = accent,
        unfocusedBorderColor = appColors.divider,
        cursorColor = accent,
        focusedPlaceholderColor = muted,
        unfocusedPlaceholderColor = muted
    )
    EditorPanelSheet(title = "查找替换", icon = Icons.Filled.FindReplace, onDismiss = onDismiss) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 280.dp)
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 20.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconButton(
                        onClick = { onJump(false) }, enabled = hasMatches,
                        modifier = Modifier.size(48.dp).background(field, shape)
                    ) {
                        Icon(Icons.Filled.KeyboardArrowUp, "上一条", tint = if (hasMatches) accent else muted.copy(alpha = 0.4f))
                    }
                    IconButton(
                        onClick = { onJump(true) }, enabled = hasMatches,
                        modifier = Modifier.size(48.dp).background(field, shape)
                    ) {
                        Icon(Icons.Filled.KeyboardArrowDown, "下一条", tint = if (hasMatches) accent else muted.copy(alpha = 0.4f))
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = find,
                        onValueChange = onFindChange,
                        placeholder = { Text("查找内容", fontSize = 13.sp) },
                        leadingIcon = { Icon(Icons.Filled.Search, null, Modifier.size(18.dp), tint = muted) },
                        singleLine = true,
                        textStyle = TextStyle(fontSize = 14.sp),
                        shape = shape,
                        colors = fieldColors,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { if (hasMatches) onJump(true) }),
                        modifier = Modifier.revealOnIme().fillMaxWidth().focusRequester(focus).testTag("chapter-editor-find-field")
                    )
                    OutlinedTextField(
                        value = replace,
                        onValueChange = onReplaceChange,
                        placeholder = { Text("替换内容（留空则删除）", fontSize = 13.sp) },
                        singleLine = true,
                        textStyle = TextStyle(fontSize = 14.sp),
                        shape = shape,
                        colors = fieldColors,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { if (hasMatches) onReplaceCurrent() }),
                        modifier = Modifier.revealOnIme().fillMaxWidth().testTag("chapter-editor-replace-field")
                    )
                }
            }
            Text(
                text = when {
                    find.isEmpty() -> "输入关键词，定位本章内容"
                    !hasMatches -> "未找到匹配内容"
                    currentMatch >= 0 -> "第 ${currentMatch + 1} / $matchCount 处"
                    else -> "共 $matchCount 处匹配"
                },
                modifier = Modifier.padding(start = 58.dp),
                color = if (hasMatches) accent else muted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onReplaceCurrent, enabled = hasMatches,
                    shape = shape,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = accent),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) { Text("替换当前", fontSize = 13.sp, maxLines = 1) }
                Button(
                    onClick = onReplaceAll, enabled = hasMatches,
                    shape = shape,
                    colors = ButtonDefaults.buttonColors(containerColor = accent),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) { Text("全部替换", fontSize = 13.sp, maxLines = 1) }
            }
        }
    }
}
