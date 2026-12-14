package com.example.kuronime.data.model

import kotlinx.serialization.Serializable

@Serializable
data class AnimeMedia(
    val id: Int,
    val titleRomaji: String? = null,
    val titleEnglish: String? = null,
    val titleNative: String? = null,
    val coverImageLarge: String? = null,
    val coverImageMedium: String? = null,
    val bannerImage: String? = null,
    val description: String? = null,
    val format: String? = null,
    val status: String? = null,
    val episodes: Int? = null,
    val duration: Int? = null,
    val season: String? = null,
    val seasonYear: Int? = null,
    val genres: List<String> = emptyList(),
    val averageScore: Int? = null,
    val popularity: Int? = null,
    val trailerUrl: String? = null,
    val nextAiringEpisode: AiringEpisodeInfo? = null,
    val studios: List<String> = emptyList(),
    val isFavorite: Boolean = false
) {
    val displayTitle: String
        get() = titleEnglish?.takeIf { it.isNotBlank() }
            ?: titleRomaji?.takeIf { it.isNotBlank() }
            ?: titleNative
            ?: "Unknown Anime"
}

@Serializable
data class AiringEpisodeInfo(
    val episode: Int,
    val timeUntilAiring: Int,
    val airingAt: Long
)
