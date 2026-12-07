package app.sonvra.source.ytmusic

import app.sonvra.core.domain.ImportMatchStatus
import app.sonvra.core.domain.ImportSkipReason
import app.sonvra.core.domain.SourceArtwork
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.ContentAvailability
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType

/** The public-link route must apply the same match rules as the account route. */
class LinkReviewMappingTest {

    private fun item(
        videoId: String = "dQw4w9WgXcQ",
        name: String? = "Song",
        uploader: String? = "Artist",
        durationSeconds: Long = 200,
        availability: ContentAvailability = ContentAvailability.AVAILABLE,
        type: StreamType = StreamType.VIDEO_STREAM,
        thumbnails: List<Image> = emptyList(),
    ) = StreamInfoItem(
        ServiceList.YouTube.serviceId,
        "https://www.youtube.com/watch?v=$videoId",
        name,
        type,
    ).apply {
        setUploaderName(uploader)
        setDuration(durationSeconds)
        setContentAvailability(availability)
        setThumbnails(thumbnails)
    }

    private fun StreamInfoItem.review(position: Int = 0) =
        toImportReviewItem(position, "dQw4w9WgXcQ", "yt")

    @Test
    fun theVideoIdBecomesTheTrackId() {
        val row = item().review()

        assertEquals(ImportMatchStatus.MATCHED, row.status)
        assertEquals("dQw4w9WgXcQ", row.track?.id)
        assertEquals("yt", row.track?.sourceId)
        assertEquals("Song", row.track?.title)
        assertEquals("Artist", row.track?.artist)
    }

    @Test
    fun durationIsConvertedFromSeconds() {
        assertEquals(200_000L, item(durationSeconds = 200).review().track?.durationMs)
        assertEquals(0L, item(durationSeconds = 0).review().track?.durationMs)
    }

    @Test
    fun aMissingUploaderIsUncertainButStillImportable() {
        val row = item(uploader = null).review()

        assertEquals(ImportMatchStatus.UNCERTAIN, row.status)
        assertEquals("YouTube Music", row.track?.artist)
    }

    @Test
    fun aBlankTitleIsDroppedAsMalformed() {
        val row = item(name = "  ").review()

        assertEquals(ImportMatchStatus.NOT_FOUND, row.status)
        assertEquals(ImportSkipReason.MALFORMED, row.reason)
        assertNull(row.track)
    }

    @Test
    fun aPrivateVideoIsNotFound() {
        val row = item(availability = ContentAvailability.PAID).review()

        assertEquals(ImportMatchStatus.NOT_FOUND, row.status)
        assertEquals(ImportSkipReason.UNAVAILABLE, row.reason)
        assertNull(row.track)
    }

    @Test
    fun aLiveStreamIsSkipped() {
        val row = item(type = StreamType.LIVE_STREAM).review()

        assertEquals(ImportMatchStatus.NOT_FOUND, row.status)
        assertEquals(ImportSkipReason.UNAVAILABLE, row.reason)
    }

    @Test
    fun onlyAllowedArtworkHostsAreKept() {
        val row = item(
            thumbnails = listOf(
                Image("https://img.example/c.png", 100, 100, Image.ResolutionLevel.HIGH),
                Image("https://i.ytimg.com/vi/x/large.jpg", 480, 360, Image.ResolutionLevel.HIGH),
            ),
        ).review()

        val uri = row.artworkUri
        assertTrue(uri != null)
        assertEquals("i.ytimg.com", SourceArtwork.parse(uri!!)?.let { java.net.URI(it.artworkId).host })
    }

    @Test
    fun theLargestAllowedThumbnailWins() {
        val row = item(
            thumbnails = listOf(
                Image("https://i.ytimg.com/small.jpg", 120, 90, Image.ResolutionLevel.LOW),
                Image("https://i.ytimg.com/large.jpg", 480, 360, Image.ResolutionLevel.HIGH),
            ),
        ).review()

        val artworkId = SourceArtwork.parse(row.artworkUri!!)!!.artworkId
        assertEquals("https://i.ytimg.com/large.jpg", artworkId)
    }

    @Test
    fun artworkIsAReferenceNotARemoteUrl() {
        val row = item(
            thumbnails = listOf(Image("https://i.ytimg.com/a.jpg", 120, 90, Image.ResolutionLevel.LOW)),
        ).review()

        assertTrue(row.artworkUri!!.startsWith("sonvra-source://yt/"))
        assertEquals("yt", SourceArtwork.parse(row.artworkUri!!)?.sourceId)
        assertEquals("yt", row.track?.artworkUri?.let { SourceArtwork.parse(it)?.sourceId })
    }

    @Test
    fun noThumbnailsLeavesArtworkNull() {
        assertNull(item().review().artworkUri)
    }
}
