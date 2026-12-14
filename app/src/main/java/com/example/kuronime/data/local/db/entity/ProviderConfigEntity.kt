package com.example.kuronime.data.local.db.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.kuronime.data.model.ProviderConfig
import com.example.kuronime.data.model.ProviderSelectors
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Entity(tableName = "provider_configs")
data class ProviderConfigEntity(
    @PrimaryKey val id: String,
    val name: String,
    val baseUrl: String,
    val enabled: Boolean,
    val priority: Int,
    val searchUrl: String?,
    val headersJson: String,
    val selectorsJson: String? = null,
    val lastUpdated: Long = System.currentTimeMillis(),
    val jsonConfigString: String? = null
) {
    fun toDomainModel(): ProviderConfig {
        val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
        if (!jsonConfigString.isNullOrBlank()) {
            try {
                return json.decodeFromString<ProviderConfig>(jsonConfigString)
            } catch (_: Exception) {}
        }
        val headers = try {
            if (headersJson.isNotBlank()) {
                json.decodeFromString<Map<String, String>>(headersJson)
            } else emptyMap()
        } catch (e: Exception) {
            emptyMap()
        }
        val selectors = try {
            if (!selectorsJson.isNullOrBlank()) {
                json.decodeFromString<ProviderSelectors>(selectorsJson)
            } else null
        } catch (e: Exception) {
            null
        }
        return ProviderConfig(
            id = id,
            name = name,
            baseUrl = baseUrl,
            enabled = enabled,
            priority = priority,
            searchUrl = searchUrl,
            headers = headers,
            selectors = selectors
        )
    }

    companion object {
        fun fromDomainModel(model: ProviderConfig): ProviderConfigEntity {
            val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
            val headersJson = json.encodeToString(model.headers)
            val selectorsJson = model.selectors?.let { json.encodeToString(it) }
            val fullJson = json.encodeToString(model)
            return ProviderConfigEntity(
                id = model.id,
                name = model.name,
                baseUrl = model.baseUrl,
                enabled = model.enabled,
                priority = model.priority,
                searchUrl = model.searchUrl,
                headersJson = headersJson,
                selectorsJson = selectorsJson,
                jsonConfigString = fullJson
            )
        }
    }
}
