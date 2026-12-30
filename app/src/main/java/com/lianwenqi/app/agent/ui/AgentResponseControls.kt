package com.lianwenqi.app.agent.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.lianwenqi.app.ui.theme.appColors

/** 输入区上方的紧凑任务操作，运行与暂停使用同一尺寸和图标文字结构。 */
@Composable
internal fun AgentResponseControls(
    paused: Boolean,
    onStop: () -> Unit,
    onContinue: () -> Unit,
    onEnd: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (paused) {
            AgentResponseAction(
                text = "继续", icon = Icons.Filled.PlayArrow,
                background = appColors.success.copy(alpha = 0.12f), foreground = appColors.success,
                tag = "agent_continue_task", onClick = onContinue
            )
            AgentResponseAction(
                text = "结束任务", icon = Icons.Filled.Stop,
                background = MaterialTheme.colorScheme.errorContainer,
                foreground = MaterialTheme.colorScheme.onErrorContainer,
                tag = "agent_end_paused_task", onClick = onEnd
            )
        } else {
            AgentResponseAction(
                text = "停止响应", icon = Icons.Filled.Stop,
                background = MaterialTheme.colorScheme.errorContainer,
                foreground = MaterialTheme.colorScheme.onErrorContainer,
                tag = "agent_stop_response", onClick = onStop
            )
        }
    }
}

@Composable
private fun AgentResponseAction(
    text: String,
    icon: ImageVector,
    background: Color,
    foreground: Color,
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(8.dp), color = background,
        modifier = Modifier.testTag(tag).clickable(role = Role.Button, onClick = onClick)
    ) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp), tint = foreground)
            Spacer(Modifier.width(4.dp))
            Text(text, style = MaterialTheme.typography.labelSmall, color = foreground, maxLines = 1)
        }
    }
}
