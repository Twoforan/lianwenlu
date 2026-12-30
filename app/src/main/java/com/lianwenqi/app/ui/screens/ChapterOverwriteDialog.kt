package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.theme.overlayColor
import com.lianwenqi.app.ui.theme.surfaceElevation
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.ui.components.CenteredDialog
import com.lianwenqi.app.ui.components.dialogContentTouchShield

internal enum class ChapterOverwriteTarget { CONTENT, SUMMARY }

/** 侧栏、会话重新生成和 Agent 草稿共用的整章覆盖确认。 */
@Composable
internal fun ChapterOverwriteDialog(
    target: ChapterOverwriteTarget,
    chapterTitle: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    formatContent: Boolean = true
) {
    val colors = bookDetailColors()
    val isSummary = target == ChapterOverwriteTarget.SUMMARY
    val label = if (isSummary) "梗概" else "正文"
    val title = "覆盖本章$label"
    CenteredDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().heightIn(max = maxHeight)
                .testTag("chapter-overwrite-dialog").dialogContentTouchShield(),
            shape = RoundedCornerShape(24.dp),
            color = overlayColor(colors.page),
            contentColor = colors.text,
            border = uiBorderStroke(1.dp, colors.divider),
            shadowElevation = surfaceElevation(18.dp)
        ) {
            Column {
                Row(
                    Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp, top = 14.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        Modifier.size(42.dp).background(appColors.accentSoft, RoundedCornerShape(13.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (isSummary) SummarizeIcon else Icons.Filled.EditNote,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                            tint = colors.accent
                        )
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            title, Modifier.semantics { heading() },
                            fontSize = 18.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold
                        )
                        Text("确认后替换当前$label", color = colors.secondary, fontSize = 11.sp, lineHeight = 17.sp)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, "关闭$title", Modifier.size(20.dp), tint = colors.secondary)
                    }
                }
                HorizontalDivider(color = colors.divider)
                Column(
                    Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = colors.statusBar,
                        border = uiBorderStroke(1.dp, colors.divider)
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("目标章节", color = colors.secondary, fontSize = 11.sp, lineHeight = 17.sp)
                            Text(
                                chapterTitle.ifBlank { "未命名章节" }, color = colors.text,
                                fontSize = 14.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium
                            )
                        }
                    }
                    Text(
                        when {
                            isSummary -> "本章已有梗概，写入后将用这条 AI 回答替换原梗概。"
                            formatContent -> "本章已有正文，写入后将用这条 AI 回答覆盖整章正文，并按当前设置一键排版。"
                            else -> "本章已有正文，写入后将用这份草稿覆盖整章正文，包括手动修改的内容。"
                        },
                        color = colors.text, fontSize = 13.sp, lineHeight = 22.sp
                    )
                }
                HorizontalDivider(color = colors.divider)
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = uiBorderStroke(1.dp, colors.divider),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.text),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp)
                    ) {
                        Text("取消", modifier = Modifier.fillMaxWidth(), fontSize = 14.sp,
                            lineHeight = 20.sp, textAlign = TextAlign.Center)
                    }
                    Button(
                        onClick = onConfirm,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = appColors.onAccent
                        ),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp)
                    ) {
                        Text(
                            when {
                                isSummary -> "覆盖梗概"
                                formatContent -> "覆盖并排版"
                                else -> "覆盖正文"
                            },
                            modifier = Modifier.fillMaxWidth(),
                            fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}
