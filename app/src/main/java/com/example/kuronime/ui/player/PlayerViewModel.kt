package com.example.kuronime.ui.player

import android.app.Application
import android.net.Uri
import androidx.annotation.OptIn
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.example.kuronime.data.model.EpisodeInfo
import com.example.kuronime.data.model.ProviderConfig
import com.example.kuronime.data.model.SniffedStream
import com.example.kuronime.data.model.SubtitleTrack
import com.example.kuronime.data.model.WatchProgress
import com.example.kuronime.data.network.sources.WebViewStreamExtractor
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

    private val _exoPlayer = MutableStateFlow<ExoPlayer?>(null)
    val exoPlayerFlow: StateFlow<ExoPlayer?> = _exoPlayer.asStateFlow()

    private val currentPlayer: ExoPlayer?
        get() = _exoPlayer.value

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

    private fun createPlayerListener(player: ExoPlayer): Player.Listener = object : Player.Listener {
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
                            durationMs = player.duration.coerceAtLeast(0L),
                            currentPositionMs = player.currentPosition.coerceAtLeast(0L)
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
            if (player.playbackState == Player.STATE_BUFFERING) {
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
    }

    private fun buildHttpDataSourceFactory(
        sniffedStream: SniffedStream,
        activeSourceBaseUrl: String?
    ): DefaultHttpDataSource.Factory {
        val capturedUserAgent = sniffedStream.getHeaderIgnoreCase("User-Agent")
            ?: customHeaders.entries.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }?.value
            ?: WebViewStreamExtractor.DEFAULT_USER_AGENT

        val capturedReferer = sniffedStream.getHeaderIgnoreCase("Referer")
            ?: customHeaders.entries.firstOrNull { it.key.equals("Referer", ignoreCase = true) }?.value
            ?: activeSourceBaseUrl

        val capturedOrigin = sniffedStream.getHeaderIgnoreCase("Origin")
            ?: customHeaders.entries.firstOrNull { it.key.equals("Origin", ignoreCase = true) }?.value
            ?: WebViewStreamExtractor.extractOriginFromUrl(capturedReferer)
            ?: WebViewStreamExtractor.extractOriginFromUrl(activeSourceBaseUrl)

        val requestProperties = linkedMapOf<String, String>()
        if (!capturedReferer.isNullOrBlank()) {
            requestProperties["Referer"] = capturedReferer
        }
        if (!capturedOrigin.isNullOrBlank()) {
            requestProperties["Origin"] = capturedOrigin
        }

        // Preserve any additional captured headers (e.g. Cookie) without duplicating UA/Referer/Origin
        sniffedStream.headers.forEach { (key, value) ->
            if (value.isNotBlank() &&
                !key.equals("User-Agent", ignoreCase = true) &&
                !key.equals("Referer", ignoreCase = true) &&
                !key.equals("Origin", ignoreCase = true)
            ) {
                requestProperties[key] = value
            }
        }

        return DefaultHttpDataSource.Factory()
            .setUserAgent(capturedUserAgent)
            .setDefaultRequestProperties(requestProperties)
            .setAllowCrossProtocolRedirects(true)
    }

    private fun buildSubtitleConfigurations(subtitles: List<SubtitleTrack>): List<MediaItem.SubtitleConfiguration> {
        return subtitles
            .filter { it.url.isNotBlank() }
            .distinctBy { it.url.lowercase() }
            .mapIndexed { index, track ->
                val lowerUrl = track.url.lowercase()
                val mimeType = when {
                    lowerUrl.contains(".vtt") -> MimeTypes.TEXT_VTT
                    lowerUrl.contains(".srt") -> MimeTypes.APPLICATION_SUBRIP
                    lowerUrl.contains(".ass") || lowerUrl.contains(".ssa") -> MimeTypes.TEXT_SSA
                    else -> MimeTypes.TEXT_VTT
                }
                MediaItem.SubtitleConfiguration.Builder(Uri.parse(track.url))
                    .setMimeType(mimeType)
                    .setLanguage(track.lang.ifBlank { "en" })
                    .setLabel(track.label?.takeIf { it.isNotBlank() } ?: track.lang.ifBlank { "Subtitles ${index + 1}" })
                    .setSelectionFlags(if (index == 0) C.SELECTION_FLAG_DEFAULT else 0)
                    .build()
            }
    }

    fun playSniffedStream(
        sniffedStream: SniffedStream,
        activeSourceBaseUrl: String? = _uiState.value.selectedProvider?.baseUrl,
        resumePositionMs: Long = 0L
    ) {
        stopTracking()

        val appContext = getApplication<Application>()
        val httpDataSourceFactory = buildHttpDataSourceFactory(sniffedStream, activeSourceBaseUrl)
        val mediaSourceFactory = DefaultMediaSourceFactory(appContext)
            .setDataSourceFactory(httpDataSourceFactory)

        val oldPlayer = _exoPlayer.value
        val newPlayer = ExoPlayer.Builder(appContext)
            .setMediaSourceFactory(mediaSourceFactory)
            .build()

        newPlayer.addListener(createPlayerListener(newPlayer))
        newPlayer.playbackParameters = PlaybackParameters(_uiState.value.playbackSpeed)

        val subtitleConfigs = buildSubtitleConfigurations(sniffedStream.subtitles)
        val mediaItemBuilder = MediaItem.Builder()
            .setUri(Uri.parse(sniffedStream.streamUrl))
            .setSubtitleConfigurations(subtitleConfigs)

        if (sniffedStream.isM3u8 || sniffedStream.streamUrl.contains(".m3u8", ignoreCase = true)) {
            mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }

        val mediaItem = mediaItemBuilder.build()

        _exoPlayer.value = newPlayer
        oldPlayer?.release()

        newPlayer.setMediaItem(mediaItem)
        newPlayer.prepare()
        if (resumePositionMs > 0L) {
            newPlayer.seekTo(resumePositionMs)
        }
        newPlayer.playWhenReady = true
    }

    private fun startTracking() {
        trackingJob?.cancel()
        trackingJob = viewModelScope.launch {
            while (isActive) {
                val player = currentPlayer ?: break
                val pos = player.currentPosition.coerceAtLeast(0L)
                val dur = player.duration.coerceAtLeast(0L)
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
                    isFallbackStream = false,
                    fallbackBannerMessage = null,
                    episodeUrl = episodeUrl,
                    episodeNumber = episodeNumber,
                    episodeTitle = "Episode $episodeNumber"
                )
            }

            val selectedProvider = _uiState.value.selectedProvider
                ?: providerRepository.enabledProvidersFlow.firstOrNull()?.firstOrNull()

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
                val epTitle = availableEpisodes.getOrNull(currentIndex)?.title ?: "Episode $episodeNumber"

                _uiState.update {
                    it.copy(
                        episodeTitle = epTitle,
                        hasNextEpisode = hasNext,
                        hasPreviousEpisode = hasPrev
                    )
                }
            }

            _uiState.update {
                it.copy(
                    loadingMessage = if (selectedProvider?.useWebViewSniffer == true) {
                        "Sniffing stream from ${selectedProvider.name}..."
                    } else {
                        "Extracting stream from ${selectedProvider?.name ?: "source"}..."
                    }
                )
            }

            // Allow enough time for fast Jsoup extraction + 15s WebView sniffer
            val streamResult = withTimeoutOrNull(25_000L) {
                episodeRepository.getSniffedStream(selectedProvider, episodeUrl)
            }

            if (streamResult == null) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "Stream extraction timed out after 25s. Please retry or switch provider."
                    )
                }
                return@launch
            }

            streamResult.onSuccess { sniffedStream ->
                if (sniffedStream.streamUrl.isBlank()) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = "Invalid or empty video stream link extracted."
                        )
                    }
                    return@onSuccess
                }

                _uiState.update { it.copy(loadingMessage = "Initializing player...") }

                // Check Room watch progress for auto-resume
                var resumePos = 0L
                val savedProgress = animeRepository.getWatchProgressForAnime(animeId).firstOrNull()
                if (savedProgress != null && savedProgress.episodeNumber == episodeNumber && savedProgress.playbackPositionMs > 0) {
                    val savedPos = savedProgress.playbackPositionMs
                    if (savedProgress.durationMs == 0L || savedPos < savedProgress.durationMs - 5000) {
                        resumePos = savedPos
                    }
                }

                playSniffedStream(
                    sniffedStream = sniffedStream,
                    activeSourceBaseUrl = selectedProvider?.baseUrl,
                    resumePositionMs = resumePos
                )

                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = null,
                        currentSniffedStream = sniffedStream,
                        currentVideoSource = sniffedStream.toVideoSource(),
                        isFallbackStream = false,
                        fallbackBannerMessage = null
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isPlaying = false,
                        errorMessage = err.message ?: "Failed to resolve video stream from ${selectedProvider?.name ?: "provider"}."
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
        val player = currentPlayer ?: return
        if (player.isPlaying) {
            player.pause()
            _uiState.update { it.copy(isPlaying = false) }
        } else {
            player.play()
            _uiState.update { it.copy(isPlaying = true) }
        }
        saveWatchProgress()
        resetAutoHideTimer()
    }

    fun seekTo(positionMs: Long) {
        val player = currentPlayer ?: return
        val dur = player.duration.coerceAtLeast(0L)
        val target = positionMs.coerceIn(0L, if (dur > 0) dur else Long.MAX_VALUE)
        player.seekTo(target)
        _uiState.update { it.copy(currentPositionMs = target) }
        saveWatchProgress()
        resetAutoHideTimer()
    }

    fun rewind10s() {
        val player = currentPlayer ?: return
        val current = player.currentPosition.coerceAtLeast(0L)
        val target = (current - 10000L).coerceAtLeast(0L)
        player.seekTo(target)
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
        val player = currentPlayer ?: return
        val current = player.currentPosition.coerceAtLeast(0L)
        val dur = player.duration.coerceAtLeast(0L)
        val target = (current + 10000L).coerceAtMost(if (dur > 0) dur else Long.MAX_VALUE)
        player.seekTo(target)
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
        currentPlayer?.playbackParameters = PlaybackParameters(speed)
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
        stopTracking()
        _exoPlayer.value?.release()
        _exoPlayer.value = null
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
