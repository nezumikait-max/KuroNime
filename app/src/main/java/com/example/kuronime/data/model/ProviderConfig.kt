package com.example.kuronime.data.model

import kotlinx.serialization.Serializable

@Serializable
data class ProviderSelectors(
    val searchPath: String? = null,
    val searchResultItem: String? = null,
    val searchResultTitle: String? = null,
    val searchResultUrl: String? = null,
    val searchResultUrlAttr: String? = "href",
    val episodeListItem: String? = null,
    val episodeNumberAttr: String? = "text",
    val episodeUrlAttr: String? = "href",
    val videoIframeOrSource: String? = null
)

@Serializable
data class ProviderConfig(
    val id: String,
    val name: String,
    val baseUrl: String,
    val enabled: Boolean = true,
    val priority: Int = 1,
    val searchPath: String? = null,
    val searchUrl: String? = null,
    val episodesUrl: String? = null,
    val streamUrl: String? = null,
    val useWebViewSniffer: Boolean = true,
    val mirrors: List<String> = emptyList(),
    val headers: Map<String, String> = emptyMap(),
    val selectors: ProviderSelectors? = null
) {
    fun effectiveSearchPath(): String? =
        searchPath?.takeIf { it.isNotBlank() } ?: selectors?.searchPath?.takeIf { it.isNotBlank() }
}

@Serializable
data class ProviderSourceList(
    val version: Int = 1,
    val sources: List<ProviderConfig> = emptyList()
)
