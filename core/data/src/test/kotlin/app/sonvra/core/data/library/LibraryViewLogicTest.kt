package app.sonvra.core.data.library

import app.sonvra.core.domain.LibraryFilter
import app.sonvra.core.domain.LibraryFilterKind
import app.sonvra.core.domain.LibrarySortField
import app.sonvra.core.domain.LibraryView
import app.sonvra.core.domain.LOCAL_SOURCE_ID
import app.sonvra.core.domain.SortDirection
import app.sonvra.core.domain.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryViewLogicTest {

    private fun track(
        id: String,
        title: String,
        artist: String = "Artist",
        album: String = "Album",
        albumId: String? = null,
        durationMs: Long = 1_000L,
        dateAddedSeconds: Long = 0L,
        playCount: Int = 0,
        favorite: Boolean = false,
        sourceId: String = LOCAL_SOURCE_ID,
    ) = Track(
        id = id,
        title = title,
        artist = artist,
        album = album,
        albumId = albumId,
        durationMs = durationMs,
        dateAddedSeconds = dateAddedSeconds,
        playCount = playCount,
        isFavorite = favorite,
        sourceId = sourceId,
    )

    private val songs = listOf(
        track("1", "Beta", artist = "Zed", album = "First", albumId = "1", durationMs = 3_000, dateAddedSeconds = 10, playCount = 2),
        track("2", "alpha", artist = "amy", album = "Second", albumId = "2", durationMs = 1_000, dateAddedSeconds = 30, playCount = 9, favorite = true),
        track("3", "Gamma", artist = "Amy", album = "First", albumId = "1", durationMs = 2_000, dateAddedSeconds = 20, playCount = 5),
        track("4", "Delta", artist = "Bob", album = "Third", albumId = "3", durationMs = 4_000, favorite = true, sourceId = "ytmusic"),
    )

    private fun view(
        sortField: LibrarySortField = LibrarySortField.TITLE,
        direction: SortDirection = SortDirection.ASCENDING,
        filter: LibraryFilter = LibraryFilter(),
    ) = LibraryView(sortField = sortField, direction = direction, filter = filter)

    @Test
    fun sortsTitlesCaseInsensitivelyInBothDirections() {
        val ascending = LibraryViewLogic.apply(songs, view())
        assertEquals(listOf("alpha", "Beta", "Delta", "Gamma"), ascending.map { it.title })

        val descending = LibraryViewLogic.apply(
            songs,
            view(direction = SortDirection.DESCENDING),
        )
        assertEquals(listOf("Gamma", "Delta", "Beta", "alpha"), descending.map { it.title })
    }

    @Test
    fun sortsByArtistThenTitle() {
        val sorted = LibraryViewLogic.apply(songs, view(sortField = LibrarySortField.ARTIST))
        assertEquals(listOf("2", "3", "4", "1"), sorted.map { it.id })
    }

    @Test
    fun sortsByAlbumThenTitle() {
        val sorted = LibraryViewLogic.apply(songs, view(sortField = LibrarySortField.ALBUM))
        assertEquals(listOf("1", "3", "2", "4"), sorted.map { it.id })
    }

    @Test
    fun sortsByDateAddedMostPlayedAndDuration() {
        assertEquals(
            listOf("4", "1", "3", "2"),
            LibraryViewLogic.apply(songs, view(sortField = LibrarySortField.DATE_ADDED)).map { it.id },
        )
        assertEquals(
            listOf("4", "1", "3", "2"),
            LibraryViewLogic.apply(songs, view(sortField = LibrarySortField.MOST_PLAYED)).map { it.id },
        )
        assertEquals(
            listOf("2", "3", "1", "4"),
            LibraryViewLogic.apply(songs, view(sortField = LibrarySortField.DURATION)).map { it.id },
        )
    }

    @Test
    fun filtersLikedDownloadedArtistAndAlbum() {
        assertEquals(
            listOf("2", "4"),
            LibraryViewLogic.apply(
                songs,
                view(filter = LibraryFilter(LibraryFilterKind.LIKED)),
            ).map { it.id },
        )
        assertEquals(
            listOf("2", "1", "3"),
            LibraryViewLogic.apply(
                songs,
                view(filter = LibraryFilter(LibraryFilterKind.DOWNLOADED)),
            ).map { it.id },
        )
        assertEquals(
            listOf("2", "3"),
            LibraryViewLogic.apply(
                songs,
                view(filter = LibraryFilter(LibraryFilterKind.ARTIST, "AMY")),
            ).map { it.id },
        )
        assertEquals(
            listOf("1", "3"),
            LibraryViewLogic.apply(
                songs,
                view(filter = LibraryFilter(LibraryFilterKind.ALBUM, "first")),
            ).map { it.id },
        )
    }

    @Test
    fun artistFilterWithoutValueMatchesNothing() {
        assertTrue(
            LibraryViewLogic.apply(
                songs,
                view(filter = LibraryFilter(LibraryFilterKind.ARTIST, null)),
            ).isEmpty(),
        )
    }

    @Test
    fun albumsAreDerivedFromTheFilteredSet() {
        val liked = LibraryViewLogic.albums(
            songs,
            view(filter = LibraryFilter(LibraryFilterKind.LIKED)),
        )
        assertEquals(listOf("Second", "Third"), liked.map { it.title })
        assertEquals(listOf(1, 1), liked.map { it.trackCount })
    }

    @Test
    fun albumsAggregateCountsFromAllTracks() {
        val albums = LibraryViewLogic.albums(songs, view())
        assertEquals(3, albums.size)
        val first = albums.first { it.title == "First" }
        assertEquals(2, first.trackCount)
        assertEquals("Zed", first.artist)
    }

    @Test
    fun artistsGroupCaseInsensitivelyAndKeepCounts() {
        val artists = LibraryViewLogic.artists(songs, view())
        assertEquals(listOf("amy", "Bob", "Zed"), artists.map { it.name })
        assertEquals(2, artists.first { it.name == "amy" }.trackCount)
    }

    @Test
    fun filterChoicesListDistinctNames() {
        assertEquals(listOf("amy", "Bob", "Zed"), LibraryViewLogic.artistsForFilter(songs))
        assertEquals(listOf("First", "Second", "Third"), LibraryViewLogic.albumsForFilter(songs))
    }
}
