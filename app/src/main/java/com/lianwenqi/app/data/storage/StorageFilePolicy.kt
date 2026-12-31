package com.lianwenqi.app.data.storage

import java.io.File
import java.util.Locale

/** Pure path classification and cleanup allowlist extracted for JVM verification. */
internal object StorageFilePolicy {
    enum class Scope { APP_FILES, NO_BACKUP, CACHE, UPDATES, EXTERNAL_FILES }

    fun category(relativePath: String, scope: Scope): StorageCategory {
        val parts = relativePath.split('/', '\\').filter(String::isNotBlank)
            .map { it.lowercase(Locale.ROOT) }
        val name = parts.lastOrNull().orEmpty()
        return when {
            scope == Scope.CACHE || scope == Scope.UPDATES ||
                (scope == Scope.APP_FILES && parts.firstOrNull() == "updates") -> StorageCategory.TEMPORARY_FILES
            scope == Scope.NO_BACKUP -> StorageCategory.OTHER
            "models" in parts || name.endsWith(".gguf") ->
                StorageCategory.LOCAL_MODELS_AND_RETRIEVAL_INDEXES
            "attachments" in parts || "covers" in parts || "reader_fonts" in parts ||
                "reader_bg" in parts || "shelf_bg" in parts || "shelf_backgrounds" in parts ->
                StorageCategory.ATTACHMENTS_AND_PERSONAL_RESOURCES
            else -> StorageCategory.OTHER
        }
    }

    fun tableCategory(table: String): StorageCategory = when (table.lowercase(Locale.ROOT)) {
        "book", "book_group", "volume", "chapter", "outline_item", "outline_revision_journal", "prompt",
        "volume_summary", "volume_compression_session", "volume_compression_batch",
        "volume_outline_update", "volume_outline_suggestion" -> StorageCategory.CREATION_DATA
        "chat_session", "chat_message", "agent_session", "agent_message",
        "agent_session_reference", "agent_task", "agent_execution_node", "agent_tool_execution",
        "agent_event", "agent_task_reference", "agent_write_operation", "agent_model_request",
        "agent_revision_part", "agent_recovery_log", "agent_clarification" -> StorageCategory.CHAT_AND_EXECUTION_HISTORY
        "memory_chunk" -> StorageCategory.LOCAL_MODELS_AND_RETRIEVAL_INDEXES
        "style_profile", "style_tag_category", "style_tag", "style_sample", "style_sample_chunk",
        "style_sample_tag", "chapter_summary_tag" -> StorageCategory.ATTACHMENTS_AND_PERSONAL_RESOURCES
        else -> StorageCategory.OTHER
    }

    /** Manual cleanup is limited by file type and scope, with no retention period. */
    fun isTemporaryCandidate(scope: Scope, relativePath: String): Boolean {
        val parts = relativePath.split('/', '\\').filter(String::isNotBlank)
        if (parts.isEmpty()) return false
        val first = parts.first().lowercase(Locale.ROOT)
        val name = parts.last().lowercase(Locale.ROOT)
        if (name.endsWith(".apk")) return false
        return when (scope) {
            Scope.CACHE -> first == "exports" || first == "style_samples" ||
                name.endsWith(".tmp") || name.endsWith(".part")
            Scope.UPDATES -> name.endsWith(".part")
            else -> false
        }
    }

    /** APK paths only nominate a file; its package, signing and installed version must also match. */
    fun isUpdateApkCandidate(scope: Scope, relativePath: String): Boolean {
        val parts = relativePath.split('/', '\\').filter(String::isNotBlank)
        if (parts.lastOrNull()?.endsWith(".apk", true) != true) return false
        return (scope == Scope.UPDATES && parts.size == 1) ||
            (scope == Scope.CACHE && parts.size == 2 && parts.first().equals("exports", true))
    }

    fun isInstalledUpdateApk(
        installedPackageName: String,
        installedVersionCode: Long,
        archivePackageName: String?,
        archiveVersionCode: Long?
    ): Boolean = installedPackageName.isNotBlank() && archivePackageName == installedPackageName &&
        installedVersionCode > 0L && archiveVersionCode != null &&
        archiveVersionCode > 0L && archiveVersionCode <= installedVersionCode

    fun isContained(canonicalRoot: String, canonicalChild: String): Boolean {
        val root = canonicalRoot.trimEnd(File.separatorChar)
        return canonicalChild == root || canonicalChild.startsWith(root + File.separator)
    }
}
