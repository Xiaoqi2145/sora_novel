package com.cyh128.hikari_novel.data.source.local.database.bookshelf

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "local_library")
data class LocalLibraryEntity(
    @PrimaryKey
    @ColumnInfo(name = "book_storage_id")
    val bookStorageId: String,

    @ColumnInfo(name = "title")
    val title: String,

    @ColumnInfo(name = "cover_url")
    val coverUrl: String,

    @ColumnInfo(name = "detail_url")
    val detailUrl: String,

    @ColumnInfo(name = "added_at")
    val addedAt: Long,

    @ColumnInfo(name = "migration_source")
    val migrationSource: String? = null
)
