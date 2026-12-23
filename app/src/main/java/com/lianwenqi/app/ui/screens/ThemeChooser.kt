package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.theme.frostedBackdrop
import com.lianwenqi.app.ui.theme.decorativeBorder
import com.lianwenqi.app.ui.theme.uiBorder
import com.lianwenqi.app.ui.theme.LocalShelfBorder
import com.lianwenqi.app.ui.theme.LocalUiBorder
import com.lianwenqi.app.ui.theme.LocalFrostedGlass
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.BorderOuter
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.material3.Slider
import com.lianwenqi.app.ui.theme.LocalShelfTransparency
import com.lianwenqi.app.ui.theme.LocalNavigationTransparency
import kotlin.math.roundToInt
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.R
import com.lianwenqi.app.ui.theme.LocalThemeAccent
import com.lianwenqi.app.ui.theme.ThemeAccent
import com.lianwenqi.app.ui.theme.appColors

@Composable
internal fun ThemeChooser(onSelectTheme: (ThemeAccent) -> Unit, onSelectNight: (Boolean) -> Unit) {
    val current = LocalThemeAccent.current
    val colors = appColors
    ThemeLandscape(current)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            Text("主题色", color = colors.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.semantics { heading() })
            DayNightSelector(onSelectNight)
        }
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ThemeAccent.entries.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { theme ->
                        val selected = current == theme
                        val sample = theme.palette(colors.night, colors.frosted)
                        val shape = RoundedCornerShape(14.dp)
                        Column(
                            Modifier.weight(1f).clip(shape)
                                .frostedBackdrop()
                                .background(if (selected) sample.accentSoft else colors.surface)
                                .border(if (selected) 1.5.dp else 1.dp,
                                    if (selected) sample.accent else colors.divider.decorativeBorder(), shape)
                                .testTag("theme_${theme.id}")
                                .selectable(selected, role = Role.RadioButton) {
                                    if (!selected) onSelectTheme(theme)
                                }
                                .padding(vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Box(Modifier.size(38.dp).background(sample.accent, CircleShape),
                                contentAlignment = Alignment.Center) {
                                if (selected) Icon(Icons.Filled.Check, null, tint = sample.onAccent,
                                    modifier = Modifier.size(22.dp))
                            }
                            Text(theme.title, fontSize = 14.sp, lineHeight = 20.sp,
                                color = if (selected) sample.accent else colors.text,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppearanceSwitch(
    title: String, hint: String, icon: ImageVector, tag: String,
    enabled: Boolean, onChange: (Boolean) -> Unit
) {
    val colors = appColors
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).frostedBackdrop().background(colors.surface)
            .then(
                if (enabled && LocalUiBorder.current) Modifier.border(1.dp, colors.accent.copy(alpha = 0.44f), shape)
                else Modifier.uiBorder(1.dp, colors.divider, shape)
            )
            .testTag(tag)
            .toggleable(enabled, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(Modifier.size(36.dp).background(colors.accentSoft, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(22.dp), tint = colors.accent)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = colors.text, fontSize = 15.sp,
                lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
            Text(hint, color = colors.muted,
                fontSize = 12.sp, lineHeight = 17.sp)
        }
        SwitchIndicator(enabled)
    }
}

@Composable
internal fun FrostedGlassSetting(onChange: (Boolean) -> Unit, onTransparency: (Boolean, Int) -> Unit,
    onShelfBorder: (Boolean) -> Unit, onUiBorder: (Boolean) -> Unit) {
    val colors = appColors
    val enabled = LocalFrostedGlass.current
    val shape = RoundedCornerShape(14.dp)
    AppearanceSwitch("磨砂透明效果", "卡片透出背景，默认封面呈现宝石光泽", Icons.Outlined.BlurOn,
        "theme_frosted_glass", enabled, onChange)
    if (enabled) {
        Column(Modifier.fillMaxWidth().frostedBackdrop(14.dp).background(colors.surface, shape)
            .uiBorder(1.dp, colors.divider, shape).padding(horizontal = 16.dp, vertical = 12.dp)) {
            TransparencySlider("书架", "仅调节书架列表卡片", LocalShelfTransparency.current) {
                onTransparency(true, it)
            }
            TransparencySlider("导航栏", "调节页面和导航栏，不影响书架卡片和弹窗", LocalNavigationTransparency.current) {
                onTransparency(false, it)
            }
        }
    }
    AppearanceSwitch("书架列表描边", "显示书架中每本书的卡片边框", Icons.AutoMirrored.Outlined.ViewList,
        "theme_shelf_border", LocalShelfBorder.current, onShelfBorder)
    AppearanceSwitch("整体 UI 描边", "显示其他卡片、弹窗和按钮的边框", Icons.Outlined.BorderOuter,
        "theme_ui_border", LocalUiBorder.current, onUiBorder)
}

@Composable
private fun TransparencySlider(title: String, hint: String, saved: Int, onSave: (Int) -> Unit) {
    val colors = appColors
    var value by remember(saved) { mutableFloatStateOf(saved.toFloat()) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("${title}透明度", Modifier.weight(1f), color = colors.text, fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold)
        Text("${value.roundToInt()}%", color = colors.accent, fontSize = 14.sp)
    }
    Text(hint, color = colors.muted, fontSize = 12.sp, lineHeight = 17.sp)
    Slider(value, onValueChange = { value = it }, valueRange = 0f..100f,
        modifier = Modifier.semantics { contentDescription = "${title}透明度" },
        onValueChangeFinished = { onSave(value.roundToInt()) })
}

@Composable
private fun DayNightSelector(onSelectNight: (Boolean) -> Unit) {
    val colors = appColors
    val showIcons = LocalDensity.current.fontScale < 1.45f
    Row(
        Modifier.selectableGroup().background(colors.surface, CircleShape)
            .uiBorder(1.dp, colors.divider, CircleShape).padding(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (night in listOf(false, true)) {
            val selected = colors.night == night
            val tint = if (selected) colors.onAccent else colors.muted
            Row(
                Modifier.clip(CircleShape)
                    .background(if (selected) colors.accent else colors.surface)
                    .selectable(selected, role = Role.RadioButton) { if (!selected) onSelectNight(night) }
                    .heightIn(min = 32.dp).padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (showIcons) Icon(if (night) Icons.Outlined.DarkMode else Icons.Outlined.LightMode,
                    null, Modifier.size(16.dp), tint = tint)
                Text(if (night) "夜间" else "日间", color = tint, fontSize = 13.sp, lineHeight = 19.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}

private val titleFont = FontFamily(Font(R.font.reader_kaiti))
private val verseFont = FontFamily(Font(R.font.reader_songti))

@Composable
private fun ThemeLandscape(theme: ThemeAccent) {
    val colors = appColors
    val shape = RoundedCornerShape(18.dp)
    Box(
        Modifier.fillMaxWidth().heightIn(min = 146.dp)
            .clip(shape).background(colors.accentSoft)
            .uiBorder(1.dp, colors.divider, shape)
            .clearAndSetSemantics { contentDescription = "当前主题，${theme.title}。${theme.verse}" },
        contentAlignment = Alignment.CenterStart
    ) {
        InkLandscape(Modifier.matchParentSize())
        Column(Modifier.padding(start = 22.dp, top = 24.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(theme.title, color = colors.accent, fontSize = 32.sp, lineHeight = 40.sp,
                    fontFamily = titleFont, letterSpacing = 3.sp)
                Box(Modifier.background(colors.accent, RoundedCornerShape(3.dp)).padding(2.dp)
                    .border(0.5.dp, colors.onAccent, RoundedCornerShape(2.dp)).padding(2.dp),
                    contentAlignment = Alignment.Center) {
                    Text("文", fontFamily = verseFont, color = colors.onAccent, fontSize = 11.sp, lineHeight = 12.sp)
                }
            }
            Text(theme.verse, color = colors.text, fontSize = 14.sp, lineHeight = 21.sp,
                fontFamily = verseFont, letterSpacing = 1.sp)
        }
    }
}
