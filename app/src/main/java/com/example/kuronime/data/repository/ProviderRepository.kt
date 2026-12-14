package com.example.kuronime.data.repository

import com.example.kuronime.data.local.datastore.AppSettingsRepository
import com.example.kuronime.data.local.db.dao.ProviderConfigDao
import com.example.kuronime.data.local.db.entity.ProviderConfigEntity
import com.example.kuronime.data.model.ProviderConfig
import com.example.kuronime.data.network.sources.RemoteSourceFetcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull

open class ProviderRepository(
    private val providerConfigDao: ProviderConfigDao,
    private val remoteSourceFetcher: RemoteSourceFetcher? = null,
    private val appSettingsRepository: AppSettingsRepository? = null
) {
    open val enabledProvidersFlow: Flow<List<ProviderConfig>> =
        providerConfigDao.getEnabledProviders().map { list -> list.map { it.toDomainModel() } }

    open val allProvidersFlow: Flow<List<ProviderConfig>> =
        providerConfigDao.getAllProviders().map { list -> list.map { it.toDomainModel() } }

    open suspend fun initializeSources() {
        val remoteUrl = try {
            appSettingsRepository?.appSettingsFlow?.firstOrNull()?.remoteSourcesUrl
        } catch (e: Exception) {
            null
        }

        if (!remoteUrl.isNullOrBlank()) {
            val syncResult = withTimeoutOrNull(6_000L) {
                remoteSourceFetcher?.fetchAndSyncRemoteSources(remoteUrl)
            }
            if (syncResult?.isSuccess == true && syncResult.getOrNull()?.isNotEmpty() == true) {
                return
            }
        }
        remoteSourceFetcher?.initializeDefaultSourcesIfEmpty()
    }

    open suspend fun syncRemoteSources(url: String): Result<List<ProviderConfig>> {
        return withTimeoutOrNull(6_000L) {
            remoteSourceFetcher?.fetchAndSyncRemoteSources(url)
        } ?: Result.failure(IllegalStateException("Remote source sync timed out (6s)"))
    }

    open suspend fun updateProviderConfig(providerConfig: ProviderConfig) {
        providerConfigDao.insertOrUpdate(ProviderConfigEntity.fromDomainModel(providerConfig))
    }
}
