package com.example.kuronime.data.model

import kotlinx.serialization.Serializable

@Serializable
data class VideoSource(
    val url: String,
    val quality: String = "auto",
    val isM3u8: Boolean = true,
    val headers: Map<String, String> = emptyMap(),
    val serverName: String? = null,
    val subtitles: List<SubtitleTrack> = emptyList(),
    val isFallback: Boolean = false
)

@Serializable
data class SubtitleTrack(
    val url: String,
    val lang: String,
    val label: String? = null
)
