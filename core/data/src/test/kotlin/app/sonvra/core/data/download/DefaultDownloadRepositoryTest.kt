package app.sonvra.core.data.download

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.sonvra.core.data.library.SonvraDatabase
import app.sonvra.core.domain.DownloadFailure
import app.sonvra.core.domain.DownloadQualityFacts
import app.sonvra.core.domain.DownloadRecord
import app.sonvra.core.domain.DownloadStatus
import app.sonvra.core.domain.QualityLevel
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The download repository against a real Room database and the real file
 * layout, both inside Robolectric's sandbox. Files are created by hand where a
 * test needs a completed download, so the row/file pairing is exercised without
 * a network stack.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DefaultDownloadRepositoryTest {

    private lateinit var context: Context
    private lateinit var db: SonvraDatabase
    private lateinit var storage: DownloadFileStore
    private lateinit var repository: DefaultDownloadRepository

    private fun record(trackId: String = "track-1") = DownloadRecord(
        sourceId = "source-a",
        trackId = trackId,
        title = "Remote Song",
        artist = "Artist",
        album = "Album",
        durationMs = 2_000L,
        mimeType = "audio/flac",
        quality = QualityLevel.LOSSLESS,
        sourceName = "Home",
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, SonvraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        storage = DownloadFileStore(context)
        repository = DefaultDownloadRepository(db.downloadDao(), storage)
        storage.root().deleteRecursively()
    }

    @After
    fun tearDown() {
        storage.root().deleteRecursively()
        db.close()
    }

    @Test
    fun enqueueCreatesAQueuedRowWithAPartFileInsideTheDownloadRoot() = runTest {
        repository.enqueue(record())

        val saved = repository.find("source-a", "track-1")
        assertNotNull(saved)
        assertEquals(DownloadStatus.QUEUED, saved?.status)
        assertEquals(0L, saved?.bytesDone)
        assertNull(saved?.filePath)
        val part = saved?.partPath?.let { File(it) }
        assertNotNull(part)
        assertTrue(part!!.absolutePath.startsWith(storage.root().absolutePath))
        assertTrue(part.name.endsWith(".part"))
        assertFalse(saved?.isDownloaded == true)
    }

    @Test
    fun enqueueDoesNotRestartARunningDownload() = runTest {
        repository.enqueue(record())
        repository.markRunning("source-a", "track-1", bytesTotal = 1_000L)
        repository.updateProgress("source-a", "track-1", bytesDone = 400L, bytesTotal = 1_000L)

        repository.enqueue(record())

        val saved = repository.find("source-a", "track-1")
        assertEquals(DownloadStatus.RUNNING, saved?.status)
        assertEquals(400L, saved?.bytesDone)
    }

    @Test
    fun enqueueAfterFailureStartsFromZeroWithTheSamePartPath() = runTest {
        repository.enqueue(record())
        val firstPart = repository.find("source-a", "track-1")?.partPath
        repository.markRunning("source-a", "track-1", bytesTotal = 1_000L)
        repository.markFailed(
            "source-a",
            "track-1",
            DownloadFailure.NETWORK,
            "connection reset",
            bytesDone = 300L,
            bytesTotal = 1_000L,
        )

        val failed = repository.find("source-a", "track-1")
        assertEquals(DownloadStatus.FAILED, failed?.status)
        assertEquals(DownloadFailure.NETWORK, failed?.failure)
        assertEquals(1, failed?.attempts)

        repository.enqueue(record())

        val requeued = repository.find("source-a", "track-1")
        assertEquals(DownloadStatus.QUEUED, requeued?.status)
        assertEquals(0L, requeued?.bytesDone)
        assertEquals(0, requeued?.attempts)
        assertNull(requeued?.failure)
        assertEquals(firstPart, requeued?.partPath)
    }

    @Test
    fun progressOnlyAppliesWhileRunning() = runTest {
        repository.enqueue(record())

        repository.updateProgress("source-a", "track-1", bytesDone = 500L, bytesTotal = 1_000L)
        assertEquals(0L, repository.find("source-a", "track-1")?.bytesDone)

        repository.markRunning("source-a", "track-1", bytesTotal = 1_000L)
        repository.updateProgress("source-a", "track-1", bytesDone = 500L, bytesTotal = 1_000L)
        assertEquals(500L, repository.find("source-a", "track-1")?.bytesDone)
    }

    @Test
    fun completedRowKeepsTheQualityFactsAndResolvesTheFile() = runTest {
        repository.enqueue(record())
        val part = File(repository.find("source-a", "track-1")!!.partPath!!)
        part.parentFile?.mkdirs()
        part.writeBytes(ByteArray(1234) { 7 })
        val finalFile = File(part.parentFile, part.name.removeSuffix(".part"))
        part.renameTo(finalFile)

        repository.markCompleted(
            "source-a",
            "track-1",
            finalFile.absolutePath,
            finalFile.length(),
            artworkPath = null,
        )

        val saved = repository.find("source-a", "track-1")
        assertEquals(DownloadStatus.COMPLETED, saved?.status)
        assertEquals(1234L, saved?.sizeBytes)
        assertEquals("FLAC", saved?.container)
        assertNull(saved?.partPath)
        assertTrue(saved?.isDownloaded == true)
        assertEquals(finalFile.absolutePath, repository.localFile("source-a", "track-1"))
    }

    @Test
    fun aCompletedFileOffersItsOwnFactsForPlayback() = runTest {
        repository.enqueue(record())
        val target = File(storage.root(), "facts.flac")
        target.parentFile?.mkdirs()
        target.writeBytes(ByteArray(64))
        repository.markCompleted(
            "source-a",
            "track-1",
            target.absolutePath,
            64L,
            artworkPath = null,
            facts = DownloadQualityFacts(
                mimeType = "audio/flac",
                codec = "flac",
                bitrateKbps = 1_411,
                sampleRateHz = 44_100,
                bitDepth = 16,
                lossless = true,
                sourceName = "Home",
            ),
        )

        val handle = repository.playbackHandle("source-a", "track-1")
        assertEquals("file://" + target.absolutePath, handle?.url)
        assertEquals("audio/flac", handle?.mimeType)
        assertEquals("flac", handle?.codec)
        assertEquals(1_411, handle?.bitrateKbps)
        assertEquals(44_100, handle?.sampleRateHz)
        assertEquals(16, handle?.bitDepth)
        assertTrue(handle?.lossless == true)
        assertEquals("Home", handle?.sourceName)

        target.delete()
        assertNull(repository.playbackHandle("source-a", "track-1"))
    }

    @Test
    fun aRowWhoseFileVanishedIsNotOfflinePlayable() = runTest {
        repository.enqueue(record())
        val target = File(storage.root(), "gone.flac")
        target.parentFile?.mkdirs()
        target.writeBytes(ByteArray(10))
        repository.markCompleted("source-a", "track-1", target.absolutePath, 10L, null)
        assertNotNull(repository.localFile("source-a", "track-1"))

        target.delete()

        assertNull(repository.localFile("source-a", "track-1"))
    }

    @Test
    fun cancelDiscardsThePartFileButKeepsACompletedFile() = runTest {
        repository.enqueue(record("a"))
        val part = File(repository.find("source-a", "a")!!.partPath!!)
        part.parentFile?.mkdirs()
        part.writeBytes(ByteArray(64))
        repository.markCanceled("source-a", "a")
        assertFalse(part.exists())
        assertEquals(DownloadStatus.CANCELED, repository.find("source-a", "a")?.status)

        repository.enqueue(record("b"))
        val finalFile = File(storage.root(), "kept.flac")
        finalFile.parentFile?.mkdirs()
        finalFile.writeBytes(ByteArray(64))
        repository.markCompleted("source-a", "b", finalFile.absolutePath, 64L, null)

        repository.markCanceled("source-a", "b")
        assertTrue(finalFile.exists())
    }

    @Test
    fun deleteRemovesRowAndFiles() = runTest {
        repository.enqueue(record())
        val finalFile = File(storage.root(), "artist/album/x.flac")
        finalFile.parentFile?.mkdirs()
        finalFile.writeBytes(ByteArray(32))
        repository.markCompleted("source-a", "track-1", finalFile.absolutePath, 32L, null)

        repository.delete("source-a", "track-1")

        assertNull(repository.find("source-a", "track-1"))
        assertFalse(finalFile.exists())
    }

    @Test
    fun deleteAllClearsEveryRowAndFile() = runTest {
        repository.enqueue(record("a"))
        repository.enqueue(record("b"))
        val a = File(storage.root(), "x/a.flac").also {
            it.parentFile?.mkdirs()
            it.writeBytes(ByteArray(8))
        }
        val b = File(storage.root(), "x/b.flac").also {
            it.parentFile?.mkdirs()
            it.writeBytes(ByteArray(8))
        }
        repository.markCompleted("source-a", "a", a.absolutePath, 8L, null)
        repository.markCompleted("source-a", "b", b.absolutePath, 8L, null)

        repository.deleteAll()

        assertEquals(0, repository.observe().first().size)
        assertFalse(a.exists())
        assertFalse(b.exists())
        assertEquals(0L, repository.observeStorage().first().bytes)
    }

    @Test
    fun storageTotalsCountOnlyCompletedRows() = runTest {
        repository.enqueue(record("a"))
        repository.markRunning("source-a", "a", bytesTotal = 900L)
        repository.updateProgress("source-a", "a", 900L, 900L)

        val pending = repository.observeStorage().first()
        assertEquals(0, pending.count)

        repository.enqueue(record("b"))
        val file = File(storage.root(), "done.flac").also {
            it.parentFile?.mkdirs()
            it.writeBytes(ByteArray(900))
        }
        repository.markCompleted("source-a", "b", file.absolutePath, 900L, null)

        val storageTotals = repository.observeStorage().first()
        assertEquals(1, storageTotals.count)
        assertEquals(900L, storageTotals.bytes)
    }

    @Test
    fun interruptedRunGoesBackToQueuedAndResumes() = runTest {
        repository.enqueue(record("a"))
        repository.markRunning("source-a", "a", bytesTotal = 500L)
        repository.updateProgress("source-a", "a", 200L, 500L)
        repository.enqueue(record("b"))

        assertEquals(1, repository.requeueAllStalled())

        val stalled = repository.find("source-a", "a")
        assertEquals(DownloadStatus.QUEUED, stalled?.status)
        assertEquals(200L, stalled?.bytesDone)
        val queued = repository.queued()
        assertEquals(
            setOf("a", "b"),
            queued.map { it.trackId }.toSet(),
        )

        repository.markRunning("source-a", "a", bytesTotal = 500L)
        repository.updateProgress("source-a", "a", 200L, 500L)
        assertEquals(200L, repository.find("source-a", "a")?.bytesDone)
    }

    @Test
    fun observeOneReportsNullForAnUnknownTrack() = runTest {
        assertNull(repository.observeOne("source-a", "nope").first())
        repository.enqueue(record())
        assertEquals(
            DownloadStatus.QUEUED,
            repository.observeOne("source-a", "track-1").first()?.status,
        )
    }
}
