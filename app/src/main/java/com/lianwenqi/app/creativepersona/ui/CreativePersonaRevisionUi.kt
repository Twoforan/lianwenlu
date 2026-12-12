package com.lianwenqi.app.creativepersona.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.creativepersona.data.CreativePersonaProfile
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.Provider
import com.lianwenqi.app.ui.screens.rememberStyleSettingsPalette

internal data class PersonaRoleCandidateSnapshot(val raw: String, val current: String, val candidate: String, val isDraft: Boolean = false)

@Composable
internal fun PersonaRoleCandidateDialog(snapshot: PersonaRoleCandidateSnapshot, busy: Boolean, onDismiss: () -> Unit, onResolve: (String, Boolean) -> Unit) {
    val palette = rememberStyleSettingsPalette()
    var currentPage by rememberSaveable { mutableIntStateOf(0) }
    var candidatePage by rememberSaveable { mutableIntStateOf(0) }
    var decision by rememberSaveable { mutableStateOf<Boolean?>(null) }
    PersonaDialog("人格版本对比", onDismiss, subtitle = if (snapshot.isDraft) "本次仅保存未完成草稿，当前正文未改变。" else "新版候选因修订冲突保留，尚未影响当前正文。", busy = busy, dismissText = "稍后处理") {
        PersonaSectionHeading("当前保留稿")
        SelectionContainer { Text(personaHistoryWindow(snapshot.current, currentPage).ifBlank { "当前尚无最终创作人格。" }, color = palette.title, fontSize = 15.sp, lineHeight = 26.sp, modifier = Modifier.testTag("persona-candidate-current")) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            PersonaTextAction("上一页", { currentPage-- }, enabled = currentPage > 0)
            PersonaTextAction("下一页", { currentPage++ }, enabled = currentPage + 1 < personaHistoryPageCount(snapshot.current))
        }
        HorizontalDivider(color = palette.border)
        PersonaSectionHeading(if (snapshot.isDraft) "未完成候选草稿" else "新版候选")
        if (snapshot.isDraft) PersonaNotice("未完成草稿，暂不能采用；可长按复制并人工补全，或重新提炼。")
        SelectionContainer { Text(personaHistoryWindow(snapshot.candidate, candidatePage), color = palette.title, fontSize = 15.sp, lineHeight = 26.sp, modifier = Modifier.testTag("persona-candidate-new")) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            PersonaTextAction("上一页", { candidatePage-- }, enabled = candidatePage > 0)
            PersonaTextAction("下一页", { candidatePage++ }, enabled = candidatePage + 1 < personaHistoryPageCount(snapshot.candidate))
        }
        PersonaActionButton("采用新版候选", { if (!snapshot.isDraft) decision = true }, Modifier.fillMaxWidth().testTag("persona-candidate-accept"), enabled = !busy && !snapshot.isDraft)
        PersonaActionButton("保留当前稿并移除候选", { decision = false }, Modifier.fillMaxWidth().testTag("persona-candidate-keep"), enabled = !busy, secondary = true)
    }
    decision?.let { accept -> PersonaConfirmation(if (accept) "确认采用新版候选" else "保留当前人格稿",
        if (accept) "将用新版候选替换当前最终创作人格并使其生效，影响所有绑定模型的后续请求。当前稿将保存在历史中。"
        else "保留当前正文及其采纳状态，清除此候选；若当前因观点变更而失效，仍需提炼或直接修订后保存。",
        if (accept) "确认采用" else "保留当前", busy, { decision = null }, { onResolve(snapshot.raw, accept); decision = null; onDismiss() }) }
}

@Composable
internal fun PersonaRebuildDialog(profile: CreativePersonaProfile, models: List<AiModel>, providers: List<Provider>, busy: Boolean, onDismiss: () -> Unit, onRebuild: (Long) -> Unit) {
    val modelId = profile.analysisModelId ?: 0L
    PersonaDialog("从已有素材重新分析画像", onDismiss, subtitle = profile.name, busy = busy, confirmText = "确认重新分析", confirmEnabled = models.any { it.id == modelId }, confirmTag = "persona-confirm-rebuild",
        onConfirm = { onRebuild(modelId) }) {
        PersonaSectionHeading("综合模型", models.find { it.id == modelId }?.displayName ?: "请返回创作人格首页配置分析模型。")
        PersonaNotice("只使用已保存且获许可的安全场景笔记，重新汇总并生成画像、人格候选。不重发作品原文，也不补跑缺失场景。")
        PersonaNotice("此操作可能包含多次模型请求并消耗额度。已有画像与人工修订会归档；并发冲突的新稿保留为候选，由你决定是否采用。")
        if (models.isEmpty()) PersonaNotice("请先在设置 → 模型与供应商配置模型。")
    }
}
