package com.lianwenqi.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal const val AUTHOR_QQ = "1983845064"

/** 联系提示在检查更新弹窗与升级公告中共用；点击号码即复制 QQ。 */
@Composable
internal fun AuthorQqContactCard(
    background: Color,
    foreground: Color,
    muted: Color,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Column(
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(background).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            "如果有什么改进建议和发现ui有未覆盖到的地方，添加作者qq：",
            color = muted,
            fontSize = 11.sp,
            lineHeight = 17.sp
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = { copyAuthorQq(context) },
                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp)
            ) {
                Text(
                    AUTHOR_QQ,
                    color = accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text("，验证答案：炼文炉。", color = foreground, fontSize = 11.sp, lineHeight = 17.sp)
        }
    }
}

private fun copyAuthorQq(context: Context) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("作者 QQ", AUTHOR_QQ))
    Toast.makeText(context, "已复制作者 QQ", Toast.LENGTH_SHORT).show()
}
