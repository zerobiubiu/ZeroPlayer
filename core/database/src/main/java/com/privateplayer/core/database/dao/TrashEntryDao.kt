package com.privateplayer.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.privateplayer.core.database.entity.TrashEntryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TrashEntryDao {
    @Query("SELECT * FROM trash_entries ORDER BY deletedAt DESC")
    fun observeEntries(): Flow<List<TrashEntryEntity>>

    @Query("SELECT * FROM trash_entries ORDER BY deletedAt DESC")
    suspend fun findAll(): List<TrashEntryEntity>

    @Query("SELECT * FROM trash_entries WHERE id = :id")
    suspend fun findById(id: String): TrashEntryEntity?

    @Insert
    suspend fun insert(entry: TrashEntryEntity)

    @Query("DELETE FROM trash_entries WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM trash_entries")
    suspend fun clear()
}
