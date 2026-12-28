package com.lianwenqi.app.data

/** 只在主线程访问。后台生成完成时也要同步正在编辑的章节，避免延迟保存写回旧稿。 */
internal class OpenChapterEditor(
    val bookId: Long,
    val chapterId: Long,
    val title: () -> String,
    val content: () -> String,
    val replace: (String) -> Unit
)

/** 只用于成功生成的新正文。手动写入仍遵循原有的覆盖确认流程。 */
enum class GeneratedContentWriteMode {
    MANUAL, ASK_IF_NOT_EMPTY, OVERWRITE;

    fun shouldConfirm(existingContent: String): Boolean =
        this == ASK_IF_NOT_EMPTY && existingContent.isNotBlank()

    companion object {
        fun from(autoWrite: Boolean, autoOverwrite: Boolean): GeneratedContentWriteMode = when {
            !autoWrite -> MANUAL
            autoOverwrite -> OVERWRITE
            else -> ASK_IF_NOT_EMPTY
        }
    }
}
