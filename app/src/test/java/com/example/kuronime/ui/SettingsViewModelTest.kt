package com.example.kuronime.ui

import com.example.kuronime.data.local.datastore.AppSettingsRepository
import com.example.kuronime.data.local.db.dao.ProviderConfigDao
import com.example.kuronime.data.local.db.entity.ProviderConfigEntity
import com.example.kuronime.data.model.AppSettings
import com.example.kuronime.data.model.ProviderConfig
import com.example.kuronime.data.repository.ProviderRepository
import com.example.kuronime.ui.settings.SettingsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    private val settingsFlow = MutableStateFlow(AppSettings())

    private val fakeDao = object : ProviderConfigDao {
        override fun getAllProviders(): Flow<List<ProviderConfigEntity>> = flowOf(
            listOf(
                ProviderConfigEntity(
                    id = "gogoanime",
                    name = "Gogoanime",
                    baseUrl = "https://anitaku.pe",
                    enabled = true,
                    priority = 1,
                    searchUrl = null,
                    headersJson = "{}"
                ),
                ProviderConfigEntity(
                    id = "hianime",
                    name = "HiAnime",
                    baseUrl = "https://hianime.to",
                    enabled = true,
                    priority = 2,
                    searchUrl = null,
                    headersJson = "{}"
                )
            )
        )

        override fun getEnabledProviders(): Flow<List<ProviderConfigEntity>> = flowOf(emptyList())
        override suspend fun getEnabledProvidersSync(): List<ProviderConfigEntity> = emptyList()
        override suspend fun getProviderById(id: String): ProviderConfigEntity? = null
        override suspend fun insertOrUpdate(config: ProviderConfigEntity) {}
        override suspend fun insertOrUpdateAll(configs: List<ProviderConfigEntity>) {}
        override suspend fun update(config: ProviderConfigEntity) {}
        override suspend fun deleteById(id: String) {}
        override suspend fun clearAll() {}
    }

    private val fakeProviderRepository = object : ProviderRepository(
        providerConfigDao = fakeDao,
        remoteSourceFetcher = null
    ) {
        var syncShouldSucceed = true

        override suspend fun syncRemoteSources(url: String): Result<List<ProviderConfig>> {
            return if (syncShouldSucceed) {
                Result.success(listOf(ProviderConfig("gogoanime", "Gogoanime", "https://anitaku.pe")))
            } else {
                Result.failure(Exception("Network sync failed"))
            }
        }
    }

    private val fakeAppSettingsRepository = object : AppSettingsRepository() {
        override val appSettingsFlow: Flow<AppSettings> get() = settingsFlow

        override suspend fun updateSelectedProviderId(providerId: String) {
            settingsFlow.value = settingsFlow.value.copy(selectedProviderId = providerId)
        }

        override suspend fun updateRemoteSourcesUrl(url: String) {
            settingsFlow.value = settingsFlow.value.copy(remoteSourcesUrl = url)
        }

        override suspend fun updateAniListAuthToken(token: String?) {
            settingsFlow.value = settingsFlow.value.copy(aniListAuthToken = token)
        }

        override suspend fun updateAutoPlayNext(enabled: Boolean) {
            settingsFlow.value = settingsFlow.value.copy(autoPlayNextEpisode = enabled)
        }

        override suspend fun updatePreferredQuality(quality: String) {
            settingsFlow.value = settingsFlow.value.copy(preferredQuality = quality)
        }

        override suspend fun updatePreferSubbed(preferSubbed: Boolean) {
            settingsFlow.value = settingsFlow.value.copy(preferSubbed = preferSubbed)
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
    fun observeSettingsAndProviders_loadsInitialState() = runTest {
        val viewModel = SettingsViewModel(fakeAppSettingsRepository, fakeProviderRepository)
        val state = viewModel.uiState.value

        assertEquals("gogoanime", state.appSettings.selectedProviderId)
        assertEquals(2, state.providers.size)
        assertNull(state.appSettings.aniListAuthToken)
    }

    @Test
    fun updateAniListAuthToken_updatesState() = runTest {
        val viewModel = SettingsViewModel(fakeAppSettingsRepository, fakeProviderRepository)

        viewModel.updateAniListAuthToken("sample_token_abc123")
        var state = viewModel.uiState.value
        assertEquals("sample_token_abc123", state.appSettings.aniListAuthToken)

        viewModel.updateAniListAuthToken("")
        state = viewModel.uiState.value
        assertNull(state.appSettings.aniListAuthToken)
    }

    @Test
    fun updateRemoteSourcesUrl_updatesState() = runTest {
        val viewModel = SettingsViewModel(fakeAppSettingsRepository, fakeProviderRepository)

        viewModel.updateRemoteSourcesUrl("https://custom.repo/sources.json")
        val state = viewModel.uiState.value
        assertEquals("https://custom.repo/sources.json", state.appSettings.remoteSourcesUrl)
    }

    @Test
    fun syncSources_handlesSuccessAndFailure() = runTest {
        val viewModel = SettingsViewModel(fakeAppSettingsRepository, fakeProviderRepository)

        fakeProviderRepository.syncShouldSucceed = true
        viewModel.syncSources()

        var state = viewModel.uiState.value
        assertFalse(state.isSyncingSources)
        assertTrue(state.syncSuccess == true)
        assertTrue(state.syncMessage?.contains("Successfully updated") == true)

        fakeProviderRepository.syncShouldSucceed = false
        viewModel.syncSources()

        state = viewModel.uiState.value
        assertFalse(state.isSyncingSources)
        assertFalse(state.syncSuccess == true)
        assertEquals("Network sync failed", state.syncMessage)
    }
}
