package com.lianwenqi.app.ui.components

import com.lianwenqi.app.ui.theme.overlayColor
import com.lianwenqi.app.ui.theme.surfaceElevation
import com.lianwenqi.app.ui.theme.uiBorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.R

/**
 * 统一的删除确认弹窗。
 *
 * @param type 删除对象类型，如「模型」「供应商」「API 秘钥」「章节」
 * @param name 删除对象名称，会以加粗形式显示在「确定删除 xxx 吗？」中
 * @param note 第二行说明，默认「删除后不可恢复。」
 */
@Composable
fun DeleteConfirmDialog(
    type: String,
    name: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    note: String = "删除后不可恢复。",
    noteColor: Color = appColors.muted,
    confirmLabel: String = "删除",
    confirmEnabled: Boolean = true
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        CenteredDialogLayout(
            onDismissRequest = onDismiss,
            modifier = Modifier.background(Color.Black.copy(alpha = 0.32f))
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .heightIn(max = maxHeight)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { },
                shape = RoundedCornerShape(24.dp),
                color = overlayColor(appColors.surface),
                border = uiBorderStroke(1.dp, appColors.divider),
                shadowElevation = surfaceElevation(10.dp)
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 19.dp, end = 19.dp, top = 24.dp, bottom = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Column(
                        Modifier.weight(1f, fill = false).fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // 删除图标
                        Box(
                            Modifier
                                .size(54.dp)
                                .background(appColors.danger.copy(alpha = 0.12f), RoundedCornerShape(18.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_delete_box),
                                contentDescription = null,
                                modifier = Modifier.size(width = 26.dp, height = 23.dp),
                                tint = appColors.danger
                            )
                        }
                        Spacer(Modifier.height(16.dp))

                        // 标题
                        Text(
                            "删除$type",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.text,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(12.dp))

                        // 描述：确定删除 xxx 吗？
                        Text(
                            buildAnnotatedString {
                                append("确定删除 ")
                                withStyle(
                                    SpanStyle(
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.text
                                    )
                                ) { append(name) }
                                append(" 吗？")
                            },
                            fontSize = 12.sp,
                            lineHeight = 20.sp,
                            color = appColors.muted,
                            textAlign = TextAlign.Center
                        )
                        if (note.isNotBlank()) {
                            Text(
                                note,
                                fontSize = 12.sp,
                                lineHeight = 20.sp,
                                color = noteColor,
                                textAlign = TextAlign.Center
                            )
                        }
                        Spacer(Modifier.height(15.dp))

                        // 警告提示
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .background(appColors.warning.copy(alpha = 0.12f), RoundedCornerShape(11.dp))
                                .border(1.dp, appColors.warning.copy(alpha = 0.12f), RoundedCornerShape(11.dp))
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_warning_triangle),
                                contentDescription = null,
                                modifier = Modifier.size(width = 14.dp, height = 12.dp),
                                tint = appColors.warning
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "此操作不可撤销，请谨慎操作",
                                fontSize = 11.sp,
                                color = appColors.warning
                            )
                        }
                        Spacer(Modifier.height(24.dp))
                    }

                    // 底部按钮
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp),
                            shape = RoundedCornerShape(13.dp),
                            border = uiBorderStroke(1.dp, appColors.divider),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.muted)
                        ) {
                            Text("取消", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        Box(
                            Modifier
                                .weight(1f)
                                .height(44.dp)
                                .background(
                                    appColors.danger,
                                    RoundedCornerShape(13.dp)
                                )
                                .clickable(enabled = confirmEnabled) { onConfirm() },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                confirmLabel,
                                color = appColors.onAccent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}
