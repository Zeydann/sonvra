package app.sonvra.innertube

import app.sonvra.account.google.YouTubeWebAuth
import app.sonvra.account.google.YouTubeWebSessionStore
import app.sonvra.core.data.home.HomeCacheDao
import app.sonvra.core.data.home.HomeCacheEntity
import app.sonvra.core.data.source.SecretStore
import app.sonvra.core.domain.YouTubeWebSessionState
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeWebSessionManagerTest {

    private val validJar =
        "SID=sid-synth; HSID=hsid-synth; SSID=ssid-synth; APISID=apisid-synth; SAPISID=sapisid-synth"

    private val validAccountMenuJson = """
        {
          "responseContext": {
            "mainAppWebResponseContext": { "loggedOut": false }
          },
          "actions": [
            {
              "openPopupAction": {
                "popup": {
                  "multiPageMenuRenderer": {
                    "header": {
                      "activeAccountHeaderRenderer": {
                        "accountName": { "runs": [{ "text": "Demo Listener" }] }
                      }
                    }
                  }
                }
              }
            }
          ]
        }
    """.trimIndent()

    @Test
    fun validSessionCapturesAccountNameMergesRotatedCookiesAndRespectsTtl() = runTest {
        val server = MockWebServer()
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Set-Cookie", "__Secure-1PSIDTS=rotated-token-1; Path=/; Secure")
                .body(validAccountMenuJson)
                .build(),
        )
        server.start()
        try {
            var nowMs = 10_000L
            val secrets = InMemorySecretStore()
            val store = YouTubeWebSessionStore(secrets).apply { save(validJar) }
            val cache = FakeHomeCacheDao()
            val client = testClient(server)
            val manager = YouTubeWebSessionManager(store, client, cache) { nowMs }

            val first = manager.validate()
            assertEquals(YouTubeWebSessionState.SignedIn("Demo Listener"), first)
            assertEquals(1, server.requestCount)
            assertEquals(
                "rotated-token-1",
                YouTubeWebAuth.parseCookies(store.cookieHeader())["__Secure-1PSIDTS"],
            )

            // Within TTL: no extra network call is made.
            nowMs += 60_000L
            val cached = manager.validate()
            assertEquals(YouTubeWebSessionState.SignedIn("Demo Listener"), cached)
            assertEquals(1, server.requestCount)
        } finally {
            server.close()
        }
    }

    @Test
    fun expiredSessionTransitionsToNeedsReauthClearsAuthCacheAndDoesNotLoop() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse.Builder().code(401).body("{}").build())
        server.start()
        try {
            val store = YouTubeWebSessionStore(InMemorySecretStore()).apply { save(validJar) }
            val cache = FakeHomeCacheDao().apply {
                seed(authRow("auth:0"), publicRow("discovery:0"))
            }
            val manager = YouTubeWebSessionManager(store, testClient(server), cache) { 50_000L }

            val expired = manager.validate()
            assertEquals(YouTubeWebSessionState.NeedsReauth, expired)
            assertEquals(1, server.requestCount)
            assertTrue(cache.allByAuthenticated(true).isEmpty())
            assertEquals(1, cache.allByAuthenticated(false).size)

            // Subsequent non-forced validate does not retry loop.
            val again = manager.validate(force = false)
            assertEquals(YouTubeWebSessionState.NeedsReauth, again)
            assertEquals(1, server.requestCount)
        } finally {
            server.close()
        }
    }

    @Test
    fun rotatedCookieClearingSapisidInvalidatesSession() = runTest {
        val server = MockWebServer()
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Set-Cookie", "SAPISID=; Max-Age=0; Path=/")
                .body(validAccountMenuJson)
                .build(),
        )
        server.start()
        try {
            val store = YouTubeWebSessionStore(InMemorySecretStore()).apply { save(validJar) }
            val cache = FakeHomeCacheDao().apply { seed(authRow("auth:0")) }
            val manager = YouTubeWebSessionManager(store, testClient(server), cache) { 50_000L }

            val state = manager.validate()
            assertEquals(YouTubeWebSessionState.NeedsReauth, state)
            assertTrue(cache.allByAuthenticated(true).isEmpty())
        } finally {
            server.close()
        }
    }

    @Test
    fun invalidJarReturnsSignedOutWithoutTouchingNetwork() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val store = YouTubeWebSessionStore(InMemorySecretStore()).apply { save("SID=only") }
            val cache = FakeHomeCacheDao().apply { seed(authRow("auth:0")) }
            val manager = YouTubeWebSessionManager(store, testClient(server), cache) { 50_000L }

            val state = manager.validate()
            assertEquals(YouTubeWebSessionState.SignedOut, state)
            assertEquals(0, server.requestCount)
            assertTrue(cache.allByAuthenticated(true).isEmpty())
        } finally {
            server.close()
        }
    }

    @Test
    fun signOutClearsSecretsAndAuthenticatedCacheOnly() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val store = YouTubeWebSessionStore(InMemorySecretStore()).apply {
                save(validJar)
                saveAccountName("Demo Listener")
            }
            val cache = FakeHomeCacheDao().apply {
                seed(authRow("auth:0"), publicRow("discovery:0"))
            }
            val manager = YouTubeWebSessionManager(store, testClient(server), cache) { 50_000L }

            manager.signOut()
            assertEquals(YouTubeWebSessionState.SignedOut, manager.state.value)
            assertFalse(store.isSignedIn())
            assertNull(store.cookieHeader())
            assertNull(store.accountName())
            assertTrue(cache.allByAuthenticated(true).isEmpty())
            assertEquals(1, cache.allByAuthenticated(false).size)
        } finally {
            server.close()
        }
    }

    private fun testClient(server: MockWebServer) = InnerTubeClient(
        client = OkHttpClient(),
        baseUrl = server.url("/").toString(),
        enforceProductionHost = false,
        localeProvider = { Locale.US },
        clockSeconds = { 1_700_000_000L },
    )

    private fun authRow(id: String) = HomeCacheEntity(
        id = id,
        type = "AUTHENTICATED_HOME",
        artistName = null,
        payloadJson = "{}",
        fetchedAtMs = 1_000L,
        position = 0,
        authenticated = true,
    )

    private fun publicRow(id: String) = HomeCacheEntity(
        id = id,
        type = "PUBLIC_DISCOVERY",
        artistName = null,
        payloadJson = "{}",
        fetchedAtMs = 1_000L,
        position = 200,
        authenticated = false,
    )

    private class InMemorySecretStore : SecretStore {
        private val map = mutableMapOf<String, String>()
        override fun put(sourceId: String, secret: String) {
            map[sourceId] = secret
        }
        override fun get(sourceId: String): String? = map[sourceId]
        override fun remove(sourceId: String) {
            map.remove(sourceId)
        }
    }

    private class FakeHomeCacheDao : HomeCacheDao {
        private val rows = MutableStateFlow<List<HomeCacheEntity>>(emptyList())

        fun seed(vararg entities: HomeCacheEntity) {
            rows.value = entities.toList()
        }

        override fun observeAll(): Flow<List<HomeCacheEntity>> = rows
        override fun observeByAuthenticated(authenticated: Boolean): Flow<List<HomeCacheEntity>> =
            rows.map { list -> list.filter { it.authenticated == authenticated } }
        override suspend fun all(): List<HomeCacheEntity> = rows.value
        override suspend fun allByAuthenticated(authenticated: Boolean): List<HomeCacheEntity> =
            rows.value.filter { it.authenticated == authenticated }
        override suspend fun upsertAll(rows: List<HomeCacheEntity>) {
            val merged = this.rows.value.associateBy { it.id }.toMutableMap()
            rows.forEach { merged[it.id] = it }
            this.rows.value = merged.values.toList()
        }
        override suspend fun clear() {
            rows.value = emptyList()
        }
        override suspend fun deleteByAuthenticated(authenticated: Boolean) {
            rows.value = rows.value.filterNot { it.authenticated == authenticated }
        }
        override suspend fun deleteByType(type: String) {
            rows.value = rows.value.filterNot { it.type == type }
        }
        override suspend fun deleteByTypeAndAuthenticated(type: String, authenticated: Boolean) {
            rows.value = rows.value.filterNot { it.type == type && it.authenticated == authenticated }
        }
        override suspend fun newestAtMs(): Long? = rows.value.maxOfOrNull { it.fetchedAtMs }
        override suspend fun newestAtMs(authenticated: Boolean): Long? =
            rows.value.filter { it.authenticated == authenticated }.maxOfOrNull { it.fetchedAtMs }
    }
}
