package app.sonvra.core.data.download

import app.sonvra.core.data.network.CleartextPolicy
import app.sonvra.core.data.network.SourceHttp
import app.sonvra.core.domain.DownloadFailure
import java.io.File
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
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
 * The resumable downloader against a real HTTP server on loopback. Every test
 * that involves a `.part` file starts from bytes already on disk, because that
 * is the state a resumed download actually wakes up in.
 */
class ResumableDownloaderTest {

    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var server: MockWebServer
    private lateinit var client: okhttp3.OkHttpClient
    private lateinit var partFile: File
    private val downloader = ResumableDownloader()

    private val content = ByteArray(1_000) { index -> (index % 251).toByte() }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val policy = CleartextPolicy()
        policy.update(mapOf(SOURCE to setOf(server.hostName)))
        client = SourceHttp(policy).base
        partFile = File(folder.newFolder("downloads"), "track.flac.part")
    }

    @After
    fun tearDown() {
        if (::server.isInitialized) server.close()
    }

    private fun request(
        url: String = server.url("/stream?sig=secret-token").toString(),
        expected: Long? = null,
    ) = DownloadRequest(
        sourceId = SOURCE,
        url = url,
        partFile = partFile,
        expectedBytes = expected,
    )

    private fun bytesResponse(
        body: ByteArray,
        code: Int = 200,
        headers: Map<String, String> = emptyMap(),
    ): MockResponse = MockResponse.Builder()
        .code(code)
        .body(Buffer().write(body))
        .apply { headers.forEach { (name, value) -> addHeader(name, value) } }
        .build()

    private fun writePart(bytes: ByteArray) {
        partFile.parentFile?.mkdirs()
        partFile.writeBytes(bytes)
    }

    private fun finalFile() = File(partFile.parentFile, partFile.name.removeSuffix(".part"))

    @Test
    fun freshDownloadFinalizesThePartFile() = runTest {
        server.enqueue(bytesResponse(content))
        val progress = mutableListOf<Pair<Long, Long>>()

        val outcome = withContext(Dispatchers.IO) {
            downloader.download(client, request(), onProgress = { done, total ->
                progress += done to total
            })
        }

        val success = outcome as DownloadOutcome.Success
        assertArrayEquals(content, success.file.readBytes())
        assertEquals(1_000L, success.bytes)
        assertFalse(partFile.exists())
        assertTrue(success.file.name.endsWith(".flac"))
        assertTrue(progress.isNotEmpty())
        assertEquals(1_000L to 1_000L, progress.last())
        val recorded = server.takeRequest()
        assertEquals(null, recorded.headers["Range"])
    }

    @Test
    fun resumeAsksForTheRemainingRangeAndAppends() = runTest {
        writePart(content.copyOfRange(0, 400))
        server.enqueue(
            bytesResponse(
                body = content.copyOfRange(400, 1_000),
                code = 206,
                headers = mapOf("Content-Range" to "bytes 400-999/1000"),
            ),
        )

        val outcome = withContext(Dispatchers.IO) { downloader.download(client, request()) }

        assertArrayEquals(content, (outcome as DownloadOutcome.Success).file.readBytes())
        assertEquals("bytes=400-", server.takeRequest().headers["Range"])
        assertFalse(partFile.exists())
    }

    @Test
    fun aServerThatIgnoresTheRangeIsDownloadedFromZero() = runTest {
        writePart(content.copyOfRange(0, 400))
        server.enqueue(bytesResponse(content))

        val outcome = withContext(Dispatchers.IO) { downloader.download(client, request()) }

        assertArrayEquals(content, (outcome as DownloadOutcome.Success).file.readBytes())
        assertEquals("bytes=400-", server.takeRequest().headers["Range"])
        assertEquals(content.size.toLong(), finalFile().length())
    }

    @Test
    fun aPartThatIsAlreadyCompleteIsFinalizedWithoutAReguest() = runTest {
        writePart(content)

        val outcome = withContext(Dispatchers.IO) {
            downloader.download(client, request(expected = content.size.toLong()))
        }

        assertTrue(outcome is DownloadOutcome.Success)
        assertArrayEquals(content, finalFile().readBytes())
        assertEquals(0, server.requestCount)
    }

    @Test
    fun rangeNotSatisfiableWithACompletePartIsSuccess() = runTest {
        writePart(content)
        server.enqueue(
            MockResponse.Builder()
                .code(416)
                .addHeader("Content-Range", "bytes */1000")
                .build(),
        )

        val outcome = withContext(Dispatchers.IO) { downloader.download(client, request()) }

        assertTrue(outcome is DownloadOutcome.Success)
        assertEquals(1_000L, (outcome as DownloadOutcome.Success).bytes)
    }

    @Test
    fun rangeNotSatisfiableRestartsOnceWhenThePartIsTooShort() = runTest {
        writePart(content.copyOfRange(0, 300))
        server.enqueue(
            MockResponse.Builder()
                .code(416)
                .addHeader("Content-Range", "bytes */1000")
                .build(),
        )
        server.enqueue(bytesResponse(content))

        val outcome = withContext(Dispatchers.IO) { downloader.download(client, request()) }

        assertArrayEquals(content, (outcome as DownloadOutcome.Success).file.readBytes())
        val first = server.takeRequest()
        val second = server.takeRequest()
        assertEquals("bytes=300-", first.headers["Range"])
        assertEquals(null, second.headers["Range"])
    }

    @Test
    fun aShortStreamKeepsThePartSoTheNextRunResumes() = runTest {
        server.enqueue(
            bytesResponse(
                body = content.copyOfRange(0, 400),
                code = 206,
                headers = mapOf("Content-Range" to "bytes 0-399/1000"),
            ),
        )

        val outcome = withContext(Dispatchers.IO) { downloader.download(client, request()) }

        val failure = outcome as DownloadOutcome.Failure
        assertEquals(DownloadFailure.NETWORK, failure.failure)
        assertEquals(400L, failure.bytesDone)
        assertTrue(partFile.exists())
        assertEquals(400L, partFile.length())
        assertFalse(finalFile().exists())

        server.enqueue(
            bytesResponse(
                body = content.copyOfRange(400, 1_000),
                code = 206,
                headers = mapOf("Content-Range" to "bytes 400-999/1000"),
            ),
        )
        val resumed = withContext(Dispatchers.IO) { downloader.download(client, request()) }
        assertArrayEquals(content, (resumed as DownloadOutcome.Success).file.readBytes())
    }

    @Test
    fun anExpiredUrlIsResolvedAgainAndTheStreamRestarts() = runTest {
        writePart(content.copyOfRange(0, 400))
        server.enqueue(MockResponse(code = 403))
        server.enqueue(bytesResponse(content))

        val outcome = withContext(Dispatchers.IO) {
            downloader.download(
                client = client,
                request = request(),
                refresh = { request(url = server.url("/fresh?sig=new-token").toString()) },
            )
        }

        assertArrayEquals(content, (outcome as DownloadOutcome.Success).file.readBytes())
        val first = server.takeRequest()
        val second = server.takeRequest()
        assertEquals("bytes=400-", first.headers["Range"])
        assertEquals(null, second.headers["Range"])
        assertEquals("/fresh?sig=new-token", second.url.encodedPath + "?" + second.url.encodedQuery)
    }

    @Test
    fun aUrlThatCannotBeRefreshedFailsAsUnauthorized() = runTest {
        writePart(content.copyOfRange(0, 400))
        server.enqueue(MockResponse(code = 401))

        val outcome = withContext(Dispatchers.IO) {
            downloader.download(client, request(), refresh = { null })
        }

        val failure = outcome as DownloadOutcome.Failure
        assertEquals(DownloadFailure.UNAUTHORIZED, failure.failure)
        assertEquals(400L, failure.bytesDone)
        assertTrue(partFile.exists())
    }

    @Test
    fun aRefreshThatKeepsTheSameUrlKeepsTheBytes() = runTest {
        writePart(content.copyOfRange(0, 400))
        server.enqueue(MockResponse(code = 403))
        server.enqueue(
            bytesResponse(
                body = content.copyOfRange(400, 1_000),
                code = 206,
                headers = mapOf("Content-Range" to "bytes 400-999/1000"),
            ),
        )

        val outcome = withContext(Dispatchers.IO) {
            downloader.download(client, request(), refresh = { request() })
        }

        assertArrayEquals(content, (outcome as DownloadOutcome.Success).file.readBytes())
        assertEquals("bytes=400-", server.takeRequest().headers["Range"])
        assertEquals("bytes=400-", server.takeRequest().headers["Range"])
    }

    @Test
    fun cleartextRedirectTargetsAreBlocked() = runTest {
        server.enqueue(
            MockResponse.Builder()
                .code(302)
                .addHeader("Location", "http://127.0.0.1:${server.port}/elsewhere?sig=secret-token")
                .build(),
        )

        val outcome = withContext(Dispatchers.IO) { downloader.download(client, request()) }

        val failure = outcome as DownloadOutcome.Failure
        assertEquals(DownloadFailure.BLOCKED, failure.failure)
        assertFalse(failure.detail.orEmpty().contains("http"))
        assertFalse(failure.detail.orEmpty().contains("sig="))
        assertFalse(failure.detail.orEmpty().contains("secret-token"))
    }

    @Test
    fun httpStatusesMapToUserFacingFailures() = runTest {
        server.enqueue(MockResponse(code = 404))
        assertEquals(
            DownloadFailure.NOT_FOUND,
            (withContext(Dispatchers.IO) { downloader.download(client, request()) } as DownloadOutcome.Failure).failure,
        )

        server.enqueue(MockResponse(code = 503))
        assertEquals(
            DownloadFailure.SERVER,
            (withContext(Dispatchers.IO) { downloader.download(client, request()) } as DownloadOutcome.Failure).failure,
        )
    }

    @Test
    fun anEmptyBodyIsAnIntegrityFailureAndLeavesNothingBehind() = runTest {
        server.enqueue(MockResponse(code = 200, body = ""))

        val outcome = withContext(Dispatchers.IO) { downloader.download(client, request()) }

        assertEquals(
            DownloadFailure.INTEGRITY,
            (outcome as DownloadOutcome.Failure).failure,
        )
        assertFalse(partFile.exists())
        assertFalse(finalFile().exists())
    }

    @Test
    fun anExpectedSizeLargerThanThePartTruncatesAndRestarts() = runTest {
        writePart(Random(1).nextBytes(5_000))
        server.enqueue(bytesResponse(content))

        val outcome = withContext(Dispatchers.IO) {
            downloader.download(client, request(expected = 1_000L))
        }

        assertArrayEquals(content, (outcome as DownloadOutcome.Success).file.readBytes())
        assertEquals(null, server.takeRequest().headers["Range"])
    }

    @Test
    fun progressReportsTheResumePointBeforeTheFirstByte() = runTest {
        writePart(content.copyOfRange(0, 400))
        server.enqueue(
            bytesResponse(
                body = content.copyOfRange(400, 1_000),
                code = 206,
                headers = mapOf("Content-Range" to "bytes 400-999/1000"),
            ),
        )
        val progress = mutableListOf<Pair<Long, Long>>()

        withContext(Dispatchers.IO) {
            downloader.download(client, request(), onProgress = { done, total ->
                progress += done to total
            })
        }

        assertEquals(400L to 1_000L, progress.first())
        assertEquals(1_000L to 1_000L, progress.last())
    }

    private companion object {
        const val SOURCE = "source-a"
    }
}
