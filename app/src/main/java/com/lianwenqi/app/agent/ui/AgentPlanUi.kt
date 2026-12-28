package com.lianwenqi.app.agent.ui

import com.lianwenqi.app.ui.theme.overlayColor
import androidx.compose.foundation.border
import com.lianwenqi.app.ui.theme.decorativeBorder
import com.lianwenqi.app.ui.theme.uiBorderStroke
import com.lianwenqi.app.ui.components.revealOnIme
import android.view.WindowManager
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.ui.components.CenteredDialog
import com.lianwenqi.app.ui.components.dialogContentTouchShield
import com.lianwenqi.app.agent.data.entity.AgentBranchSource
import com.lianwenqi.app.agent.data.entity.AgentTask
import com.lianwenqi.app.agent.data.entity.AgentTaskStatus
import com.lianwenqi.app.agent.data.entity.AgentWorkMode
import com.lianwenqi.app.agent.execution.AgentExecutionPolicy
import com.lianwenqi.app.agent.model.AgentCapabilityCatalog
import com.lianwenqi.app.agent.model.AgentPlan
import com.lianwenqi.app.agent.model.AgentPlanStep
import com.lianwenqi.app.agent.model.AgentRiskLevel

/** 计划卡片：思考摘要默认折叠，步骤与风险等级清晰展示 */
@Composable
fun AgentPlanCard(
    planView: AgentPlanView,
    task: AgentTask,
    planning: Boolean,
    executing: Boolean,
    hasPendingWrites: Boolean = false,
    branchesAvailable: Boolean = false,
    /** 历史任务：只展示计划书，不提供任何操作按钮 */
    readOnly: Boolean = false,
    planEditing: Boolean = false,
    editingPlan: AgentPlan? = null,
    planEditError: String? = null,
    onPlanChange: (AgentPlan) -> Unit = {},
    onStartPlanEdit: () -> Unit = {},
    onSavePlanEdit: () -> Unit = {},
    onCancelPlanEdit: () -> Unit = {},
    onOpenBranches: () -> Unit = {},
    onRegenerate: () -> Unit,
    onConfirm: () -> Unit,
    onStartExecution: () -> Unit,
    onPauseTask: () -> Unit,
    onResumeTask: () -> Unit,
    onCancelTask: () -> Unit,
    onDeleteTask: () -> Unit
) {
    val plan = planView.plan
    var thinkingExpanded by remember(plan) { mutableStateOf(false) }
    // 与执行过程卡片一致的折叠样式：默认收起，点击头部展开
    var expanded by rememberSaveable(task.id) { mutableStateOf(false) }
    val showContent = expanded || planEditing
    val blockedSteps = plan.steps.filterNot {
        AgentExecutionPolicy.isCapabilityExecutable(it.capabilityKey)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        shape = RoundedCornerShape(12.dp),
        tonalElevation = 2.dp
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    plan.taskTitle.ifBlank { task.title },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    agentTaskStatusLabel(
                        task.status,
                        planning,
                        userEnded = agentTaskEndedByUser(task)
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Icon(
                    if (expanded) Icons.Filled.KeyboardArrowUp
                    else Icons.Filled.KeyboardArrowDown,
                    contentDescription = if (expanded) "收起计划书" else "展开计划书",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (!showContent) {
                Spacer(Modifier.height(4.dp))
                Text(
                    "${plan.steps.size} 个步骤 · 点击展开计划书",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
            // 展开时完整展示整份计划书，由聊天页统一滚动，不做卡片内部滑动
            Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    agentWorkModeLabel(task.workMode),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (task.parentTaskId != null) {
                    Text(
                        " · 分支任务",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.weight(1f))
                if (branchesAvailable && !planEditing) {
                    TextButton(onClick = onOpenBranches) { Text("分支") }
                }
            }
            if (plan.goalSummary.isNotBlank() && !planEditing) {
                Spacer(Modifier.height(4.dp))
                Text(
                    plan.goalSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(8.dp))
            val draft = editingPlan
            if (planEditing && draft != null) {
                StructuredPlanEditor(
                    plan = draft,
                    error = planEditError,
                    onChange = onPlanChange,
                    onSave = onSavePlanEdit,
                    onCancel = onCancelPlanEdit
                )
                return@Column
            }

            if (plan.thinkingSummary.isNotBlank()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { thinkingExpanded = !thinkingExpanded },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("思考摘要", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.weight(1f))
                    Icon(
                        if (thinkingExpanded) Icons.Filled.KeyboardArrowUp
                        else Icons.Filled.KeyboardArrowDown,
                        contentDescription = if (thinkingExpanded) "收起" else "展开"
                    )
                }
                if (thinkingExpanded) {
                    Text(
                        plan.thinkingSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(8.dp))
            }

            if (planView.validation.unknownCapabilities.isNotEmpty()) {
                Text(
                    "包含未登记能力：" + planView.validation.unknownCapabilities.joinToString("、"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            val blockedCapabilities = planView.validation.notYetAvailableCapabilities
                .filterNot { AgentExecutionPolicy.isCapabilityExecutable(it) }
            if (blockedCapabilities.isNotEmpty()) {
                Text(
                    "以下能力当前阶段不可执行：" +
                        blockedCapabilities.joinToString("、") { key ->
                            AgentCapabilityCatalog.find(key)?.displayName ?: key
                        },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (blockedSteps.isNotEmpty()) {
                Text(
                    "存在当前阶段不可执行的步骤：" +
                        blockedSteps.joinToString("、") { it.title },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
                Text(
                    "请先修改计划或重新生成，移除这些步骤后再开始执行。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            AgentPlanSteps(plan)

            Spacer(Modifier.height(10.dp))
            if (planView.confirmed) {
                Text(
                    when {
                        hasPendingWrites -> "存在待确认写入操作；请先批准或拒绝"
                        executing -> "计划已确认，正在执行"
                        task.status == AgentTaskStatus.COMPLETED -> "计划已确认，执行已完成"
                        else -> "计划已确认；开始执行需要单独点击下方按钮"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (hasPendingWrites) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.primary
                )
            }

            Spacer(Modifier.height(4.dp))
            if (!readOnly) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (planning) {
                    TextButton(onClick = onCancelTask) { Text("停止规划") }
                } else {
                    if (planView.confirmed && task.status == AgentTaskStatus.WAITING_CONFIRMATION) {
                        TextButton(
                            onClick = onStartExecution,
                            enabled = !executing && !hasPendingWrites &&
                                !plan.needsClarification && blockedSteps.isEmpty()
                        ) { Text("开始执行") }
                    }
                    if (task.status == AgentTaskStatus.RUNNING) {
                        TextButton(onClick = onPauseTask) { Text("暂停任务") }
                    }
                    if (task.status == AgentTaskStatus.PAUSED) {
                        TextButton(onClick = onResumeTask) { Text("恢复任务") }
                    }
                    TextButton(
                        onClick = onRegenerate,
                        enabled = !executing && !hasPendingWrites
                    ) { Text("重新生成") }
                    TextButton(
                        onClick = onStartPlanEdit,
                        enabled = !executing && !hasPendingWrites && !plan.needsClarification
                    ) { Text("修改计划") }
                    TextButton(
                        onClick = onConfirm,
                        enabled = !executing && !hasPendingWrites &&
                            task.status == AgentTaskStatus.WAITING_CONFIRMATION &&
                            !planView.confirmed && !plan.needsClarification
                    ) { Text("确认计划") }
                    TextButton(
                        onClick = onCancelTask,
                        enabled = !executing && task.status != AgentTaskStatus.CANCELLED
                    ) { Text("取消任务") }
                    TextButton(
                        onClick = onDeleteTask,
                        enabled = !executing && !hasPendingWrites
                    ) { Text("删除任务") }
                }
            }
            }
            }
            }
            // 展开后底部保留收起入口，长计划无需回到顶部
            if (expanded && !planEditing) {
                TextButton(
                    onClick = { expanded = false },
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) { Text("收起计划书") }
            }
        }
    }
}

/** 工作模式展示文案 */
fun agentWorkModeLabel(mode: String): String = when (mode) {
    AgentWorkMode.AUTO -> "自动模式"
    AgentWorkMode.PLAN -> "计划模式"
    else -> mode
}

/** 分支来源展示文案 */
fun agentBranchSourceLabel(source: String): String = when (source) {
    AgentBranchSource.USER_EDIT -> "由提问编辑 / 重新生成创建"
    AgentBranchSource.PLAN_REGENERATE -> "由重新生成计划创建"
    AgentBranchSource.PLAN_EDIT -> "由修改计划创建"
    else -> "根任务"
}

/** 结构化计划编辑器：保持计划卡样式，按标题 / 目标 / 步骤分模块编辑 */
@Composable
private fun StructuredPlanEditor(
    plan: AgentPlan,
    error: String?,
    onChange: (AgentPlan) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = plan.taskTitle,
            onValueChange = { onChange(plan.copy(taskTitle = it)) },
            label = { Text("任务标题") },
            singleLine = true,
            modifier = Modifier.revealOnIme().fillMaxWidth()
        )
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = plan.goalSummary,
            onValueChange = { onChange(plan.copy(goalSummary = it)) },
            label = { Text("目标概括") },
            minLines = 1,
            maxLines = 3,
            modifier = Modifier.revealOnIme().fillMaxWidth()
        )
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = plan.thinkingSummary,
            onValueChange = { onChange(plan.copy(thinkingSummary = it)) },
            label = { Text("思考摘要") },
            minLines = 2,
            maxLines = 4,
            modifier = Modifier.revealOnIme().fillMaxWidth()
        )

        plan.steps.forEachIndexed { index, step ->
            HorizontalDivider(Modifier.padding(vertical = 10.dp))
            PlanStepEditor(
                index = index,
                step = step,
                canDelete = plan.steps.size > 1,
                onChange = { updated ->
                    onChange(
                        plan.copy(
                            steps = plan.steps.toMutableList().also { it[index] = updated }
                        )
                    )
                },
                onDelete = {
                    val remaining = plan.steps
                        .filterIndexed { i, _ -> i != index }
                        .map { item ->
                            item.copy(
                                dependencies = item.dependencies.filter { it != step.stepId }
                            )
                        }
                    onChange(plan.copy(steps = remaining))
                }
            )
        }

        TextButton(
            onClick = {
                onChange(
                    plan.copy(
                        steps = plan.steps + AgentPlanStep(
                            stepId = nextStepId(plan.steps),
                            title = "新步骤",
                            description = "",
                            capabilityKey = AgentCapabilityCatalog.all.firstOrNull()?.key.orEmpty(),
                            expectedOutput = "",
                            dependencies = emptyList(),
                            riskLevel = AgentRiskLevel.LOW
                        )
                    )
                )
            }
        ) { Text("+ 添加步骤") }

        if (error != null) {
            Text(
                error,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
        Text(
            "保存后会创建新的计划分支；当前计划保持不变，保存也不等于确认执行。",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(
                onClick = onSave,
                enabled = plan.taskTitle.isNotBlank() && plan.goalSummary.isNotBlank()
            ) { Text("保存为新分支") }
            TextButton(onClick = onCancel) { Text("取消") }
        }
    }
}

/** 单个计划步骤的结构化编辑 */
@Composable
private fun PlanStepEditor(
    index: Int,
    step: AgentPlanStep,
    canDelete: Boolean,
    onChange: (AgentPlanStep) -> Unit,
    onDelete: () -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "步骤 ${index + 1}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            if (canDelete) {
                TextButton(onClick = onDelete) { Text("删除步骤") }
            }
        }
        OutlinedTextField(
            value = step.title,
            onValueChange = { onChange(step.copy(title = it)) },
            label = { Text("步骤标题") },
            singleLine = true,
            modifier = Modifier.revealOnIme().fillMaxWidth()
        )
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = step.description,
            onValueChange = { onChange(step.copy(description = it)) },
            label = { Text("步骤说明") },
            minLines = 2,
            maxLines = 4,
            modifier = Modifier.revealOnIme().fillMaxWidth()
        )
        Spacer(Modifier.height(6.dp))
        CapabilityPicker(
            currentKey = step.capabilityKey,
            onSelect = { onChange(step.copy(capabilityKey = it)) }
        )
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = step.expectedOutput,
            onValueChange = { onChange(step.copy(expectedOutput = it)) },
            label = { Text("预期产出") },
            singleLine = true,
            modifier = Modifier.revealOnIme().fillMaxWidth()
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "风险等级",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            AgentRiskLevel.selectable.forEach { risk ->
                FilterChip(
                    selected = AgentRiskLevel.normalize(step.riskLevel) == risk,
                    onClick = { onChange(step.copy(riskLevel = risk)) },
                    label = { Text(AgentRiskLevel.label(risk)) }
                )
            }
        }
        if (step.dependencies.isNotEmpty()) {
            Text(
                "依赖：${step.dependencies.joinToString("、")}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** 能力选择：展示中文名称，底层仍保存 capabilityKey */
@Composable
private fun CapabilityPicker(currentKey: String, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val capability = AgentCapabilityCatalog.find(currentKey)
    Box {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                Modifier.weight(1f),
                horizontalAlignment = Alignment.Start
            ) {
                Text(
                    capability?.displayName ?: currentKey.ifBlank { "选择能力" },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (currentKey.isNotBlank()) {
                    Text(
                        currentKey,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Icon(Icons.Filled.ArrowDropDown, contentDescription = "选择能力")
        }
        DropdownMenu(
            containerColor = overlayColor(androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainer),
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier
                .widthIn(min = 260.dp)
                .heightIn(max = 360.dp)
        ) {
            AgentCapabilityCatalog.all.forEach { item ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(item.displayName)
                            Text(
                                item.key,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    onClick = {
                        onSelect(item.key)
                        expanded = false
                    }
                )
            }
        }
    }
}

private fun nextStepId(steps: List<AgentPlanStep>): String {
    val max = steps
        .mapNotNull { it.stepId.removePrefix("step_").toIntOrNull() }
        .maxOrNull() ?: 0
    return "step_%03d".format(max + 1)
}

@Composable
private fun AgentPlanSteps(plan: AgentPlan) {
    plan.steps.forEachIndexed { index, step ->
        HorizontalDivider(Modifier.padding(vertical = 6.dp))
        AgentPlanStepRow(index + 1, step)
    }
    if (plan.steps.any { it.capabilityKey == "GENERATE_CONTENT" }) {
        Text(
            AGENT_GENERATED_CONTENT_NOTICE,
            modifier = Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

internal fun agentPlanCapabilityLabel(key: String): String = when {
    AgentCapabilityCatalog.find(key) == null -> "未登记"
    !AgentExecutionPolicy.isCapabilityExecutable(key) -> "当前阶段不可执行"
    key == "GENERATE_CONTENT" -> "按 AI 工具的写入设置处理"
    key == "WRITE_CHAPTER_CONTENT" -> "覆盖正文前需逐项确认"
    AgentExecutionPolicy.isGenerationCapability(key) -> "仅生成草稿，不自动写入"
    AgentExecutionPolicy.isWriteCapability(key) -> "按写入权限和操作风险处理"
    else -> "只读"
}

@Composable
private fun AgentPlanStepRow(index: Int, step: AgentPlanStep) {
    val capability = AgentCapabilityCatalog.find(step.capabilityKey)
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "$index. ${step.title}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            RiskBadge(step.riskLevel)
        }
        if (step.description.isNotBlank()) {
            Text(
                step.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (step.expectedOutput.isNotBlank()) {
            Text("预期产出：${step.expectedOutput}", style = MaterialTheme.typography.labelSmall)
        }
        Text(
            "能力：" + (capability?.displayName ?: step.capabilityKey) +
                "（" + agentPlanCapabilityLabel(step.capabilityKey) + "）",
            style = MaterialTheme.typography.labelSmall,
            color = if (capability == null) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (step.dependencies.isNotEmpty()) {
            Text(
                "依赖：${step.dependencies.joinToString("、")}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun RiskBadge(risk: String) {
    val color = when (risk) {
        AgentRiskLevel.CRITICAL, AgentRiskLevel.HIGH -> appColors.danger
        AgentRiskLevel.MEDIUM -> appColors.warning
        else -> appColors.success
    }
    Surface(shape = RoundedCornerShape(6.dp), color = color.copy(alpha = 0.12f)) {
        Text(
            AgentRiskLevel.label(risk),
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = color
        )
    }
}

/** 任务分支导航：父分支、同级分支与直接子分支 */
@Composable
fun AgentBranchDialog(
    current: AgentTask,
    parent: AgentTask?,
    siblings: List<AgentTask>,
    children: List<AgentTask>,
    onOpen: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("任务分支") },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                item {
                    Text(
                        current.title.ifBlank { "新任务" },
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        agentWorkModeLabel(current.workMode) + " · " +
                            agentBranchSourceLabel(current.branchSource),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (parent != null) {
                    item { BranchSectionTitle("父分支") }
                    item { BranchRow(parent, onOpen) }
                }
                if (siblings.isNotEmpty()) {
                    item { BranchSectionTitle("同级分支") }
                    items(siblings, key = { it.id }) { task -> BranchRow(task, onOpen) }
                }
                if (children.isNotEmpty()) {
                    item { BranchSectionTitle("子分支") }
                    items(children, key = { it.id }) { task -> BranchRow(task, onOpen) }
                }
                if (parent == null && siblings.isEmpty() && children.isEmpty()) {
                    item {
                        Text(
                            "暂无其他分支。编辑提问、重新生成或修改计划后会创建新分支。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}

@Composable
private fun BranchSectionTitle(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
    )
}

@Composable
private fun BranchRow(task: AgentTask, onOpen: (Long) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                task.userGoal.ifBlank { task.title },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                agentTaskStatusLabel(
                    task.status,
                    false,
                    userEnded = agentTaskEndedByUser(task)
                ) + " · " +
                    agentWorkModeLabel(task.workMode) + " · " +
                    agentBranchSourceLabel(task.branchSource),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        TextButton(onClick = { onOpen(task.id) }) { Text("打开") }
    }
}

/** 当前任务存在分支关系时的入口条 */
@Composable
fun AgentBranchBar(
    current: AgentTask,
    parent: AgentTask?,
    siblingCount: Int,
    childCount: Int,
    onOpen: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        tonalElevation = 1.dp,
        shape = RoundedCornerShape(8.dp)
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                buildString {
                    append("分支 · ")
                    append(agentWorkModeLabel(current.workMode))
                    if (parent != null) append(" · 父：${parent.title}")
                    if (siblingCount > 0) append(" · 同级 $siblingCount")
                    if (childCount > 0) append(" · 子 $childCount")
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onOpen) { Text("查看") }
        }
    }
}

/** Agent 补充信息底部面板：正文可滚动，底部操作区随导航栏和键盘避让。 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun AgentClarificationSheet(
    clarification: AgentClarificationView,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit
) {
    val colors = agentHistoryPalette()
    var input by remember(clarification.id) { mutableStateOf("") }
    var expandedOptionIndex by remember(clarification.id) { mutableStateOf<Int?>(null) }

    // ModalBottomSheet handles IME resizing and navigation-bar insets. Keep the
    // actions outside the scrolling body so long questions cannot push them off screen.
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("agent-clarification-sheet"),
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        sheetMaxWidth = 720.dp,
        shape = RoundedCornerShape(topStart = 15.dp, topEnd = 15.dp),
        containerColor = overlayColor(colors.page),
        tonalElevation = 0.dp,
        dragHandle = null
    ) {
        val sheetView = LocalView.current
        DisposableEffect(sheetView) {
            val window = (sheetView.parent as? DialogWindowProvider)?.window
            val originalMode = window?.attributes?.softInputMode
            // Material 3 1.3.x does not explicitly select a resize mode for its
            // dialog. Request IME insets so its built-in imePadding can avoid it.
            @Suppress("DEPRECATION")
            if (window != null && originalMode != null) {
                window.setSoftInputMode(
                    (originalMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST.inv()) or
                        WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                )
            }
            onDispose {
                if (window != null && originalMode != null) window.setSoftInputMode(originalMode)
            }
        }
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 437.dp)
                .padding(horizontal = 24.dp)
        ) {
            Box(
                Modifier
                    .padding(top = 14.dp, bottom = 10.dp)
                    .align(Alignment.CenterHorizontally)
                    .size(width = 34.dp, height = 5.dp)
                    .clip(CircleShape)
                    .background(colors.line)
            )
            Row(
                Modifier.fillMaxWidth().padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(37.dp).background(colors.soft, RoundedCornerShape(15.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.SmartToy, contentDescription = null, tint = colors.accent, modifier = Modifier.size(19.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "Agent 需要你补充信息",
                        color = colors.ink,
                        fontSize = 16.sp,
                        lineHeight = 23.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        "选择一个回答，或填写补充内容",
                        color = colors.muted,
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "关闭补充信息", tint = colors.muted, modifier = Modifier.size(18.dp))
                }
            }
            HorizontalDivider(color = colors.line)
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Spacer(Modifier.height(14.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = colors.surface,
                    border = uiBorderStroke(1.dp, colors.line)
                ) {
                    Text(
                        clarification.question,
                        modifier = Modifier.padding(14.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.ink
                    )
                }
                if (clarification.options.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "可选回答",
                        color = colors.ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "点选即可提交 · 长按选项可展开完整内容",
                        color = colors.muted,
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )
                    clarification.options.forEachIndexed { index, option ->
                        val expanded = expandedOptionIndex == index
                        val optionShape = RoundedCornerShape(12.dp)
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                                .clip(optionShape)
                                .background(colors.surface)
                                .border(1.dp, if (expanded) colors.accent.copy(alpha = 0.45f) else colors.line.decorativeBorder(), optionShape)
                                .combinedClickable(
                                    role = Role.Button,
                                    onClickLabel = "提交此选项",
                                    onLongClickLabel = "展开完整选项",
                                    onClick = { onSubmit(option) },
                                    onLongClick = {
                                        expandedOptionIndex = if (expanded) null else index
                                    }
                                )
                                .testTag("agent-clarification-option-$index")
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            Text(
                                option,
                                color = colors.ink,
                                fontSize = 14.sp,
                                lineHeight = 21.sp,
                                maxLines = if (expanded) Int.MAX_VALUE else 2,
                                overflow = if (expanded) TextOverflow.Clip else TextOverflow.Ellipsis
                            )
                            if (expanded) {
                                Spacer(Modifier.height(5.dp))
                                Text(
                                    "已展开完整选项",
                                    color = colors.accent,
                                    fontSize = 11.sp,
                                    lineHeight = 16.sp
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.revealOnIme().fillMaxWidth().testTag("agent-clarification-input"),
                    placeholder = { Text("自行输入补充信息") },
                    minLines = 2,
                    maxLines = 5,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = colors.ink,
                        unfocusedTextColor = colors.ink,
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.line,
                        focusedPlaceholderColor = colors.muted,
                        unfocusedPlaceholderColor = colors.muted,
                        focusedContainerColor = colors.surface,
                        unfocusedContainerColor = colors.surface,
                        cursorColor = colors.accent
                    )
                )
                Spacer(Modifier.height(12.dp))
            }
            HorizontalDivider(color = colors.line)
            Row(
                Modifier
                    .fillMaxWidth()
                    .testTag("agent-clarification-actions")
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("agent-clarification-dismiss"),
                    shape = RoundedCornerShape(12.dp),
                    border = uiBorderStroke(1.dp, colors.line),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.muted),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                ) { Text("稍后再说", fontSize = 14.sp) }
                Button(
                    onClick = { onSubmit(input.trim()) },
                    enabled = input.isNotBlank(),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("agent-clarification-submit"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = appColors.onAccent,
                        disabledContainerColor = appColors.accentSoft,
                        disabledContentColor = colors.muted
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                ) { Text("提交并继续", fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

/** 待补充信息卡片：计划生成前只展示这个入口，不展示计划本身 */
@Composable
fun AgentClarificationPendingCard(
    clarification: AgentClarificationView,
    onOpen: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        shape = RoundedCornerShape(12.dp),
        tonalElevation = 2.dp
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(
                "等待你补充信息",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(4.dp))
            Text(
                clarification.question,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis
            )
            TextButton(onClick = onOpen) { Text("回答 Agent 的问题") }
        }
    }
}

/** 任务列表：查看详情、打开任务、删除尚未执行的任务 */
@Composable
fun AgentTaskListDialog(
    tasks: List<AgentTask>,
    currentTaskId: Long?,
    planningTaskId: Long?,
    onOpen: (Long) -> Unit,
    onOpenDetails: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    var pendingDelete by remember { mutableStateOf<AgentTask?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("任务列表") },
        text = {
            if (tasks.isEmpty()) {
                Text("暂无任务", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(tasks, key = { it.id }) { task ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { onOpenDetails(task.id) }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    task.title.ifBlank { "新任务" },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    if (planningTaskId == task.id) {
                                        "规划中…"
                                    } else {
                                        agentTaskRuntimeStatusLabel(task, false)
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (task.id == currentTaskId) {
                                Text(
                                    "当前",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(4.dp))
                            }
                            TextButton(onClick = { onOpen(task.id) }) { Text("打开") }
                            TextButton(onClick = { pendingDelete = task }) { Text("删除") }
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除任务") },
            text = {
                Text(
                    "将删除「${target.title.ifBlank { "新任务" }}」及其任务消息、计划事件。" +
                        "不会删除普通聊天或小说数据。已有执行记录的任务不能删除。"
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete(target.id)
                        pendingDelete = null
                    }
                ) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("取消") }
            }
        )
    }
}

/**
 * 用户主动点「结束」的任务：按「任务完成」展示。
 *
 * 新数据直接写入 [AgentTask.USER_ENDED_REASON]；兼容旧版本：失败后点「结束」会保留
 * 节点的失败原因作为任务错误信息，而普通取消统一写「用户取消」。
 */
fun agentTaskEndedByUser(task: AgentTask?): Boolean {
    if (task == null || task.status != AgentTaskStatus.CANCELLED) return false
    val message = task.errorMessage
    return message == AgentTask.USER_ENDED_REASON ||
        (task.executionAttempt > 0 &&
            message.isNotBlank() &&
            message != "用户取消" &&
            message != "用户取消任务")
}

/** 任务状态展示；PLANNING 且不在当前请求中时提示可能已中断 */
fun agentTaskStatusLabel(
    status: String,
    planning: Boolean,
    userEnded: Boolean = false
): String = when {
    userEnded -> "任务完成"
    status == AgentTaskStatus.CREATED -> "待规划"
    status == AgentTaskStatus.PLANNING -> if (planning) "规划中…" else "规划可能已中断，可重试"
    status == AgentTaskStatus.RUNNING -> "执行中"
    status == AgentTaskStatus.WAITING_CONFIRMATION -> "等待审核计划"
    status == AgentTaskStatus.PAUSED -> "已暂停"
    status == AgentTaskStatus.COMPLETED -> "已完成"
    status == AgentTaskStatus.FAILED -> "失败"
    status == AgentTaskStatus.CANCELLED -> "已取消"
    else -> status
}

/** 计划书库：当前书籍下的全部计划书，可查看、修改或加入参考资料 */
@Composable
fun AgentPlanLibraryDialog(
    plans: List<AgentPlanLibraryItem>,
    notice: String?,
    onDismiss: () -> Unit,
    onClearNotice: () -> Unit,
    onAddReference: (AgentTask) -> Unit,
    onAddReferences: (List<AgentTask>) -> Unit,
    onSave: (AgentTask, AgentPlan) -> Unit
) {
    var detailTaskId by remember { mutableStateOf<Long?>(null) }
    // 多选：选中若干计划书后一次性加入参考资料
    var selectedIds by remember { mutableStateOf(emptySet<Long>()) }
    val detail = plans.firstOrNull { it.task.id == detailTaskId }
    CenteredDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp)
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth()
                .heightIn(max = minOf(maxHeight, 560.dp)).dialogContentTouchShield(),
            shape = RoundedCornerShape(16.dp), color = overlayColor(MaterialTheme.colorScheme.surface), tonalElevation = 6.dp
        ) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (detail == null) "计划书库" else "计划书",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    if (detail != null) {
                        // 查看某份计划后返回计划书库，而不是直接关闭弹窗
                        TextButton(onClick = { detailTaskId = null }) { Text("返回") }
                    }
                    TextButton(onClick = onDismiss) { Text("关闭") }
                }
                if (notice != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            notice,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onClearNotice) { Text("知道了") }
                    }
                }
                when {
                    detail != null -> PlanLibraryDetail(
                        item = detail,
                        errorText = notice,
                        onBack = { detailTaskId = null },
                        onAddReference = { onAddReference(detail.task) },
                        onSave = onSave
                    )

                    plans.isEmpty() -> Text(
                        "当前书籍还没有生成计划书。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )

                    else -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "共 ${plans.size} 份计划书",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = {
                                    selectedIds = if (selectedIds.size == plans.size) {
                                        emptySet()
                                    } else {
                                        plans.map { it.task.id }.toSet()
                                    }
                                }
                            ) {
                                Text(if (selectedIds.size == plans.size) "取消全选" else "全选")
                            }
                        }
                        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                            items(plans, key = { it.task.id }) { item ->
                                PlanLibraryRow(
                                    item = item,
                                    selected = item.task.id in selectedIds,
                                    onToggle = {
                                        selectedIds = if (item.task.id in selectedIds) {
                                            selectedIds - item.task.id
                                        } else {
                                            selectedIds + item.task.id
                                        }
                                    },
                                    onOpen = { detailTaskId = item.task.id }
                                )
                                HorizontalDivider()
                            }
                        }
                        HorizontalDivider()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (selectedIds.isEmpty()) "勾选后可批量加入参考资料"
                                else "已选 ${selectedIds.size} 份",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                enabled = selectedIds.isNotEmpty(),
                                onClick = {
                                    onAddReferences(
                                        plans.filter { it.task.id in selectedIds }.map { it.task }
                                    )
                                    selectedIds = emptySet()
                                }
                            ) {
                                Text("加入参考资料（${selectedIds.size}）")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlanLibraryRow(
    item: AgentPlanLibraryItem,
    selected: Boolean,
    onToggle: () -> Unit,
    onOpen: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = selected, onCheckedChange = { onToggle() })
        Column(
            Modifier
                .weight(1f)
                .clickable(onClick = onOpen)
                .padding(vertical = 2.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.plan.taskTitle.ifBlank { item.task.title },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    agentTaskStatusLabel(
                        item.task.status,
                        false,
                        userEnded = agentTaskEndedByUser(item.task)
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                "${item.plan.steps.size} 个步骤 · ${agentWorkModeLabel(item.task.workMode)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
        TextButton(onClick = onOpen) { Text("查看") }
    }
}

@Composable
private fun PlanLibraryDetail(
    item: AgentPlanLibraryItem,
    errorText: String?,
    onBack: () -> Unit,
    onAddReference: () -> Unit,
    onSave: (AgentTask, AgentPlan) -> Unit
) {
    val editable = !AgentTaskStatus.isTerminal(item.task.status)
    var editing by remember(item.task.id) { mutableStateOf(false) }
    var draft by remember(item.task.id) { mutableStateOf(item.plan) }
    // 保存成功后计划会刷新；与草稿一致时退出编辑
    LaunchedEffect(item.plan) {
        if (editing && item.plan == draft) editing = false
    }
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(max = 440.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Text(
            item.plan.taskTitle.ifBlank { item.task.title },
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            agentTaskStatusLabel(
                item.task.status,
                false,
                userEnded = agentTaskEndedByUser(item.task)
            ) + " · " + agentWorkModeLabel(item.task.workMode),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(6.dp))
        if (editing) {
            StructuredPlanEditor(
                plan = draft,
                error = errorText,
                onChange = { draft = it },
                onSave = { onSave(item.task, draft) },
                onCancel = {
                    draft = item.plan
                    editing = false
                }
            )
        } else {
            if (item.plan.goalSummary.isNotBlank()) {
                Text(
                    item.plan.goalSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
            }
            AgentPlanSteps(item.plan)
            Spacer(Modifier.height(6.dp))
            if (!editable) {
                Text(
                    "任务已结束，计划仅供查看。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TextButton(onClick = onBack) { Text("返回") }
                if (editable) {
                    TextButton(onClick = {
                        draft = item.plan
                        editing = true
                    }) { Text("修改计划") }
                }
                TextButton(onClick = onAddReference) { Text("加入参考资料") }
            }
        }
    }
}
