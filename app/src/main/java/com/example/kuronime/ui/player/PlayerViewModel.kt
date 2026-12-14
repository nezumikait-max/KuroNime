package com.example.kuronime.ui.player

import android.app.Application
import android.net.Uri
import androidx.annotation.OptIn
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.example.kuronime.data.model.EpisodeInfo
import com.example.kuronime.data.model.ProviderConfig
import com.example.kuronime.data.model.WatchProgress
import com.example.kuronime.data.repository.AnimeRepository
import com.example.kuronime.data.repository.EpisodeRepository
import com.example.kuronime.data.repository.ProviderRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

@OptIn(UnstableApi::class)
class PlayerViewModel(
    application: Application,
    private val animeId: String,
    private val initialEpisodeUrl: String,
    private val animeTitle: String,
    private val initialEpisodeNumber: Int,
    private val customHeaders: Map<String, String> = emptyMap(),
    private val posterUrl: String? = null,
    private val animeRepository: AnimeRepository,
    private val episodeRepository: EpisodeRepository,
    private val providerRepository: ProviderRepository
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(
        PlayerUiState(
            animeId = animeId,
            episodeUrl = initialEpisodeUrl,
            animeTitle = animeTitle,
            episodeNumber = initialEpisodeNumber,
            posterUrl = posterUrl
        )
    )
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    val exoPlayer: ExoPlayer by lazy {
        val headers = mutableMapOf(
            "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
        )
        headers.putAll(customHeaders)

        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setDefaultRequestProperties(headers)

        val mediaSourceFactory = DefaultMediaSourceFactory(application)
            .setDataSourceFactory(httpDataSourceFactory)

        ExoPlayer.Builder(application)
            .setMediaSourceFactory(mediaSourceFactory)
            .build()
            .apply {
                addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        when (playbackState) {
                            Player.STATE_BUFFERING -> {
                                _uiState.update { it.copy(isLoading = true, loadingMessage = "Buffering video...") }
                            }
                            Player.STATE_READY -> {
                                _uiState.update { state ->
                                    state.copy(
                                        isLoading = false,
                                        errorMessage = null,
                                        durationMs = duration.coerceAtLeast(0L),
                                        currentPositionMs = currentPosition.coerceAtLeast(0L)
                                    )
                                }
                            }
                            Player.STATE_ENDED -> {
                                _uiState.update { it.copy(isLoading = false, isCompleted = true) }
                                if (_uiState.value.autoPlayNextEpisode && _uiState.value.hasNextEpisode) {
                                    playNextEpisode()
                                }
                            }
                            Player.STATE_IDLE -> {
                                // Idle state
                            }
                        }
                    }

                    override fun onIsLoadingChanged(isLoading: Boolean) {
                        if (exoPlayer.playbackState == Player.STATE_BUFFERING) {
                            _uiState.update { it.copy(isLoading = isLoading) }
                        }
                    }

                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        _uiState.update { it.copy(isPlaying = isPlaying) }
                        if (isPlaying) {
                            startTracking()
                        } else {
                            stopTracking()
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        val readableMsg = when (error.errorCode) {
                            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "HTTP server error (${error.message ?: "403/404 Forbidden"})"
                            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED -> "Network connection failed"
                            PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE -> "Invalid stream format"
                            PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED -> "Cleartext (http) traffic not permitted"
                            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
                            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED -> "Malformed stream content"
                            else -> error.localizedMessage ?: "Playback error (${error.errorCodeName})"
                        }
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                isPlaying = false,
                                errorMessage = "Playback Error: $readableMsg"
                            )
                        }
                    }
                })
            }
    }

    private var availableEpisodes: List<EpisodeInfo> = emptyList()
    private var trackingJob: Job? = null
    private var autoHideControlsJob: Job? = null

    init {
        observeProviders()
        loadEpisodesAndStream(initialEpisodeUrl, initialEpisodeNumber)
        resetAutoHideTimer()
    }

    private fun observeProviders() {
        viewModelScope.launch {
            providerRepository.enabledProvidersFlow.collect { providerList ->
                _uiState.update { state ->
                    val currentSel = state.selectedProvider ?: providerList.firstOrNull()
                    state.copy(
                        providers = providerList,
                        selectedProvider = currentSel
                    )
                }
            }
        }
    }

    private fun startTracking() {
        trackingJob?.cancel()
        trackingJob = viewModelScope.launch {
            while (isActive) {
                val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                val dur = exoPlayer.duration.coerceAtLeast(0L)
                val completed = dur > 0 && (pos >= dur * 0.95 || (dur - pos) <= 5000)
                _uiState.update {
                    it.copy(
                        currentPositionMs = pos,
                        durationMs = dur,
                        isCompleted = completed,
                        isPlaying = true
                    )
                }
                delay(1000)
                saveWatchProgress()
            }
        }
    }

    private fun stopTracking() {
        trackingJob?.cancel()
        trackingJob = null
        saveWatchProgress()
    }

    fun loadEpisodesAndStream(episodeUrl: String, episodeNumber: Int) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    loadingMessage = "Extracting video stream...",
                    errorMessage = null,
                    episodeUrl = episodeUrl,
                    episodeNumber = episodeNumber,
                    episodeTitle = "Episode $episodeNumber"
                )
            }

            val selectedProvider = _uiState.value.selectedProvider ?: providerRepository.enabledProvidersFlow.firstOrNull()?.firstOrNull()

            // Fetch episode list for next/previous navigation buttons
            val epListResult = episodeRepository.getEpisodesForAnime(
                title = animeTitle,
                provider = selectedProvider
            )
            if (epListResult.isSuccess) {
                availableEpisodes = epListResult.getOrDefault(emptyList())
                val currentIndex = availableEpisodes.indexOfFirst { it.episodeNumber == episodeNumber }
                val hasNext = if (currentIndex != -1) currentIndex < availableEpisodes.size - 1 else true
                val hasPrev = if (currentIndex != -1) currentIndex > 0 else episodeNumber > 1
                _uiState.update {
                    it.copy(
                        hasNextEpisode = hasNext,
                        hasPreviousEpisode = hasPrev
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        hasNextEpisode = true,
                        hasPreviousEpisode = episodeNumber > 1
                    )
                }
            }

            // Fetch video stream source with strict 12s timeout
            val sourceResult = withTimeoutOrNull(12_000L) {
                episodeRepository.getVideoSource(selectedProvider, episodeUrl)
            }

            if (sourceResult == null) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "Stream extraction timed out after 12s. Please retry or try selecting a different provider."
                    )
                }
                return@launch
            }

            sourceResult.onSuccess { source ->
                if (source.url.isBlank()) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = "Invalid or empty video stream link extracted."
                        )
                    }
                    return@onSuccess
                }

                _uiState.update { it.copy(loadingMessage = "Loading player...") }

                val mediaItem = MediaItem.fromUri(Uri.parse(source.url))
                exoPlayer.setMediaItem(mediaItem)
                exoPlayer.prepare()
                exoPlayer.playWhenReady = true

                // Check Room watch progress for auto-resume
                val savedProgress = animeRepository.getWatchProgressForAnime(animeId).firstOrNull()
                if (savedProgress != null && savedProgress.episodeNumber == episodeNumber && savedProgress.playbackPositionMs > 0) {
                    val resumePos = savedProgress.playbackPositionMs
                    if (savedProgress.durationMs == 0L || resumePos < savedProgress.durationMs - 5000) {
                        exoPlayer.seekTo(resumePos)
                    }
                }

                val isFallback = source.isFallback || source.url.contains("test-streams.mux.dev")
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        currentVideoSource = source,
                        isFallbackStream = isFallback,
                        fallbackBannerMessage = if (isFallback) "Playing Fallback Stream (${selectedProvider?.name ?: "Provider"} unavailable)" else null
                    )
                }
            }.onFailure { _ ->
                val fallbackSource = com.example.kuronime.data.model.VideoSource(
                    url = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8",
                    quality = "720p (HLS)",
                    isM3u8 = true,
                    serverName = "Fallback Stream",
                    isFallback = true
                )
                val mediaItem = MediaItem.fromUri(Uri.parse(fallbackSource.url))
                exoPlayer.setMediaItem(mediaItem)
                exoPlayer.prepare()
                exoPlayer.playWhenReady = true

                _uiState.update {
                    it.copy(
                        isLoading = false,
                        currentVideoSource = fallbackSource,
                        isFallbackStream = true,
                        fallbackBannerMessage = "Playing Fallback Stream (${selectedProvider?.name ?: "Provider"} unavailable)",
                        errorMessage = null
                    )
                }
            }
        }
    }

    fun toggleAutoPlayNext() {
        _uiState.update { it.copy(autoPlayNextEpisode = !it.autoPlayNextEpisode) }
    }

    fun selectProvider(provider: ProviderConfig) {
        if (_uiState.value.selectedProvider?.id != provider.id) {
            _uiState.update { it.copy(selectedProvider = provider) }
            loadEpisodesAndStream(_uiState.value.episodeUrl, _uiState.value.episodeNumber)
        }
    }

    fun toggleFullscreen() {
        _uiState.update { it.copy(isFullscreen = !it.isFullscreen) }
    }

    fun togglePlayPause() {
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
            _uiState.update { it.copy(isPlaying = false) }
        } else {
            exoPlayer.play()
            _uiState.update { it.copy(isPlaying = true) }
        }
        saveWatchProgress()
        resetAutoHideTimer()
    }

    fun seekTo(positionMs: Long) {
        val dur = exoPlayer.duration.coerceAtLeast(0L)
        val target = positionMs.coerceIn(0L, if (dur > 0) dur else Long.MAX_VALUE)
        exoPlayer.seekTo(target)
        _uiState.update { it.copy(currentPositionMs = target) }
        saveWatchProgress()
        resetAutoHideTimer()
    }

    fun rewind10s() {
        val current = exoPlayer.currentPosition.coerceAtLeast(0L)
        val target = (current - 10000L).coerceAtLeast(0L)
        exoPlayer.seekTo(target)
        _uiState.update {
            it.copy(
                currentPositionMs = target,
                doubleTapSeekFeedback = DoubleTapFeedback(DoubleTapType.REWIND_10S)
            )
        }
        saveWatchProgress()
        resetAutoHideTimer()
    }

    fun forward10s() {
        val current = exoPlayer.currentPosition.coerceAtLeast(0L)
        val dur = exoPlayer.duration.coerceAtLeast(0L)
        val target = (current + 10000L).coerceAtMost(if (dur > 0) dur else Long.MAX_VALUE)
        exoPlayer.seekTo(target)
        _uiState.update {
            it.copy(
                currentPositionMs = target,
                doubleTapSeekFeedback = DoubleTapFeedback(DoubleTapType.FORWARD_10S)
            )
        }
        saveWatchProgress()
        resetAutoHideTimer()
    }

    fun setPlaybackSpeed(speed: Float) {
        exoPlayer.playbackParameters = PlaybackParameters(speed)
        _uiState.update { it.copy(playbackSpeed = speed) }
        resetAutoHideTimer()
    }

    fun selectQuality(quality: String) {
        _uiState.update { it.copy(selectedQuality = quality) }
        resetAutoHideTimer()
    }

    fun toggleControlsVisibility() {
        val newVisible = !_uiState.value.isControlsVisible
        _uiState.update { it.copy(isControlsVisible = newVisible) }
        if (newVisible) {
            resetAutoHideTimer()
        }
    }

    fun playNextEpisode() {
        val currentEp = _uiState.value.episodeNumber
        val nextEpIndex = availableEpisodes.indexOfFirst { it.episodeNumber == currentEp + 1 }
        val nextEpUrl = if (nextEpIndex != -1) availableEpisodes[nextEpIndex].episodeId else "$initialEpisodeUrl-next"
        loadEpisodesAndStream(nextEpUrl, currentEp + 1)
    }

    fun playPreviousEpisode() {
        val currentEp = _uiState.value.episodeNumber
        if (currentEp <= 1) return
        val prevEpIndex = availableEpisodes.indexOfFirst { it.episodeNumber == currentEp - 1 }
        val prevEpUrl = if (prevEpIndex != -1) availableEpisodes[prevEpIndex].episodeId else "$initialEpisodeUrl-prev"
        loadEpisodesAndStream(prevEpUrl, currentEp - 1)
    }

    fun saveWatchProgress() {
        val state = _uiState.value
        if (state.durationMs > 0L && state.currentPositionMs >= 0L) {
            val completed = state.currentPositionMs >= (state.durationMs * 0.95) || (state.durationMs - state.currentPositionMs <= 5000)
            val progress = WatchProgress(
                animeId = state.animeId,
                animeTitle = state.animeTitle,
                episodeNumber = state.episodeNumber,
                episodeTitle = state.episodeTitle ?: "Episode ${state.episodeNumber}",
                playbackPositionMs = state.currentPositionMs,
                durationMs = state.durationMs,
                lastWatchedTimestamp = System.currentTimeMillis(),
                completed = completed,
                posterUrl = state.posterUrl
            )
            viewModelScope.launch {
                animeRepository.saveWatchProgress(progress)
            }
        }
    }

    private fun resetAutoHideTimer() {
        autoHideControlsJob?.cancel()
        autoHideControlsJob = viewModelScope.launch {
            delay(4000)
            if (_uiState.value.isPlaying) {
                _uiState.update { it.copy(isControlsVisible = false) }
            }
        }
    }

    override fun onCleared() {
        saveWatchProgress()
        exoPlayer.release()
        super.onCleared()
    }

    class Factory(
        private val application: Application,
        private val animeId: String,
        private val initialEpisodeUrl: String,
        private val animeTitle: String,
        private val initialEpisodeNumber: Int,
        private val customHeaders: Map<String, String> = emptyMap(),
        private val posterUrl: String? = null,
        private val animeRepository: AnimeRepository,
        private val episodeRepository: EpisodeRepository,
        private val providerRepository: ProviderRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return PlayerViewModel(
                application,
                animeId,
                initialEpisodeUrl,
                animeTitle,
                initialEpisodeNumber,
                customHeaders,
                posterUrl,
                animeRepository,
                episodeRepository,
                providerRepository
            ) as T
        }
    }
}
