package com.cyh128.hikari_novel.data.source.local.database.bookshelf

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

object BookshelfDatabaseMigrations {
    val BOOKSHELF_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS local_library (
                    book_storage_id TEXT NOT NULL PRIMARY KEY,
                    title TEXT NOT NULL,
                    cover_url TEXT NOT NULL,
                    detail_url TEXT NOT NULL,
                    added_at INTEGER NOT NULL,
                    migration_source TEXT
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS remote_bookshelf_entries (
                    source TEXT NOT NULL,
                    account_id TEXT NOT NULL,
                    remote_entry_id TEXT NOT NULL,
                    book_storage_id TEXT NOT NULL,
                    remote_group_id INTEGER,
                    detail_url TEXT NOT NULL,
                    title TEXT NOT NULL,
                    cover_url TEXT NOT NULL,
                    synced_at INTEGER NOT NULL,
                    PRIMARY KEY(source, account_id, remote_entry_id)
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE INDEX IF NOT EXISTS index_remote_bookshelf_entries_source_account_id_book_storage_id
                ON remote_bookshelf_entries(source, account_id, book_storage_id)
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT OR IGNORE INTO local_library
                    (book_storage_id, title, cover_url, detail_url, added_at, migration_source)
                SELECT aid, title, img, detail_url, 0, 'legacyRemoteSnapshot'
                FROM bookshelf
                """.trimIndent()
            )
        }
    }
}
