package com.example.kuronime.data.network.anilist

import com.example.kuronime.data.model.AiringEpisodeInfo
import com.example.kuronime.data.model.AnimeMedia
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

@Serializable
data class GraphQLRequest(
    val query: String,
    val variables: JsonObject = JsonObject(emptyMap())
)

@Serializable
data class GraphQLResponse<T>(
    val data: T? = null,
    val errors: List<GraphQLError>? = null
)

@Serializable
data class GraphQLError(
    val message: String
)

@Serializable
data class AniListDataContainer<T>(
    val Page: AniListPageData<T>? = null,
    val Media: AniListMediaDto? = null
)

@Serializable
data class AniListPageData<T>(
    val pageInfo: AniListPageInfo? = null,
    val media: List<T> = emptyList()
)

@Serializable
data class AniListPageInfo(
    val total: Int? = null,
    val currentPage: Int? = null,
    val lastPage: Int? = null,
    val hasNextPage: Boolean? = null
)

@Serializable
data class AniListMediaDto(
    val id: Int,
    val title: AniListTitleDto? = null,
    val coverImage: AniListCoverImageDto? = null,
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
    val trailer: AniListTrailerDto? = null,
    val nextAiringEpisode: AniListAiringEpisodeDto? = null,
    val studios: AniListStudioConnectionDto? = null,
    val recommendations: AniListRecommendationConnectionDto? = null,
    val relations: AniListRelationConnectionDto? = null,
    val characters: AniListCharacterConnectionDto? = null
)

@Serializable
data class AniListTitleDto(
    val romaji: String? = null,
    val english: String? = null,
    val native: String? = null
)

@Serializable
data class AniListCoverImageDto(
    val extraLarge: String? = null,
    val large: String? = null,
    val medium: String? = null,
    val color: String? = null
)

@Serializable
data class AniListTrailerDto(
    val id: String? = null,
    val site: String? = null,
    val thumbnail: String? = null
)

@Serializable
data class AniListAiringEpisodeDto(
    val episode: Int,
    val timeUntilAiring: Int,
    val airingAt: Long
)

@Serializable
data class AniListStudioConnectionDto(
    val nodes: List<AniListStudioDto> = emptyList()
)

@Serializable
data class AniListStudioDto(
    val name: String
)

@Serializable
data class AniListRecommendationConnectionDto(
    val nodes: List<AniListRecommendationNodeDto> = emptyList()
)

@Serializable
data class AniListRecommendationNodeDto(
    val mediaRecommendation: AniListMediaDto? = null
)

@Serializable
data class AniListRelationConnectionDto(
    val edges: List<AniListRelationEdgeDto> = emptyList()
)

@Serializable
data class AniListRelationEdgeDto(
    val relationType: String? = null,
    val node: AniListMediaDto? = null
)

@Serializable
data class AniListCharacterConnectionDto(
    val nodes: List<AniListCharacterDto> = emptyList()
)

@Serializable
data class AniListCharacterDto(
    val id: Int,
    val name: AniListCharacterNameDto? = null,
    val image: AniListCharacterImageDto? = null
)

@Serializable
data class AniListCharacterNameDto(
    val full: String? = null
)

@Serializable
data class AniListCharacterImageDto(
    val large: String? = null
)

fun AniListMediaDto.toDomainModel(): AnimeMedia {
    val trailerUrl = when (trailer?.site?.lowercase()) {
        "youtube" -> trailer.id?.let { "https://www.youtube.com/watch?v=$it" }
        "dailymotion" -> trailer.id?.let { "https://www.dailymotion.com/video/$it" }
        else -> null
    }

    val cleanDescription = description?.replace(Regex("<[^>]*>"), "")?.trim()

    return AnimeMedia(
        id = id,
        titleRomaji = title?.romaji,
        titleEnglish = title?.english,
        titleNative = title?.native,
        coverImageLarge = coverImage?.extraLarge ?: coverImage?.large ?: coverImage?.medium,
        coverImageMedium = coverImage?.medium ?: coverImage?.large,
        bannerImage = bannerImage,
        description = cleanDescription,
        format = format,
        status = status,
        episodes = episodes,
        duration = duration,
        season = season,
        seasonYear = seasonYear,
        genres = genres,
        averageScore = averageScore,
        popularity = popularity,
        trailerUrl = trailerUrl,
        nextAiringEpisode = nextAiringEpisode?.let {
            AiringEpisodeInfo(
                episode = it.episode,
                timeUntilAiring = it.timeUntilAiring,
                airingAt = it.airingAt
            )
        },
        studios = studios?.nodes?.map { it.name } ?: emptyList()
    )
}
