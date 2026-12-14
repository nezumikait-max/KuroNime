package com.example.kuronime.data.local.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.kuronime.data.local.db.entity.FavoriteAnimeEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface FavoriteAnimeDao {
    @Query("SELECT * FROM favorite_anime ORDER BY addedAt DESC")
    fun getAllFavorites(): Flow<List<FavoriteAnimeEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM favorite_anime WHERE id = :animeId LIMIT 1)")
    fun isFavorite(animeId: Int): Flow<Boolean>

    @Query("SELECT EXISTS(SELECT 1 FROM favorite_anime WHERE id = :animeId LIMIT 1)")
    suspend fun isFavoriteSync(animeId: Int): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFavorite(anime: FavoriteAnimeEntity)

    @Query("DELETE FROM favorite_anime WHERE id = :animeId")
    suspend fun deleteFavoriteById(animeId: Int)

    @Delete
    suspend fun deleteFavorite(anime: FavoriteAnimeEntity)
}
