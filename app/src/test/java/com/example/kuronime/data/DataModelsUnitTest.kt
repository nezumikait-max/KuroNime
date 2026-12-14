package com.example.kuronime.data

import com.example.kuronime.data.model.ProviderSourceList
import com.example.kuronime.data.network.anilist.AniListCoverImageDto
import com.example.kuronime.data.network.anilist.AniListMediaDto
import com.example.kuronime.data.network.anilist.AniListTitleDto
import com.example.kuronime.data.network.anilist.toDomainModel
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class DataModelsUnitTest {

    @Test
    fun testProviderSourceListDeserialization() {
        val jsonString = """
            {
                "version": 1,
                "sources": [
                    {
                        "id": "gogoanime",
                        "name": "Gogoanime",
                        "baseUrl": "https://anitaku.pe",
                        "enabled": true,
                        "priority": 1
                    }
                ]
            }
        """.trimIndent()

        val json = Json { ignoreUnknownKeys = true }
        val parsed = json.decodeFromString<ProviderSourceList>(jsonString)

        assertEquals(1, parsed.version)
        assertEquals(1, parsed.sources.size)
        assertEquals("gogoanime", parsed.sources[0].id)
        assertEquals("Gogoanime", parsed.sources[0].name)
    }

    @Test
    fun testAniListDtoToDomainModelConversion() {
        val dto = AniListMediaDto(
            id = 1,
            title = AniListTitleDto(
                romaji = "Shingeki no Kyojin",
                english = "Attack on Titan",
                native = "進撃の巨人"
            ),
            coverImage = AniListCoverImageDto(
                large = "https://example.com/cover.jpg"
            ),
            episodes = 25,
            averageScore = 90
        )

        val domain = dto.toDomainModel()

        assertEquals(1, domain.id)
        assertEquals("Attack on Titan", domain.displayTitle)
        assertEquals("Shingeki no Kyojin", domain.titleRomaji)
        assertEquals(25, domain.episodes)
        assertEquals(90, domain.averageScore)
        assertNotNull(domain.coverImageLarge)
    }
}
