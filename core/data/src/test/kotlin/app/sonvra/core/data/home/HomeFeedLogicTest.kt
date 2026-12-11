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
    fun qualifiedArtistsNeedFivePlaysOverallAndTwoForTheArtist() {
        val belowTotal = listOf(
            track("1", "Coldplay", plays = 2),
            track("2", "Ed Sheeran", plays = 2),
        )
        assertEquals(emptyList<String>(), HomeFeedLogic.qualifiedArtists(belowTotal, limit = 3))

        val belowArtist = listOf(
            track("1", "Coldplay", plays = 1),
            track("2", "Ed Sheeran", plays = 4),
        )
        assertEquals(
            listOf("Ed Sheeran"),
            HomeFeedLogic.qualifiedArtists(belowArtist, limit = 3),
        )
    }

    @Test
    fun qualifiedArtistsSkipUnknownNamesAndRankByPlays() {
        val songs = listOf(
            track("1", "Coldplay", plays = 3),
            track("2", "coldplay", plays = 2),
            track("3", "Ed Sheeran", plays = 2),
            track("4", "<unknown>", plays = 10),
            track("5", "", plays = 10),
        )
        assertEquals(
            listOf("Coldplay", "Ed Sheeran"),
            HomeFeedLogic.qualifiedArtists(songs, limit = 5),
        )
    }

    @Test
    fun qualifiedArtistListIsCapped() {
        val songs = (1..4).flatMap { index ->
            listOf(
                track("$index-a", "Artist $index", plays = 1),
                track("$index-b", "Artist $index", plays = 1),
            )
        }
        assertEquals(2, HomeFeedLogic.qualifiedArtists(songs, limit = 2).size)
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

    @Test
    fun buildDiscoveryMixExcludesHeardIdsAndTitleArtistSignaturesAndInterleaves() {
        val heard = track("h1", artist = "Aespa")
        val sameSongDifferentId = Track(id = "h1-remaster", title = "Track h1", artist = "aespa")
        val mixA = listOf(heard, track("a1", artist = "IVE"), track("a2", artist = "NewJeans"))
        val mixB = listOf(sameSongDifferentId, track("b1", artist = "LE SSERAFIM"))

        val result = HomeFeedLogic.buildDiscoveryMix(
            seedMixes = listOf(mixA, mixB),
            historyIds = setOf("h1"),
            heardSignatures = setOf(HomeFeedLogic.trackSignature(heard.title, heard.artist)),
            limit = 10,
            random = kotlin.random.Random(42),
        )

        assertEquals(setOf("a1", "a2", "b1"), result.map { it.id }.toSet())
    }

    @Test
    fun buildQuickPicksInterleavesAndDeduplicates() {
        val primary = listOf(track("p1"), track("p2"))
        val secondary = listOf(track("p1"), track("s1"), track("s2"))

        val picks = HomeFeedLogic.buildQuickPicks(primary, secondary, limit = 4)
        assertEquals(listOf("p1", "p2", "s1", "s2"), picks.map { it.id })
    }

    private fun homeAlbum() = app.sonvra.core.domain.HomeAlbum(
        id = "album-1",
        sourceId = "ytmusic",
        title = "Album",
        artist = "Artist",
    )

    private fun track(id: String, artist: String = "Artist", plays: Int = 0) = Track(
        id = id,
        title = "Track $id",
        artist = artist,
        playCount = plays,
    )
}
