package com.example.kuronime.data.local.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.kuronime.data.model.AppSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "app_settings")

open class AppSettingsRepository(private val context: Context? = null) {

    private object PreferencesKeys {
        val SELECTED_PROVIDER_ID = stringPreferencesKey("selected_provider_id")
        val REMOTE_SOURCES_URL = stringPreferencesKey("remote_sources_url")
        val AUTO_PLAY_NEXT = booleanPreferencesKey("auto_play_next")
        val PREFERRED_QUALITY = stringPreferencesKey("preferred_quality")
        val DARK_MODE = booleanPreferencesKey("dark_mode")
        val SEEK_SECONDS = intPreferencesKey("seek_seconds")
        val PREFER_SUBBED = booleanPreferencesKey("prefer_subbed")
        val AUTO_SKIP_INTRO = booleanPreferencesKey("auto_skip_intro")
        val ANILIST_AUTH_TOKEN = stringPreferencesKey("anilist_auth_token")
    }

    open val appSettingsFlow: Flow<AppSettings> = context?.dataStore?.data?.map { preferences ->
        AppSettings(
            selectedProviderId = preferences[PreferencesKeys.SELECTED_PROVIDER_ID] ?: "gogoanime",
            remoteSourcesUrl = preferences[PreferencesKeys.REMOTE_SOURCES_URL]
                ?: "https://raw.githubusercontent.com/example/kuronime-sources/main/sources.json",
            autoPlayNextEpisode = preferences[PreferencesKeys.AUTO_PLAY_NEXT] ?: true,
            preferredQuality = preferences[PreferencesKeys.PREFERRED_QUALITY] ?: "1080p",
            darkMode = preferences[PreferencesKeys.DARK_MODE] ?: true,
            playerDoubleTapSeekSeconds = preferences[PreferencesKeys.SEEK_SECONDS] ?: 10,
            preferSubbed = preferences[PreferencesKeys.PREFER_SUBBED] ?: true,
            autoSkipIntro = preferences[PreferencesKeys.AUTO_SKIP_INTRO] ?: false,
            aniListAuthToken = preferences[PreferencesKeys.ANILIST_AUTH_TOKEN]
        )
    } ?: emptyFlow()

    open suspend fun updateSelectedProviderId(providerId: String) {
        context?.dataStore?.edit { preferences ->
            preferences[PreferencesKeys.SELECTED_PROVIDER_ID] = providerId
        }
    }

    open suspend fun updateRemoteSourcesUrl(url: String) {
        context?.dataStore?.edit { preferences ->
            preferences[PreferencesKeys.REMOTE_SOURCES_URL] = url
        }
    }

    open suspend fun updateAutoPlayNext(enabled: Boolean) {
        context?.dataStore?.edit { preferences ->
            preferences[PreferencesKeys.AUTO_PLAY_NEXT] = enabled
        }
    }

    open suspend fun updatePreferredQuality(quality: String) {
        context?.dataStore?.edit { preferences ->
            preferences[PreferencesKeys.PREFERRED_QUALITY] = quality
        }
    }

    open suspend fun updateDarkMode(enabled: Boolean) {
        context?.dataStore?.edit { preferences ->
            preferences[PreferencesKeys.DARK_MODE] = enabled
        }
    }

    open suspend fun updateSeekSeconds(seconds: Int) {
        context?.dataStore?.edit { preferences ->
            preferences[PreferencesKeys.SEEK_SECONDS] = seconds
        }
    }

    open suspend fun updatePreferSubbed(preferSubbed: Boolean) {
        context?.dataStore?.edit { preferences ->
            preferences[PreferencesKeys.PREFER_SUBBED] = preferSubbed
        }
    }

    open suspend fun updateAutoSkipIntro(enabled: Boolean) {
        context?.dataStore?.edit { preferences ->
            preferences[PreferencesKeys.AUTO_SKIP_INTRO] = enabled
        }
    }

    open suspend fun updateAniListAuthToken(token: String?) {
        context?.dataStore?.edit { preferences ->
            if (token.isNullOrBlank()) {
                preferences.remove(PreferencesKeys.ANILIST_AUTH_TOKEN)
            } else {
                preferences[PreferencesKeys.ANILIST_AUTH_TOKEN] = token.trim()
            }
        }
    }
}
