package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.theme.overlayColor
import com.lianwenqi.app.ui.theme.surfaceElevation
import androidx.compose.foundation.BorderStroke
import com.lianwenqi.app.ui.theme.decorativeBorder
import com.lianwenqi.app.ui.theme.uiBorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.ui.components.CenteredDialogLayout
import com.lianwenqi.app.ui.components.dialogContentTouchShield

/** 分卷压缩的配置与进度共用外壳，标题及操作区固定，正文按可用高度滚动。 */
@Composable
internal fun CompressionTaskDialog(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onDismiss: () -> Unit,
    footer: @Composable ColumnScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = bookDetailColors()
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        CenteredDialogLayout(
            onDismissRequest = onDismiss,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            val compactHeader = maxHeight < 420.dp
            Surface(
                modifier = Modifier.widthIn(max = 500.dp).fillMaxWidth()
                    .heightIn(max = minOf(720.dp, maxHeight)).dialogContentTouchShield(),
                shape = RoundedCornerShape(24.dp),
                color = overlayColor(colors.page),
                contentColor = colors.text,
                border = uiBorderStroke(1.dp, colors.divider),
                shadowElevation = surfaceElevation(18.dp)
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .padding(start = 16.dp, top = 14.dp, end = 6.dp, bottom = 14.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            Modifier.padding(top = 2.dp).size(42.dp).clip(RoundedCornerShape(13.dp))
                                .background(appColors.accentSoft),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp), tint = colors.accent)
                        }
                        Column(
                            Modifier.weight(1f).padding(top = 3.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                title, modifier = Modifier.semantics { heading() },
                                color = colors.text, fontSize = 18.sp, lineHeight = 26.sp,
                                fontWeight = FontWeight.Bold, maxLines = if (compactHeader) 1 else 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!compactHeader) {
                                Text(
                                    subtitle, color = colors.secondary, fontSize = 11.sp, lineHeight = 17.sp,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Filled.Close, "关闭$title", Modifier.size(20.dp), tint = colors.secondary)
                        }
                    }
                    HorizontalDivider(color = colors.divider)
                    Column(
                        modifier = Modifier.weight(1f, fill = false).fillMaxWidth()
                            .verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        content = content
                    )
                    HorizontalDivider(color = colors.divider)
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        content = footer
                    )
                }
            }
        }
    }
}

@Composable
internal fun CompressionTaskSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = bookDetailColors()
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = appColors.accentSoft,
        contentColor = colors.text,
        border = uiBorderStroke(1.dp, colors.divider)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, color = colors.accent, fontSize = 13.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
internal fun CompressionTaskText(text: String, error: Boolean = false) {
    val colors = bookDetailColors()
    Text(
        text,
        color = if (error) MaterialTheme.colorScheme.error else colors.secondary,
        fontSize = 12.sp,
        lineHeight = 20.sp
    )
}

@Composable
internal fun CompressionTaskButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = false,
    destructive: Boolean = false
) {
    val colors = bookDetailColors()
    val shape = RoundedCornerShape(12.dp)
    val padding = PaddingValues(horizontal = 14.dp, vertical = 11.dp)
    if (primary) {
        Button(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier.heightIn(min = 44.dp),
            shape = shape,
            contentPadding = padding,
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.accent,
                contentColor = appColors.onAccent
            )
        ) {
            Text(label, fontSize = 13.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        }
    } else {
        val tint = if (destructive) MaterialTheme.colorScheme.error else colors.secondary
        OutlinedButton(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier.heightIn(min = 44.dp),
            shape = shape,
            contentPadding = padding,
            border = BorderStroke(1.dp, if (destructive) tint.copy(alpha = 0.3f) else colors.divider.decorativeBorder()),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = tint)
        ) {
            Text(label, fontSize = 13.sp, lineHeight = 20.sp, textAlign = TextAlign.Center)
        }
    }
}
