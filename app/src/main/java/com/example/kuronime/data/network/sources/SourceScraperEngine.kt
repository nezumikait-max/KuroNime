package com.example.kuronime.data.network.sources

import com.example.kuronime.data.model.ProviderConfig
import com.example.kuronime.data.model.SubtitleTrack
import com.example.kuronime.data.model.VideoSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.net.URI
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class SearchResult(
    val title: String,
    val url: String
)

data class ScrapedEpisode(
    val episodeNumber: Int,
    val url: String,
    val title: String? = null
)

data class HttpFetchResult(
    val url: String,
    val statusCode: Int,
    val body: String? = null,
    val contentType: String? = null,
    val errorMessage: String? = null,
    val isCloudflareChallenge: Boolean = false
) {
    val isSuccessful: Boolean
        get() = statusCode in 200..299 && body != null && !isCloudflareChallenge
}

data class SearchScrapeResult(
    val requestedUrl: String?,
    val httpStatus: Int?,
    val results: List<SearchResult> = emptyList(),
    val errorMessage: String? = null,
    val isCloudflareChallenge: Boolean = false
)

data class EpisodeScrapeResult(
    val requestedUrl: String?,
    val httpStatus: Int?,
    val episodes: List<ScrapedEpisode> = emptyList(),
    val errorMessage: String? = null,
    val isCloudflareChallenge: Boolean = false,
    val usedWebViewFallback: Boolean = false
)

data class StreamExtractionAttempt(
    val requestedUrl: String?,
    val httpStatus: Int?,
    val sources: List<VideoSource> = emptyList(),
    val errorMessage: String? = null,
    val isCloudflareChallenge: Boolean = false
)

class SourceScraperEngine(
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder().build()
) {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

    private val clientWithTimeouts: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    suspend fun searchAnime(
        provider: ProviderConfig,
        query: String
    ): List<SearchResult> = searchAnimeDetailed(provider, query).results

    suspend fun searchAnimeDetailed(
        provider: ProviderConfig,
        query: String
    ): SearchScrapeResult = withContext(Dispatchers.IO) {
        withTimeoutOrNull(12_000L) {
            try {
                val encodedQuery = URLEncoder.encode(query.trim(), "UTF-8")
                val candidateUrls = buildSearchCandidateUrls(provider, encodedQuery)
                if (candidateUrls.isEmpty()) {
                    return@withTimeoutOrNull SearchScrapeResult(
                        requestedUrl = null,
                        httpStatus = null,
                        errorMessage = "Source '${provider.name}' has no valid baseUrl or searchPath configured."
                    )
                }

                var lastAttempt: HttpFetchResult? = null
                var cloudflareAttempt: HttpFetchResult? = null

                for (url in candidateUrls) {
                    val resp = fetchResponseDetailed(url, provider.headers)
                    lastAttempt = resp
                    if (resp.isCloudflareChallenge) {
                        cloudflareAttempt = resp
                        continue
                    }
                    if (!resp.isSuccessful || resp.body == null) continue

                    val parsedResults = if (isJson(resp.body, resp.contentType)) {
                        parseJsonSearchResults(resp.body, provider, url)
                    } else {
                        parseSearchResults(resp.body, provider, url)
                    }

                    if (parsedResults.isNotEmpty()) {
                        return@withTimeoutOrNull SearchScrapeResult(
                            requestedUrl = url,
                            httpStatus = resp.statusCode,
                            results = parsedResults
                        )
                    }
                }

                val reportAttempt = cloudflareAttempt ?: lastAttempt
                val errorMsg = when {
                    cloudflareAttempt != null ->
                        cloudflareAttempt.errorMessage
                            ?: "Blocked by Cloudflare challenge (HTTP ${cloudflareAttempt.statusCode}) on ${cloudflareAttempt.url}"
                    reportAttempt != null && reportAttempt.statusCode !in 200..299 ->
                        reportAttempt.errorMessage
                            ?: "HTTP ${reportAttempt.statusCode} when requesting ${reportAttempt.url}"
                    reportAttempt != null ->
                        "0 search results matched for \"$query\" on ${reportAttempt.url} (selector: ${provider.selectors?.searchResultItem ?: "default"})."
                    else ->
                        "Search failed for \"$query\" on ${provider.name}."
                }

                SearchScrapeResult(
                    requestedUrl = reportAttempt?.url ?: candidateUrls.firstOrNull(),
                    httpStatus = reportAttempt?.statusCode,
                    results = emptyList(),
                    errorMessage = errorMsg,
                    isCloudflareChallenge = cloudflareAttempt != null
                )
            } catch (e: Exception) {
                SearchScrapeResult(
                    requestedUrl = null,
                    httpStatus = null,
                    results = emptyList(),
                    errorMessage = e.message ?: "Unexpected search error"
                )
            }
        } ?: SearchScrapeResult(
            requestedUrl = null,
            httpStatus = null,
            results = emptyList(),
            errorMessage = "Search timed out after 12s for ${provider.name}."
        )
    }

    private fun buildSearchCandidateUrls(provider: ProviderConfig, encodedQuery: String): List<String> {
        val candidateUrls = mutableListOf<String>()
        val searchPath = provider.effectiveSearchPath()

        if (!searchPath.isNullOrBlank()) {
            val formattedPath = searchPath.replace("{query}", encodedQuery)
            val resolved = resolveUrl(formattedPath, provider.baseUrl, provider.baseUrl)
            if (resolved.isNotBlank() && !candidateUrls.contains(resolved)) {
                candidateUrls.add(resolved)
            }
        }

        if (!provider.searchUrl.isNullOrBlank()) {
            val formatted = provider.searchUrl.replace("{query}", encodedQuery)
            val resolved = resolveUrl(formatted, provider.baseUrl, provider.baseUrl)
            if (resolved.isNotBlank() && !candidateUrls.contains(resolved)) {
                candidateUrls.add(resolved)
            }
        }

        if (candidateUrls.isEmpty() && provider.baseUrl.isNotBlank()) {
            val defaultUrl = resolveUrl(encodedQuery, provider.baseUrl.trimEnd('/') + "/", provider.baseUrl)
            if (defaultUrl.isNotBlank()) candidateUrls.add(defaultUrl)
        }

        for (mirror in provider.mirrors) {
            if (mirror.isBlank()) continue
            val mirrorUrl = if (!searchPath.isNullOrBlank()) {
                resolveUrl(searchPath.replace("{query}", encodedQuery), mirror, mirror)
            } else {
                resolveUrl(encodedQuery, mirror.trimEnd('/') + "/", mirror)
            }
            if (mirrorUrl.isNotBlank() && !candidateUrls.contains(mirrorUrl)) {
                candidateUrls.add(mirrorUrl)
            }
        }

        return candidateUrls
    }

    fun parseSearchResults(
        html: String,
        provider: ProviderConfig,
        baseUrl: String = provider.baseUrl
    ): List<SearchResult> {
        val doc = Jsoup.parse(html, baseUrl)
        val selectors = provider.selectors

        val itemSelector = selectors?.searchResultItem ?: "ul.items li, .film_list-main .flw-item, .search-result li"
        val titleSelector = selectors?.searchResultTitle ?: "p.name a, .film-name a, a"
        val urlSelector = selectors?.searchResultUrl ?: titleSelector
        val urlAttr = selectors?.searchResultUrlAttr ?: "href"

        val items = doc.select(itemSelector)
        if (items.isEmpty()) {
            // Avoid matching random navigation links when a specific selector was configured and returned 0 matches
            if (!selectors?.searchResultItem.isNullOrBlank()) {
                return emptyList()
            }
        }

        val results = mutableListOf<SearchResult>()
        val elementsToIterate = if (items.isNotEmpty()) items else doc.select("a[href]")

        for (item in elementsToIterate) {
            val titleElem = if (items.isNotEmpty()) item.selectFirst(titleSelector) ?: item else item
            val urlElem = if (items.isNotEmpty()) item.selectFirst(urlSelector) ?: item else item

            val title = titleElem.text().takeIf { it.isNotBlank() }
                ?: titleElem.attr("title").takeIf { it.isNotBlank() }
                ?: titleElem.attr("alt").takeIf { it.isNotBlank() }
                ?: continue

            val rawUrl = when (urlAttr) {
                "absUrl", "abs:href" -> urlElem.absUrl("href").ifBlank { urlElem.attr("href") }
                else -> urlElem.attr(urlAttr).ifBlank { urlElem.attr("href") }
            }

            if (rawUrl.isBlank() || rawUrl.startsWith("#") || rawUrl.startsWith("javascript:", ignoreCase = true)) {
                continue
            }

            val fullUrl = resolveUrl(rawUrl, baseUrl, provider.baseUrl)
            if (fullUrl.isNotBlank()) {
                results.add(SearchResult(title = title.trim(), url = fullUrl))
            }
        }

        return results.distinctBy { it.url }
    }

    fun parseJsonSearchResults(
        jsonText: String,
        provider: ProviderConfig,
        baseUrl: String = provider.baseUrl
    ): List<SearchResult> {
        val results = mutableListOf<SearchResult>()
        try {
            val rootElement = json.parseToJsonElement(jsonText)
            val arrayElement = findJsonArray(rootElement, listOf("results", "data", "items", "anime", "shows", "documents", "list"))
                ?: return emptyList()

            for (item in arrayElement) {
                if (item !is JsonObject) continue
                val title = extractTitleFromJson(item) ?: continue
                val rawIdOrUrl = extractStringFromJson(item, listOf("id", "url", "link", "slug", "episodeId", "animeId", "session")) ?: continue
                if (rawIdOrUrl.isBlank()) continue

                val fullUrl = buildAnimeUrl(rawIdOrUrl, provider, baseUrl)
                results.add(SearchResult(title = title.trim(), url = fullUrl))
            }
        } catch (_: Exception) {
        }
        return results.distinctBy { it.url }
    }

    suspend fun fetchEpisodes(
        provider: ProviderConfig,
        animeUrl: String
    ): List<ScrapedEpisode> = fetchEpisodesDetailed(provider, animeUrl).episodes

    suspend fun fetchEpisodesDetailed(
        provider: ProviderConfig,
        animeUrl: String,
        jsHtmlRenderer: (suspend (String, Map<String, String>) -> String?)? = null
    ): EpisodeScrapeResult = withContext(Dispatchers.IO) {
        withTimeoutOrNull(18_000L) {
            try {
                val candidateUrls = mutableListOf<String>()

                val targetUrl = if (animeUrl.startsWith("http://") || animeUrl.startsWith("https://")) {
                    animeUrl
                } else {
                    val template = provider.episodesUrl
                    if (!template.isNullOrBlank() && template.contains("{id}")) {
                        template.replace("{id}", URLEncoder.encode(animeUrl, "UTF-8"))
                    } else {
                        resolveUrl(animeUrl, provider.baseUrl, provider.baseUrl)
                    }
                }
                if (targetUrl.isNotBlank()) candidateUrls.add(targetUrl)

                for (mirror in provider.mirrors) {
                    if (mirror.isNotBlank() && !animeUrl.startsWith("http://") && !animeUrl.startsWith("https://")) {
                        val mirrorUrl = resolveUrl(animeUrl, mirror, mirror)
                        if (mirrorUrl.isNotBlank() && !candidateUrls.contains(mirrorUrl)) {
                            candidateUrls.add(mirrorUrl)
                        }
                    }
                }

                var lastAttempt: HttpFetchResult? = null
                var cloudflareAttempt: HttpFetchResult? = null

                for (url in candidateUrls) {
                    val resp = fetchResponseDetailed(url, provider.headers)
                    lastAttempt = resp
                    if (resp.isCloudflareChallenge) {
                        cloudflareAttempt = resp
                        continue
                    }
                    if (!resp.isSuccessful || resp.body == null) continue

                    val parsedEpisodes = if (isJson(resp.body, resp.contentType)) {
                        parseJsonEpisodes(resp.body, provider, url)
                    } else {
                        parseEpisodes(resp.body, provider, url)
                    }

                    if (parsedEpisodes.isNotEmpty()) {
                        return@withTimeoutOrNull EpisodeScrapeResult(
                            requestedUrl = url,
                            httpStatus = resp.statusCode,
                            episodes = parsedEpisodes
                        )
                    }
                }

                // If JS-rendered episode list & useWebViewSniffer enabled, try rendering DOM via WebView
                if (provider.useWebViewSniffer && jsHtmlRenderer != null && targetUrl.startsWith("http")) {
                    val renderedHtml = jsHtmlRenderer(targetUrl, provider.headers)
                    if (!renderedHtml.isNullOrBlank()) {
                        val jsEpisodes = parseEpisodes(renderedHtml, provider, targetUrl)
                        if (jsEpisodes.isNotEmpty()) {
                            return@withTimeoutOrNull EpisodeScrapeResult(
                                requestedUrl = targetUrl,
                                httpStatus = lastAttempt?.statusCode ?: 200,
                                episodes = jsEpisodes,
                                usedWebViewFallback = true
                            )
                        }
                    }
                }

                val reportAttempt = cloudflareAttempt ?: lastAttempt
                val errorMsg = when {
                    cloudflareAttempt != null ->
                        cloudflareAttempt.errorMessage
                            ?: "Blocked by Cloudflare challenge (HTTP ${cloudflareAttempt.statusCode}) on ${cloudflareAttempt.url}"
                    reportAttempt != null && reportAttempt.statusCode !in 200..299 ->
                        reportAttempt.errorMessage
                            ?: "HTTP ${reportAttempt.statusCode} fetching episodes from ${reportAttempt.url}"
                    else ->
                        "0 episodes matched on ${reportAttempt?.url ?: targetUrl} (selector: ${provider.selectors?.episodeListItem ?: "default"})."
                }

                EpisodeScrapeResult(
                    requestedUrl = reportAttempt?.url ?: targetUrl,
                    httpStatus = reportAttempt?.statusCode,
                    episodes = emptyList(),
                    errorMessage = errorMsg,
                    isCloudflareChallenge = cloudflareAttempt != null
                )
            } catch (e: Exception) {
                EpisodeScrapeResult(
                    requestedUrl = animeUrl,
                    httpStatus = null,
                    episodes = emptyList(),
                    errorMessage = e.message ?: "Unexpected error fetching episodes"
                )
            }
        } ?: EpisodeScrapeResult(
            requestedUrl = animeUrl,
            httpStatus = null,
            episodes = emptyList(),
            errorMessage = "Episode fetch timed out after 18s."
        )
    }

    fun parseEpisodes(
        html: String,
        provider: ProviderConfig,
        baseUrl: String = provider.baseUrl
    ): List<ScrapedEpisode> {
        val doc = Jsoup.parse(html, baseUrl)
        val selectors = provider.selectors

        val itemSelector = selectors?.episodeListItem ?: "#episode_related li a, .detail-infor-content .ep-item, ul.episodes li a, .episode-list a"
        val numberAttr = selectors?.episodeNumberAttr ?: "text"
        val urlAttr = selectors?.episodeUrlAttr ?: "href"

        val items = doc.select(itemSelector)
        val episodes = mutableListOf<ScrapedEpisode>()

        for ((index, item) in items.withIndex()) {
            val rawNumberStr = when {
                numberAttr == "text" -> item.text()
                numberAttr.startsWith("attr:") -> item.attr(numberAttr.removePrefix("attr:"))
                else -> item.attr(numberAttr).ifBlank { item.text() }
            }

            val parsedEpNum = parseEpisodeNumber(rawNumberStr) ?: (index + 1)
            val rawUrl = item.attr(urlAttr).ifBlank { item.attr("href") }.ifBlank { item.absUrl("href") }
            if (rawUrl.isBlank() || rawUrl.startsWith("#") || rawUrl.startsWith("javascript:", ignoreCase = true)) {
                continue
            }

            val fullUrl = resolveUrl(rawUrl, baseUrl, provider.baseUrl)
            if (fullUrl.isBlank()) continue
            val title = item.text().takeIf { it.isNotBlank() } ?: "Episode $parsedEpNum"

            episodes.add(
                ScrapedEpisode(
                    episodeNumber = parsedEpNum,
                    url = fullUrl,
                    title = title
                )
            )
        }

        return episodes.sortedBy { it.episodeNumber }.distinctBy { it.episodeNumber }
    }

    fun parseJsonEpisodes(
        jsonText: String,
        provider: ProviderConfig,
        baseUrl: String = provider.baseUrl
    ): List<ScrapedEpisode> {
        val episodes = mutableListOf<ScrapedEpisode>()
        try {
            val rootElement = json.parseToJsonElement(jsonText)
            val arrayElement = findJsonArray(rootElement, listOf("episodes", "data", "items", "episodeList", "results", "list"))
                ?: return emptyList()

            for ((index, item) in arrayElement.withIndex()) {
                if (item !is JsonObject) continue
                val rawNumberStr = extractStringFromJson(item, listOf("number", "episode", "ep", "episodeNumber", "num", "title"))
                val epNum = parseEpisodeNumber(rawNumberStr ?: "") ?: (index + 1)

                val rawIdOrUrl = extractStringFromJson(item, listOf("id", "url", "link", "episodeId", "download", "session")) ?: continue
                if (rawIdOrUrl.isBlank()) continue

                val fullUrl = buildEpisodeStreamUrl(rawIdOrUrl, provider, baseUrl)
                val title = extractStringFromJson(item, listOf("title", "name", "header")) ?: "Episode $epNum"

                episodes.add(
                    ScrapedEpisode(
                        episodeNumber = epNum,
                        url = fullUrl,
                        title = title
                    )
                )
            }
        } catch (_: Exception) {
        }
        return episodes.sortedBy { it.episodeNumber }.distinctBy { it.episodeNumber }
    }

    suspend fun extractStreamSource(
        provider: ProviderConfig,
        episodeUrl: String
    ): VideoSource? = withContext(Dispatchers.IO) {
        extractAllStreamSources(provider, episodeUrl).firstOrNull()
    }

    suspend fun extractAllStreamSources(
        provider: ProviderConfig,
        episodeUrl: String
    ): List<VideoSource> = extractAllStreamSourcesDetailed(provider, episodeUrl).sources

    suspend fun extractAllStreamSourcesDetailed(
        provider: ProviderConfig,
        episodeUrl: String
    ): StreamExtractionAttempt = withContext(Dispatchers.IO) {
        withTimeoutOrNull(10_000L) {
            try {
                val candidateUrls = mutableListOf<String>()

                if (episodeUrl.startsWith("http://") || episodeUrl.startsWith("https://")) {
                    candidateUrls.add(episodeUrl)
                } else {
                    val template = provider.streamUrl
                    if (!template.isNullOrBlank()) {
                        val formatted = template.replace("{episodeId}", URLEncoder.encode(episodeUrl, "UTF-8"))
                            .replace("{id}", URLEncoder.encode(episodeUrl, "UTF-8"))
                        candidateUrls.add(resolveUrl(formatted, provider.baseUrl, provider.baseUrl))
                    } else {
                        candidateUrls.add(resolveUrl(episodeUrl, provider.baseUrl, provider.baseUrl))
                    }
                }

                for (mirror in provider.mirrors) {
                    if (mirror.isNotBlank() && !episodeUrl.startsWith("http://") && !episodeUrl.startsWith("https://")) {
                        val mirrorStreamUrl = resolveUrl(episodeUrl, mirror, mirror)
                        if (mirrorStreamUrl.isNotBlank() && !candidateUrls.contains(mirrorStreamUrl)) {
                            candidateUrls.add(mirrorStreamUrl)
                        }
                    }
                }

                val extractedSources = mutableListOf<VideoSource>()
                var lastAttempt: HttpFetchResult? = null
                var cloudflareAttempt: HttpFetchResult? = null

                for (targetUrl in candidateUrls) {
                    val response = fetchResponseDetailed(targetUrl, provider.headers)
                    lastAttempt = response
                    if (response.isCloudflareChallenge) {
                        cloudflareAttempt = response
                        continue
                    }
                    if (!response.isSuccessful || response.body == null) continue

                    val responseText = response.body
                    val contentType = response.contentType

                    if (isJson(responseText, contentType)) {
                        val jsonSources = parseJsonStreamSources(responseText, provider, targetUrl)
                        if (jsonSources.isNotEmpty()) {
                            extractedSources.addAll(jsonSources)
                            break
                        }
                    } else {
                        val htmlSource = parseStreamSource(responseText, provider, targetUrl)
                        if (htmlSource != null) {
                            val isDirectStream = WebViewStreamExtractor.isPlayableMediaUrl(htmlSource.url)
                            if (isDirectStream) {
                                extractedSources.add(htmlSource)
                                break
                            } else {
                                // Try resolving embedded iframe page via fast HTTP/Jsoup first
                                val deepExtracted = extractFromEmbedUrl(htmlSource.url, provider, targetUrl)
                                if (deepExtracted != null) {
                                    extractedSources.add(deepExtracted)
                                    break
                                } else {
                                    // Keep the iframe URL so WebView sniffer can load it directly
                                    extractedSources.add(htmlSource)
                                    break
                                }
                            }
                        }
                    }
                }

                val reportAttempt = cloudflareAttempt ?: lastAttempt
                val errorMsg = if (extractedSources.isEmpty()) {
                    when {
                        cloudflareAttempt != null ->
                            cloudflareAttempt.errorMessage
                                ?: "Blocked by Cloudflare challenge (HTTP ${cloudflareAttempt.statusCode}) on ${cloudflareAttempt.url}"
                        reportAttempt != null && reportAttempt.statusCode !in 200..299 ->
                            reportAttempt.errorMessage
                                ?: "HTTP ${reportAttempt.statusCode} requesting ${reportAttempt.url}"
                        else ->
                            "No direct stream or video iframe found in static HTML on ${reportAttempt?.url ?: candidateUrls.firstOrNull()}."
                    }
                } else {
                    null
                }

                StreamExtractionAttempt(
                    requestedUrl = reportAttempt?.url ?: candidateUrls.firstOrNull(),
                    httpStatus = reportAttempt?.statusCode,
                    sources = extractedSources,
                    errorMessage = errorMsg,
                    isCloudflareChallenge = cloudflareAttempt != null
                )
            } catch (e: Exception) {
                StreamExtractionAttempt(
                    requestedUrl = episodeUrl,
                    httpStatus = null,
                    sources = emptyList(),
                    errorMessage = e.message ?: "Error extracting stream sources"
                )
            }
        } ?: StreamExtractionAttempt(
            requestedUrl = episodeUrl,
            httpStatus = null,
            sources = emptyList(),
            errorMessage = "Static stream extraction timed out after 10s."
        )
    }

    fun parseStreamSource(
        html: String,
        provider: ProviderConfig,
        baseUrl: String = provider.baseUrl
    ): VideoSource? {
        val doc = Jsoup.parse(html, baseUrl)
        val selectors = provider.selectors
        val subtitles = extractSubtitlesFromHtml(doc, html, baseUrl, provider.baseUrl)

        val videoSource = doc.select("video source[src], video[src], video source[data-src], video[data-src]").firstOrNull()
        val videoUrl = videoSource?.let {
            it.attr("src").ifBlank { it.attr("data-src") }.ifBlank { it.absUrl("src") }
        }
        if (!videoUrl.isNullOrBlank()) {
            val fullVideoUrl = cleanAndResolveUrl(videoUrl, baseUrl, provider.baseUrl)
            if (fullVideoUrl.isNotBlank()) {
                return VideoSource(
                    url = fullVideoUrl,
                    isM3u8 = fullVideoUrl.contains(".m3u8", ignoreCase = true),
                    headers = provider.headers,
                    subtitles = subtitles
                )
            }
        }

        val dataAttrElems = doc.select("[data-src*=.m3u8], [data-src*=.mp4], [data-url*=.m3u8], [data-url*=.mp4], [data-file*=.m3u8], [data-file*=.mp4], [data-stream*=.m3u8], [data-stream*=.mp4]")
        for (elem in dataAttrElems) {
            val rawUrl = elem.attr("data-src")
                .ifBlank { elem.attr("data-url") }
                .ifBlank { elem.attr("data-file") }
                .ifBlank { elem.attr("data-stream") }
                .ifBlank { elem.attr("data-video") }
            if (rawUrl.isNotBlank()) {
                val fullUrl = cleanAndResolveUrl(rawUrl, baseUrl, provider.baseUrl)
                if (WebViewStreamExtractor.isPlayableMediaUrl(fullUrl)) {
                    return VideoSource(
                        url = fullUrl,
                        isM3u8 = fullUrl.contains(".m3u8", ignoreCase = true),
                        headers = provider.headers,
                        subtitles = subtitles
                    )
                }
            }
        }

        val streamRegex = Regex("""(https?:\\?/\\?/[^\s"'<>]+\.(?:m3u8|mp4)(?:\?[^\s"'<>]*)?)""", RegexOption.IGNORE_CASE)
        val scriptElements = doc.select("script")
        for (script in scriptElements) {
            val scriptData = script.data()
            for (match in streamRegex.findAll(scriptData)) {
                val matchedUrl = cleanAndResolveUrl(match.groupValues[1], baseUrl, provider.baseUrl)
                if (WebViewStreamExtractor.isPlayableMediaUrl(matchedUrl)) {
                    return VideoSource(
                        url = matchedUrl,
                        isM3u8 = matchedUrl.contains(".m3u8", ignoreCase = true),
                        headers = provider.headers,
                        subtitles = subtitles
                    )
                }
            }
        }

        for (htmlMatch in streamRegex.findAll(html)) {
            val matchedUrl = cleanAndResolveUrl(htmlMatch.groupValues[1], baseUrl, provider.baseUrl)
            if (WebViewStreamExtractor.isPlayableMediaUrl(matchedUrl)) {
                return VideoSource(
                    url = matchedUrl,
                    isM3u8 = matchedUrl.contains(".m3u8", ignoreCase = true),
                    headers = provider.headers,
                    subtitles = subtitles
                )
            }
        }

        val iframeSelector = selectors?.videoIframeOrSource ?: "iframe, #player iframe, .play-video iframe, iframe[data-src]"
        val iframeElems = doc.select(iframeSelector)
        for (iframeElem in iframeElems) {
            val iframeSrc = iframeElem.attr("src")
                .ifBlank { iframeElem.attr("data-src") }
                .ifBlank { iframeElem.attr("data-video") }
                .ifBlank { iframeElem.absUrl("src") }
            if (iframeSrc.isNotBlank() && !iframeSrc.startsWith("about:", ignoreCase = true)) {
                val fullIframeUrl = cleanAndResolveUrl(iframeSrc, baseUrl, provider.baseUrl)
                if (fullIframeUrl.isNotBlank() && !WebViewStreamExtractor.isAdOrTrackerUrl(fullIframeUrl)) {
                    return VideoSource(
                        url = fullIframeUrl,
                        isM3u8 = fullIframeUrl.contains(".m3u8", ignoreCase = true),
                        headers = provider.headers,
                        serverName = "Iframe Embed",
                        subtitles = subtitles
                    )
                }
            }
        }

        return null
    }

    private fun extractSubtitlesFromHtml(
        doc: org.jsoup.nodes.Document,
        rawHtml: String,
        baseUrl: String,
        providerBaseUrl: String
    ): List<SubtitleTrack> {
        val tracks = mutableListOf<SubtitleTrack>()
        doc.select("track[src]").forEach { trackElem ->
            val src = trackElem.attr("src").ifBlank { trackElem.absUrl("src") }
            if (src.isNotBlank()) {
                val resolved = cleanAndResolveUrl(src, baseUrl, providerBaseUrl)
                if (WebViewStreamExtractor.isSubtitleUrl(resolved)) {
                    tracks.add(
                        WebViewStreamExtractor.inferSubtitleTrack(
                            url = resolved,
                            explicitLang = trackElem.attr("srclang"),
                            explicitLabel = trackElem.attr("label")
                        )
                    )
                }
            }
        }
        val subtitleRegex = Regex("""(https?:\\?/\\?/[^\s"'<>]+\.(?:vtt|srt)(?:\?[^\s"'<>]*)?)""", RegexOption.IGNORE_CASE)
        subtitleRegex.findAll(rawHtml).forEach { match ->
            val resolved = cleanAndResolveUrl(match.groupValues[1], baseUrl, providerBaseUrl)
            if (WebViewStreamExtractor.isSubtitleUrl(resolved) && tracks.none { it.url.equals(resolved, ignoreCase = true) }) {
                tracks.add(WebViewStreamExtractor.inferSubtitleTrack(resolved))
            }
        }
        return tracks.distinctBy { it.url.lowercase() }
    }

    fun parseJsonStreamSources(
        jsonText: String,
        provider: ProviderConfig,
        baseUrl: String = provider.baseUrl
    ): List<VideoSource> {
        val sources = mutableListOf<VideoSource>()
        try {
            val rootElement = json.parseToJsonElement(jsonText)
            if (rootElement !is JsonObject) return emptyList()

            val extraHeaders = mutableMapOf<String, String>()
            extraHeaders.putAll(provider.headers)
            val headersObj = rootElement["headers"]
            if (headersObj is JsonObject) {
                for ((k, v) in headersObj) {
                    if (v is JsonPrimitive && v.isString) {
                        extraHeaders[k] = v.content
                    }
                }
            }

            val subtitlesList = mutableListOf<SubtitleTrack>()
            val subsArray = rootElement["subtitles"] as? JsonArray
            if (subsArray != null) {
                for (subItem in subsArray) {
                    if (subItem is JsonObject) {
                        val subUrl = extractStringFromJson(subItem, listOf("url", "file", "src"))
                        val subLang = extractStringFromJson(subItem, listOf("lang", "language", "label")) ?: "English"
                        if (!subUrl.isNullOrBlank()) {
                            val resolvedSub = cleanAndResolveUrl(subUrl, baseUrl, provider.baseUrl)
                            subtitlesList.add(SubtitleTrack(url = resolvedSub, lang = subLang, label = subLang))
                        }
                    }
                }
            }

            val sourcesArray = findJsonArray(rootElement, listOf("sources", "links", "data", "streams", "videos", "results"))
            if (sourcesArray != null) {
                for (item in sourcesArray) {
                    if (item is JsonObject) {
                        val url = extractStringFromJson(item, listOf("url", "file", "src", "link", "stream", "hls")) ?: continue
                        val quality = extractStringFromJson(item, listOf("quality", "label", "resolution", "name")) ?: "auto"
                        val isM3u8 = (item["isM3U8"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull()
                            ?: url.contains(".m3u8", ignoreCase = true)
                        val cleanUrl = cleanAndResolveUrl(url, baseUrl, provider.baseUrl)
                        sources.add(
                            VideoSource(
                                url = cleanUrl,
                                quality = quality,
                                isM3u8 = isM3u8,
                                headers = extraHeaders,
                                serverName = provider.name,
                                subtitles = subtitlesList
                            )
                        )
                    } else if (item is JsonPrimitive && item.isString && item.content.isNotBlank()) {
                        val cleanUrl = cleanAndResolveUrl(item.content, baseUrl, provider.baseUrl)
                        sources.add(
                            VideoSource(
                                url = cleanUrl,
                                quality = "auto",
                                isM3u8 = cleanUrl.contains(".m3u8", ignoreCase = true),
                                headers = extraHeaders,
                                serverName = provider.name,
                                subtitles = subtitlesList
                            )
                        )
                    }
                }
            }

            val topUrl = extractStringFromJson(rootElement, listOf("url", "stream", "file", "link", "embed", "iframe"))
            if (!topUrl.isNullOrBlank() && sources.none { it.url == topUrl }) {
                val cleanUrl = cleanAndResolveUrl(topUrl, baseUrl, provider.baseUrl)
                sources.add(
                    VideoSource(
                        url = cleanUrl,
                        quality = "auto",
                        isM3u8 = cleanUrl.contains(".m3u8", ignoreCase = true),
                        headers = extraHeaders,
                        serverName = provider.name,
                        subtitles = subtitlesList
                    )
                )
            }
        } catch (_: Exception) {
        }
        return sources
    }

    private suspend fun extractFromEmbedUrl(
        embedUrl: String,
        provider: ProviderConfig,
        refererUrl: String = provider.baseUrl
    ): VideoSource? = withContext(Dispatchers.IO) {
        withTimeoutOrNull(6_000L) {
            try {
                val headers = mutableMapOf<String, String>()
                headers.putAll(provider.headers)
                headers["Referer"] = refererUrl
                val response = fetchResponseDetailed(embedUrl, headers)
                if (!response.isSuccessful || response.body == null) return@withTimeoutOrNull null

                if (isJson(response.body, response.contentType)) {
                    val jsonSources = parseJsonStreamSources(response.body, provider, embedUrl)
                    val direct = jsonSources.firstOrNull { WebViewStreamExtractor.isPlayableMediaUrl(it.url) }
                    if (direct != null) return@withTimeoutOrNull direct
                }

                val doc = Jsoup.parse(response.body, embedUrl)
                val subtitles = extractSubtitlesFromHtml(doc, response.body, embedUrl, provider.baseUrl)

                val videoSource = doc.select("video source[src], video[src], video source[data-src], video[data-src]").firstOrNull()
                val videoUrl = videoSource?.let {
                    it.attr("src").ifBlank { it.attr("data-src") }.ifBlank { it.absUrl("src") }
                }
                if (!videoUrl.isNullOrBlank()) {
                    val fullUrl = cleanAndResolveUrl(videoUrl, embedUrl, provider.baseUrl)
                    if (WebViewStreamExtractor.isPlayableMediaUrl(fullUrl)) {
                        return@withTimeoutOrNull VideoSource(
                            url = fullUrl,
                            isM3u8 = fullUrl.contains(".m3u8", ignoreCase = true),
                            headers = headers + ("Referer" to embedUrl),
                            serverName = "${provider.name} (Embed)",
                            subtitles = subtitles
                        )
                    }
                }

                val dataAttrElems = doc.select("[data-src*=.m3u8], [data-src*=.mp4], [data-url*=.m3u8], [data-url*=.mp4], [data-file*=.m3u8], [data-file*=.mp4]")
                for (elem in dataAttrElems) {
                    val rawUrl = elem.attr("data-src").ifBlank { elem.attr("data-url") }.ifBlank { elem.attr("data-file") }
                    if (rawUrl.isNotBlank()) {
                        val fullUrl = cleanAndResolveUrl(rawUrl, embedUrl, provider.baseUrl)
                        if (WebViewStreamExtractor.isPlayableMediaUrl(fullUrl)) {
                            return@withTimeoutOrNull VideoSource(
                                url = fullUrl,
                                isM3u8 = fullUrl.contains(".m3u8", ignoreCase = true),
                                headers = headers + ("Referer" to embedUrl),
                                serverName = "${provider.name} (Embed)",
                                subtitles = subtitles
                            )
                        }
                    }
                }

                val streamRegex = Regex("""(https?:\\?/\\?/[^\s"'<>]+\.(?:m3u8|mp4)(?:\?[^\s"'<>]*)?)""", RegexOption.IGNORE_CASE)
                for (htmlMatch in streamRegex.findAll(response.body)) {
                    val matchedUrl = cleanAndResolveUrl(htmlMatch.groupValues[1], embedUrl, provider.baseUrl)
                    if (WebViewStreamExtractor.isPlayableMediaUrl(matchedUrl)) {
                        return@withTimeoutOrNull VideoSource(
                            url = matchedUrl,
                            isM3u8 = matchedUrl.contains(".m3u8", ignoreCase = true),
                            headers = headers + ("Referer" to embedUrl),
                            serverName = "${provider.name} (Embed Script)",
                            subtitles = subtitles
                        )
                    }
                }
                null
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun extractTitleFromJson(obj: JsonObject): String? {
        val keys = listOf("title", "name", "animeTitle", "title_english", "english", "romaji", "header")
        for (key in keys) {
            val elem = obj[key] ?: continue
            if (elem is JsonPrimitive && elem.isString && elem.content.isNotBlank()) {
                return elem.content
            } else if (elem is JsonObject) {
                val innerKeys = listOf("english", "userPreferred", "romaji", "native")
                for (ik in innerKeys) {
                    val innerElem = elem[ik]
                    if (innerElem is JsonPrimitive && innerElem.isString && innerElem.content.isNotBlank()) {
                        return innerElem.content
                    }
                }
                val firstStr = elem.values.filterIsInstance<JsonPrimitive>().firstOrNull { it.isString && it.content.isNotBlank() }
                if (firstStr != null) return firstStr.content
            }
        }
        return null
    }

    private fun extractStringFromJson(obj: JsonObject, keys: List<String>): String? {
        for (key in keys) {
            val elem = obj[key]
            if (elem is JsonPrimitive && elem.content.isNotBlank()) {
                return elem.content
            }
        }
        return null
    }

    private fun findJsonArray(root: JsonElement, keys: List<String>): JsonArray? {
        if (root is JsonArray) return root
        if (root is JsonObject) {
            for (key in keys) {
                val elem = root[key]
                if (elem is JsonArray) return elem
            }
            for ((_, elem) in root) {
                if (elem is JsonArray) return elem
            }
        }
        return null
    }

    private fun buildAnimeUrl(idOrUrl: String, provider: ProviderConfig, baseUrl: String): String {
        if (idOrUrl.startsWith("http://") || idOrUrl.startsWith("https://")) {
            return idOrUrl
        }
        val template = provider.episodesUrl
        if (!template.isNullOrBlank() && template.contains("{id}")) {
            return template.replace("{id}", URLEncoder.encode(idOrUrl, "UTF-8"))
        }
        return resolveUrl(idOrUrl, baseUrl, provider.baseUrl)
    }

    private fun buildEpisodeStreamUrl(idOrUrl: String, provider: ProviderConfig, baseUrl: String): String {
        if (idOrUrl.startsWith("http://") || idOrUrl.startsWith("https://")) {
            return idOrUrl
        }
        val template = provider.streamUrl
        if (!template.isNullOrBlank()) {
            if (template.contains("{episodeId}")) {
                return template.replace("{episodeId}", URLEncoder.encode(idOrUrl, "UTF-8"))
            }
            if (template.contains("{id}")) {
                return template.replace("{id}", URLEncoder.encode(idOrUrl, "UTF-8"))
            }
        }
        return resolveUrl(idOrUrl, baseUrl, provider.baseUrl)
    }

    private fun isJson(text: String, contentType: String?): Boolean {
        if (contentType?.contains("json", ignoreCase = true) == true) return true
        val trimmed = text.trim()
        return (trimmed.startsWith("{") && trimmed.endsWith("}")) || (trimmed.startsWith("[") && trimmed.endsWith("]"))
    }

    private fun cleanAndResolveUrl(rawUrl: String, baseUrl: String, providerBaseUrl: String): String {
        val unescaped = rawUrl.replace("\\/", "/").trim()
        return resolveUrl(unescaped, baseUrl, providerBaseUrl)
    }

    fun detectCloudflareChallenge(
        statusCode: Int,
        headers: Headers? = null,
        body: String? = null
    ): Boolean {
        val cfMitigated = headers?.get("cf-mitigated")
        if (!cfMitigated.isNullOrBlank() && cfMitigated.contains("challenge", ignoreCase = true)) {
            return true
        }
        val bodySample = body?.take(8_192)?.lowercase().orEmpty()
        val hasChallengeMarkers =
            bodySample.contains("just a moment...") ||
                bodySample.contains("checking your browser") ||
                bodySample.contains("cf-browser-verification") ||
                bodySample.contains("challenges.cloudflare.com") ||
                bodySample.contains("_cf_chl_opt") ||
                bodySample.contains("attention required! | cloudflare") ||
                bodySample.contains("enable javascript and cookies to continue")

        if (hasChallengeMarkers) return true
        val isCfServer = headers?.get("Server")?.contains("cloudflare", ignoreCase = true) == true
        return isCfServer && (statusCode == 403 || statusCode == 503) && bodySample.contains("cloudflare")
    }

    private fun fetchResponseDetailed(url: String, headers: Map<String, String>): HttpFetchResult {
        val requestBuilder = try {
            Request.Builder().url(url)
        } catch (e: Exception) {
            return HttpFetchResult(
                url = url,
                statusCode = -1,
                errorMessage = "Malformed URL '$url': ${e.message}"
            )
        }

        if (headers.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
            requestBuilder.addHeader("User-Agent", WebViewStreamExtractor.DEFAULT_USER_AGENT)
        }
        headers.forEach { (k, v) ->
            if (v.isNotBlank()) requestBuilder.header(k, v)
        }

        return try {
            clientWithTimeouts.newCall(requestBuilder.build()).execute().use { response ->
                val status = response.code
                val contentType = response.header("Content-Type")
                val body = response.body?.string()
                val isCloudflare = detectCloudflareChallenge(status, response.headers, body)
                when {
                    isCloudflare -> HttpFetchResult(
                        url = url,
                        statusCode = status,
                        body = body,
                        contentType = contentType,
                        isCloudflareChallenge = true,
                        errorMessage = "Blocked by Cloudflare challenge (HTTP $status) on $url"
                    )
                    response.isSuccessful && body != null -> HttpFetchResult(
                        url = url,
                        statusCode = status,
                        body = body,
                        contentType = contentType
                    )
                    else -> HttpFetchResult(
                        url = url,
                        statusCode = status,
                        body = body,
                        contentType = contentType,
                        errorMessage = "HTTP $status ${response.message} on $url"
                    )
                }
            }
        } catch (e: Exception) {
            HttpFetchResult(
                url = url,
                statusCode = -1,
                errorMessage = "Network error (${e.javaClass.simpleName}): ${e.message ?: "connection failed"} on $url"
            )
        }
    }

    fun resolveUrl(rawPath: String, baseUrl: String, providerBaseUrl: String = baseUrl): String {
        val trimmed = rawPath.replace("\\/", "/").trim()
        if (trimmed.isBlank()) return ""
        if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            return trimmed
        }

        val effectiveBase = when {
            trimmed.startsWith("?") -> baseUrl.ifBlank { providerBaseUrl }
            trimmed.startsWith("/") && !trimmed.startsWith("//") -> providerBaseUrl.ifBlank { baseUrl }
            else -> baseUrl.ifBlank { providerBaseUrl }
        }.trim()

        if (trimmed.startsWith("//")) {
            val scheme = try {
                URI(effectiveBase).scheme?.takeIf { it.isNotBlank() } ?: "https"
            } catch (_: Exception) {
                "https"
            }
            return "$scheme:$trimmed"
        }

        if (effectiveBase.isBlank()) return trimmed

        return try {
            URI(effectiveBase).resolve(trimmed).toString()
        } catch (_: Exception) {
            try {
                val safePath = trimmed.replace(" ", "%20")
                URI(effectiveBase).resolve(safePath).toString()
            } catch (_: Exception) {
                when {
                    trimmed.startsWith("/") -> effectiveBase.trimEnd('/') + trimmed
                    trimmed.startsWith("?") -> effectiveBase.substringBefore("?") + trimmed
                    else -> effectiveBase.trimEnd('/') + "/" + trimmed
                }
            }
        }
    }

    private fun parseEpisodeNumber(text: String): Int? {
        val digits = Regex("""\d+""").find(text)?.value
        return digits?.toIntOrNull()
    }
}
