package app.sonvra.account.google

import android.net.Uri
import app.sonvra.core.data.source.SecretStore
import app.sonvra.core.domain.YouTubeAccountState
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class YouTubeAccountRepositoryTest {

    private class FakeSecretStore : SecretStore {
        val values = mutableMapOf<String, String>()
        override fun put(sourceId: String, secret: String) {
            values[sourceId] = secret
        }

        override fun get(sourceId: String): String? = values[sourceId]
        override fun remove(sourceId: String) {
            values.remove(sourceId)
        }
    }

    private lateinit var server: MockWebServer
    private lateinit var secrets: FakeSecretStore
    private lateinit var repository: YouTubeAccountRepository

    private val clientId = "123-abc.apps.googleusercontent.com"

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        secrets = FakeSecretStore()
        repository = repository(config(clientId))
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun config(id: String) = GoogleOAuthConfig(
        clientId = id,
        authorizationEndpoint = server.url("/auth").toString(),
        tokenEndpoint = server.url("/token").toString(),
        revocationEndpoint = server.url("/revoke").toString(),
    )

    private fun repository(config: GoogleOAuthConfig): YouTubeAccountRepository {
        val http = OkHttpClient.Builder()
            .readTimeout(5, TimeUnit.SECONDS)
            .build()
        val tokenApi = GoogleTokenClient(http, config)
        val tokens = GoogleTokenStore(config, tokenApi, secrets)
        val data = YouTubeDataClient(http, tokens, server.url("/youtube/v3").toString())
        return YouTubeAccountRepository(config, tokens, tokenApi, data, secrets)
    }

    private fun enqueue(code: Int, body: String = "{}") {
        server.enqueue(MockResponse.Builder().code(code).body(body).build())
    }

    private fun startSignIn(): Uri {
        val launch = repository.signInIntent()
        assertTrue(launch is GoogleSignInLaunch.Ready)
        return (launch as GoogleSignInLaunch.Ready).intent.data!!
    }

    private fun redirect(auth: Uri, query: String): String =
        auth.getQueryParameter("redirect_uri")!! + "?" + query

    private fun state(auth: Uri): String = auth.getQueryParameter("state")!!

    private val channelJson =
        """
        {"items":[{"id":"UC1","snippet":{"title":"My Channel",
        "thumbnails":{"high":{"url":"https://yt3.ggpht.com/a.jpg"}}}}]}
        """.trimIndent()

    private val tokenJson =
        """{"access_token":"at","refresh_token":"rt","expires_in":3600}"""

    @Test
    fun theAuthorizationRequestCarriesPkceAndState() {
        val auth = startSignIn()

        assertEquals("code", auth.getQueryParameter("response_type"))
        assertEquals("S256", auth.getQueryParameter("code_challenge_method"))
        assertNotNull(auth.getQueryParameter("code_challenge"))
        assertNotNull(auth.getQueryParameter("state"))
        assertNotNull(auth.getQueryParameter("nonce"))
        assertEquals(
            GoogleOAuthConfig.YOUTUBE_READONLY_SCOPE,
            auth.getQueryParameter("scope"),
        )
        assertEquals(
            "com.googleusercontent.apps.123-abc:/oauth2redirect",
            auth.getQueryParameter("redirect_uri"),
        )
    }

    @Test
    fun aFullRedirectExchangesTheCodeAndCachesTheChannel() = runTest {
        enqueue(200, tokenJson)
        enqueue(200, channelJson)
        val auth = startSignIn()

        val outcome = repository.completeAuthorization(
            redirect(auth, "code=c1&state=${state(auth)}"),
        )

        val signedIn = outcome as GoogleSignInOutcome.SignedIn
        assertEquals("My Channel", signedIn.channel.title)
        assertEquals("My Channel", (repository.state.value as YouTubeAccountState.SignedIn).channel.title)
        assertEquals("rt", secrets.values[GoogleTokenStore.REFRESH_KEY])
        assertNotNull(secrets.values["google:youtube:channel"])
    }

    @Test
    fun aStateMismatchIsRejectedAndNothingIsExchanged() = runTest {
        val auth = startSignIn()

        val outcome = repository.completeAuthorization(
            redirect(auth, "code=c1&state=not-the-state"),
        )

        assertEquals(GoogleSignInOutcome.Rejected, outcome)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun aNonceMismatchIsRejected() = runTest {
        val auth = startSignIn()

        val outcome = repository.completeAuthorization(
            redirect(auth, "code=c1&state=${state(auth)}&nonce=wrong"),
        )

        assertEquals(GoogleSignInOutcome.Rejected, outcome)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun accessDeniedIsReportedWithoutAnExchange() = runTest {
        val auth = startSignIn()

        val outcome = repository.completeAuthorization(
            redirect(auth, "error=access_denied&state=${state(auth)}"),
        )

        assertEquals(GoogleSignInOutcome.Denied, outcome)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun aRedirectWithNoPendingRequestIsRejected() = runTest {
        val auth = startSignIn()
        repository.cancelSignIn()

        val outcome = repository.completeAuthorization(
            redirect(auth, "code=c1&state=${state(auth)}"),
        )

        assertEquals(GoogleSignInOutcome.Rejected, outcome)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun anotherAppsRedirectIsRejected() = runTest {
        startSignIn()

        val outcome = repository.completeAuthorization(
            "com.evil.app:/oauth2redirect?code=c1&state=whatever",
        )

        assertEquals(GoogleSignInOutcome.Rejected, outcome)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun aDeniedGrantMovesToNeedsReauth() = runTest {
        enqueue(400, """{"error":"invalid_grant"}""")
        val auth = startSignIn()

        val outcome = repository.completeAuthorization(
            redirect(auth, "code=c1&state=${state(auth)}"),
        )

        assertTrue(outcome is GoogleSignInOutcome.Failed)
        assertEquals(YouTubeAccountState.NeedsReauth, repository.state.value)
        assertNull(secrets.values[GoogleTokenStore.REFRESH_KEY])
    }

    @Test
    fun aFailedChannelFetchStillSignsInWithAnEmptyChannel() = runTest {
        enqueue(200, tokenJson)
        enqueue(500)
        val auth = startSignIn()

        val outcome = repository.completeAuthorization(
            redirect(auth, "code=c1&state=${state(auth)}"),
        )

        val signedIn = outcome as GoogleSignInOutcome.SignedIn
        assertEquals("", signedIn.channel.title)
        assertTrue(repository.state.value is YouTubeAccountState.SignedIn)
    }

    @Test
    fun refreshChannelWithoutAGrantIsSignedOut() = runTest {
        assertEquals(YouTubeAccountState.SignedOut, repository.refreshChannel())
        assertEquals(0, server.requestCount)
    }

    @Test
    fun refreshChannelWithoutAClientIdIsNotConfigured() = runTest {
        val blank = config("")
        val tokenApi = GoogleTokenClient(OkHttpClient(), blank)
        val tokens = GoogleTokenStore(blank, tokenApi, secrets)
        val unconfigured = YouTubeAccountRepository(
            blank,
            tokens,
            tokenApi,
            YouTubeDataClient(OkHttpClient(), tokens, server.url("/youtube/v3").toString()),
            secrets,
        )

        assertEquals(YouTubeAccountState.NotConfigured, unconfigured.state.value)
        assertEquals(YouTubeAccountState.NotConfigured, unconfigured.refreshChannel())
    }

    @Test
    fun signInIntentIsUnavailableWithoutAClientId() {
        val unconfigured = repository(config(""))
        assertEquals(GoogleSignInLaunch.NotConfigured, unconfigured.signInIntent())
    }

    @Test
    fun signOutWipesTheGrantAndNotifiesListeners() = runTest {
        enqueue(200, tokenJson)
        enqueue(200, channelJson)
        enqueue(200)
        val auth = startSignIn()
        repository.completeAuthorization(redirect(auth, "code=c1&state=${state(auth)}"))

        var notified = false
        val collector = launch(start = CoroutineStart.UNDISPATCHED) {
            repository.signOuts.first()
            notified = true
        }
        repository.signOut()
        advanceUntilIdle()

        assertTrue(notified)
        collector.cancel()
        assertEquals(YouTubeAccountState.SignedOut, repository.state.value)
        assertNull(secrets.values[GoogleTokenStore.REFRESH_KEY])
        assertNull(secrets.values["google:youtube:channel"])
    }

    @Test
    fun theGrantSurvivesANewRepositoryInstance() = runTest {
        enqueue(200, tokenJson)
        enqueue(200, channelJson)
        val auth = startSignIn()
        repository.completeAuthorization(redirect(auth, "code=c1&state=${state(auth)}"))

        val reopened = repository(config(clientId))

        val state = reopened.state.value
        assertTrue(state is YouTubeAccountState.SignedIn)
        assertEquals("My Channel", (state as YouTubeAccountState.SignedIn).channel.title)
    }
}
