package com.lianwenqi.app.data

import androidx.room.withTransaction
import com.lianwenqi.app.data.entity.ReaderNote
import kotlinx.coroutines.flow.Flow

/** 摘录、前后文和心得共用容量上限，整行可安全读回，超限时不截断。 */
internal object ReaderNoteTextCapacity {
    const val MAX_UTF8_BYTES = 256 * 1024
    private const val TOO_LONG = "笔记选文、上下文和备注合计不能超过 256 KiB，请缩短后重试"

    fun requireFits(note: ReaderNote) {
        val parts = listOf(note.content, note.contextBefore, note.contextAfter, note.note)
        // 防止为过长的粘贴文本分配同等规模的编码数组。
        require(parts.sumOf { it.length.toLong() } <= MAX_UTF8_BYTES) { TOO_LONG }
        require(parts.sumOf { it.toByteArray(Charsets.UTF_8).size } <= MAX_UTF8_BYTES) { TOO_LONG }
    }
}

class ReaderNoteRepository(private val db: AppDatabase) {
    private val dao = db.readerNoteDao()

    fun observeNotes(bookId: Long): Flow<List<ReaderNote>> = dao.observeByBook(bookId)

    /** 相同选文重复保存时更新原记录；显式编辑不得挪动原锚点或复活已删除的记录。 */
    suspend fun saveNote(note: ReaderNote): ReaderNote = db.withTransaction {
        ReaderNoteTextCapacity.requireFits(note)
        require(note.content.isNotBlank()) { "请选择正文后再添加笔记" }
        require(note.characterOffset in 0..(Int.MAX_VALUE - note.content.length)) { "笔记位置无效" }
        require(note.style in STYLES) { "未知的笔记样式" }
        require(dao.isValidChapter(note.bookId, note.chapterId)) { "笔记章节不存在、已删除或不属于这本书" }
        val existing = dao.getBySelection(note.bookId, note.chapterId, note.characterOffset, note.content)
        require(note.id == 0L || note.id == existing?.id) { "笔记已删除或所选原文不匹配" }
        val now = System.currentTimeMillis()
        val row = note.copy(id = existing?.id ?: 0L, createdAt = existing?.createdAt ?: now, updatedAt = now)
        if (existing == null) row.copy(id = dao.insert(row)) else row.also { dao.update(it) }
    }

    suspend fun deleteNote(bookId: Long, id: Long) {
        dao.deleteById(bookId, id)
    }

    private companion object {
        val STYLES = setOf("solid", "wavy", "dashed", "strike", "marker", "background", "foreground")
    }
}
