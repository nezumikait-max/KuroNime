package com.example.kuronime

import android.app.Application
import com.example.kuronime.data.local.datastore.AppSettingsRepository
import com.example.kuronime.data.local.db.KuroNimeDatabase
import com.example.kuronime.data.network.anilist.AniListApiClient
import com.example.kuronime.data.network.sources.RemoteSourceFetcher
import com.example.kuronime.data.network.sources.SourceScraperEngine
import com.example.kuronime.data.network.sources.StreamExtractor
import com.example.kuronime.data.network.sources.WebViewStreamExtractor
import com.example.kuronime.data.repository.AnimeRepository
import com.example.kuronime.data.repository.EpisodeRepository
import com.example.kuronime.data.repository.ProviderRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class KuroNimeApplication : Application() {

    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val database by lazy { KuroNimeDatabase.getInstance(this) }
    val appSettingsRepository by lazy { AppSettingsRepository(this) }

    val okHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    val aniListApiClient by lazy { AniListApiClient(okHttpClient) }

    val remoteSourceFetcher by lazy {
        RemoteSourceFetcher(
            context = this,
            providerConfigDao = database.providerConfigDao(),
            okHttpClient = okHttpClient
        )
    }

    val scraperEngine by lazy { SourceScraperEngine(okHttpClient) }
    val webViewStreamExtractor by lazy { WebViewStreamExtractor(this) }
    val streamExtractor by lazy { StreamExtractor(this, scraperEngine, webViewStreamExtractor) }

    val animeRepository by lazy {
        AnimeRepository(
            aniListApiClient = aniListApiClient,
            watchProgressDao = database.watchProgressDao(),
            favoriteAnimeDao = database.favoriteAnimeDao()
        )
    }

    val providerRepository by lazy {
        ProviderRepository(
            providerConfigDao = database.providerConfigDao(),
            remoteSourceFetcher = remoteSourceFetcher,
            appSettingsRepository = appSettingsRepository
        )
    }

    val episodeRepository by lazy {
        EpisodeRepository(
            okHttpClient = okHttpClient,
            scraperEngine = scraperEngine,
            streamExtractor = streamExtractor
        )
    }

    override fun onCreate() {
        super.onCreate()
        applicationScope.launch {
            appSettingsRepository.appSettingsFlow.collect { settings ->
                aniListApiClient.authToken = settings.aniListAuthToken
            }
        }
        applicationScope.launch {
            providerRepository.initializeSources()
        }
    }
}
