package com.lianwenqi.app.agent.novel

import com.lianwenqi.app.agent.data.AgentExecutionNodeRepository
import com.lianwenqi.app.agent.data.AgentTaskRepository
import com.lianwenqi.app.agent.data.agentJson
import com.lianwenqi.app.agent.data.entity.AgentWriteOperation
import com.lianwenqi.app.agent.model.AgentPlanParseResult
import com.lianwenqi.app.agent.planning.AgentPlanParser
import com.lianwenqi.app.agent.rules.AgentPreferenceRule
import com.lianwenqi.app.data.AttachmentStore
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Revalidates frozen rule sources immediately before a split-book write is applied. */
internal class AgentNovelRuleApprovalGuard(
    private val tasks: AgentTaskRepository,
    private val nodes: AgentExecutionNodeRepository,
    private val planParser: AgentPlanParser,
    private val preferenceRules: suspend () -> List<AgentPreferenceRule>,
    private val attachments: AttachmentStore
) {
    suspend fun allows(operation: AgentWriteOperation): Boolean {
        if (!operation.idempotencyKey.startsWith("novel:")) return true
        return try {
            val task = tasks.getTask(operation.taskId) ?: return false
            val plan = (planParser.parse(task.planJson) as? AgentPlanParseResult.Success)?.plan ?: return false
            require(task.sessionId == operation.sessionId) { "拆书操作不属于当前会话" }
            val spec = plan.novelExtraction ?: return false
            require(spec.bookId == operation.bookId) { "拆书目标书籍不一致" }
            require(spec.request.isBlank() && spec.ruleSources.isEmpty()) { "旧版拆书规则来源已停用" }
            val customRequirements = AgentNovelExtractionPlans.normalizeCustomRequirements(spec.customRequirements)
            // Only historical tasks without custom requirements may retain unfrozen write semantics.
            if (spec.rulesVersion == 0) {
                require(customRequirements.isEmpty()) { "本次拆书要求缺少冻结规则，不能审批写入" }
                return true
            }
            require(spec.rulesVersion in 1..AgentNovelExtractionPlans.GLOBAL_RULES_VERSION) { "未知的拆书规则版本" }

            val authorizedPaths = attachments.decode(tasks.lastUserMessage(operation.taskId)?.attachments.orEmpty())
                .filter { it.type == "file" }
                .map { it.path }
                .toSet()
            require(spec.sources.all { it.path in authorizedPaths }) {
                "拆书原文未附加到任务"
            }

            val operationNode = operation.nodeId?.let { nodes.getNode(it) } ?: return false
            require(operationNode.taskId == operation.taskId) { "拆书节点不属于任务" }
            val runPrefix = operationNode.nodeKey.substringBefore(':') + ":"
            val savedRules = nodes.nodesOfTask(operation.taskId).filter { it.nodeKey.startsWith(runPrefix) }.firstNotNullOfOrNull { node ->
                runCatching {
                    val input = agentJson.parseToJsonElement(node.inputJson) as? JsonObject
                        ?: return@runCatching null
                    (input["novelRules"] as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)
                }.getOrNull()
            } ?: return false

            val session = AgentNovelRuleSession(
                spec = spec,
                globalRules = preferenceRules
            )
            session.prepare(
                saved = savedRules,
                allowCompile = false,
                request = { error("Rule compilation is not allowed during write approval") },
                save = { error("Rule snapshots are immutable during write approval") }
            )
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
    }
}
