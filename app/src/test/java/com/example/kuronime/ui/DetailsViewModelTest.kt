package com.example.kuronime.ui

import com.example.kuronime.data.local.db.dao.FavoriteAnimeDao
import com.example.kuronime.data.local.db.dao.ProviderConfigDao
import com.example.kuronime.data.local.db.dao.WatchProgressDao
import com.example.kuronime.data.local.db.entity.FavoriteAnimeEntity
import com.example.kuronime.data.local.db.entity.ProviderConfigEntity
import com.example.kuronime.data.local.db.entity.WatchProgressEntity
import com.example.kuronime.data.model.AnimeMedia
import com.example.kuronime.data.model.EpisodeInfo
import com.example.kuronime.data.model.ProviderConfig
import com.example.kuronime.data.network.anilist.AniListApiClient
import com.example.kuronime.data.network.sources.RemoteSourceFetcher
import com.example.kuronime.data.repository.AnimeRepository
import com.example.kuronime.data.repository.EpisodeRepository
import com.example.kuronime.data.repository.ProviderRepository
import com.example.kuronime.ui.details.DetailsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DetailsViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    private val fakeAnime = AnimeMedia(
        id = 100,
        titleEnglish = "Attack on Titan",
        titleRomaji = "Shingeki no Kyojin",
        episodes = 25,
        averageScore = 90
    )

    private val provider1 = ProviderConfig("gogoanime", "Gogoanime", "https://anitaku.pe")
    private val provider2 = ProviderConfig("hianime", "HiAnime", "https://hianime.to")

    private val fakeApiClient = AniListApiClient(OkHttpClient())

    private val fakeWatchProgressDao = object : WatchProgressDao {
        override fun getAllWatchProgress(): Flow<List<WatchProgressEntity>> = flowOf(emptyList())
        override fun getRecentlyWatched(limit: Int): Flow<List<WatchProgressEntity>> = flowOf(emptyList())
        override fun getWatchProgressForAnime(animeId: String): Flow<WatchProgressEntity?> = flowOf(null)
        override suspend fun getWatchProgressSync(animeId: String): WatchProgressEntity? = null
        override suspend fun saveProgress(progress: WatchProgressEntity) {}
        override suspend fun deleteProgressForAnime(animeId: String) {}
        override suspend fun clearAll() {}
    }

    private val fakeFavoriteDao = object : FavoriteAnimeDao {
        private var isFav = false
        override fun getAllFavorites(): Flow<List<FavoriteAnimeEntity>> = flowOf(emptyList())
        override fun isFavorite(animeId: Int): Flow<Boolean> = flowOf(isFav)
        override suspend fun isFavoriteSync(animeId: Int): Boolean = isFav
        override suspend fun insertFavorite(anime: FavoriteAnimeEntity) { isFav = true }
        override suspend fun deleteFavorite(anime: FavoriteAnimeEntity) { isFav = false }
        override suspend fun deleteFavoriteById(animeId: Int) { isFav = false }
    }

    private val fakeAnimeRepository = object : AnimeRepository(fakeApiClient, fakeWatchProgressDao, fakeFavoriteDao) {
        override suspend fun getAnimeDetails(id: Int): Result<AnimeMedia> {
            return Result.success(fakeAnime)
        }
    }

    private val fakeProviderDao = object : ProviderConfigDao {
        override fun getAllProviders(): Flow<List<ProviderConfigEntity>> = flowOf(listOf(
            ProviderConfigEntity.fromDomainModel(provider1),
            ProviderConfigEntity.fromDomainModel(provider2)
        ))
        override fun getEnabledProviders(): Flow<List<ProviderConfigEntity>> = flowOf(listOf(
            ProviderConfigEntity.fromDomainModel(provider1),
            ProviderConfigEntity.fromDomainModel(provider2)
        ))
        override suspend fun getEnabledProvidersSync(): List<ProviderConfigEntity> = listOf(
            ProviderConfigEntity.fromDomainModel(provider1),
            ProviderConfigEntity.fromDomainModel(provider2)
        )
        override suspend fun getProviderById(id: String): ProviderConfigEntity? = null
        override suspend fun insertOrUpdate(config: ProviderConfigEntity) {}
        override suspend fun insertOrUpdateAll(configs: List<ProviderConfigEntity>) {}
        override suspend fun update(config: ProviderConfigEntity) {}
        override suspend fun deleteById(id: String) {}
        override suspend fun clearAll() {}
    }

    private val fakeProviderRepository = object : ProviderRepository(
        providerConfigDao = fakeProviderDao,
        remoteSourceFetcher = RemoteSourceFetcher(
            context = object : android.content.ContextWrapper(null) {},
            providerConfigDao = fakeProviderDao
        )
    ) {
        override val enabledProvidersFlow: Flow<List<ProviderConfig>> = flowOf(listOf(provider1, provider2))
        override val allProvidersFlow: Flow<List<ProviderConfig>> = flowOf(listOf(provider1, provider2))
    }

    private val fakeEpisodeRepository = object : EpisodeRepository() {
        override suspend fun getEpisodesForAnime(
            title: String,
            provider: ProviderConfig?,
            totalEpisodes: Int?
        ): Result<List<EpisodeInfo>> {
            val count = totalEpisodes ?: 12
            val list = (1..count).map { EpisodeInfo("ep-$it", it, "$title Ep $it") }
            return Result.success(list)
        }

        override suspend fun searchProviderTitles(query: String, provider: ProviderConfig?): Result<List<String>> {
            return Result.success(listOf(query, "$query (TV)"))
        }
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun loadAnimeDetails_loadsAnimeAndEpisodes() = runTest {
        val viewModel = DetailsViewModel(
            animeId = 100,
            animeRepository = fakeAnimeRepository,
            providerRepository = fakeProviderRepository,
            episodeRepository = fakeEpisodeRepository
        )

        val state = viewModel.uiState.value
        assertFalse(state.isLoadingAnime)
        assertNotNull(state.anime)
        assertEquals("Attack on Titan", state.anime?.displayTitle)
        assertEquals(25, state.episodes.size)
    }

    @Test
    fun wrongTitleDialog_appliesCustomOverrideTitle() = runTest {
        val viewModel = DetailsViewModel(
            animeId = 100,
            animeRepository = fakeAnimeRepository,
            providerRepository = fakeProviderRepository,
            episodeRepository = fakeEpisodeRepository
        )

        viewModel.openWrongTitleDialog()
        assertTrue(viewModel.uiState.value.showWrongTitleDialog)

        viewModel.updateWrongTitleQuery("Shingeki no Kyojin S1")
        viewModel.searchWrongTitle()
        assertEquals(2, viewModel.uiState.value.wrongTitleSearchResults.size)

        viewModel.applyOverrideTitle("Shingeki no Kyojin S1")
        assertFalse(viewModel.uiState.value.showWrongTitleDialog)
        assertEquals("Shingeki no Kyojin S1", viewModel.uiState.value.overrideTitle)
        assertTrue(viewModel.uiState.value.episodes.first().title?.contains("Shingeki no Kyojin S1") == true)

        viewModel.resetOverrideTitle()
        assertNull(viewModel.uiState.value.overrideTitle)
    }
}
