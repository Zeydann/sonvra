package app.sonvra.core.data.download

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.sonvra.core.data.library.SonvraDatabase
import app.sonvra.core.domain.DownloadRecord
import app.sonvra.core.domain.DownloadStatus
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The batch loop behind one WorkManager run: two downloads at a time, a stalled
 * row recovered before it starts, and a run budget that leaves the rest queued
 * instead of starting something it cannot finish.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DownloadBatchTest {

    private lateinit var database: SonvraDatabase
    private lateinit var repository: DefaultDownloadRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, SonvraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = DefaultDownloadRepository(database.downloadDao(), DownloadFileStore(context))
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `at most two downloads run at the same time`() = runTest {
        repeat(4) { index -> enqueue("track-$index") }
        val inFlight = AtomicInteger(0)
        val peak = AtomicInteger(0)
        val runner = DownloadRunner { record ->
            val now = inFlight.incrementAndGet()
            peak.updateAndGet { seen -> maxOf(seen, now) }
            delay(30)
            inFlight.decrementAndGet()
            complete(record)
            DownloadRunResult.COMPLETED
        }

        val batch = DownloadBatch(repository, runner)
        val result = batch.run(batch.prepare())

        assertEquals(2, peak.get())
        assertEquals(4, result.completed)
        assertEquals(0, result.remaining)
        assertEquals(0, repository.queued().size)
    }

    @Test
    fun `a run that is out of budget leaves everything queued`() = runTest {
        repeat(3) { index -> enqueue("track-$index") }
        val started = AtomicInteger(0)
        val runner = DownloadRunner {
            started.incrementAndGet()
            DownloadRunResult.COMPLETED
        }

        val batch = DownloadBatch(repository, runner)
        val result = batch.run(batch.prepare(), budgetMs = -1L)

        assertEquals(0, started.get())
        assertEquals(0, result.completed)
        assertEquals(3, result.remaining)
        assertEquals(3, repository.queued().size)
    }

    @Test
    fun `prepare recovers a row a killed process left RUNNING`() = runTest {
        enqueue("track-0")
        repository.markRunning(SOURCE, "track-0", bytesTotal = 1_000L)
        assertEquals(DownloadStatus.RUNNING, repository.find(SOURCE, "track-0")?.status)

        val batch = DownloadBatch(repository, DownloadRunner { DownloadRunResult.STOPPED })
        val queued = batch.prepare()

        assertEquals(1, queued.size)
        assertEquals(DownloadStatus.QUEUED, repository.find(SOURCE, "track-0")?.status)
    }

    private suspend fun enqueue(trackId: String) {
        repository.enqueue(
            DownloadRecord(
                sourceId = SOURCE,
                trackId = trackId,
                title = trackId,
                artist = "Artist",
                album = "Album",
            ),
        )
    }

    private suspend fun complete(record: DownloadRecord) {
        repository.markCompleted(
            sourceId = record.sourceId,
            trackId = record.trackId,
            filePath = File(record.partPath ?: "/tmp/part", "done.flac").absolutePath,
            sizeBytes = 10L,
            artworkPath = null,
        )
    }

    private companion object {
        const val SOURCE = "home"
    }
}
