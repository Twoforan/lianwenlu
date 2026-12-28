package com.lianwenqi.app.agent.ui

import androidx.compose.foundation.BorderStroke
import com.lianwenqi.app.ui.theme.decorativeBorder
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.agent.data.entity.AgentWritePermissionPolicy

internal const val AGENT_GENERATED_CONTENT_NOTICE =
    "生成正文单独遵循「通用 → AI 工具 → 写入设置」。同时开启自动写入和自动覆盖后，" +
        "即使选择「每次操作都询问」，也会直接替换整章正文，包括手动修改的内容。"

/** Agent 写入授权策略；使用与历史、模型设置一致的弹窗卡片和固定底部操作区。 */
@Composable
fun AgentWritePolicyDialog(
    current: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = agentHistoryPalette()
    AgentHistoryDialog(onDismiss = onDismiss) {
        Row(
            Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(46.dp).background(colors.soft, RoundedCornerShape(15.dp)),
                contentAlignment = Alignment.Center
            ) {
                AgentPermissionIcon(current, iconSize = 26.dp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("写入权限", color = colors.ink, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Text("仅适用于后续的一般写入", color = colors.muted, fontSize = 12.sp, lineHeight = 18.sp)
            }
            IconButton(onClick = onDismiss) {
                Icon(Icons.Filled.Close, "关闭写入权限", Modifier.size(20.dp), tint = colors.muted)
            }
        }
        HorizontalDivider(color = colors.line)

        Column(
            Modifier.weight(1f, fill = false).fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                AGENT_GENERATED_CONTENT_NOTICE,
                color = colors.ink, fontSize = 12.sp, lineHeight = 18.sp,
                modifier = Modifier.padding(horizontal = 2.dp)
            )
            Text(
                "新增偏好规则默认关闭，可直接保存。编辑、删除或启停规则，以及用「写入章节正文」工具覆盖正文，都需逐项确认。",
                color = colors.muted, fontSize = 12.sp, lineHeight = 18.sp,
                modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp)
            )
            AgentWritePermissionOption(
                title = "每次操作都询问",
                level = "低权限",
                description = "每项一般写入都要先经你确认。",
                policy = AgentWritePermissionPolicy.ASK_EVERY_TIME,
                selected = current == AgentWritePermissionPolicy.ASK_EVERY_TIME,
                onClick = { onSelect(AgentWritePermissionPolicy.ASK_EVERY_TIME) }
            )
            AgentWritePermissionOption(
                title = "一般写入批量确认",
                level = "中权限",
                description = "可一次批准多项一般写入，高风险操作仍需逐项确认。",
                policy = AgentWritePermissionPolicy.BATCH_CONFIRM,
                selected = current == AgentWritePermissionPolicy.BATCH_CONFIRM,
                onClick = { onSelect(AgentWritePermissionPolicy.BATCH_CONFIRM) }
            )
            AgentWritePermissionOption(
                title = "一般写入自动执行",
                level = "高权限",
                description = "自动保存梗概、大纲等一般写入，高风险操作仍需逐项确认。",
                policy = AgentWritePermissionPolicy.AUTO_ALLOW_NORMAL,
                selected = current == AgentWritePermissionPolicy.AUTO_ALLOW_NORMAL,
                onClick = { onSelect(AgentWritePermissionPolicy.AUTO_ALLOW_NORMAL) }
            )
        }

        HorizontalDivider(color = colors.line)
        AgentHistoryAction(
            label = "完成",
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            primary = true
        )
    }
}

@Composable
private fun AgentWritePermissionOption(
    title: String,
    level: String,
    description: String,
    policy: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = agentHistoryPalette()
    val shape = RoundedCornerShape(14.dp)
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().semantics { this.selected = selected },
        shape = shape,
        color = if (selected) colors.soft else colors.surface,
        border = BorderStroke(1.dp, if (selected) colors.accent.copy(alpha = 0.45f) else colors.line.decorativeBorder())
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            Box(
                Modifier.size(40.dp).background(colors.soft, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                AgentPermissionIcon(policy, iconSize = 23.dp)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(title, color = colors.ink, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        level,
                        Modifier.background(colors.surface, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 3.dp),
                        color = colors.accent, fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Medium
                    )
                }
                Text(description, color = colors.muted, fontSize = 11.sp, lineHeight = 16.sp)
            }
            if (selected) {
                Icon(Icons.Filled.Check, "当前选中", Modifier.size(19.dp), tint = colors.accent)
            }
        }
    }
}
