package com.lianwenqi.app.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** v43：阅读书签按字符位置持久化；独立建表，不改动既有书籍、章节与创作人格数据。 */
object ReaderBookmarkMigration42To43 : Migration(42, 43) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS reader_bookmark (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "bookId INTEGER NOT NULL, " +
                "chapterId INTEGER NOT NULL, " +
                "characterOffset INTEGER NOT NULL, " +
                "fraction REAL NOT NULL, " +
                "note TEXT NOT NULL, " +
                "content TEXT NOT NULL, " +
                "createdAt INTEGER NOT NULL, " +
                "FOREIGN KEY(bookId) REFERENCES book(id) ON UPDATE NO ACTION ON DELETE CASCADE, " +
                "FOREIGN KEY(chapterId) REFERENCES chapter(id) ON UPDATE NO ACTION ON DELETE CASCADE)"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_reader_bookmark_bookId ON reader_bookmark (bookId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_reader_bookmark_chapterId ON reader_bookmark (chapterId)")
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS index_reader_bookmark_bookId_chapterId_characterOffset " +
                "ON reader_bookmark (bookId, chapterId, characterOffset)"
        )
    }
}
