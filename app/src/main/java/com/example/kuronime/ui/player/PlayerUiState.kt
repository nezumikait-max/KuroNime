package com.example.kuronime.ui.player

import com.example.kuronime.data.model.ProviderConfig
import com.example.kuronime.data.model.SniffedStream
import com.example.kuronime.data.model.VideoSource

data class PlayerUiState(
    val animeId: String = "",
    val episodeUrl: String = "",
    val animeTitle: String = "",
    val episodeNumber: Int = 1,
    val episodeTitle: String? = null,
    val posterUrl: String? = null,
    val isLoading: Boolean = true,
    val loadingMessage: String = "Extracting video stream...",
    val errorMessage: String? = null,
    val currentVideoSource: VideoSource? = null,
    val currentSniffedStream: SniffedStream? = null,
    val availableQualities: List<String> = listOf("Auto", "1080p", "720p", "480p", "360p"),
    val selectedQuality: String = "Auto",
    val isPlaying: Boolean = false,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val isCompleted: Boolean = false,
    val isControlsVisible: Boolean = true,
    val hasNextEpisode: Boolean = false,
    val hasPreviousEpisode: Boolean = false,
    val isFullscreen: Boolean = false,
    val providers: List<ProviderConfig> = emptyList(),
    val selectedProvider: ProviderConfig? = null,
    val doubleTapSeekFeedback: DoubleTapFeedback? = null,
    val autoPlayNextEpisode: Boolean = true,
    val isFallbackStream: Boolean = false,
    val fallbackBannerMessage: String? = null
)

enum class DoubleTapType { FORWARD_10S, REWIND_10S }

data class DoubleTapFeedback(
    val type: DoubleTapType,
    val timestamp: Long = System.currentTimeMillis()
)
