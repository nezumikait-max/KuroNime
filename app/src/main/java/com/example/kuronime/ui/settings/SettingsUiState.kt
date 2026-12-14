package com.example.kuronime.ui.settings

import com.example.kuronime.data.model.AppSettings
import com.example.kuronime.data.model.ProviderConfig

enum class DiagnosticStepStatus {
    PENDING,
    RUNNING,
    SUCCESS,
    WARNING,
    ERROR
}

data class DiagnosticLogStep(
    val stepNumber: Int,
    val title: String,
    val status: DiagnosticStepStatus,
    val details: String
)

data class ScraperTestState(
    val selectedSourceId: String? = null,
    val query: String = "One Piece",
    val isRunning: Boolean = false,
    val steps: List<DiagnosticLogStep> = emptyList(),
    val summaryMessage: String? = null
)

data class SettingsUiState(
    val appSettings: AppSettings = AppSettings(),
    val providers: List<ProviderConfig> = emptyList(),
    val isSyncingSources: Boolean = false,
    val syncMessage: String? = null,
    val syncSuccess: Boolean? = null,
    val scraperTest: ScraperTestState = ScraperTestState()
)
