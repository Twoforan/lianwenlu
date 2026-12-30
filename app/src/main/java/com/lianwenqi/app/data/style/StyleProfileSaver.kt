package com.lianwenqi.app.data.style

import com.lianwenqi.app.data.StyleRepository
import com.lianwenqi.app.data.entity.StyleProfile
import kotlinx.coroutines.CancellationException

sealed interface StyleSaveResult {
    data class Success(val profile: StyleProfile) : StyleSaveResult
    /** A different profile already owns this name; never rename or replace silently. */
    data object DuplicateName : StyleSaveResult
    data class Failure(val message: String) : StyleSaveResult
}

/** Persists final and staged drafts; Room transactions own uniqueness and optimistic updates. */
class StyleProfileSaver(private val repository: StyleRepository) {
    suspend fun save(name: String, draft: StyleAnalysisDraft): StyleSaveResult {
        val trimmed = name.trim()
        validateName(trimmed)?.let { return StyleSaveResult.Failure(it) }
        return try {
            val saved = repository.createSnapshot(StyleProfile(
                name = trimmed, sourceType = draft.sourceType.name, sourceMeta = draft.sourceMeta,
                analysisJson = draft.analysisJson, analysisVersion = draft.analysis.schemaVersion,
                modelName = draft.modelName
            ))
            StyleSaveResult.Success(saved)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: IllegalArgumentException) {
            if (error.message == DUPLICATE) StyleSaveResult.DuplicateName
            else StyleSaveResult.Failure(error.message ?: "档案内容不符合数据约束，请重试")
        } catch (error: Exception) {
            StyleSaveResult.Failure("保存失败：${error.message ?: "未知错误"}")
        }
    }

    /** The exact profile revision is checked inside the same Room transaction as the update. */
    suspend fun updateSnapshot(expected: StyleProfile, name: String, draft: StyleAnalysisDraft): StyleSaveResult {
        val trimmed = name.trim()
        validateName(trimmed)?.let { return StyleSaveResult.Failure(it) }
        if (draft.expectedExistingAnalysisJson?.let { it != expected.analysisJson } == true ||
            draft.expectedExistingSourceMeta?.let { it != expected.sourceMeta } == true
        ) return StyleSaveResult.Failure("原文风档案已被其他操作修改，未覆盖该档案")
        return try {
            val saved = repository.updateSnapshot(expected, expected.copy(
                name = trimmed, sourceType = draft.sourceType.name, sourceMeta = draft.sourceMeta,
                analysisJson = draft.analysisJson, analysisVersion = draft.analysis.schemaVersion,
                modelName = draft.modelName
            ))
            StyleSaveResult.Success(saved)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: IllegalArgumentException) {
            if (error.message == DUPLICATE) StyleSaveResult.DuplicateName
            else StyleSaveResult.Failure(error.message ?: "档案内容不符合数据约束，请重试")
        } catch (error: Exception) {
            StyleSaveResult.Failure("保存失败：${error.message ?: "未知错误"}")
        }
    }

    /** Compatibility entry point; callers with a frozen revision should use updateSnapshot. */
    suspend fun update(profileId: Long, name: String, draft: StyleAnalysisDraft): StyleSaveResult =
        repository.getProfile(profileId)?.let { updateSnapshot(it, name, draft) }
            ?: StyleSaveResult.Failure("原文风档案不存在，无法更新")

    private fun validateName(name: String): String? = when {
        name.isEmpty() -> "请填写文风档案名称"
        name.length > StyleProfile.MAX_NAME_LENGTH -> "档案名称不能超过 ${StyleProfile.MAX_NAME_LENGTH} 字"
        else -> null
    }

    private companion object {
        const val DUPLICATE = "已存在同名文风档案，请修改名称后重试"
    }
}
