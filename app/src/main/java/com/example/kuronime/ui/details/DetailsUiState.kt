package com.example.kuronime.ui.details

import com.example.kuronime.data.model.AnimeMedia
import com.example.kuronime.data.model.EpisodeInfo
import com.example.kuronime.data.model.ProviderConfig

data class DetailsUiState(
    val anime: AnimeMedia? = null,
    val isLoadingAnime: Boolean = true,
    val animeError: String? = null,
    val isFavorite: Boolean = false,
    
    // Providers & Scraping
    val providers: List<ProviderConfig> = emptyList(),
    val selectedProvider: ProviderConfig? = null,
    val overrideTitle: String? = null,
    
    // Episodes
    val episodes: List<EpisodeInfo> = emptyList(),
    val isLoadingEpisodes: Boolean = false,
    val episodesError: String? = null,
    val watchProgress: com.example.kuronime.data.model.WatchProgress? = null,
    
    // Wrong Title Search Dialog
    val showWrongTitleDialog: Boolean = false,
    val wrongTitleQuery: String = "",
    val wrongTitleSearchResults: List<String> = emptyList(),
    val isSearchingWrongTitle: Boolean = false
)
