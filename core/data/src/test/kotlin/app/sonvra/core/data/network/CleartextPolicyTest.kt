package app.sonvra.core.data.network

import app.sonvra.core.data.quality.QualityPolicy
import app.sonvra.core.domain.QualityLevel
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class CleartextPolicyTest {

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

    @Test
    fun defaultsToDeny() {
        val policy = CleartextPolicy()
        assertFalse(policy.isAllowed(null, "music.example.com"))
        assertFalse(policy.isAllowed("source-a", "music.example.com"))
    }

    @Test
    fun allowsOnlyTheOptedInSourceAndItsOwnHost() {
        val policy = CleartextPolicy()
        policy.update(mapOf("source-a" to setOf("music.example.com")))
        assertTrue(policy.isAllowed("source-a", "music.example.com"))
        assertFalse(policy.isAllowed("source-b", "music.example.com"))
        assertFalse(policy.isAllowed("source-a", "other.example.com"))
        assertFalse(policy.isAllowed(null, "music.example.com"))
    }

    @Test
    fun gateAlwaysPermitsHttps() {
        val policy = CleartextPolicy()
        CleartextGate.requirePermitted(
            url = "https://music.example.com".toHttpUrl(),
            tag = null,
            policy = policy,
        )
    }

    @Test
    fun gateRejectsPlainHttpForUntaggedRequests() {
        val policy = CleartextPolicy()
        try {
            CleartextGate.requirePermitted(
                url = "http://music.example.com".toHttpUrl(),
                tag = null,
                policy = policy,
            )
            fail("Expected IOException")
        } catch (_: IOException) {
            // expected
        }
    }

    @Test
    fun baseClientCarriesTheGateOnBothChains() {
        val http = SourceHttp(CleartextPolicy())
        assertTrue(http.base.interceptors.any { it is CleartextInterceptor })
        assertTrue(http.base.networkInterceptors.any { it is CleartextInterceptor })
    }

    @Test
    fun allowedSourceCanReachItsHttpHost() = runTest {
        withContext(Dispatchers.IO) {
        server.enqueue(MockResponse(code = 200, body = "ok"))
        val policy = CleartextPolicy()
        policy.update(mapOf("source-a" to setOf(server.hostName)))
        val client = SourceHttp(policy).base
        val request = Request.Builder()
            .url(server.url("/ping"))
            .tag(SourceTag::class.java, SourceTag("source-a"))
            .build()
        client.newCall(request).execute().use { response ->
            assertEquals(200, response.code)
        }
        }
    }

    @Test
    fun redirectToAHostTheSourceDidNotOptIntoIsBlocked() = runTest {
        withContext(Dispatchers.IO) {
        // Same machine, different host name: the tag survives the redirect but
        // the destination host is not in the allow-list.
        server.enqueue(
            MockResponse.Builder()
                .code(302)
                .addHeader("Location", "http://127.0.0.1:${server.port}/next")
                .build(),
        )
        val policy = CleartextPolicy()
        policy.update(mapOf("source-a" to setOf(server.hostName)))
        val client = SourceHttp(policy).base
        val request = Request.Builder()
            .url(server.url("/start"))
            .tag(SourceTag::class.java, SourceTag("source-a"))
            .build()
        try {
            client.newCall(request).execute().close()
            fail("Expected the redirect target to be rejected")
        } catch (_: IOException) {
            // expected
        }
        }
    }

    @Test
    fun untaggedClientCannotUseCleartextEvenWhenASourceIsAllowed() = runTest {
        withContext(Dispatchers.IO) {
        server.enqueue(MockResponse(code = 200, body = "ok"))
        val policy = CleartextPolicy()
        policy.update(mapOf("source-a" to setOf(server.hostName)))
        val client = SourceHttp(policy).base
        try {
            client.newCall(Request.Builder().url(server.url("/lyrics")).build())
                .execute()
                .close()
            fail("Expected cleartext to be denied")
        } catch (_: IOException) {
            // expected
        }
        }
    }

    @Test
    fun playbackClientUsesHostGateBecauseMedia3DropsTheSourceTag() = runTest {
        withContext(Dispatchers.IO) {
            server.enqueue(MockResponse(code = 200, body = "ok"))
            val policy = CleartextPolicy()
            policy.update(mapOf("source-a" to setOf(server.hostName)))
            val client = SourceHttp(policy).playback
            client.newCall(Request.Builder().url(server.url("/stream")).build())
                .execute()
                .use { assertEquals(200, it.code) }

            server.enqueue(MockResponse(code = 200, body = "ok"))
            try {
                client.newCall(Request.Builder().url("http://other.example.com/stream".toHttpUrl()).build())
                    .execute()
                    .close()
                fail("Expected an unconfigured host to be rejected")
            } catch (_: IOException) {
                // expected
            }
        }
    }

    @Test
    fun meteredConnectionSelectsTheMobilePreference() {
        assertEquals(
            QualityLevel.MEDIUM,
            QualityPolicy.choose(
                metered = true,
                wifi = QualityLevel.LOSSLESS,
                mobile = QualityLevel.MEDIUM,
            ),
        )
        assertEquals(
            QualityLevel.LOSSLESS,
            QualityPolicy.choose(
                metered = false,
                wifi = QualityLevel.LOSSLESS,
                mobile = QualityLevel.MEDIUM,
            ),
        )
    }
}
