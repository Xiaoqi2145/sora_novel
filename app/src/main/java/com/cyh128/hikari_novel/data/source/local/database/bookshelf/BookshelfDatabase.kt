package com.cyh128.hikari_novel.data.source.local.database.bookshelf

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        BookshelfEntity::class,
        LocalLibraryEntity::class,
        RemoteBookshelfEntryEntity::class
    ],
    version = 2
)
abstract class BookshelfDatabase: RoomDatabase() {
    abstract fun bookshelfDao(): BookshelfDao
    abstract fun localLibraryDao(): LocalLibraryDao
    abstract fun remoteBookshelfDao(): RemoteBookshelfDao
}
