package com.lianwenqi.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.R
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.ReaderBookmark
import com.lianwenqi.app.data.entity.ReaderNote
import com.lianwenqi.app.data.entity.Volume
import com.lianwenqi.app.ui.components.BookCover

/** 预览专用目录；编辑页继续使用支持新建章节的 CatalogPanel。 */
@Composable
internal fun ReaderCatalogDrawer(
    visible: Boolean,
    book: Book?,
    chapters: List<Chapter>,
    volumes: List<Volume>,
    currentId: Long,
    wordCounts: Map<Long, Int>,
    onSelect: (Long) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    bookmarks: List<ReaderBookmark> = emptyList(),
    bookmarksEnabled: Boolean = true,
    onSelectBookmark: (ReaderBookmark) -> Unit = {},
    onEditBookmark: (ReaderBookmark) -> Unit = {},
    onDeleteBookmark: (ReaderBookmark) -> Unit = {},
    notes: List<ReaderNote> = emptyList(),
    onSelectNote: (ReaderNote) -> Unit = {},
    onEditNote: (ReaderNote) -> Unit = {},
    onDeleteNote: (ReaderNote) -> Unit = {}
) {
    var descending by rememberSaveable(book?.id) { mutableStateOf(false) }
    val colors = readerChromeColors()
    BoxWithConstraints(
        modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)
    ) {
        // 稿件为 440px 屏幕、392px 抽屉；大屏限制宽度，左侧始终保留可关闭的遮罩。
        val drawerWidth = minOf(maxWidth * (392f / 440f), 480.dp)
        AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut()) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.17f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClickLabel = "收起章节目录",
                        onClick = onDismiss
                    )
            )
        }
        AnimatedVisibility(
            visible = visible,
            enter = slideInHorizontally(initialOffsetX = { it }),
            exit = slideOutHorizontally(targetOffsetX = { it }),
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            Surface(
                modifier = Modifier.width(drawerWidth).fillMaxHeight()
                    .semantics { paneTitle = "章节目录" },
                shape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp),
                color = colors.surface,
                contentColor = colors.text
            ) {
                ReaderCatalogPanel(
                    book = book,
                    chapters = chapters,
                    volumes = volumes,
                    currentId = currentId,
                    wordCounts = wordCounts,
                    descending = descending,
                    onToggleOrder = { descending = !descending },
                    onSelect = onSelect,
                    onDismiss = onDismiss,
                    bookmarks = bookmarks,
                    bookmarksEnabled = bookmarksEnabled,
                    onSelectBookmark = onSelectBookmark,
                    onEditBookmark = onEditBookmark,
                    onDeleteBookmark = onDeleteBookmark,
                    notes = notes,
                    onSelectNote = onSelectNote,
                    onEditNote = onEditNote,
                    onDeleteNote = onDeleteNote,
                    modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                )
            }
        }
    }
}

private enum class ReaderCatalogTab(val label: String) {
    Chapters("目录"), Bookmarks("书签"), Notes("笔记")
}

private sealed interface ReaderCatalogEntry {
    val key: String

    data class VolumeRow(val group: ReaderVolumeGroup, val expanded: Boolean) : ReaderCatalogEntry {
        override val key: String = "volume-${group.volumeId ?: "unassigned"}"
    }

    data class ChapterRow(val chapter: Chapter, val number: Int) : ReaderCatalogEntry {
        override val key: String = "chapter-${chapter.id}"
    }
}

@Composable
internal fun ReaderCatalogPanel(
    book: Book?,
    chapters: List<Chapter>,
    volumes: List<Volume>,
    currentId: Long,
    wordCounts: Map<Long, Int>,
    descending: Boolean,
    onToggleOrder: () -> Unit,
    onSelect: (Long) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    bookmarks: List<ReaderBookmark> = emptyList(),
    bookmarksEnabled: Boolean = true,
    onSelectBookmark: (ReaderBookmark) -> Unit = {},
    onEditBookmark: (ReaderBookmark) -> Unit = {},
    onDeleteBookmark: (ReaderBookmark) -> Unit = {},
    notes: List<ReaderNote> = emptyList(),
    onSelectNote: (ReaderNote) -> Unit = {},
    onEditNote: (ReaderNote) -> Unit = {},
    onDeleteNote: (ReaderNote) -> Unit = {}
) {
    val colors = readerChromeColors()
    var selectedTab by rememberSaveable(book?.id, bookmarksEnabled) { mutableStateOf(ReaderCatalogTab.Chapters) }
    val activeTab = if (bookmarksEnabled) selectedTab else ReaderCatalogTab.Chapters
    val orderedChapters = remember(chapters, volumes) { readerOrderedChapters(chapters, volumes) }
    val chapterNumbers = remember(orderedChapters) {
        orderedChapters.mapIndexed { index, chapter -> chapter.id to index + 1 }.toMap()
    }
    val groups = remember(orderedChapters, volumes) {
        val byVolume = orderedChapters.groupBy { it.volumeId }
        val knownVolumes = volumes.map { it.id }.toSet()
        val unassigned = orderedChapters.filter { it.volumeId == null || it.volumeId !in knownVolumes }
        buildList {
            if (unassigned.isNotEmpty()) add(ReaderVolumeGroup(null, "未分卷", unassigned))
            volumes.sortedBy { it.sortOrder }.forEach { volume ->
                add(ReaderVolumeGroup(volume.id, volume.title, byVolume[volume.id].orEmpty()))
            }
        }
    }
    val volumeWordCounts = remember(groups, wordCounts) {
        groups.associate { group -> group.volumeId to group.chapters.sumOf { wordCounts[it.id] ?: 0 } }
    }
    val expanded = remember(book?.id, currentId) { mutableStateMapOf<Long?, Boolean>() }
    val entries = remember(groups, chapterNumbers, descending, expanded.toMap(), currentId) {
        buildList {
            val shownGroups = if (descending) groups.reversed() else groups
            shownGroups.forEach { group ->
                val open = expanded[group.volumeId] ?: group.chapters.any { it.id == currentId }
                add(ReaderCatalogEntry.VolumeRow(group, open))
                if (open) {
                    val shownChapters = if (descending) group.chapters.reversed() else group.chapters
                    shownChapters.forEach { chapter ->
                        add(ReaderCatalogEntry.ChapterRow(chapter, chapterNumbers.getValue(chapter.id)))
                    }
                }
            }
        }
    }
    val listState = rememberLazyListState()
    LaunchedEffect(currentId, descending, groups) {
        val readingIndex = entries.indexOfFirst {
            it is ReaderCatalogEntry.ChapterRow && it.chapter.id == currentId
        }
        // 留出前两项，打开目录即可看到当前章与它所属的分卷。
        if (readingIndex >= 0) listState.scrollToItem((readingIndex - 2).coerceAtLeast(0))
    }

    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 24.dp)
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                if (activeTab == ReaderCatalogTab.Chapters) "章节目录" else "书籍详情",
                Modifier.weight(1f).semantics { heading() },
                fontSize = 20.sp, lineHeight = 30.sp, fontWeight = FontWeight.Medium,
                color = colors.text, maxLines = 1
            )
            Row(
                Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp))
                    .clickable(
                        role = Role.Button,
                        onClickLabel = if (descending) "切换为正序" else "切换为倒序",
                        onClick = onToggleOrder
                    ).padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(if (descending) "倒序" else "正序", fontSize = 11.sp, color = colors.accent)
                Icon(Icons.Outlined.SwapVert, null, Modifier.size(12.dp), tint = colors.accent)
            }
            IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Filled.Close, "关闭章节目录", Modifier.size(18.dp), tint = colors.text)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(15.dp)
        ) {
            if (book != null) {
                BookCover(book, Modifier.size(55.dp, 76.dp), cornerRadius = 5.dp, titleSize = 7)
            } else {
                Box(Modifier.size(55.dp, 76.dp).background(colors.divider, RoundedCornerShape(5.dp)))
            }
            Column(
                Modifier.weight(1f).heightIn(min = 76.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    book?.title?.ifBlank { "未命名书籍" } ?: "书籍预览",
                    color = colors.text, fontSize = 15.sp, lineHeight = 23.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${volumes.size}卷·${chapters.size}章·${wordCounts.values.sum()}字",
                    color = colors.secondary, fontSize = 10.sp, lineHeight = 16.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    chapterNumbers[currentId]?.let { "正在读·第${it}章" }
                        ?: if (chapters.isEmpty()) "暂无章节" else "尚未开始阅读",
                    color = colors.accent, fontSize = 9.sp, lineHeight = 14.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        if (bookmarksEnabled) {
            Row(
                Modifier.fillMaxWidth().selectableGroup(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ReaderCatalogTab.entries.forEach { tab ->
                    val selected = activeTab == tab
                    Box(
                        Modifier.weight(1f).heightIn(min = 34.dp)
                            .selectable(selected = selected, role = Role.Tab, onClick = { selectedTab = tab }),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(tab.label, color = if (selected) colors.accent else colors.text, fontSize = 12.sp, lineHeight = 18.sp)
                        if (selected) Box(
                            Modifier.align(Alignment.BottomCenter).width(24.dp).height(2.dp)
                                .background(colors.accent, RoundedCornerShape(1.dp))
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        if (activeTab == ReaderCatalogTab.Notes) {
            ReaderNoteList(
                notes = notes,
                chapters = chapters,
                chapterNumbers = chapterNumbers,
                currentId = currentId,
                descending = descending,
                onSelect = onSelectNote,
                onEdit = onEditNote,
                onDelete = onDeleteNote,
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
        } else if (activeTab == ReaderCatalogTab.Bookmarks) {
            ReaderBookmarkList(
                bookmarks = bookmarks,
                chapters = chapters,
                volumes = volumes,
                descending = descending,
                onSelect = onSelectBookmark,
                onEdit = onEditBookmark,
                onDelete = onDeleteBookmark,
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
        } else LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 20.dp)
        ) {
            items(entries, key = { it.key }, contentType = {
                if (it is ReaderCatalogEntry.VolumeRow) "volume" else "chapter"
            }) { entry ->
                when (entry) {
                    is ReaderCatalogEntry.VolumeRow -> ReaderCatalogVolumeRow(
                        group = entry.group,
                        wordCount = volumeWordCounts[entry.group.volumeId] ?: 0,
                        expanded = entry.expanded,
                        onToggle = { expanded[entry.group.volumeId] = !entry.expanded }
                    )
                    is ReaderCatalogEntry.ChapterRow -> ReaderCatalogChapterRow(
                        chapter = entry.chapter,
                        number = entry.number,
                        wordCount = wordCounts[entry.chapter.id] ?: 0,
                        reading = entry.chapter.id == currentId,
                        onSelect = { onSelect(entry.chapter.id) }
                    )
                }
            }
            if (chapters.isEmpty()) {
                item(key = "empty") {
                    Text(
                        "还没有章节", Modifier.fillMaxWidth().padding(horizontal = 49.dp, vertical = 24.dp),
                        color = colors.secondary, fontSize = 12.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun ReaderCatalogVolumeRow(
    group: ReaderVolumeGroup,
    wordCount: Int,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    val colors = readerChromeColors()
    val volumeColor = if (colors.surface.luminance() < 0.5f) colors.text.copy(alpha = 0.75f)
        else appColors.muted
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp)
            .semantics { stateDescription = if (expanded) "已展开" else "已收起" }
            .clickable(role = Role.Button, onClickLabel = if (expanded) "收起分卷" else "展开分卷", onClick = onToggle)
            .padding(start = 27.dp, end = 24.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Filled.KeyboardArrowDown, null,
            Modifier.size(12.dp).rotate(if (expanded) 0f else -90f), tint = volumeColor
        )
        Spacer(Modifier.width(10.dp))
        Text(
            group.title, Modifier.weight(1f), color = volumeColor,
            fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        Text(
            "${group.chapters.size}章·${wordCount}字", Modifier.padding(start = 8.dp),
            color = colors.secondary, fontSize = 10.sp, lineHeight = 16.sp, maxLines = 1
        )
    }
}

@Composable
private fun ReaderCatalogChapterRow(
    chapter: Chapter,
    number: Int,
    wordCount: Int,
    reading: Boolean,
    onSelect: () -> Unit
) {
    val colors = readerChromeColors()
    val highlight = appColors.accentSoft
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 19.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (reading) highlight else Color.Transparent)
            .selectable(selected = reading, role = Role.Button, onClick = onSelect)
            .heightIn(min = 70.dp).padding(start = 8.dp, end = 13.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            number.toString(), Modifier.width(36.dp),
            color = if (reading) colors.accent else colors.secondary,
            fontSize = 11.sp, lineHeight = 17.sp, maxLines = 1
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(
                chapter.title.ifBlank { "未命名章节" },
                color = if (reading) colors.accent else colors.text,
                fontSize = 12.sp, lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                if (reading) "正在阅读·${wordCount}字" else "${wordCount}字",
                color = colors.secondary, fontSize = 9.sp, lineHeight = 14.sp, maxLines = 1
            )
        }
        if (reading) {
            Spacer(Modifier.width(8.dp))
            Icon(
                painterResource(R.drawable.ic_reader_reading), "正在阅读",
                Modifier.size(13.dp, 18.dp), tint = colors.accent
            )
        }
    }
}
