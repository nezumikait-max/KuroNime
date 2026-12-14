package com.example.kuronime.data.network.sources

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.kuronime.data.model.SniffedStream
import com.example.kuronime.data.model.SubtitleTrack
import com.example.kuronime.data.model.VideoSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.URI
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

class WebViewStreamExtractor(private val context: Context) {

    companion object {
        const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        private val AD_AND_TRACKER_DOMAINS = listOf(
            "doubleclick.net",
            "googlesyndication.com",
            "googleadservices.com",
            "google-analytics.com",
            "googletagmanager.com",
            "facebook.net",
            "connect.facebook.net",
            "adservice.google",
            "adnxs.com",
            "popads.net",
            "popcash.net",
            "exoclick.com",
            "juicyads.com",
            "propellerads.com",
            "histats.com",
            "scorecardresearch.com",
            "quantserve.com",
            "taboola.com",
            "outbrain.com",
            "criteo.com",
            "pubmatic.com",
            "rubiconproject.com",
            "openx.net",
            "amazon-adsystem.com",
            "moatads.com",
            "sentry.io",
            "cloudflareinsights.com",
            "mc.yandex.ru",
            "adsterra.com",
            "a-ads.com",
            "trafficjunky.net",
            "chaturbate.com",
            "tsyndicate.com",
            "realsrv.com",
            "acscdn.com",
            "dtscout.com",
            "bidgear.com",
            "mgid.com"
        )

        private val AD_URL_KEYWORDS = listOf(
            "/ads/",
            "/ad/",
            "/advert",
            "/preroll",
            "/vast",
            "/vpaid",
            "ad_video",
            "banner",
            "tracker",
            "pixel."
        )

        fun isAdOrTrackerUrl(url: String): Boolean {
            val lower = url.lowercase()
            val host = try {
                URI(url).host?.lowercase().orEmpty()
            } catch (_: Exception) {
                ""
            }
            if (host.isNotBlank()) {
                if (host.startsWith("ads.") || host.startsWith("ad.") || host.startsWith("track.")) {
                    return true
                }
                if (AD_AND_TRACKER_DOMAINS.any { domain -> host == domain || host.endsWith(".$domain") }) {
                    return true
                }
            } else {
                if (AD_AND_TRACKER_DOMAINS.any { domain -> lower.contains(domain) }) {
                    return true
                }
            }
            return AD_URL_KEYWORDS.any { keyword -> lower.contains(keyword) }
        }

        fun isPlayableMediaUrl(url: String): Boolean {
            if (url.isBlank() || isAdOrTrackerUrl(url)) return false
            val lower = url.lowercase()
            val isStream = lower.contains(".m3u8") || lower.contains(".mp4")
            if (!isStream) return false
            // Exclude non-video assets that occasionally match substrings
            if (lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp") || lower.endsWith(".gif")) {
                return false
            }
            return true
        }

        fun isSubtitleUrl(url: String): Boolean {
            if (url.isBlank() || isAdOrTrackerUrl(url)) return false
            val lower = url.lowercase()
            return lower.contains(".vtt") || lower.contains(".srt")
        }

        fun inferSubtitleTrack(url: String, explicitLang: String? = null, explicitLabel: String? = null): SubtitleTrack {
            val lower = url.lowercase()
            val inferredLang = explicitLang?.takeIf { it.isNotBlank() } ?: when {
                lower.contains("eng") || lower.contains("/en.") || lower.contains("_en.") || lower.contains("-en.") -> "en"
                lower.contains("jpn") || lower.contains("jap") || lower.contains("/ja.") -> "ja"
                lower.contains("spa") || lower.contains("/es.") -> "es"
                lower.contains("fra") || lower.contains("fre") || lower.contains("/fr.") -> "fr"
                lower.contains("deu") || lower.contains("ger") || lower.contains("/de.") -> "de"
                lower.contains("por") || lower.contains("/pt.") -> "pt"
                lower.contains("ara") || lower.contains("/ar.") -> "ar"
                lower.contains("ind") || lower.contains("/id.") -> "id"
                else -> "en"
            }
            val label = explicitLabel?.takeIf { it.isNotBlank() } ?: when (inferredLang) {
                "en" -> "English"
                "ja" -> "Japanese"
                "es" -> "Spanish"
                "fr" -> "French"
                "de" -> "German"
                "pt" -> "Portuguese"
                "ar" -> "Arabic"
                "id" -> "Indonesian"
                else -> inferredLang.uppercase()
            }
            return SubtitleTrack(url = url, lang = inferredLang, label = label)
        }

        fun extractOriginFromUrl(url: String?): String? {
            if (url.isNullOrBlank()) return null
            return try {
                val uri = URI(url)
                val scheme = uri.scheme ?: return null
                val host = uri.host ?: return null
                if (uri.port != -1 && uri.port != 80 && uri.port != 443) {
                    "$scheme://$host:${uri.port}"
                } else {
                    "$scheme://$host"
                }
            } catch (_: Exception) {
                null
            }
        }

        fun buildCapturedHeaders(
            requestHeaders: Map<String, String>?,
            fallbackHeaders: Map<String, String>,
            pageUrl: String,
            userAgent: String
        ): Map<String, String> {
            val result = linkedMapOf<String, String>()

            fun findIgnoreCase(map: Map<String, String>?, key: String): String? =
                map?.entries?.firstOrNull { it.key.equals(key, ignoreCase = true) }?.value?.takeIf { it.isNotBlank() }

            val capturedUserAgent = findIgnoreCase(requestHeaders, "User-Agent")
                ?: findIgnoreCase(fallbackHeaders, "User-Agent")
                ?: userAgent

            val capturedReferer = findIgnoreCase(requestHeaders, "Referer")
                ?: findIgnoreCase(fallbackHeaders, "Referer")
                ?: pageUrl

            val capturedOrigin = findIgnoreCase(requestHeaders, "Origin")
                ?: findIgnoreCase(fallbackHeaders, "Origin")
                ?: extractOriginFromUrl(capturedReferer)

            result["User-Agent"] = capturedUserAgent
            if (capturedReferer.isNotBlank()) {
                result["Referer"] = capturedReferer
            }
            if (!capturedOrigin.isNullOrBlank()) {
                result["Origin"] = capturedOrigin
            }

            // Preserve Cookie if present on the intercepted request
            val cookie = findIgnoreCase(requestHeaders, "Cookie") ?: findIgnoreCase(fallbackHeaders, "Cookie")
            if (!cookie.isNullOrBlank()) {
                result["Cookie"] = cookie
            }

            return result
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun sniffStream(
        url: String,
        headers: Map<String, String> = emptyMap(),
        timeoutMs: Long = 15_000L
    ): SniffedStream? = withContext(Dispatchers.Main) {
        val resolvedUserAgent = headers.entries
            .firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }
            ?.value
            ?.takeIf { it.isNotBlank() }
            ?: DEFAULT_USER_AGENT

        val collectedSubtitles = CopyOnWriteArrayList<SubtitleTrack>()

        fun recordSubtitle(subUrl: String, lang: String? = null, label: String? = null) {
            if (!isSubtitleUrl(subUrl)) return
            if (collectedSubtitles.none { it.url.equals(subUrl, ignoreCase = true) }) {
                collectedSubtitles.add(inferSubtitleTrack(subUrl, lang, label))
            }
        }

        withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine<SniffedStream?> { continuation ->
                var webView: WebView? = null
                val hasResumed = AtomicBoolean(false)

                fun destroyWebView() {
                    val wv = webView ?: return
                    webView = null
                    try {
                        wv.stopLoading()
                        wv.webViewClient = WebViewClient()
                        wv.loadUrl("about:blank")
                        wv.clearHistory()
                        wv.removeAllViews()
                        wv.destroy()
                    } catch (_: Exception) {
                    }
                }

                fun finishWithResult(result: SniffedStream?) {
                    if (hasResumed.compareAndSet(false, true)) {
                        destroyWebView()
                        if (continuation.isActive) {
                            continuation.resume(result)
                        }
                    }
                }

                try {
                    val loadHeaders = headers.toMutableMap().apply {
                        if (keys.none { it.equals("User-Agent", ignoreCase = true) }) {
                            put("User-Agent", resolvedUserAgent)
                        }
                    }

                    webView = WebView(context.applicationContext).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                        settings.userAgentString = resolvedUserAgent

                        webViewClient = object : WebViewClient() {
                            override fun shouldInterceptRequest(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): WebResourceResponse? {
                                val reqUrl = request?.url?.toString()
                                if (!reqUrl.isNullOrBlank() && !hasResumed.get()) {
                                    if (isSubtitleUrl(reqUrl)) {
                                        recordSubtitle(reqUrl)
                                    } else if (isPlayableMediaUrl(reqUrl)) {
                                        val capturedHeaders = buildCapturedHeaders(
                                            requestHeaders = request.requestHeaders,
                                            fallbackHeaders = loadHeaders,
                                            pageUrl = url,
                                            userAgent = resolvedUserAgent
                                        )
                                        val sniffed = SniffedStream(
                                            streamUrl = reqUrl,
                                            headers = capturedHeaders,
                                            subtitles = collectedSubtitles.toList(),
                                            isM3u8 = reqUrl.contains(".m3u8", ignoreCase = true),
                                            serverName = "WebView Sniffer"
                                        )
                                        mainHandler.post { finishWithResult(sniffed) }
                                    }
                                }
                                return super.shouldInterceptRequest(view, request)
                            }

                            override fun onPageFinished(view: WebView?, finishedUrl: String?) {
                                super.onPageFinished(view, finishedUrl)
                                if (hasResumed.get() || view == null) return

                                val pageRefUrl = finishedUrl?.takeIf { it.startsWith("http") } ?: url
                                val inspectionScript = """
                                    (function() {
                                        var tracks = [];
                                        document.querySelectorAll('track[src]').forEach(function(t) {
                                            if (t.src) tracks.push({url: t.src, lang: t.srclang || '', label: t.label || ''});
                                        });
                                        var mediaUrl = '';
                                        var v = document.querySelector('video');
                                        if (v) {
                                            mediaUrl = v.currentSrc || v.src || '';
                                        }
                                        if (!mediaUrl) {
                                            var s = document.querySelector('video source[src], source[src]');
                                            if (s && s.src) mediaUrl = s.src;
                                        }
                                        return JSON.stringify({mediaUrl: mediaUrl, tracks: tracks});
                                    })();
                                """.trimIndent()

                                view.evaluateJavascript(inspectionScript) { rawJson ->
                                    if (hasResumed.get() || rawJson.isNullOrBlank() || rawJson == "null") return@evaluateJavascript
                                    try {
                                        val unquoted = Json.decodeFromString<String>(rawJson)
                                        val obj = Json.parseToJsonElement(unquoted) as? JsonObject ?: return@evaluateJavascript
                                        val tracksArr = obj["tracks"] as? JsonArray
                                        tracksArr?.forEach { elem ->
                                            val trackObj = elem as? JsonObject ?: return@forEach
                                            val tUrl = (trackObj["url"] as? JsonPrimitive)?.content.orEmpty()
                                            val tLang = (trackObj["lang"] as? JsonPrimitive)?.content
                                            val tLabel = (trackObj["label"] as? JsonPrimitive)?.content
                                            if (tUrl.isNotBlank()) {
                                                recordSubtitle(tUrl, tLang, tLabel)
                                            }
                                        }
                                        val mediaUrl = (obj["mediaUrl"] as? JsonPrimitive)?.content.orEmpty()
                                        if (isPlayableMediaUrl(mediaUrl)) {
                                            val capturedHeaders = buildCapturedHeaders(
                                                requestHeaders = null,
                                                fallbackHeaders = loadHeaders,
                                                pageUrl = pageRefUrl,
                                                userAgent = resolvedUserAgent
                                            )
                                            mainHandler.post {
                                                finishWithResult(
                                                    SniffedStream(
                                                        streamUrl = mediaUrl,
                                                        headers = capturedHeaders,
                                                        subtitles = collectedSubtitles.toList(),
                                                        isM3u8 = mediaUrl.contains(".m3u8", ignoreCase = true),
                                                        serverName = "WebView DOM Sniffer"
                                                    )
                                                )
                                            }
                                        }
                                    } catch (_: Exception) {
                                    }
                                }
                            }
                        }
                        loadUrl(url, loadHeaders)
                    }
                } catch (_: Exception) {
                    finishWithResult(null)
                }

                continuation.invokeOnCancellation {
                    hasResumed.set(true)
                    mainHandler.post { destroyWebView() }
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun renderPageHtml(
        url: String,
        headers: Map<String, String> = emptyMap(),
        timeoutMs: Long = 10_000L
    ): String? = withContext(Dispatchers.Main) {
        val resolvedUserAgent = headers.entries
            .firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }
            ?.value
            ?.takeIf { it.isNotBlank() }
            ?: DEFAULT_USER_AGENT

        withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine<String?> { continuation ->
                var webView: WebView? = null
                val hasResumed = AtomicBoolean(false)

                fun destroyWebView() {
                    val wv = webView ?: return
                    webView = null
                    try {
                        wv.stopLoading()
                        wv.webViewClient = WebViewClient()
                        wv.loadUrl("about:blank")
                        wv.clearHistory()
                        wv.removeAllViews()
                        wv.destroy()
                    } catch (_: Exception) {
                    }
                }

                fun finishWithHtml(html: String?) {
                    if (hasResumed.compareAndSet(false, true)) {
                        destroyWebView()
                        if (continuation.isActive) {
                            continuation.resume(html)
                        }
                    }
                }

                try {
                    webView = WebView(context.applicationContext).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.userAgentString = resolvedUserAgent

                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView?, finishedUrl: String?) {
                                super.onPageFinished(view, finishedUrl)
                                if (hasResumed.get() || view == null) return
                                mainHandler.postDelayed({
                                    if (hasResumed.get()) return@postDelayed
                                    view.evaluateJavascript("document.documentElement.outerHTML") { raw ->
                                        val decoded = try {
                                            if (!raw.isNullOrBlank() && raw != "null") {
                                                Json.decodeFromString<String>(raw)
                                            } else {
                                                null
                                            }
                                        } catch (_: Exception) {
                                            null
                                        }
                                        finishWithHtml(decoded)
                                    }
                                }, 1_200L)
                            }
                        }
                        loadUrl(url, headers)
                    }
                } catch (_: Exception) {
                    finishWithHtml(null)
                }

                continuation.invokeOnCancellation {
                    hasResumed.set(true)
                    mainHandler.post { destroyWebView() }
                }
            }
        }
    }

    suspend fun interceptStreamUrl(
        url: String,
        headers: Map<String, String> = emptyMap(),
        timeoutMs: Long = 15_000L
    ): VideoSource? = sniffStream(url, headers, timeoutMs)?.toVideoSource()
}
