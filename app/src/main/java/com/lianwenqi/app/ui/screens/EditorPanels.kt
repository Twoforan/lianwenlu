package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FindReplace
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Numbers
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.OutlineCategory
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.app.data.entity.Volume
import com.lianwenqi.app.util.StyleSettings
import com.lianwenqi.app.ui.components.DeleteConfirmDialog
import com.lianwenqi.app.util.IMPORTED_FONT_PREFIX
import com.lianwenqi.app.util.importedName
import com.lianwenqi.app.util.readerFontFamily
import com.lianwenqi.app.util.TextTool

internal val TextColors = listOf(
    0xFF1A1A1A.toInt(), 0xFF37474F.toInt(), 0xFF8D6E63.toInt(), 0xFF00695C.toInt(),
    0xFF283593.toInt(), 0xFF6A1B9A.toInt(), 0xFFAD1457.toInt(), 0xFFC62828.toInt()
)

internal val BgColors = listOf(
    0xFFFFFFFF.toInt(), 0xFFF7F5F0.toInt(), 0xFFFFF8E1.toInt(), 0xFFE8F5E9.toInt(),
    0xFFE3F2FD.toInt(), 0xFFF3E5F5.toInt(), 0xFF1B1B1B.toInt(), 0xFFECEFF1.toInt()
)

/** 停靠在底部工具栏上方的面板最大高度，超出部分内部滚动。 */
private val PanelMaxHeight = 360.dp

private val EditorPanelAccent = Color(0xFF6658E8)
private val EditorPanelMuted = Color(0xFF9299AB)
private val EditorPanelField = Color(0xFFF5F6FA)
private val EditorPanelOutline = Color(0xFFECEAF0)
private val EditorPanelShape = RoundedCornerShape(12.dp)

/** 上拉框内容的统一分组卡片。 */
@Composable
private fun EditorPanelSection(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 14.dp)) {
        Text(title, color = EditorPanelMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        Column(
            Modifier.fillMaxWidth()
                .clip(EditorPanelShape)
                .background(EditorPanelField)
                .border(1.dp, EditorPanelOutline, EditorPanelShape)
                .padding(12.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun EditorPanelSlider(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    onChange: (Float) -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, modifier = Modifier.weight(1f), color = Color(0xFF34343C), fontSize = 12.sp)
            Text(valueText, color = EditorPanelAccent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onChange,
            valueRange = valueRange,
            steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = EditorPanelAccent,
                activeTrackColor = EditorPanelAccent,
                inactiveTrackColor = Color(0xFFE1DDEA)
            )
        )
    }
}

/** 章节正文样式设置：按设计稿组织字体、字号、字重与配色。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StylePanel(
    style: StyleSettings,
    importedFonts: Set<String>,
    onStyle: ((StyleSettings) -> StyleSettings) -> Unit,
    onImportFont: () -> Unit,
    onDeleteFont: (String) -> Unit
) {
    var showAllFonts by remember { mutableStateOf(false) }
    var pendingDeleteFont by remember { mutableStateOf<String?>(null) }
    var textColorDialog by remember { mutableStateOf(false) }
    var bgColorDialog by remember { mutableStateOf(false) }
    val primaryFonts = listOf("默认", "楷体", "衬线", "宋体")
    val extraFonts = listOf("等宽", "手写")
    val importedFontChoices = importedFonts.sortedBy(::importedName).map { spec ->
        val name = importedName(spec)
        IMPORTED_FONT_PREFIX + name to name
    }

    Column(
        Modifier.fillMaxWidth()
            .heightIn(max = 350.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("正文字体", color = EditorPanelMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.weight(1f))
                Text(
                    "＋导入字体",
                    color = EditorPanelAccent,
                    fontSize = 11.sp,
                    modifier = Modifier.clickable(role = Role.Button, onClickLabel = "导入字体", onClick = onImportFont)
                )
                Spacer(Modifier.width(14.dp))
                Text(
                    if (showAllFonts) "收起全部字体" else "展开全部字体",
                    color = EditorPanelAccent,
                    fontSize = 11.sp,
                    modifier = Modifier.clickable(role = Role.Button) { showAllFonts = !showAllFonts }
                )
            }
            Spacer(Modifier.height(12.dp))
            val allFonts = (primaryFonts + extraFonts).map { it to it } + importedFontChoices
            val visibleFonts = if (showAllFonts) allFonts else allFonts.take(8)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                visibleFonts.chunked(4).forEach { fonts ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        fonts.forEach { (key, label) ->
                            val fontFamily = if (key.startsWith(IMPORTED_FONT_PREFIX)) {
                                readerFontFamily(key, importedFonts)
                            } else {
                                TextTool.fontFamilyOf(key)
                            }
                            val importedSpec = importedFonts.firstOrNull { importedName(it) == label }
                            StyleFontChoice(
                                label = label,
                                selected = style.fontLabel == key,
                                fontFamily = fontFamily,
                                modifier = Modifier.weight(1f),
                                onLongClick = importedSpec?.let { spec -> { pendingDeleteFont = spec } },
                                onClick = {
                                    onStyle { it.copy(fontLabel = key, fontFamily = fontFamily) }
                                }
                            )
                        }
                        repeat(4 - fonts.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }

        HorizontalDivider(color = EditorPanelOutline)

        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("字号", color = EditorPanelMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.weight(1f))
                Text("${style.fontSizeSp.toInt()} sp", color = EditorPanelAccent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                FontSizeButton("A−", onClick = {
                    onStyle { it.copy(fontSizeSp = (it.fontSizeSp.toInt() - 1).coerceAtLeast(12).toFloat()) }
                })
                Slider(
                    value = style.fontSizeSp.coerceIn(12f, 40f),
                    onValueChange = { value -> onStyle { it.copy(fontSizeSp = value) } },
                    valueRange = 12f..40f,
                    steps = 27,
                    modifier = Modifier.weight(1f).height(42.dp).padding(horizontal = 8.dp),
                    thumb = {
                        Box(
                            Modifier.size(19.dp)
                                .background(Color.White, CircleShape)
                                .border(3.dp, EditorPanelAccent, CircleShape)
                        )
                    },
                    track = { state ->
                        val fraction = ((state.value - 12f) / 28f).coerceIn(0f, 1f)
                        Box(
                            Modifier.fillMaxWidth().height(4.dp)
                                .background(Color(0xFFE1DDEA), CircleShape)
                        ) {
                            Box(
                                Modifier.fillMaxWidth(fraction).height(4.dp)
                                    .background(EditorPanelAccent, CircleShape)
                            )
                        }
                    }
                )
                FontSizeButton("A+", onClick = {
                    onStyle { it.copy(fontSizeSp = (it.fontSizeSp.toInt() + 1).coerceAtMost(40).toFloat()) }
                })
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                StyleToggle("B", "粗体", style.bold, Modifier.weight(1f)) {
                    onStyle { it.copy(bold = !it.bold, thin = false) }
                }
                StyleToggle("T", "细体", style.thin, Modifier.weight(1f)) {
                    onStyle { it.copy(thin = !it.thin, bold = false) }
                }
                StyleToggle("/", "斜体", style.italic, Modifier.weight(1f)) {
                    onStyle { it.copy(italic = !it.italic) }
                }
                Box(
                    Modifier.size(34.dp).clip(EditorPanelShape)
                        .background(if (style.center) Color(0xFFF0EDFF) else EditorPanelField)
                        .border(1.dp, if (style.center) Color(0xFFD9D1F8) else EditorPanelOutline, EditorPanelShape)
                        .clickable(onClickLabel = "切换居中对齐") { onStyle { it.copy(center = !it.center) } },
                    contentAlignment = Alignment.Center
                ) {
                    Text("≡", color = if (style.center) EditorPanelAccent else Color(0xFF52525B), fontSize = 18.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        HorizontalDivider(color = EditorPanelOutline)
        EditorPanelColorSection("文字颜色", TextColors, style.textColor, onCustom = { textColorDialog = true }) { color ->
            onStyle { it.copy(textColor = color) }
        }
        HorizontalDivider(color = EditorPanelOutline)
        EditorPanelColorSection("阅读背景", BgColors, style.backgroundColor, onCustom = { bgColorDialog = true }) { color ->
            onStyle { it.copy(backgroundColor = color) }
        }
    }

    if (textColorDialog) {
        ReaderColorPickerDialog(
            title = "自定义字体颜色", initial = style.textColor,
            onConfirm = { color ->
                onStyle { it.copy(textColor = color) }
                textColorDialog = false
            },
            onDismiss = { textColorDialog = false }
        )
    }
    if (bgColorDialog) {
        ReaderColorPickerDialog(
            title = "自定义阅读背景", initial = style.backgroundColor,
            onConfirm = { color ->
                onStyle { it.copy(backgroundColor = color) }
                bgColorDialog = false
            },
            onDismiss = { bgColorDialog = false }
        )
    }
    pendingDeleteFont?.let { spec ->
        DeleteConfirmDialog(
            type = "字体",
            name = importedName(spec),
            note = "删除后将从阅读预览和章节编辑的字体列表中移除。",
            onConfirm = { onDeleteFont(spec); pendingDeleteFont = null },
            onDismiss = { pendingDeleteFont = null }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StyleFontChoice(
    label: String,
    selected: Boolean,
    fontFamily: FontFamily,
    modifier: Modifier,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier.semantics {
            contentDescription = if (onLongClick == null) "$label 字体" else "$label 字体，长按删除"
            this.selected = selected
        }.height(34.dp).clip(shape)
            .background(if (selected) Color(0xFFF0EDFF) else EditorPanelField)
            .border(1.dp, if (selected) Color(0xFFD9D1F8) else EditorPanelOutline, shape)
            .then(
                if (onLongClick == null) Modifier.clickable(onClickLabel = "选择${label}字体", onClick = onClick)
                else Modifier.combinedClickable(
                    role = Role.RadioButton,
                    onClickLabel = "选择${label}字体",
                    onLongClickLabel = "删除${label}字体",
                    onLongClick = onLongClick,
                    onClick = onClick
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (selected) EditorPanelAccent else Color(0xFF34343C),
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            fontFamily = fontFamily,
            maxLines = 1
        )
    }
}

@Composable
private fun FontSizeButton(label: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        Modifier.size(34.dp).clip(shape).background(EditorPanelField)
            .border(1.dp, EditorPanelOutline, shape)
            .clickable(onClickLabel = if (label == "A−") "减小字号" else "增大字号", onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = EditorPanelMuted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun StyleToggle(mark: String, label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier.height(34.dp).clip(shape)
            .background(if (selected) Color(0xFFF0EDFF) else EditorPanelField)
            .border(1.dp, if (selected) Color(0xFFD9D1F8) else EditorPanelOutline, shape)
            .clickable(onClickLabel = "切换$label", onClick = onClick)
            .padding(horizontal = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Text(mark, color = if (selected) EditorPanelAccent else Color(0xFF34343C), fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(4.dp))
        Text(label, color = if (selected) EditorPanelAccent else Color(0xFF34343C), fontSize = 11.sp, maxLines = 1)
    }
}

@Composable
private fun EditorPanelColorSection(
    title: String,
    colors: List<Int>,
    selected: Int,
    onCustom: () -> Unit,
    onPick: (Int) -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = EditorPanelMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.weight(1f))
            Row(
                Modifier.clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClickLabel = "自定义$title", onClick = onCustom)
                    .semantics { contentDescription = "自定义$title" }
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (selected !in colors) {
                    Box(
                        Modifier.size(14.dp).background(Color(selected), CircleShape)
                            .border(1.dp, EditorPanelOutline, CircleShape)
                    )
                }
                Text("自定义", color = EditorPanelAccent, fontSize = 11.sp)
            }
        }
        Spacer(Modifier.height(10.dp))
        ColorRow(colors, selected, onPick)
    }
}

@Composable
private fun ColorRow(colors: List<Int>, selected: Int, onPick: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        colors.forEach { color ->
            val isSelected = color == selected
            Box(
                Modifier.size(30.dp).clip(CircleShape)
                    .background(Color.White)
                    .border(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) EditorPanelAccent else EditorPanelOutline,
                        shape = CircleShape
                    )
                    .clickable(onClickLabel = "选择颜色", onClick = { onPick(color) }),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier.size(22.dp).clip(CircleShape).background(Color(color)),
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        Icon(
                            Icons.Filled.Check,
                            contentDescription = "已选颜色",
                            modifier = Modifier.size(14.dp),
                            tint = if (Color(color).luminance() < 0.45f) Color.White else EditorPanelAccent
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.weight(1f).padding(end = 12.dp), color = Color(0xFF34343C), fontSize = 12.sp)
        SettingsSwitch(checked = checked, onCheckedChange = onChange, label = label)
    }
}

/**
 * 「查看」功能区：功能宫格（工具栏下方）；查找替换由独立上拉面板承载。
 */
@Composable
fun ViewGridPanel(
    wordCount: Int,
    onFindReplace: () -> Unit,
    onBookSearch: () -> Unit,
    onPaste: () -> Unit,
    onSelectAll: () -> Unit,
    onClear: () -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ViewTile("查找替换", Icons.Filled.FindReplace, null, Modifier.weight(1f), onFindReplace)
            ViewTile("全书查找", Icons.Filled.TravelExplore, null, Modifier.weight(1f), onBookSearch)
            ViewTile("字数统计", Icons.Filled.Numbers, "$wordCount 字", Modifier.weight(1f), null)
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ViewTile("粘贴", Icons.Filled.ContentPaste, null, Modifier.weight(1f), onPaste)
            ViewTile("全选", Icons.Filled.SelectAll, null, Modifier.weight(1f), onSelectAll)
            ViewTile("清空", Icons.Filled.DeleteSweep, null, Modifier.weight(1f), onClear)
        }
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun ViewTile(
    label: String,
    icon: ImageVector,
    subtitle: String?,
    modifier: Modifier,
    onClick: (() -> Unit)?
) {
    Column(
        modifier.fillMaxWidth()
            .heightIn(min = 88.dp)
            .clip(EditorPanelShape)
            .background(EditorPanelField)
            .border(1.dp, EditorPanelOutline, EditorPanelShape)
            .clickable(enabled = onClick != null) { onClick?.invoke() }
            .padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier.size(34.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFFF0EDFF)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = EditorPanelAccent)
        }
        Spacer(Modifier.height(5.dp))
        Text(label, color = Color(0xFF34343C), fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (subtitle != null) {
            Text(subtitle, color = EditorPanelAccent, fontSize = 10.sp, maxLines = 1)
        }
    }
}

private data class CatalogGroup(val key: Long, val title: String, val chapters: List<Chapter>)

/** 左侧抽屉：顶部「大纲 / 目录」切换 */
@Composable
fun EditorDrawer(
    chapters: List<Chapter>,
    volumes: List<Volume>,
    outline: List<OutlineItem>,
    currentId: Long,
    wordCount: (String) -> Int,
    onSelect: (Long) -> Unit,
    onNew: (Long?) -> Unit,
    loadFields: suspend (String) -> List<String>,
    onSaveFields: (String, List<String>) -> Unit,
    onSaveOutline: (OutlineItem) -> Unit
) {
    var tab by remember { mutableStateOf(0) }
    var editingOutline by remember { mutableStateOf<OutlineItem?>(null) }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DrawerTab("目录", tab == 0, Modifier.weight(1f)) { tab = 0 }
            DrawerTab("大纲", tab == 1, Modifier.weight(1f)) { tab = 1 }
        }
        HorizontalDivider()
        if (tab == 0) {
            CatalogPanel(
                chapters = chapters,
                volumes = volumes,
                currentId = currentId,
                wordCount = wordCount,
                onSelect = onSelect,
                onNew = onNew
            )
        } else {
            OutlinePanel(outline, onEdit = { editingOutline = it })
        }
    }

    editingOutline?.let { item ->
        OutlineEditorDialog(
            categoryKey = item.category,
            categoryLabel = com.lianwenqi.app.data.entity.outlineCategoryLabel(item.category),
            initial = item,
            loadFields = loadFields,
            onSaveFields = { onSaveFields(item.category, it) },
            onDismiss = { editingOutline = null },
            onSave = { fs ->
                onSaveOutline(
                    item.copy(title = outlineTitleOf(fs), content = outlineContentOf(fs))
                )
                editingOutline = null
            }
        )
    }
}

@Composable
private fun DrawerTab(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
            )
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

/** 「大纲」页签：按分类展示作品大纲 / 人设 / 世界观 / 灵感；点击条目弹窗修改 */
@Composable
fun OutlinePanel(outline: List<OutlineItem>, onEdit: (OutlineItem) -> Unit) {
    // 记录被「收起」的分类，默认全部展开
    val collapsed = remember { mutableStateMapOf<String, Boolean>() }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        if (outline.isEmpty()) {
            Box(
                Modifier.fillMaxWidth().padding(vertical = 40.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("暂无大纲内容", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            OutlineCategory.entries.forEach { cat ->
                val items = outline.filter { it.category == cat.name }
                if (items.isNotEmpty()) {
                    val isExpanded = collapsed[cat.name] != true
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { collapsed[cat.name] = isExpanded }
                            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            if (isExpanded) Icons.Filled.KeyboardArrowDown
                            else Icons.Filled.KeyboardArrowRight,
                            contentDescription = if (isExpanded) "收起" else "展开",
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            cat.label,
                            modifier = Modifier.weight(1f),
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            "${items.size}项",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    items.takeIf { isExpanded }.orEmpty().forEach { item ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clickable { onEdit(item) }
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (item.tag.isNotBlank()) {
                                    Text(
                                        item.tag,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(MaterialTheme.colorScheme.secondaryContainer)
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                    Spacer(Modifier.width(6.dp))
                                }
                                Text(
                                    item.title,
                                    modifier = Modifier.weight(1f),
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Icon(
                                    Icons.Filled.KeyboardArrowRight,
                                    contentDescription = "修改",
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (item.content.isNotBlank()) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    item.content,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** 左侧目录：分卷/章节树（不含「作品相关」），卷显示「N章 M字」，章节显示「M字」 */
@Composable
fun CatalogPanel(
    chapters: List<Chapter>,
    volumes: List<Volume>,
    currentId: Long,
    wordCount: (String) -> Int,
    onSelect: (Long) -> Unit,
    onNew: (Long?) -> Unit,
    showNew: Boolean = true
) {
    var reverse by remember { mutableStateOf(false) }
    val expanded = remember { mutableStateMapOf<Long, Boolean>() }

    val groups = remember(chapters, volumes, reverse) {
        val byVolume = chapters.groupBy { it.volumeId }
        val orderedVolumes = if (reverse) volumes.reversed() else volumes
        orderedVolumes.map { v ->
            CatalogGroup(v.id, v.title, byVolume[v.id].orEmpty().let { if (reverse) it.reversed() else it })
        }
    }
    val orphans = remember(chapters, reverse) {
        chapters.filter { it.volumeId == null }.let { if (reverse) it.reversed() else it }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { reverse = !reverse }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Filled.KeyboardArrowUp,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = if (reverse) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.width(2.dp))
                Text(
                    "倒序",
                    color = if (reverse) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        HorizontalDivider()

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
        ) {
            orphans.forEach { ch ->
                CatalogChapterRow(ch, ch.id == currentId, wordCount, onSelect, startPadding = 16.dp)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            groups.forEach { g ->
                val isExpanded = expanded[g.key] ?: g.chapters.any { it.id == currentId }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { expanded[g.key] = !isExpanded }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        if (isExpanded) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        g.title,
                        modifier = Modifier.weight(1f),
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${g.chapters.size}章 ${g.chapters.sumOf { wordCount(it.content) }}字",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (isExpanded) {
                    g.chapters.forEach { ch ->
                        CatalogChapterRow(ch, ch.id == currentId, wordCount, onSelect, startPadding = 38.dp)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    if (showNew) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { onNew(g.key) }
                                .padding(start = 38.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Filled.Add,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("新建章节", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 18.dp),
                contentAlignment = Alignment.Center
            ) {
                if (!showNew) return@Box
                Text(
                    "＋ 新建章节",
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onNew(null) }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun CatalogChapterRow(
    chapter: Chapter,
    selected: Boolean,
    wordCount: (String) -> Int,
    onSelect: (Long) -> Unit,
    startPadding: Dp
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onSelect(chapter.id) }
            .padding(start = startPadding, end = 16.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            chapter.title,
            modifier = Modifier.weight(1f),
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            "${wordCount(chapter.content)}字",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}