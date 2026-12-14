package com.example.kuronime.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.kuronime.data.model.AppSettings
import com.example.kuronime.data.model.ProviderConfig
import com.example.kuronime.ui.theme.KuroNimeTheme

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()

    SettingsContent(
        uiState = uiState,
        onBackClick = onBackClick,
        onSelectedProviderChange = viewModel::updateSelectedProviderId,
        onRemoteSourcesUrlChange = viewModel::updateRemoteSourcesUrl,
        onAniListAuthTokenChange = viewModel::updateAniListAuthToken,
        onAutoPlayNextChange = viewModel::updateAutoPlayNext,
        onPreferredQualityChange = viewModel::updatePreferredQuality,
        onSeekSecondsChange = viewModel::updateSeekSeconds,
        onPreferSubbedChange = viewModel::updatePreferSubbed,
        onToggleProviderEnabled = viewModel::toggleProviderEnabled,
        onSyncSources = viewModel::syncSources,
        onDismissSyncMessage = viewModel::dismissSyncMessage,
        onSelectScraperTestSource = viewModel::selectScraperTestSource,
        onScraperTestQueryChange = viewModel::updateScraperTestQuery,
        onRunScraperTest = viewModel::runScraperDiagnosticTest,
        onClearScraperTestLogs = viewModel::clearScraperTestLogs,
        modifier = modifier
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsContent(
    uiState: SettingsUiState,
    onBackClick: () -> Unit,
    onSelectedProviderChange: (String) -> Unit,
    onRemoteSourcesUrlChange: (String) -> Unit,
    onAniListAuthTokenChange: (String) -> Unit,
    onAutoPlayNextChange: (Boolean) -> Unit,
    onPreferredQualityChange: (String) -> Unit,
    onSeekSecondsChange: (Int) -> Unit,
    onPreferSubbedChange: (Boolean) -> Unit,
    onToggleProviderEnabled: (ProviderConfig) -> Unit,
    onSyncSources: () -> Unit,
    onDismissSyncMessage: () -> Unit,
    onSelectScraperTestSource: (String) -> Unit = {},
    onScraperTestQueryChange: (String) -> Unit = {},
    onRunScraperTest: () -> Unit = {},
    onClearScraperTestLogs: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "App Settings & Providers",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // AniList Integration Section
            var isTokenVisible by remember { mutableStateOf(false) }
            SettingsSectionCard(
                title = "AniList Integration (OAuth)",
                icon = Icons.Rounded.VpnKey
            ) {
                Text(
                    text = "Configure an optional AniList Bearer OAuth token to authenticate GraphQL queries & sync watchlist data:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))

                val tokenValue = uiState.appSettings.aniListAuthToken ?: ""

                OutlinedTextField(
                    value = tokenValue,
                    onValueChange = onAniListAuthTokenChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("AniList OAuth Token") },
                    placeholder = { Text("Enter Bearer Token...") },
                    singleLine = true,
                    visualTransformation = if (isTokenVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (tokenValue.isNotEmpty()) {
                                IconButton(onClick = { onAniListAuthTokenChange("") }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Clear,
                                        contentDescription = "Clear Token"
                                    )
                                }
                            }
                            IconButton(onClick = { isTokenVisible = !isTokenVisible }) {
                                Icon(
                                    imageVector = if (isTokenVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (isTokenVisible) "Hide Token" else "Show Token"
                                )
                            }
                        }
                    }
                )

                Spacer(modifier = Modifier.height(10.dp))

                Surface(
                    color = if (tokenValue.isNotBlank()) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (tokenValue.isNotBlank()) Icons.Rounded.CheckCircle else Icons.Rounded.Info,
                            contentDescription = null,
                            tint = if (tokenValue.isNotBlank()) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (tokenValue.isNotBlank()) "Status: OAuth Token Active & Persisted" else "Status: Optional (Anonymous Mode Active)",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = if (tokenValue.isNotBlank()) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }

            // Player Preferences Section
            SettingsSectionCard(
                title = "Player Preferences",
                icon = Icons.Rounded.Movie
            ) {
                // Auto Play Next Episode Card
                AutoPlayNextSwitchCard(
                    checked = uiState.appSettings.autoPlayNextEpisode,
                    onCheckedChange = onAutoPlayNextChange,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Prefer Subbed
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Prefer Subtitled (SUB)",
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium)
                        )
                        Text(
                            text = "Prefer SUB over DUB when scraping episode streams",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = uiState.appSettings.preferSubbed,
                        onCheckedChange = onPreferSubbedChange
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Quality Dropdown
                var qualityMenuExpanded by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Preferred Video Quality",
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium)
                    )

                    Box {
                        Button(onClick = { qualityMenuExpanded = true }) {
                            Icon(
                                imageVector = Icons.Rounded.HighQuality,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(uiState.appSettings.preferredQuality)
                        }

                        DropdownMenu(
                            expanded = qualityMenuExpanded,
                            onDismissRequest = { qualityMenuExpanded = false }
                        ) {
                            listOf("1080p", "720p", "480p", "360p", "Auto").forEach { quality ->
                                DropdownMenuItem(
                                    text = { Text(quality) },
                                    onClick = {
                                        onPreferredQualityChange(quality)
                                        qualityMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Provider Sources Configuration
            SettingsSectionCard(
                title = "Scraper Provider Sources",
                icon = Icons.Rounded.Subtitles
            ) {
                Text(
                    text = "Select default source provider for episode streams:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))

                uiState.providers.forEach { provider ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = provider.name,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontWeight = if (provider.id == uiState.appSettings.selectedProviderId) FontWeight.Bold else FontWeight.Normal
                                )
                            )
                            Text(
                                text = provider.baseUrl,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Button(
                                onClick = { onSelectedProviderChange(provider.id) },
                                enabled = provider.id != uiState.appSettings.selectedProviderId
                            ) {
                                Text(if (provider.id == uiState.appSettings.selectedProviderId) "Default" else "Set Default")
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            Switch(
                                checked = provider.enabled,
                                onCheckedChange = { onToggleProviderEnabled(provider) }
                            )
                        }
                    }
                }
            }

            // Test Scraper Diagnostic Panel
            TestScraperDiagnosticSection(
                providers = uiState.providers,
                testState = uiState.scraperTest,
                onSelectSource = onSelectScraperTestSource,
                onQueryChange = onScraperTestQueryChange,
                onRunTest = onRunScraperTest,
                onClearLogs = onClearScraperTestLogs
            )

            // Remote Source Sync Section
            SettingsSectionCard(
                title = "Remote Source Rules Sync",
                icon = Icons.Rounded.CloudDownload
            ) {
                Text(
                    text = "Sync scraper definitions from remote repository:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = uiState.appSettings.remoteSourcesUrl,
                    onValueChange = onRemoteSourcesUrlChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Remote Sources JSON URL") },
                    singleLine = true
                )

                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = onSyncSources,
                    enabled = !uiState.isSyncingSources,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (uiState.isSyncingSources) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Syncing Remote Providers...")
                    } else {
                        Icon(imageVector = Icons.Rounded.Refresh, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Fetch & Update Remote Sources")
                    }
                }

                if (uiState.syncMessage != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        color = if (uiState.syncSuccess == true) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (uiState.syncSuccess == true) Icons.Rounded.CheckCircle else Icons.Rounded.Error,
                                contentDescription = null,
                                tint = if (uiState.syncSuccess == true) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = uiState.syncMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (uiState.syncSuccess == true) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TestScraperDiagnosticSection(
    providers: List<ProviderConfig>,
    testState: ScraperTestState,
    onSelectSource: (String) -> Unit,
    onQueryChange: (String) -> Unit,
    onRunTest: () -> Unit,
    onClearLogs: () -> Unit
) {
    val activeProviders = remember(providers) {
        val enabled = providers.filter { it.enabled }
        enabled.ifEmpty { providers }
    }
    val selectedProvider = activeProviders.firstOrNull { it.id == testState.selectedSourceId }
        ?: providers.firstOrNull { it.id == testState.selectedSourceId }
        ?: activeProviders.firstOrNull()

    var sourceDropdownExpanded by remember { mutableStateOf(false) }

    SettingsSectionCard(
        title = "Test Scraper",
        icon = Icons.Rounded.BugReport
    ) {
        Text(
            text = "Run an end-to-end diagnostic check against an active source (Search -> Matches -> Episodes -> Stream Sniffer).",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(12.dp))

        // Active Source Selector
        Box(modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { if (activeProviders.isNotEmpty()) sourceDropdownExpanded = true },
                enabled = !testState.isRunning && activeProviders.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = selectedProvider?.name ?: "No active sources available",
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (selectedProvider != null) {
                            Text(
                                text = "${selectedProvider.baseUrl} • WebView: ${if (selectedProvider.useWebViewSniffer) "ON" else "OFF"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.Rounded.ArrowDropDown,
                        contentDescription = "Select Source"
                    )
                }
            }

            DropdownMenu(
                expanded = sourceDropdownExpanded,
                onDismissRequest = { sourceDropdownExpanded = false }
            ) {
                activeProviders.forEach { provider ->
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(
                                    text = provider.name,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                                )
                                Text(
                                    text = provider.baseUrl,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        },
                        onClick = {
                            onSelectSource(provider.id)
                            sourceDropdownExpanded = false
                        }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Test Query Input
        OutlinedTextField(
            value = testState.query,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            enabled = !testState.isRunning,
            label = { Text("Test Query") },
            placeholder = { Text("e.g., One Piece") },
            singleLine = true,
            trailingIcon = {
                if (testState.query.isNotEmpty() && !testState.isRunning) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(imageVector = Icons.Rounded.Clear, contentDescription = "Clear Query")
                    }
                }
            }
        )

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onRunTest,
                enabled = !testState.isRunning && selectedProvider != null && testState.query.isNotBlank(),
                modifier = Modifier.weight(1f)
            ) {
                if (testState.isRunning) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Running Diagnostics...")
                } else {
                    Icon(imageVector = Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Run Test")
                }
            }

            if (testState.steps.isNotEmpty() || testState.summaryMessage != null) {
                TextButton(onClick = onClearLogs) {
                    Text(if (testState.isRunning) "Stop" else "Clear")
                }
            }
        }

        if (testState.summaryMessage != null) {
            Spacer(modifier = Modifier.height(10.dp))
            val isSuccess = testState.summaryMessage.startsWith("Success", ignoreCase = true)
            Surface(
                color = if (isSuccess) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (isSuccess) Icons.Rounded.CheckCircle else Icons.Rounded.Error,
                        contentDescription = null,
                        tint = if (isSuccess) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = testState.summaryMessage,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (isSuccess) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }

        if (testState.steps.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(10.dp),
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                SelectionContainer {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        testState.steps.forEach { step ->
                            DiagnosticStepRow(step = step)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticStepRow(step: DiagnosticLogStep) {
    val statusColor = when (step.status) {
        DiagnosticStepStatus.SUCCESS -> MaterialTheme.colorScheme.primary
        DiagnosticStepStatus.ERROR -> MaterialTheme.colorScheme.error
        DiagnosticStepStatus.WARNING -> MaterialTheme.colorScheme.tertiary
        DiagnosticStepStatus.RUNNING -> MaterialTheme.colorScheme.secondary
        DiagnosticStepStatus.PENDING -> MaterialTheme.colorScheme.outline
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .padding(top = 2.dp)
                .size(20.dp),
            contentAlignment = Alignment.Center
        ) {
            when (step.status) {
                DiagnosticStepStatus.RUNNING -> CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    color = statusColor,
                    modifier = Modifier.size(16.dp)
                )
                DiagnosticStepStatus.SUCCESS -> Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Success",
                    tint = statusColor,
                    modifier = Modifier.size(18.dp)
                )
                DiagnosticStepStatus.ERROR -> Icon(
                    imageVector = Icons.Rounded.Error,
                    contentDescription = "Error",
                    tint = statusColor,
                    modifier = Modifier.size(18.dp)
                )
                DiagnosticStepStatus.WARNING -> Icon(
                    imageVector = Icons.Rounded.Warning,
                    contentDescription = "Warning",
                    tint = statusColor,
                    modifier = Modifier.size(18.dp)
                )
                DiagnosticStepStatus.PENDING -> Icon(
                    imageVector = Icons.Rounded.HourglassEmpty,
                    contentDescription = "Pending",
                    tint = statusColor,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${step.stepNumber}. ${step.title}",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = statusColor
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = step.details,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
fun SettingsSectionCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(bottom = 12.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            content()
        }
    }
}

@Composable
fun AutoPlayNextSwitchCard(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    isOverlay: Boolean = false
) {
    Surface(
        color = if (isOverlay) Color.Black.copy(alpha = 0.75f) else MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        tonalElevation = if (isOverlay) 0.dp else 4.dp,
        border = androidx.compose.foundation.BorderStroke(
            width = 1.dp,
            color = if (checked) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = if (checked) 0.2f else 0.1f),
                    shape = CircleShape,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.PlayCircle,
                            contentDescription = "Auto-Play Next Episode",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column {
                    Text(
                        text = "Auto-Play Next Episode",
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                        color = if (isOverlay) Color.White else MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (checked) "Automatically play next episode when video ends" else "Manual playback mode enabled",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isOverlay) Color.LightGray else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedTrackColor = MaterialTheme.colorScheme.primary,
                    uncheckedThumbColor = MaterialTheme.colorScheme.outline,
                    uncheckedTrackColor = if (isOverlay) Color.DarkGray else MaterialTheme.colorScheme.surfaceVariant
                )
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
fun SettingsScreenPreview() {
    KuroNimeTheme {
        SettingsContent(
            uiState = SettingsUiState(
                appSettings = AppSettings(
                    selectedProviderId = "gogoanime",
                    autoPlayNextEpisode = true,
                    preferredQuality = "1080p",
                    aniListAuthToken = "mock_token_123"
                ),
                providers = listOf(
                    ProviderConfig("gogoanime", "Gogoanime", "https://anitaku.pe", enabled = true),
                    ProviderConfig("hianime", "HiAnime", "https://hianime.to", enabled = true)
                )
            ),
            onBackClick = {},
            onSelectedProviderChange = {},
            onRemoteSourcesUrlChange = {},
            onAniListAuthTokenChange = {},
            onAutoPlayNextChange = {},
            onPreferredQualityChange = {},
            onSeekSecondsChange = {},
            onPreferSubbedChange = {},
            onToggleProviderEnabled = {},
            onSyncSources = {},
            onDismissSyncMessage = {}
        )
    }
}
