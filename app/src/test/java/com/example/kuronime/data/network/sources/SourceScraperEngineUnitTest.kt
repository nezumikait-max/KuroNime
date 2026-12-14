package com.example.kuronime.data.network.sources

import com.example.kuronime.data.model.ProviderConfig
import com.example.kuronime.data.model.ProviderSelectors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceScraperEngineUnitTest {

    private val engine = SourceScraperEngine()

    private val gogoanimeProvider = ProviderConfig(
        id = "gogoanime",
        name = "Gogoanime",
        baseUrl = "https://anitaku.pe",
        searchUrl = "https://anitaku.pe/search.html?keyword={query}",
        headers = mapOf("User-Agent" to "Mozilla/5.0"),
        selectors = ProviderSelectors(
            searchPath = "/search.html?keyword={query}",
            searchResultItem = "ul.items li",
            searchResultTitle = "p.name a",
            searchResultUrl = "p.name a",
            searchResultUrlAttr = "href",
            episodeListItem = "#episode_related li a",
            episodeNumberAttr = "text",
            episodeUrlAttr = "href",
            videoIframeOrSource = "div.play-video iframe, iframe"
        )
    )

    private val hianimeProvider = ProviderConfig(
        id = "hianime",
        name = "HiAnime",
        baseUrl = "https://hianime.to",
        searchUrl = "https://hianime.to/search?keyword={query}",
        selectors = ProviderSelectors(
            searchPath = "/search?keyword={query}",
            searchResultItem = ".film_list-main .flw-item",
            searchResultTitle = ".film-name a",
            searchResultUrl = ".film-name a",
            searchResultUrlAttr = "href",
            episodeListItem = ".detail-infor-content .ep-item",
            episodeNumberAttr = "data-number",
            episodeUrlAttr = "href",
            videoIframeOrSource = "#iframe-embed, iframe"
        )
    )

    @Test
    fun testParseSearchResults_gogoanimeHtml() {
        val html = """
            <html>
                <body>
                    <ul class="items">
                        <li>
                            <div class="img"><a href="/category/shingeki-no-kyojin" title="Shingeki no Kyojin"></a></div>
                            <p class="name"><a href="/category/shingeki-no-kyojin">Attack on Titan</a></p>
                        </li>
                        <li>
                            <div class="img"><a href="/category/shingeki-no-kyojin-season-2"></a></div>
                            <p class="name"><a href="/category/shingeki-no-kyojin-season-2">Attack on Titan Season 2</a></p>
                        </li>
                    </ul>
                </body>
            </html>
        """.trimIndent()

        val results = engine.parseSearchResults(html, gogoanimeProvider)
        assertEquals(2, results.size)
        assertEquals("Attack on Titan", results[0].title)
        assertEquals("https://anitaku.pe/category/shingeki-no-kyojin", results[0].url)
        assertEquals("Attack on Titan Season 2", results[1].title)
        assertEquals("https://anitaku.pe/category/shingeki-no-kyojin-season-2", results[1].url)
    }

    @Test
    fun testParseSearchResults_hianimeHtml() {
        val html = """
            <div class="film_list-main">
                <div class="flw-item">
                    <div class="film-detail">
                        <h3 class="film-name"><a href="/watch/one-piece-100" class="dynamic-name">One Piece</a></h3>
                    </div>
                </div>
            </div>
        """.trimIndent()

        val results = engine.parseSearchResults(html, hianimeProvider)
        assertEquals(1, results.size)
        assertEquals("One Piece", results[0].title)
        assertEquals("https://hianime.to/watch/one-piece-100", results[0].url)
    }

    @Test
    fun testParseEpisodes_gogoanimeHtml() {
        val html = """
            <ul id="episode_related">
                <li><a href="/shingeki-no-kyojin-episode-1"><span>EP 1</span></a></li>
                <li><a href="/shingeki-no-kyojin-episode-2"><span>EP 2</span></a></li>
                <li><a href="/shingeki-no-kyojin-episode-3"><span>EP 3</span></a></li>
            </ul>
        """.trimIndent()

        val episodes = engine.parseEpisodes(html, gogoanimeProvider)
        assertEquals(3, episodes.size)
        assertEquals(1, episodes[0].episodeNumber)
        assertEquals("https://anitaku.pe/shingeki-no-kyojin-episode-1", episodes[0].url)
        assertEquals(2, episodes[1].episodeNumber)
        assertEquals(3, episodes[2].episodeNumber)
    }

    @Test
    fun testParseEpisodes_dataAttributeAttr() {
        val html = """
            <div class="detail-infor-content">
                <a class="ep-item" data-number="1" href="/watch?ep=1">Ep 1</a>
                <a class="ep-item" data-number="2" href="/watch?ep=2">Ep 2</a>
            </div>
        """.trimIndent()

        val episodes = engine.parseEpisodes(html, hianimeProvider)
        assertEquals(2, episodes.size)
        assertEquals(1, episodes[0].episodeNumber)
        assertEquals("https://hianime.to/watch?ep=1", episodes[0].url)
        assertEquals(2, episodes[1].episodeNumber)
        assertEquals("https://hianime.to/watch?ep=2", episodes[1].url)
    }

    @Test
    fun testParseStreamSource_directVideo() {
        val html = """
            <html>
                <body>
                    <video controls>
                        <source src="https://cdn.example.com/video.mp4" type="video/mp4">
                    </video>
                </body>
            </html>
        """.trimIndent()

        val source = engine.parseStreamSource(html, gogoanimeProvider)
        assertNotNull(source)
        assertEquals("https://cdn.example.com/video.mp4", source?.url)
        assertFalse(source?.isM3u8 ?: true)
    }

    @Test
    fun testParseStreamSource_m3u8ScriptRegex() {
        val html = """
            <html>
                <head>
                    <script>
                        var playerConfig = {
                            file: "https://cdn.example.com/hls/master.m3u8",
                            autoPlay: true
                        };
                    </script>
                </head>
            </html>
        """.trimIndent()

        val source = engine.parseStreamSource(html, gogoanimeProvider)
        assertNotNull(source)
        assertEquals("https://cdn.example.com/hls/master.m3u8", source?.url)
        assertTrue(source?.isM3u8 ?: false)
    }

    @Test
    fun testParseStreamSource_iframeEmbed() {
        val html = """
            <html>
                <body>
                    <div class="play-video">
                        <iframe src="https://embed.example.com/e/12345"></iframe>
                    </div>
                </body>
            </html>
        """.trimIndent()

        val source = engine.parseStreamSource(html, gogoanimeProvider)
        assertNotNull(source)
        assertEquals("https://embed.example.com/e/12345", source?.url)
        assertEquals("Iframe Embed", source?.serverName)
    }

    @Test
    fun testResolveUrl_handlesRelativeRootAndQueryPaths() {
        assertEquals(
            "https://anitaku.pe/category/one-piece",
            engine.resolveUrl("/category/one-piece", "https://anitaku.pe/search.html?keyword=one", "https://anitaku.pe")
        )
        assertEquals(
            "https://hianime.to/watch/one-piece-100?ep=2",
            engine.resolveUrl("?ep=2", "https://hianime.to/watch/one-piece-100?ep=1", "https://hianime.to")
        )
        assertEquals(
            "https://cdn.example.com/hls/master.m3u8",
            engine.resolveUrl("//cdn.example.com/hls/master.m3u8", "https://hianime.to/watch", "https://hianime.to")
        )
    }

    @Test
    fun testDetectCloudflareChallenge() {
        val cfHtml = "<html><head><title>Just a moment...</title></head><body>Checking your browser before accessing</body></html>"
        assertTrue(engine.detectCloudflareChallenge(statusCode = 403, body = cfHtml))
        assertFalse(engine.detectCloudflareChallenge(statusCode = 200, body = "<html><body>Normal Anime Page</body></html>"))
    }

    @Test
    fun testWebViewStreamExtractorFiltersAndHeaders() {
        assertTrue(WebViewStreamExtractor.isAdOrTrackerUrl("https://googleads.g.doubleclick.net/video.mp4"))
        assertFalse(WebViewStreamExtractor.isPlayableMediaUrl("https://googleads.g.doubleclick.net/video.mp4"))
        assertTrue(WebViewStreamExtractor.isPlayableMediaUrl("https://cdn.streamhost.net/hls/ep1/master.m3u8?token=abc"))
        assertTrue(WebViewStreamExtractor.isSubtitleUrl("https://cdn.streamhost.net/subs/en.vtt"))
        assertTrue(WebViewStreamExtractor.isSubtitleUrl("https://cdn.streamhost.net/subs/english.srt"))

        val headers = WebViewStreamExtractor.buildCapturedHeaders(
            requestHeaders = mapOf("referer" to "https://embed.host.net/e/123"),
            fallbackHeaders = emptyMap(),
            pageUrl = "https://embed.host.net/e/123",
            userAgent = WebViewStreamExtractor.DEFAULT_USER_AGENT
        )
        assertEquals("https://embed.host.net/e/123", headers["Referer"])
        assertEquals("https://embed.host.net", headers["Origin"])
        assertEquals(WebViewStreamExtractor.DEFAULT_USER_AGENT, headers["User-Agent"])
    }
}