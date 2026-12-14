package com.example.kuronime.data.network.sources

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.kuronime.data.model.VideoSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

class WebViewStreamExtractor(private val context: Context) {

    suspend fun interceptStreamUrl(
        url: String,
        headers: Map<String, String> = emptyMap(),
        timeoutMs: Long = 15000
    ): VideoSource? = withContext(Dispatchers.Main) {
        withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { continuation ->
                var webView: WebView? = null
                var hasResumed = false

                fun finishWithResult(result: VideoSource?) {
                    if (!hasResumed) {
                        hasResumed = true
                        try {
                            webView?.stopLoading()
                            webView?.destroy()
                            webView = null
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                        if (continuation.isActive) {
                            continuation.resume(result)
                        }
                    }
                }

                try {
                    webView = WebView(context).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        headers["User-Agent"]?.let { settings.userAgentString = it }

                        webViewClient = object : WebViewClient() {
                            override fun shouldInterceptRequest(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): WebResourceResponse? {
                                request?.url?.toString()?.let { reqUrl ->
                                    if (reqUrl.contains(".m3u8") || reqUrl.contains(".mp4")) {
                                        val reqHeaders = request.requestHeaders ?: emptyMap()
                                        val mergedHeaders = headers + reqHeaders
                                        val videoSource = VideoSource(
                                            url = reqUrl,
                                            isM3u8 = reqUrl.contains(".m3u8"),
                                            headers = mergedHeaders
                                        )
                                        Handler(Looper.getMainLooper()).post {
                                            finishWithResult(videoSource)
                                        }
                                    }
                                }
                                return super.shouldInterceptRequest(view, request)
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                view?.evaluateJavascript(
                                    "(function() { " +
                                            "var v = document.querySelector('video'); if (v && v.src) return v.src; " +
                                            "var s = document.querySelector('source'); if (s && s.src) return s.src; " +
                                            "return ''; })()"
                                ) { valResult ->
                                    val cleaned = valResult?.trim('"')?.trim()
                                    if (!cleaned.isNullOrBlank() && (cleaned.contains(".m3u8") || cleaned.contains(".mp4"))) {
                                        Handler(Looper.getMainLooper()).post {
                                            finishWithResult(
                                                VideoSource(
                                                    url = cleaned,
                                                    isM3u8 = cleaned.contains(".m3u8"),
                                                    headers = headers
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        loadUrl(url, headers)
                    }
                } catch (e: Exception) {
                    finishWithResult(null)
                }

                continuation.invokeOnCancellation {
                    Handler(Looper.getMainLooper()).post {
                        try {
                            webView?.stopLoading()
                            webView?.destroy()
                            webView = null
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }
                }
            }
        }
    }
}