package com.example.kuronime.ui.discover

import com.example.kuronime.data.model.AnimeMedia

data class DiscoverUiState(
    val isLoading: Boolean = true,
    val trendingList: List<AnimeMedia> = emptyList(),
    val popularList: List<AnimeMedia> = emptyList(),
    val topRatedList: List<AnimeMedia> = emptyList(),
    val searchQuery: String = "",
    val selectedGenre: String? = null,
    val selectedFormat: String? = null,
    val searchResults: List<AnimeMedia> = emptyList(),
    val isSearching: Boolean = false,
    val isSearchLoading: Boolean = false,
    val errorMessage: String? = null
)
