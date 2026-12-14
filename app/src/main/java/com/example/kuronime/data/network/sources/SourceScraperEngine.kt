package com.example.kuronime.data.network.sources

import com.example.kuronime.data.model.ProviderConfig
import com.example.kuronime.data.model.SubtitleTrack
import com.example.kuronime.data.model.VideoSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.*
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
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

private data class NetworkResponse(
    val body: String,
    val contentType: String?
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
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .writeTimeout(6, TimeUnit.SECONDS)
            .build()
    }

    suspend fun searchAnime(
        provider: ProviderConfig,
        query: String
    ): List<SearchResult> = withContext(Dispatchers.IO) {
        withTimeoutOrNull(7_000L) {
            try {
                val encodedQuery = URLEncoder.encode(query, "UTF-8")
                val candidateUrls = mutableListOf<String>()

                if (!provider.searchUrl.isNullOrBlank()) {
                    candidateUrls.add(provider.searchUrl.replace("{query}", encodedQuery))
                }

                val searchPath = provider.selectors?.searchPath
                if (!searchPath.isNullOrBlank()) {
                    val pathUrl = if (searchPath.startsWith("http://") || searchPath.startsWith("https://")) {
                        searchPath.replace("{query}", encodedQuery)
                    } else {
                        provider.baseUrl.trimEnd('/') + "/" + searchPath.trimStart('/').replace("{query}", encodedQuery)
                    }
                    if (!candidateUrls.contains(pathUrl)) candidateUrls.add(pathUrl)
                }

                val defaultJsonUrl = provider.baseUrl.trimEnd('/') + "/" + encodedQuery
                if (!candidateUrls.contains(defaultJsonUrl)) candidateUrls.add(defaultJsonUrl)

                for (mirror in provider.mirrors) {
                    if (mirror.isNotBlank()) {
                        val mirrorUrl = mirror.trimEnd('/') + "/" + encodedQuery
                        if (!candidateUrls.contains(mirrorUrl)) candidateUrls.add(mirrorUrl)
                    }
                }

                for (url in candidateUrls) {
                    val resp = fetchResponse(url, provider.headers) ?: continue
                    if (isJson(resp.body, resp.contentType)) {
                        val jsonResults = parseJsonSearchResults(resp.body, provider, url)
                        if (jsonResults.isNotEmpty()) return@withTimeoutOrNull jsonResults
                    } else {
                        val htmlResults = parseSearchResults(resp.body, provider, url)
                        if (htmlResults.isNotEmpty()) return@withTimeoutOrNull htmlResults
                    }
                }
                emptyList()
            } catch (e: Exception) {
                emptyList()
            }
        } ?: emptyList()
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
        val results = mutableListOf<SearchResult>()

        val elementsToIterate = if (items.isNotEmpty()) items else doc.select("a[href]")

        for (item in elementsToIterate) {
            val titleElem = if (items.isNotEmpty()) item.selectFirst(titleSelector) else item
            val urlElem = if (items.isNotEmpty()) item.selectFirst(urlSelector) else item

            val title = titleElem?.text()?.takeIf { it.isNotBlank() }
                ?: titleElem?.attr("title")?.takeIf { it.isNotBlank() }
                ?: titleElem?.attr("alt")?.takeIf { it.isNotBlank() }
                ?: continue

            val rawUrl = if (urlAttr == "absUrl" || urlAttr == "abs:href") {
                urlElem?.absUrl("href")
            } else {
                urlElem?.attr(urlAttr)
            } ?: continue

            if (rawUrl.isBlank()) continue

            val fullUrl = resolveUrl(rawUrl, baseUrl, provider.baseUrl)
            results.add(SearchResult(title = title.trim(), url = fullUrl))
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
        } catch (_: Exception) {}
        return results.distinctBy { it.url }
    }

    suspend fun fetchEpisodes(
        provider: ProviderConfig,
        animeUrl: String
    ): List<ScrapedEpisode> = withContext(Dispatchers.IO) {
        withTimeoutOrNull(7_000L) {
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
                candidateUrls.add(targetUrl)

                for (mirror in provider.mirrors) {
                    if (mirror.isNotBlank() && !animeUrl.startsWith("http://") && !animeUrl.startsWith("https://")) {
                        val mirrorUrl = mirror.trimEnd('/') + "/info/" + animeUrl
                        if (!candidateUrls.contains(mirrorUrl)) candidateUrls.add(mirrorUrl)
                    }
                }

                for (url in candidateUrls) {
                    val resp = fetchResponse(url, provider.headers) ?: continue
                    if (isJson(resp.body, resp.contentType)) {
                        val jsonEpisodes = parseJsonEpisodes(resp.body, provider, url)
                        if (jsonEpisodes.isNotEmpty()) return@withTimeoutOrNull jsonEpisodes
                    } else {
                        val htmlEpisodes = parseEpisodes(resp.body, provider, url)
                        if (htmlEpisodes.isNotEmpty()) return@withTimeoutOrNull htmlEpisodes
                    }
                }
                emptyList()
            } catch (e: Exception) {
                emptyList()
            }
        } ?: emptyList()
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
            val rawUrl = item.attr(urlAttr).ifBlank { item.absUrl("href") }
            if (rawUrl.isBlank()) continue

            val fullUrl = resolveUrl(rawUrl, baseUrl, provider.baseUrl)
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
        } catch (_: Exception) {}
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
    ): List<VideoSource> = withContext(Dispatchers.IO) {
        withTimeoutOrNull(8_000L) {
            try {
                val candidateUrls = mutableListOf<String>()

                if (episodeUrl.startsWith("http://") || episodeUrl.startsWith("https://")) {
                    candidateUrls.add(episodeUrl)
                } else {
                    val template = provider.streamUrl
                    if (!template.isNullOrBlank()) {
                        val formatted = template.replace("{episodeId}", URLEncoder.encode(episodeUrl, "UTF-8"))
                            .replace("{id}", URLEncoder.encode(episodeUrl, "UTF-8"))
                        candidateUrls.add(formatted)
                    } else {
                        candidateUrls.add(resolveUrl(episodeUrl, provider.baseUrl, provider.baseUrl))
                    }
                }

                for (mirror in provider.mirrors) {
                    if (mirror.isNotBlank() && !episodeUrl.startsWith("http://") && !episodeUrl.startsWith("https://")) {
                        val mirrorStreamUrl = mirror.trimEnd('/') + "/watch/" + episodeUrl
                        if (!candidateUrls.contains(mirrorStreamUrl)) candidateUrls.add(mirrorStreamUrl)
                    }
                }

                val extractedSources = mutableListOf<VideoSource>()

                for (targetUrl in candidateUrls) {
                    val response = fetchResponse(targetUrl, provider.headers) ?: continue
                    val responseText = response.body
                    val contentType = response.contentType

                    if (isJson(responseText, contentType)) {
                        val jsonSources = parseJsonStreamSources(responseText, provider, targetUrl)
                        for (src in jsonSources) {
                            if (src.url.contains(".m3u8", ignoreCase = true) || src.url.contains(".mp4", ignoreCase = true)) {
                                extractedSources.add(src)
                            } else if (src.url.startsWith("http://") || src.url.startsWith("https://")) {
                                val embedVideoSource = extractFromEmbedUrl(src.url, provider)
                                if (embedVideoSource != null) {
                                    extractedSources.add(embedVideoSource)
                                } else {
                                    extractedSources.add(src)
                                }
                            }
                        }
                    } else {
                        val htmlSource = parseStreamSource(responseText, provider, targetUrl)
                        if (htmlSource != null) {
                            if (htmlSource.url.contains(".m3u8", ignoreCase = true) || htmlSource.url.contains(".mp4", ignoreCase = true)) {
                                extractedSources.add(htmlSource)
                            } else if (htmlSource.url.startsWith("http://") || htmlSource.url.startsWith("https://")) {
                                val embedVideoSource = extractFromEmbedUrl(htmlSource.url, provider)
                                if (embedVideoSource != null) {
                                    extractedSources.add(embedVideoSource)
                                } else {
                                    extractedSources.add(htmlSource)
                                }
                            }
                        }
                    }

                    if (extractedSources.any { !it.isFallback && (it.url.contains(".m3u8", ignoreCase = true) || it.url.contains(".mp4", ignoreCase = true)) }) {
                        break
                    }
                }

                extractedSources.distinctBy { it.url }
            } catch (_: Exception) {
                emptyList()
            }
        } ?: emptyList()
    }

    fun parseStreamSource(
        html: String,
        provider: ProviderConfig,
        baseUrl: String = provider.baseUrl
    ): VideoSource? {
        val doc = Jsoup.parse(html, baseUrl)
        val selectors = provider.selectors

        val videoSource = doc.select("video source[src], video[src], video source[data-src], video[data-src]").firstOrNull()
        val videoUrl = videoSource?.let {
            it.attr("src").ifBlank { it.attr("data-src") }.ifBlank { it.absUrl("src") }
        }
        if (!videoUrl.isNullOrBlank()) {
            val fullVideoUrl = cleanAndResolveUrl(videoUrl, baseUrl, provider.baseUrl)
            return VideoSource(
                url = fullVideoUrl,
                isM3u8 = fullVideoUrl.contains(".m3u8", ignoreCase = true),
                headers = provider.headers
            )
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
                return VideoSource(
                    url = fullUrl,
                    isM3u8 = fullUrl.contains(".m3u8", ignoreCase = true),
                    headers = provider.headers
                )
            }
        }

        val streamRegex = Regex("""(https?:\\?/\\?/[^\s"'<>]+\.(?:m3u8|mp4)(?:\?[^\s"'<>]*)?)""", RegexOption.IGNORE_CASE)
        val scriptElements = doc.select("script")
        for (script in scriptElements) {
            val scriptData = script.data()
            val match = streamRegex.find(scriptData)
            if (match != null) {
                val matchedUrl = cleanAndResolveUrl(match.groupValues[1], baseUrl, provider.baseUrl)
                return VideoSource(
                    url = matchedUrl,
                    isM3u8 = matchedUrl.contains(".m3u8", ignoreCase = true),
                    headers = provider.headers
                )
            }
        }

        val htmlMatch = streamRegex.find(html)
        if (htmlMatch != null) {
            val matchedUrl = cleanAndResolveUrl(htmlMatch.groupValues[1], baseUrl, provider.baseUrl)
            return VideoSource(
                url = matchedUrl,
                isM3u8 = matchedUrl.contains(".m3u8", ignoreCase = true),
                headers = provider.headers
            )
        }

        val iframeSelector = selectors?.videoIframeOrSource ?: "iframe, #player iframe, .play-video iframe, iframe[data-src]"
        val iframeElem = doc.select(iframeSelector).firstOrNull()
        val iframeSrc = iframeElem?.let {
            it.attr("src").ifBlank { it.attr("data-src") }.ifBlank { it.absUrl("src") }
        }
        if (!iframeSrc.isNullOrBlank()) {
            val fullIframeUrl = cleanAndResolveUrl(iframeSrc, baseUrl, provider.baseUrl)
            return VideoSource(
                url = fullIframeUrl,
                isM3u8 = fullIframeUrl.contains(".m3u8", ignoreCase = true),
                headers = provider.headers,
                serverName = "Iframe Embed"
            )
        }

        return null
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
                            subtitlesList.add(SubtitleTrack(url = subUrl, lang = subLang, label = subLang))
                        }
                    }
                }
            }

            val sourcesArray = rootElement["sources"] as? JsonArray
                ?: rootElement["data"] as? JsonArray
                ?: findJsonArray(rootElement, listOf("sources", "data", "streams", "links"))

            if (sourcesArray != null) {
                for (item in sourcesArray) {
                    if (item is JsonObject) {
                        val rawUrl = extractStringFromJson(item, listOf("url", "file", "stream", "link", "m3u8", "src", "download")) ?: continue
                        val quality = extractStringFromJson(item, listOf("quality", "kw", "label", "resolution")) ?: "auto"
                        val isM3u8Bool = item["isM3U8"]?.jsonPrimitive?.booleanOrNull ?: rawUrl.contains(".m3u8", ignoreCase = true)

                        val cleanUrl = cleanAndResolveUrl(rawUrl, baseUrl, provider.baseUrl)
                        sources.add(
                            VideoSource(
                                url = cleanUrl,
                                quality = quality,
                                isM3u8 = isM3u8Bool,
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
        } catch (_: Exception) {}
        return sources
    }

    private suspend fun extractFromEmbedUrl(
        embedUrl: String,
        provider: ProviderConfig
    ): VideoSource? = withContext(Dispatchers.IO) {
        withTimeoutOrNull(5_000L) {
            try {
                val headers = mutableMapOf<String, String>()
                headers.putAll(provider.headers)
                headers["Referer"] = provider.baseUrl
                val response = fetchResponse(embedUrl, headers) ?: return@withTimeoutOrNull null

                if (isJson(response.body, response.contentType)) {
                    val jsonSources = parseJsonStreamSources(response.body, provider, embedUrl)
                    val direct = jsonSources.firstOrNull { it.url.contains(".m3u8", ignoreCase = true) || it.url.contains(".mp4", ignoreCase = true) }
                    if (direct != null) return@withTimeoutOrNull direct
                }

                val doc = Jsoup.parse(response.body, embedUrl)

                val videoSource = doc.select("video source[src], video[src], video source[data-src], video[data-src]").firstOrNull()
                val videoUrl = videoSource?.let {
                    it.attr("src").ifBlank { it.attr("data-src") }.ifBlank { it.absUrl("src") }
                }
                if (!videoUrl.isNullOrBlank()) {
                    val fullUrl = cleanAndResolveUrl(videoUrl, embedUrl, provider.baseUrl)
                    return@withTimeoutOrNull VideoSource(
                        url = fullUrl,
                        isM3u8 = fullUrl.contains(".m3u8", ignoreCase = true),
                        headers = headers,
                        serverName = "${provider.name} (Embed)"
                    )
                }

                val dataAttrElems = doc.select("[data-src*=.m3u8], [data-src*=.mp4], [data-url*=.m3u8], [data-url*=.mp4], [data-file*=.m3u8], [data-file*=.mp4]")
                for (elem in dataAttrElems) {
                    val rawUrl = elem.attr("data-src").ifBlank { elem.attr("data-url") }.ifBlank { elem.attr("data-file") }
                    if (rawUrl.isNotBlank()) {
                        val fullUrl = cleanAndResolveUrl(rawUrl, embedUrl, provider.baseUrl)
                        return@withTimeoutOrNull VideoSource(
                            url = fullUrl,
                            isM3u8 = fullUrl.contains(".m3u8", ignoreCase = true),
                            headers = headers,
                            serverName = "${provider.name} (Embed)"
                        )
                    }
                }

                val streamRegex = Regex("""(https?:\\?/\\?/[^\s"'<>]+\.(?:m3u8|mp4)(?:\?[^\s"'<>]*)?)""", RegexOption.IGNORE_CASE)
                val htmlMatch = streamRegex.find(response.body)
                if (htmlMatch != null) {
                    val matchedUrl = cleanAndResolveUrl(htmlMatch.groupValues[1], embedUrl, provider.baseUrl)
                    return@withTimeoutOrNull VideoSource(
                        url = matchedUrl,
                        isM3u8 = matchedUrl.contains(".m3u8", ignoreCase = true),
                        headers = headers,
                        serverName = "${provider.name} (Embed Script)"
                    )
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
        val unescaped = rawUrl.replace("\\/", "/")
        return resolveUrl(unescaped, baseUrl, providerBaseUrl)
    }

    private fun fetchResponse(url: String, headers: Map<String, String>): NetworkResponse? {
        val requestBuilder = Request.Builder().url(url)
        headers.forEach { (k, v) -> requestBuilder.addHeader(k, v) }
        return try {
            val response = clientWithTimeouts.newCall(requestBuilder.build()).execute()
            if (response.isSuccessful) {
                val contentType = response.header("Content-Type")
                val body = response.body?.string()
                if (body != null) NetworkResponse(body, contentType) else null
            } else null
        } catch (_: Exception) {
            null
        }
    }

    private fun resolveUrl(url: String, baseUrl: String, providerBaseUrl: String): String {
        return when {
            url.startsWith("http://") || url.startsWith("https://") -> url
            url.startsWith("//") -> "https:$url"
            url.startsWith("/") -> providerBaseUrl.trimEnd('/') + url
            else -> baseUrl.trimEnd('/') + "/" + url
        }
    }

    private fun parseEpisodeNumber(text: String): Int? {
        val digits = Regex("""\d+""").find(text)?.value
        return digits?.toIntOrNull()
    }
}
