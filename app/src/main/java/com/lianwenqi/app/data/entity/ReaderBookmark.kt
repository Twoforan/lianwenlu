package com.lianwenqi.app.data.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/** 阅读书签以章节内字符位置定位；备注与摘录均保留用户编辑后的原文。 */
@Serializable
@Entity(
    tableName = "reader_bookmark",
    foreignKeys = [
        ForeignKey(
            entity = Book::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = Chapter::class,
            parentColumns = ["id"],
            childColumns = ["chapterId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["bookId"]),
        Index(value = ["chapterId"]),
        Index(value = ["bookId", "chapterId", "characterOffset"], unique = true)
    ]
)
data class ReaderBookmark(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val chapterId: Long,
    /** 章节正文内的 UTF-16 字符偏移，与 Kotlin String / 阅读排版的位置口径一致。 */
    val characterOffset: Int,
    /** 保存时的章内阅读比例，仅作位置回退；重新排版时优先使用 characterOffset。 */
    val fraction: Float,
    val note: String,
    val content: String,
    val createdAt: Long
)
