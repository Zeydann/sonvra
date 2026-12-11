package app.sonvra.core.data.source.addon

import app.sonvra.core.domain.QualityLevel
import app.sonvra.core.domain.SourceConfig
import app.sonvra.core.domain.SourceHealth
import app.sonvra.core.domain.SourceResult
import app.sonvra.core.domain.SourceType
import app.sonvra.core.domain.Track
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class HttpAddonMusicSourceTest {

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

    @Test
    fun normalizesManifestAndRootUrls() {
        assertEquals("https://addon.example.com/a/abc", AddonUrl.normalizeBase("https://addon.example.com/a/abc/manifest.json"))
        assertEquals("https://addon.example.com/a/abc", AddonUrl.normalizeBase("https://addon.example.com/a/abc/"))
        assertEquals("https://addon.example.com/manifest.json", AddonUrl.manifestUrl("https://addon.example.com/manifest.json"))
    }

    @Test
    fun matcherRejectsLiveRemixAndDurationMismatch() {
        val target = Track(
            id = "yt-1",
            title = "Drama (Official Music Video)",
            artist = "aespa - Topic",
            durationMs = 214_000L,
            sourceId = "yt",
        )
        val live = AddonTrack(id = "1", title = "Drama (Live)", artist = "aespa", duration = 215.0)
        val wrongDuration = AddonTrack(id = "2", title = "Drama", artist = "aespa", duration = 180.0)
        val studio = AddonTrack(id = "3", title = "Drama", artist = "aespa", duration = 214.0, format = "FLAC")

        assertNull(AddonTrackMatcher.bestMatch(target, listOf(live, wrongDuration)))
        val picked = AddonTrackMatcher.bestMatch(target, listOf(live, wrongDuration, studio))
        assertNotNull(picked)
        assertEquals("3", picked?.id)
    }

    @Test
    fun healthAndResolveMatchWorkAgainstMockAddon() = runTest {
        server.enqueue(
            MockResponse(
                code = 200,
                body = """{"id":"muzo","name":"Muzo Data","version":"1.0.0","resources":["search","stream"]}""",
            ),
        )
        server.enqueue(
            MockResponse(
                code = 200,
                body = """{"tracks":[{"id":"t42","title":"Drama","artist":"aespa","duration":214,"format":"FLAC","audioQuality":"HI_RES_LOSSLESS"}]}""",
            ),
        )
        server.enqueue(
            MockResponse(
                code = 200,
                body = """{"url":"https://cdn.example.com/t42.flac","mimeType":"audio/flac","sampleRate":96000,"bitrate":2800}""",
            ),
        )

        val base = server.url("/a/tok").toString()
        val config = SourceConfig(
            id = "addon-1",
            type = SourceType.ADDON,
            displayName = "Muzo Data",
            serverUrl = "$base/manifest.json",
            username = "",
            allowCleartext = true,
        )
        val source = HttpAddonMusicSource(config, OkHttpClient())

        val health = source.health()
        assertTrue(health is SourceHealth.Ok)
        assertTrue((health as SourceHealth.Ok).detail!!.contains("Muzo Data"))

        val target = Track(
            id = "yt-drama",
            title = "Drama",
            artist = "aespa",
            durationMs = 214_000L,
            sourceId = "yt",
        )
        val result = source.resolveMatch(target, QualityLevel.LOSSLESS)
        assertTrue(result is SourceResult.Success)
        val handle = (result as SourceResult.Success).value
        assertEquals("https://cdn.example.com/t42.flac", handle.url)
        assertEquals("audio/flac", handle.mimeType)
        assertEquals(96_000, handle.sampleRateHz)
        assertTrue(handle.lossless)
        assertFalse(handle.transcoded)
    }
}
