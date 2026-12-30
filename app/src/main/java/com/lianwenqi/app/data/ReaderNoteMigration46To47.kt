package com.lianwenqi.app.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** v47 只新增笔记表。书签及其可编辑摘录、备注仍然全部保留在原表。 */
internal object ReaderNoteMigration46To47 : Migration(46, 47) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS reader_note (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                bookId INTEGER NOT NULL,
                chapterId INTEGER NOT NULL,
                characterOffset INTEGER NOT NULL,
                content TEXT NOT NULL,
                contextBefore TEXT NOT NULL,
                contextAfter TEXT NOT NULL,
                style TEXT NOT NULL,
                color INTEGER NOT NULL,
                note TEXT NOT NULL,
                enabled INTEGER NOT NULL,
                createdAt INTEGER NOT NULL,
                updatedAt INTEGER NOT NULL,
                FOREIGN KEY(bookId) REFERENCES book(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(chapterId) REFERENCES chapter(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )"""
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_reader_note_chapterId ON reader_note (chapterId)")
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS index_reader_note_bookId_chapterId_characterOffset_content " +
                "ON reader_note (bookId, chapterId, characterOffset, content)"
        )
    }
}
