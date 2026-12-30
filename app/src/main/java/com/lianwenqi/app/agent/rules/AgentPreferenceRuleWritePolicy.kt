package com.lianwenqi.app.agent.rules

import com.lianwenqi.app.agent.data.entity.AgentWriteOperationType
import com.lianwenqi.app.agent.data.entity.AgentWriteRiskLevel
import com.lianwenqi.app.agent.data.entity.AgentWriteTargetType

/** 风险由本地操作类型决定，模型不能把启用或修改规则声明为低风险。 */
object AgentPreferenceRuleWritePolicy {
    val operationTypes: Set<String> = setOf(
        AgentWriteOperationType.CREATE_PREFERENCE_RULE,
        AgentWriteOperationType.UPDATE_PREFERENCE_RULE,
        AgentWriteOperationType.DELETE_PREFERENCE_RULE,
        AgentWriteOperationType.SET_PREFERENCE_RULE_ENABLED
    )

    fun riskFor(operationType: String): String {
        require(operationType in operationTypes) { "不支持的规则操作：$operationType" }
        return if (operationType == AgentWriteOperationType.CREATE_PREFERENCE_RULE) {
            AgentWriteRiskLevel.LOW_RISK_WRITE
        } else {
            AgentWriteRiskLevel.HIGH_RISK_WRITE
        }
    }

    fun validate(operationType: String, targetType: String, riskLevel: String, reversible: Boolean) {
        if (operationType in operationTypes) {
            require(targetType == AgentWriteTargetType.PREFERENCE_RULE) { "规则操作目标类型不正确" }
            require(riskLevel == riskFor(operationType)) { "规则操作风险等级不正确" }
            // 撤销新增会删除规则，撤销修改会再次改变行为，均必须走新的高风险确认。
            require(!reversible) { "规则变更必须通过新的确认操作修改，不支持直接撤销" }
        } else {
            require(riskLevel != AgentWriteRiskLevel.LOW_RISK_WRITE) { "该操作不允许使用低风险权限" }
            require(targetType != AgentWriteTargetType.PREFERENCE_RULE) { "规则操作类型不正确" }
        }
    }
}
