package com.cyh128.hikari_novel.data.source.local.database.bookshelf

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "remote_bookshelf_entries",
    primaryKeys = ["source", "account_id", "remote_entry_id"],
    indices = [Index(value = ["source", "account_id", "book_storage_id"])]
)
data class RemoteBookshelfEntryEntity(
    @ColumnInfo(name = "source")
    val source: String,

    @ColumnInfo(name = "account_id")
    val accountId: String,

    @ColumnInfo(name = "remote_entry_id")
    val remoteEntryId: String,

    @ColumnInfo(name = "book_storage_id")
    val bookStorageId: String,

    @ColumnInfo(name = "remote_group_id")
    val remoteGroupId: Int?,

    @ColumnInfo(name = "detail_url")
    val detailUrl: String,

    @ColumnInfo(name = "title")
    val title: String,

    @ColumnInfo(name = "cover_url")
    val coverUrl: String,

    @ColumnInfo(name = "synced_at")
    val syncedAt: Long
)
