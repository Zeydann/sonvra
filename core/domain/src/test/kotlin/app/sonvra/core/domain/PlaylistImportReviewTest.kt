package app.sonvra.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaylistImportReviewTest {

    private fun track(id: String, sourceId: String = "yt") = Track(
        id = id,
        title = "Song $id",
        artist = "Artist",
        sourceId = sourceId,
    )

    private fun matched(position: Int, id: String, sourceId: String = "yt") = ImportReviewItem(
        position = position,
        videoId = id,
        title = "Song $id",
        artist = "Artist",
        status = ImportMatchStatus.MATCHED,
        track = track(id, sourceId),
    )

    @Test
    fun countsEachStatusSeparately() {
        val review = PlaylistImportReview(
            source = ImportSource.YOUTUBE_ACCOUNT,
            remotePlaylistId = "PL1",
            title = "Mix",
            items = listOf(
                matched(0, "a"),
                ImportReviewItem(1, "b", "B", "Artist", status = ImportMatchStatus.UNCERTAIN, track = track("b")),
                ImportReviewItem(2, "c", "C", "Artist", status = ImportMatchStatus.NOT_FOUND),
            ),
        )
        assertEquals(1, review.matchedCount)
        assertEquals(1, review.uncertainCount)
        assertEquals(1, review.notFoundCount)
    }

    @Test
    fun importableTracksKeepRemoteOrderAndIncludeUncertainRows() {
        val review = PlaylistImportReview(
            source = ImportSource.YOUTUBE_ACCOUNT,
            remotePlaylistId = "PL1",
            title = "Mix",
            items = listOf(
                matched(0, "a"),
                ImportReviewItem(1, "b", "B", "Artist", status = ImportMatchStatus.UNCERTAIN, track = track("b")),
                ImportReviewItem(2, "c", "C", "Artist", status = ImportMatchStatus.NOT_FOUND),
                matched(3, "d"),
            ),
        )
        assertEquals(listOf("a", "b", "d"), review.importableTracks.map { it.id })
    }

    @Test
    fun importableTracksDedupeBySourceAndId() {
        val review = PlaylistImportReview(
            source = ImportSource.YOUTUBE_ACCOUNT,
            remotePlaylistId = "PL1",
            title = "Mix",
            items = listOf(
                matched(0, "a"),
                matched(1, "a"),
                matched(2, "a", sourceId = "other"),
            ),
        )
        assertEquals(
            listOf("yt:a", "other:a"),
            review.importableTracks.map { "${it.sourceId}:${it.id}" },
        )
    }

    @Test
    fun aMatchedRowWithoutATrackContributesNothing() {
        val review = PlaylistImportReview(
            source = ImportSource.YOUTUBE_PUBLIC_LINK,
            remotePlaylistId = "PL1",
            title = "Mix",
            items = listOf(
                ImportReviewItem(0, "a", "A", "Artist", status = ImportMatchStatus.MATCHED),
            ),
        )
        assertEquals(1, review.matchedCount)
        assertEquals(emptyList<Track>(), review.importableTracks)
    }

    @Test
    fun notFoundRowsNeverReachTheWriter() {
        val review = PlaylistImportReview(
            source = ImportSource.YOUTUBE_PUBLIC_LINK,
            remotePlaylistId = "PL1",
            title = "Mix",
            items = listOf(
                ImportReviewItem(0, "a", "A", "Artist", status = ImportMatchStatus.NOT_FOUND, track = track("a")),
            ),
        )
        assertEquals(emptyList<Track>(), review.importableTracks)
    }

    @Test
    fun emptyReviewHasZeroCountsAndNoTracks() {
        val review = PlaylistImportReview(
            source = ImportSource.YOUTUBE_ACCOUNT,
            remotePlaylistId = "PL1",
            title = "Mix",
        )
        assertEquals(0, review.matchedCount)
        assertEquals(0, review.uncertainCount)
        assertEquals(0, review.notFoundCount)
        assertEquals(emptyList<Track>(), review.importableTracks)
        assertNull(review.items.firstOrNull())
    }
}
