package com.lianwenqi.app.creativepersona.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.ai.PersonaPurpose
import com.lianwenqi.app.creativepersona.data.CreativePersonaProfile
import com.lianwenqi.app.data.PersonaPreferences
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.ui.screens.rememberStyleSettingsPalette
import com.lianwenqi.app.ui.screens.settingsSwitchColors

internal fun personaScopeSummary(preferences: PersonaPreferences): String {
    if (!preferences.enabled) return "总开关已关闭 · 勾选已保留"
    val scopes = listOfNotNull(if (preferences.summary) "生成梗概" else null, if (preferences.body) "生成正文" else null,
        if (preferences.agentChat) "Agent 聊天" else null, if (preferences.chat) "普通聊天" else null)
    return scopes.joinToString("、").ifBlank { "当前没有场景使用人格" }
}

@Composable
internal fun PersonaGlobalSettingsScreen(vm: CreativePersonaViewModel, onBack: () -> Unit, onOpenProfile: (Long) -> Unit) {
    val preferences by vm.preferences.collectAsState()
    val models by vm.models.collectAsState()
    val profiles by vm.profiles.collectAsState()
    val busy by vm.busy.collectAsState()
    val palette = rememberStyleSettingsPalette()
    BackHandler(onBack = onBack)
    Scaffold(containerColor = palette.page, topBar = { PersonaHeader("创作人格全局设置", onBack) }) { padding ->
        PersonaGlobalSettingsContent(preferences, models, profiles, busy, Modifier.padding(padding),
            vm::setEnabled, vm::setScope, vm::setTarget, vm::acknowledgeReview, onOpenProfile)
    }
}

@Composable
internal fun PersonaGlobalSettingsContent(
    preferences: PersonaPreferences, models: List<AiModel>, profiles: List<CreativePersonaProfile>, busy: Boolean,
    modifier: Modifier = Modifier, onEnabled: (Boolean) -> Unit, onScope: (PersonaPurpose, Boolean) -> Unit,
    onTarget: (Int?) -> Unit, onReview: () -> Unit, onOpenProfile: (Long) -> Unit
) {
    val palette = rememberStyleSettingsPalette()
    var target by rememberSaveable(preferences.compileTargetChars) { mutableStateOf(preferences.compileTargetChars?.toString().orEmpty()) }
    var unlimited by rememberSaveable(preferences.compileTargetChars) { mutableStateOf(preferences.compileTargetChars == null) }
    LazyColumn(modifier.fillMaxSize().testTag("persona-global-settings"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (preferences.reviewRequired) item {
            PersonaCard {
                PersonaSectionHeading("请复核人格作用范围", "升级已保留原有实际生效范围。每个模型的绑定与全局范围共同决定下次请求是否携带人格。")
                PersonaActionButton("已复核这些设置", onReview, Modifier.fillMaxWidth(), enabled = !busy, secondary = true)
            }
        }
        item {
            PersonaCard {
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PersonaSectionHeading("启用创作人格", "关闭时保留下面的勾选与模型绑定。", Modifier.weight(1f))
                    Switch(preferences.enabled, onEnabled, enabled = !busy, modifier = Modifier.testTag("persona-global-enabled"),
                        colors = settingsSwitchColors())
                }
                HorizontalDivider(color = palette.border)
                PersonaPreferenceRow("生成梗概", "功能按钮与梗概工具使用的模型。", preferences.summary, !busy, "SUMMARY") { onScope(PersonaPurpose.SUMMARY, it) }
                PersonaPreferenceRow("生成正文", "生文、续写及正文重生成。", preferences.body, !busy, "BODY") { onScope(PersonaPurpose.BODY, it) }
                PersonaPreferenceRow("Agent 聊天", "仅创作讨论；Agent 工具按梗概或正文分别判断。", preferences.agentChat, !busy, "AGENT_CHAT") { onScope(PersonaPurpose.AGENT_CHAT, it) }
                PersonaPreferenceRow("普通聊天", "包含导航栏 AI、章节侧边栏及其重试与继续。", preferences.chat, !busy, "CHAT") { onScope(PersonaPurpose.CHAT, it) }
                PersonaNotice(personaScopeSummary(preferences), Modifier.testTag("persona-scope-summary"))
                Text("设置从下一次请求生效。旧聊天记录仍可能影响后续回答，需要时请开启新会话。", color = palette.secondary, fontSize = 12.sp, lineHeight = 21.sp)
            }
        }
        item {
            PersonaCard {
                PersonaSectionHeading("最终创作人格目标长度", "默认约 1500～3000 汉字。目标用于下次提炼，仍遵守模型上下文上限。")
                PersonaPreferenceRow("不设目标", "由模型结合材料决定长度。", unlimited, !busy, "unlimited") { unlimited = it }
                if (!unlimited) PersonaTextField(target, { target = it.filter(Char::isDigit).take(5) }, "目标汉字数", enabled = !busy)
                PersonaActionButton("保存长度目标", { onTarget(if (unlimited) null else target.toIntOrNull()) }, Modifier.fillMaxWidth().testTag("persona-save-target"),
                    enabled = !busy && (unlimited || target.toIntOrNull()?.let { it in 1..PersonaPreferences.MAX_COMPILE_TARGET_CHARS } == true), secondary = true)
            }
        }
        item { PersonaSectionHeading("已绑定模型", "全局范围共用；可进入档案调整多个模型的绑定。") }
        val bound = models.filter { it.creativePersonaProfileId != null }
        if (bound.isEmpty()) item { PersonaEmptyState("暂无绑定", "在档案总览中选择要使用该人格的写作模型。") }
        items(bound, key = { it.id }) { model ->
            val profile = profiles.firstOrNull { it.id == model.creativePersonaProfileId }
            PersonaCard {
                PersonaSectionHeading(model.displayName, profile?.name ?: "档案缺失，请解除绑定或关闭范围后继续")
                if (profile != null) PersonaTextAction("查看人格与绑定", { onOpenProfile(profile.id) }, Modifier.testTag("persona-bound-model-${model.id}"))
            }
        }
    }
}

@Composable
internal fun PersonaPreferenceRow(title: String, subtitle: String, checked: Boolean, enabled: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    val palette = rememberStyleSettingsPalette()
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChange)
        .testTag("persona-scope-$tag").padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Checkbox(checked, onCheckedChange = null, enabled = enabled)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = palette.title, fontWeight = FontWeight.Medium, fontSize = 15.sp)
            Text(subtitle, color = palette.secondary, fontSize = 12.sp, lineHeight = 20.sp)
        }
    }
}

internal data class PersonaBindingChange(val modelId: Long, val modelName: String, val oldName: String, val newName: String)
internal fun personaBindingChanges(profile: CreativePersonaProfile, models: List<AiModel>, profiles: List<CreativePersonaProfile>, selected: Set<Long>): List<PersonaBindingChange> =
    models.mapNotNull { model ->
        val old = model.creativePersonaProfileId
        val new = when { model.id in selected -> profile.id; old == profile.id -> null; else -> old }
        if (old == new) null else PersonaBindingChange(model.id, model.displayName,
            old?.let { id -> profiles.firstOrNull { it.id == id }?.name ?: "原档案 #$id" } ?: "不使用人格档案",
            new?.let { id -> if (id == profile.id) profile.name else profiles.firstOrNull { it.id == id }?.name ?: "档案 #$id" } ?: "不使用人格档案")
    }

@Composable
internal fun PersonaBindingDialog(profile: CreativePersonaProfile, models: List<AiModel>, profiles: List<CreativePersonaProfile>, busy: Boolean, onDismiss: () -> Unit, onSave: (Set<Long>) -> Unit) {
    var selected by remember(profile.id) { mutableStateOf(models.filter { it.creativePersonaProfileId == profile.id }.map { it.id }.toSet()) }
    // Exact selected IDs and old→new labels are captured for the confirmation, not recomputed after a flow update.
    var confirmation by remember { mutableStateOf<Pair<Set<Long>, List<PersonaBindingChange>>?>(null) }
    val palette = rememberStyleSettingsPalette()
    LaunchedEffect(models, profiles) {
        confirmation?.let { (ids, changes) ->
            if (personaBindingChanges(profile, models, profiles, ids) != changes) confirmation = null
        }
    }
    PersonaDialog("绑定模型", onDismiss, subtitle = profile.name, busy = busy, confirmText = "检查绑定变更", confirmEnabled = models.isNotEmpty(), confirmTag = "persona-check-bindings",
        onConfirm = { confirmation = selected.toSet() to personaBindingChanges(profile, models, profiles, selected) }) {
        PersonaNotice("可多选。保存只调整人格绑定，模型编辑器中的选择会同步更新。")
        if (models.isEmpty()) PersonaEmptyState("尚无已配置模型", "请先到设置 → 模型与供应商添加文本模型。")
        models.forEach { model ->
            val old = model.creativePersonaProfileId
            PersonaPreferenceRow(model.displayName,
                if (old == null) "不使用人格档案 → ${profile.name}" else if (old == profile.id) "当前已绑定此档案"
                else "${profiles.firstOrNull { it.id == old }?.name ?: "原档案 #$old"} → ${profile.name}",
                model.id in selected, !busy, "binding-${model.id}") { checked -> selected = if (checked) selected + model.id else selected - model.id }
        }
    }
    confirmation?.let { (ids, changes) ->
        PersonaDialog("确认模型绑定变更", { confirmation = null }, busy = busy, confirmText = "保存绑定", confirmTag = "persona-confirm-bindings",
            onConfirm = { onSave(ids) }) {
            if (changes.isEmpty()) Text("绑定没有变化。", color = palette.secondary)
            changes.forEach { change -> PersonaSectionHeading(change.modelName, "${change.oldName} → ${change.newName}") }
            PersonaNotice("上述模型的后续请求将按新的绑定及全局范围使用人格。现有聊天记录不会被改写。")
        }
    }
}
