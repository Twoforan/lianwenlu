package com.lianwenqi.app.creativepersona.ui

import androidx.compose.foundation.border
import com.lianwenqi.app.ui.theme.decorativeBorder
import com.lianwenqi.app.ui.theme.uiBorder
import com.lianwenqi.app.ui.theme.uiBorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.creativepersona.data.CreativePersonaHistory
import com.lianwenqi.app.creativepersona.text.CreativePersonaTextParser
import com.lianwenqi.app.ui.screens.rememberStyleSettingsPalette
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal fun LazyListScope.personaHistoryItems(history: List<CreativePersonaHistory>, busy: Boolean, onOpen: (Long) -> Unit) {
    item {
        PersonaSectionHeading("历史报告与人工修订", "按归档时间保留的快照。查看后可确认恢复画像与人格，当前正文请前往总览。")
    }
    if (history.isEmpty()) item {
        PersonaEmptyState("暂无历史记录", "重新生成或修订前保留的报告会显示在这里。", Icons.Outlined.History)
    }
    items(history.sortedWith(compareByDescending<CreativePersonaHistory> { it.createdAt }.thenByDescending { it.id }), key = { "history-${it.id}" }) { entry ->
        val palette = rememberStyleSettingsPalette()
        PersonaCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                Box(Modifier.size(42.dp).background(palette.tile, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.History, null, Modifier.size(22.dp), tint = palette.accent)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("已归档的报告", color = palette.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(personaDate(entry.createdAt), color = palette.secondary, style = MaterialTheme.typography.bodySmall)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("分析版本 ${entry.version}", color = palette.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f, fill = false).background(palette.tile, RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 5.dp))
                Text("只读快照", color = palette.secondary, style = MaterialTheme.typography.labelSmall)
            }
            HorizontalDivider(color = palette.border)
            PersonaActionButton(
                "查看历史详情", { onOpen(entry.id) },
                modifier = Modifier.fillMaxWidth().testTag("persona-history-open-${entry.id}"),
                enabled = !busy, icon = Icons.AutoMirrored.Filled.ArrowForward, secondary = true
            )
        }
    }
}

private val personaHistoryLabels = mapOf(
    "creative_persona_profile" to "档案信息", "creative_persona_chapter" to "章节", "creative_persona_scene" to "场景",
    "creative_persona_analysis" to "作品分析", "creative_persona_trait" to "假设与特征", "creative_persona_rule" to "创作规则",
    "creative_persona_evidence" to "原文证据", "creative_persona_character" to "人物", "creative_persona_checkpoint" to "分析检查点"
)

internal fun personaHistoryTables(payload: String): List<Pair<String, List<JsonElement>>> {
    val root = Json.parseToJsonElement(payload) as? JsonObject ?: error("历史记录结构无效")
    return root.map { (key, value) -> key to ((value as? JsonArray)?.toList() ?: listOf(value)) }
}

internal fun personaHistoryJsonText(value: String): String {
    if (value.isBlank()) return ""
    return runCatching { personaHistoryElementText(Json.parseToJsonElement(value)) }.getOrElse { value }
}

private fun personaHistoryElementText(value: JsonElement): String = when (value) {
    JsonNull -> ""
    is JsonPrimitive -> value.contentOrNull.orEmpty()
    is JsonArray -> value.map(::personaHistoryElementText).filter(String::isNotBlank).joinToString("\n") { "• $it" }
    is JsonObject -> value.entries.filterNot { it.key in setOf("id", "profileId", "profile_id", "originalJson") }
        .mapNotNull { (key, element) ->
            val text = personaHistoryElementText(element)
            if (text.isBlank()) null else "${personaHistoryFieldLabel(key)}：$text"
        }.joinToString("\n")
}

private fun personaHistoryFieldLabel(key: String): String = when (key) {
    "name", "belief_name", "rule_name", "motif_name" -> "名称"
    "summary", "profile_summary", "profileSummary" -> "总结"
    "text", "edited_text", "editedText" -> "正文"
    "material" -> "作品素材"
    "hypothesis" -> "假设"
    "basis", "basisJson" -> "分析依据"
    "alternative_explanations", "alternativeExplanationsJson" -> "替代解释"
    "testable_predictions", "testablePredictionsJson" -> "可检验预测"
    "applicability" -> "适用条件"
    "limitations", "limitationsJson" -> "局限"
    "confidence" -> "置信度"
    "status" -> "状态"
    "quote", "originalText" -> "原文"
    "start_offset", "startOffset" -> "起点"
    "end_offset", "endOffset" -> "终点"
    else -> key
}

internal fun personaHistoryRowText(row: JsonElement): String {
    val objectValue = row as? JsonObject
    val text = personaHistoryJsonText(row.toString())
    val original = (objectValue?.get("originalJson") as? JsonPrimitive)?.contentOrNull.orEmpty()
    return if (original.isBlank()) text else "$text\n\nAI 原始备份\n${personaHistoryJsonText(original)}"
}

internal fun personaHistoryPageCount(text: String): Int = ((text.length.toLong() + 5_998) / 5_999).coerceAtLeast(1).toInt()

/** Use shared absolute boundaries so emoji-safe pages have neither gaps nor repeated text. */
internal fun personaHistoryWindow(text: String, page: Int): String {
    if (text.isEmpty()) return ""
    val requested = page.toLong().coerceAtLeast(0)
    val from = CreativePersonaTextParser.safeBoundaryBefore(text, (requested * 5_999).coerceAtMost(text.length.toLong()).toInt())
    val to = CreativePersonaTextParser.safeBoundaryBefore(text, ((requested + 1) * 5_999).coerceAtMost(text.length.toLong()).toInt())
    return text.substring(from, to)
}

@Composable
internal fun PersonaHistoryDialog(history: CreativePersonaHistory, onDismiss: () -> Unit, onRestore: (() -> Unit)? = null, busy: Boolean = false) {
    val palette = rememberStyleSettingsPalette()
    val decoded = remember(history.id, history.payloadJson) { runCatching { personaHistoryTables(history.payloadJson) } }
    val tables = decoded.getOrNull().orEmpty()
    var tableIndex by rememberSaveable(history.id) { mutableIntStateOf(0) }
    var rowIndex by rememberSaveable(history.id, tableIndex) { mutableIntStateOf(0) }
    var pageIndex by rememberSaveable(history.id, tableIndex, rowIndex) { mutableIntStateOf(0) }
    val table = tables.getOrNull(tableIndex)
    val rows = table?.second.orEmpty()
    val row = rows.getOrNull(rowIndex)
    val content = remember(history.id, tableIndex, rowIndex) { row?.let(::personaHistoryRowText).orEmpty() }
    val pageCount = personaHistoryPageCount(content)
    val window = remember(content, pageIndex) { personaHistoryWindow(content, pageIndex) }
    val scroll = rememberScrollState()
    LaunchedEffect(history.id, tableIndex, rowIndex, pageIndex) {
        scroll.scrollTo(0)
    }
    PersonaReaderDialog(
        title = "历史报告",
        subtitle = "版本 ${history.version} · ${personaDate(history.createdAt)} · 只读快照",
        onDismiss = onDismiss
    ) {
        Column(Modifier.weight(1f).fillMaxWidth().background(palette.page)) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val controlsMaxHeight = maxHeight * .38f
                Column(Modifier.fillMaxSize()) {
                    // Keep all tables and row controls reachable without consuming the reading area.
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = controlsMaxHeight)
                            .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("归档快照按原样保存；当前人格与修订请返回档案查看。", color = palette.secondary,
                            style = MaterialTheme.typography.bodySmall)
                        if (decoded.isFailure) PersonaNotice("历史记录暂无法读取，请保留此记录。", error = true)
                        if (tables.isNotEmpty()) {
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
                            ) {
                                tables.forEachIndexed { index, (name, entries) ->
                                    val selected = tableIndex == index
                                    Box(
                                        Modifier.widthIn(max = 220.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp))
                                            .background(if (selected) palette.tile else palette.card)
                                            .border(1.dp, if (selected) palette.accent.copy(alpha = .45f) else palette.border.decorativeBorder(), RoundedCornerShape(10.dp))
                                            .selectable(selected, role = Role.Tab, onClick = { tableIndex = index })
                                            .testTag("persona-history-table-$name").padding(horizontal = 12.dp, vertical = 10.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("${personaHistoryLabels[name] ?: name}（${entries.size}）",
                                            color = if (selected) palette.accent else palette.secondary,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                                    }
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { rowIndex-- }, enabled = rowIndex > 0,
                                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(palette.card)
                                    .uiBorder(1.dp, palette.border, RoundedCornerShape(10.dp)).testTag("persona-history-row-previous")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, "上一条", Modifier.size(20.dp),
                                    tint = if (rowIndex > 0) palette.accent else palette.secondary.copy(alpha = .4f))
                            }
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(table?.first?.let { personaHistoryLabels[it] ?: it }.orEmpty().ifBlank { "历史内容" },
                                    color = palette.title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(if (rows.isEmpty()) "此部分暂无记录" else "第 ${rowIndex + 1} / ${rows.size} 条记录",
                                    color = palette.secondary, style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(
                                onClick = { rowIndex++ }, enabled = rowIndex + 1 < rows.size,
                                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(palette.card)
                                    .uiBorder(1.dp, palette.border, RoundedCornerShape(10.dp)).testTag("persona-history-row-next")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowForward, "下一条", Modifier.size(20.dp),
                                    tint = if (rowIndex + 1 < rows.size) palette.accent else palette.secondary.copy(alpha = .4f))
                            }
                        }
                    }
                    HorizontalDivider(color = palette.border)
                    Surface(
                        modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        shape = RoundedCornerShape(12.dp), color = palette.card, contentColor = palette.title,
                        border = uiBorderStroke(1.dp, palette.border)
                    ) {
                        SelectionContainer(Modifier.fillMaxSize().verticalScroll(scroll).testTag("persona-history-reader").padding(16.dp)) {
                            Text(window.ifBlank { "暂无可展示内容" },
                                modifier = Modifier.fillMaxWidth().testTag("persona-history-content"),
                                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 28.sp))
                        }
                    }
                }
            }
            if (onRestore != null) PersonaTextAction("恢复此版本的画像与人格", onRestore, Modifier.fillMaxWidth().testTag("persona-history-restore"), enabled = !busy)
            HorizontalDivider(color = palette.border)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { pageIndex-- }, enabled = pageIndex > 0,
                    modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(palette.card)
                        .uiBorder(1.dp, palette.border, RoundedCornerShape(10.dp)).testTag("persona-history-previous")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "上一段", Modifier.size(20.dp),
                        tint = if (pageIndex > 0) palette.accent else palette.secondary.copy(alpha = .4f))
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("第 ${pageIndex + 1} / $pageCount 段", color = palette.title,
                        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("长按正文可选择复制", color = palette.secondary, fontSize = 11.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(
                    onClick = { pageIndex++ }, enabled = pageIndex + 1 < pageCount,
                    modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(palette.card)
                        .uiBorder(1.dp, palette.border, RoundedCornerShape(10.dp)).testTag("persona-history-next")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, "下一段", Modifier.size(20.dp),
                        tint = if (pageIndex + 1 < pageCount) palette.accent else palette.secondary.copy(alpha = .4f))
                }
            }
        }
    }
}
