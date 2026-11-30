package com.lianwenqi.app.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.util.FormatSettings
import java.util.Locale
import kotlin.math.roundToInt

private val FormatAccent = Color(0xFF6658E8)
private val FormatMuted = Color(0xFF9299AB)
private val FormatTrack = Color(0xFFE1DDEA)

/** 排版上拉面板：标题由 EditorPanelSheet 固定，设置内容在剩余空间内滚动。 */
@Composable
fun FormatPanel(
    format: FormatSettings,
    onFormat: ((FormatSettings) -> FormatSettings) -> Unit
) {
    Column(
        Modifier.fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, bottom = 20.dp)
    ) {
        FormatSlider(
            label = "左右边距",
            valueText = "${format.paddingHorizontal}dp",
            value = format.paddingHorizontal.toFloat(),
            range = 0f..64f,
            onChange = { value -> onFormat { it.copy(paddingHorizontal = value.roundToInt()) } }
        )
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            FormatSlider(
                label = "行距",
                valueText = String.format(Locale.CHINA, "%.2f倍", format.lineSpacing),
                value = format.lineSpacing,
                range = 1f..3f,
                modifier = Modifier.weight(1f),
                onChange = { value -> onFormat { it.copy(lineSpacing = (value * 100).roundToInt() / 100f) } }
            )
            FormatSlider(
                label = "段距",
                valueText = "${format.blankLines}行",
                value = format.blankLines.toFloat(),
                range = 0f..2f,
                steps = 1,
                modifier = Modifier.weight(1f),
                onChange = { value -> onFormat { it.copy(blankLines = value.roundToInt()) } }
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            FormatSlider(
                label = "首行缩进",
                valueText = "${format.indent}字符",
                value = format.indent.toFloat(),
                range = 0f..4f,
                steps = 3,
                modifier = Modifier.weight(1f),
                onChange = { value -> onFormat { it.copy(indent = value.roundToInt()) } }
            )
            FormatSlider(
                label = "底部留白",
                valueText = "${format.paddingBottom}dp",
                value = format.paddingBottom.toFloat(),
                range = 0f..120f,
                modifier = Modifier.weight(1f),
                onChange = { value -> onFormat { it.copy(paddingBottom = value.roundToInt()) } }
            )
        }
        HorizontalDivider(
            modifier = Modifier.padding(top = 18.dp, bottom = 16.dp),
            color = Color(0xFFEAECF2)
        )
        Text("编辑辅助", color = FormatMuted, fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            FormatToggle("快速定位上次光标", format.quickLocate, Modifier.weight(1f)) { checked ->
                onFormat { it.copy(quickLocate = checked) }
            }
            FormatToggle("中文冒号接双引号", format.colonFollowQuote, Modifier.weight(1f)) { checked ->
                onFormat { it.copy(colonFollowQuote = checked) }
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            FormatToggle("成对标点自动补全", format.autoPair, Modifier.weight(1f)) { checked ->
                onFormat { it.copy(autoPair = checked) }
            }
            FormatToggle("文本底线", format.textBaseline, Modifier.weight(1f)) { checked ->
                onFormat { it.copy(textBaseline = checked) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FormatSlider(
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
            Text(
                label, modifier = Modifier.weight(1f), color = FormatMuted,
                fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium
            )
            Text(valueText, color = FormatAccent, fontSize = 12.sp, lineHeight = 18.sp)
        }
        Spacer(Modifier.height(4.dp))
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
            Slider(
                value = value.coerceIn(range.start, range.endInclusive),
                onValueChange = onChange,
                valueRange = range,
                steps = steps,
                modifier = Modifier.fillMaxWidth().height(40.dp)
                    .semantics { contentDescription = label },
                thumb = {
                    Box(
                        Modifier.size(19.dp)
                            .background(Color.White, CircleShape)
                            .border(3.dp, FormatAccent, CircleShape)
                    )
                },
                track = { state ->
                    val fraction = ((state.value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
                    Box(Modifier.fillMaxWidth().height(4.dp).background(FormatTrack, CircleShape)) {
                        Box(Modifier.fillMaxWidth(fraction).height(4.dp).background(FormatAccent, CircleShape))
                    }
                }
            )
        }
    }
}

@Composable
private fun FormatToggle(label: String, checked: Boolean, modifier: Modifier, onChange: (Boolean) -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier.heightIn(min = 48.dp).clip(shape)
            .background(if (checked) Color(0xFFF0EDFF) else Color.White)
            .border(1.dp, if (checked) FormatAccent else Color(0xFFEAECF2), shape)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label, color = if (checked) FormatAccent else FormatMuted,
            fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center
        )
    }
}
