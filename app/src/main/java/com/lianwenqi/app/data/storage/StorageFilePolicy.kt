package com.lianwenqi.app.data.storage

import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Pure path/age policy extracted for JVM verification. */
internal object StorageFilePolicy {
    enum class Scope { APP_FILES, NO_BACKUP, CACHE, UPDATES, EXTERNAL_FILES }

    fun category(relativePath: String, scope: Scope): StorageCategory {
        val parts = relativePath.split('/', '\\').filter(String::isNotBlank)
            .map { it.lowercase(Locale.ROOT) }
        val name = parts.lastOrNull().orEmpty()
        return when {
            scope == Scope.CACHE || scope == Scope.UPDATES -> StorageCategory.TEMPORARY_FILES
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
        "book", "book_group", "volume", "chapter", "outline_item", "prompt",
        "volume_summary", "volume_compression_session", "volume_compression_batch",
        "volume_outline_update", "volume_outline_suggestion" -> StorageCategory.CREATION_DATA
        "chat_session", "chat_message", "agent_session", "agent_message",
        "agent_session_reference", "agent_task", "agent_execution_node", "agent_tool_execution",
        "agent_event", "agent_task_reference", "agent_write_operation", "agent_model_request",
        "agent_recovery_log", "agent_clarification" -> StorageCategory.CHAT_AND_EXECUTION_HISTORY
        "memory_chunk" -> StorageCategory.LOCAL_MODELS_AND_RETRIEVAL_INDEXES
        "style_profile", "style_tag_category", "style_tag", "style_sample", "style_sample_chunk",
        "style_sample_tag", "chapter_summary_tag" -> StorageCategory.ATTACHMENTS_AND_PERSONAL_RESOURCES
        else -> StorageCategory.OTHER
    }

    fun isTemporaryCandidate(scope: Scope, relativePath: String, modifiedAtMillis: Long, nowMillis: Long): Boolean {
        if (modifiedAtMillis < 0L || nowMillis < modifiedAtMillis) return false
        val parts = relativePath.split('/', '\\').filter(String::isNotBlank)
        if (parts.isEmpty()) return false
        val first = parts.first().lowercase(Locale.ROOT)
        val name = parts.last().lowercase(Locale.ROOT)
        val age = nowMillis - modifiedAtMillis
        return when (scope) {
            Scope.CACHE -> when {
                first == "exports" -> age >= EXPORT_MIN_AGE_MILLIS
                first == "style_samples" -> age >= TEMP_MIN_AGE_MILLIS
                name.endsWith(".tmp") || name.endsWith(".part") -> age >= TEMP_MIN_AGE_MILLIS
                else -> false
            }
            Scope.UPDATES -> name.endsWith(".part") && age >= UPDATE_PART_MIN_AGE_MILLIS
            else -> false
        }
    }

    fun isContained(canonicalRoot: String, canonicalChild: String): Boolean {
        val root = canonicalRoot.trimEnd(File.separatorChar)
        return canonicalChild == root || canonicalChild.startsWith(root + File.separator)
    }

    const val TEMP_MIN_AGE_MILLIS = 7L * 24 * 60 * 60 * 1000
    const val EXPORT_MIN_AGE_MILLIS = 30L * 24 * 60 * 60 * 1000
    const val UPDATE_PART_MIN_AGE_MILLIS = 30L * 24 * 60 * 60 * 1000
}
