package app.sonvra.lyrics.lrclib

import app.sonvra.core.domain.LyricsProviderResult
import app.sonvra.core.domain.LyricsQuery
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Headers.Companion.headersOf
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LrclibLyricsProviderTest {

    private lateinit var server: MockWebServer
    private lateinit var provider: LrclibLyricsProvider

    private val query = LyricsQuery(
        title = "Cairo",
        artist = "The Midnight",
        album = "Days of Thunder",
        durationMs = 240_000L,
    )

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        provider = LrclibLyricsProvider(
            baseUrl = server.url("/").toString().removeSuffix("/"),
            client = OkHttpClient.Builder()
                .callTimeout(4, TimeUnit.SECONDS)
                .build(),
        )
    }

    @After
    fun tearDown() {
        server.close()
    }

    @Test
    fun `exact lookup returns synced lines`() = runBlocking {
        server.enqueue(jsonResponse(SYNCED_RECORD))

        val result = provider.lookup(query)

        val found = result as LyricsProviderResult.Found
        assertEquals(2, found.lyrics.lines.size)
        assertEquals(1_000L, found.lyrics.lines[0].timeMs)
        assertEquals("First line", found.lyrics.lines[0].text)

        val request = server.takeRequest()
        assertEquals("/api/get", request.url.encodedPath)
        assertEquals("The Midnight", request.url.queryParameter("artist_name"))
        assertEquals("Cairo", request.url.queryParameter("track_name"))
        assertEquals("Days of Thunder", request.url.queryParameter("album_name"))
        assertEquals("240", request.url.queryParameter("duration"))
        assertEquals(LrclibLyricsProvider.USER_AGENT, request.headers["User-Agent"])
    }

    @Test
    fun `exact lookup returns plain lyrics`() = runBlocking {
        server.enqueue(
            jsonResponse(
                """{"trackName":"Cairo","artistName":"The Midnight","duration":240,"plainLyrics":"Just words","syncedLyrics":null}""",
            ),
        )

        val found = provider.lookup(query) as LyricsProviderResult.Found
        assertEquals("Just words", found.lyrics.plainText)
        assertTrue(found.lyrics.lines.isEmpty())
    }

    @Test
    fun `instrumental is reported separately from not found`() = runBlocking {
        server.enqueue(
            jsonResponse(
                """{"trackName":"Cairo","artistName":"The Midnight","instrumental":true,"plainLyrics":null,"syncedLyrics":null}""",
            ),
        )

        val found = provider.lookup(query) as LyricsProviderResult.Found
        assertTrue(found.lyrics.instrumental)
    }

    @Test
    fun `exact 404 falls back to search and picks the closest duration`() = runBlocking {
        server.enqueue(MockResponse(code = 404))
        server.enqueue(
            jsonResponse(
                """[
                  {"trackName":"Cairo","artistName":"The Midnight","duration":480,"plainLyrics":"live version"},
                  {"trackName":"Cairo","artistName":"The Midnight","duration":241,"plainLyrics":"studio version"}
                ]""",
            ),
        )

        val found = provider.lookup(query) as LyricsProviderResult.Found

        assertEquals("studio version", found.lyrics.plainText)
        assertEquals("/api/get", server.takeRequest().url.encodedPath)
        val search = server.takeRequest()
        assertEquals("/api/search", search.url.encodedPath)
        assertEquals("The Midnight Cairo", search.url.queryParameter("q"))
    }

    @Test
    fun `search with no acceptable match is not found`() = runBlocking {
        server.enqueue(MockResponse(code = 404))
        server.enqueue(
            jsonResponse(
                """[{"trackName":"Bohemian Rhapsody","artistName":"Queen","duration":354,"plainLyrics":"words"}]""",
            ),
        )

        assertEquals(LyricsProviderResult.NotFound, provider.lookup(query))
    }

    @Test
    fun `rate limit honours retry after with jitter`() = runBlocking {
        server.enqueue(
            MockResponse(
                code = 429,
                headers = headersOf("Retry-After", "1"),
            ),
        )

        val result = provider.lookup(query) as LyricsProviderResult.RateLimited

        assertTrue(result.retryAfterMs in 1_000L..1_300L)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `malformed json is a failure`() = runBlocking {
        server.enqueue(jsonResponse("not json"))
        server.enqueue(jsonResponse("also not json"))

        val result = provider.lookup(query)
        assertTrue(result is LyricsProviderResult.Failure)
    }

    @Test
    fun `server error on exact still tries search`() = runBlocking {
        server.enqueue(MockResponse(code = 503))
        server.enqueue(
            jsonResponse(
                """[{"trackName":"Cairo","artistName":"The Midnight","duration":240,"plainLyrics":"from search"}]""",
            ),
        )

        val found = provider.lookup(query) as LyricsProviderResult.Found
        assertEquals("from search", found.lyrics.plainText)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `missing title or artist never hits the network`() = runBlocking {
        assertEquals(
            LyricsProviderResult.NotFound,
            provider.lookup(query.copy(artist = " ")),
        )
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `timeout is reported as failure`() = runBlocking {
        val impatient = LrclibLyricsProvider(
            baseUrl = server.url("/").toString().removeSuffix("/"),
            client = OkHttpClient.Builder()
                .readTimeout(300, TimeUnit.MILLISECONDS)
                .callTimeout(700, TimeUnit.MILLISECONDS)
                .build(),
        )
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .body(SYNCED_RECORD)
                .headersDelay(3, TimeUnit.SECONDS)
                .build(),
        )
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .body("[]")
                .headersDelay(3, TimeUnit.SECONDS)
                .build(),
        )

        assertTrue(impatient.lookup(query) is LyricsProviderResult.Failure)
    }

    private fun jsonResponse(body: String): MockResponse = MockResponse(
        code = 200,
        headers = headersOf("Content-Type", "application/json"),
        body = body,
    )

    companion object {
        private const val SYNCED_RECORD = """
            {
              "trackName": "Cairo",
              "artistName": "The Midnight",
              "albumName": "Days of Thunder",
              "duration": 240,
              "instrumental": false,
              "plainLyrics": "First line\nSecond line",
              "syncedLyrics": "[00:01.00]First line\n[00:05.00]Second line"
            }
        """
    }
}
