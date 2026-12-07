package app.sonvra.account.google

import app.sonvra.core.domain.ImportMatchStatus
import app.sonvra.core.domain.ImportSkipReason
import app.sonvra.core.domain.SourceArtwork
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubePlaylistImporterMappingTest {

    private fun entry(
        videoId: String = "vid-1",
        position: Int = 0,
        title: String = "Entry Title",
        artist: String = "Entry Artist",
        thumbnailUrl: String? = null,
    ) = RemotePlaylistEntry(
        videoId = videoId,
        position = position,
        title = title,
        artist = artist,
        thumbnailUrl = thumbnailUrl,
    )

    private fun meta(
        id: String = "vid-1",
        title: String = "Video Title",
        artist: String = "Video Artist",
        durationMs: Long = 3_000L,
        categoryId: String? = "10",
        uploadStatus: String? = "processed",
        privacyStatus: String? = "public",
        thumbnailUrl: String? = null,
    ) = VideoMeta(
        id = id,
        title = title,
        artist = artist,
        durationMs = durationMs,
        categoryId = categoryId,
        uploadStatus = uploadStatus,
        privacyStatus = privacyStatus,
        thumbnailUrl = thumbnailUrl,
    )

    @Test
    fun theVideoIdIsTheTrackId() {
        val item = entry(videoId = "abc123").toReviewItem(meta(id = "abc123"), "yt")
        assertEquals(ImportMatchStatus.MATCHED, item.status)
        assertEquals("abc123", item.track?.id)
        assertEquals("yt", item.track?.sourceId)
        assertEquals(0, item.position)
    }

    @Test
    fun videoMetadataWinsOverThePlaylistEntryText() {
        val item = entry(title = "Old", artist = "Old Artist")
            .toReviewItem(meta(title = "New", artist = "New Artist"), "yt")
        assertEquals("New", item.title)
        assertEquals("New Artist", item.artist)
        assertEquals("New", item.track?.title)
        assertEquals(3_000L, item.track?.durationMs)
    }

    @Test
    fun blankVideoTextFallsBackToTheEntry() {
        val item = entry(title = "Entry", artist = "Entry Artist")
            .toReviewItem(meta(title = "", artist = ""), "yt")
        assertEquals("Entry", item.title)
        assertEquals("Entry Artist", item.artist)
    }

    @Test
    fun aMissingCategoryIsUncertainNotDropped() {
        val item = entry().toReviewItem(meta(categoryId = null), "yt")
        assertEquals(ImportMatchStatus.UNCERTAIN, item.status)
        assertEquals("vid-1", item.track?.id)
        assertNull(item.reason)
    }

    @Test
    fun aNonMusicCategoryIsNotFoundWithAReason() {
        val item = entry().toReviewItem(meta(categoryId = "24"), "yt")
        assertEquals(ImportMatchStatus.NOT_FOUND, item.status)
        assertEquals(ImportSkipReason.NOT_MUSIC, item.reason)
        assertNull(item.track)
    }

    @Test
    fun aPrivateVideoIsNotFound() {
        val item = entry().toReviewItem(meta(privacyStatus = "private"), "yt")
        assertEquals(ImportMatchStatus.NOT_FOUND, item.status)
        assertEquals(ImportSkipReason.PRIVATE, item.reason)
        assertNull(item.track)
    }

    @Test
    fun aVideoThatNeverFinishedUploadingIsUnavailable() {
        listOf("uploaded", "failed", "rejected").forEach { status ->
            val item = entry().toReviewItem(meta(uploadStatus = status), "yt")
            assertEquals(status, ImportMatchStatus.NOT_FOUND, item.status)
            assertEquals(status, ImportSkipReason.UNAVAILABLE, item.reason)
        }
    }

    @Test
    fun aVideoWithNoMetadataIsUnavailableButKeepsItsRow() {
        val item = entry(title = "Gone", artist = "Someone").toReviewItem(null, "yt")
        assertEquals(ImportMatchStatus.NOT_FOUND, item.status)
        assertEquals(ImportSkipReason.UNAVAILABLE, item.reason)
        assertEquals("Gone", item.title)
        assertEquals("Someone", item.artist)
        assertNull(item.track)
    }

    @Test
    fun artworkIsRewrittenToAReferenceNotAUrl() {
        val item = entry(thumbnailUrl = "https://img.example/a.jpg")
            .toReviewItem(meta(thumbnailUrl = "https://img.example/b.jpg"), "yt")
        val artwork = item.track?.artworkUri
        assertEquals(
            SourceArtwork.uri("yt", "https://img.example/b.jpg"),
            artwork,
        )
        assertEquals("https://img.example/b.jpg", artwork?.let { SourceArtwork.parse(it)?.artworkId })
    }

    @Test
    fun artworkFallsBackToTheEntryThumbnail() {
        val item = entry(thumbnailUrl = "https://img.example/a.jpg")
            .toReviewItem(meta(thumbnailUrl = null), "yt")
        assertEquals(
            SourceArtwork.uri("yt", "https://img.example/a.jpg"),
            item.track?.artworkUri,
        )
    }

    @Test
    fun noArtworkAnywhereLeavesItNull() {
        val item = entry().toReviewItem(meta(), "yt")
        assertNull(item.track?.artworkUri)
    }
}
