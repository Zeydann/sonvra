package app.sonvra.ui.downloads

import app.sonvra.core.domain.DownloadRecord
import app.sonvra.core.domain.DownloadStatus
import app.sonvra.core.domain.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The download decisions the song rows and the Downloads tab share. These are
 * pure values, so no Robolectric and no ViewModel are involved.
 */
class DownloadDecisionTest {

    @Test
    fun anUnstoredTrackOffersDownloadOnlyWhenItsSourceCan() {
        assertEquals(DownloadAction.DOWNLOAD, primaryDownloadAction(null, canDownload = true))
        assertNull(primaryDownloadAction(null, canDownload = false))
    }

    @Test
    fun inFlightAndStoppedRowsOfferPauseResumeOrNothing() {
        assertEquals(DownloadAction.PAUSE, primaryDownloadAction(DownloadStatus.QUEUED, true))
        assertEquals(DownloadAction.PAUSE, primaryDownloadAction(DownloadStatus.RUNNING, true))
        assertEquals(DownloadAction.RESUME, primaryDownloadAction(DownloadStatus.PAUSED, true))
        assertEquals(DownloadAction.RESUME, primaryDownloadAction(DownloadStatus.FAILED, true))
        assertNull(primaryDownloadAction(DownloadStatus.COMPLETED, true))
    }

    @Test
    fun aLostDownloadStartsOverFromThePrimaryAction() {
        assertEquals(DownloadAction.DOWNLOAD, primaryDownloadAction(DownloadStatus.CANCELED, true))
        assertNull(primaryDownloadAction(DownloadStatus.CANCELED, false))
    }

    @Test
    fun theOverflowOffersRemovalOnlyForACompletedFile() {
        assertEquals(DownloadAction.DELETE, downloadMenuAction(DownloadStatus.COMPLETED, true))
        assertEquals(DownloadAction.DOWNLOAD, downloadMenuAction(null, true))
        assertNull(downloadMenuAction(null, false))
        assertEquals(DownloadAction.PAUSE, downloadMenuAction(DownloadStatus.RUNNING, true))
        assertEquals(DownloadAction.RESUME, downloadMenuAction(DownloadStatus.PAUSED, true))
    }

    @Test
    fun theIndicatorIsHiddenForNoRecordAndForACanceledRow() {
        assertFalse(showsDownloadIndicator(null))
        assertFalse(showsDownloadIndicator(DownloadStatus.CANCELED))
        DownloadStatus.entries
            .filter { it != DownloadStatus.CANCELED }
            .forEach { assertTrue("expected an indicator for $it", showsDownloadIndicator(it)) }
    }

    @Test
    fun aTrackStateDerivesItsActionsFromStatusAndCapability() {
        val downloadable = TrackDownloadState(status = null, canDownload = true)
        assertEquals(DownloadAction.DOWNLOAD, downloadable.primaryAction)
        assertEquals(DownloadAction.DOWNLOAD, downloadable.menuAction)

        val blocked = TrackDownloadState(status = null, canDownload = false)
        assertNull(blocked.primaryAction)
        assertNull(blocked.menuAction)

        val done = TrackDownloadState(status = DownloadStatus.COMPLETED, canDownload = true)
        assertNull(done.primaryAction)
        assertEquals(DownloadAction.DELETE, done.menuAction)
    }

    @Test
    fun theUiStateKeysRecordsBySourceAndTrack() {
        val record = record(sourceId = "navidrome", trackId = "42", status = DownloadStatus.RUNNING)
        val state = DownloadsUiState(records = listOf(record))

        assertEquals("navidrome:42", DownloadsUiState.keyOf(track("navidrome", "42")))
        assertEquals(record, state.recordOf(track("navidrome", "42")))
        assertEquals(DownloadStatus.RUNNING, state.statusOf(track("navidrome", "42")))
        assertNull(state.statusOf(track("navidrome", "43")))
        assertNull(state.statusOf(track("other", "42")))
    }

    @Test
    fun theSameTrackIdOnTwoSourcesStaysDistinct() {
        val first = record(sourceId = "navidrome", trackId = "1", status = DownloadStatus.PAUSED)
        val second = record(sourceId = "ytmusic", trackId = "1", status = DownloadStatus.COMPLETED)
        val state = DownloadsUiState(records = listOf(first, second))

        assertEquals(DownloadStatus.PAUSED, state.statusOf(track("navidrome", "1")))
        assertEquals(DownloadStatus.COMPLETED, state.statusOf(track("ytmusic", "1")))
    }

    @Test
    fun onlyTheCapabilitySetMakesASourceDownloadable() {
        val state = DownloadsUiState(downloadableSources = setOf("navidrome"))
        assertTrue(state.canDownload(track("navidrome", "1")))
        assertFalse(state.canDownload(track("ytmusic", "1")))
        assertFalse(state.canDownload("ytmusic"))
    }

    @Test
    fun completedTracksAreTheOnlyRowsWorthListingAsSongs() {
        val state = DownloadsUiState(
            records = listOf(
                record("navidrome", "1", DownloadStatus.COMPLETED, filePath = "/files/a.flac"),
                record(
                    "navidrome",
                    "2",
                    DownloadStatus.COMPLETED,
                    filePath = null,
                ),
                record("navidrome", "3", DownloadStatus.RUNNING),
                record("navidrome", "4", DownloadStatus.FAILED),
            ),
        )

        assertEquals(listOf("1"), state.completedTracks.map { it.id })
        assertEquals(listOf("3", "4"), state.unfinished.map { it.trackId })
    }

    private fun record(
        sourceId: String,
        trackId: String,
        status: DownloadStatus,
        filePath: String? = null,
    ) = DownloadRecord(
        sourceId = sourceId,
        trackId = trackId,
        title = "Track $trackId",
        artist = "Artist",
        status = status,
        filePath = filePath,
    )

    private fun track(sourceId: String, id: String) = Track(
        id = id,
        title = "Track $id",
        artist = "Artist",
        sourceId = sourceId,
    )
}
