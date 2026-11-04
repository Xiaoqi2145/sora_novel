package com.cyh128.hikari_novel

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cyh128.hikari_novel.data.source.local.database.bookshelf.BookshelfDatabase
import com.cyh128.hikari_novel.data.source.local.database.bookshelf.BookshelfDatabaseMigrations
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BookshelfDatabaseMigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        BookshelfDatabase::class.java.canonicalName,
        FrameworkSQLiteOpenHelperFactory()
    )

    @Test
    fun migrationPreservesLegacyRowsInLocalLibrary() {
        helper.createDatabase(DB, 1).apply {
            execSQL(
                "INSERT INTO bookshelf VALUES ('123','bid-1','https://example.test/123','Old','https://example.test/1.jpg',2)"
            )
            close()
        }

        val database = helper.runMigrationsAndValidate(
            DB,
            2,
            true,
            BookshelfDatabaseMigrations.BOOKSHELF_1_2
        )

        assertEquals(1, count(database, "bookshelf", "aid = '123'"))
        assertEquals(1, count(database, "local_library", "book_storage_id = '123'"))
        assertEquals(
            1,
            count(
                database,
                "local_library",
                "book_storage_id = '123' AND migration_source = 'legacyRemoteSnapshot'"
            )
        )
        database.close()
    }

    private fun count(database: SupportSQLiteDatabase, table: String, where: String): Int =
        database.query("SELECT COUNT(*) FROM $table WHERE $where").use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0)
        }

    private companion object {
        const val DB = "migration_bookshelf"
    }
}
