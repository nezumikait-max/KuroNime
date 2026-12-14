package com.example.kuronime.ui.discover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.kuronime.data.repository.AnimeRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class DiscoverViewModel(
    private val animeRepository: AnimeRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(DiscoverUiState())
    val uiState: StateFlow<DiscoverUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null

    init {
        loadHomeData()
    }

    fun loadHomeData() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val trendingRes = animeRepository.getTrendingAnime()
                val popularRes = animeRepository.getPopularAnime()
                val topRatedRes = animeRepository.getTopRatedAnime()

                val trending = trendingRes.getOrDefault(emptyList())
                val popular = popularRes.getOrDefault(emptyList())
                val topRated = topRatedRes.getOrDefault(emptyList())

                val error = if (trendingRes.isFailure && popularRes.isFailure && topRatedRes.isFailure) {
                    trendingRes.exceptionOrNull()?.message ?: "Failed to load anime data"
                } else null

                _uiState.update {
                    it.copy(
                        isLoading = false,
                        trendingList = trending,
                        popularList = popular,
                        topRatedList = topRated,
                        errorMessage = error
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = e.message ?: "An unexpected error occurred"
                    )
                }
            }
        }
    }

    fun onSearchQueryChanged(query: String) {
        val trimmed = query
        val isSearchingActive = trimmed.isNotBlank() || _uiState.value.selectedGenre != null || _uiState.value.selectedFormat != null
        _uiState.update {
            it.copy(
                searchQuery = query,
                isSearching = isSearchingActive
            )
        }

        searchJob?.cancel()
        if (isSearchingActive) {
            searchJob = viewModelScope.launch {
                delay(300) // Debounce search input
                executeSearch()
            }
        } else {
            _uiState.update { it.copy(searchResults = emptyList(), isSearchLoading = false) }
        }
    }

    fun selectGenre(genre: String?) {
        val newGenre = if (_uiState.value.selectedGenre == genre) null else genre
        val isSearchingActive = _uiState.value.searchQuery.isNotBlank() || newGenre != null || _uiState.value.selectedFormat != null
        _uiState.update {
            it.copy(
                selectedGenre = newGenre,
                isSearching = isSearchingActive
            )
        }
        if (isSearchingActive) {
            executeSearch()
        } else {
            _uiState.update { it.copy(searchResults = emptyList(), isSearchLoading = false) }
        }
    }

    fun selectFormat(format: String?) {
        val newFormat = if (_uiState.value.selectedFormat == format) null else format
        val isSearchingActive = _uiState.value.searchQuery.isNotBlank() || _uiState.value.selectedGenre != null || newFormat != null
        _uiState.update {
            it.copy(
                selectedFormat = newFormat,
                isSearching = isSearchingActive
            )
        }
        if (isSearchingActive) {
            executeSearch()
        } else {
            _uiState.update { it.copy(searchResults = emptyList(), isSearchLoading = false) }
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        _uiState.update {
            it.copy(
                searchQuery = "",
                selectedGenre = null,
                selectedFormat = null,
                searchResults = emptyList(),
                isSearching = false,
                isSearchLoading = false
            )
        }
    }

    private fun executeSearch() {
        val query = _uiState.value.searchQuery
        val genre = _uiState.value.selectedGenre
        val format = _uiState.value.selectedFormat

        viewModelScope.launch {
            _uiState.update { it.copy(isSearchLoading = true, errorMessage = null) }
            val result = animeRepository.searchAnime(
                query = query,
                genre = genre,
                format = format
            )
            result.onSuccess { list ->
                _uiState.update {
                    it.copy(
                        searchResults = list,
                        isSearchLoading = false
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        searchResults = emptyList(),
                        isSearchLoading = false,
                        errorMessage = err.message
                    )
                }
            }
        }
    }

    class Factory(private val animeRepository: AnimeRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return DiscoverViewModel(animeRepository) as T
        }
    }
}
