package com.cyh128.hikari_novel.data.source.local.database.bookshelf

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LocalLibraryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: LocalLibraryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<LocalLibraryEntity>)

    @Query("DELETE FROM local_library WHERE book_storage_id = (:bookStorageId)")
    suspend fun delete(bookStorageId: String)

    @Query("SELECT * FROM local_library WHERE book_storage_id = (:bookStorageId)")
    fun observeByBook(bookStorageId: String): Flow<LocalLibraryEntity?>

    @Query(
        """
        SELECT * FROM local_library
        WHERE (:sourcePrefix IS NULL OR book_storage_id LIKE :sourcePrefix || '%')
        ORDER BY added_at DESC
        """
    )
    fun observeAll(sourcePrefix: String? = null): Flow<List<LocalLibraryEntity>>
}
