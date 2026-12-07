package app.sonvra.account.google

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class GoogleTokenClientTest {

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

    private fun config() = GoogleOAuthConfig(
        clientId = "123-abc.apps.googleusercontent.com",
        authorizationEndpoint = server.url("/auth").toString(),
        tokenEndpoint = server.url("/token").toString(),
        revocationEndpoint = server.url("/revoke").toString(),
    )

    private fun client(readTimeoutMs: Long = 5_000L): GoogleTokenClient = GoogleTokenClient(
        client = OkHttpClient.Builder()
            .readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
            .build(),
        config = config(),
        clock = { 1_000_000L },
    )

    private fun enqueue(code: Int, body: String = "{}") {
        server.enqueue(MockResponse.Builder().code(code).body(body).build())
    }

    @Test
    fun exchangeSendsPkceAndNoClientSecret() = runTest {
        enqueue(200, """{"access_token":"at","refresh_token":"rt","expires_in":3600}""")

        client().exchange("the-code", "the-verifier")

        val recorded = server.takeRequest()
        val form = recorded.body!!.utf8()
        assertEquals("POST", recorded.method)
        assertEquals("/token", recorded.url.encodedPath)
        assertTrue(form, form.contains("grant_type=authorization_code"))
        assertTrue(form, form.contains("code=the-code"))
        assertTrue(form, form.contains("code_verifier=the-verifier"))
        assertTrue(form, form.contains("client_id=123-abc.apps.googleusercontent.com"))
        assertTrue(form, form.contains("redirect_uri="))
        assertFalse(form, form.contains("client_secret"))
    }

    @Test
    fun exchangeParsesTheTokensAndTheExpiry() = runTest {
        enqueue(
            200,
            """{"access_token":"at","refresh_token":"rt","expires_in":3600,"scope":"s"}""",
        )

        val result = client().exchange("c", "v")

        val success = result as TokenResult.Success
        assertEquals("at", success.accessToken)
        assertEquals("rt", success.refreshToken)
        assertEquals(1_000_000L + 3_600_000L, success.expiresAtMs)
        assertEquals("s", success.scope)
    }

    @Test
    fun aMissingExpiryFallsBackToOneHour() = runTest {
        enqueue(200, """{"access_token":"at"}""")

        val success = client().exchange("c", "v") as TokenResult.Success

        assertEquals(1_000_000L + 3_600_000L, success.expiresAtMs)
        assertNull(success.refreshToken)
    }

    @Test
    fun refreshSendsTheRefreshGrantAndKeepsTheTokenWhenOmitted() = runTest {
        enqueue(200, """{"access_token":"new-at","expires_in":3600}""")

        val result = client().refresh("the-refresh")

        val success = result as TokenResult.Success
        assertEquals("new-at", success.accessToken)
        assertEquals("the-refresh", success.refreshToken)

        val form = server.takeRequest().body!!.utf8()
        assertTrue(form, form.contains("grant_type=refresh_token"))
        assertTrue(form, form.contains("refresh_token=the-refresh"))
        assertFalse(form, form.contains("redirect_uri"))
    }

    @Test
    fun invalidGrantIsReportedAsASpecificResult() = runTest {
        enqueue(400, """{"error":"invalid_grant"}""")
        assertEquals(TokenResult.InvalidGrant, client().refresh("rt"))
    }

    @Test
    fun invalidClientIsReportedAsASpecificResult() = runTest {
        enqueue(400, """{"error":"invalid_client"}""")
        assertEquals(TokenResult.InvalidClient, client().refresh("rt"))
    }

    @Test
    fun anUnauthorizedStatusIsTreatedAsABadClient() = runTest {
        enqueue(401, """{"error":"nope"}""")
        assertEquals(TokenResult.InvalidClient, client().refresh("rt"))
    }

    @Test
    fun anotherClientErrorKeepsItsStatus() = runTest {
        enqueue(400, """{"error":"invalid_request"}""")
        assertEquals(TokenResult.HttpError(400), client().refresh("rt"))
    }

    @Test
    fun aServerErrorKeepsItsStatus() = runTest {
        enqueue(503, "unavailable")
        assertEquals(TokenResult.HttpError(503), client().refresh("rt"))
    }

    @Test
    fun aBodyThatIsNotJsonIsMalformed() = runTest {
        enqueue(200, "<html>nope</html>")
        assertEquals(TokenResult.Malformed, client().refresh("rt"))
    }

    @Test
    fun aSuccessfulBodyWithoutAnAccessTokenIsMalformed() = runTest {
        enqueue(200, """{"refresh_token":"rt"}""")
        assertEquals(TokenResult.Malformed, client().refresh("rt"))
    }

    @Test
    fun aSlowAnswerIsATimeout() = runTest {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .body("""{"access_token":"at"}""")
                .headersDelay(2, TimeUnit.SECONDS)
                .build(),
        )
        assertEquals(TokenResult.Timeout, client(readTimeoutMs = 250L).refresh("rt"))
    }

    @Test
    fun anUnreachableServerIsANetworkFailure() = runTest {
        val dead = MockWebServer()
        dead.start()
        val url = dead.url("/token").toString()
        dead.close()

        val api = GoogleTokenClient(
            client = OkHttpClient.Builder().readTimeout(500, TimeUnit.MILLISECONDS).build(),
            config = GoogleOAuthConfig(
                clientId = "123.apps.googleusercontent.com",
                tokenEndpoint = url,
            ),
        )

        assertEquals(TokenResult.Network, api.refresh("rt"))
    }

    @Test
    fun revokePostsTheTokenAndReportsSuccess() = runTest {
        enqueue(200)

        assertTrue(client().revoke("the-refresh"))

        val recorded = server.takeRequest()
        assertEquals("/revoke", recorded.url.encodedPath)
        val form = recorded.body!!.utf8()
        assertTrue(form, form.contains("token=the-refresh"))
    }

    @Test
    fun aFailedRevokeIsReportedButDoesNotThrow() = runTest {
        enqueue(500)
        assertFalse(client().revoke("the-refresh"))
    }
}
