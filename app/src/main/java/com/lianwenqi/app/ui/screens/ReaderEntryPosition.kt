package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.data.ReaderProgress
import com.lianwenqi.app.data.entity.Chapter

/** 首次章节快照就绪后解析入口；上次章节被删除时仍能进入有效章节。 */
internal fun resolveReaderEntryProgress(
    chapters: List<Chapter>,
    requestedChapterId: Long,
    savedProgress: ReaderProgress?
): ReaderProgress? {
    if (savedProgress != null && chapters.any { it.id == savedProgress.chapterId }) {
        return savedProgress
    }
    val chapter = chapters.firstOrNull { it.id == requestedChapterId } ?: chapters.firstOrNull()
    return chapter?.let { ReaderProgress(it.id, 0f) }
}
