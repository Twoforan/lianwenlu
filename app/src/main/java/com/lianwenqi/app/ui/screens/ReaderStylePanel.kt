package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.lianwenqi.app.R
import com.lianwenqi.app.ui.components.DeleteConfirmDialog
import com.lianwenqi.app.util.IMPORTED_FONT_PREFIX
import com.lianwenqi.app.util.IMPORTED_IMAGE_PREFIX
import com.lianwenqi.app.util.ReaderBackgroundPresets
import com.lianwenqi.app.util.ReaderBackgroundType
import com.lianwenqi.app.util.ReaderPageStyle
import com.lianwenqi.app.util.ReaderSettings
import com.lianwenqi.app.util.StyleSettings
import com.lianwenqi.app.util.importedName
import com.lianwenqi.app.util.readerBackgroundModel
import kotlin.math.roundToInt

private val StyleAccent = Color(0xFF6658E8)
private val StyleMuted = Color(0xFF9299AB)
private val StyleField = Color(0xFFF5F6FA)
private val StyleOutline = Color(0xFFECEAF0)
private val StyleSelected = Color(0xFFF0EDFF)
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
    var textColorDialog by remember { mutableStateOf(false) }
    var bgColorDialog by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<String?>(null) }
    var fontsExpanded by rememberSaveable { mutableStateOf(false) }
    val maxHeight = minOf(437.dp, LocalConfiguration.current.screenHeightDp.dp * 0.6f)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 15.dp, topEnd = 15.dp),
        color = Color.White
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
                    Text(
                        when (reader.pageStyle) {
                            ReaderPageStyle.SCROLL -> "全书连续滚动"
                            ReaderPageStyle.SLIDE -> "上下滑动翻页"
                            ReaderPageStyle.SIMULATION -> "仿真纸张翻页"
                            ReaderPageStyle.NONE -> "无动画翻页"
                            else -> "覆盖翻页"
                        },
                        color = StyleAccent, fontSize = 12.sp, lineHeight = 18.sp
                    )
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
                // 收起时仍保留当前导入字体，让选择状态始终可见。
                val visibleFonts = BuiltInReaderFonts.map { it to it } + if (fontsExpanded) {
                    importedFonts
                } else {
                    importedFonts.filter { it.first == style.fontLabel }
                }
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
                            "支持导入 TTF / OTF 字体", color = StyleMuted,
                            fontSize = 11.sp, lineHeight = 18.sp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
                Spacer(Modifier.height(11.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    StyleLabel("字号", Modifier.weight(1f))
                    Text("${style.fontSizeSp.roundToInt()}sp", color = StyleAccent, fontSize = 12.sp, lineHeight = 18.sp)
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

                StyleLabel("阅读背景")
                Spacer(Modifier.height(12.dp))
                StyleSegments(
                    options = listOf(ReaderBackgroundType.COLOR to "纯色纸面", ReaderBackgroundType.IMAGE to "背景图片"),
                    selected = reader.backgroundType,
                    onSelect = { value -> onReader { it.copy(backgroundType = value) } }
                )
                Spacer(Modifier.height(12.dp))
                if (reader.backgroundType == ReaderBackgroundType.COLOR) {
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
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            Modifier.weight(1f).horizontalScroll(rememberScrollState()).selectableGroup(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ReaderBackgroundPresets.forEach { preset ->
                                StyleBackgroundCard(
                                    model = preset.resId, label = preset.label,
                                    selected = reader.backgroundImage == preset.key,
                                    onClick = { onReader { it.copy(backgroundType = ReaderBackgroundType.IMAGE, backgroundImage = preset.key) } }
                                )
                            }
                            reader.importedImages.sortedBy(::importedName).forEach { spec ->
                                val name = importedName(spec)
                                val key = IMPORTED_IMAGE_PREFIX + name
                                StyleBackgroundCard(
                                    model = readerBackgroundModel(key, reader.importedImages), label = name,
                                    selected = reader.backgroundImage == key,
                                    onClick = { onReader { it.copy(backgroundType = ReaderBackgroundType.IMAGE, backgroundImage = key) } },
                                    onLongClick = { pendingDelete = spec }
                                )
                            }
                        }
                        // 导入入口固定在右侧，不随预设和已导入图片数量移出首屏。
                        StyleImportImageCard(onImportImage)
                    }
                }
            }
        }
    }

    if (textColorDialog) {
        ReaderColorPickerDialog(
            title = "自定义字体颜色", initial = style.textColor,
            onConfirm = { color -> onStyle { it.copy(textColor = color) }; textColorDialog = false },
            onDismiss = { textColorDialog = false }
        )
    }
    if (bgColorDialog) {
        ReaderColorPickerDialog(
            title = "自定义阅读背景", initial = style.backgroundColor,
            onConfirm = { color ->
                onStyle { it.copy(backgroundColor = color) }
                onReader { it.copy(backgroundType = ReaderBackgroundType.COLOR) }
                bgColorDialog = false
            },
            onDismiss = { bgColorDialog = false }
        )
    }
    pendingDelete?.let { spec ->
        DeleteConfirmDialog(
            type = "背景图", name = importedName(spec), note = "删除后无法恢复。",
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
                .size(width = 34.dp, height = 5.dp).background(Color(0xFFD8D9E0), CircleShape)
        )
        Row(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(37.dp).background(StyleSelected, RoundedCornerShape(15.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(painterResource(R.drawable.ic_reader_style), null, tint = StyleAccent, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(12.dp))
            Text(
                "阅读样式", color = Color.Black, fontSize = 16.sp, lineHeight = 24.sp,
                fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.Close, "关闭阅读样式", tint = StyleMuted, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun StyleFontHeader(expanded: Boolean, onImport: () -> Unit, onToggle: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val expandLabel = if (expanded) "收起全部字体" else "展开全部字体"
        if (maxWidth < 320.dp || LocalDensity.current.fontScale > 1.4f) {
            Column {
                StyleLabel("正文字体")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    StyleTextAction("+导入字体", onImport)
                    StyleTextAction(expandLabel, onToggle)
                }
            }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                StyleLabel("正文字体", Modifier.weight(1f))
                StyleTextAction("+导入字体", onImport)
                Spacer(Modifier.width(12.dp))
                StyleTextAction(expandLabel, onToggle)
            }
        }
    }
}

@Composable
private fun StyleLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = StyleMuted, fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
}

@Composable
private fun StyleTextAction(text: String, onClick: () -> Unit) {
    Text(
        text, color = StyleAccent, fontSize = 12.sp, lineHeight = 18.sp,
        modifier = Modifier.clip(StyleShape).clickable(role = Role.Button, onClick = onClick).padding(vertical = 6.dp)
    )
}

@Composable
private fun StyleDivider() {
    HorizontalDivider(Modifier.padding(vertical = 18.dp), color = Color(0xFFEEEFF4))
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
            .background(StyleField, StyleShape).border(1.dp, StyleOutline, StyleShape)
            .padding(5.dp).selectableGroup(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEach { (key, label) ->
            val active = key == selected
            Box(
                Modifier.weight(1f).heightIn(min = 34.dp)
                    .clip(StyleShape).background(if (active) Color.White else Color.Transparent)
                    .then(if (active && outlinedSelection) Modifier.border(3.dp, Color(0xFFB3A4F7), StyleShape) else Modifier)
                    .selectable(active, role = Role.RadioButton, onClick = { onSelect(key) })
                    .padding(horizontal = 2.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(label, color = if (active) StyleAccent else StyleMuted, fontSize = 12.sp, lineHeight = 18.sp, textAlign = TextAlign.Center)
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
            Modifier.fillMaxWidth().heightIn(min = 34.dp).background(if (selected) StyleSelected else StyleField, StyleShape)
                .border(1.dp, if (selected) Color(0xFFD9D1F8) else StyleOutline, StyleShape)
                .padding(horizontal = 4.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                label, color = if (selected) StyleAccent else Color.Black, fontSize = 12.sp, lineHeight = 18.sp,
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
                    Box(Modifier.size(19.dp).background(Color.White, CircleShape).border(3.dp, StyleAccent, CircleShape))
                },
                track = { state ->
                    val fraction = ((state.value - 12f) / 28f).coerceIn(0f, 1f)
                    Box(Modifier.fillMaxWidth().height(4.dp).background(Color(0xFFE1DDEA), CircleShape)) {
                        Box(Modifier.fillMaxWidth(fraction).height(4.dp).background(StyleAccent, CircleShape))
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
            Modifier.size(34.dp).background(StyleField, StyleShape).border(1.dp, StyleOutline, StyleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(text, color = StyleMuted.copy(alpha = if (enabled) 1f else 0.4f), fontSize = 14.sp, lineHeight = 22.sp)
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
                        Modifier.size(30.dp).background(Color.White, CircleShape)
                            .border(if (selected == color) 2.dp else 1.dp, if (selected == color) StyleAccent else Color(0xFFEAECF2), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(Modifier.size(22.dp).background(Color(color), CircleShape))
                    }
                }
            }
        }
        Text(
            "自定义", color = if (selected !in colors) StyleAccent else StyleMuted, fontSize = 12.sp, lineHeight = 18.sp,
            modifier = Modifier.clip(StyleShape).clickable(role = Role.Button, onClick = onCustom)
                .semantics { contentDescription = "自定义$label" }.padding(start = 12.dp, top = 15.dp, bottom = 15.dp)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StyleBackgroundCard(model: Any?, label: String, selected: Boolean, onClick: () -> Unit, onLongClick: (() -> Unit)? = null) {
    Column(
        Modifier.width(94.dp)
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
                .border(if (selected) 2.dp else 1.dp, if (selected) StyleAccent else Color.Transparent, StyleShape)
                .padding(4.dp).clip(StyleShape).background(Color(0xFFEEEFF4)),
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(model, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Text("文", color = Color(0xFF1A1A1A), fontSize = 24.sp, lineHeight = 36.sp)
        }
        Text(label, color = if (selected) StyleAccent else StyleMuted, fontSize = 11.sp, lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun StyleImportImageCard(onImport: () -> Unit) {
    Column(
        Modifier.width(94.dp).clip(StyleShape).clickable(role = Role.Button, onClick = onImport)
            .semantics { contentDescription = "导入背景图片" },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(94.dp, 113.dp).padding(4.dp).background(StyleSelected, StyleShape), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 1.dp.toPx()
                drawRoundRect(
                    StyleAccent, topLeft = androidx.compose.ui.geometry.Offset(stroke / 2, stroke / 2),
                    size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
                    cornerRadius = CornerRadius(10.dp.toPx()), style = Stroke(stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
                )
            }
            Text("+", color = StyleAccent, fontSize = 24.sp, lineHeight = 36.sp)
        }
        Text("导入图片", color = StyleAccent, fontSize = 11.sp, lineHeight = 18.sp)
    }
}
