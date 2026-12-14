package com.example.kuronime.ui

import com.example.kuronime.data.local.db.dao.FavoriteAnimeDao
import com.example.kuronime.data.local.db.dao.WatchProgressDao
import com.example.kuronime.data.local.db.entity.FavoriteAnimeEntity
import com.example.kuronime.data.local.db.entity.WatchProgressEntity
import com.example.kuronime.data.model.AnimeMedia
import com.example.kuronime.data.network.anilist.AniListApiClient
import com.example.kuronime.data.repository.AnimeRepository
import com.example.kuronime.ui.discover.DiscoverViewModel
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DiscoverViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    private val fakeAnime = AnimeMedia(
        id = 1,
        titleEnglish = "One Piece",
        titleRomaji = "One Piece",
        averageScore = 89,
        format = "TV",
        genres = listOf("Action", "Adventure")
    )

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
        override fun getAllFavorites(): Flow<List<FavoriteAnimeEntity>> = flowOf(emptyList())
        override fun isFavorite(animeId: Int): Flow<Boolean> = flowOf(false)
        override suspend fun isFavoriteSync(animeId: Int): Boolean = false
        override suspend fun insertFavorite(anime: FavoriteAnimeEntity) {}
        override suspend fun deleteFavorite(anime: FavoriteAnimeEntity) {}
        override suspend fun deleteFavoriteById(animeId: Int) {}
    }

    private val fakeAnimeRepository = object : AnimeRepository(fakeApiClient, fakeWatchProgressDao, fakeFavoriteDao) {
        var shouldFail = false

        override suspend fun getTrendingAnime(page: Int, perPage: Int): Result<List<AnimeMedia>> {
            return if (shouldFail) Result.failure(Exception("Network error")) else Result.success(listOf(fakeAnime))
        }

        override suspend fun getPopularAnime(page: Int, perPage: Int): Result<List<AnimeMedia>> {
            return if (shouldFail) Result.failure(Exception("Network error")) else Result.success(listOf(fakeAnime))
        }

        override suspend fun getTopRatedAnime(page: Int, perPage: Int): Result<List<AnimeMedia>> {
            return if (shouldFail) Result.failure(Exception("Network error")) else Result.success(listOf(fakeAnime))
        }

        override suspend fun searchAnime(
            query: String,
            page: Int,
            perPage: Int,
            genre: String?,
            format: String?
        ): Result<List<AnimeMedia>> {
            return if (shouldFail) Result.failure(Exception("Search error")) else Result.success(listOf(fakeAnime))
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
    fun loadHomeData_populatesTrendingAndPopular() = runTest {
        fakeAnimeRepository.shouldFail = false
        val viewModel = DiscoverViewModel(fakeAnimeRepository)

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals(1, state.trendingList.size)
        assertEquals("One Piece", state.trendingList.first().displayTitle)
        assertNull(state.errorMessage)
    }

    @Test
    fun loadHomeData_handlesErrorGracefully() = runTest {
        fakeAnimeRepository.shouldFail = true
        val viewModel = DiscoverViewModel(fakeAnimeRepository)

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertTrue(state.trendingList.isEmpty())
        assertEquals("Network error", state.errorMessage)
    }

    @Test
    fun searchAndFilter_updatesStateCorrectly() = runTest {
        fakeAnimeRepository.shouldFail = false
        val viewModel = DiscoverViewModel(fakeAnimeRepository)

        viewModel.onSearchQueryChanged("Naruto")
        var state = viewModel.uiState.value
        assertEquals("Naruto", state.searchQuery)
        assertTrue(state.isSearching)

        viewModel.selectGenre("Action")
        state = viewModel.uiState.value
        assertEquals("Action", state.selectedGenre)

        viewModel.clearSearch()
        state = viewModel.uiState.value
        assertEquals("", state.searchQuery)
        assertNull(state.selectedGenre)
        assertFalse(state.isSearching)
    }
}
