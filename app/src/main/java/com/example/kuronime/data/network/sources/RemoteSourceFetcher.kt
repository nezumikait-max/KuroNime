package com.example.kuronime.data.network.sources

import android.content.Context
import com.example.kuronime.data.local.db.dao.ProviderConfigDao
import com.example.kuronime.data.local.db.entity.ProviderConfigEntity
import com.example.kuronime.data.model.ProviderConfig
import com.example.kuronime.data.model.ProviderSourceList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

class RemoteSourceFetcher(
    private val context: Context,
    private val providerConfigDao: ProviderConfigDao,
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder().build()
) {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    private fun readBundledAssetJson(): String {
        val assetCandidates = listOf("sources.json", "default_sources.json")
        for (fileName in assetCandidates) {
            try {
                return context.assets.open(fileName).bufferedReader().use { it.readText() }
            } catch (_: Exception) {
            }
        }
        throw IOException("Neither assets/sources.json nor assets/default_sources.json was found.")
    }

    suspend fun initializeDefaultSourcesIfEmpty(): List<ProviderConfig> = withContext(Dispatchers.IO) {
        try {
            val existing = providerConfigDao.getEnabledProvidersSync()
            val assetJson = readBundledAssetJson()
            val parsed = json.decodeFromString<ProviderSourceList>(assetJson)
            val entities = parsed.sources.map { ProviderConfigEntity.fromDomainModel(it) }

            if (existing.isEmpty()) {
                providerConfigDao.insertOrUpdateAll(entities)
            } else {
                val updated = entities.map { defaultEntity ->
                    val found = existing.firstOrNull { it.id == defaultEntity.id }
                    if (found == null || found.jsonConfigString != defaultEntity.jsonConfigString) {
                        defaultEntity
                    } else {
                        found
                    }
                }
                providerConfigDao.insertOrUpdateAll(updated)
            }
            parsed.sources
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }
    }

    suspend fun fetchAndSyncRemoteSources(remoteUrl: String): Result<List<ProviderConfig>> = withContext(Dispatchers.IO) {
        try {
            if (remoteUrl.isBlank()) {
                val fallback = initializeDefaultSourcesIfEmpty()
                return@withContext Result.success(fallback)
            }

            val request = Request.Builder()
                .url(remoteUrl.trim())
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                val responseBody = response.body?.string() ?: throw IOException("Empty response body")

                if (!response.isSuccessful) {
                    val fallback = initializeDefaultSourcesIfEmpty()
                    return@withContext if (fallback.isNotEmpty()) {
                        Result.failure(IOException("Remote sync failed (HTTP ${response.code}). Kept bundled sources."))
                    } else {
                        Result.failure(IOException("Remote sync failed with HTTP ${response.code}"))
                    }
                }

                val parsed = json.decodeFromString<ProviderSourceList>(responseBody)
                if (parsed.sources.isEmpty()) {
                    return@withContext Result.failure(IOException("Remote sources JSON contained 0 source entries."))
                }

                val entities = parsed.sources.map { ProviderConfigEntity.fromDomainModel(it) }
                providerConfigDao.insertOrUpdateAll(entities)
                Result.success(parsed.sources)
            }
        } catch (e: Exception) {
            initializeDefaultSourcesIfEmpty()
            Result.failure(e)
        }
    }
}
