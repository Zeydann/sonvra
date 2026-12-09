package app.sonvra.imports

import app.sonvra.core.domain.SpotifyPlaylistLinks
import app.sonvra.core.domain.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotifyImportTest {

    private val playlistId = "37i9dQZF1DXcBWIGoYBM5M"

    @Test
    fun linkParserAcceptsEmbedsPlaylistLinksAndUris() {
        assertEquals(
            playlistId,
            SpotifyPlaylistLinks.parseId("https://open.spotify.com/playlist/$playlistId?si=abc"),
        )
        assertEquals(
            playlistId,
            SpotifyPlaylistLinks.parseId("https://open.spotify.com/intl-id/playlist/$playlistId"),
        )
        assertEquals(playlistId, SpotifyPlaylistLinks.parseId("spotify:playlist:$playlistId"))
    }

    @Test
    fun linkParserRejectsOtherHostsSchemesAndPaths() {
        assertNull(SpotifyPlaylistLinks.parseId("http://open.spotify.com/playlist/$playlistId"))
        assertNull(SpotifyPlaylistLinks.parseId("https://open.spotify.com/track/$playlistId"))
        assertNull(SpotifyPlaylistLinks.parseId("https://music.youtube.com/playlist?list=$playlistId"))
        assertNull(SpotifyPlaylistLinks.parseId("https://open.spotify.com.evil.test/playlist/$playlistId"))
        assertNull(SpotifyPlaylistLinks.parseId("spotify:album:$playlistId"))
        assertNull(SpotifyPlaylistLinks.parseId(""))
        assertNull(SpotifyPlaylistLinks.parseId(null))
    }

    @Test
    fun embedParserReadsTitleCoverAndTracks() {
        val playlist = SpotifyEmbedParser.parse(html(TRACKS_JSON))

        assertEquals("Road Trip", playlist?.title)
        assertEquals("https://i.scdn.co/image/cover", playlist?.artworkUrl)
        assertEquals(listOf("Night Bus", "Lampu Kuning"), playlist?.tracks?.map { it.title })
        assertEquals("Artist A", playlist?.tracks?.first()?.artist)
        assertEquals(180_000L, playlist?.tracks?.first()?.durationMs)
        assertEquals("abc123", playlist?.tracks?.first()?.id)
        assertEquals(false, playlist?.tracks?.get(1)?.playable)
    }

    @Test
    fun embedParserRejectsPagesWithoutPlayerData() {
        assertNull(SpotifyEmbedParser.parse("<html><body>nothing</body></html>"))
        assertTrue(SpotifyEmbedParser.parse(html("""[1,2,3]"""))?.tracks.orEmpty().isEmpty())
    }

    @Test
    fun matchPrefersTheSameTitleAndArtist() {
        val candidates = listOf(
            track("Night Bus (Live)", "Artist A"),
            track("Night Bus", "Someone Else"),
            track("Night Bus", "Artist A"),
        )

        val best = SpotifyTrackMatch.best(candidates, "Night Bus", "Artist A")

        assertEquals("Artist A", best?.artist)
        assertEquals("Night Bus", best?.title)
    }

    @Test
    fun matchRejectsUnrelatedAnswers() {
        val candidates = listOf(track("Completely Different", "Artist A"))

        assertNull(SpotifyTrackMatch.best(candidates, "Night Bus", "Artist A"))
        assertNull(SpotifyTrackMatch.best(candidates, "", "Artist A"))
    }

    @Test
    fun normalizeIgnoresCaseBracketsAndPunctuation() {
        assertEquals("night bus", SpotifyTrackMatch.normalize("Night Bus (Remastered) [2011]"))
        assertEquals("cinta tak terbatas", SpotifyTrackMatch.normalize("Cinta, Tak Terbatas!"))
        assertTrue(SpotifyTrackMatch.score(track("Night-Bus", "X"), "night bus", "") > 0)
    }

    private fun track(title: String, artist: String) =
        Track(id = title, title = title, artist = artist, sourceId = "ytmusic")

    private fun html(trackListJson: String): String = """
        <html><head><script id="__NEXT_DATA__" type="application/json">
        {"props":{"pageProps":{"state":{"data":{"entity":{
          "type":"playlist",
          "name":"Road Trip",
          "coverArt":{"sources":[{"url":"https://i.scdn.co/image/cover"}]},
          "trackList":$trackListJson
        }}}}}}
        </script></head></html>
    """.trimIndent()

    private companion object {
        const val TRACKS_JSON = """
            [
              {"uri":"spotify:track:abc123","title":"Night Bus","subtitle":"Artist A",
               "duration":180000,"isPlayable":true},
              {"uri":"spotify:track:def456","title":"Lampu Kuning","subtitle":"Juicy Luicy",
               "duration":240000,"isPlayable":false},
              {"uri":"spotify:track:ghi789","title":"","subtitle":"No title","duration":1000}
            ]
        """
    }
}
