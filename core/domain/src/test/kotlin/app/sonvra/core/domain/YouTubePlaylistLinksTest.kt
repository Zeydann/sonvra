package app.sonvra.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubePlaylistLinksTest {

    @Test
    fun acceptsPlaylistLinkFromEveryKnownHost() {
        val hosts = listOf(
            "youtube.com",
            "www.youtube.com",
            "m.youtube.com",
            "music.youtube.com",
        )
        hosts.forEach { host ->
            assertEquals(
                "PL1234567890",
                YouTubePlaylistLinks.parseId("https://$host/playlist?list=PL1234567890"),
            )
        }
    }

    @Test
    fun acceptsWatchLinkCarryingAListParameter() {
        assertEquals(
            "PL1234567890",
            YouTubePlaylistLinks.parseId(
                "https://www.youtube.com/watch?v=abc&list=PL1234567890&index=4",
            ),
        )
    }

    @Test
    fun keepsTheIdAndDropsEverythingElse() {
        assertEquals(
            "https://www.youtube.com/playlist?list=PL1234567890",
            YouTubePlaylistLinks.canonicalUrl("PL1234567890"),
        )
    }

    @Test
    fun rejectsOtherSchemesAndHosts() {
        val rejected = listOf(
            "http://www.youtube.com/playlist?list=PL1234567890",
            "https://youtu.be/playlist?list=PL1234567890",
            "https://youtube.com.evil.example/playlist?list=PL1234567890",
            "https://evil.example/playlist?list=PL1234567890",
            "javascript:alert(1)//playlist?list=PL1234567890",
            "file:///playlist?list=PL1234567890",
        )
        rejected.forEach { assertNull(it, YouTubePlaylistLinks.parseId(it)) }
    }

    @Test
    fun rejectsCredentialsPortsFragmentsAndOtherPaths() {
        val rejected = listOf(
            "https://user:pass@youtube.com/playlist?list=PL1234567890",
            "https://youtube.com:8443/playlist?list=PL1234567890",
            "https://youtube.com/playlist?list=PL1234567890#fragment",
            "https://youtube.com/channel/UC123?list=PL1234567890",
            "https://youtube.com/?list=PL1234567890",
            "https://youtube.com/playlist",
            "https://youtube.com/playlist?list=",
        )
        rejected.forEach { assertNull(it, YouTubePlaylistLinks.parseId(it)) }
    }

    @Test
    fun rejectsIdsThatDoNotLookLikePlaylistIds() {
        val bad = listOf(
            "PL",
            "abc",
            "PL 123456",
            "PL/123456",
            "PL?123456",
            "PL1234567890&x=1",
        )
        bad.forEach { assertNull(it, YouTubePlaylistLinks.parseId(it)) }
    }

    @Test
    fun canonicalUrlRefusesAnInvalidId() {
        assertNull(YouTubePlaylistLinks.canonicalUrl("PL"))
        assertNull(YouTubePlaylistLinks.canonicalUrl("with space"))
        assertEquals(
            "https://www.youtube.com/playlist?list=LM1234567890",
            YouTubePlaylistLinks.canonicalUrl("LM1234567890"),
        )
    }

    @Test
    fun toleratesSurroundingWhitespace() {
        assertEquals(
            "PL1234567890",
            YouTubePlaylistLinks.parseId("  https://music.youtube.com/playlist?list=PL1234567890 \n"),
        )
    }

    @Test
    fun rejectsBlankAndMissingInput() {
        assertNull(YouTubePlaylistLinks.parseId(null))
        assertNull(YouTubePlaylistLinks.parseId(""))
        assertNull(YouTubePlaylistLinks.parseId("   "))
    }
}
