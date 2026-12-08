package app.sonvra.innertube

import app.sonvra.core.domain.SourceError
import app.sonvra.core.domain.SourceResult
import java.util.Locale
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InnerTubeClientTest {

    private val syntheticJar =
        "SID=sid-value; HSID=hsid-value; SSID=ssid-value; APISID=apisid-value; SAPISID=sapisid-value"

    @Test
    fun onlyHttpsYoutubeHostsAreAllowed() {
        assertTrue(InnerTubeConfig.urlAllowed("https://music.youtube.com/youtubei/v1/browse"))
        assertTrue(InnerTubeConfig.urlAllowed("https://www.youtube.com/youtubei/v1/browse"))
        assertTrue(InnerTubeConfig.urlAllowed("https://youtube.com/youtubei/v1/browse"))
        assertFalse(InnerTubeConfig.urlAllowed("http://music.youtube.com/youtubei/v1/browse"))
        assertFalse(InnerTubeConfig.urlAllowed("https://example.com/youtubei/v1/browse"))
        assertFalse(InnerTubeConfig.urlAllowed("https://music.youtube.com.evil.example/browse"))
        assertFalse(InnerTubeConfig.urlAllowed("not a url"))
    }

    @Test
    fun artworkHostAllowlistAcceptsOnlyGoogleImageHostsOverHttps() {
        assertTrue(InnerTubeConfig.artworkHostAllowed("https://lh3.googleusercontent.com/abc=w544-h544"))
        assertTrue(InnerTubeConfig.artworkHostAllowed("https://i.ytimg.com/vi/abc12345678/maxresdefault.jpg"))
        assertTrue(InnerTubeConfig.artworkHostAllowed("https://yt3.ggpht.com/avatar"))
        assertFalse(InnerTubeConfig.artworkHostAllowed("http://lh3.googleusercontent.com/abc"))
        assertFalse(InnerTubeConfig.artworkHostAllowed("https://tracker.example.com/pixel.png"))
    }

    @Test
    fun publicBrowseSendsWebRemixContextAndNoCredentials() = runTest {
        val server = MockWebServer()
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .body("""{"contents":{"singleColumnBrowseResultsRenderer":{"tabs":[]}}}""")
                .build(),
        )
        server.start()
        try {
            val client = InnerTubeClient(
                client = OkHttpClient(),
                baseUrl = server.url("/").toString(),
                enforceProductionHost = false,
                localeProvider = { Locale.US },
                clockSeconds = { 1_700_000_000L },
            )
            val result = client.browsePublic(browseId = InnerTubeConfig.BROWSE_HOME)
            assertTrue(result is SourceResult.Success)

            val recorded = server.takeRequest()
            assertEquals("POST", recorded.method)
            assertEquals("/youtubei/v1/browse?prettyPrint=false", recorded.target)
            assertEquals(InnerTubeConfig.ORIGIN, recorded.headers["Origin"])
            assertEquals(InnerTubeConfig.CLIENT_NAME_ID, recorded.headers["X-YouTube-Client-Name"])
            assertNull(recorded.headers["Cookie"])
            assertNull(recorded.headers["Authorization"])
            val body = recorded.body?.utf8().orEmpty()
            assertTrue(body.contains("\"clientName\":\"WEB_REMIX\""))
            assertTrue(body.contains("\"browseId\":\"FEmusic_home\""))
        } finally {
            server.close()
        }
    }

    @Test
    fun authenticatedBrowseSendsSapisidHashVectorAndDeliversSetCookies() = runTest {
        val server = MockWebServer()
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Set-Cookie", "__Secure-1PSIDTS=rotated-123; Path=/; Secure")
                .body("""{"responseContext":{"mainAppWebResponseContext":{"loggedOut":false}}}""")
                .build(),
        )
        server.start()
        try {
            val client = InnerTubeClient(
                client = OkHttpClient(),
                baseUrl = server.url("/").toString(),
                enforceProductionHost = false,
                localeProvider = { Locale.US },
                clockSeconds = { 1_700_000_000L },
            )
            var capturedSetCookies: List<String> = emptyList()
            val result = client.browseAuthenticated(
                cookieHeader = syntheticJar,
                browseId = InnerTubeConfig.BROWSE_HOME,
                onSetCookies = { capturedSetCookies = it },
            )
            assertTrue(result is SourceResult.Success)

            val recorded = server.takeRequest()
            assertEquals(syntheticJar, recorded.headers["Cookie"])
            assertEquals(
                "SAPISIDHASH 1700000000_11055f89efabedf355d8a9cb9845ef0187ec5fdc",
                recorded.headers["Authorization"],
            )
            assertEquals("0", recorded.headers["X-Goog-AuthUser"])
            assertEquals(InnerTubeConfig.ORIGIN, recorded.headers["X-Origin"])
            assertEquals(1, capturedSetCookies.size)
            assertTrue(capturedSetCookies.single().startsWith("__Secure-1PSIDTS=rotated-123"))
        } finally {
            server.close()
        }
    }

    @Test
    fun authenticatedResponseFlaggedLoggedOutReturnsUnauthorized() = runTest {
        val server = MockWebServer()
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .body("""{"responseContext":{"mainAppWebResponseContext":{"loggedOut":true}}}""")
                .build(),
        )
        server.start()
        try {
            val client = InnerTubeClient(
                client = OkHttpClient(),
                baseUrl = server.url("/").toString(),
                enforceProductionHost = false,
                localeProvider = { Locale.US },
                clockSeconds = { 1_700_000_000L },
            )
            val result = client.browseAuthenticated(
                cookieHeader = syntheticJar,
                browseId = InnerTubeConfig.BROWSE_HOME,
            )
            assertTrue(result is SourceResult.Failed)
            assertTrue((result as SourceResult.Failed).error is SourceError.Unauthorized)
        } finally {
            server.close()
        }
    }

    @Test
    fun disallowedProductionHostFailsBeforeNetwork() = runTest {
        val client = InnerTubeClient(
            client = OkHttpClient(),
            baseUrl = "https://evil.example.com",
            enforceProductionHost = true,
            localeProvider = { Locale.US },
            clockSeconds = { 1_700_000_000L },
        )
        val result = client.browsePublic(browseId = InnerTubeConfig.BROWSE_HOME)
        assertTrue(result is SourceResult.Failed)
        assertTrue((result as SourceResult.Failed).error is SourceError.InvalidInput)
    }

    @Test
    fun unauthorizedHttpCodeReturnsUnauthorizedError() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse.Builder().code(401).body("{}").build())
        server.start()
        try {
            val client = InnerTubeClient(
                client = OkHttpClient(),
                baseUrl = server.url("/").toString(),
                enforceProductionHost = false,
                localeProvider = { Locale.US },
                clockSeconds = { 1_700_000_000L },
            )
            val result = client.browsePublic(browseId = InnerTubeConfig.BROWSE_HOME)
            assertTrue(result is SourceResult.Failed)
            assertTrue((result as SourceResult.Failed).error is SourceError.Unauthorized)
        } finally {
            server.close()
        }
    }

    @Test
    fun authenticatedNextSendsRadioPlaylistIdAndSapisidHash() = runTest {
        val server = MockWebServer()
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Set-Cookie", "__Secure-3PSIDTS=rotated-next; Path=/; Secure")
                .body("""{"responseContext":{"mainAppWebResponseContext":{"loggedOut":false}}}""")
                .build(),
        )
        server.start()
        try {
            val client = InnerTubeClient(
                client = OkHttpClient(),
                baseUrl = server.url("/").toString(),
                enforceProductionHost = false,
                localeProvider = { Locale.US },
                clockSeconds = { 1_700_000_000L },
            )
            var captured: List<String> = emptyList()
            val result = client.nextAuthenticated(
                cookieHeader = syntheticJar,
                videoId = "seed_vid_1",
                onSetCookies = { captured = it },
            )
            assertTrue(result is SourceResult.Success)
            val req = server.takeRequest()
            assertEquals("/youtubei/v1/next?prettyPrint=false", req.target)
            assertEquals(
                "SAPISIDHASH 1700000000_11055f89efabedf355d8a9cb9845ef0187ec5fdc",
                req.headers["Authorization"],
            )
            val body = req.body?.utf8().orEmpty()
            assertTrue(body.contains("\"videoId\":\"seed_vid_1\""))
            assertTrue(body.contains("\"playlistId\":\"RDAMVMseed_vid_1\""))
            assertTrue(body.contains("\"isAudioOnly\":true"))
            assertEquals(1, captured.size)
        } finally {
            server.close()
        }
    }
}
