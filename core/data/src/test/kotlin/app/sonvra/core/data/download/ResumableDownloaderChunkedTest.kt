package app.sonvra.core.data.download

import app.sonvra.core.data.network.CleartextPolicy
import app.sonvra.core.data.network.SourceHttp
import app.sonvra.core.domain.DownloadFailure
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * The parallel-range path of [ResumableDownloader]. The sequential behaviour
 * (one request, resume, 200/416 rules) is covered by [ResumableDownloaderTest];
 * these files are large enough to cross the 2 MiB threshold, which is the only
 * thing that switches the downloader into chunked mode.
 */
class ResumableDownloaderChunkedTest {

    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var server: MockWebServer
    private lateinit var client: okhttp3.OkHttpClient
    private lateinit var partFile: File
    private val downloader = ResumableDownloader()

    private val content = Random(7).nextBytes(5 * 1024 * 1024)

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val policy = CleartextPolicy()
        policy.update(mapOf(SOURCE to setOf(server.hostName)))
        client = SourceHttp(policy).base
        partFile = File(folder.newFolder("downloads"), "track.webm.part")
    }

    @After
    fun tearDown() {
        if (::server.isInitialized) server.close()
    }

    private fun request(expected: Long? = null) = DownloadRequest(
        sourceId = SOURCE,
        url = server.url("/stream?sig=secret-token").toString(),
        partFile = partFile,
        expectedBytes = expected,
    )

    private fun writePart(bytes: ByteArray) {
        partFile.parentFile?.mkdirs()
        partFile.writeBytes(bytes)
    }

    private fun finalFile() = File(partFile.parentFile, partFile.name.removeSuffix(".part"))

    private fun leftoverChunks(): List<String> =
        folder.root.walkTopDown().filter { it.isFile && it.name.contains(".chunk") }.map { it.name }.toList()

    /** Chunk temp files with the number of bytes their range can hold. */
    private fun leftoverChunkFiles(): List<Pair<File, Long>> =
        (partFile.parentFile?.listFiles() ?: emptyArray())
            .filter { it.name.endsWith(".chunk") }
            .map { file ->
                val spec = file.name.removePrefix(partFile.name + ".").removeSuffix(".chunk")
                val start = spec.substringBefore('-').toLong()
                val end = spec.substringAfter('-').toLong()
                file to (end - start + 1L)
            }

    @Test
    fun aLargeFileOfUnknownSizeIsFetchedAsParallelRangesAndMergedInOrder() = runTest {
        val dispatcher = RangeDispatcher(content)
        server.dispatcher = dispatcher
        val progress = CopyOnWriteArrayList<Pair<Long, Long>>()

        val outcome = withContext(Dispatchers.IO) {
            downloader.download(client, request(), onProgress = { done, total ->
                progress += done to total
            })
        }

        val success = outcome as DownloadOutcome.Success
        assertArrayEquals(content, success.file.readBytes())
        assertEquals(content.size.toLong(), success.bytes)
        assertFalse(partFile.exists())
        assertEquals(content.size.toLong() to content.size.toLong(), progress.last())

        // One plain probe to learn the size, then one request per chunk. The
        // chunk edges themselves are an implementation detail, but the set of
        // ranges must tile the file with no gap and no overlap.
        assertEquals(1, dispatcher.requests.count { it.headers["Range"] == null })
        val ranges = dispatcher.requests.mapNotNull { it.headers["Range"] }.map { range ->
            val spec = range.removePrefix("bytes=")
            spec.substringBefore('-').toLong() to spec.substringAfter('-').toLong()
        }
        assertEquals(4, ranges.size)
        assertEquals(0L, ranges.minOf { it.first })
        assertEquals(content.size.toLong() - 1L, ranges.maxOf { it.second })
        ranges.sortedBy { it.first }.zipWithNext().forEach { (left, right) ->
            assertEquals(left.second + 1L, right.first)
        }
        assertTrue(leftoverChunks().isEmpty())
    }

    @Test
    fun aKnownSizeSkipsTheProbeAndResumesFromThePart() = runTest {
        writePart(content.copyOfRange(0, 1 shl 20))
        val dispatcher = RangeDispatcher(content)
        server.dispatcher = dispatcher

        val outcome = withContext(Dispatchers.IO) {
            downloader.download(client, request(expected = content.size.toLong()))
        }

        assertArrayEquals(content, (outcome as DownloadOutcome.Success).file.readBytes())
        assertEquals(
            setOf(
                "bytes=1048576-2097151",
                "bytes=2097152-3145727",
                "bytes=3145728-4194303",
                "bytes=4194304-5242879",
            ),
            dispatcher.requests.mapNotNull { it.headers["Range"] }.toSet(),
        )
        assertEquals(4, dispatcher.requests.size)
    }

    @Test
    fun aServerThatIgnoresRangesFallsBackToASequentialStream() = runTest {
        server.dispatcher = RangeDispatcher(content, supportsRange = false)

        val outcome = withContext(Dispatchers.IO) {
            downloader.download(client, request(expected = content.size.toLong()))
        }

        assertArrayEquals(content, (outcome as DownloadOutcome.Success).file.readBytes())
        assertFalse(partFile.exists())
        assertTrue(leftoverChunks().isEmpty())
    }

    @Test
    fun aFailedChunkLeavesThePartAloneAndKeepsTheBytesForRetry() = runTest {
        server.dispatcher = RangeDispatcher(content) { start, _ ->
            if (start == 2621440L) MockResponse(code = 500) else null
        }

        val outcome = withContext(Dispatchers.IO) {
            downloader.download(client, request(expected = content.size.toLong()))
        }

        assertEquals(DownloadFailure.SERVER, (outcome as DownloadOutcome.Failure).failure)
        assertFalse(partFile.exists() && partFile.length() > 0L)
        assertFalse(finalFile().exists())
        // Nothing partial is merged into the part, and a chunk file never holds
        // more than its range, so the next attempt can trust its length.
        leftoverChunkFiles().forEach { (file, length) ->
            assertTrue("${file.name} is longer than its range", file.length() <= length)
        }
    }

    @Test
    fun chunkFilesFromAKilledRunAreReusedInsteadOfFetchedAgain() = runTest {
        // 5 MiB across four workers is 1.25 MiB per chunk. Pretend a previous
        // attempt wrote the first and the last chunk before it was killed.
        val chunkBytes = content.size / 4
        val ranges = (0 until 4).map { index ->
            val start = index.toLong() * chunkBytes
            start to minOf(content.size.toLong(), start + chunkBytes) - 1L
        }
        listOf(ranges.first(), ranges.last()).forEach { (start, end) ->
            File(partFile.parentFile, partFile.name + ".$start-$end.chunk")
                .writeBytes(content.copyOfRange(start.toInt(), end.toInt() + 1))
        }
        val dispatcher = RangeDispatcher(content)
        server.dispatcher = dispatcher

        val outcome = withContext(Dispatchers.IO) {
            downloader.download(client, request(expected = content.size.toLong()))
        }

        assertArrayEquals(content, (outcome as DownloadOutcome.Success).file.readBytes())
        assertEquals(
            ranges.subList(1, 3).map { (start, end) -> "bytes=$start-$end" }.toSet(),
            dispatcher.requests.mapNotNull { it.headers["Range"] }.toSet(),
        )
        assertTrue(leftoverChunks().isEmpty())
    }

    @Test
    fun anInterruptedRunResumesFromThePartAndTheFinishedChunks() = runTest {
        writePart(content.copyOfRange(0, 512 * 1024))
        File(partFile.parentFile, partFile.name + ".524288-1703935.chunk")
            .writeBytes(content.copyOfRange(512 * 1024, 1703936))
        server.dispatcher = RangeDispatcher(content) { start, _ ->
            if (start >= 1703936L) MockResponse(code = 503) else null
        }

        val first = withContext(Dispatchers.IO) {
            downloader.download(client, request(expected = content.size.toLong()))
        }
        assertEquals(DownloadFailure.SERVER, (first as DownloadOutcome.Failure).failure)
        assertEquals(512L * 1024L, partFile.length())

        val retry = RangeDispatcher(content)
        server.dispatcher = retry
        val second = withContext(Dispatchers.IO) {
            downloader.download(client, request(expected = content.size.toLong()))
        }

        assertArrayEquals(content, (second as DownloadOutcome.Success).file.readBytes())
        // The 512 KiB part and the finished chunk are not asked for again.
        assertEquals(
            setOf(
                "bytes=1703936-2883583",
                "bytes=2883584-4063231",
                "bytes=4063232-5242879",
            ),
            retry.requests.mapNotNull { it.headers["Range"] }.toSet(),
        )
    }

    @Test
    fun aChunkThatStallsMidStreamResumesFromTheBytesOnDisk() = runTest {
        val trimmed = AtomicBoolean(false)
        val dispatcher = RangeDispatcher(content) { start, _ ->
            if (start == 0L && trimmed.compareAndSet(false, true)) {
                // The server hands over 100 KiB of this chunk and then the
                // connection goes quiet. The retry must ask for the rest
                // instead of throwing the whole file away.
                MockResponse.Builder()
                    .code(206)
                    .addHeader("Content-Range", "bytes 0-102399/${content.size}")
                    .body(Buffer().write(content, 0, 102400))
                    .build()
            } else {
                null
            }
        }
        server.dispatcher = dispatcher

        val outcome = withContext(Dispatchers.IO) {
            downloader.download(client, request(expected = content.size.toLong()))
        }

        assertArrayEquals(content, (outcome as DownloadOutcome.Success).file.readBytes())
        assertTrue(
            "resumed chunk was not requested",
            dispatcher.requests.mapNotNull { it.headers["Range"] }
                .contains("bytes=102400-1310719"),
        )
    }

    /**
     * Serves `Range` requests from [body] and records every request so a test
     * can assert which ranges were asked for. [reject] manufactures a failure
     * for one chunk, which is how a mid-transfer error is simulated.
     */
    private class RangeDispatcher(
        private val body: ByteArray,
        private val supportsRange: Boolean = true,
        private val reject: (start: Long, end: Long) -> MockResponse? = { _, _ -> null },
    ) : Dispatcher() {

        val requests = CopyOnWriteArrayList<RecordedRequest>()

        override fun dispatch(request: RecordedRequest): MockResponse {
            requests += request
            val range = request.headers["Range"]
            if (!supportsRange || range == null) {
                return MockResponse.Builder()
                    .code(200)
                    .body(Buffer().write(body))
                    .build()
            }
            val spec = range.removePrefix("bytes=")
            val start = spec.substringBefore('-').toLong()
            val end = spec.substringAfter('-').toLong()
            reject(start, end)?.let { failure -> return failure }
            val count = (end - start + 1).toInt()
            return MockResponse.Builder()
                .code(206)
                .addHeader("Content-Range", "bytes $start-$end/${body.size}")
                .body(Buffer().write(body, start.toInt(), count))
                .build()
        }
    }

    private companion object {
        const val SOURCE = "source-a"
    }
}
