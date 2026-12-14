package com.example.kuronime.data.model

import kotlinx.serialization.Serializable

@Serializable
data class EpisodeInfo(
    val episodeId: String,
    val episodeNumber: Int,
    val title: String? = null,
    val thumbnailUrl: String? = null,
    val isFiller: Boolean = false,
    val releaseDate: String? = null
)
