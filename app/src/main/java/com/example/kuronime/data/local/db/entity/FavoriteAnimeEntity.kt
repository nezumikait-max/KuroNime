package com.example.kuronime.data.local.db.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "favorite_anime")
data class FavoriteAnimeEntity(
    @PrimaryKey val id: Int,
    val titleRomaji: String?,
    val titleEnglish: String?,
    val coverImage: String?,
    val bannerImage: String?,
    val format: String?,
    val status: String?,
    val episodes: Int?,
    val averageScore: Int?,
    val addedAt: Long = System.currentTimeMillis()
)
