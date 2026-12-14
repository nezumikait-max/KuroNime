package com.example.kuronime.data.model

import kotlinx.serialization.Serializable

@Serializable
data class WatchProgress(
    val animeId: String,
    val animeTitle: String,
    val episodeNumber: Int,
    val episodeTitle: String? = null,
    val playbackPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val lastWatchedTimestamp: Long = System.currentTimeMillis(),
    val completed: Boolean = false,
    val posterUrl: String? = null
) {
    val progressPercentage: Float
        get() = if (durationMs > 0) (playbackPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
}
