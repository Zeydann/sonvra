package app.sonvra.source.subsonic

import app.sonvra.core.domain.SourceError
import app.sonvra.core.domain.SourceResult
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SubsonicClientTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun client(timeoutMs: Long = 5_000L): SubsonicClient = SubsonicClient(
        baseUrl = server.url("/").toString(),
        username = "me",
        password = "hunter2",
        client = OkHttpClient.Builder()
            .callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .build(),
        sourceId = "source-a",
    )

    private fun enqueue(code: Int, body: String = "") {
        server.enqueue(MockResponse.Builder().code(code).body(body).build())
    }

    @Test
    fun parsesOkResponse() = runTest {
        enqueue(
            200,
            """{"subsonic-response":{"status":"ok","version":"1.16.1","openSubsonic":true}}""",
        )

        val result = client().call("ping")

        val response = (result as SourceResult.Success).value
        assertEquals("ok", response.status)
        assertEquals(true, response.openSubsonic)
    }

    @Test
    fun sendsJsonAndAFreshTokenAndSaltPerRequest() = runTest {
        enqueue(200, """{"subsonic-response":{"status":"ok"}}""")
        enqueue(200, """{"subsonic-response":{"status":"ok"}}""")
        val client = client()

        client.call("ping")
        val first = server.takeRequest()
        client.call("ping")
        val second = server.takeRequest()

        assertEquals("json", first.url.queryParameter("f"))
        assertEquals("1.16.1", first.url.queryParameter("v"))
        assertEquals("Sonvra", first.url.queryParameter("c"))
        assertEquals(24, first.url.queryParameter("s")?.length)
        assertNotEquals(
            first.url.queryParameter("s"),
            second.url.queryParameter("s"),
        )
        assertNotEquals(
            first.url.queryParameter("t"),
            second.url.queryParameter("t"),
        )
        assertTrue(!first.url.toString().contains("hunter2"))
    }

    @Test
    fun mapsHttp401ToUnauthorized() = runTest {
        enqueue(401)
        val result = client().call("ping")
        assertTrue((result as SourceResult.Failed).error is SourceError.Unauthorized)
    }

    @Test
    fun mapsHttp404ToMissing() = runTest {
        enqueue(404)
        val result = client().call("ping")
        assertTrue(result is SourceResult.Missing)
    }

    @Test
    fun mapsHttp500ToServerError() = runTest {
        enqueue(500)
        val result = client().call("ping")
        val error = (result as SourceResult.Failed).error
        assertTrue(error is SourceError.Server)
        assertEquals(500, (error as SourceError.Server).code)
    }

    @Test
    fun mapsSubsonicAuthErrorCode() = runTest {
        enqueue(
            200,
            """{"subsonic-response":{"status":"failed","error":{"code":40,"message":"Wrong credentials"}}}""",
        )
        val result = client().call("ping")
        assertTrue((result as SourceResult.Failed).error is SourceError.Unauthorized)
    }

    @Test
    fun mapsSubsonicNotFoundCode() = runTest {
        enqueue(
            200,
            """{"subsonic-response":{"status":"failed","error":{"code":70,"message":"Not found"}}}""",
        )
        val result = client().call("ping")
        assertTrue(result is SourceResult.Missing)
    }

    @Test
    fun malformedJsonIsReportedNotThrown() = runTest {
        enqueue(200, "<html>definitely not json</html>")
        val result = client().call("ping")
        assertTrue((result as SourceResult.Failed).error is SourceError.MalformedResponse)
    }

    @Test
    fun missingEnvelopeIsReportedAsMalformed() = runTest {
        enqueue(200, """{"somethingElse":{}}""")
        val result = client().call("ping")
        assertTrue((result as SourceResult.Failed).error is SourceError.MalformedResponse)
    }

    @Test
    fun slowServerBecomesTimeout() = runTest {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .body("""{"subsonic-response":{"status":"ok"}}""")
                .headersDelay(2, TimeUnit.SECONDS)
                .build(),
        )
        val result = client(timeoutMs = 250L).call("ping")
        assertTrue((result as SourceResult.Failed).error is SourceError.Timeout)
    }
}
