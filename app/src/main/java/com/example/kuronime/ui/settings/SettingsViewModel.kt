package com.example.kuronime.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.kuronime.data.local.datastore.AppSettingsRepository
import com.example.kuronime.data.model.ProviderConfig
import com.example.kuronime.data.model.toSniffedStream
import com.example.kuronime.data.network.sources.SourceScraperEngine
import com.example.kuronime.data.network.sources.StreamExtractor
import com.example.kuronime.data.repository.ProviderRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val appSettingsRepository: AppSettingsRepository,
    private val providerRepository: ProviderRepository,
    private val scraperEngine: SourceScraperEngine? = null,
    private val streamExtractor: StreamExtractor? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private var diagnosticJob: Job? = null

    init {
        observeSettings()
        observeProviders()
    }

    private fun observeSettings() {
        viewModelScope.launch {
            appSettingsRepository.appSettingsFlow.collectLatest { settings ->
                _uiState.update { it.copy(appSettings = settings) }
            }
        }
    }

    private fun observeProviders() {
        viewModelScope.launch {
            providerRepository.allProvidersFlow.collectLatest { providersList ->
                _uiState.update { state ->
                    val currentSelectedTestId = state.scraperTest.selectedSourceId
                    val validSelected = providersList.any { it.id == currentSelectedTestId }
                    val defaultTestSourceId = if (validSelected) {
                        currentSelectedTestId
                    } else {
                        providersList.firstOrNull { it.enabled }?.id ?: providersList.firstOrNull()?.id
                    }
                    state.copy(
                        providers = providersList,
                        scraperTest = state.scraperTest.copy(selectedSourceId = defaultTestSourceId)
                    )
                }
            }
        }
    }

    fun updateSelectedProviderId(id: String) {
        viewModelScope.launch {
            appSettingsRepository.updateSelectedProviderId(id)
        }
    }

    fun updateRemoteSourcesUrl(url: String) {
        viewModelScope.launch {
            appSettingsRepository.updateRemoteSourcesUrl(url)
        }
    }

    fun updateAutoPlayNext(enabled: Boolean) {
        viewModelScope.launch {
            appSettingsRepository.updateAutoPlayNext(enabled)
        }
    }

    fun updatePreferredQuality(quality: String) {
        viewModelScope.launch {
            appSettingsRepository.updatePreferredQuality(quality)
        }
    }

    fun updateDarkMode(enabled: Boolean) {
        viewModelScope.launch {
            appSettingsRepository.updateDarkMode(enabled)
        }
    }

    fun updateSeekSeconds(seconds: Int) {
        viewModelScope.launch {
            appSettingsRepository.updateSeekSeconds(seconds)
        }
    }

    fun updatePreferSubbed(preferSubbed: Boolean) {
        viewModelScope.launch {
            appSettingsRepository.updatePreferSubbed(preferSubbed)
        }
    }

    fun updateAutoSkipIntro(enabled: Boolean) {
        viewModelScope.launch {
            appSettingsRepository.updateAutoSkipIntro(enabled)
        }
    }

    fun updateAniListAuthToken(token: String) {
        viewModelScope.launch {
            appSettingsRepository.updateAniListAuthToken(token.ifBlank { null })
        }
    }

    fun toggleProviderEnabled(provider: ProviderConfig) {
        viewModelScope.launch {
            val updated = provider.copy(enabled = !provider.enabled)
            providerRepository.updateProviderConfig(updated)
        }
    }

    fun syncSources() {
        val url = _uiState.value.appSettings.remoteSourcesUrl
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncingSources = true, syncMessage = null, syncSuccess = null) }
            val result = providerRepository.syncRemoteSources(url)
            result.onSuccess { list ->
                _uiState.update {
                    it.copy(
                        isSyncingSources = false,
                        syncMessage = "Successfully updated ${list.size} source providers!",
                        syncSuccess = true
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isSyncingSources = false,
                        syncMessage = err.message ?: "Failed to sync remote sources",
                        syncSuccess = false
                    )
                }
            }
        }
    }

    fun dismissSyncMessage() {
        _uiState.update { it.copy(syncMessage = null, syncSuccess = null) }
    }

    fun selectScraperTestSource(sourceId: String) {
        _uiState.update { state ->
            state.copy(scraperTest = state.scraperTest.copy(selectedSourceId = sourceId))
        }
    }

    fun updateScraperTestQuery(query: String) {
        _uiState.update { state ->
            state.copy(scraperTest = state.scraperTest.copy(query = query))
        }
    }

    fun clearScraperTestLogs() {
        diagnosticJob?.cancel()
        _uiState.update { state ->
            state.copy(
                scraperTest = state.scraperTest.copy(
                    isRunning = false,
                    steps = emptyList(),
                    summaryMessage = null
                )
            )
        }
    }

    fun runScraperDiagnosticTest() {
        val currentState = _uiState.value
        val provider = currentState.providers.firstOrNull { it.id == currentState.scraperTest.selectedSourceId }
            ?: currentState.providers.firstOrNull { it.enabled }
            ?: currentState.providers.firstOrNull()

        val query = currentState.scraperTest.query.trim()
        if (provider == null) {
            _uiState.update { state ->
                state.copy(
                    scraperTest = state.scraperTest.copy(
                        isRunning = false,
                        summaryMessage = "No source available to test. Sync or enable a source first."
                    )
                )
            }
            return
        }
        if (query.isBlank()) {
            _uiState.update { state ->
                state.copy(
                    scraperTest = state.scraperTest.copy(
                        isRunning = false,
                        summaryMessage = "Please enter a test query (e.g., \"One Piece\")."
                    )
                )
            }
            return
        }

        val engine = scraperEngine ?: SourceScraperEngine()

        diagnosticJob?.cancel()
        diagnosticJob = viewModelScope.launch {
            val steps = mutableListOf(
                DiagnosticLogStep(1, "Search Request", DiagnosticStepStatus.RUNNING, "Requesting search page for \"$query\" on ${provider.name}..."),
                DiagnosticLogStep(2, "Search Matches", DiagnosticStepStatus.PENDING, "Waiting for search response..."),
                DiagnosticLogStep(3, "Episode List", DiagnosticStepStatus.PENDING, "Waiting for top search match..."),
                DiagnosticLogStep(4, "Stream Extraction", DiagnosticStepStatus.PENDING, "Waiting for Episode 1 URL...")
            )

            fun publish(running: Boolean = true, summary: String? = null) {
                _uiState.update { state ->
                    state.copy(
                        scraperTest = state.scraperTest.copy(
                            isRunning = running,
                            steps = steps.toList(),
                            summaryMessage = summary
                        )
                    )
                }
            }

            publish()

            // Step 1 & Step 2: Search
            val searchAttempt = engine.searchAnimeDetailed(provider, query)
            val httpStatusLabel = formatHttpStatus(searchAttempt.httpStatus)
            val step1Status = when {
                searchAttempt.isCloudflareChallenge -> DiagnosticStepStatus.ERROR
                searchAttempt.httpStatus in 200..299 -> DiagnosticStepStatus.SUCCESS
                else -> DiagnosticStepStatus.ERROR
            }
            val step1Details = buildString {
                append("URL: ${searchAttempt.requestedUrl ?: "(none)"}\n")
                append("HTTP Status: $httpStatusLabel")
                if (searchAttempt.isCloudflareChallenge) {
                    append("\nBlocked: Cloudflare challenge detected")
                } else if (step1Status == DiagnosticStepStatus.ERROR && !searchAttempt.errorMessage.isNullOrBlank()) {
                    append("\nError: ${searchAttempt.errorMessage}")
                }
            }
            steps[0] = DiagnosticLogStep(1, "Search Request", step1Status, step1Details)

            if (searchAttempt.results.isEmpty()) {
                val errDetails = searchAttempt.errorMessage ?: "0 search results matched."
                steps[1] = DiagnosticLogStep(2, "Search Matches", DiagnosticStepStatus.ERROR, "Matched: 0\n$errDetails")
                steps[2] = DiagnosticLogStep(3, "Episode List", DiagnosticStepStatus.WARNING, "Skipped (no search match)")
                steps[3] = DiagnosticLogStep(4, "Stream Extraction", DiagnosticStepStatus.WARNING, "Skipped (no episode URL)")
                publish(running = false, summary = "Stopped at Step 2: $errDetails")
                return@launch
            }

            val topMatch = searchAttempt.results.first()
            steps[1] = DiagnosticLogStep(
                stepNumber = 2,
                title = "Search Matches",
                status = DiagnosticStepStatus.SUCCESS,
                details = "Matched: ${searchAttempt.results.size} result(s)\nTop Match: ${topMatch.title}\nURL: ${topMatch.url}"
            )
            steps[2] = DiagnosticLogStep(
                stepNumber = 3,
                title = "Episode List",
                status = DiagnosticStepStatus.RUNNING,
                details = "Fetching episodes from ${topMatch.url}..."
            )
            publish()

            // Step 3: Episodes
            val jsRenderer: (suspend (String, Map<String, String>) -> String?)? =
                if (provider.useWebViewSniffer && streamExtractor != null) {
                    { url, headers -> streamExtractor.renderJsPageHtml(url, headers) }
                } else {
                    null
                }
            val epAttempt = engine.fetchEpisodesDetailed(provider, topMatch.url, jsHtmlRenderer = jsRenderer)
            val epHttpLabel = formatHttpStatus(epAttempt.httpStatus)
            if (epAttempt.episodes.isEmpty()) {
                val epErr = epAttempt.errorMessage ?: "0 episodes found."
                steps[2] = DiagnosticLogStep(
                    stepNumber = 3,
                    title = "Episode List",
                    status = DiagnosticStepStatus.ERROR,
                    details = "Episodes Found: 0 (HTTP $epHttpLabel)\n$epErr"
                )
                steps[3] = DiagnosticLogStep(4, "Stream Extraction", DiagnosticStepStatus.WARNING, "Skipped (no episodes found)")
                publish(running = false, summary = "Stopped at Step 3: $epErr")
                return@launch
            }

            val episode1 = epAttempt.episodes.firstOrNull { it.episodeNumber == 1 } ?: epAttempt.episodes.first()
            val epDetails = buildString {
                append("Episodes Found: ${epAttempt.episodes.size} (HTTP $epHttpLabel)")
                if (epAttempt.usedWebViewFallback) {
                    append(" [WebView JS DOM]")
                }
                append("\nEpisode ${episode1.episodeNumber} URL: ${episode1.url}")
            }
            steps[2] = DiagnosticLogStep(3, "Episode List", DiagnosticStepStatus.SUCCESS, epDetails)
            steps[3] = DiagnosticLogStep(
                stepNumber = 4,
                title = "Stream Extraction",
                status = DiagnosticStepStatus.RUNNING,
                details = if (provider.useWebViewSniffer) {
                    "Extracting direct link or sniffing via WebView (up to 15s)..."
                } else {
                    "Extracting direct .m3u8/.mp4 link..."
                }
            )
            publish()

            // Step 4: Stream extraction
            val streamResult = if (streamExtractor != null) {
                streamExtractor.extractSniffedStream(provider, episode1.url)
            } else {
                val staticSource = engine.extractStreamSource(provider, episode1.url)
                if (staticSource != null && staticSource.url.isNotBlank()) {
                    Result.success(staticSource.toSniffedStream())
                } else {
                    Result.failure(IllegalStateException("No static stream found (WebView StreamExtractor not attached)."))
                }
            }

            streamResult.onSuccess { sniffed ->
                val referer = sniffed.getHeaderIgnoreCase("Referer") ?: "(none)"
                val userAgent = sniffed.getHeaderIgnoreCase("User-Agent") ?: "(default)"
                val origin = sniffed.getHeaderIgnoreCase("Origin")
                val streamDetails = buildString {
                    append("Stream URL: ${sniffed.streamUrl}\n")
                    append("Format: ${if (sniffed.isM3u8) "HLS (.m3u8)" else "MP4 / Direct"}\n")
                    append("Referer: $referer\n")
                    if (!origin.isNullOrBlank()) {
                        append("Origin: $origin\n")
                    }
                    append("User-Agent: ${userAgent.take(64)}${if (userAgent.length > 64) "…" else ""}")
                    if (sniffed.subtitles.isNotEmpty()) {
                        append("\nSubtitles: ${sniffed.subtitles.size} track(s) (${sniffed.subtitles.joinToString { it.label ?: it.lang }})")
                    }
                }
                steps[3] = DiagnosticLogStep(4, "Stream Extraction", DiagnosticStepStatus.SUCCESS, streamDetails)
                publish(running = false, summary = "Success! Stream resolved for ${provider.name}.")
            }.onFailure { err ->
                val errMsg = err.message ?: "Stream extraction failed."
                steps[3] = DiagnosticLogStep(
                    stepNumber = 4,
                    title = "Stream Extraction",
                    status = DiagnosticStepStatus.ERROR,
                    details = "Error: $errMsg"
                )
                publish(running = false, summary = "Failed at Step 4: $errMsg")
            }
        }
    }

    private fun formatHttpStatus(statusCode: Int?): String = when {
        statusCode == null -> "N/A"
        statusCode < 0 -> "Network Error"
        else -> statusCode.toString()
    }

    override fun onCleared() {
        diagnosticJob?.cancel()
        super.onCleared()
    }

    class Factory(
        private val appSettingsRepository: AppSettingsRepository,
        private val providerRepository: ProviderRepository,
        private val scraperEngine: SourceScraperEngine? = null,
        private val streamExtractor: StreamExtractor? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SettingsViewModel(
                appSettingsRepository = appSettingsRepository,
                providerRepository = providerRepository,
                scraperEngine = scraperEngine,
                streamExtractor = streamExtractor
            ) as T
        }
    }
}
