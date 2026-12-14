package com.example.kuronime.ui.settings

import com.example.kuronime.data.model.AppSettings
import com.example.kuronime.data.model.ProviderConfig

data class SettingsUiState(
    val appSettings: AppSettings = AppSettings(),
    val providers: List<ProviderConfig> = emptyList(),
    val isSyncingSources: Boolean = false,
    val syncMessage: String? = null,
    val syncSuccess: Boolean? = null
)
