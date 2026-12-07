package app.sonvra.account.google

import app.sonvra.core.data.source.SecretStore
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleTokenStoreTest {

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

    private class FakeTokenApi : GoogleTokenApi {
        val refreshCount = AtomicInteger()
        var refreshResult: TokenResult = successToken(access = "at", refresh = "rt")
        var revokeResult = true
        var revoked: String? = null

        override suspend fun exchange(code: String, codeVerifier: String): TokenResult =
            error("exchange is not used here")

        override suspend fun refresh(refreshToken: String): TokenResult {
            refreshCount.incrementAndGet()
            delay(10)
            return refreshResult
        }

        override suspend fun revoke(token: String): Boolean {
            revoked = token
            return revokeResult
        }
    }

    private val configured = GoogleOAuthConfig("123-abc.apps.googleusercontent.com")
    private val secrets = FakeSecretStore()
    private val api = FakeTokenApi()

    private fun store(config: GoogleOAuthConfig = configured) =
        GoogleTokenStore(config, api, secrets)

    @Test
    fun anUnconfiguredBuildNeverAsksGoogle() = runTest {
        secrets.put(GoogleTokenStore.REFRESH_KEY, "rt")
        val store = store(GoogleOAuthConfig(""))

        assertEquals(AccessTokenResult.NotConfigured, store.accessToken())
        assertEquals(0, api.refreshCount.get())
        assertFalse(store.granted)
        assertFalse(store.configured)
    }

    @Test
    fun withoutAGrantItAsksTheUserToSignIn() = runTest {
        assertEquals(AccessTokenResult.Reauth, store().accessToken())
        assertEquals(0, api.refreshCount.get())
    }

    @Test
    fun aRefreshStoresTheAccessTokenInMemoryAndTheRefreshTokenOnDisk() = runTest {
        secrets.put(GoogleTokenStore.REFRESH_KEY, "old-rt")

        assertEquals(AccessTokenResult.Token("at"), store().accessToken())
        assertEquals("rt", secrets.values[GoogleTokenStore.REFRESH_KEY])
        assertTrue(store().granted)
        assertEquals(1, api.refreshCount.get())
    }

    @Test
    fun aCachedTokenIsReusedWithoutAnotherRefresh() = runTest {
        secrets.put(GoogleTokenStore.REFRESH_KEY, "rt")
        val store = store()

        assertEquals(AccessTokenResult.Token("at"), store.accessToken())
        assertEquals(AccessTokenResult.Token("at"), store.accessToken())
        assertEquals(1, api.refreshCount.get())
    }

    @Test
    fun forceRefreshBypassesTheCache() = runTest {
        secrets.put(GoogleTokenStore.REFRESH_KEY, "rt")
        val store = store()

        store.accessToken()
        store.accessToken(forceRefresh = true)

        assertEquals(2, api.refreshCount.get())
    }

    @Test
    fun invalidGrantWipesTheGrantAndAsksToSignInAgain() = runTest {
        secrets.put(GoogleTokenStore.REFRESH_KEY, "rt")
        val store = store()
        api.refreshResult = TokenResult.InvalidGrant

        assertEquals(AccessTokenResult.Reauth, store.accessToken())
        assertNull(secrets.values[GoogleTokenStore.REFRESH_KEY])
        assertFalse(store.granted)
    }

    @Test
    fun invalidClientIsTreatedTheSameAsADeadGrant() = runTest {
        secrets.put(GoogleTokenStore.REFRESH_KEY, "rt")
        val store = store()
        api.refreshResult = TokenResult.InvalidClient

        assertEquals(AccessTokenResult.Reauth, store.accessToken())
        assertNull(secrets.values[GoogleTokenStore.REFRESH_KEY])
    }

    @Test
    fun aTemporaryFailureKeepsTheGrantForARetry() = runTest {
        listOf(
            TokenResult.Timeout,
            TokenResult.Network,
            TokenResult.HttpError(500),
            TokenResult.Malformed,
        ).forEach { failure ->
            val localApi = FakeTokenApi()
            val localSecrets = FakeSecretStore()
            localSecrets.put(GoogleTokenStore.REFRESH_KEY, "rt")
            localApi.refreshResult = failure
            val local = GoogleTokenStore(configured, localApi, localSecrets)

            assertEquals(failure.toString(), AccessTokenResult.Offline, local.accessToken())
            assertEquals(failure.toString(), "rt", localSecrets.values[GoogleTokenStore.REFRESH_KEY])
            assertTrue(failure.toString(), local.granted)
        }
    }

    @Test
    fun parallelCallersShareOneRefresh() = runTest {
        secrets.put(GoogleTokenStore.REFRESH_KEY, "rt")
        val store = store()

        val results = (1..8).map { async { store.accessToken() } }.awaitAll()

        assertTrue(results.all { it is AccessTokenResult.Token })
        assertEquals(1, api.refreshCount.get())
    }

    @Test
    fun signOutRevokesThenWipesTheLocalGrant() = runTest {
        secrets.put(GoogleTokenStore.REFRESH_KEY, "rt")
        val store = store()

        assertTrue(store.signOut())

        assertEquals("rt", api.revoked)
        assertNull(secrets.values[GoogleTokenStore.REFRESH_KEY])
        assertFalse(store.granted)
    }

    @Test
    fun aFailedRevokeStillWipesTheLocalGrant() = runTest {
        secrets.put(GoogleTokenStore.REFRESH_KEY, "rt")
        api.revokeResult = false

        assertFalse(store().signOut())
        assertNull(secrets.values[GoogleTokenStore.REFRESH_KEY])
    }

    @Test
    fun signingOutWithoutAGrantIsANoOp() = runTest {
        assertTrue(store().signOut())
        assertNull(api.revoked)
    }

    @Test
    fun wipeDropsBothTheCachedAndTheStoredToken() = runTest {
        secrets.put(GoogleTokenStore.REFRESH_KEY, "rt")
        val store = store()
        store.accessToken()

        store.wipe()

        assertNull(secrets.values[GoogleTokenStore.REFRESH_KEY])
        assertFalse(store.granted)
        assertEquals(AccessTokenResult.Reauth, store.accessToken())
    }
}

private fun successToken(access: String, refresh: String?) = TokenResult.Success(
    accessToken = access,
    refreshToken = refresh,
    expiresAtMs = Long.MAX_VALUE,
    scope = null,
)
