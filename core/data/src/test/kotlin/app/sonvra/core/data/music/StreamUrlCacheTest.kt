package app.sonvra.core.data.music

import app.sonvra.core.domain.QualityLevel
import app.sonvra.core.domain.StreamHandle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class StreamUrlCacheTest {

    private var now = 1_000_000L
    private val cache = StreamUrlCache(clock = { now })

    private fun key(level: QualityLevel = QualityLevel.HIGH) =
        StreamUrlCache.Key("yt", "video", level)

    private fun handle(url: String) = StreamHandle(url = url, sourceName = "YT")

    @Test
    fun expiryIsReadFromTheUrlInSeconds() {
        assertEquals(
            1_700_000_000_000L,
            StreamUrlCache.expiryMsFromUrl(
                "https://rr1.googlevideo.com/videoplayback?expire=1700000000&sig=abc",
            ),
        )
        assertNull(StreamUrlCache.expiryMsFromUrl("https://example.com/stream"))
        assertNull(StreamUrlCache.expiryMsFromUrl("https://example.com/?expire=nope"))
    }

    @Test
    fun entryIsServedUntilTheUrlExpiry() {
        val expiresInSeconds = (now + 300_000L) / 1_000L
        val url = "https://rr1.googlevideo.com/x?expire=$expiresInSeconds"
        cache.put(key(), handle(url))

        assertSame(cache.get(key())?.url, url)
        now += 300_000L
        assertNull(cache.get(key()))
    }

    @Test
    fun expiryInsideTheSafetyMarginIsNotCached() {
        val expiresInSeconds = (now + 30_000L) / 1_000L
        val url = "https://rr1.googlevideo.com/x?expire=$expiresInSeconds"
        cache.put(key(), handle(url))

        assertNull(cache.get(key()))
    }

    @Test
    fun missingExpiryUsesTheDefaultTtl() {
        val url = "https://server.example.com/stream"
        cache.put(key(), handle(url))

        assertEquals(url, cache.get(key())?.url)
        now += 4 * 60_000L
        assertNull(cache.get(key()))
    }

    @Test
    fun entriesAreKeyedByQuality() {
        val high = "https://server.example.com/high"
        val medium = "https://server.example.com/medium"
        cache.put(key(QualityLevel.HIGH), handle(high))
        cache.put(key(QualityLevel.MEDIUM), handle(medium))

        assertEquals(high, cache.get(key(QualityLevel.HIGH))?.url)
        assertEquals(medium, cache.get(key(QualityLevel.MEDIUM))?.url)
    }

    @Test
    fun nonHttpStreamsAreNeverCached() {
        cache.put(key(), handle("content://media/1"))
        assertNull(cache.get(key()))
    }

    @Test
    fun nothingSurvivesANewCacheInstance() {
        cache.put(key(), handle("https://server.example.com/stream"))
        val fresh = StreamUrlCache(clock = { now })
        assertNull(fresh.get(key()))
    }
}
