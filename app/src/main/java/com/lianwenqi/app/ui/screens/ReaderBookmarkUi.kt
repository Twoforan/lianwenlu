package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.ReaderBookmark
import com.lianwenqi.app.data.entity.Volume

/** 添加书签稿的表单；编辑沿用同一表单，修改摘录不会改变书签的定位锚点。 */
@Composable
internal fun ReaderBookmarkDialog(
    bookmark: ReaderBookmark? = null,
    initialContent: String,
    saving: Boolean,
    error: String?,
    onSave: (note: String, content: String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = readerChromeColors()
    val dark = colors.surface.luminance() < 0.5f
    var note by rememberSaveable(bookmark?.id, initialContent) { mutableStateOf(bookmark?.note.orEmpty()) }
    var content by rememberSaveable(bookmark?.id, initialContent) {
        mutableStateOf(bookmark?.content ?: initialContent)
    }
    val title = if (bookmark == null) "添加书签" else "编辑书签"
    val canSave = !saving && content.isNotBlank()
    val fieldBorder = if (dark) colors.divider else Color(0xFFE6E9F0)
    val fieldLabel = if (dark) colors.secondary else Color(0xFF70798C)
    Dialog(
        onDismissRequest = { if (!saving) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = !saving,
            dismissOnClickOutside = !saving,
            usePlatformDefaultWidth = false
        )
    ) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().imePadding().padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier.widthIn(max = 381.dp).fillMaxWidth().heightIn(max = maxHeight)
                    .semantics { paneTitle = title },
                shape = RoundedCornerShape(10.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, colors.divider),
                color = colors.surface,
                contentColor = colors.text
            ) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 15.dp, end = 17.dp, top = 19.dp, bottom = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            Modifier.size(48.dp).background(
                                if (dark) colors.accent.copy(alpha = 0.16f) else Color(0xFFE9E6FF),
                                RoundedCornerShape(15.dp)
                            ),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(Modifier.size(48.dp)) {
                                val symbol = Path().apply {
                                    moveTo(32f, 34f)
                                    lineTo(24f, 28.1667f)
                                    lineTo(16f, 34f)
                                    lineTo(16f, 15.3333f)
                                    cubicTo(16f, 14.0447f, 17.0234f, 13f, 18.2857f, 13f)
                                    lineTo(29.7143f, 13f)
                                    cubicTo(30.9766f, 13f, 32f, 14.0447f, 32f, 15.3333f)
                                    close()
                                }
                                drawContext.transform.scale(size.width / 48f, size.height / 48f, Offset.Zero)
                                drawPath(symbol, colors.accent)
                            }
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                title, Modifier.semantics { heading() }, color = colors.text,
                                fontSize = 21.sp, lineHeight = 31.sp, fontWeight = FontWeight.Bold
                            )
                            Text(
                                if (bookmark == null) "创建一条可以跳转的" else "修改书签内容与备注",
                                color = colors.secondary, fontSize = 10.sp, lineHeight = 15.sp
                            )
                        }
                    }
                    HorizontalDivider(color = colors.divider)
                    Column(Modifier.fillMaxWidth().padding(start = 17.dp, end = 17.dp, top = 12.dp, bottom = 21.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            Box(Modifier.size(3.dp, 12.dp).background(colors.accent, RoundedCornerShape(2.dp)))
                            Text(
                                "书签内容", color = if (dark) colors.text else Color(0xFF24283A),
                                fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text("书签备注", color = fieldLabel, fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(8.dp))
                        ReaderBookmarkField(
                            value = note, onValueChange = { note = it }, label = "书签备注，可留空",
                            placeholder = "例如：转折点", height = 39.dp, singleLine = true,
                            enabled = !saving, colors = colors, borderColor = fieldBorder
                        )
                        Spacer(Modifier.height(17.dp))
                        Text("书签内容", color = fieldLabel, fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(8.dp))
                        ReaderBookmarkField(
                            value = content, onValueChange = { content = it }, label = "书签内容",
                            placeholder = "回显当前页内容也可以自己编辑", height = 193.dp, singleLine = false,
                            enabled = !saving, colors = colors, borderColor = fieldBorder
                        )
                        if (!error.isNullOrBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                error, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                color = if (dark) Color(0xFFFFA8A8) else Color(0xFFC63E4C),
                                fontSize = 11.sp, lineHeight = 17.sp
                            )
                        }
                    }
                    HorizontalDivider(color = colors.divider)
                    Row(
                        Modifier.fillMaxWidth().padding(start = 10.dp, end = 18.dp, top = 20.dp, bottom = 35.dp),
                        horizontalArrangement = Arrangement.spacedBy(11.dp)
                    ) {
                        Box(
                            Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(13.dp))
                                .background(colors.surface).border(1.dp, fieldBorder, RoundedCornerShape(13.dp))
                                .clickable(enabled = !saving, role = Role.Button, onClick = onDismiss),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("取消", color = colors.secondary, fontFamily = FontFamily.Serif, fontSize = 12.sp)
                        }
                        val buttonShape = RoundedCornerShape(13.dp)
                        Box(
                            Modifier.weight(1f).height(44.dp)
                                .shadow(if (canSave) 7.dp else 0.dp, buttonShape)
                                .clip(buttonShape)
                                .background(
                                    Brush.horizontalGradient(
                                        if (canSave || saving) listOf(colors.accent, if (dark) Color(0xFFBAADFF) else Color(0xFF8376F1))
                                        else listOf(colors.divider, colors.divider)
                                    )
                                )
                                .clickable(enabled = canSave, role = Role.Button, onClick = {
                                    if (!saving && content.isNotBlank()) onSave(note.trim(), content.trim())
                                }),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                if (saving) "保存中…" else if (bookmark == null) "添加书签" else "保存修改",
                                color = if (canSave || saving) Color.White else colors.secondary,
                                fontFamily = FontFamily.Serif, fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderBookmarkField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    height: Dp,
    singleLine: Boolean,
    enabled: Boolean,
    colors: ReaderChromeColors,
    borderColor: Color
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val inputStyle = LocalTextStyle.current.copy(
        color = colors.text, fontSize = 11.sp, lineHeight = 17.sp, letterSpacing = 0.sp,
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
        platformStyle = PlatformTextStyle(includeFontPadding = false)
    )
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
        enabled = enabled,
        textStyle = inputStyle,
        singleLine = singleLine,
        cursorBrush = SolidColor(colors.accent),
        interactionSource = interaction,
        decorationBox = { field ->
            Box(
                Modifier.fillMaxWidth()
                    .then(if (singleLine) Modifier.heightIn(min = height) else Modifier.height(height))
                    .border(1.dp, if (focused) colors.accent else borderColor, RoundedCornerShape(10.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart
            ) {
                // 中文提示与空输入可能采用不同的回退字体，统一文字度量并对齐实际首行基线。
                Layout(
                    modifier = Modifier.fillMaxWidth(),
                    content = {
                        if (value.isEmpty()) Text(
                            placeholder, style = inputStyle.copy(color = colors.secondary),
                            modifier = Modifier.testTag("reader-bookmark-hint-$label"),
                            maxLines = if (singleLine) 1 else Int.MAX_VALUE
                        )
                        Box(Modifier.testTag("reader-bookmark-input-text-$label")) { field() }
                    }
                ) { measurables, constraints ->
                    val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
                    val input = measurables.last().measure(childConstraints)
                    val hint = if (value.isEmpty()) measurables.first().measure(childConstraints) else null
                    val hintY = hint?.let { input[FirstBaseline] - it[FirstBaseline] } ?: 0
                    val firstY = minOf(0, hintY)
                    val contentHeight = maxOf(input.height, hint?.let { it.height + hintY } ?: 0) - firstY
                    layout(constraints.maxWidth, contentHeight.coerceIn(constraints.minHeight, constraints.maxHeight)) {
                        hint?.placeRelative(0, hintY - firstY)
                        input.placeRelative(0, -firstY)
                    }
                }
            }
        }
    )
}

/** 书签稿中的卡片列表；显式溢出菜单和长按菜单为静态稿补充的编辑、删除入口。 */
@Composable
internal fun ReaderBookmarkList(
    bookmarks: List<ReaderBookmark>,
    chapters: List<Chapter>,
    volumes: List<Volume>,
    descending: Boolean,
    onSelect: (ReaderBookmark) -> Unit,
    onEdit: (ReaderBookmark) -> Unit,
    onDelete: (ReaderBookmark) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = readerChromeColors()
    val chapterById = remember(chapters) { chapters.associateBy { it.id } }
    val volumeById = remember(volumes) { volumes.associateBy { it.id } }
    val ordered = remember(bookmarks, chapters, volumes, descending) {
        val positions = readerOrderedChapters(chapters, volumes).mapIndexed { index, chapter -> chapter.id to index }.toMap()
        val ascending = bookmarks.sortedWith(
            compareBy<ReaderBookmark> { positions[it.chapterId] ?: Int.MAX_VALUE }
                .thenBy { it.characterOffset }.thenBy { it.createdAt }.thenBy { it.id }
        )
        if (descending) ascending.reversed() else ascending
    }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 19.dp, end = 19.dp, top = 10.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        if (ordered.isEmpty()) {
            item(key = "empty-bookmarks") {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("暂无书签", color = colors.secondary, fontSize = 13.sp, lineHeight = 20.sp)
                    Text(
                        "点击阅读页右上角书签图标添加", color = colors.secondary,
                        fontSize = 11.sp, lineHeight = 17.sp, textAlign = TextAlign.Center
                    )
                }
            }
        }
        items(ordered, key = { it.id }, contentType = { "bookmark" }) { bookmark ->
            val chapter = chapterById[bookmark.chapterId]
            val volumeTitle = volumeById[chapter?.volumeId]?.title?.ifBlank { "未命名分卷" } ?: "未分卷"
            val chapterTitle = chapter?.title?.ifBlank { "未命名章节" } ?: "章节已删除"
            ReaderBookmarkCard(
                bookmark = bookmark,
                location = "$volumeTitle·$chapterTitle",
                onSelect = { onSelect(bookmark) },
                onEdit = { onEdit(bookmark) },
                onDelete = { onDelete(bookmark) }
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ReaderBookmarkCard(
    bookmark: ReaderBookmark,
    location: String,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = readerChromeColors()
    val hasNote = bookmark.note.isNotBlank()
    var menuOpen by remember(bookmark.id) { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        Surface(
            modifier = Modifier.fillMaxWidth().combinedClickable(
                role = Role.Button,
                onClickLabel = "跳转到书签",
                onLongClickLabel = "书签操作",
                onClick = onSelect,
                onLongClick = { menuOpen = true }
            ),
            shape = RoundedCornerShape(10.dp),
            border = androidx.compose.foundation.BorderStroke(
                1.dp, if (colors.surface.luminance() < 0.5f) colors.divider else Color(0xFFE8E8E8)
            ),
            color = colors.surface,
            contentColor = colors.text
        ) {
            Column(Modifier.heightIn(min = if (hasNote) 90.dp else 76.dp)) {
                Column(
                    Modifier.fillMaxWidth().padding(start = 18.dp, end = 50.dp, top = 14.dp, bottom = if (hasNote) 12.dp else 20.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(location, color = colors.text, fontSize = 12.sp, lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        bookmark.content, color = colors.secondary, fontSize = 9.sp, lineHeight = 14.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                }
                if (hasNote) {
                    HorizontalDivider(color = if (colors.surface.luminance() < 0.5f) colors.divider else Color(0xFFE8E8E8))
                    Text(
                        bookmark.note, Modifier.fillMaxWidth().padding(start = 18.dp, end = 10.dp, top = 4.dp, bottom = 9.dp),
                        color = colors.secondary, fontSize = 9.sp, lineHeight = 14.sp,
                        textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        Box(Modifier.align(Alignment.TopEnd)) {
            IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Filled.MoreVert, "书签操作", Modifier.size(18.dp), tint = colors.secondary)
            }
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                containerColor = colors.surface
            ) {
                DropdownMenuItem(
                    text = { Text("编辑书签", color = colors.text, fontSize = 13.sp) },
                    onClick = { menuOpen = false; onEdit() }
                )
                DropdownMenuItem(
                    text = { Text("删除书签", color = if (colors.surface.luminance() < 0.5f) Color(0xFFFFA8A8) else Color(0xFFC63E4C), fontSize = 13.sp) },
                    onClick = { menuOpen = false; onDelete() }
                )
            }
        }
    }
}
