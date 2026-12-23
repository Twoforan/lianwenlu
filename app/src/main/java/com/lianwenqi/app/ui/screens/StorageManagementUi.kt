package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.theme.overlayColor
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.data.storage.StorageCategory
import com.lianwenqi.app.data.storage.StorageCategoryUsage

/** Stateless presentation: tests never touch the user's database, models or saved resources. */
@Composable
internal fun StorageManagementPage(
    state: StorageManagementState,
    nightMode: Boolean,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onRequestAction: (StorageAction) -> Unit,
    onConfirm: () -> Unit,
    onDismissConfirmation: () -> Unit
) {
    val palette = memorySettingsPalette(nightMode)
    MemorySettingsPage("存储管理", palette, onBack) {
        MemorySettingsCard(palette) {
            StorageTitle("应用数据文件占用", palette)
            Text(
                state.snapshot?.let { formatStorageBytes(it.totalPhysicalBytes) } ?: "尚未读取",
                color = palette.accent, fontSize = 26.sp, lineHeight = 34.sp,
                fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag("storage_total")
            )
            OutlinedButton(
                onClick = onRefresh, enabled = !state.busy && state.confirmation == null,
                modifier = Modifier.fillMaxWidth().testTag("storage_refresh"),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent)
            ) { Text("刷新", fontSize = 12.sp) }
            StorageBody("仅扫描本机，不会联网，也不会自动清理。", palette)
            MemoryDivider(palette)
            StorageLabelValue("其中：主数据库实际占用", state.snapshot?.let { formatStorageBytes(it.databasePhysicalBytes) } ?: "尚未读取", palette)
            StorageBody("统计应用私有目录中的数据文件，不含应用安装本体；系统设置的数值可能不同。", palette)
            StorageBody("下方内容估算用于了解分类，不与数据文件占用重复相加。", palette)
        }

        state.busyMessage?.let { message ->
            Column(Modifier.fillMaxWidth().testTag("storage_busy"), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = palette.accent, trackColor = palette.accentSoft)
                StorageBody(message, palette)
            }
        }

        val warnings = (listOfNotNull(state.warning) + state.snapshot?.warnings.orEmpty() + state.previewWarnings).distinct()
        if (warnings.isNotEmpty()) {
            MemorySettingsCard(palette) {
                StorageTitle("请注意", palette)
                warnings.forEach { Text(it, color = palette.accent, fontSize = 11.sp, lineHeight = 17.sp, modifier = Modifier.testTag("storage_warning")) }
            }
        }
        state.outcome?.let { outcome ->
            MemorySettingsCard(palette) {
                StorageTitle(if (outcome.result.failedCount > 0 || outcome.result.warnings.isNotEmpty()) "操作已结束，请查看提示" else "操作完成", palette)
                Text(storageOutcomeText(outcome), color = palette.title, fontSize = 12.sp, lineHeight = 19.sp,
                    modifier = Modifier.testTag("storage_outcome"))
                if (outcome.result.failedCount > 0) StorageBody("${outcome.result.failedCount} 项未完成，可稍后重试。", palette)
                outcome.result.warnings.distinct().forEach { StorageBody(it, palette) }
            }
        }

        MemorySectionTitle("分类占用", "创作数据与聊天记录仅展示，不提供删除。", palette)
        MemorySettingsCard(palette) {
            StorageCategory.entries.forEachIndexed { index, category ->
                if (index > 0) MemoryDivider(palette)
                StorageCategoryRow(category, state.snapshot?.categories?.firstOrNull { it.category == category }, palette)
            }
        }

        MemorySectionTitle("按需清理", "先查看预计大小并确认；完成后会重新扫描。", palette)
        StorageCleanupCard(
            action = StorageAction.TEMPORARY,
            description = "确认后即可清理临时文件、导出/分享副本、更新残片和已安装版本的旧安装包，无需等待保留天数。",
            state = state, palette = palette, onRequestAction = onRequestAction
        )
        StorageCleanupCard(
            action = StorageAction.ATTACHMENTS,
            description = "仅清理无引用且超过 24 小时的附件。使用中的附件、背景、字体等个性化资源会保留。",
            state = state, palette = palette, onRequestAction = onRequestAction
        )
        StorageCleanupCard(
            action = StorageAction.MODELS,
            description = "移除后会关闭本地工具；下次使用需重新下载模型。此操作不会开始下载。",
            state = state, palette = palette, onRequestAction = onRequestAction
        )
        StorageCleanupCard(
            action = StorageAction.INDEX,
            description = "清理用于检索的索引，书籍正文不变。索引属于数据库内容，文件可能不会立即缩小。",
            state = state, palette = palette, onRequestAction = onRequestAction
        )
        MemorySettingsCard(palette) {
            StorageTitle("重建检索索引", palette)
            StorageBody("按当前设置重新处理全部书籍。API 模式会联网并可能产生费用；本地模式需模型已就绪，不会自动下载。", palette)
            StorageBody("离开此页会取消尚未完成的重建，已完成的部分会保留。", palette)
            StorageActionButton(StorageAction.REBUILD, state.canRequest(StorageAction.REBUILD), palette, onRequestAction)
        }
    }
    state.confirmation?.let { confirmation ->
        StorageConfirmationDialog(confirmation, palette, onConfirm, onDismissConfirmation)
    }
}

@Composable
private fun StorageCategoryRow(category: StorageCategory, usage: StorageCategoryUsage?, palette: MemorySettingsPalette) {
    Column(Modifier.fillMaxWidth().testTag("storage_category_${category.name}"), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(category.displayName, color = palette.title, fontSize = 13.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium)
        StorageLabelValue("文件占用", formatStorageBytes(usage?.physicalBytes), palette)
        StorageLabelValue("内容估算", formatStorageBytes(usage?.logicalBytes), palette)
        StorageBody(when (category) {
            StorageCategory.CREATION_DATA -> "书籍、正文、大纲等创作内容，仅展示。"
            StorageCategory.CHAT_AND_EXECUTION_HISTORY -> "聊天与任务记录，仅展示。"
            StorageCategory.ATTACHMENTS_AND_PERSONAL_RESOURCES -> "附件与个性化资源；有效资源会保留。"
            StorageCategory.TEMPORARY_FILES -> "临时处理、缓存与应用内下载的更新安装包；可清理大小以确认前的预估为准。"
            StorageCategory.LOCAL_MODELS_AND_RETRIEVAL_INDEXES -> "本地模型文件，以及数据库内的检索索引。"
            StorageCategory.OTHER -> "其余应用数据，仅展示。"
        }, palette)
    }
}

@Composable
private fun StorageCleanupCard(
    action: StorageAction,
    description: String,
    state: StorageManagementState,
    palette: MemorySettingsPalette,
    onRequestAction: (StorageAction) -> Unit
) {
    MemorySettingsCard(palette) {
        StorageTitle(action.label, palette)
        StorageBody(description, palette)
        val preview = state.previews[action]
        Text(
            when {
                preview == null -> if (state.busy) "正在读取可清理内容…" else "暂无法预估，请刷新后重试。"
                preview.candidateCount == 0 || preview.candidateBytes == 0L -> "暂无可清理内容"
                action == StorageAction.INDEX -> "可清理 ${preview.candidateCount} 项 · 内容估算 ${formatStorageBytes(preview.candidateBytes)}"
                else -> "可清理 ${preview.candidateCount} 项 · 预计 ${formatStorageBytes(preview.candidateBytes)}"
            },
            color = palette.accent, fontSize = 11.sp, lineHeight = 17.sp,
            modifier = Modifier.testTag("storage_preview_${action.name}")
        )
        StorageActionButton(action, state.canRequest(action), palette, onRequestAction)
    }
}

@Composable
private fun StorageActionButton(action: StorageAction, enabled: Boolean, palette: MemorySettingsPalette, onRequest: (StorageAction) -> Unit) {
    OutlinedButton(
        onClick = { onRequest(action) }, enabled = enabled,
        modifier = Modifier.fillMaxWidth().testTag("storage_action_${action.name}"),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent)
    ) { Text(action.buttonLabel, fontSize = 12.sp, lineHeight = 18.sp, modifier = Modifier.padding(vertical = 2.dp)) }
}

@Composable
internal fun StorageConfirmationDialog(
    confirmation: StorageConfirmation,
    palette: MemorySettingsPalette,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val action = confirmation.action
    val preview = confirmation.preview
    val title = if (action == StorageAction.REBUILD && confirmation.finalRebuildConfirmation) "确认开始重建？" else "${action.buttonLabel}？"
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = overlayColor(palette.card),
        title = { Text(title, color = palette.title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (preview != null) {
                    Text(
                        if (action == StorageAction.INDEX) "将清理约 ${preview.candidateCount} 项索引，内容估算 ${formatStorageBytes(preview.candidateBytes)}。" else
                            "预计清理 ${preview.candidateCount} 项，约 ${formatStorageBytes(preview.candidateBytes)}。实际释放以完成结果为准。",
                        color = palette.title, fontSize = 12.sp, lineHeight = 19.sp,
                        modifier = Modifier.testTag("storage_confirmation_size")
                    )
                }
                StorageBody(when (action) {
                    StorageAction.TEMPORARY -> "将清理临时文件及当前或更早已安装版本的更新包。尚未安装的新版本和正在使用的文件会保留，不影响已安装应用、书籍与聊天记录。"
                    StorageAction.ATTACHMENTS -> "仅移除已无引用的附件。使用中的附件、背景与字体会保留。"
                    StorageAction.MODELS -> "将关闭本地工具并移除模型。以后再次使用需要重新下载；现在不会自动下载。"
                    StorageAction.INDEX -> "书籍正文不变。数据库文件不一定立即变小；以后重建时，API 模式可能联网并产生费用。"
                    StorageAction.REBUILD -> if (confirmation.finalRebuildConfirmation) {
                        "即将按当前配置重建全部书籍索引。API 模式会联网并可能产生费用；本地模式须已有可用模型。是否继续？"
                    } else {
                        "将按当前设置重建全部书籍索引，正文不变。API 模式会联网并可能产生费用；本地模式需模型就绪，不会自动下载。"
                    }
                }, palette)
                preview?.warnings?.forEach { StorageBody(it, palette) }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.testTag("storage_confirm")) {
                Text(if (action == StorageAction.REBUILD && !confirmation.finalRebuildConfirmation) "继续" else "确认${if (action == StorageAction.REBUILD) "重建" else "清理"}", color = palette.accent)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = palette.muted) } }
    )
}

@Composable
private fun StorageTitle(text: String, palette: MemorySettingsPalette) {
    Text(text, color = palette.title, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.semantics { heading() })
}

@Composable
private fun StorageBody(text: String, palette: MemorySettingsPalette) {
    Text(text, color = palette.muted, fontSize = 11.sp, lineHeight = 17.sp)
}

@Composable
private fun StorageLabelValue(label: String, value: String, palette: MemorySettingsPalette) {
    // Two lines remain readable on narrow screens and at large font scales.
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, color = palette.muted, fontSize = 10.sp, lineHeight = 15.sp)
        Text(value, color = palette.title, fontSize = 12.sp, lineHeight = 18.sp)
    }
}
