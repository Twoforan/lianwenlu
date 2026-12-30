package com.lianwenqi.app.data.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/** 阅读笔记以原文 UTF-16 偏移和完整选文定位，前后文仅用于正文变更后的定位。 */
@Serializable
@Entity(
    tableName = "reader_note",
    foreignKeys = [
        ForeignKey(
            entity = Book::class,
            parentColumns = ["id"], childColumns = ["bookId"], onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = Chapter::class,
            parentColumns = ["id"], childColumns = ["chapterId"], onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["chapterId"]),
        Index(value = ["bookId", "chapterId", "characterOffset", "content"], unique = true)
    ]
)
data class ReaderNote(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val chapterId: Long,
    val characterOffset: Int,
    val content: String,
    val contextBefore: String = "",
    val contextAfter: String = "",
    val style: String = "background",
    val color: Int = 0xFF63C37D.toInt(),
    val note: String = "",
    val enabled: Boolean = true,
    val createdAt: Long = 0,
    val updatedAt: Long = 0
)
