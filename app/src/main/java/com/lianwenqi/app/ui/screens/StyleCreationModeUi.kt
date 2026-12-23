package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.theme.surfaceElevation
import com.lianwenqi.app.ui.theme.uiBorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.data.style.StyleAnalysisMode
import com.lianwenqi.app.data.style.StyleDistillationTask
import com.lianwenqi.app.data.style.StyleDistillationTaskStage
import com.lianwenqi.app.data.style.StyleDistillationTaskStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StyleCreationModePage(onBack: () -> Unit, onSelect: (StyleAnalysisMode) -> Unit) {
    val palette = rememberStyleSettingsPalette()
    Scaffold(
        containerColor = palette.page,
        topBar = {
            TopAppBar(
                title = { Text("新建文风档案", color = palette.title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = palette.title) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = palette.page)
            )
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("选择创建方式", color = palette.title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text("两种模式共用样本导入、模型选择与档案保存。", color = palette.secondary, fontSize = 12.sp)
            ModeCard(
                title = "文风分析", badge = "快速分析",
                description = "沿用原有逻辑，单次最多分析 12,000 字符；超出时均匀节选样本。适合快速生成风格概览。",
                detail = "一次模型调用 · 原分析逻辑保持不变", onClick = { onSelect(StyleAnalysisMode.ANALYSIS) }
            )
            ModeCard(
                title = "文风蒸馏", badge = "全量分批",
                description = "按约 50,000 字一批处理全部样本。每批成功后更新累计结果，全部完成后生成最终档案。",
                detail = "可离开页面后台运行；失败批次可重试或手动跳过，中途可保存累计文风",
                onClick = { onSelect(StyleAnalysisMode.DISTILLATION) }
            )
        }
    }
}

@Composable
internal fun StyleDistillationTaskCard(task: StyleDistillationTask, onClick: () -> Unit) {
    val palette = rememberStyleSettingsPalette()
    val progress = if (task.totalChars > 0) {
        (task.processedChars.toFloat() / task.totalChars).coerceIn(0f, 1f)
    } else 0f
    val processed = task.processedBatches
    val successful = task.successfulBatches
    val skipped = task.skippedBatches.size
    val remaining = (task.totalBatches - processed).coerceAtLeast(0)
    val stage = if (task.stage == StyleDistillationTaskStage.FINALIZING) "最终整理" else "第 ${minOf(processed + 1, task.totalBatches)} / ${task.totalBatches} 批"
    val status = when (task.status) {
        StyleDistillationTaskStatus.QUEUED -> "后台任务已排队"
        StyleDistillationTaskStatus.RUNNING -> "正在后台蒸馏 · $stage"
        StyleDistillationTaskStatus.PAUSED -> "蒸馏已暂停"
        StyleDistillationTaskStatus.FAILED -> "蒸馏遇到问题"
        StyleDistillationTaskStatus.READY_TO_SAVE -> if (skipped > 0) "含跳过批次，结果待命名保存" else "蒸馏完成，等待命名保存"
        StyleDistillationTaskStatus.SAVING -> "正在保存文风档案"
        StyleDistillationTaskStatus.SAVED -> "已保存为「${task.profileName}」"
    }
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
            .testTag("style-distillation-task-card"),
        shape = RoundedCornerShape(12.dp), color = palette.card,
        border = uiBorderStroke(1.dp, palette.border), shadowElevation = surfaceElevation(2.dp)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("文风蒸馏任务", color = palette.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(status, color = palette.accent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            if (task.status != StyleDistillationTaskStatus.SAVED) {
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                Text("已处理 $processed / ${task.totalBatches} 批 · 成功 $successful · 跳过 $skipped · 剩余 $remaining",
                    color = palette.secondary, fontSize = 11.sp, lineHeight = 16.sp)
                Text("成功 ${task.completedChars} / ${task.totalChars} 字 · 已处理 ${task.processedChars} 字",
                    color = palette.secondary, fontSize = 10.sp, lineHeight = 15.sp)
                task.skippedBatches.takeIf { it.isNotEmpty() }?.let { batches ->
                    Text(
                        "已跳过：" + batches.joinToString("、") { "第 ${it.index} 批（${it.charCount} 字）" },
                        color = palette.secondary, fontSize = 10.sp, lineHeight = 15.sp,
                        maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
                task.error?.takeIf { it.isNotBlank() }?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, fontSize = 11.sp, lineHeight = 16.sp,
                        maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
            if (task.pendingSave != null) {
                Text("正在保存当前文风…", color = palette.accent, fontSize = 11.sp, lineHeight = 17.sp)
            } else if (task.lastSavedProfileId > 0L && task.status != StyleDistillationTaskStatus.SAVED) {
                Text("阶段文风已保存为「${task.lastSavedProfileName}」", color = palette.accent,
                    fontSize = 11.sp, lineHeight = 17.sp)
            }
            task.saveError?.takeIf(String::isNotBlank)?.let {
                Text("保存文风失败：$it", color = MaterialTheme.colorScheme.error, fontSize = 11.sp, lineHeight = 17.sp)
            }
            Text(if (task.status == StyleDistillationTaskStatus.SAVED) "查看结果" else "查看、暂停或继续任务",
                color = palette.accent, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun ModeCard(title: String, badge: String, description: String, detail: String, onClick: () -> Unit) {
    val palette = rememberStyleSettingsPalette()
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(12.dp), color = palette.card,
        border = uiBorderStroke(1.dp, palette.border), shadowElevation = surfaceElevation(2.dp)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                Text(title, color = palette.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Surface(shape = RoundedCornerShape(6.dp), color = palette.tile) {
                    Text(badge, color = palette.accent, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                }
            }
            Text(description, color = palette.secondary, fontSize = 12.sp, lineHeight = 19.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Filled.AutoAwesome, null, tint = palette.accent, modifier = Modifier.size(15.dp))
                Text(detail, color = palette.accent, fontSize = 10.sp, lineHeight = 15.sp)
            }
        }
    }
}
