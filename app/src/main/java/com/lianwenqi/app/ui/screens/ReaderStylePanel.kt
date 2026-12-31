package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.theme.overlayColor
import com.lianwenqi.app.ui.theme.decorativeBorder
import com.lianwenqi.app.ui.theme.uiBorder
import com.lianwenqi.app.ui.theme.uiBorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.SliderDefaults
import com.lianwenqi.app.ui.components.CenteredDialog
import com.lianwenqi.app.ui.components.dialogContentTouchShield
import com.lianwenqi.app.util.PageTurnSpeed
import com.lianwenqi.app.util.ReaderTapGrid
import com.lianwenqi.app.util.TapAction
import com.lianwenqi.app.util.CurlStyle
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.R
import com.lianwenqi.app.ui.components.DeleteConfirmDialog
import com.lianwenqi.app.util.IMPORTED_FONT_PREFIX
import com.lianwenqi.app.util.IMPORTED_IMAGE_PREFIX
import com.lianwenqi.app.util.ReaderBackgroundPresets
import com.lianwenqi.app.util.ReaderBackgroundType
import com.lianwenqi.app.util.ReaderPageStyle
import com.lianwenqi.app.util.ReaderSettings
import com.lianwenqi.app.util.ReadingBackground
import com.lianwenqi.app.util.StyleSettings
import com.lianwenqi.app.util.importedName
import com.lianwenqi.app.util.readerBackgroundModel
import kotlin.math.roundToInt

private val StyleShape = RoundedCornerShape(10.dp)
private val BuiltInReaderFonts = listOf("默认", "楷体", "衬线", "宋体")

/** 阅读样式底部抽屉：固定标题，设置区内部滚动，直接复用阅读器的独立偏好。 */
@Composable
internal fun ReaderStylePanel(
    style: StyleSettings,
    reader: ReaderSettings,
    onStyle: ((StyleSettings) -> StyleSettings) -> Unit,
    onReader: ((ReaderSettings) -> ReaderSettings) -> Unit,
    onImportFont: () -> Unit,
    onImportImage: () -> Unit,
    onDeleteImage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var turnDialog by rememberSaveable { mutableStateOf(false) }
    var textColorDialog by remember { mutableStateOf(false) }
    var fontsExpanded by rememberSaveable { mutableStateOf(false) }
    val maxHeight = minOf(437.dp, LocalConfiguration.current.screenHeightDp.dp * 0.6f)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 15.dp, topEnd = 15.dp),
        color = appColors.surface
    ) {
        Column(Modifier.fillMaxWidth().heightIn(max = maxHeight)) {
            StylePanelHeader(onDismiss)
            Column(
                Modifier.weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 24.dp, end = 24.dp, bottom = 20.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    StyleLabel("翻页方式", Modifier.weight(1f))
                    StyleTextAction("翻页设置") { turnDialog = true }
                }
                Spacer(Modifier.height(14.dp))
                StyleSegments(
                    options = ReaderPageStyle.options,
                    selected = reader.pageStyle,
                    outlinedSelection = true,
                    onSelect = { value -> onReader { it.copy(pageStyle = value) } }
                )
                StyleDivider()

                StyleFontHeader(
                    expanded = fontsExpanded,
                    onImport = onImportFont,
                    onToggle = { fontsExpanded = !fontsExpanded }
                )
                Spacer(Modifier.height(6.dp))
                val importedFonts = reader.importedFonts.sortedBy(::importedName).map {
                    val name = importedName(it)
                    IMPORTED_FONT_PREFIX + name to name
                }
                val allFonts = BuiltInReaderFonts.map { it to it } + importedFonts
                val visibleFonts = if (fontsExpanded) allFonts else allFonts.take(8)
                Column(verticalArrangement = Arrangement.spacedBy(0.dp), modifier = Modifier.selectableGroup()) {
                    visibleFonts.chunked(4).forEach { fonts ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            fonts.forEach { (key, name) ->
                                StyleChoice(
                                    name, style.fontLabel == key, Modifier.weight(1f),
                                    onClick = { onStyle { it.copy(fontLabel = key) } }
                                )
                            }
                            repeat(4 - fonts.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    if (fontsExpanded && importedFonts.isEmpty()) {
                        Text(
                            "支持导入 TTF / OTF 字体", color = appColors.muted,
                            fontSize = 11.sp, lineHeight = 18.sp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
                Spacer(Modifier.height(11.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    StyleLabel("字号", Modifier.weight(1f))
                    Text("${style.fontSizeSp.roundToInt()}sp", color = appColors.accent, fontSize = 12.sp, lineHeight = 18.sp)
                }
                StyleFontSize(style.fontSizeSp) { value -> onStyle { it.copy(fontSizeSp = value) } }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StyleChoice("B  粗体", style.bold, Modifier.weight(1f), toggle = true, fontWeight = FontWeight.Bold) {
                        onStyle { it.copy(bold = !it.bold, thin = if (!it.bold) false else it.thin) }
                    }
                    StyleChoice("T  细体", style.thin, Modifier.weight(1f), toggle = true, fontWeight = FontWeight.Light) {
                        onStyle { it.copy(thin = !it.thin, bold = if (!it.thin) false else it.bold) }
                    }
                    StyleChoice("/  斜体", style.italic, Modifier.weight(1f), toggle = true, fontStyle = FontStyle.Italic) {
                        onStyle { it.copy(italic = !it.italic) }
                    }
                }
                StyleDivider()

                StyleLabel("文字颜色")
                Spacer(Modifier.height(4.dp))
                StyleColorRow(TextColors, style.textColor, "文字颜色", { textColorDialog = true }) { color ->
                    onStyle { it.copy(textColor = color) }
                }
                StyleDivider()

                ReadingBackgroundSection(
                    style = style,
                    background = reader.background,
                    onStyle = onStyle,
                    onBackground = { next ->
                        onReader { it.copy(backgroundType = next.type, backgroundImage = next.image) }
                    },
                    onImportImage = onImportImage,
                    onDeleteImage = onDeleteImage
                )
            }
        }
    }

    if (turnDialog) {
        PageTurnDialog(reader, onReader) { turnDialog = false }
    }
    if (textColorDialog) {
        ReaderColorPickerDialog(
            title = "自定义字体颜色", initial = style.textColor,
            onConfirm = { color -> onStyle { it.copy(textColor = color) }; textColorDialog = false },
            onDismiss = { textColorDialog = false }
        )
    }
}

/** 章节编辑和阅读预览共用背景选择器，选择只写回当前页面。 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun ReadingBackgroundSection(
    style: StyleSettings,
    background: ReadingBackground,
    onStyle: ((StyleSettings) -> StyleSettings) -> Unit,
    onBackground: (ReadingBackground) -> Unit,
    onImportImage: () -> Unit,
    onDeleteImage: (String) -> Unit
) {
    var bgColorDialog by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<String?>(null) }
    var revealPresets by remember { mutableStateOf(false) }
    StyleLabel("阅读背景")
    Spacer(Modifier.height(12.dp))
    StyleSegments(
        options = listOf(ReaderBackgroundType.COLOR to "纯色纸面", ReaderBackgroundType.IMAGE to "背景图片"),
        selected = background.type,
        onSelect = { type ->
            revealPresets = type == ReaderBackgroundType.IMAGE && type != background.type
            val image = if (type == ReaderBackgroundType.IMAGE && background.image.isBlank()) {
                ReaderBackgroundPresets.first().key
            } else background.image
            onBackground(background.copy(type = type, image = image))
        }
    )
    Spacer(Modifier.height(12.dp))
    if (background.type == ReaderBackgroundType.COLOR) {
        StyleColorRow(BgColors, style.backgroundColor, "阅读背景", { bgColorDialog = true }) { color ->
            onStyle { current ->
                current.copy(
                    backgroundColor = color,
                    textColor = when {
                        Color(color).luminance() < 0.4f -> 0xFFD8D8D8.toInt()
                        Color(current.textColor).luminance() > 0.6f -> 0xFF1A1A1A.toInt()
                        else -> current.textColor
                    }
                )
            }
        }
    } else {
        // 只在主动切换到图片时露出首行，重新打开样式面板时保持原滚动位置。
        val firstCard = remember { BringIntoViewRequester() }
        if (revealPresets) {
            LaunchedEffect(Unit) {
                withFrameNanos { }
                firstCard.bringIntoView()
                revealPresets = false
            }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ReaderBackgroundPresets.forEachIndexed { index, preset ->
                StyleBackgroundCard(
                    model = preset.resId, label = preset.label,
                    selected = background.image == preset.key,
                    modifier = if (index == 0) Modifier.bringIntoViewRequester(firstCard) else Modifier,
                    onClick = { onBackground(background.copy(image = preset.key)) }
                )
            }
            background.importedImages.sortedBy(::importedName).forEach { spec ->
                val name = importedName(spec)
                val key = IMPORTED_IMAGE_PREFIX + name
                StyleBackgroundCard(
                    model = remember(spec) { readerBackgroundModel(key, background.importedImages) },
                    label = name, selected = background.image == key,
                    onClick = { onBackground(background.copy(image = key)) },
                    onLongClick = { pendingDelete = spec }
                )
            }
            StyleImportImageCard(onImportImage)
        }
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
    pendingDelete?.let { spec ->
        DeleteConfirmDialog(
            type = "背景图", name = importedName(spec),
            note = "这张图片会从章节编辑和阅读预览中移除。正在使用它的页面会恢复为纯色纸面。",
            onConfirm = { onDeleteImage(spec); pendingDelete = null },
            onDismiss = { pendingDelete = null }
        )
    }
}

@Composable
private fun StylePanelHeader(onDismiss: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier.align(Alignment.CenterHorizontally).padding(top = 14.dp, bottom = 10.dp)
                .size(width = 34.dp, height = 5.dp).background(appColors.divider, CircleShape)
        )
        Row(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(37.dp).background(appColors.accentSoft, RoundedCornerShape(15.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(painterResource(R.drawable.ic_reader_style), null, tint = appColors.accent, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(12.dp))
            Text(
                "阅读样式", color = appColors.text, fontSize = 16.sp, lineHeight = 24.sp,
                fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.Close, "关闭阅读样式", tint = appColors.muted, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun StyleFontHeader(expanded: Boolean, onImport: () -> Unit, onToggle: () -> Unit) {
    val expandLabel = if (expanded) "收起全部字体" else "展开全部字体"
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "正文字体", modifier = Modifier.weight(1f), color = appColors.muted,
            fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        StyleTextAction("+导入字体", onImport)
        Spacer(Modifier.width(12.dp))
        StyleTextAction(expandLabel, onToggle)
    }
}

@Composable
private fun PageTurnDialog(
    reader: ReaderSettings,
    onReader: ((ReaderSettings) -> ReaderSettings) -> Unit,
    onDismiss: () -> Unit
) {
    var editingGrid by rememberSaveable { mutableStateOf(false) }
    var cell by rememberSaveable { mutableStateOf(4) }
    var ink by rememberSaveable { mutableStateOf(reader.paperInkPercent) }
    CenteredDialog(onDismissRequest = onDismiss, modifier = Modifier.padding(24.dp)) {
        Surface(
            modifier = Modifier.widthIn(max = 400.dp).fillMaxWidth().dialogContentTouchShield(),
            color = overlayColor(appColors.page),
            shape = RoundedCornerShape(24.dp),
            border = uiBorderStroke(1.dp, appColors.divider)
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("翻页设置", Modifier.weight(1f), color = appColors.text, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                    StyleTextAction(if (editingGrid) "返回" else "点击区域") { editingGrid = !editingGrid }
                    Spacer(Modifier.width(14.dp))
                    StyleTextAction("完成", onDismiss)
                }
                StyleDivider()
                if (editingGrid) {
                    val grid = reader.tapGrid
                    StyleLabel("选择阅读区域，再指定单击动作。所有翻页方式共用。")
                    Spacer(Modifier.height(12.dp))
                    repeat(3) { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            repeat(3) { col ->
                                val index = row * 3 + col
                                val active = cell == index
                                Box(Modifier.weight(1f).heightIn(min = 54.dp).clip(StyleShape)
                                    .background(if (active) appColors.surface else appColors.page)
                                    .border(if (active) 3.dp else 1.dp,
                                        if (active) appColors.accent else appColors.divider.decorativeBorder(), StyleShape)
                                    .selectable(active, role = Role.RadioButton, onClick = { cell = index })
                                    .semantics { contentDescription = "第${row + 1}行第${col + 1}列" },
                                    contentAlignment = Alignment.Center) {
                                    Text(grid[index].label, color = if (active) appColors.accent else appColors.text,
                                        fontSize = 13.sp)
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    val locked = grid[cell] == TapAction.MENU && grid.encoded.count { it == TapAction.MENU.code } == 1
                    if (locked) {
                        StyleLabel("请先把另一个区域设为菜单，再修改此处。")
                    } else {
                        StyleSegments(TapAction.entries.map { it.name to it.label }, grid[cell].name, true) { name ->
                            val selected = cell
                            onReader { it.copy(tapGrid = it.tapGrid.assign(selected, TapAction.valueOf(name))) }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    StyleTextAction("恢复默认分区") { onReader { it.copy(tapGrid = ReaderTapGrid.Default) } }
                    return@Column
                }
                StyleLabel("仿真翻页样式")
                Spacer(Modifier.height(10.dp))
                StyleSegments(CurlStyle.entries.map { it.name to it.label }, reader.curlStyle.name, true) { name ->
                    onReader { it.copy(curlStyle = CurlStyle.valueOf(name)) }
                }
                StyleDivider()
                StyleLabel("翻页动画速度")
                Spacer(Modifier.height(10.dp))
                StyleSegments(PageTurnSpeed.entries.map { it.name to it.label }, reader.pageTurnSpeed.name, true) { name ->
                    onReader { it.copy(pageTurnSpeed = PageTurnSpeed.valueOf(name)) }
                }
                StyleDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StyleLabel("纸张透字程度", Modifier.weight(1f))
                    Text("${ink}%", color = appColors.accent, fontSize = 14.sp)
                }
                Slider(
                    value = ink.toFloat(),
                    onValueChange = { ink = it.roundToInt() },
                    onValueChangeFinished = {
                        val percent = ink
                        onReader { it.copy(paperInkPercent = percent) }
                    },
                    valueRange = 0f..100f,
                    colors = SliderDefaults.colors(thumbColor = appColors.accent, activeTrackColor = appColors.accent, inactiveTrackColor = appColors.divider),
                    modifier = Modifier.semantics { contentDescription = "纸张透字程度" }
                )
                StyleLabel("仅普通和 iOS 仿真显示纸背，0% 时不透字。")
            }
        }
    }
}

@Composable
private fun StyleLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = appColors.muted, fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
}

@Composable
private fun StyleTextAction(text: String, onClick: () -> Unit) {
    Text(
        text, color = appColors.accent, fontSize = 12.sp, lineHeight = 18.sp,
        maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.clip(StyleShape).clickable(role = Role.Button, onClick = onClick).padding(vertical = 6.dp)
    )
}

@Composable
private fun StyleDivider() {
    HorizontalDivider(Modifier.padding(vertical = 18.dp), color = appColors.divider)
}

@Composable
private fun StyleSegments(
    options: List<Pair<String, String>>,
    selected: String,
    outlinedSelection: Boolean = false,
    onSelect: (String) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = if (outlinedSelection) 46.dp else 42.dp)
            .background(appColors.page, StyleShape).uiBorder(1.dp, appColors.divider, StyleShape)
            .padding(5.dp).selectableGroup(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEach { (key, label) ->
            val active = key == selected
            Box(
                Modifier.weight(1f).heightIn(min = 34.dp)
                    .clip(StyleShape).background(if (active) appColors.surface else Color.Transparent)
                    .then(if (active && outlinedSelection) Modifier.border(3.dp, appColors.accent, StyleShape) else Modifier)
                    .selectable(active, role = Role.RadioButton, onClick = { onSelect(key) })
                    .padding(horizontal = 2.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(label, color = if (active) appColors.accent else appColors.muted, fontSize = 12.sp, lineHeight = 18.sp, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun StyleChoice(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    toggle: Boolean = false,
    fontWeight: FontWeight = FontWeight.Normal,
    fontStyle: FontStyle = FontStyle.Normal,
    onClick: () -> Unit
) {
    Box(
        modifier.heightIn(min = 48.dp)
            .then(if (toggle) Modifier.toggleable(selected, role = Role.Checkbox, onValueChange = { onClick() })
            else Modifier.selectable(selected, role = Role.RadioButton, onClick = onClick))
            .padding(vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.fillMaxWidth().heightIn(min = 34.dp).background(if (selected) appColors.accentSoft else appColors.page, StyleShape)
                .border(1.dp, if (selected) appColors.accentSoft else appColors.divider.decorativeBorder(), StyleShape)
                .padding(horizontal = 4.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                label, color = if (selected) appColors.accent else appColors.text, fontSize = 12.sp, lineHeight = 18.sp,
                fontWeight = fontWeight, fontStyle = fontStyle, textAlign = TextAlign.Center,
                maxLines = if (LocalDensity.current.fontScale > 1.4f) 2 else 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StyleFontSize(value: Float, onChange: (Float) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        StyleSizeButton("A−", "减小字号", value > 12f) { onChange((value.roundToInt() - 1).coerceIn(12, 40).toFloat()) }
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
            Slider(
                value = value.coerceIn(12f, 40f), onValueChange = { onChange(it.roundToInt().toFloat()) },
                valueRange = 12f..40f, steps = 27,
                modifier = Modifier.weight(1f).height(48.dp).semantics { contentDescription = "字号" },
                thumb = {
                    Box(Modifier.size(19.dp).background(appColors.surface, CircleShape).border(3.dp, appColors.accent, CircleShape))
                },
                track = { state ->
                    val fraction = ((state.value - 12f) / 28f).coerceIn(0f, 1f)
                    Box(Modifier.fillMaxWidth().height(4.dp).background(appColors.divider, CircleShape)) {
                        Box(Modifier.fillMaxWidth(fraction).height(4.dp).background(appColors.accent, CircleShape))
                    }
                }
            )
        }
        StyleSizeButton("A+", "增大字号", value < 40f) { onChange((value.roundToInt() + 1).coerceIn(12, 40).toFloat()) }
    }
}

@Composable
private fun StyleSizeButton(text: String, description: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp, 48.dp).clip(StyleShape).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.size(34.dp).background(appColors.page, StyleShape).uiBorder(1.dp, appColors.divider, StyleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(text, color = appColors.muted.copy(alpha = if (enabled) 1f else 0.4f), fontSize = 14.sp, lineHeight = 22.sp)
        }
    }
}

@Composable
private fun StyleColorRow(colors: List<Int>, selected: Int, label: String, onCustom: () -> Unit, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).selectableGroup()) {
            colors.forEach { color ->
                Box(
                    Modifier.size(40.dp, 48.dp).selectable(selected == color, role = Role.RadioButton, onClick = { onSelect(color) })
                        .semantics { contentDescription = "$label #%06X".format(0xFFFFFF and color) },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        Modifier.size(30.dp).background(appColors.surface, CircleShape)
                            .border(if (selected == color) 2.dp else 1.dp, if (selected == color) appColors.accent else appColors.divider.decorativeBorder(), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(Modifier.size(22.dp).background(Color(color), CircleShape))
                    }
                }
            }
        }
        Text(
            "自定义", color = if (selected !in colors) appColors.accent else appColors.muted, fontSize = 12.sp, lineHeight = 18.sp,
            modifier = Modifier.clip(StyleShape).clickable(role = Role.Button, onClick = onCustom)
                .semantics { contentDescription = "自定义$label" }.padding(start = 12.dp, top = 15.dp, bottom = 15.dp)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StyleBackgroundCard(
    model: Any?, label: String, selected: Boolean, onClick: () -> Unit,
    modifier: Modifier = Modifier, onLongClick: (() -> Unit)? = null
) {
    Column(
        modifier.width(94.dp)
            .semantics {
                contentDescription = if (onLongClick == null) label else "$label，长按删除背景图"
                this.selected = selected
            }
            .then(
                if (onLongClick == null) Modifier.selectable(selected, role = Role.RadioButton, onClick = onClick)
                else Modifier.combinedClickable(role = Role.RadioButton, onClick = onClick, onLongClickLabel = "删除背景图", onLongClick = onLongClick)
            ),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.size(94.dp, 113.dp)
                .border(if (selected) 2.dp else 1.dp, if (selected) appColors.accent else Color.Transparent, StyleShape)
                .padding(4.dp).clip(StyleShape).background(appColors.divider),
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(model, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Text("文", color = Color(0xFF1A1A1A), fontSize = 24.sp, lineHeight = 36.sp)
        }
        Text(label, color = if (selected) appColors.accent else appColors.muted, fontSize = 11.sp, lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun StyleImportImageCard(onImport: () -> Unit) {
    Column(
        Modifier.width(94.dp).clip(StyleShape).clickable(role = Role.Button, onClick = onImport)
            .semantics { contentDescription = "导入背景图片" },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(94.dp, 113.dp).padding(4.dp).background(appColors.accentSoft, StyleShape), contentAlignment = Alignment.Center) {
            val strokeColor = appColors.accent
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 1.dp.toPx()
                drawRoundRect(
                    strokeColor, topLeft = androidx.compose.ui.geometry.Offset(stroke / 2, stroke / 2),
                    size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
                    cornerRadius = CornerRadius(10.dp.toPx()), style = Stroke(stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
                )
            }
            Text("+", color = appColors.accent, fontSize = 24.sp, lineHeight = 36.sp)
        }
        Text("导入图片", color = appColors.accent, fontSize = 11.sp, lineHeight = 18.sp)
    }
}
