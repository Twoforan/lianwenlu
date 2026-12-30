package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.ReaderNote

/** 保存原文坐标和前后文。排版插入的标题和空行不进入笔记。 */
internal fun ReaderExcerpt.noteDraft(chapter: Chapter, style: String, color: Int): ReaderNote {
    val source = chapter.content
    require(chapter.id == chapterId && source.startsWith(content, startOffset)) { "选文已变化，请重新选择" }
    val end = startOffset + content.length
    var left = (startOffset - 48).coerceAtLeast(0)
    var right = end + minOf(48, source.length - end)
    if (left < startOffset && source[left].isLowSurrogate()) left++
    if (right > end && source[right - 1].isHighSurrogate()) right--
    return ReaderNote(
        bookId = chapter.bookId, chapterId = chapterId, characterOffset = startOffset,
        content = content, contextBefore = source.substring(left, startOffset),
        contextAfter = source.substring(end, right), style = style, color = color
    )
}

/** 章节可编辑。优先匹配原位置；原文移动后，只有唯一的最佳候选可以自动标记。 */
internal fun ReaderNote.locateIn(source: String): Int? {
    if (content.isBlank()) return null
    if (source.startsWith(content, characterOffset)) return characterOffset
    var position = source.indexOf(content)
    var bestScore = -1
    var result: Int? = null
    while (position >= 0) {
        val end = position + content.length
        var score = 0
        if (contextBefore.isNotEmpty() && source.startsWith(contextBefore, position - contextBefore.length)) score++
        if (contextAfter.isNotEmpty() && source.startsWith(contextAfter, end)) score++
        when {
            score > bestScore -> { bestScore = score; result = position }
            score == bestScore -> result = null
        }
        position = source.indexOf(content, position + 1)
    }
    return result
}

internal data class LocatedReaderNote(val note: ReaderNote, val offset: Int?)

internal class ReaderNotes(rows: List<ReaderNote>, chapters: List<Chapter>) {
    val all = rows
    val byChapter = if (rows.isEmpty()) emptyMap() else {
        val chapterById = chapters.associateBy { it.id }
        rows.map { note -> LocatedReaderNote(note, chapterById[note.chapterId]?.let { note.locateIn(it.content) }) }
            .groupBy { it.note.chapterId }
    }

    fun find(excerpt: ReaderExcerpt): ReaderNote? = byChapter[excerpt.chapterId]?.firstOrNull {
        it.offset == excerpt.startOffset && it.note.content == excerpt.content
    }?.note

    fun location(note: ReaderNote): Int? = byChapter[note.chapterId]?.firstOrNull { it.note.id == note.id }?.offset

    // 仓储按最近编辑时间倒序返回。先画旧笔记，重叠处最新的标注位于最上层。
    fun ranges(chapterId: Long, map: ReaderBookmarkTextMap, pageStart: Int, length: Int): List<ReaderNoteRange> =
        byChapter[chapterId].orEmpty().asReversed().mapNotNull { located ->
            val note = located.note.takeIf { it.enabled } ?: return@mapNotNull null
            val range = map.excerptRange(located.offset ?: return@mapNotNull null, note.content)
                ?: return@mapNotNull null
            val from = (range.first - pageStart).coerceAtLeast(0)
            val to = (range.last + 1 - pageStart).coerceAtMost(length)
            if (to > from) ReaderNoteRange(note, from, to) else null
        }
}
