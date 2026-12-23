package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.theme.overlayColor
import com.lianwenqi.app.ui.theme.surfaceElevation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.ui.components.CenteredDialog
import com.lianwenqi.app.ui.components.dialogContentTouchShield

/** 仅在检测到应用升级后首次启动时显示，由 MainActivity 的可保存状态管理一次性展示。 */
@Composable
internal fun UpdateAnnouncementDialog(onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    CenteredDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp)
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth().heightIn(max = maxHeight)
                .dialogContentTouchShield(),
            shape = RoundedCornerShape(18.dp),
            color = overlayColor(colors.surface),
            contentColor = colors.onSurface,
            tonalElevation = 6.dp,
            shadowElevation = surfaceElevation(18.dp)
        ) {
            Column {
                Text(
                    "更新公告",
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                HorizontalDivider(color = colors.outlineVariant)
                Column(
                    modifier = Modifier.weight(1f, fill = false).fillMaxWidth()
                        .verticalScroll(rememberScrollState()).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AuthorQqContactCard(
                        background = colors.surfaceVariant,
                        foreground = colors.onSurfaceVariant,
                        muted = colors.onSurfaceVariant,
                        accent = colors.primary
                    )
                }
                HorizontalDivider(color = colors.outlineVariant)
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
                    contentPadding = PaddingValues(vertical = 12.dp)
                ) {
                    Text("我知道了")
                }
            }
        }
    }
}
