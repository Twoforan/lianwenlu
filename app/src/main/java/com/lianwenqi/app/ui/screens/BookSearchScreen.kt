package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lianwenqi.app.AppContainer
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.ui.appViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

class BookSearchViewModel(container: AppContainer, val bookId: Long) : ViewModel() {
    private val bookRepository = container.bookRepository

    val book: StateFlow<Book?> =
        bookRepository.observeBook(bookId).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val chapters: StateFlow<List<Chapter>> =
        bookRepository.observeChapters(bookId)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
}

/** 全书查找结果：章节、命中次数、首个命中处的片段。 */
private data class BookSearchHit(val chapter: Chapter, val count: Int, val snippet: String)

private fun normalizedText(text: String): String = text.replace('\n', ' ').replace('\r', ' ')

private fun countMatches(content: String, keyword: String): Int {
    if (keyword.isEmpty()) return 0
    var from = 0
    var count = 0
    while (true) {
        val at = content.indexOf(keyword, startIndex = from)
        if (at < 0) return count
        count++
        from = (at + keyword.length).coerceAtMost(content.length)
    }
}

private fun snippetOf(content: String, keyword: String): String {
    val clean = normalizedText(content)
    val at = clean.indexOf(keyword)
    if (at < 0) return clean.take(100)
    val start = (at - 42).coerceAtLeast(0)
    val end = (at + keyword.length + 58).coerceAtMost(clean.length)
    return (if (start > 0) "…" else "") + clean.substring(start, end) +
        (if (end < clean.length) "…" else "")
}

private fun highlightedText(text: String, keyword: String, accent: Color): AnnotatedString {
    if (keyword.isBlank()) return AnnotatedString(text)
    val builder = AnnotatedString.Builder()
    var cursor = 0
    while (cursor < text.length) {
        val at = text.indexOf(keyword, cursor)
        if (at < 0) {
            builder.append(text.substring(cursor))
            break
        }
        builder.append(text.substring(cursor, at))
        builder.pushStyle(SpanStyle(fontWeight = FontWeight.Bold, color = accent))
        builder.append(text.substring(at, at + keyword.length))
        builder.pop()
        cursor = at + keyword.length
    }
    return builder.toAnnotatedString()
}

private data class SearchPalette(
    val page: Color,
    val surface: Color,
    val ink: Color,
    val muted: Color,
    val line: Color,
    val soft: Color,
    val accent: Color,
    val onAccent: Color
)

@Composable
private fun searchPalette(): SearchPalette {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.surface.luminance() < 0.5f
    return if (dark) {
        SearchPalette(
            page = scheme.background,
            surface = scheme.surface,
            ink = scheme.onSurface,
            muted = scheme.onSurfaceVariant,
            line = scheme.outlineVariant,
            soft = scheme.primary.copy(alpha = 0.14f),
            accent = Color(0xFFB0A7FF),
            onAccent = Color(0xFF171722)
        )
    } else {
        SearchPalette(
            page = Color(0xFFF5F6FA),
            surface = Color.White,
            ink = Color(0xFF171722),
            muted = Color(0xFF70798C),
            line = Color(0xFFE8EAF1),
            soft = Color(0xFFF0EDFF),
            accent = Color(0xFF6658E8),
            onAccent = Color.White
        )
    }
}

@Composable
private fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    colors: SearchPalette
) {
    val textStyle = MaterialTheme.typography.bodyLarge.copy(
        color = colors.ink,
        fontSize = 15.sp,
        platformStyle = PlatformTextStyle(includeFontPadding = false)
    )
    val fieldShape = RoundedCornerShape(15.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(fieldShape)
            .background(colors.surface)
            .border(1.dp, colors.line, fieldShape)
            .semantics { contentDescription = "全书查找输入框" }
            .padding(start = 14.dp, end = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Search, null, Modifier.size(21.dp), tint = colors.accent)
        Spacer(Modifier.width(10.dp))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = textStyle,
            cursorBrush = SolidColor(colors.accent),
            modifier = Modifier.weight(1f).padding(vertical = 15.dp),
            decorationBox = { input ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text("输入关键词，查找整本书", style = textStyle.copy(color = colors.muted))
                    }
                    input()
                }
            }
        )
        if (value.isNotEmpty()) {
            IconButton(onClick = { onValueChange("") }) {
                Icon(Icons.Filled.Close, "清空关键词", Modifier.size(18.dp), tint = colors.muted)
            }
        }
    }
}

@Composable
private fun SearchResultCard(
    hit: BookSearchHit,
    index: Int,
    selected: Boolean,
    keyword: String,
    onClick: () -> Unit,
    colors: SearchPalette
) {
    val border = if (selected) colors.accent.copy(alpha = 0.48f) else colors.line
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().testTag("book-search-result-$index"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(if (selected) colors.soft else colors.surface),
        border = BorderStroke(1.dp, border)
    ) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.Top) {
            Box(
                Modifier.size(34.dp).clip(CircleShape).background(if (selected) colors.accent else colors.soft),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "${index + 1}",
                    color = if (selected) colors.onAccent else colors.accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        hit.chapter.title.ifBlank { "未命名章节" },
                        color = colors.ink,
                        fontSize = 15.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${hit.count} 处",
                        color = colors.accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(
                    highlightedText(hit.snippet, keyword, colors.accent),
                    color = colors.muted,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun EmptySearchState(
    hasKeyword: Boolean,
    colors: SearchPalette
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 54.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.size(68.dp).clip(RoundedCornerShape(22.dp)).background(colors.soft),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.Search, null, Modifier.size(32.dp), tint = colors.accent)
        }
        Spacer(Modifier.height(16.dp))
        Text(
            if (hasKeyword) "没有找到匹配内容" else "从一本书里快速定位内容",
            color = colors.ink,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(7.dp))
        Text(
            if (hasKeyword) "试试更短的关键词，或检查关键词是否正确" else "输入关键词后，结果会按章节整理显示",
            color = colors.muted,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun SearchFooter(
    selected: Int,
    resultCount: Int,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onOpen: () -> Unit,
    colors: SearchPalette
) {
    Surface(color = colors.page, tonalElevation = 0.dp) {
        Row(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("当前结果", color = colors.muted, fontSize = 11.sp)
                Text(
                    if (resultCount == 0) "暂无可打开章节" else "${selected + 1} / $resultCount",
                    color = colors.ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            IconButton(enabled = selected > 0, onClick = onPrevious) {
                Icon(Icons.Filled.KeyboardArrowUp, "上一条结果", tint = if (selected > 0) colors.accent else colors.muted.copy(alpha = 0.35f))
            }
            IconButton(enabled = selected < resultCount - 1, onClick = onNext) {
                Icon(Icons.Filled.KeyboardArrowDown, "下一条结果", tint = if (selected < resultCount - 1) colors.accent else colors.muted.copy(alpha = 0.35f))
            }
            Spacer(Modifier.width(8.dp))
            Button(
                enabled = resultCount > 0,
                onClick = onOpen,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = colors.onAccent,
                    disabledContainerColor = colors.soft,
                    disabledContentColor = colors.muted.copy(alpha = 0.6f)
                ),
                shape = RoundedCornerShape(13.dp),
                modifier = Modifier.height(46.dp)
            ) {
                Icon(Icons.Filled.MenuBook, null, Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text("打开章节", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun BookSearchScreen(
    bookId: Long,
    onBack: () -> Unit,
    onOpenChapter: (Long) -> Unit
) {
    val vm = appViewModel(key = "book-search-$bookId") { BookSearchViewModel(it, bookId) }
    val book by vm.book.collectAsState()
    val chapters by vm.chapters.collectAsState()
    val colors = searchPalette()

    var keyword by remember { mutableStateOf("") }
    var searchTitle by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(0) }
    val resultListState = rememberLazyListState()

    val hits = remember(chapters, keyword, searchTitle) {
        if (keyword.isBlank()) emptyList()
        else chapters.mapNotNull { chapter ->
            val contentCount = countMatches(chapter.content, keyword)
            val titleCount = if (searchTitle) countMatches(chapter.title, keyword) else 0
            val count = contentCount + titleCount
            if (count == 0) null
            else BookSearchHit(
                chapter = chapter,
                count = count,
                snippet = if (contentCount > 0) snippetOf(chapter.content, keyword)
                else "标题匹配：${normalizedText(chapter.title)}"
            )
        }
    }
    val safeSelected = selected.coerceIn(0, (hits.size - 1).coerceAtLeast(0))
    val total = hits.sumOf { it.count }

    LaunchedEffect(safeSelected, hits.size) {
        if (hits.isNotEmpty()) resultListState.animateScrollToItem(safeSelected)
    }

    Scaffold(
        containerColor = colors.page,
        bottomBar = {
            SearchFooter(
                selected = safeSelected,
                resultCount = hits.size,
                onPrevious = { selected = (safeSelected - 1).coerceAtLeast(0) },
                onNext = { selected = (safeSelected + 1).coerceAtMost(hits.lastIndex) },
                onOpen = { hits.getOrNull(safeSelected)?.let { onOpenChapter(it.chapter.id) } },
                colors = colors
            )
        }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 10.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = colors.ink)
                }
                Column(Modifier.weight(1f)) {
                    Text("全书查找", color = colors.ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(
                        book?.title?.let { "《$it》" } ?: "正在加载书籍…",
                        color = colors.muted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (keyword.isNotBlank()) {
                    Text(
                        "$total 处",
                        color = colors.accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                SearchField(keyword, { keyword = it; selected = 0 }, colors)
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        onClick = { searchTitle = !searchTitle },
                        shape = RoundedCornerShape(10.dp),
                        color = if (searchTitle) colors.soft else colors.surface,
                        border = BorderStroke(1.dp, if (searchTitle) colors.accent.copy(alpha = 0.35f) else colors.line),
                        modifier = Modifier.semantics {
                            role = Role.Checkbox
                            contentDescription = "搜索章节标题"
                            this.selected = searchTitle
                        }
                    ) {
                        Row(
                            Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier.size(16.dp).clip(RoundedCornerShape(5.dp))
                                    .background(if (searchTitle) colors.accent else colors.surface)
                                    .border(1.dp, if (searchTitle) colors.accent else colors.line, RoundedCornerShape(5.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (searchTitle) Text("✓", color = colors.onAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.width(7.dp))
                            Text(
                                "搜索章节标题",
                                color = if (searchTitle) colors.accent else colors.muted,
                                fontSize = 12.sp,
                                fontWeight = if (searchTitle) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        if (keyword.isBlank()) "输入关键词后自动查找" else "在 ${chapters.size} 个章节中找到 $total 处",
                        color = colors.muted,
                        fontSize = 12.sp
                    )
                }
            }

            HorizontalDivider(color = colors.line)

            if (hits.isEmpty()) {
                EmptySearchState(keyword.isNotBlank(), colors)
            } else {
                LazyColumn(
                    state = resultListState,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(hits, key = { _, hit -> hit.chapter.id }) { index, hit ->
                        SearchResultCard(
                            hit = hit,
                            index = index,
                            selected = index == safeSelected,
                            keyword = keyword,
                            onClick = { selected = index },
                            colors = colors
                        )
                    }
                }
            }
        }
    }
}
