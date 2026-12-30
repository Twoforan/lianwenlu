package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.LocalWindowLayout

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.R
import com.lianwenqi.app.util.FormatSettings
import com.lianwenqi.app.util.ReaderSettings
import com.lianwenqi.app.util.StyleSettings
import java.util.Locale
import kotlin.math.roundToInt


/** 阅读设置底部抽屉；标题固定，排版和阅读行为设置在下方滚动。 */
@Composable
fun ReaderSettingsPanel(
    style: StyleSettings,
    format: FormatSettings,
    reader: ReaderSettings,
    immersive: Boolean,
    hideMenuBar: Boolean = false,
    onStyle: ((StyleSettings) -> StyleSettings) -> Unit,
    onFormat: ((FormatSettings) -> FormatSettings) -> Unit,
    onImmersive: (Boolean) -> Unit,
    onHideMenuBar: (Boolean) -> Unit = {},
    onReader: ((ReaderSettings) -> ReaderSettings) -> Unit,
    onDismiss: () -> Unit
) {
    // 保持设计稿的半屏高度，在横屏和小屏幕上仍给阅读区留出空间。
    val maxHeight = minOf(437.dp, LocalConfiguration.current.screenHeightDp.dp * 0.6f)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 15.dp, topEnd = 15.dp),
        color = appColors.surface
    ) {
        Column(Modifier.fillMaxWidth().heightIn(max = maxHeight)) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 14.dp, bottom = 10.dp)
                    .size(width = 34.dp, height = 5.dp)
                    .background(appColors.divider, CircleShape)
            )
            Row(
                Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(37.dp).background(appColors.accentSoft, RoundedCornerShape(15.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painterResource(R.drawable.ic_reader_settings),
                        contentDescription = null,
                        tint = appColors.accent,
                        modifier = Modifier.size(width = 18.dp, height = 17.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    "阅读设置",
                    color = appColors.text,
                    fontSize = 16.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "关闭阅读设置",
                        tint = appColors.muted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 24.dp, end = 24.dp, bottom = 20.dp)
            ) {
                SettingsSlider(
                    label = "正文字号",
                    valueText = "${style.fontSizeSp.roundToInt()}sp",
                    value = style.fontSizeSp,
                    range = 12f..40f,
                    steps = 27,
                    onChange = { value -> onStyle { it.copy(fontSizeSp = value.roundToInt().toFloat()) } }
                )
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    SettingsSlider(
                        label = "行距",
                        valueText = String.format(Locale.CHINA, "%.2f倍", format.lineSpacing),
                        value = format.lineSpacing,
                        range = 1f..3f,
                        modifier = Modifier.weight(1f),
                        onChange = { value -> onFormat { it.copy(lineSpacing = value) } }
                    )
                    SettingsSlider(
                        label = "段距",
                        valueText = "${format.blankLines}行",
                        value = format.blankLines.toFloat(),
                        range = 0f..3f,
                        steps = 2,
                        modifier = Modifier.weight(1f),
                        onChange = { value -> onFormat { it.copy(blankLines = value.roundToInt()) } }
                    )
                }
                Spacer(Modifier.height(16.dp))
                SettingsSlider(
                    label = "首行缩进",
                    valueText = "${format.indent}字符",
                    value = format.indent.toFloat(),
                    range = 0f..4f,
                    steps = 3,
                    onChange = { value -> onFormat { it.copy(indent = value.roundToInt()) } }
                )
                HorizontalDivider(Modifier.padding(top = 12.dp, bottom = 20.dp), color = appColors.divider)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    SettingsLabel("页面边距", Modifier.weight(1f))
                    SettingsValue("四边独立调整")
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    SettingsMarginSlider(
                        "左边距", format.readerPadStart, Modifier.weight(1f),
                        onChange = { value -> onFormat { it.copy(readerPadStart = value) } }
                    )
                    SettingsMarginSlider(
                        "右边距", format.readerPadEnd, Modifier.weight(1f),
                        onChange = { value -> onFormat { it.copy(readerPadEnd = value) } }
                    )
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    SettingsMarginSlider(
                        "上边距", format.readerPadTop, Modifier.weight(1f),
                        onChange = { value -> onFormat { it.copy(readerPadTop = value) } }
                    )
                    SettingsMarginSlider(
                        "下边距", format.readerPadBottom, Modifier.weight(1f),
                        onChange = { value -> onFormat { it.copy(readerPadBottom = value) } }
                    )
                }
                HorizontalDivider(Modifier.padding(top = 20.dp, bottom = 4.dp), color = appColors.divider)
                if (LocalWindowLayout.current.twoPanes) SettingsToggle(
                    title = "宽屏双页",
                    subtitle = "分页模式左右并排，滚动阅读保持单栏",
                    checked = reader.twoPageSpreads,
                    onChange = { checked -> onReader { it.copy(twoPageSpreads = checked) } }
                )
                SettingsToggle(
                    title = "全屏阅读",
                    subtitle = "阅读时隐藏状态栏，打开菜单时显示",
                    checked = immersive,
                    onChange = onImmersive
                )
                SettingsToggle(
                    title = "隐藏菜单栏",
                    subtitle = "进入阅读时默认隐藏菜单栏",
                    checked = hideMenuBar,
                    onChange = onHideMenuBar
                )
                SettingsToggle(
                    title = "音量键翻页",
                    subtitle = "音量+上一页 · 音量−下一页",
                    checked = reader.volumeKeys,
                    onChange = { checked -> onReader { it.copy(volumeKeys = checked) } }
                )
            }
        }
    }
}

@Composable
private fun SettingsLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, color = appColors.muted, fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
}

@Composable
private fun SettingsValue(text: String) {
    Text(text, color = appColors.accent, fontSize = 12.sp, lineHeight = 18.sp)
}

@Composable
private fun SettingsMarginSlider(label: String, value: Int, modifier: Modifier, onChange: (Int) -> Unit) {
    SettingsSlider(
        label = label,
        valueText = "${value}dp",
        value = value.toFloat(),
        range = 0f..64f,
        modifier = modifier,
        onChange = { onChange(it.roundToInt()) }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    steps: Int = 0,
    onChange: (Float) -> Unit
) {
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SettingsLabel(label, Modifier.weight(1f))
            SettingsValue(valueText)
        }
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
            // 保留原生 Slider 的拖动、键盘与无障碍能力，只替换细轨道和空心圆滑块。
            Slider(
                value = value.coerceIn(range.start, range.endInclusive),
                onValueChange = onChange,
                valueRange = range,
                steps = steps,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .semantics { contentDescription = label },
                thumb = {
                    Box(
                        Modifier
                            .size(19.dp)
                            .background(appColors.surface, CircleShape)
                            .border(3.dp, appColors.accent, CircleShape)
                    )
                },
                track = { state ->
                    val fraction = ((state.value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
                    Box(Modifier.fillMaxWidth().height(4.dp).background(appColors.divider, CircleShape)) {
                        Box(Modifier.fillMaxWidth(fraction).height(4.dp).background(appColors.accent, CircleShape))
                    }
                }
            )
        }
    }
}

@Composable
private fun SettingsToggle(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val thumbOffset by animateDpAsState(if (checked) 20.dp else 3.dp, label = "阅读设置开关")
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 68.dp)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, color = appColors.text, fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(10.dp))
            Text(subtitle, color = appColors.muted, fontSize = 10.sp, lineHeight = 15.sp)
        }
        Box(
            Modifier
                .size(width = 39.dp, height = 22.dp)
                .background(if (checked) appColors.accent else appColors.switchOffTrack, CircleShape),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(Modifier.offset(x = thumbOffset).size(16.dp)
                .background(if (checked) appColors.surface else appColors.switchOffThumb, CircleShape))
        }
    }
}
