package app.sonvra.core.data.library

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibrarySearchTest {

    private val track = LibraryTrackEntity(
        id = "1",
        mediaId = 1L,
        title = "Aurora Drift",
        artist = "Sonvra Test Tones",
        album = "Debug Sessions",
        albumId = 1L,
        trackNumber = 1,
        durationMs = 24_000L,
        mimeType = null,
        artworkUri = null,
        dateAddedSeconds = 0L,
        isFavorite = false,
        lastSeenScan = 0L,
    )

    @Test
    fun matchesTitleArtistAndAlbum() {
        assertTrue(LibrarySearch.matches(track, "aurora"))
        assertTrue(LibrarySearch.matches(track, "TEST TONES"))
        assertTrue(LibrarySearch.matches(track, "sessions"))
    }

    @Test
    fun blankQueryMatchesEverything() {
        assertTrue(LibrarySearch.matches(track, "   "))
    }

    @Test
    fun rejectsUnrelatedQuery() {
        assertFalse(LibrarySearch.matches(track, "night bus"))
    }
}
