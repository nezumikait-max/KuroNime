package com.example.kuronime.data.local.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.kuronime.data.local.db.entity.WatchProgressEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface WatchProgressDao {
    @Query("SELECT * FROM watch_progress ORDER BY lastWatchedTimestamp DESC")
    fun getAllWatchProgress(): Flow<List<WatchProgressEntity>>

    @Query("SELECT * FROM watch_progress ORDER BY lastWatchedTimestamp DESC LIMIT :limit")
    fun getRecentlyWatched(limit: Int = 20): Flow<List<WatchProgressEntity>>

    @Query("SELECT * FROM watch_progress WHERE animeId = :animeId LIMIT 1")
    fun getWatchProgressForAnime(animeId: String): Flow<WatchProgressEntity?>

    @Query("SELECT * FROM watch_progress WHERE animeId = :animeId LIMIT 1")
    suspend fun getWatchProgressSync(animeId: String): WatchProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveProgress(progress: WatchProgressEntity)

    @Query("DELETE FROM watch_progress WHERE animeId = :animeId")
    suspend fun deleteProgressForAnime(animeId: String)

    @Query("DELETE FROM watch_progress")
    suspend fun clearAll()
}
