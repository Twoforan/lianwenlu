package com.lianwenqi.app.creativepersona.ui

import com.lianwenqi.app.ui.theme.uiBorder
import com.lianwenqi.app.ui.theme.uiBorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    PersonaReaderDialog(
        title = location.title,
        subtitle = "原文定位 · 长按正文可选择复制",
        onDismiss = onDismiss
    ) {
        Column(Modifier.weight(1f).fillMaxWidth().background(palette.page)) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val controlsMaxHeight = maxHeight * .38f
                Column(Modifier.fillMaxSize()) {
                    // Long chapter titles and large fonts scroll here instead of displacing the reader.
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = controlsMaxHeight)
                            .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                            Icon(Icons.AutoMirrored.Outlined.MenuBook, null, Modifier.padding(top = 2.dp).size(18.dp), tint = palette.accent)
                            Text(location.chapterTitle, modifier = Modifier.weight(1f), color = palette.title,
                                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        }
                        Text("引用位置 ${location.startOffset}–${location.endOffset}", color = palette.secondary,
                            style = MaterialTheme.typography.bodySmall)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            PersonaActionButton(
                                text = if (wholeChapter) "回到引用上下文" else "按段浏览整章",
                                onClick = { wholeChapter = !wholeChapter; pageStart = null },
                                modifier = Modifier.weight(1f).semantics { selected = wholeChapter }.testTag("persona-source-whole-chapter"),
                                secondary = !wholeChapter
                            )
                            if (pageStart != null) {
                                PersonaTextAction("返回引用位置", { wholeChapter = false; pageStart = null },
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("persona-source-return"))
                            }
                        }
                    }
                    HorizontalDivider(color = palette.border)
                    Surface(
                        modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        shape = RoundedCornerShape(12.dp), color = palette.card, contentColor = palette.title,
                        border = uiBorderStroke(1.dp, palette.border)
                    ) {
                        SelectionContainer(Modifier.fillMaxSize().verticalScroll(scroll).testTag("persona-source-reader").padding(16.dp)) {
                            Text(
                                highlighted,
                                modifier = Modifier.fillMaxWidth().testTag("persona-source-highlight"),
                                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 28.sp),
                                onTextLayout = { layout ->
                                    highlightTop = if (hasHighlight) layout.getBoundingBox(window.highlightStart).top.toInt() else 0
                                }
                            )
                        }
                    }
                }
            }
            HorizontalDivider(color = palette.border)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { pageStart = window.previousPageStart; wholeChapter = true },
                    enabled = window.previousPageStart != null,
                    modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(palette.card)
                        .uiBorder(1.dp, palette.border, RoundedCornerShape(10.dp)).testTag("persona-source-previous")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "上一段", Modifier.size(20.dp),
                        tint = if (window.previousPageStart != null) palette.accent else palette.secondary.copy(alpha = .4f))
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(if (hasHighlight) "引用已高亮" else "引用位于其他段落", color = if (hasHighlight) palette.accent else palette.secondary,
                        style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("原文 ${window.startOffset}–${window.startOffset + window.text.length}", color = palette.secondary,
                        fontSize = 11.sp, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(
                    onClick = { pageStart = window.nextPageStart; wholeChapter = true },
                    enabled = window.nextPageStart != null,
                    modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(palette.card)
                        .uiBorder(1.dp, palette.border, RoundedCornerShape(10.dp)).testTag("persona-source-next")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, "下一段", Modifier.size(20.dp),
                        tint = if (window.nextPageStart != null) palette.accent else palette.secondary.copy(alpha = .4f))
                }
            }
        }
    }
}
