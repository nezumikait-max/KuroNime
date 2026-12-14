package com.example.kuronime.data.repository

import com.example.kuronime.data.local.db.dao.FavoriteAnimeDao
import com.example.kuronime.data.local.db.dao.WatchProgressDao
import com.example.kuronime.data.local.db.entity.FavoriteAnimeEntity
import com.example.kuronime.data.local.db.entity.WatchProgressEntity
import com.example.kuronime.data.model.AnimeMedia
import com.example.kuronime.data.model.WatchProgress
import com.example.kuronime.data.network.anilist.AniListApiClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

open class AnimeRepository(
    private val aniListApiClient: AniListApiClient,
    private val watchProgressDao: WatchProgressDao,
    private val favoriteAnimeDao: FavoriteAnimeDao
) {
    open suspend fun getTrendingAnime(page: Int = 1, perPage: Int = 20) = aniListApiClient.getTrendingAnime(page, perPage)

    open suspend fun getPopularAnime(page: Int = 1, perPage: Int = 20) = aniListApiClient.getPopularAnime(page, perPage)

    open suspend fun getTopRatedAnime(page: Int = 1, perPage: Int = 20) = aniListApiClient.getTopRatedAnime(page, perPage)

    open suspend fun getSeasonalAnime(season: String, year: Int, page: Int = 1, perPage: Int = 20) =
        aniListApiClient.getSeasonalAnime(season, year, page, perPage)

    open suspend fun searchAnime(query: String, page: Int = 1, perPage: Int = 20, genre: String? = null, format: String? = null) =
        aniListApiClient.searchAnime(query, page, perPage, genre, format)

    open suspend fun getAnimeDetails(id: Int) = aniListApiClient.getAnimeDetails(id)

    fun getAllWatchProgress(): Flow<List<WatchProgress>> =
        watchProgressDao.getAllWatchProgress().map { list -> list.map { it.toDomainModel() } }

    fun getRecentlyWatched(limit: Int = 20): Flow<List<WatchProgress>> =
        watchProgressDao.getRecentlyWatched(limit).map { list -> list.map { it.toDomainModel() } }

    fun getWatchProgressForAnime(animeId: String): Flow<WatchProgress?> =
        watchProgressDao.getWatchProgressForAnime(animeId).map { it?.toDomainModel() }

    suspend fun saveWatchProgress(progress: WatchProgress) {
        watchProgressDao.saveProgress(WatchProgressEntity.fromDomainModel(progress))
    }

    suspend fun deleteWatchProgress(animeId: String) {
        watchProgressDao.deleteProgressForAnime(animeId)
    }

    fun getAllFavorites(): Flow<List<FavoriteAnimeEntity>> = favoriteAnimeDao.getAllFavorites()

    fun isFavorite(animeId: Int): Flow<Boolean> = favoriteAnimeDao.isFavorite(animeId)

    suspend fun toggleFavorite(anime: AnimeMedia) {
        val isFav = favoriteAnimeDao.isFavoriteSync(anime.id)
        if (isFav) {
            favoriteAnimeDao.deleteFavoriteById(anime.id)
        } else {
            favoriteAnimeDao.insertFavorite(
                FavoriteAnimeEntity(
                    id = anime.id,
                    titleRomaji = anime.titleRomaji,
                    titleEnglish = anime.titleEnglish,
                    coverImage = anime.coverImageLarge,
                    bannerImage = anime.bannerImage,
                    format = anime.format,
                    status = anime.status,
                    episodes = anime.episodes,
                    averageScore = anime.averageScore
                )
            )
        }
    }
}
