package com.lianwenqi.app.creativepersona.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lianwenqi.app.creativepersona.text.CreativePersonaTextParser
import com.lianwenqi.app.ui.screens.rememberStyleSettingsPalette

internal data class PersonaSourceWindow(
    val text: String,
    val startOffset: Int,
    val highlightStart: Int,
    val highlightEnd: Int,
    val previousPageStart: Int?,
    val nextPageStart: Int?
)

private const val SOURCE_PAGE_CHARS = 6_000

/** A large unstructured chapter is paged; one Compose Text never lays out the whole work. */
internal fun personaSourceWindow(location: PersonaSourceLocation, wholeChapter: Boolean, pageStart: Int? = null): PersonaSourceWindow {
    val source = location.chapterText
    val start = location.startOffset - location.chapterStart
    val end = location.endOffset - location.chapterStart
    require(start >= 0 && end > start && end <= source.length)
    val wantedFrom = when {
        pageStart != null -> pageStart.coerceIn(0, source.lastIndex)
        wholeChapter -> (start / SOURCE_PAGE_CHARS) * SOURCE_PAGE_CHARS
        else -> (start - 400).coerceAtLeast(0)
    }
    val from = CreativePersonaTextParser.safeBoundaryBefore(source, wantedFrom)
    val wantedTo = if (wholeChapter || pageStart != null) {
        minOf(source.length, from + SOURCE_PAGE_CHARS)
    } else {
        minOf(source.length, end + 400, from + SOURCE_PAGE_CHARS)
    }
    // Prefer a boundary before the limit so page size remains bounded even at an emoji.
    val to = CreativePersonaTextParser.safeBoundaryBefore(source, wantedTo)
        .takeIf { it > from } ?: CreativePersonaTextParser.safeBoundaryAfter(source, wantedTo)
    val text = source.substring(from, to)
    val highlightStart = (start - from).coerceIn(0, text.length)
    val highlightEnd = (end - from).coerceIn(highlightStart, text.length)
    return PersonaSourceWindow(
        text, location.chapterStart + from, highlightStart, highlightEnd,
        previousPageStart = if (from > 0) CreativePersonaTextParser.safeBoundaryBefore(source, (from - SOURCE_PAGE_CHARS).coerceAtLeast(0)) else null,
        nextPageStart = to.takeIf { it < source.length }
    )
}

@Composable
internal fun PersonaSourceDialog(location: PersonaSourceLocation, onDismiss: () -> Unit) {
    val palette = rememberStyleSettingsPalette()
    var wholeChapter by rememberSaveable(location.startOffset, location.endOffset) { mutableStateOf(false) }
    var pageStart by rememberSaveable(location.startOffset, location.endOffset) { mutableStateOf<Int?>(null) }
    val window = remember(location, wholeChapter, pageStart) { personaSourceWindow(location, wholeChapter, pageStart) }
    val scroll = rememberScrollState()
    var highlightTop by remember(window) { mutableIntStateOf(0) }
    val hasHighlight = window.highlightEnd > window.highlightStart
    LaunchedEffect(window, highlightTop) {
        scroll.scrollTo((highlightTop - 120).coerceAtLeast(0))
    }
    val highlighted = remember(window, palette.title, palette.accent) {
        buildAnnotatedString {
            append(window.text)
            if (hasHighlight) addStyle(SpanStyle(background = palette.accent.copy(alpha = .24f), color = palette.title, fontWeight = FontWeight.SemiBold), window.highlightStart, window.highlightEnd)
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth(.96f).fillMaxHeight(.92f), shape = RoundedCornerShape(16.dp), color = palette.page, contentColor = palette.title) {
            Column {
                PersonaHeader(location.title, onDismiss)
                Column(Modifier.padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(location.chapterTitle, fontWeight = FontWeight.SemiBold)
                    Text("引用位置 ${location.startOffset}–${location.endOffset}", color = palette.secondary, style = MaterialTheme.typography.bodySmall)
                    Text("本段原文 ${window.startOffset}–${window.startOffset + window.text.length}${if (hasHighlight) " · 引用已高亮" else " · 引用位于其他段落"}", color = palette.secondary, style = MaterialTheme.typography.bodySmall)
                    FilterChip(wholeChapter, { wholeChapter = !wholeChapter; pageStart = null }, label = { Text(if (wholeChapter) "回到引用上下文" else "按段浏览整章") }, modifier = Modifier.testTag("persona-source-whole-chapter"))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton({ pageStart = window.previousPageStart; wholeChapter = true }, enabled = window.previousPageStart != null, modifier = Modifier.testTag("persona-source-previous")) { Text("上一段") }
                        OutlinedButton({ pageStart = window.nextPageStart; wholeChapter = true }, enabled = window.nextPageStart != null, modifier = Modifier.testTag("persona-source-next")) { Text("下一段") }
                    }
                    if (pageStart != null) TextButton({ wholeChapter = false; pageStart = null }, modifier = Modifier.testTag("persona-source-return")) { Text("返回引用位置") }
                }
                SelectionContainer(Modifier.weight(1f).verticalScroll(scroll).padding(18.dp)) {
                    Text(highlighted, modifier = Modifier.fillMaxWidth().testTag("persona-source-highlight"), style = MaterialTheme.typography.bodyLarge, onTextLayout = { layout ->
                        highlightTop = if (hasHighlight) layout.getBoundingBox(window.highlightStart).top.toInt() else 0
                    })
                }
            }
        }
    }
}
