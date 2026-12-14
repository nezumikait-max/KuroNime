package com.example.kuronime.data.network.sources

import com.example.kuronime.data.local.db.entity.ProviderConfigEntity
import com.example.kuronime.data.model.ProviderConfig
import com.example.kuronime.data.model.ProviderSelectors
import com.example.kuronime.data.model.ProviderSourceList
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteSourceFetcherUnitTest {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    @Test
    fun testProviderConfigWithSelectorsSerialization() {
        val sampleJson = """
            {
              "version": 1,
              "sources": [
                {
                  "id": "gogoanime",
                  "name": "Gogoanime",
                  "baseUrl": "https://anitaku.pe",
                  "enabled": true,
                  "priority": 1,
                  "searchUrl": "https://anitaku.pe/search.html?keyword={query}",
                  "headers": {
                    "User-Agent": "Mozilla/5.0",
                    "Referer": "https://anitaku.pe/"
                  },
                  "selectors": {
                    "searchPath": "/search.html?keyword={query}",
                    "searchResultItem": "ul.items li",
                    "searchResultTitle": "p.name a",
                    "searchResultUrl": "p.name a",
                    "episodeListItem": "#episode_related li a",
                    "episodeNumberAttr": "text",
                    "episodeUrlAttr": "href",
                    "videoIframeOrSource": "div.play-video iframe"
                  }
                }
              ]
            }
        """.trimIndent()

        val parsed = json.decodeFromString<ProviderSourceList>(sampleJson)
        assertEquals(1, parsed.version)
        assertEquals(1, parsed.sources.size)

        val provider = parsed.sources.first()
        assertEquals("gogoanime", provider.id)
        assertEquals("https://anitaku.pe", provider.baseUrl)
        assertNotNull(provider.selectors)
        assertEquals("ul.items li", provider.selectors?.searchResultItem)
        assertEquals("#episode_related li a", provider.selectors?.episodeListItem)
        assertEquals("div.play-video iframe", provider.selectors?.videoIframeOrSource)
    }

    @Test
    fun testProviderConfigEntityConversionWithSelectors() {
        val domain = ProviderConfig(
            id = "hianime",
            name = "HiAnime",
            baseUrl = "https://hianime.to",
            enabled = true,
            priority = 2,
            headers = mapOf("User-Agent" to "TestAgent"),
            selectors = ProviderSelectors(
                searchPath = "/search?keyword={query}",
                searchResultItem = ".film_list-main .flw-item",
                searchResultTitle = ".film-name a",
                episodeListItem = ".detail-infor-content .ep-item",
                episodeNumberAttr = "data-number"
            )
        )

        val entity = ProviderConfigEntity.fromDomainModel(domain)
        assertEquals("hianime", entity.id)
        assertNotNull(entity.selectorsJson)
        assertTrue(entity.selectorsJson!!.contains("data-number"))

        val convertedBack = entity.toDomainModel()
        assertEquals(domain.id, convertedBack.id)
        assertEquals(domain.name, convertedBack.name)
        assertEquals(domain.baseUrl, convertedBack.baseUrl)
        assertEquals("TestAgent", convertedBack.headers["User-Agent"])
        assertNotNull(convertedBack.selectors)
        assertEquals("data-number", convertedBack.selectors?.episodeNumberAttr)
        assertTrue(convertedBack.useWebViewSniffer)
    }

    @Test
    fun testProviderConfigTopLevelSearchPathAndWebViewSnifferFlag() {
        val sampleJson = """
            {
              "version": 2,
              "sources": [
                {
                  "id": "custom",
                  "name": "Custom Source",
                  "baseUrl": "https://custom.example",
                  "searchPath": "/search?q={query}",
                  "useWebViewSniffer": false
                }
              ]
            }
        """.trimIndent()

        val parsed = json.decodeFromString<ProviderSourceList>(sampleJson)
        val provider = parsed.sources.first()
        assertEquals("/search?q={query}", provider.effectiveSearchPath())
        assertEquals(false, provider.useWebViewSniffer)
    }
}