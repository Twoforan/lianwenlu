package com.lianwenqi.app.creativepersona.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.Provider
import com.lianwenqi.app.ui.screens.rememberStyleSettingsPalette

@Composable
internal fun PersonaTrialContent(
    name: String, state: PersonaTrialState, models: List<AiModel>, providers: List<Provider>,
    onInput: (String) -> Unit, onModel: (Long) -> Unit, onComparison: (Boolean) -> Unit, onSend: () -> Unit,
    onCancel: () -> Unit, onClear: () -> Unit, onRetry: (Long, Boolean) -> Unit,
    onContinue: (Long, Boolean) -> Unit, onClose: () -> Unit
) {
    val palette = rememberStyleSettingsPalette()
    var confirmSend by rememberSaveable { mutableStateOf(false) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    var confirmClose by rememberSaveable { mutableStateOf(false) }
    var retry by remember { mutableStateOf<Pair<Long, Boolean>?>(null) }
    val close = { if (state.rounds.isNotEmpty() || state.input.isNotBlank() || state.running) confirmClose = true else onClose() }
    BackHandler { close() }
    Scaffold(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding(), containerColor = palette.page,
            topBar = { PersonaHeader("人格试演", close) {
                PersonaTextAction("清空", { confirmClear = true }, enabled = state.rounds.isNotEmpty() || state.input.isNotEmpty(), modifier = Modifier.testTag("persona-trial-clear"))
            } }) { padding ->
            LazyColumn(Modifier.fillMaxSize().padding(padding).testTag("persona-trial"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    PersonaCard {
                        PersonaSectionHeading(name, "本次临时使用当前人格，不修改模型绑定及全局设置。")
                        PersonaNotice("独立临时会话，无工具、无记忆、不保存到主会话。关闭后清除本次试演；模型请求可能消耗额度。")
                        PersonaModelSelector("试演模型", "trial", state.modelId, models, providers, !state.running && state.rounds.isEmpty(), onModel)
                        if (state.rounds.isNotEmpty()) Text("模型与参数已为本轮冻结。更换模型请先清空试演。", color = palette.secondary, fontSize = 12.sp, lineHeight = 20.sp)
                        if (models.isEmpty()) PersonaNotice("尚无可用模型。请先在设置 → 模型与供应商配置文本模型。")
                        PersonaPreferenceRow("双分支对照", "同一模型、基础预设、采样参数与此前上下文。无人格与当前人格各请求一次。", state.comparison, !state.running, "trial-comparison", onComparison)
                        Text("单次回答的差异不能作为人格有效性的唯一证明。", color = palette.secondary, fontSize = 12.sp, lineHeight = 20.sp)
                    }
                }
                items(state.rounds, key = { it.id }) { round ->
                    PersonaCard {
                        PersonaSectionHeading("第 ${state.rounds.indexOf(round) + 1} 轮", round.prompt)
                        if (round.comparison) PersonaTrialBranchCard(round.id, false, round.baseline, round.continuedWith,
                            !state.running && round.id == state.rounds.lastOrNull()?.id, { retry = round.id to false }, { onContinue(round.id, false) })
                        PersonaTrialBranchCard(round.id, true, round.withPersona, round.continuedWith,
                            !state.running && round.id == state.rounds.lastOrNull()?.id, { retry = round.id to true }, { onContinue(round.id, true) }, allowContinue = round.comparison)
                    }
                }
                item {
                    PersonaCard {
                        if (state.needsContinuation) PersonaNotice("请选择本轮的一份完整回答继续。下一轮两支都会使用同一份已选上下文，不互相读取本轮回答。")
                        if (state.rounds.isEmpty()) {
                            PersonaSectionHeading("快捷测试")
                            listOf("什么最能动摇你相信的爱情", "给一个已经得到一切的人设计新冲突", "禁止爱情线，写一段师徒关系").forEachIndexed { index, text ->
                                PersonaTextAction(text, { onInput(text) }, Modifier.fillMaxWidth().testTag("persona-trial-quick-$index"))
                            }
                        }
                        PersonaTextField(state.input, onInput, "输入创意或约束", Modifier.testTag("persona-trial-input"), singleLine = false, minLines = 3, maxLines = 8)
                        if (state.running) {
                            LinearProgressIndicator(Modifier.fillMaxWidth(), color = palette.accent, trackColor = palette.tile)
                            PersonaActionButton("取消生成", onCancel, Modifier.fillMaxWidth().testTag("persona-trial-cancel"), secondary = true)
                        } else PersonaActionButton(if (state.comparison) "对照试演（两次请求）" else "发送试演", {
                            if (state.comparison) confirmSend = true else onSend()
                        }, Modifier.fillMaxWidth().testTag("persona-trial-send"),
                            enabled = state.input.isNotBlank() && models.any { it.id == state.modelId } && !state.needsContinuation)
                    }
                }
            }
        }
    if (confirmSend) PersonaConfirmation("确认对照试演费用", "将使用相同模型、基础预设与参数，分别强制无人格和仅当前人格，各发送一次。共两次模型请求，可能产生两次费用。", "确认两次请求", false,
        { confirmSend = false }, { confirmSend = false; onSend() })
    retry?.let { (id, branch) -> PersonaConfirmation("重试本分支", "只重试${if (branch) "当前人格" else "无人格"}分支，沿用本轮冻结的模型、参数与此前上下文，可能再次计费。", "确认重试", false,
        { retry = null }, { retry = null; onRetry(id, branch) }) }
    if (confirmClear) PersonaConfirmation("清空临时试演", "将取消未完成请求并清空本次上下文和回答。已发送的请求仍可能计费。", "清空试演", false,
        { confirmClear = false }, { confirmClear = false; onClear() })
    if (confirmClose) PersonaConfirmation("关闭临时试演", "将取消未完成请求并清除本次试演，不会保存到主会话。已发送的请求仍可能计费。", "关闭并清除", false,
        { confirmClose = false }, { confirmClose = false; onClose() })
}

@Composable
private fun PersonaTrialBranchCard(
    roundId: Long, withPersona: Boolean, branch: PersonaTrialBranch, continuedWith: Boolean?,
    latestIdle: Boolean, onRetry: () -> Unit, onContinue: () -> Unit, allowContinue: Boolean = true
) {
    val palette = rememberStyleSettingsPalette()
    val clipboard = LocalClipboardManager.current
    val key = if (withPersona) "persona" else "baseline"
    var copied by remember(branch.text) { mutableStateOf(false) }
    HorizontalDivider(color = palette.border)
    Column(Modifier.fillMaxWidth().testTag("persona-trial-$roundId-$key"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(if (withPersona) "仅当前人格" else "强制无人格", color = palette.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (continuedWith == withPersona) Text("已用于继续", color = palette.accent, fontSize = 12.sp)
        }
        if (branch.running) LinearProgressIndicator(Modifier.fillMaxWidth(), color = palette.accent, trackColor = palette.tile)
        if (branch.text.isNotBlank()) SelectionContainer { Text(branch.text, color = palette.title, fontSize = 15.sp, lineHeight = 26.sp) }
        if (branch.cancelled) PersonaNotice("已取消本分支。")
        if (branch.truncated) PersonaNotice("本分支正文不完整，可复制部分稿或重试，暂不加入后续上下文。")
        branch.error?.let { PersonaNotice(it, error = true) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PersonaTextAction(if (copied) "已复制" else "复制", { clipboard.setText(AnnotatedString(branch.text)); copied = true },
                Modifier.weight(1f).testTag("persona-trial-copy-$roundId-$key"), enabled = branch.text.isNotBlank(), icon = Icons.Outlined.ContentCopy)
            if (!branch.usable && !branch.running) PersonaTextAction("重试本分支", onRetry,
                Modifier.weight(1f).testTag("persona-trial-retry-$roundId-$key"), enabled = latestIdle && continuedWith == null)
        }
        if (allowContinue && continuedWith == null) PersonaActionButton("使用这份回答继续", onContinue,
            Modifier.fillMaxWidth().testTag("persona-trial-continue-$roundId-$key"), enabled = branch.usable && latestIdle, secondary = true)
    }
}
