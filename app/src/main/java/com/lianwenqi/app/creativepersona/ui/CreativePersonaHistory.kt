package com.lianwenqi.app.creativepersona.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
    item { PersonaHint("历史报告与人工修订", "历史内容按原样只读保存，可在这里查看旧报告与人工修订。当前人格正文请返回“人格”页。") }
    if (history.isEmpty()) item { PersonaHint("暂无历史记录", "重新生成或修订前保留的报告会显示在这里。") }
    items(history.sortedWith(compareByDescending<CreativePersonaHistory> { it.createdAt }.thenByDescending { it.id }), key = { "history-${it.id}" }) { entry ->
        PersonaCard {
            Text("已归档的报告", fontWeight = FontWeight.SemiBold)
            Text("分析版本 ${entry.version} · ${personaDate(entry.createdAt)}", style = MaterialTheme.typography.bodySmall)
            TextButton({ onOpen(entry.id) }, enabled = !busy, modifier = Modifier.testTag("persona-history-open-${entry.id}")) { Text("查看历史详情") }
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
internal fun PersonaHistoryDialog(history: CreativePersonaHistory, onDismiss: () -> Unit) {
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
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth(.96f).fillMaxHeight(.92f), color = palette.page, contentColor = palette.title) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PersonaHeader("历史报告 · 版本 ${history.version}", onDismiss)
                Column(Modifier.padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("归档快照只读保留；当前人格与修订请返回档案查看。", style = MaterialTheme.typography.bodySmall)
                    if (decoded.isFailure) Text("历史记录暂无法读取，请保留此记录。", color = MaterialTheme.colorScheme.error)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        tables.forEachIndexed { index, (name, entries) ->
                            FilterChip(tableIndex == index, { tableIndex = index }, label = { Text("${personaHistoryLabels[name] ?: name}（${entries.size}）") }, modifier = Modifier.testTag("persona-history-table-$name"))
                        }
                    }
                    Text(if (rows.isEmpty()) "此部分暂无记录" else "第 ${rowIndex + 1} / ${rows.size} 条 · 第 ${pageIndex + 1} / $pageCount 段", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton({ rowIndex-- }, enabled = rowIndex > 0) { Text("上一条") }
                        OutlinedButton({ rowIndex++ }, enabled = rowIndex + 1 < rows.size) { Text("下一条") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton({ pageIndex-- }, enabled = pageIndex > 0, modifier = Modifier.testTag("persona-history-previous")) { Text("上一段") }
                        TextButton({ pageIndex++ }, enabled = pageIndex + 1 < pageCount, modifier = Modifier.testTag("persona-history-next")) { Text("下一段") }
                    }
                }
                SelectionContainer(Modifier.weight(1f).verticalScroll(scroll).padding(18.dp)) {
                    Text(window.ifBlank { "暂无可展示内容" }, modifier = Modifier.fillMaxWidth().testTag("persona-history-content"))
                }
            }
        }
    }
}
