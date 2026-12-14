package com.example.kuronime

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.kuronime.ui.details.DetailsScreen
import com.example.kuronime.ui.details.DetailsViewModel
import com.example.kuronime.ui.discover.DiscoverScreen
import com.example.kuronime.ui.discover.DiscoverViewModel
import com.example.kuronime.ui.player.PlayerScreen
import com.example.kuronime.ui.player.PlayerViewModel
import com.example.kuronime.ui.settings.SettingsScreen
import com.example.kuronime.ui.settings.SettingsViewModel
import com.example.kuronime.ui.theme.KuroNimeTheme

sealed interface Screen {
    data object Discover : Screen
    data class Details(val animeId: Int) : Screen
    data class Player(
        val animeId: String,
        val episodeUrl: String,
        val animeTitle: String,
        val episodeNumber: Int,
        val headers: Map<String, String> = emptyMap(),
        val posterUrl: String? = null
    ) : Screen
    data object Settings : Screen
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as KuroNimeApplication

        setContent {
            KuroNimeTheme {
                val backStack = remember { mutableStateListOf<Screen>(Screen.Discover) }
                val currentScreen = backStack.lastOrNull() ?: Screen.Discover

                BackHandler(enabled = backStack.size > 1) {
                    backStack.removeAt(backStack.size - 1)
                }

                Surface(modifier = Modifier.fillMaxSize()) {
                    when (currentScreen) {
                        is Screen.Discover -> {
                            val discoverViewModel: DiscoverViewModel = viewModel(
                                factory = DiscoverViewModel.Factory(app.animeRepository)
                            )
                            DiscoverScreen(
                                viewModel = discoverViewModel,
                                onAnimeClick = { animeId ->
                                    backStack.add(Screen.Details(animeId))
                                },
                                onSettingsClick = {
                                    backStack.add(Screen.Settings)
                                }
                            )
                        }

                        is Screen.Details -> {
                            val detailsViewModel: DetailsViewModel = viewModel(
                                key = "details_${currentScreen.animeId}",
                                factory = DetailsViewModel.Factory(
                                    animeId = currentScreen.animeId,
                                    animeRepository = app.animeRepository,
                                    providerRepository = app.providerRepository,
                                    episodeRepository = app.episodeRepository
                                )
                            )

                            DetailsScreen(
                                viewModel = detailsViewModel,
                                onBackClick = {
                                    if (backStack.size > 1) backStack.removeAt(backStack.size - 1)
                                },
                                onEpisodeClick = { episodeInfo ->
                                    val anime = detailsViewModel.uiState.value.anime
                                    val selectedProvider = detailsViewModel.uiState.value.selectedProvider
                                    backStack.add(
                                        Screen.Player(
                                            animeId = currentScreen.animeId.toString(),
                                            episodeUrl = episodeInfo.episodeId,
                                            animeTitle = anime?.displayTitle ?: "Anime",
                                            episodeNumber = episodeInfo.episodeNumber,
                                            headers = selectedProvider?.headers ?: emptyMap(),
                                            posterUrl = anime?.coverImageLarge ?: anime?.coverImageMedium
                                        )
                                    )
                                }
                            )
                        }

                        is Screen.Player -> {
                            val playerViewModel: PlayerViewModel = viewModel(
                                key = "player_${currentScreen.animeId}_ep${currentScreen.episodeNumber}",
                                factory = PlayerViewModel.Factory(
                                    application = app,
                                    animeId = currentScreen.animeId,
                                    initialEpisodeUrl = currentScreen.episodeUrl,
                                    animeTitle = currentScreen.animeTitle,
                                    initialEpisodeNumber = currentScreen.episodeNumber,
                                    customHeaders = currentScreen.headers,
                                    posterUrl = currentScreen.posterUrl,
                                    animeRepository = app.animeRepository,
                                    episodeRepository = app.episodeRepository,
                                    providerRepository = app.providerRepository
                                )
                            )

                            PlayerScreen(
                                viewModel = playerViewModel,
                                onBackClick = {
                                    if (backStack.size > 1) backStack.removeAt(backStack.size - 1)
                                }
                            )
                        }

                        is Screen.Settings -> {
                            val settingsViewModel: SettingsViewModel = viewModel(
                                factory = SettingsViewModel.Factory(
                                    appSettingsRepository = app.appSettingsRepository,
                                    providerRepository = app.providerRepository,
                                    scraperEngine = app.scraperEngine,
                                    streamExtractor = app.streamExtractor
                                )
                            )

                            SettingsScreen(
                                viewModel = settingsViewModel,
                                onBackClick = {
                                    if (backStack.size > 1) backStack.removeAt(backStack.size - 1)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
