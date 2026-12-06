package app.sonvra.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadPolicyTest {

    private val full = SourceCapabilities(download = true, lossless = true)
    private val noDownload = SourceCapabilities(download = false)

    @Test
    fun subsonicDownloadsOnlyWhenTheCapabilitySaysSo() {
        assertTrue(DownloadPolicy.canDownload(SourceType.SUBSONIC, full, false, false))
        assertFalse(DownloadPolicy.canDownload(SourceType.SUBSONIC, noDownload, true, true))
    }

    @Test
    fun youTubeMusicNeedsBothTheKillSwitchAndTheOptIn() {
        assertFalse(DownloadPolicy.canDownload(SourceType.YOUTUBE_MUSIC, full, false, true))
        assertFalse(DownloadPolicy.canDownload(SourceType.YOUTUBE_MUSIC, full, true, false))
        assertTrue(DownloadPolicy.canDownload(SourceType.YOUTUBE_MUSIC, full, true, true))
    }

    @Test
    fun localAndDebugAreNotRemoteCandidates() {
        assertFalse(DownloadPolicy.canDownload(SourceType.LOCAL, full, true, true))
        assertTrue(DownloadPolicy.canDownload(SourceType.DEBUG, full, true, true))
        assertFalse(DownloadPolicy.canDownload(SourceType.DEBUG, noDownload, true, true))
    }

    @Test
    fun aLossySourceIsNeverAskedForLossless() {
        val lossy = SourceCapabilities(lossless = false, download = true)
        assertEquals(
            QualityLevel.HIGH,
            DownloadPolicy.level(QualityLevel.LOSSLESS, lossy),
        )
        assertEquals(
            QualityLevel.LOSSLESS,
            DownloadPolicy.level(QualityLevel.LOSSLESS, SourceCapabilities(lossless = true)),
        )
        assertEquals(
            QualityLevel.LOW,
            DownloadPolicy.level(QualityLevel.LOW, lossy),
        )
    }

    @Test
    fun storageGuardKeepsAMargin() {
        assertTrue(DownloadSpace.hasRoom(1_000L * 1024 * 1024, 100L * 1024 * 1024))
        assertFalse(DownloadSpace.hasRoom(100L * 1024 * 1024, 90L * 1024 * 1024))
        assertTrue(DownloadSpace.hasRoomForUnknown(1_000L * 1024 * 1024))
        assertFalse(DownloadSpace.hasRoomForUnknown(100L * 1024 * 1024))
        assertFalse(DownloadSpace.hasRoom(0L, 0L))
    }

    @Test
    fun stateIsDerivedFromTheRowFacts() {
        val base = DownloadRecord(
            sourceId = "s",
            trackId = "t",
            title = "Title",
            artist = "Artist",
            bytesDone = 10,
            bytesTotal = 20,
        )
        assertEquals(DownloadState.Queued, base.toState())
        val running = base.copy(status = DownloadStatus.RUNNING, bytesDone = 10, bytesTotal = 20)
        assertEquals(DownloadState.Running(10, 20), running.toState())
        assertEquals(0.5f, (running.toState() as DownloadState.Running).fraction)
        val failed = base.copy(
            status = DownloadStatus.FAILED,
            failure = DownloadFailure.NETWORK,
            failureDetail = "gone",
        )
        assertEquals(
            DownloadState.Failed(DownloadFailure.NETWORK, "gone", 10, 20),
            failed.toState(),
        )
        val completed = base.copy(
            status = DownloadStatus.COMPLETED,
            filePath = "/x/y.flac",
            sizeBytes = 99,
        )
        assertTrue(completed.isDownloaded)
        assertEquals(DownloadState.Completed(99), completed.toState())
    }

    @Test
    fun onlyACompletedRowWithAFileCountsAsDownloaded() {
        val record = DownloadRecord(
            sourceId = "s",
            trackId = "t",
            title = "Title",
            artist = "Artist",
        )
        assertFalse(record.isDownloaded)
        assertFalse(record.copy(status = DownloadStatus.COMPLETED).isDownloaded)
        assertTrue(
            record.copy(status = DownloadStatus.COMPLETED, filePath = "/a/b").isDownloaded,
        )
    }

    @Test
    fun sourceErrorsMapToUserFacingFailures() {
        assertEquals(DownloadFailure.TIMEOUT, SourceError.Timeout().toDownloadFailure())
        assertEquals(DownloadFailure.NETWORK, SourceError.Network().toDownloadFailure())
        assertEquals(DownloadFailure.UNAUTHORIZED, SourceError.Unauthorized().toDownloadFailure())
        assertEquals(DownloadFailure.FORBIDDEN, SourceError.Forbidden().toDownloadFailure())
        assertEquals(DownloadFailure.SERVER, SourceError.Server(500).toDownloadFailure())
        assertEquals(DownloadFailure.NOT_FOUND, SourceError.Server(404).toDownloadFailure())
        assertEquals(DownloadFailure.UNSUPPORTED, SourceError.Unsupported().toDownloadFailure())
        assertEquals(DownloadFailure.UNKNOWN, SourceError.MalformedResponse().toDownloadFailure())
    }
}
