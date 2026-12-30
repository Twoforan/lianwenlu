package com.lianwenqi.app.data.storage

/**
 * Public, path-free storage report contract shared with the settings UI.
 *
 * Physical bytes are on-disk files only. Logical bytes are UTF-8 byte estimates
 * for SQLite TEXT/BLOB values and must never be added to physical totals.
 */
enum class StorageCategory(val displayName: String) {
    CREATION_DATA("创作数据"),
    CHAT_AND_EXECUTION_HISTORY("聊天与执行历史"),
    ATTACHMENTS_AND_PERSONAL_RESOURCES("附件与个性化资源"),
    TEMPORARY_FILES("临时文件"),
    LOCAL_MODELS_AND_RETRIEVAL_INDEXES("本地模型与检索索引"),
    OTHER("其他")
}

data class StorageCategoryUsage(
    val category: StorageCategory,
    /** Physical bytes attributed to files in this category; null means unreadable. */
    val physicalBytes: Long?,
    /** Estimated SQLite TEXT/BLOB bytes attributed to this category; null means unavailable. */
    val logicalBytes: Long?
)

data class StorageSnapshot(
    val scannedAtMillis: Long,
    /** Sum of unique files in app-private roots, including database/WAL/SHM. */
    val totalPhysicalBytes: Long?,
    /** Main Room database, WAL, and SHM physical bytes. */
    val databasePhysicalBytes: Long?,
    val categories: List<StorageCategoryUsage>,
    /** Safe, path-free diagnostics suitable for direct display or logging. */
    val warnings: List<String>
)

data class StorageCleanupResult(
    val isPreview: Boolean,
    /** Files currently eligible after reference and process-retention checks. */
    val candidateCount: Int,
    val candidateBytes: Long,
    /** Nonzero only after execution. */
    val deletedCount: Int,
    /** Sum of pre-delete lengths for successful deletions, not estimated reclaimable blocks. */
    val freedBytes: Long,
    val failedCount: Int,
    val warnings: List<String>
)
