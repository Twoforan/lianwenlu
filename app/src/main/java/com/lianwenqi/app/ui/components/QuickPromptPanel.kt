package com.lianwenqi.app.ui.components

import com.lianwenqi.app.ui.theme.uiBorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.R
import com.lianwenqi.app.agent.ui.agentHistoryPalette
import com.lianwenqi.app.data.entity.Prompt

/** Agent、AI 聊天和章节侧边 AI 共用的快捷提示词面板；仅列表滚动，保留收起入口。 */
@Composable
internal fun QuickPromptPanel(
    prompts: List<Prompt>,
    onSelect: (Prompt) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    maxHeight: Dp = 260.dp
) {
    val colors = agentHistoryPalette()
    Surface(
        modifier = modifier.fillMaxWidth().heightIn(max = maxHeight).testTag("quick-prompt-panel"),
        shape = RoundedCornerShape(18.dp),
        color = colors.page,
        border = uiBorderStroke(1.dp, colors.line)
    ) {
        Column {
            Surface(color = colors.surface) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        Modifier.size(36.dp).background(colors.soft, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_chat_shortcut), null,
                            Modifier.size(19.dp), tint = colors.accent
                        )
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            "快捷提示词", color = colors.ink, fontSize = 16.sp,
                            lineHeight = 22.sp, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "共 ${prompts.size} 条 · 点选填入输入框", color = colors.muted,
                            fontSize = 11.sp, lineHeight = 16.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Filled.Close, "收起快捷提示词", Modifier.size(18.dp), tint = colors.muted)
                    }
                }
            }
            HorizontalDivider(color = colors.line)
            LazyColumn(
                Modifier.weight(1f, fill = false).fillMaxWidth().testTag("quick-prompt-list"),
                contentPadding = PaddingValues(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (prompts.isEmpty()) {
                    item(key = "empty") { QuickPromptEmptyState() }
                }
                items(prompts, key = { it.id }) { prompt ->
                    QuickPromptCard(prompt = prompt, onClick = { onSelect(prompt) })
                }
            }
        }
    }
}

@Composable
private fun QuickPromptCard(prompt: Prompt, onClick: () -> Unit) {
    val colors = agentHistoryPalette()
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().semantics { role = Role.Button },
        shape = RoundedCornerShape(13.dp),
        color = colors.surface,
        border = uiBorderStroke(1.dp, colors.line)
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 76.dp).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    prompt.title.ifBlank { "未命名提示词" }, color = colors.ink,
                    fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                Text(
                    prompt.content.ifBlank { "暂无提示词内容" }, color = colors.muted,
                    fontSize = 12.sp, lineHeight = 18.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                Modifier.size(30.dp).background(colors.soft, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Add, null, Modifier.size(17.dp), tint = colors.accent)
            }
        }
    }
}

@Composable
private fun QuickPromptEmptyState() {
    val colors = agentHistoryPalette()
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text("暂无快捷提示词", color = colors.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "在「设置 → 提示词库」添加快捷提示词后，即可在这里使用。",
            color = colors.muted, fontSize = 12.sp, lineHeight = 18.sp,
            textAlign = TextAlign.Center
        )
    }
}
