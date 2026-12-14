package com.example.kuronime.data.model

import kotlinx.serialization.Serializable

@Serializable
data class SniffedStream(
    val streamUrl: String,
    val headers: Map<String, String> = emptyMap(),
    val subtitles: List<SubtitleTrack> = emptyList(),
    val isM3u8: Boolean = streamUrl.contains(".m3u8", ignoreCase = true),
    val quality: String = "auto",
    val serverName: String? = null
) {
    fun getHeaderIgnoreCase(name: String): String? =
        headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value

    fun toVideoSource(): VideoSource = VideoSource(
        url = streamUrl,
        quality = quality,
        isM3u8 = isM3u8,
        headers = headers,
        serverName = serverName,
        subtitles = subtitles,
        isFallback = false
    )
}

fun VideoSource.toSniffedStream(): SniffedStream = SniffedStream(
    streamUrl = url,
    headers = headers,
    subtitles = subtitles,
    isM3u8 = isM3u8,
    quality = quality,
    serverName = serverName
)
