package com.example.kuronime.data.model

import kotlinx.serialization.Serializable

@Serializable
data class AppSettings(
    val selectedProviderId: String = "gogoanime",
    val remoteSourcesUrl: String = "https://raw.githubusercontent.com/example/kuronime-sources/main/sources.json",
    val autoPlayNextEpisode: Boolean = true,
    val preferredQuality: String = "1080p",
    val darkMode: Boolean = true,
    val playerDoubleTapSeekSeconds: Int = 10,
    val preferSubbed: Boolean = true,
    val autoSkipIntro: Boolean = false,
    val downloadLocation: String? = null,
    val aniListAuthToken: String? = null,
)
