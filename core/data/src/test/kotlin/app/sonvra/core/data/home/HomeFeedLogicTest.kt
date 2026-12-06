package app.sonvra.core.data.home

import app.sonvra.core.domain.HomeSection
import app.sonvra.core.domain.HomeSectionType
import app.sonvra.core.domain.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeFeedLogicTest {

    @Test
    fun cacheIsFreshOnlyInsideTheTtl() {
        val now = 10_000_000L
        assertTrue(HomeFeedLogic.isFresh(now, now - 1000, ttlMs = 6_000))
        assertFalse(HomeFeedLogic.isFresh(now, now - 7_000, ttlMs = 6_000))
        assertFalse(HomeFeedLogic.isFresh(now, 0L, ttlMs = 6_000))
    }

    @Test
    fun mixDropsHistoryAndDuplicatesBeforeApplyingTheLimit() {
        val candidates = listOf(
            track("seed"),
            track("a"),
            track("a"),
            track("b"),
            track("c"),
        )
        val result = HomeFeedLogic.dedupeMix(
            candidates = candidates,
            historyIds = setOf("seed"),
            limit = 2,
        )
        assertEquals(listOf("a", "b"), result.map { it.id })
    }

    @Test
    fun topArtistsAreDistinctCaseInsensitivelyAndLimited() {
        val tracks = listOf(
            track("1", "Coldplay"),
            track("2", "coldplay"),
            track("3", "Ed Sheeran"),
            track("4", ""),
            track("5", "Maroon 5"),
            track("6", "Imagine Dragons"),
        )
        assertEquals(
            listOf("Coldplay", "Ed Sheeran", "Maroon 5"),
            HomeFeedLogic.topArtists(tracks, limit = 3),
        )
    }

    @Test
    fun killSwitchHidesEveryRemoteShelf() {
        val local = HomeSection("recents", HomeSectionType.RECENTS)
        val remote = HomeSection("albums", HomeSectionType.ALBUMS, isRemote = true)
        val sections = listOf(local, remote)

        assertEquals(listOf(local, remote), HomeFeedLogic.visibleSections(sections, true))
        assertEquals(listOf(local), HomeFeedLogic.visibleSections(sections, false))
    }

    @Test
    fun oneFailedShelfLeavesTheOthersIntact() {
        val mix = HomeFeedLogic.mixShelf(listOf(track("mix-1")))
        val artist = HomeSection(
            id = "artist:x",
            type = HomeSectionType.FROM_ARTIST,
            tracks = listOf(app.sonvra.core.domain.HomeTrack(track("artist-1"))),
            isRemote = true,
        )
        // Albums failed (null): mix and artist must still be returned.
        val shelves = HomeFeedLogic.remoteShelves(
            albums = null,
            mix = mix,
            artistShelves = listOf(artist),
        )
        assertEquals(listOf("mix", "artist:x"), shelves.map { it.id })
        assertEquals(2, shelves.size)
    }

    @Test
    fun emptyFamilyProducesNoShelfInsteadOfAnEmptyOne() {
        assertEquals(null, HomeFeedLogic.albumShelf(emptyList()))
        assertEquals(null, HomeFeedLogic.mixShelf(emptyList()))
        assertNotNull(HomeFeedLogic.albumShelf(listOf(homeAlbum())))
    }

    private fun homeAlbum() = app.sonvra.core.domain.HomeAlbum(
        id = "album-1",
        sourceId = "ytmusic",
        title = "Album",
        artist = "Artist",
    )

    private fun track(id: String, artist: String = "Artist") = Track(
        id = id,
        title = "Track $id",
        artist = artist,
    )
}
