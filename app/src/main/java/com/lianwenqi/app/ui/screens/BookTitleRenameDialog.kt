package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lianwenqi.app.ui.components.DialogOutsideDismissLayer
import com.lianwenqi.app.ui.components.dialogContentTouchShield

/** 目录与编辑页共用，视觉规格与新增标签弹窗一致；保存和校验仍由调用方处理。 */
@Composable
internal fun BookTitleRenameDialog(
    title: String,
    text: String,
    onTextChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    isVolume: Boolean = false,
    confirmEnabled: Boolean = text.isNotBlank()
) {
    val colors = bookDetailColors()
    val inputLabel = if (isVolume) "分卷标题" else "章节标题"
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        BoxWithConstraints(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars).imePadding().padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            DialogOutsideDismissLayer(onDismiss)
            Surface(
                modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().heightIn(max = maxHeight)
                    .testTag("book-title-rename-dialog").dialogContentTouchShield(),
                color = colors.page,
                contentColor = colors.text,
                shape = RoundedCornerShape(24.dp)
            ) {
                Column {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 16.dp, bottom = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            if (isVolume) Icons.Outlined.FolderOpen else Icons.Outlined.Edit,
                            contentDescription = null,
                            modifier = Modifier.clip(RoundedCornerShape(12.dp))
                                .background(colors.accent.copy(alpha = 0.08f)).padding(10.dp).size(22.dp),
                            tint = colors.accent
                        )
                        Column(Modifier.weight(1f)) {
                            Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, lineHeight = 28.sp)
                            Text(
                                if (isVolume) "为分卷设置新的标题" else "为章节设置新的标题",
                                color = colors.secondary, fontSize = 12.sp, lineHeight = 20.sp
                            )
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Filled.Close, "关闭$title", Modifier.size(20.dp), tint = colors.secondary)
                        }
                    }
                    HorizontalDivider(color = colors.divider)
                    Column(
                        Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedTextField(
                            value = text,
                            onValueChange = onTextChange,
                            modifier = Modifier.fillMaxWidth().testTag("book-title-rename-input")
                                .semantics { contentDescription = inputLabel },
                            placeholder = { Text("输入新的$inputLabel") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = colors.text, unfocusedTextColor = colors.text,
                                focusedBorderColor = colors.accent, unfocusedBorderColor = colors.divider,
                                focusedPlaceholderColor = colors.secondary, unfocusedPlaceholderColor = colors.secondary,
                                focusedContainerColor = colors.page, unfocusedContainerColor = colors.page,
                                cursorColor = colors.accent
                            ),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { if (confirmEnabled) onConfirm() })
                        )
                        Text("修改后将在目录中同步显示。", color = colors.secondary, fontSize = 12.sp, lineHeight = 20.sp)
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
                            border = BorderStroke(1.dp, colors.divider),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.text)
                        ) { Text("取消", fontSize = 14.sp) }
                        Button(
                            onClick = onConfirm,
                            enabled = confirmEnabled,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accent,
                                contentColor = if (colors.page.luminance() < 0.5f) colors.page else Color.White,
                                disabledContainerColor = colors.accent.copy(alpha = 0.1f),
                                disabledContentColor = colors.secondary
                            )
                        ) { Text("确定", fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
        }
    }
}
