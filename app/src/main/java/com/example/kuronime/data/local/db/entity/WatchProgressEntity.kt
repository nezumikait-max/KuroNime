package com.example.kuronime.data.local.db.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.kuronime.data.model.WatchProgress

@Entity(tableName = "watch_progress")
data class WatchProgressEntity(
    @PrimaryKey val animeId: String,
    val animeTitle: String,
    val episodeNumber: Int,
    val episodeTitle: String?,
    val playbackPositionMs: Long,
    val durationMs: Long,
    val lastWatchedTimestamp: Long,
    val completed: Boolean,
    val posterUrl: String?
) {
    fun toDomainModel(): WatchProgress = WatchProgress(
        animeId = animeId,
        animeTitle = animeTitle,
        episodeNumber = episodeNumber,
        episodeTitle = episodeTitle,
        playbackPositionMs = playbackPositionMs,
        durationMs = durationMs,
        lastWatchedTimestamp = lastWatchedTimestamp,
        completed = completed,
        posterUrl = posterUrl
    )

    companion object {
        fun fromDomainModel(model: WatchProgress): WatchProgressEntity = WatchProgressEntity(
            animeId = model.animeId,
            animeTitle = model.animeTitle,
            episodeNumber = model.episodeNumber,
            episodeTitle = model.episodeTitle,
            playbackPositionMs = model.playbackPositionMs,
            durationMs = model.durationMs,
            lastWatchedTimestamp = model.lastWatchedTimestamp,
            completed = model.completed,
            posterUrl = model.posterUrl
        )
    }
}
