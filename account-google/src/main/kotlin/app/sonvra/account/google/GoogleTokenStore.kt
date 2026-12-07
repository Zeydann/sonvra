package app.sonvra.account.google

import app.sonvra.core.data.source.SecretStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What a caller gets when it asks for an access token. */
sealed interface AccessTokenResult {
    data class Token(val value: String) : AccessTokenResult

    /** The refresh token was rejected; the user has to grant access again. */
    data object Reauth : AccessTokenResult

    /** No OAuth client id was compiled into this build. */
    data object NotConfigured : AccessTokenResult

    /** Google is unreachable; the stored grant is still good. */
    data object Offline : AccessTokenResult
}

interface AccessTokenProvider {
    /** [forceRefresh] skips the in-memory cache after a 401. */
    suspend fun accessToken(forceRefresh: Boolean = false): AccessTokenResult
}

/**
 * Owns the OAuth grant. The refresh token lives in the same Keystore-backed
 * [SecretStore] as the source passwords, encrypted with a key that never leaves
 * AndroidKeyStore and bound to [REFRESH_KEY] as the AAD. The access token is
 * memory-only: it is short lived and is never written anywhere.
 *
 * Every refresh runs under one mutex, so a burst of parallel API calls makes a
 * single token request instead of racing and burning the refresh token.
 */
@Singleton
class GoogleTokenStore @Inject constructor(
    private val config: GoogleOAuthConfig,
    private val tokenApi: GoogleTokenApi,
    private val secrets: SecretStore,
) : AccessTokenProvider {

    private val mutex = Mutex()

    @Volatile
    private var cached: CachedToken? = null

    /** True when this build has a client id and the user has granted access. */
    val granted: Boolean
        get() = config.configured && secrets.get(REFRESH_KEY) != null

    val configured: Boolean get() = config.configured

    /**
     * Stores a fresh grant from the authorization-code exchange. Returns the
     * raw result so the caller can map failures without guessing.
     */
    suspend fun accept(result: TokenResult): TokenResult {
        if (result is TokenResult.Success) {
            mutex.withLock { store(result) }
        }
        return result
    }

    override suspend fun accessToken(forceRefresh: Boolean): AccessTokenResult {
        if (!config.configured) return AccessTokenResult.NotConfigured
        return mutex.withLock { tokenLocked(forceRefresh) }
    }

    /**
     * Best-effort revocation, then a local wipe. A network failure does not
     * keep the grant alive: the user asked to disconnect, so the local copy is
     * gone either way and the token dies when Google next expires it.
     */
    suspend fun signOut(): Boolean {
        val refresh = mutex.withLock {
            val token = secrets.get(REFRESH_KEY)
            cached = null
            secrets.remove(REFRESH_KEY)
            token
        } ?: return true
        return tokenApi.revoke(refresh)
    }

    /** Test hook and last-resort cleanup; also used when the grant is dead. */
    suspend fun wipe() {
        mutex.withLock {
            cached = null
            secrets.remove(REFRESH_KEY)
        }
    }

    private suspend fun tokenLocked(forceRefresh: Boolean): AccessTokenResult {
        val now = System.currentTimeMillis()
        val current = cached
        if (!forceRefresh && current != null && now < current.expiresAtMs - EXPIRY_SKEW_MS) {
            return AccessTokenResult.Token(current.value)
        }

        val refresh = secrets.get(REFRESH_KEY) ?: run {
            cached = null
            return AccessTokenResult.Reauth
        }

        return when (val result = tokenApi.refresh(refresh)) {
            is TokenResult.Success -> {
                store(result)
                AccessTokenResult.Token(result.accessToken)
            }
            // Both mean the grant can no longer be used; asking again is the
            // only fix, so the UI gets one clear state instead of an error.
            TokenResult.InvalidGrant, TokenResult.InvalidClient -> {
                wipeLocked()
                AccessTokenResult.Reauth
            }
            TokenResult.Timeout, TokenResult.Network -> AccessTokenResult.Offline
            // A 400 that is not invalid_grant is a broken request, not a dead
            // grant; a 5xx is Google's problem. Keep the grant either way.
            is TokenResult.HttpError -> AccessTokenResult.Offline
            TokenResult.Malformed -> AccessTokenResult.Offline
        }
    }

    private fun store(result: TokenResult.Success) {
        result.refreshToken?.let { secrets.put(REFRESH_KEY, it) }
        cached = CachedToken(result.accessToken, result.expiresAtMs)
    }

    private fun wipeLocked() {
        cached = null
        secrets.remove(REFRESH_KEY)
    }

    private data class CachedToken(val value: String, val expiresAtMs: Long)

    companion object {
        /** One account per install for now; the key is the AAD for the secret. */
        const val REFRESH_KEY = "google:youtube:refresh"

        /** Refresh a minute early so a 401 is not the first sign of expiry. */
        const val EXPIRY_SKEW_MS = 60_000L
    }
}
