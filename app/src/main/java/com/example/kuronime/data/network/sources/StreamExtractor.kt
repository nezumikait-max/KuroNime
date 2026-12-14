package com.example.kuronime.data.network.sources

import android.content.Context
import com.example.kuronime.data.model.ProviderConfig
import com.example.kuronime.data.model.SniffedStream
import com.example.kuronime.data.model.VideoSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class StreamExtractor(
    private val context: Context,
    private val scraperEngine: SourceScraperEngine = SourceScraperEngine(),
    private val webViewStreamExtractor: WebViewStreamExtractor = WebViewStreamExtractor(context)
) {
    suspend fun extractSniffedStream(
        provider: ProviderConfig,
        episodeUrl: String
    ): Result<SniffedStream> = withContext(Dispatchers.IO) {
        try {
            val resolvedEpisodeUrl = scraperEngine.resolveUrl(
                rawPath = episodeUrl,
                baseUrl = provider.baseUrl,
                providerBaseUrl = provider.baseUrl
            )

            // 1. Fast regex / Jsoup / JSON extraction for direct .m3u8 or .mp4 streams
            val extractionAttempt = scraperEngine.extractAllStreamSourcesDetailed(provider, resolvedEpisodeUrl)
            val extractedSources = extractionAttempt.sources

            val directSource = extractedSources.firstOrNull { source ->
                !source.isFallback && WebViewStreamExtractor.isPlayableMediaUrl(source.url)
            }
            if (directSource != null) {
                val normalizedHeaders = WebViewStreamExtractor.buildCapturedHeaders(
                    requestHeaders = directSource.headers,
                    fallbackHeaders = provider.headers,
                    pageUrl = resolvedEpisodeUrl,
                    userAgent = WebViewStreamExtractor.DEFAULT_USER_AGENT
                )
                return@withContext Result.success(
                    SniffedStream(
                        streamUrl = directSource.url,
                        headers = normalizedHeaders,
                        subtitles = directSource.subtitles,
                        isM3u8 = directSource.url.contains(".m3u8", ignoreCase = true),
                        quality = directSource.quality,
                        serverName = directSource.serverName ?: provider.name
                    )
                )
            }

            // 2. Off-screen WebView .m3u8 / .mp4 / .vtt / .srt request-interception sniffer
            val iframeOrFirstSource = extractedSources.firstOrNull { !it.isFallback && it.url.isNotBlank() }
            val targetUrl = iframeOrFirstSource?.url ?: resolvedEpisodeUrl

            if (!provider.useWebViewSniffer) {
                val reason = extractionAttempt.errorMessage
                    ?: "No direct .m3u8/.mp4 stream found and WebView sniffer is disabled for ${provider.name}."
                return@withContext Result.failure(IllegalStateException(reason))
            }

            val snifferHeaders = provider.headers.toMutableMap().apply {
                if (keys.none { it.equals("Referer", ignoreCase = true) }) {
                    put("Referer", if (iframeOrFirstSource != null) resolvedEpisodeUrl else provider.baseUrl)
                }
                if (keys.none { it.equals("User-Agent", ignoreCase = true) }) {
                    put("User-Agent", WebViewStreamExtractor.DEFAULT_USER_AGENT)
                }
            }

            val sniffed = webViewStreamExtractor.sniffStream(
                url = targetUrl,
                headers = snifferHeaders,
                timeoutMs = 15_000L
            )

            if (sniffed != null && sniffed.streamUrl.isNotBlank()) {
                val mergedSubtitles = (sniffed.subtitles + extractedSources.flatMap { it.subtitles })
                    .distinctBy { it.url.lowercase() }
                val finalHeaders = WebViewStreamExtractor.buildCapturedHeaders(
                    requestHeaders = sniffed.headers,
                    fallbackHeaders = snifferHeaders,
                    pageUrl = targetUrl,
                    userAgent = WebViewStreamExtractor.DEFAULT_USER_AGENT
                )
                return@withContext Result.success(
                    sniffed.copy(
                        headers = finalHeaders,
                        subtitles = mergedSubtitles
                    )
                )
            }

            val detailedError = when {
                extractionAttempt.isCloudflareChallenge ->
                    "Blocked by Cloudflare challenge on ${extractionAttempt.requestedUrl ?: targetUrl} (HTTP ${extractionAttempt.httpStatus ?: 403})."
                !extractionAttempt.errorMessage.isNullOrBlank() ->
                    "${extractionAttempt.errorMessage} WebView sniffer also timed out (15s) on $targetUrl."
                else ->
                    "No .m3u8 or .mp4 stream intercepted within 15s from $targetUrl."
            }
            Result.failure(IllegalStateException(detailedError))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun extractStream(
        provider: ProviderConfig,
        episodeUrl: String
    ): Result<VideoSource> = extractSniffedStream(provider, episodeUrl).map { it.toVideoSource() }

    suspend fun renderJsPageHtml(
        url: String,
        headers: Map<String, String> = emptyMap(),
        timeoutMs: Long = 10_000L
    ): String? = webViewStreamExtractor.renderPageHtml(url, headers, timeoutMs)
}
