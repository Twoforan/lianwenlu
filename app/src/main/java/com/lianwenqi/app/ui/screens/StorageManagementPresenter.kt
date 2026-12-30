package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.data.storage.StorageCategory
import com.lianwenqi.app.data.storage.StorageCleanupResult
import com.lianwenqi.app.data.storage.StorageSnapshot
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal enum class StorageAction(val label: String, val buttonLabel: String) {
    TEMPORARY("临时文件", "清理临时文件"),
    ATTACHMENTS("无引用附件", "清理无引用附件"),
    MODELS("本地模型", "移除本地模型"),
    INDEX("检索索引", "清理检索索引"),
    REBUILD("检索索引", "重建检索索引")
}

/** Read-only previews and explicit mutations are separate so entry/refresh can never delete data. */
internal interface StorageManagementOperations {
    suspend fun scan(): StorageSnapshot
    suspend fun preview(action: StorageAction): StorageCleanupResult
    suspend fun execute(action: StorageAction, onProgress: (String) -> Unit): StorageCleanupResult
}

internal data class StorageConfirmation(
    val action: StorageAction,
    val preview: StorageCleanupResult? = null,
    val finalRebuildConfirmation: Boolean = false
)

internal data class StorageOperationOutcome(val action: StorageAction, val result: StorageCleanupResult)

internal data class StorageManagementState(
    val snapshot: StorageSnapshot? = null,
    val previews: Map<StorageAction, StorageCleanupResult> = emptyMap(),
    val busyMessage: String? = null,
    val confirmation: StorageConfirmation? = null,
    val outcome: StorageOperationOutcome? = null,
    val warning: String? = null,
    val previewWarnings: List<String> = emptyList()
) {
    val busy: Boolean get() = busyMessage != null

    fun canRequest(action: StorageAction): Boolean {
        if (busy || confirmation != null || snapshot == null) return false
        if (action == StorageAction.REBUILD) {
            // A cleared index is rebuildable. Only a known empty manuscript disables rebuilding.
            val creation = snapshot.categories.firstOrNull { it.category == StorageCategory.CREATION_DATA }
            return creation?.logicalBytes != 0L
        }
        return previews[action]?.let { it.isPreview && it.candidateCount > 0 && it.candidateBytes > 0 && it.failedCount == 0 } == true
    }
}

/** Pure presentation controller; no Context, Android lifecycle, network or filesystem dependency. */
internal class StorageManagementPresenter(
    private val operations: StorageManagementOperations,
    private val scope: CoroutineScope
) {
    private val mutableState = MutableStateFlow(StorageManagementState())
    val state = mutableState.asStateFlow()

    init { refresh() }

    fun refresh() {
        if (state.value.busy || state.value.confirmation != null) return
        mutableState.update { it.copy(busyMessage = "正在扫描存储…", warning = null) }
        scope.launch {
            try {
                scanAndPreview()
            } finally {
                mutableState.update { it.copy(busyMessage = null) }
            }
        }
    }

    fun request(action: StorageAction) {
        if (!state.value.canRequest(action)) return
        mutableState.update { it.copy(confirmation = StorageConfirmation(action, it.previews[action])) }
    }

    fun dismissConfirmation() {
        if (!state.value.busy) mutableState.update { it.copy(confirmation = null) }
    }

    fun confirm() {
        if (state.value.busy) return
        val confirmation = state.value.confirmation ?: return
        if (confirmation.action == StorageAction.REBUILD && !confirmation.finalRebuildConfirmation) {
            mutableState.update { it.copy(confirmation = confirmation.copy(finalRebuildConfirmation = true)) }
            return
        }
        val action = confirmation.action
        // Set busy before launching: repeated taps cannot enqueue another mutation.
        mutableState.update {
            it.copy(confirmation = null, busyMessage = "正在${action.buttonLabel}…", outcome = null, warning = null)
        }
        scope.launch {
            try {
                val operationWarning = try {
                    val result = operations.execute(action) { progress ->
                        mutableState.update { it.copy(busyMessage = progress.ifBlank { "正在${action.buttonLabel}…" }) }
                    }
                    mutableState.update { it.copy(outcome = StorageOperationOutcome(action, result)) }
                    null
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    if (action == StorageAction.REBUILD) {
                        "重建未完成。请确认长期记忆中的工具配置、模型是否就绪，或稍后重试。部分章节可能已处理。"
                    } else {
                        "操作未完成，可能已有部分项目处理。请查看刷新后的占用。"
                    }
                }
                // Even a partial failure may have changed files. Do not rescan a cancelled page.
                mutableState.update { it.copy(busyMessage = "正在重新扫描存储…") }
                scanAndPreview()
                if (operationWarning != null) mutableState.update {
                    it.copy(warning = listOfNotNull(operationWarning, it.warning).joinToString("\n"))
                }
            } finally {
                mutableState.update { it.copy(busyMessage = null) }
            }
        }
    }

    private suspend fun scanAndPreview() {
        val fresh = try {
            operations.scan()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            mutableState.update {
                it.copy(previews = emptyMap(), warning = if (it.snapshot == null) {
                    "暂时无法读取存储占用，请稍后刷新。"
                } else {
                    "本次扫描未完成，仍显示上次结果。请稍后刷新。"
                })
            }
            return
        }
        val previews = mutableMapOf<StorageAction, StorageCleanupResult>()
        val warnings = mutableListOf<String>()
        StorageAction.entries.filter { it != StorageAction.REBUILD }.forEach { action ->
            try {
                val preview = operations.preview(action)
                previews[action] = preview
                warnings += preview.warnings
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                warnings += "${action.label}暂时无法预估，本次不可清理。"
            }
        }
        mutableState.update {
            it.copy(
                snapshot = mergeStorageSnapshot(it.snapshot, fresh), previews = previews,
                previewWarnings = warnings.distinct(),
                warning = if (fresh.warnings.isEmpty()) null else "部分占用未能更新；已知数据保留上次结果，未知项显示为暂不可用。"
            )
        }
    }
}

internal fun mergeStorageSnapshot(previous: StorageSnapshot?, fresh: StorageSnapshot): StorageSnapshot {
    if (previous == null) return fresh
    return fresh.copy(
        totalPhysicalBytes = fresh.totalPhysicalBytes ?: previous.totalPhysicalBytes,
        databasePhysicalBytes = fresh.databasePhysicalBytes ?: previous.databasePhysicalBytes,
        categories = fresh.categories.map { usage ->
            val old = previous.categories.firstOrNull { it.category == usage.category }
            usage.copy(physicalBytes = usage.physicalBytes ?: old?.physicalBytes, logicalBytes = usage.logicalBytes ?: old?.logicalBytes)
        }
    )
}

internal fun formatStorageBytes(bytes: Long?): String {
    if (bytes == null) return "暂不可用"
    val value = bytes.coerceAtLeast(0L)
    if (value < 1024) return "$value B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var amount = value.toDouble() / 1024
    var unit = 0
    while (amount >= 1024 && unit < units.lastIndex) { amount /= 1024; unit++ }
    return String.format(Locale.ROOT, "%.1f %s", amount, units[unit])
}

internal fun storageOutcomeText(outcome: StorageOperationOutcome): String {
    val result = outcome.result
    return when (outcome.action) {
        StorageAction.INDEX -> "已删除 ${result.deletedCount} 项索引数据。数据库文件可能不会立即缩小。"
        StorageAction.REBUILD -> "重建任务已结束，请查看下方结果。正文保持不变。"
        else -> "已删除 ${result.deletedCount} 项，实际释放 ${formatStorageBytes(result.freedBytes)}。"
    }
}
