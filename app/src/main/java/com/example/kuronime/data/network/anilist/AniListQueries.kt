package com.example.kuronime.data.network.anilist

object AniListQueries {

    val MEDIA_FRAGMENT = """
        fragment MediaFields on Media {
            id
            title {
                romaji
                english
                native
            }
            coverImage {
                extraLarge
                large
                medium
                color
            }
            bannerImage
            description(asHtml: false)
            format
            status
            episodes
            duration
            season
            seasonYear
            genres
            averageScore
            popularity
            trailer {
                id
                site
                thumbnail
            }
            nextAiringEpisode {
                episode
                timeUntilAiring
                airingAt
            }
            studios(isMain: true) {
                nodes {
                    name
                }
            }
        }
    """.trimIndent()

    val GET_TRENDING_ANIME = """
        query (${'$'}page: Int = 1, ${'$'}perPage: Int = 20) {
            Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                pageInfo {
                    total
                    currentPage
                    lastPage
                    hasNextPage
                }
                media(type: ANIME, sort: [TRENDING_DESC, POPULARITY_DESC], isAdult: false) {
                    ...MediaFields
                }
            }
        }
        $MEDIA_FRAGMENT
    """.trimIndent()

    val GET_POPULAR_ANIME = """
        query (${'$'}page: Int = 1, ${'$'}perPage: Int = 20) {
            Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                pageInfo {
                    total
                    currentPage
                    lastPage
                    hasNextPage
                }
                media(type: ANIME, sort: [POPULARITY_DESC], isAdult: false) {
                    ...MediaFields
                }
            }
        }
        $MEDIA_FRAGMENT
    """.trimIndent()

    val GET_TOP_RATED_ANIME = """
        query (${'$'}page: Int = 1, ${'$'}perPage: Int = 20) {
            Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                pageInfo {
                    total
                    currentPage
                    lastPage
                    hasNextPage
                }
                media(type: ANIME, sort: [SCORE_DESC], isAdult: false) {
                    ...MediaFields
                }
            }
        }
        $MEDIA_FRAGMENT
    """.trimIndent()

    val GET_SEASONAL_ANIME = """
        query (${'$'}season: MediaSeason, ${'$'}seasonYear: Int, ${'$'}page: Int = 1, ${'$'}perPage: Int = 20) {
            Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                pageInfo {
                    total
                    currentPage
                    lastPage
                    hasNextPage
                }
                media(type: ANIME, season: ${'$'}season, seasonYear: ${'$'}seasonYear, sort: [POPULARITY_DESC], isAdult: false) {
                    ...MediaFields
                }
            }
        }
        $MEDIA_FRAGMENT
    """.trimIndent()

    val SEARCH_ANIME = """
        query (${'$'}search: String, ${'$'}page: Int = 1, ${'$'}perPage: Int = 20, ${'$'}genre: String, ${'$'}format: MediaFormat) {
            Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                pageInfo {
                    total
                    currentPage
                    lastPage
                    hasNextPage
                }
                media(type: ANIME, search: ${'$'}search, genre: ${'$'}genre, format: ${'$'}format, sort: [POPULARITY_DESC], isAdult: false) {
                    ...MediaFields
                }
            }
        }
        $MEDIA_FRAGMENT
    """.trimIndent()

    val GET_ANIME_DETAILS = """
        query (${'$'}id: Int) {
            Media(id: ${'$'}id, type: ANIME) {
                ...MediaFields
                recommendations(perPage: 10, sort: [RATING_DESC]) {
                    nodes {
                        mediaRecommendation {
                            ...MediaFields
                        }
                    }
                }
                relations {
                    edges {
                        relationType
                        node {
                            ...MediaFields
                        }
                    }
                }
                characters(perPage: 6, sort: [ROLE, RELEVANCE]) {
                    nodes {
                        id
                        name {
                            full
                        }
                        image {
                            large
                        }
                    }
                }
            }
        }
        $MEDIA_FRAGMENT
    """.trimIndent()
}
