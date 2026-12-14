package com.example.kuronime.data.network.anilist

import com.example.kuronime.data.model.AnimeMedia
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

class AniListApiClient(
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder().build()
) {
    @Volatile
    var authToken: String? = null

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    private val mediaType = "application/json; charset=utf-8".toMediaType()
    private val apiUrl = "https://graphql.anilist.co"

    private fun buildRequest(jsonString: String): Request {
        val builder = Request.Builder()
            .url(apiUrl)
            .post(jsonString.toRequestBody(mediaType))
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")

        val token = authToken
        if (!token.isNullOrBlank()) {
            builder.header("Authorization", "Bearer $token")
        }
        return builder.build()
    }

    suspend fun getTrendingAnime(page: Int = 1, perPage: Int = 20): Result<List<AnimeMedia>> = withContext(Dispatchers.IO) {
        val variables = buildJsonObject {
            put("page", page)
            put("perPage", perPage)
        }
        executeMediaListQuery(AniListQueries.GET_TRENDING_ANIME, variables)
    }

    suspend fun getPopularAnime(page: Int = 1, perPage: Int = 20): Result<List<AnimeMedia>> = withContext(Dispatchers.IO) {
        val variables = buildJsonObject {
            put("page", page)
            put("perPage", perPage)
        }
        executeMediaListQuery(AniListQueries.GET_POPULAR_ANIME, variables)
    }

    suspend fun getTopRatedAnime(page: Int = 1, perPage: Int = 20): Result<List<AnimeMedia>> = withContext(Dispatchers.IO) {
        val variables = buildJsonObject {
            put("page", page)
            put("perPage", perPage)
        }
        executeMediaListQuery(AniListQueries.GET_TOP_RATED_ANIME, variables)
    }

    suspend fun getSeasonalAnime(season: String, year: Int, page: Int = 1, perPage: Int = 20): Result<List<AnimeMedia>> = withContext(Dispatchers.IO) {
        val variables = buildJsonObject {
            put("season", season)
            put("seasonYear", year)
            put("page", page)
            put("perPage", perPage)
        }
        executeMediaListQuery(AniListQueries.GET_SEASONAL_ANIME, variables)
    }

    suspend fun searchAnime(
        query: String,
        page: Int = 1,
        perPage: Int = 20,
        genre: String? = null,
        format: String? = null
    ): Result<List<AnimeMedia>> = withContext(Dispatchers.IO) {
        val variables = buildJsonObject {
            put("search", query)
            put("page", page)
            put("perPage", perPage)
            if (!genre.isNullOrBlank()) put("genre", genre)
            if (!format.isNullOrBlank()) put("format", format)
        }
        executeMediaListQuery(AniListQueries.SEARCH_ANIME, variables)
    }

    suspend fun getAnimeDetails(id: Int): Result<AnimeMedia> = withContext(Dispatchers.IO) {
        try {
            val variables = buildJsonObject {
                put("id", id)
            }
            val requestBodyObj = GraphQLRequest(
                query = AniListQueries.GET_ANIME_DETAILS,
                variables = variables
            )
            val jsonString = json.encodeToString(GraphQLRequest.serializer(), requestBodyObj)
            val request = buildRequest(jsonString)

            val response = okHttpClient.newCall(request).execute()
            val responseBody = response.body?.string() ?: throw IOException("Empty response body")

            if (!response.isSuccessful) {
                return@withContext Result.failure(IOException("HTTP ${response.code}: $responseBody"))
            }

            val parsed = json.decodeFromString(
                GraphQLResponse.serializer(AniListDataContainer.serializer(AniListMediaDto.serializer())),
                responseBody
            )
            val mediaDto = parsed.data?.Media ?: throw IOException("Media not found in AniList response")
            Result.success(mediaDto.toDomainModel())
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun executeMediaListQuery(
        query: String,
        variables: JsonObject
    ): Result<List<AnimeMedia>> {
        return try {
            val requestBodyObj = GraphQLRequest(
                query = query,
                variables = variables
            )
            val jsonString = json.encodeToString(GraphQLRequest.serializer(), requestBodyObj)
            val request = buildRequest(jsonString)

            val response = okHttpClient.newCall(request).execute()
            val responseBody = response.body?.string() ?: throw IOException("Empty response body")

            if (!response.isSuccessful) {
                return Result.failure(IOException("HTTP ${response.code}: $responseBody"))
            }

            val parsed = json.decodeFromString(
                GraphQLResponse.serializer(AniListDataContainer.serializer(AniListMediaDto.serializer())),
                responseBody
            )
            val mediaList = parsed.data?.Page?.media ?: emptyList()
            Result.success(mediaList.map { it.toDomainModel() })
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
