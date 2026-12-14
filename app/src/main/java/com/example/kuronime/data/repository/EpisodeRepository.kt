package com.example.kuronime.data.repository

import com.example.kuronime.data.model.EpisodeInfo
import com.example.kuronime.data.model.ProviderConfig
import com.example.kuronime.data.model.SniffedStream
import com.example.kuronime.data.model.VideoSource
import com.example.kuronime.data.model.toSniffedStream
import com.example.kuronime.data.network.sources.SourceScraperEngine
import com.example.kuronime.data.network.sources.StreamExtractor
import com.example.kuronime.data.network.sources.WebViewStreamExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import java.util.concurrent.ConcurrentHashMap

open class EpisodeRepository(
    private val okHttpClient: OkHttpClient = OkHttpClient(),
    private val scraperEngine: SourceScraperEngine = SourceScraperEngine(okHttpClient),
    private val streamExtractor: StreamExtractor? = null
) {
    private val episodeCache = ConcurrentHashMap<String, List<EpisodeInfo>>()

    open fun clearEpisodeCache() {
        episodeCache.clear()
    }

    open fun invalidateCacheForAnime(title: String, providerId: String?) {
        val key = "${providerId ?: "default"}:${title.trim().lowercase()}"
        episodeCache.remove(key)
    }

    open suspend fun getEpisodesForAnime(
        title: String,
        provider: ProviderConfig?,
        totalEpisodes: Int? = null
    ): Result<List<EpisodeInfo>> = withContext(Dispatchers.IO) {
        try {
            if (title.isBlank()) {
                return@withContext Result.success(emptyList())
            }

            val cacheKey = "${provider?.id ?: "default"}:${title.trim().lowercase()}"
            episodeCache[cacheKey]?.let { cachedList ->
                if (cachedList.isNotEmpty()) {
                    return@withContext Result.success(cachedList)
                }
            }

            val result = withTimeoutOrNull(18_000L) {
                if (provider != null) {
                    val searchResults = scraperEngine.searchAnime(provider, title)
                    if (searchResults.isNotEmpty()) {
                        val targetAnimeUrl = searchResults.first().url
                        var scrapedEps = scraperEngine.fetchEpisodes(provider, targetAnimeUrl)

                        // If raw Jsoup returned 0 episodes and WebView sniffer is enabled, render JS DOM
                        if (scrapedEps.isEmpty() && provider.useWebViewSniffer && streamExtractor != null) {
                            val renderedHtml = streamExtractor.renderJsPageHtml(targetAnimeUrl, provider.headers)
                            if (!renderedHtml.isNullOrBlank()) {
                                scrapedEps = scraperEngine.parseEpisodes(renderedHtml, provider, targetAnimeUrl)
                            }
                        }

                        if (scrapedEps.isNotEmpty()) {
                            val epInfos = scrapedEps.map { ep ->
                                EpisodeInfo(
                                    episodeId = ep.url,
                                    episodeNumber = ep.episodeNumber,
                                    title = ep.title ?: "Episode ${ep.episodeNumber}",
                                    thumbnailUrl = null,
                                    isFiller = false
                                )
                            }
                            return@withTimeoutOrNull Result.success(epInfos)
                        }
                    }
                }
                null
            }

            if (result != null && result.isSuccess) {
                val scrapedList = result.getOrThrow()
                if (scrapedList.isNotEmpty()) {
                    episodeCache[cacheKey] = scrapedList
                    return@withContext result
                }
            }

            val count = totalEpisodes?.coerceAtLeast(1) ?: 12
            val providerPrefix = provider?.id ?: "gogoanime"
            val fallbackEpisodes = (1..count).map { ep ->
                EpisodeInfo(
                    episodeId = "$providerPrefix-$title-ep-$ep",
                    episodeNumber = ep,
                    title = "Episode $ep",
                    thumbnailUrl = null,
                    isFiller = false
                )
            }
            episodeCache[cacheKey] = fallbackEpisodes
            Result.success(fallbackEpisodes)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    open suspend fun searchProviderTitles(
        query: String,
        provider: ProviderConfig?
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        try {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return@withContext Result.success(emptyList())

            if (provider != null) {
                val results = scraperEngine.searchAnime(provider, trimmed)
                if (results.isNotEmpty()) {
                    return@withContext Result.success(results.map { it.title })
                }
            }

            val fallbackMatches = listOf(
                trimmed,
                "$trimmed (TV)",
                "$trimmed (Sub)",
                "$trimmed (Dub)",
                "$trimmed Season 1"
            ).distinct()

            Result.success(fallbackMatches)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    open suspend fun getSniffedStream(
        provider: ProviderConfig?,
        episodeIdOrUrl: String
    ): Result<SniffedStream> = withContext(Dispatchers.IO) {
        try {
            if (provider == null) {
                return@withContext Result.failure(IllegalStateException("No active source provider selected."))
            }

            if (streamExtractor != null) {
                return@withContext streamExtractor.extractSniffedStream(provider, episodeIdOrUrl)
            }

            val jsoupSource = scraperEngine.extractStreamSource(provider, episodeIdOrUrl)
            if (jsoupSource != null && jsoupSource.url.isNotBlank() && !jsoupSource.isFallback) {
                val normalizedHeaders = WebViewStreamExtractor.buildCapturedHeaders(
                    requestHeaders = jsoupSource.headers,
                    fallbackHeaders = provider.headers,
                    pageUrl = episodeIdOrUrl,
                    userAgent = WebViewStreamExtractor.DEFAULT_USER_AGENT
                )
                return@withContext Result.success(jsoupSource.toSniffedStream().copy(headers = normalizedHeaders))
            }

            Result.failure(
                IllegalStateException("Unable to extract a playable stream from ${provider.name} for $episodeIdOrUrl.")
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    open suspend fun getVideoSource(
        provider: ProviderConfig?,
        episodeIdOrUrl: String
    ): Result<VideoSource> = getSniffedStream(provider, episodeIdOrUrl).map { it.toVideoSource() }
}
