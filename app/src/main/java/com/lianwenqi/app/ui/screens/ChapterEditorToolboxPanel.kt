package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.theme.decorativeBorder
import com.lianwenqi.app.ui.theme.uiBorder
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import com.lianwenqi.app.ui.theme.appColors

private val ToolboxShape = RoundedCornerShape(10.dp)

/** 工具箱的标题与关闭入口由 EditorPanelSheet 固定，内容可在小屏中滚动。 */
@Composable
fun ToolboxPanel(
    keepScreenOn: Boolean,
    onKeepScreenOn: (Boolean) -> Unit,
    onShareImage: () -> Unit,
    onShareTxt: () -> Unit,
    onShareWord: () -> Unit,
    onSharePdf: () -> Unit,
    onLocalPerson: (Int, Int, Int) -> List<String>,
    onLocalPlace: (Int, Int) -> List<String>,
    onAiGenerate: (String, (String) -> Unit) -> Unit,
    onInsert: (String) -> Unit
) {
    var count by rememberSaveable { mutableStateOf(5) }
    var placeNames by rememberSaveable { mutableStateOf(false) }
    // 再次点中性别或字数可恢复不限，延续原有随机取名能力。
    var gender by rememberSaveable { mutableStateOf(0) }
    var nameLength by rememberSaveable { mutableStateOf(4) }
    var output by rememberSaveable { mutableStateOf("") }
    var moreExpanded by rememberSaveable { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current

    Column(
        Modifier.fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, bottom = 18.dp)
            .testTag("chapter-toolbox-content")
    ) {
        ToolboxSectionTitle("分享章节")
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ToolboxButton("生成图片", Modifier.weight(1f), onClick = onShareImage)
            ToolboxButton("txt", Modifier.weight(1f), onClick = onShareTxt)
            ToolboxButton("word", Modifier.weight(1f), onClick = onShareWord)
            ToolboxButton("pdf", Modifier.weight(1f), onClick = onSharePdf)
        }
        HorizontalDivider(Modifier.padding(vertical = 16.dp), color = appColors.divider)
        ToolboxSectionTitle("随机取名")
        Spacer(Modifier.height(14.dp))
        ToolboxCountSlider(count = count, onCount = { count = it })
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ToolboxLabel("取名类型", Modifier.weight(1f))
            ToolboxButton("生成", Modifier.width(66.dp), primary = true) {
                output = if (placeNames) onLocalPlace(count, nameLength).joinToString("、")
                else onLocalPerson(count, gender, nameLength).joinToString("、")
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(
            Modifier.fillMaxWidth().clip(ToolboxShape)
                .background(appColors.page).uiBorder(1.dp, appColors.divider, ToolboxShape)
                .padding(5.dp)
        ) {
            ToolboxType("地名生成", selected = placeNames, Modifier.weight(1f)) { placeNames = true }
            ToolboxType("人名生成", selected = !placeNames, Modifier.weight(1f)) { placeNames = false }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!placeNames) {
                ToolboxOption("男", gender == 1, Modifier.weight(1f)) { gender = if (gender == 1) 0 else 1 }
                ToolboxOption("女", gender == 2, Modifier.weight(1f)) { gender = if (gender == 2) 0 else 2 }
            }
            (2..4).forEach { length ->
                ToolboxOption("${length}字", nameLength == length, Modifier.weight(1f)) {
                    nameLength = if (nameLength == length) 0 else length
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier.fillMaxWidth().heightIn(min = 42.dp)
                .clip(ToolboxShape).background(appColors.page)
                .uiBorder(1.dp, appColors.divider, ToolboxShape)
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .testTag("chapter-toolbox-result")
        ) {
            SelectionContainer {
                Text(
                    output.ifBlank { "点击「生成」获取随机名字" },
                    color = appColors.muted, fontSize = 12.sp, lineHeight = 22.sp,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        if (output.isNotBlank()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                ToolboxTextAction("复制结果") { clipboard.setText(AnnotatedString(output)) }
                ToolboxTextAction("插入正文") { onInsert("\n" + output); output = "" }
            }
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(ToolboxShape)
                .toggleable(value = moreExpanded, role = Role.Checkbox, onValueChange = { moreExpanded = it })
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ToolboxLabel("更多工具", Modifier.weight(1f))
            Icon(
                if (moreExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = null, tint = appColors.muted, modifier = Modifier.size(18.dp)
            )
        }
        if (moreExpanded) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ToolboxButton("AI 人名", Modifier.weight(1f)) {
                    val genderText = when (gender) { 1 -> "男性"; 2 -> "女性"; else -> "" }
                    val lengthText = if (nameLength == 0) "" else "，每个名字${nameLength}个汉字（含姓氏）"
                    onAiGenerate("请生成$count 个中文小说${genderText}人名$lengthText，用顿号分隔，只输出名字。") { output = it }
                }
                ToolboxButton("AI 地名", Modifier.weight(1f)) {
                    val lengthText = if (nameLength == 0) "" else "，每个地名${nameLength}个汉字"
                    onAiGenerate("请生成$count 个中文小说地名$lengthText，用顿号分隔，只输出地名。") { output = it }
                }
            }
            Spacer(Modifier.height(8.dp))
            ToolboxOption("保持屏幕常亮", keepScreenOn, Modifier.fillMaxWidth()) {
                onKeepScreenOn(!keepScreenOn)
            }
        }
    }
}

@Composable
private fun ToolboxSectionTitle(text: String) {
    Text(text, color = appColors.muted, fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
}

@Composable
private fun ToolboxLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = appColors.muted, fontSize = 12.sp, lineHeight = 18.sp)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ToolboxCountSlider(count: Int, onCount: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ToolboxLabel("取名数量", Modifier.weight(1f))
            Text("${count}个", color = appColors.accent, fontSize = 12.sp, lineHeight = 18.sp)
        }
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
            Slider(
                value = count.toFloat(), onValueChange = { onCount(it.roundToInt().coerceIn(1, 20)) },
                valueRange = 1f..20f, steps = 18,
                modifier = Modifier.fillMaxWidth().height(36.dp).semantics { contentDescription = "取名数量" },
                thumb = {
                    Box(
                        Modifier.size(19.dp).background(appColors.surface, RoundedCornerShape(50))
                            .border(3.dp, appColors.accent, RoundedCornerShape(50))
                    )
                },
                track = { state ->
                    val fraction = ((state.value - 1f) / 19f).coerceIn(0f, 1f)
                    Box(Modifier.fillMaxWidth().height(4.dp).background(appColors.divider, RoundedCornerShape(50))) {
                        Box(Modifier.fillMaxWidth(fraction).height(4.dp).background(appColors.accent, RoundedCornerShape(50)))
                    }
                }
            )
        }
    }
}

@Composable
private fun ToolboxType(text: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.heightIn(min = 32.dp).clip(ToolboxShape)
            .background(if (selected) appColors.surface else Color.Transparent)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = if (selected) appColors.accent else appColors.muted, fontSize = 12.sp, lineHeight = 18.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun ToolboxOption(text: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.heightIn(min = 36.dp).clip(RoundedCornerShape(5.dp))
            .toggleable(value = selected, role = Role.Checkbox, onValueChange = { onClick() })
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier.size(17.dp).clip(RoundedCornerShape(5.dp))
                .background(if (selected) appColors.accent else Color.Transparent)
                .border(1.dp, if (selected) appColors.accent else appColors.divider.decorativeBorder(), RoundedCornerShape(5.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (selected) Icon(Icons.Filled.Check, null, tint = appColors.onAccent, modifier = Modifier.size(11.dp))
        }
        Spacer(Modifier.width(6.dp))
        Text(text, color = if (selected) appColors.accent else appColors.muted, fontSize = 14.sp, lineHeight = 21.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun ToolboxButton(text: String, modifier: Modifier, primary: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier.heightIn(min = 34.dp).clip(ToolboxShape)
            .background(if (primary) appColors.accent else appColors.page)
            .then(if (primary) Modifier else Modifier.uiBorder(1.dp, appColors.divider, ToolboxShape))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = if (primary) appColors.onAccent else appColors.muted, fontSize = if (primary) 14.sp else 12.sp, lineHeight = 20.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun ToolboxTextAction(text: String, onClick: () -> Unit) {
    Box(
        Modifier.heightIn(min = 40.dp).clip(ToolboxShape).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = appColors.accent, fontSize = 12.sp, lineHeight = 18.sp)
    }
}
