package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.view.PointerIcon.TYPE_HORIZONTAL_DOUBLE_ARROW
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.app.data.entity.Volume
import com.lianwenqi.app.data.entity.outlineCategoryLabel
import com.lianwenqi.app.ui.theme.appColors

internal val PaneGripWidth = 14.dp

@Composable
internal fun PaneGrip(label: String, modifier: Modifier, resize: (Float) -> Unit) {
    val density = LocalDensity.current.density
    Box(modifier.width(PaneGripWidth).fillMaxHeight().background(appColors.page)
        .semantics { contentDescription = label }
        .pointerHoverIcon(PointerIcon(TYPE_HORIZONTAL_DOUBLE_ARROW))
        .draggable(rememberDraggableState { resize(it / density) }, Orientation.Horizontal),
        contentAlignment = Alignment.Center) {
        Box(Modifier.width(1.dp).fillMaxHeight().background(appColors.divider))
        Box(Modifier.size(4.dp, 42.dp).background(appColors.muted.copy(alpha = .6f), RoundedCornerShape(3.dp)))
    }
}

@Composable
internal fun EditorCatalog(
    volumes: List<Volume>, chapters: List<Chapter>, outline: List<OutlineItem>, currentId: Long,
    onChapter: (Long) -> Unit, onEdit: (OutlineItem) -> Unit, modifier: Modifier
) {
    var showOutline by rememberSaveable { mutableStateOf(false) }
    val catalogState = rememberLazyListState()
    val outlineState = rememberLazyListState()
    val ordered = remember(volumes, chapters) {
        val ranks = volumes.associate { it.id to it.sortOrder }
        chapters.sortedWith(compareBy({ ranks[it.volumeId] ?: -1 }, { it.sortOrder }, { it.id }))
    }
    val names = remember(volumes) { volumes.associate { it.id to it.title } }
    val selectedIndex = remember(ordered, currentId) { ordered.indexOfFirst { it.id == currentId } }
    LaunchedEffect(currentId, selectedIndex, showOutline) {
        if (!showOutline && selectedIndex >= 0 && catalogState.layoutInfo.visibleItemsInfo.none { it.index == selectedIndex }) {
            catalogState.scrollToItem(selectedIndex)
        }
    }
    Column(modifier.fillMaxHeight().testTag("editor-catalog").background(appColors.surface)
        .systemBarsPadding().padding(horizontal = 8.dp)) {
        Row(Modifier.padding(vertical = 8.dp)) {
            Box(Modifier.weight(1f)) { SideItem("目录", !showOutline) { showOutline = false } }
            Box(Modifier.weight(1f)) { SideItem("大纲", showOutline) { showOutline = true } }
        }
        if (showOutline) {
            LazyColumn(state = outlineState) {
                if (outline.isEmpty()) item { Text("暂无大纲", Modifier.padding(12.dp), color = appColors.muted) }
                items(outline, key = { it.id }) { item ->
                    SideItem(item.title, false, outlineCategoryLabel(item.category)) { onEdit(item) }
                }
            }
        } else {
            LazyColumn(state = catalogState) {
                items(ordered.size, key = { ordered[it].id }) { index ->
                    val chapter = ordered[index]
                    if (index == 0 || ordered[index - 1].volumeId != chapter.volumeId) {
                        Text(names[chapter.volumeId] ?: "未分卷", color = appColors.muted, fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp))
                    }
                    SideItem(chapter.title.ifBlank { "未命名章节" }, chapter.id == currentId) {
                        if (chapter.id != currentId) onChapter(chapter.id)
                    }
                }
            }
        }
    }
}

/** 编辑表单始终只写入原条目；左栏展开资料供交叉查阅，不切走未保存的草稿。 */
@Composable
internal fun OutlineReferencePane(references: List<OutlineItem>, modifier: Modifier) {
    var expanded by rememberSaveable { mutableStateOf<Long?>(null) }
    Column(modifier.fillMaxHeight().background(appColors.surface, RoundedCornerShape(14.dp)).padding(12.dp)) {
        Text("大纲参考", fontSize = 18.sp, color = appColors.text, modifier = Modifier.padding(12.dp))
        LazyColumn {
            items(references, key = { it.id }) { item ->
                val selected = expanded == item.id
                SideItem(item.title, selected, outlineCategoryLabel(item.category)) {
                    expanded = if (selected) null else item.id
                }
                if (selected) {
                    val detail = remember(item.content) {
                        if (com.lianwenqi.app.data.isStructuredOutlineContent(item.content)) {
                            parseOutlineFields(item.content).drop(1).joinToString("\n") { (name, value) -> "$name：$value" }
                        } else item.content
                    }
                    Text(detail.ifBlank { "暂无内容" }, Modifier.padding(12.dp), fontSize = 14.sp, color = appColors.text)
                }
            }
        }
    }
}
