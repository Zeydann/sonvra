package app.sonvra.core.data.download

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.sonvra.core.data.library.SonvraDatabase
import app.sonvra.core.data.settings.AppSettings
import app.sonvra.core.domain.BrowseNode
import app.sonvra.core.domain.BrowsePage
import app.sonvra.core.domain.DownloadFailure
import app.sonvra.core.domain.DownloadNaming
import app.sonvra.core.domain.DownloadRecord
import app.sonvra.core.domain.DownloadStatus
import app.sonvra.core.domain.DownloadVerifier
import app.sonvra.core.domain.MusicRepository
import app.sonvra.core.domain.QualityLevel
import app.sonvra.core.domain.SourceError
import app.sonvra.core.domain.SourceResult
import app.sonvra.core.domain.SourceSearchGroup
import app.sonvra.core.domain.SourceType
import app.sonvra.core.domain.StreamHandle
import app.sonvra.core.domain.Track
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okio.Buffer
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
 * The whole per-item pipeline against a real HTTP server and a real Room row:
 * resolve at download quality, stream bytes onto the `.part`, verify the
 * received size, rename to the extension the response actually was, and write
 * the outcome back.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DownloadEngineTest {

    private lateinit var server: MockWebServer
    private lateinit var database: SonvraDatabase
    private lateinit var storage: DownloadFileStore
    private lateinit var repository: DefaultDownloadRepository
    private lateinit var music: FakeMusicRepository
    private lateinit var engine: DownloadEngine

    private var freeBytes = Long.MAX_VALUE
    private var transport: DownloadTransport = ResumableDownloader()
    private var preferences = AppSettings(downloadQuality = QualityLevel.HIGH)
    private var verifierAllows = true

    private val content = ByteArray(4_096) { index -> (index % 251).toByte() }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()

        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, SonvraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        storage = DownloadFileStore(context)
        repository = DefaultDownloadRepository(database.downloadDao(), storage)
        music = FakeMusicRepository()

        engine = DownloadEngine(
            repository = repository,
            music = music,
            clients = DownloadClients { OkHttpClient() },
            preferences = DownloadPreferences { preferences },
            freeSpace = FreeSpace { freeBytes },
            files = storage,
            downloader = transport,
            verifier = DownloadVerifier { verifierAllows },
        )
    }

    @After
    fun tearDown() {
        if (::server.isInitialized) server.close()
        if (::database.isInitialized) database.close()
    }

    @Test
    fun `a complete transfer is renamed to what the server really sent`() = runTest {
        server.enqueue(
            MockResponse.Builder()
                .body(Buffer().write(content))
                .addHeader("Content-Type", "audio/flac")
                .build(),
        )
        val queued = enqueue(claimedMime = "audio/mpeg")
        // The stream the source hands back is what the file really is, not
        // what the queued row claimed.
        music.handle = StreamHandle(
            url = server.url("/stream?sig=secret").toString(),
            mimeType = "audio/flac",
            codec = "flac",
            bitrateKbps = 1_411,
            sampleRateHz = 44_100,
            bitDepth = 16,
            lossless = true,
            sourceName = "Home",
        )
        assertEquals(DownloadRunResult.COMPLETED, engine.run(queued))

        val row = repository.find(SOURCE, TRACK) ?: error("row vanished")
        assertEquals(DownloadStatus.COMPLETED, row.status)
        assertNull(row.partPath)
        assertNotNull(row.filePath)
        val file = File(row.filePath!!)
        assertTrue("extension should follow the response", file.name.endsWith(".flac"))
        assertEquals(content.size.toLong(), file.length())
        assertEquals(content.size.toLong(), row.sizeBytes)
        assertEquals("FLAC", row.container)
        assertEquals("flac", row.codec)
        assertTrue(row.lossless)
        assertFalse(row.transcoded)
        assertEquals("Home", row.sourceName)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `a 404 is a terminal NOT_FOUND, not a retry`() = runTest {
        server.enqueue(MockResponse.Builder().code(404).build())

        val result = engine.run(enqueue())

        assertEquals(DownloadRunResult.FAILED, result)
        val row = repository.find(SOURCE, TRACK) ?: error("row vanished")
        assertEquals(DownloadStatus.FAILED, row.status)
        assertEquals(DownloadFailure.NOT_FOUND, row.failure)
        assertEquals(1, row.attempts)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `a 500 goes back to QUEUED so the worker can retry`() = runTest {
        server.enqueue(MockResponse.Builder().code(500).build())

        val result = engine.run(enqueue())

        assertEquals(DownloadRunResult.RETRY, result)
        val row = repository.find(SOURCE, TRACK) ?: error("row vanished")
        assertEquals(DownloadStatus.QUEUED, row.status)
        assertNull(row.failure)
        assertEquals(1, row.attempts)
        // The `.part` survives, so the retry resumes instead of restarting.
        assertNotNull(row.partPath)
    }

    @Test
    fun `a full partition fails before any byte is requested`() = runTest {
        freeBytes = 0L

        val result = engine.run(enqueue())

        assertEquals(DownloadRunResult.FAILED, result)
        val row = repository.find(SOURCE, TRACK) ?: error("row vanished")
        assertEquals(DownloadStatus.FAILED, row.status)
        assertEquals(DownloadFailure.STORAGE_FULL, row.failure)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `a stopped worker hands the row back to the queue`() {
        transport = DownloadTransport { _, _, _, _ ->
            throw CancellationException("system stopped the worker")
        }
        engine = DownloadEngine(
            repository = repository,
            music = music,
            clients = DownloadClients { OkHttpClient() },
            preferences = DownloadPreferences { preferences },
            freeSpace = FreeSpace { freeBytes },
            files = storage,
            downloader = transport,
            verifier = DownloadVerifier { verifierAllows },
        )

        val outcome = runBlocking {
            runCatching {
                engine.run(enqueue())
            }
        }

        assertTrue(outcome.isFailure)
        val row = runBlocking { repository.find(SOURCE, TRACK) } ?: error("row vanished")
        assertEquals(DownloadStatus.QUEUED, row.status)
        assertNotNull(row.partPath)
    }

    @Test
    fun `a missing track never reaches the network`() = runTest {
        music.failure = SourceResult.Missing("gone")

        val result = engine.run(enqueue())

        assertEquals(DownloadRunResult.FAILED, result)
        val row = repository.find(SOURCE, TRACK) ?: error("row vanished")
        assertEquals(DownloadFailure.NOT_FOUND, row.failure)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `a file the player cannot open is deleted and failed`() = runTest {
        verifierAllows = false
        val before = storage.root().walkTopDown().filter { it.isFile }.toSet()
        server.enqueue(
            MockResponse.Builder()
                .body(Buffer().write(content))
                .addHeader("Content-Type", "audio/mpeg")
                .build(),
        )

        val result = engine.run(enqueue())

        assertEquals(DownloadRunResult.FAILED, result)
        val row = repository.find(SOURCE, TRACK) ?: error("row vanished")
        assertEquals(DownloadStatus.FAILED, row.status)
        assertEquals(DownloadFailure.INTEGRITY, row.failure)
        assertEquals(1, row.attempts)
        assertNull(row.filePath)
        // Verification failed after the rename, so the audio must be gone too.
        val added = storage.root().walkTopDown().filter { it.isFile }.toSet() - before
        assertTrue("integrity failure left $added", added.isEmpty())
    }

    @Test
    fun `the download quality setting is what the source is asked for`() = runTest {
        preferences = AppSettings(downloadQuality = QualityLevel.LOW)
        server.enqueue(MockResponse.Builder().body(Buffer().write(content)).build())

        engine.run(enqueue())

        assertEquals(QualityLevel.LOW, music.lastLevel)
    }

    private suspend fun enqueue(claimedMime: String = "audio/mpeg"): DownloadRecord {
        repository.enqueue(
            DownloadRecord(
                sourceId = SOURCE,
                trackId = TRACK,
                title = "Song",
                artist = "Artist",
                album = "Album",
                durationMs = 180_000,
                mimeType = claimedMime,
            ),
        )
        music.handle = StreamHandle(
            url = server.url("/stream?sig=secret").toString(),
            mimeType = claimedMime,
            codec = "mpeg",
            lossless = false,
            sourceName = "Home",
        )
        return repository.find(SOURCE, TRACK) ?: error("enqueue lost the row")
    }

    /** Only [resolve] is meaningful here; the rest exist to satisfy the port. */
    private class FakeMusicRepository : MusicRepository {

        var handle: StreamHandle? = null
        var failure: SourceResult<StreamHandle>? = null
        var lastLevel: QualityLevel? = null

        override suspend fun resolve(
            track: Track,
            level: QualityLevel?,
            forceRefresh: Boolean,
        ): SourceResult<StreamHandle> {
            lastLevel = level
            return failure ?: handle?.let { SourceResult.Success(it) }
                ?: SourceResult.Failed(SourceError.Unsupported("test"))
        }

        override suspend fun searchAll(query: String, limit: Int): List<SourceSearchGroup> =
            emptyList()

        override suspend fun browse(sourceId: String, node: BrowseNode): SourceResult<BrowsePage> =
            SourceResult.Failed(SourceError.Unsupported("test"))

        override suspend fun coverArt(
            sourceId: String,
            artworkId: String,
            sizePx: Int?,
        ): SourceResult<ByteArray> = SourceResult.Failed(SourceError.Unsupported("test"))

        override suspend fun star(track: Track, starred: Boolean): SourceResult<Unit> =
            SourceResult.Failed(SourceError.Unsupported("test"))

        override suspend fun sourceNames(): Map<String, String> = emptyMap()

        override suspend fun sourceType(sourceId: String): SourceType? = null
    }

    private companion object {
        const val SOURCE = "home"
        const val TRACK = "42"
    }
}
