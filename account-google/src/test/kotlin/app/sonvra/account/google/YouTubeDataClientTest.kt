package app.sonvra.account.google

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class YouTubeDataClientTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
    }

    private class FakeTokens : AccessTokenProvider {
        var calls = 0
        override suspend fun accessToken(forceRefresh: Boolean): AccessTokenResult {
            calls += 1
            return if (forceRefresh) {
                AccessTokenResult.Token("good")
            } else {
                AccessTokenResult.Token("bad")
            }
        }
    }

    private fun client(
        tokens: AccessTokenProvider = FakeTokens(),
        readTimeoutMs: Long = 5_000L,
    ) = YouTubeDataClient(
        client = OkHttpClient.Builder()
            .readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
            .build(),
        tokens = tokens,
        baseUrl = server.url("/youtube/v3").toString(),
    )

    private fun enqueue(code: Int, body: String = "{}") {
        server.enqueue(MockResponse.Builder().code(code).body(body).build())
    }

    @Test
    fun channelReadsTheTitleAndTheLargestThumbnail() = runTest {
        enqueue(
            200,
            """
            {"items":[{"id":"UC1","snippet":{"title":"My Channel",
            "thumbnails":{"default":{"url":"https://yt3.ggpht.com/s.jpg"},
            "high":{"url":"https://yt3.ggpht.com/l.jpg"}}}}]}
            """.trimIndent(),
        )

        val result = client().channel() as ApiResult.Success

        assertEquals("My Channel", result.value.title)
        assertEquals("UC1", result.value.id)
        assertEquals("https://yt3.ggpht.com/l.jpg", result.value.thumbnailUri)
    }

    @Test
    fun channelAsksForMineAndTheNarrowFieldsItUses() = runTest {
        enqueue(200, """{"items":[{"id":"UC1","snippet":{"title":"T"}}]}""")

        client().channel()

        val url = server.takeRequest().url
        assertEquals("true", url.queryParameter("mine"))
        assertEquals("snippet", url.queryParameter("part"))
        assertTrue(url.queryParameter("fields")!!.contains("snippet(title,thumbnails)"))
    }

    @Test
    fun myPlaylistsPagesForwardWithAToken() = runTest {
        enqueue(
            200,
            """{"nextPageToken":"NEXT","pageInfo":{"totalResults":2},
            "items":[{"id":"PL1","snippet":{"title":"One"},
            "contentDetails":{"itemCount":3}}]}""".trimIndent(),
        )
        enqueue(200, """{"items":[{"id":"PL2","snippet":{"title":"Two"}}]}""")

        val api = client()
        val first = api.myPlaylists() as ApiResult.Success
        val second = api.myPlaylists(first.value.nextPageToken) as ApiResult.Success

        assertEquals("NEXT", first.value.nextPageToken)
        assertEquals("PL1", first.value.playlists.single().id)
        assertEquals(3, first.value.playlists.single().trackCount)
        assertEquals(second.value.playlists.single().id, "PL2")

        server.takeRequest()
        assertEquals("NEXT", server.takeRequest().url.queryParameter("pageToken"))
    }

    @Test
    fun myPlaylistsAsksForCountsAndFiftyPerPage() = runTest {
        enqueue(200, """{"items":[]}""")

        client().myPlaylists()

        val url = server.takeRequest().url
        assertEquals("true", url.queryParameter("mine"))
        assertEquals("50", url.queryParameter("maxResults"))
        assertTrue(url.queryParameter("fields")!!.contains("contentDetails/itemCount"))
        assertNull(url.queryParameter("pageToken"))
    }

    @Test
    fun anEmptyPageIsASuccessNotAFailure() = runTest {
        enqueue(200, """{"items":[]}""")

        val page = (client().myPlaylists() as ApiResult.Success).value

        assertTrue(page.playlists.isEmpty())
        assertNull(page.nextPageToken)
    }

    @Test
    fun playlistInfoReportsMissingWhenGoogleReturnsNoItem() = runTest {
        enqueue(200, """{"items":[]}""")
        assertEquals(ApiResult.Missing, client().playlistInfo("PL1"))
    }

    @Test
    fun playlistItemsReadsTheVideoIdAndPosition() = runTest {
        enqueue(
            200,
            """
            {"items":[
              {"snippet":{"title":"A","position":0,"resourceId":{"videoId":"v1"}},
               "contentDetails":{"videoId":"v1"}},
              {"snippet":{"title":"B","position":1,"resourceId":{"videoId":"v2"}}}
            ]}
            """.trimIndent(),
        )

        val page = (client().playlistItems("PL1") as ApiResult.Success).value

        assertEquals(listOf("v1", "v2"), page.items.map { it.videoId })
        assertEquals(listOf(0, 1), page.items.map { it.position })
    }

    @Test
    fun aRowWithoutAnyVideoIdIsSkipped() = runTest {
        enqueue(200, """{"items":[{"snippet":{"title":"A"}}]}""")
        val page = (client().playlistItems("PL1") as ApiResult.Success).value
        assertTrue(page.items.isEmpty())
    }

    @Test
    fun videosParseDurationCategoryAndStatus() = runTest {
        enqueue(
            200,
            """
            {"items":[{"id":"v1",
            "snippet":{"title":"Song","channelTitle":"Artist","categoryId":"10",
            "thumbnails":{"high":{"url":"https://i.ytimg.com/x.jpg"}}},
            "contentDetails":{"duration":"PT3M20S"},
            "status":{"uploadStatus":"processed","privacyStatus":"public"}}]}
            """.trimIndent(),
        )

        val metas = (client().videos(listOf("v1")) as ApiResult.Success).value

        val meta = metas.getValue("v1")
        assertEquals("Song", meta.title)
        assertEquals("Artist", meta.artist)
        assertEquals("10", meta.categoryId)
        assertEquals(200_000L, meta.durationMs)
        assertEquals("processed", meta.uploadStatus)
        assertEquals("public", meta.privacyStatus)
        assertEquals("https://i.ytimg.com/x.jpg", meta.thumbnailUrl)
    }

    @Test
    fun videosWithNoIdsDoNotCallGoogle() = runTest {
        val result = client().videos(emptyList())
        assertTrue((result as ApiResult.Success).value.isEmpty())
        assertEquals(0, server.requestCount)
    }

    @Test
    fun a401RefreshesOnceAndRetries() = runTest {
        val tokens = FakeTokens()
        enqueue(401)
        enqueue(200, """{"items":[{"id":"UC1","snippet":{"title":"T"}}]}""")

        val result = client(tokens).channel()

        assertTrue(result is ApiResult.Success)
        assertEquals(2, tokens.calls)
        server.takeRequest()
        assertEquals("Bearer good", server.takeRequest().headers["Authorization"])
    }

    @Test
    fun aSecond401IsReportedAsUnauthorized() = runTest {
        enqueue(401)
        enqueue(401)

        assertEquals(ApiResult.Unauthorized, client().channel())
        assertEquals(2, server.requestCount)
    }

    @Test
    fun a403WithQuotaExceededIsAQuotaWall() = runTest {
        enqueue(403, """{"error":{"errors":[{"reason":"quotaExceeded"}]}}""")
        assertEquals(ApiResult.QuotaExceeded, client().channel())
    }

    @Test
    fun a403ForAnotherReasonKeepsItsStatus() = runTest {
        enqueue(403, """{"error":{"errors":[{"reason":"forbidden"}]}}""")
        assertEquals(ApiResult.Http(403), client().channel())
    }

    @Test
    fun a404IsMissing() = runTest {
        enqueue(404)
        assertEquals(ApiResult.Missing, client().channel())
    }

    @Test
    fun aServerErrorKeepsItsStatus() = runTest {
        enqueue(503)
        assertEquals(ApiResult.Http(503), client().channel())
    }

    @Test
    fun aBodyThatIsNotJsonIsMalformed() = runTest {
        enqueue(200, "<html>nope</html>")
        assertEquals(ApiResult.Malformed, client().channel())
    }

    @Test
    fun aSlowAnswerIsATimeout() = runTest {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .body("{}")
                .headersDelay(2, TimeUnit.SECONDS)
                .build(),
        )
        assertEquals(ApiResult.Timeout, client(readTimeoutMs = 250L).channel())
    }

    @Test
    fun aRejectedGrantIsUnauthorizedWithoutACall() = runTest {
        val reauth = object : AccessTokenProvider {
            override suspend fun accessToken(forceRefresh: Boolean) = AccessTokenResult.Reauth
        }
        assertEquals(ApiResult.Unauthorized, YouTubeDataClient(
            OkHttpClient(),
            reauth,
            server.url("/youtube/v3").toString(),
        ).channel())
        assertEquals(0, server.requestCount)
    }

    @Test
    fun anUnconfiguredTokenIsReportedNotConfigured() = runTest {
        val off = object : AccessTokenProvider {
            override suspend fun accessToken(forceRefresh: Boolean) = AccessTokenResult.NotConfigured
        }
        assertEquals(
            ApiResult.NotConfigured,
            YouTubeDataClient(OkHttpClient(), off, server.url("/youtube/v3").toString()).channel(),
        )
    }

    @Test
    fun anOfflineTokenIsReportedAsNetwork() = runTest {
        val off = object : AccessTokenProvider {
            override suspend fun accessToken(forceRefresh: Boolean) = AccessTokenResult.Offline
        }
        assertEquals(
            ApiResult.Network,
            YouTubeDataClient(OkHttpClient(), off, server.url("/youtube/v3").toString()).channel(),
        )
    }

    @Test
    fun thumbnailsOnlyAcceptHttpsOnGoogleHosts() {
        val json = Json { ignoreUnknownKeys = true }
        fun pick(body: String): String? =
            Thumbnails.pick(json.parseToJsonElement(body).jsonObject)

        assertEquals(
            "https://i.ytimg.com/x.jpg",
            pick("""{"high":{"url":"https://i.ytimg.com/x.jpg"}}"""),
        )
        assertEquals(
            "https://yt3.ggpht.com/x.jpg",
            pick("""{"high":{"url":"https://yt3.ggpht.com/x.jpg"}}"""),
        )
        assertNull(pick("""{"high":{"url":"http://i.ytimg.com/x.jpg"}}"""))
        assertNull(pick("""{"high":{"url":"https://evil.example/x.jpg"}}"""))
        assertNull(pick("""{"high":{"url":"https://i.ytimg.com.evil.example/x.jpg"}}"""))
    }

    @Test
    fun thumbnailsPreferTheLargestAvailableSize() {
        val json = Json { ignoreUnknownKeys = true }
        val thumbnails = json.parseToJsonElement(
            """
            {"default":{"url":"https://i.ytimg.com/d.jpg"},
             "maxres":{"url":"https://i.ytimg.com/max.jpg"},
             "high":{"url":"https://i.ytimg.com/h.jpg"}}
            """.trimIndent(),
        ).jsonObject

        assertEquals("https://i.ytimg.com/max.jpg", Thumbnails.pick(thumbnails))
    }

    @Test
    fun durationsAreParsedFromIso8601() {
        assertEquals(0L, parseDurationMs(null))
        assertEquals(0L, parseDurationMs(""))
        assertEquals(0L, parseDurationMs("garbage"))
        assertEquals(45_000L, parseDurationMs("PT45S"))
        assertEquals(200_000L, parseDurationMs("PT3M20S"))
        assertEquals(3_723_000L, parseDurationMs("PT1H2M3S"))
        assertEquals(90_000L, parseDurationMs("PT1M30.5S"))
    }
}
