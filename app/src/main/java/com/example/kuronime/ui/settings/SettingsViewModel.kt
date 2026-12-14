package com.example.kuronime.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.kuronime.data.local.datastore.AppSettingsRepository
import com.example.kuronime.data.model.ProviderConfig
import com.example.kuronime.data.repository.ProviderRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val appSettingsRepository: AppSettingsRepository,
    private val providerRepository: ProviderRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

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
                _uiState.update { it.copy(providers = providersList) }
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

    class Factory(
        private val appSettingsRepository: AppSettingsRepository,
        private val providerRepository: ProviderRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SettingsViewModel(appSettingsRepository, providerRepository) as T
        }
    }
}
