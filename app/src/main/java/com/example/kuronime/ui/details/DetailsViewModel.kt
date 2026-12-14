package com.example.kuronime.ui.details

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.kuronime.data.model.ProviderConfig
import com.example.kuronime.data.repository.AnimeRepository
import com.example.kuronime.data.repository.EpisodeRepository
import com.example.kuronime.data.repository.ProviderRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class DetailsViewModel(
    private val animeId: Int,
    private val animeRepository: AnimeRepository,
    private val providerRepository: ProviderRepository,
    private val episodeRepository: EpisodeRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(DetailsUiState())
    val uiState: StateFlow<DetailsUiState> = _uiState.asStateFlow()

    init {
        observeFavorites()
        observeProviders()
        observeWatchProgress()
        loadAnimeDetails()
    }

    private fun observeWatchProgress() {
        viewModelScope.launch {
            animeRepository.getWatchProgressForAnime(animeId.toString()).collectLatest { progress ->
                _uiState.update { it.copy(watchProgress = progress) }
            }
        }
    }

    private fun observeFavorites() {
        viewModelScope.launch {
            animeRepository.isFavorite(animeId).collectLatest { isFav ->
                _uiState.update { it.copy(isFavorite = isFav) }
            }
        }
    }

    private fun observeProviders() {
        viewModelScope.launch {
            providerRepository.enabledProvidersFlow.collectLatest { providersList ->
                _uiState.update { state ->
                    val currentSel = state.selectedProvider
                    val newSel = if (currentSel == null || providersList.none { it.id == currentSel.id }) {
                        providersList.firstOrNull()
                    } else currentSel

                    state.copy(
                        providers = providersList,
                        selectedProvider = newSel
                    )
                }
                loadEpisodes()
            }
        }
    }

    fun loadAnimeDetails() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingAnime = true, animeError = null) }
            val result = animeRepository.getAnimeDetails(animeId)
            result.onSuccess { animeMedia ->
                _uiState.update {
                    it.copy(
                        anime = animeMedia,
                        isLoadingAnime = false
                    )
                }
                loadEpisodes()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoadingAnime = false,
                        animeError = err.message ?: "Failed to load anime details"
                    )
                }
            }
        }
    }

    fun selectProvider(provider: ProviderConfig) {
        if (_uiState.value.selectedProvider?.id != provider.id) {
            _uiState.update { it.copy(selectedProvider = provider) }
            loadEpisodes()
        }
    }

    fun loadEpisodes() {
        val anime = _uiState.value.anime ?: return
        val provider = _uiState.value.selectedProvider
        val titleToUse = _uiState.value.overrideTitle ?: anime.displayTitle

        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingEpisodes = true, episodesError = null) }
            val epResult = episodeRepository.getEpisodesForAnime(
                title = titleToUse,
                provider = provider,
                totalEpisodes = anime.episodes
            )
            epResult.onSuccess { list ->
                _uiState.update {
                    it.copy(
                        episodes = list,
                        isLoadingEpisodes = false
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        episodes = emptyList(),
                        isLoadingEpisodes = false,
                        episodesError = err.message ?: "Failed to scrape episode list from provider"
                    )
                }
            }
        }
    }

    fun retryEpisodes() {
        val anime = _uiState.value.anime
        if (anime != null) {
            val titleToUse = _uiState.value.overrideTitle ?: anime.displayTitle
            val provider = _uiState.value.selectedProvider
            episodeRepository.invalidateCacheForAnime(titleToUse, provider?.id)
        }
        loadEpisodes()
    }

    fun toggleFavorite() {
        val anime = _uiState.value.anime ?: return
        viewModelScope.launch {
            animeRepository.toggleFavorite(anime)
        }
    }

    // Wrong Title Search Dialog Actions
    fun openWrongTitleDialog() {
        val anime = _uiState.value.anime
        val initialQuery = _uiState.value.overrideTitle ?: anime?.displayTitle ?: ""
        _uiState.update {
            it.copy(
                showWrongTitleDialog = true,
                wrongTitleQuery = initialQuery,
                wrongTitleSearchResults = emptyList(),
                isSearchingWrongTitle = false
            )
        }
    }

    fun dismissWrongTitleDialog() {
        _uiState.update { it.copy(showWrongTitleDialog = false) }
    }

    fun updateWrongTitleQuery(query: String) {
        _uiState.update { it.copy(wrongTitleQuery = query) }
    }

    fun searchWrongTitle() {
        val query = _uiState.value.wrongTitleQuery
        val provider = _uiState.value.selectedProvider

        viewModelScope.launch {
            _uiState.update { it.copy(isSearchingWrongTitle = true) }
            val result = episodeRepository.searchProviderTitles(query, provider)
            result.onSuccess { matches ->
                _uiState.update {
                    it.copy(
                        wrongTitleSearchResults = matches,
                        isSearchingWrongTitle = false
                    )
                }
            }.onFailure {
                _uiState.update {
                    it.copy(
                        wrongTitleSearchResults = emptyList(),
                        isSearchingWrongTitle = false
                    )
                }
            }
        }
    }

    fun applyOverrideTitle(title: String) {
        _uiState.update {
            it.copy(
                overrideTitle = title.takeIf { t -> t.isNotBlank() },
                showWrongTitleDialog = false
            )
        }
        loadEpisodes()
    }

    fun resetOverrideTitle() {
        _uiState.update {
            it.copy(
                overrideTitle = null,
                showWrongTitleDialog = false
            )
        }
        loadEpisodes()
    }

    class Factory(
        private val animeId: Int,
        private val animeRepository: AnimeRepository,
        private val providerRepository: ProviderRepository,
        private val episodeRepository: EpisodeRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return DetailsViewModel(
                animeId,
                animeRepository,
                providerRepository,
                episodeRepository
            ) as T
        }
    }
}
