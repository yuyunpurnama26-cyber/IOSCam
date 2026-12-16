package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MediaDao {
    @Query("SELECT * FROM media_entries ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<MediaEntity>>

    @Query("SELECT * FROM media_entries ORDER BY createdAt DESC LIMIT 1")
    fun observeLatest(): Flow<MediaEntity?>

    @Query("SELECT * FROM media_entries WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): MediaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: MediaEntity): Long

    @Query("DELETE FROM media_entries WHERE id = :id")
    suspend fun deleteById(id: Long)
}
