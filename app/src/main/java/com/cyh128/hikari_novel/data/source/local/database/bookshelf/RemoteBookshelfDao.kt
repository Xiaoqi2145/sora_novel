package com.cyh128.hikari_novel.data.source.local.database.bookshelf

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface RemoteBookshelfDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<RemoteBookshelfEntryEntity>)

    @Query(
        """
        DELETE FROM remote_bookshelf_entries
        WHERE source = (:source) AND account_id = (:accountId)
        """
    )
    suspend fun deleteAccountSnapshot(source: String, accountId: String)

    @Transaction
    suspend fun replaceAccountSnapshot(
        source: String,
        accountId: String,
        entries: List<RemoteBookshelfEntryEntity>
    ) {
        deleteAccountSnapshot(source, accountId)
        upsertAll(entries)
    }

    @Query(
        """
        SELECT * FROM remote_bookshelf_entries
        WHERE source = (:source) AND account_id = (:accountId)
        ORDER BY remote_group_id, title
        """
    )
    fun observeAccount(source: String, accountId: String): Flow<List<RemoteBookshelfEntryEntity>>
}
