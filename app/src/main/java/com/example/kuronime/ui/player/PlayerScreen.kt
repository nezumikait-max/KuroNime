package com.example.kuronime.ui.player

import android.app.Activity
import android.content.res.Configuration
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.kuronime.data.model.ProviderConfig
import com.example.kuronime.ui.theme.KuroNimeTheme
import kotlinx.coroutines.delay

import android.content.pm.ActivityInfo
import com.example.kuronime.ui.settings.AutoPlayNextSwitchCard
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.rounded.Info

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    val exoPlayer by viewModel.exoPlayerFlow.collectAsState()
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val effectiveFullscreen = uiState.isFullscreen || isLandscape

    // Force landscape mode when PlayerScreen is launched, safely restore unspecified on dispose
    DisposableEffect(Unit) {
        val activity = context as? Activity
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE

        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    // Responsive fullscreen system bars behavior
    DisposableEffect(effectiveFullscreen) {
        val activity = context as? Activity
        val window = activity?.window
        val windowInsetsController = window?.let { WindowCompat.getInsetsController(it, it.decorView) }

        if (effectiveFullscreen) {
            windowInsetsController?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            windowInsetsController?.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            windowInsetsController?.show(WindowInsetsCompat.Type.systemBars())
        }

        onDispose {
            windowInsetsController?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    PlayerContent(
        uiState = uiState,
        exoPlayer = exoPlayer,
        effectiveFullscreen = effectiveFullscreen,
        onBackClick = onBackClick,
        onTogglePlayPause = viewModel::togglePlayPause,
        onSeekTo = viewModel::seekTo,
        onRewind10s = viewModel::rewind10s,
        onForward10s = viewModel::forward10s,
        onPlaybackSpeedSelect = viewModel::setPlaybackSpeed,
        onQualitySelect = viewModel::selectQuality,
        onToggleControls = viewModel::toggleControlsVisibility,
        onToggleFullscreen = viewModel::toggleFullscreen,
        onNextEpisode = viewModel::playNextEpisode,
        onPreviousEpisode = viewModel::playPreviousEpisode,
        onSelectProvider = viewModel::selectProvider,
        onToggleAutoPlayNext = viewModel::toggleAutoPlayNext,
        onRetry = { viewModel.loadEpisodesAndStream(uiState.episodeUrl, uiState.episodeNumber) },
        modifier = modifier
    )
}

@OptIn(UnstableApi::class)
@Composable
fun PlayerContent(
    uiState: PlayerUiState,
    exoPlayer: ExoPlayer?,
    effectiveFullscreen: Boolean,
    onBackClick: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onRewind10s: () -> Unit,
    onForward10s: () -> Unit,
    onPlaybackSpeedSelect: (Float) -> Unit,
    onQualitySelect: (String) -> Unit,
    onToggleControls: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onNextEpisode: () -> Unit,
    onPreviousEpisode: () -> Unit,
    onSelectProvider: (ProviderConfig) -> Unit,
    onToggleAutoPlayNext: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showDoubleTapAnimation by remember { mutableStateOf<DoubleTapType?>(null) }

    LaunchedEffect(uiState.doubleTapSeekFeedback) {
        uiState.doubleTapSeekFeedback?.let { feedback ->
            showDoubleTapAnimation = feedback.type
            delay(600)
            showDoubleTapAnimation = null
        }
    }

    // Video Player Surface Composable
    @Composable
    fun VideoPlayerSurface(playerModifier: Modifier = Modifier) {
        Box(
            modifier = playerModifier
                .background(Color.Black)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { onToggleControls() },
                        onDoubleTap = { offset ->
                            val width = size.width
                            if (offset.x < width * 0.4f) {
                                onRewind10s()
                            } else if (offset.x > width * 0.6f) {
                                onForward10s()
                            } else {
                                onToggleControls()
                            }
                        }
                    )
                }
        ) {
            // ExoPlayer Media View
            if (exoPlayer != null) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            player = exoPlayer
                            useController = false
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        }
                    },
                    update = { view ->
                        if (view.player !== exoPlayer) {
                            view.player = exoPlayer
                        }
                    },
                    onRelease = { view ->
                        view.player = null
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Clear Loading Indicator & State Feedback
            if (uiState.isLoading) {
                Surface(
                    color = Color.Black.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = uiState.loadingMessage,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            // Fallback Stream Info Banner
            if (uiState.isFallbackStream || uiState.fallbackBannerMessage != null) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.95f),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 16.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = "Fallback Info",
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = uiState.fallbackBannerMessage ?: "Playing Fallback Stream (Scraped source unavailable)",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
            }

            // Error Overlay with Retry & Provider Fallback
            if (uiState.errorMessage != null) {
                PlayerErrorOverlay(
                    errorMessage = uiState.errorMessage,
                    providers = uiState.providers,
                    selectedProvider = uiState.selectedProvider,
                    onRetry = onRetry,
                    onSelectProvider = onSelectProvider,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Double-Tap Feedback Overlay Indicators
            showDoubleTapAnimation?.let { type ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 48.dp),
                    contentAlignment = if (type == DoubleTapType.REWIND_10S) Alignment.CenterStart else Alignment.CenterEnd
                ) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.7f),
                        shape = CircleShape
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (type == DoubleTapType.REWIND_10S) Icons.Rounded.Replay10 else Icons.Rounded.Forward10,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (type == DoubleTapType.REWIND_10S) "-10s" else "+10s",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = Color.White
                            )
                        }
                    }
                }
            }

            // Custom Controls Overlay
            AnimatedVisibility(
                visible = uiState.isControlsVisible,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.7f),
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.8f)
                                )
                            )
                        )
                ) {
                    // Top Control Bar
                    TopControlBar(
                        animeTitle = uiState.animeTitle,
                        episodeNumber = uiState.episodeNumber,
                        episodeTitle = uiState.episodeTitle,
                        currentSpeed = uiState.playbackSpeed,
                        currentQuality = uiState.selectedQuality,
                        availableQualities = uiState.availableQualities,
                        autoPlayNextEpisode = uiState.autoPlayNextEpisode,
                        isFullscreen = effectiveFullscreen,
                        onBackClick = onBackClick,
                        onPlaybackSpeedSelect = onPlaybackSpeedSelect,
                        onQualitySelect = onQualitySelect,
                        onToggleAutoPlayNext = onToggleAutoPlayNext,
                        onToggleFullscreen = onToggleFullscreen,
                        modifier = Modifier.align(Alignment.TopCenter)
                    )

                    // Center Media Action Controls
                    CenterMediaControls(
                        isPlaying = uiState.isPlaying,
                        hasPrevious = uiState.hasPreviousEpisode,
                        hasNext = uiState.hasNextEpisode,
                        onTogglePlayPause = onTogglePlayPause,
                        onRewind10s = onRewind10s,
                        onForward10s = onForward10s,
                        onPreviousEpisode = onPreviousEpisode,
                        onNextEpisode = onNextEpisode,
                        modifier = Modifier.align(Alignment.Center)
                    )

                    // Bottom Seekbar & Duration Control Bar
                    BottomControlBar(
                        currentPositionMs = uiState.currentPositionMs,
                        durationMs = uiState.durationMs,
                        onSeekTo = onSeekTo,
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }
        }
    }

    if (effectiveFullscreen) {
        // Landscape or Fullscreen Mode Layout
        VideoPlayerSurface(playerModifier = modifier.fillMaxSize())
    } else {
        // Portrait Responsive Layout (16:9 Video Top + Details Below)
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            VideoPlayerSurface(
                playerModifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
            )

            // Scrollable Details & Controls Below Video in Portrait
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
            ) {
                Text(
                    text = uiState.animeTitle,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = uiState.episodeTitle ?: "Episode ${uiState.episodeNumber}",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Auto-Play Next Episode Switch Card
                AutoPlayNextSwitchCard(
                    checked = uiState.autoPlayNextEpisode,
                    onCheckedChange = { onToggleAutoPlayNext() },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Provider Switcher Selector Card
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Active Stream Provider",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = uiState.selectedProvider?.name ?: "Default Source",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        PlayerProviderDropdown(
                            providers = uiState.providers,
                            selectedProvider = uiState.selectedProvider,
                            onSelectProvider = onSelectProvider
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Quick Navigation Controls Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onPreviousEpisode,
                        enabled = uiState.hasPreviousEpisode,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipPrevious,
                            contentDescription = "Previous Episode"
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Previous")
                    }

                    Button(
                        onClick = onNextEpisode,
                        enabled = uiState.hasNextEpisode,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Next Ep")
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = "Next Episode"
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PlayerErrorOverlay(
    errorMessage: String,
    providers: List<ProviderConfig>,
    selectedProvider: ProviderConfig?,
    onRetry: () -> Unit,
    onSelectProvider: (ProviderConfig) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color.Black.copy(alpha = 0.9f),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Warning,
                contentDescription = "Error",
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(48.dp)
            )

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "Stream Playback Error",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.error
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = errorMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(20.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(onClick = onRetry) {
                    Icon(imageVector = Icons.Rounded.Refresh, contentDescription = "Retry")
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Retry Stream")
                }

                if (providers.isNotEmpty()) {
                    PlayerProviderDropdown(
                        providers = providers,
                        selectedProvider = selectedProvider,
                        onSelectProvider = onSelectProvider,
                        buttonLabel = "Change Provider"
                    )
                }
            }
        }
    }
}

@Composable
fun PlayerProviderDropdown(
    providers: List<ProviderConfig>,
    selectedProvider: ProviderConfig?,
    onSelectProvider: (ProviderConfig) -> Unit,
    buttonLabel: String? = null
) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(8.dp),
            onClick = { expanded = true }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = buttonLabel ?: (selectedProvider?.name ?: "Provider"),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "Expand Providers",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            providers.forEach { provider ->
                DropdownMenuItem(
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(provider.name)
                            if (provider.id == selectedProvider?.id) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Selected",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    },
                    onClick = {
                        onSelectProvider(provider)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
fun TopControlBar(
    animeTitle: String,
    episodeNumber: Int,
    episodeTitle: String?,
    currentSpeed: Float,
    currentQuality: String,
    availableQualities: List<String>,
    modifier: Modifier = Modifier,
    autoPlayNextEpisode: Boolean = true,
    isFullscreen: Boolean = false,
    onBackClick: () -> Unit = {},
    onPlaybackSpeedSelect: (Float) -> Unit = {},
    onQualitySelect: (String) -> Unit = {},
    onToggleAutoPlayNext: () -> Unit = {},
    onToggleFullscreen: () -> Unit = {}
) {
    var speedMenuExpanded by remember { mutableStateOf(false) }
    var qualityMenuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            IconButton(
                onClick = onBackClick,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.4f))
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = Color.White
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column {
                Text(
                    text = animeTitle,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = episodeTitle ?: "Episode $episodeNumber",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.LightGray,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            // Auto-Play Toggle Button
            IconButton(
                onClick = onToggleAutoPlayNext,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (autoPlayNextEpisode) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.5f))
            ) {
                Icon(
                    imageVector = Icons.Default.PlayCircle,
                    contentDescription = "Auto-Play Next Episode",
                    tint = Color.White
                )
            }

            Spacer(modifier = Modifier.width(8.dp))
            // Speed Dropdown Button
            Box {
                Surface(
                    color = Color.Black.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(16.dp),
                    onClick = { speedMenuExpanded = true }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Speed,
                            contentDescription = "Playback Speed",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "${currentSpeed}x",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color.White
                        )
                    }
                }

                DropdownMenu(
                    expanded = speedMenuExpanded,
                    onDismissRequest = { speedMenuExpanded = false }
                ) {
                    listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { speed ->
                        DropdownMenuItem(
                            text = { Text("${speed}x") },
                            onClick = {
                                onPlaybackSpeedSelect(speed)
                                speedMenuExpanded = false
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Quality Dropdown Button
            Box {
                Surface(
                    color = Color.Black.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(16.dp),
                    onClick = { qualityMenuExpanded = true }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.HighQuality,
                            contentDescription = "Stream Quality",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = currentQuality,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color.White
                        )
                    }
                }

                DropdownMenu(
                    expanded = qualityMenuExpanded,
                    onDismissRequest = { qualityMenuExpanded = false }
                ) {
                    availableQualities.forEach { quality ->
                        DropdownMenuItem(
                            text = { Text(quality) },
                            onClick = {
                                onQualitySelect(quality)
                                qualityMenuExpanded = false
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Fullscreen Toggle Button
            IconButton(
                onClick = onToggleFullscreen,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.5f))
            ) {
                Icon(
                    imageVector = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                    contentDescription = if (isFullscreen) "Exit Fullscreen" else "Fullscreen",
                    tint = Color.White
                )
            }
        }
    }
}

@Composable
fun CenterMediaControls(
    isPlaying: Boolean,
    hasPrevious: Boolean,
    hasNext: Boolean,
    onTogglePlayPause: () -> Unit,
    onRewind10s: () -> Unit,
    onForward10s: () -> Unit,
    onPreviousEpisode: () -> Unit,
    onNextEpisode: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        // Previous Episode Button
        IconButton(
            onClick = onPreviousEpisode,
            enabled = hasPrevious,
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(if (hasPrevious) Color.Black.copy(alpha = 0.5f) else Color.Gray.copy(alpha = 0.2f))
        ) {
            Icon(
                imageVector = Icons.Rounded.SkipPrevious,
                contentDescription = "Previous Episode",
                tint = if (hasPrevious) Color.White else Color.Gray
            )
        }

        // Rewind 10s Button
        IconButton(
            onClick = onRewind10s,
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.5f))
        ) {
            Icon(
                imageVector = Icons.Rounded.Replay10,
                contentDescription = "Rewind 10s",
                tint = Color.White,
                modifier = Modifier.size(28.dp)
            )
        }

        // Play/Pause Main FAB Button
        Surface(
            onClick = onTogglePlayPause,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(64.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    tint = Color.White,
                    modifier = Modifier.size(36.dp)
                )
            }
        }

        // Forward 10s Button
        IconButton(
            onClick = onForward10s,
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.5f))
        ) {
            Icon(
                imageVector = Icons.Rounded.Forward10,
                contentDescription = "Forward 10s",
                tint = Color.White,
                modifier = Modifier.size(28.dp)
            )
        }

        // Next Episode Button
        IconButton(
            onClick = onNextEpisode,
            enabled = hasNext,
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(if (hasNext) Color.Black.copy(alpha = 0.5f) else Color.Gray.copy(alpha = 0.2f))
        ) {
            Icon(
                imageVector = Icons.Rounded.SkipNext,
                contentDescription = "Next Episode",
                tint = if (hasNext) Color.White else Color.Gray
            )
        }
    }
}

@Composable
fun BottomControlBar(
    currentPositionMs: Long,
    durationMs: Long,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var isDraggingSlider by remember { mutableStateOf(false) }
    var dragPositionMs by remember { mutableFloatStateOf(0f) }

    val sliderPosition = if (isDraggingSlider) dragPositionMs else currentPositionMs.toFloat()
    val maxRange = durationMs.coerceAtLeast(1L).toFloat()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = formatDuration(if (isDraggingSlider) dragPositionMs.toLong() else currentPositionMs),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = Color.White
            )

            Text(
                text = formatDuration(durationMs),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = Color.LightGray
            )
        }

        Slider(
            value = sliderPosition.coerceIn(0f, maxRange),
            onValueChange = { newValue ->
                isDraggingSlider = true
                dragPositionMs = newValue
            },
            onValueChangeFinished = {
                onSeekTo(dragPositionMs.toLong())
                isDraggingSlider = false
            },
            valueRange = 0f..maxRange,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = Color.White.copy(alpha = 0.3f)
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

fun formatDuration(positionMs: Long): String {
    val totalSeconds = (positionMs / 1000).coerceAtLeast(0)
    val seconds = totalSeconds % 60
    val minutes = (totalSeconds / 60) % 60
    val hours = totalSeconds / 3600

    return if (hours > 0) {
        String.format("%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format("%02d:%02d", minutes, seconds)
    }
}

@Preview(device = "spec:parent=pixel_7,orientation=landscape")
@Composable
fun PlayerScreenPreview() {
    KuroNimeTheme {
        PlayerContent(
            uiState = PlayerUiState(
                animeTitle = "Attack on Titan Final Season",
                episodeNumber = 1,
                episodeTitle = "Episode 1 - The Other Side of the Ocean",
                isLoading = false,
                currentPositionMs = 350000L,
                durationMs = 1420000L,
                isPlaying = true,
                hasNextEpisode = true,
                hasPreviousEpisode = false
            ),
            exoPlayer = null,
            effectiveFullscreen = true,
            onBackClick = {},
            onTogglePlayPause = {},
            onSeekTo = {},
            onRewind10s = {},
            onForward10s = {},
            onPlaybackSpeedSelect = {},
            onQualitySelect = {},
            onToggleControls = {},
            onToggleFullscreen = {},
            onNextEpisode = {},
            onPreviousEpisode = {},
            onSelectProvider = {},
            onToggleAutoPlayNext = {},
            onRetry = {}
        )
    }
}
