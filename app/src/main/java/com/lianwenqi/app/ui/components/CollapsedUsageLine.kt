package com.lianwenqi.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.ai.CacheRateCalculator
import com.lianwenqi.app.ai.CacheRateState
import com.lianwenqi.app.ui.theme.appColors

/** 普通聊天与 Agent 各自判断是否有用量，折叠时按同一口径显示。 */
internal fun formatCollapsedUsage(promptTokens: Int, completionTokens: Int, cachedTokens: Int): List<String> {
    val rate = CacheRateCalculator.of(promptTokens, cachedTokens)
    val hitRate = when (rate.state) {
        CacheRateState.HIT, CacheRateState.ZERO -> "${rate.percent}%"
        CacheRateState.NO_REQUEST, CacheRateState.UNKNOWN -> "未知"
        CacheRateState.INCOMPLETE -> "无法计算"
        CacheRateState.ANOMALY -> "数据异常"
    }
    return listOf(
        "输入 ${if (promptTokens >= 0) promptTokens else "未知"}",
        "输出 $completionTokens",
        "缓存读取 ${if (cachedTokens >= 0) cachedTokens else "未知"}",
        "命中率 $hitRate"
    )
}

/** 窄屏或大字体下按整项换行，避免命中率随正文预览一起被截断。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CollapsedUsageLine(labels: List<String>, showLastRound: Boolean = false) {
    if (labels.isEmpty()) return
    val style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp)
    FlowRow(
        Modifier.fillMaxWidth().padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (showLastRound) Text("末轮", style = style, color = appColors.muted)
        labels.forEachIndexed { index, label ->
            Text(
                label,
                style = style,
                color = if (index == labels.lastIndex) appColors.accent else appColors.muted
            )
        }
    }
}
