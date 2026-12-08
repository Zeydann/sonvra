package app.sonvra.innertube

import app.sonvra.account.google.YouTubeWebSessionStore
import app.sonvra.core.data.home.HomeCacheDao
import app.sonvra.core.domain.SourceError
import app.sonvra.core.domain.SourceResult
import app.sonvra.core.domain.YouTubeWebSessionController
import app.sonvra.core.domain.YouTubeWebSessionState
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Manages the lifecycle of the browser-cookie YouTube Music session.
 *
 * - Polite: caches validation for [VALIDATION_TTL_MS] and never polls in the
 *   background; checks happen only on app start, Home refresh, or on demand.
 * - Rotation-aware: merges `Set-Cookie` headers from authenticated responses
 *   back into the Keystore-backed [YouTubeWebSessionStore] without logging.
 * - Safe failure: an expired or rejected session moves cleanly to
 *   [YouTubeWebSessionState.NeedsReauth] and clears authenticated cache rows,
 *   never entering a retry loop or crashing.
 */
@Singleton
class YouTubeWebSessionManager internal constructor(
    private val store: YouTubeWebSessionStore,
    private val client: InnerTubeClient,
    private val homeCacheDao: HomeCacheDao,
    private val clockMs: () -> Long,
) : YouTubeWebSessionController {

    @Inject
    constructor(
        store: YouTubeWebSessionStore,
        client: InnerTubeClient,
        homeCacheDao: HomeCacheDao,
    ) : this(
        store = store,
        client = client,
        homeCacheDao = homeCacheDao,
        clockMs = System::currentTimeMillis,
    )

    private val mutex = Mutex()
    private var lastValidatedAtMs: Long = 0L

    private val _state = MutableStateFlow(initialState())
    override val state: StateFlow<YouTubeWebSessionState> = _state.asStateFlow()

    private val _signOuts = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val signOuts: SharedFlow<Unit> = _signOuts.asSharedFlow()

    private fun initialState(): YouTubeWebSessionState = if (store.isSignedIn()) {
        YouTubeWebSessionState.SignedIn(accountName = store.accountName())
    } else {
        YouTubeWebSessionState.SignedOut
    }

    override suspend fun validate(force: Boolean): YouTubeWebSessionState = mutex.withLock {
        val cookies = store.cookieHeader()
        if (cookies.isNullOrBlank() || !store.isSignedIn()) {
            lastValidatedAtMs = 0L
            homeCacheDao.deleteByAuthenticated(true)
            val next = YouTubeWebSessionState.SignedOut
            _state.value = next
            return next
        }

        val current = _state.value
        val now = clockMs()
        if (!force &&
            current is YouTubeWebSessionState.SignedIn &&
            lastValidatedAtMs > 0L &&
            now - lastValidatedAtMs < VALIDATION_TTL_MS
        ) {
            return current
        }

        // If already marked expired, do not loop network calls until the user
        // signs in again or explicitly asks to retry.
        if (!force && current is YouTubeWebSessionState.NeedsReauth) {
            return current
        }

        var sessionSurvivedRotation = true
        val response = client.accountMenu(
            cookieHeader = cookies,
            onSetCookies = { headers ->
                sessionSurvivedRotation = store.mergeRotatedCookies(headers)
            },
        )

        if (!sessionSurvivedRotation) {
            return transitionExpiredLocked()
        }

        return when (response) {
            is SourceResult.Success -> {
                when (val menu = InnerTubeParsers.parseAccountMenu(response.value)) {
                    is InnerTubeParsers.AccountMenuResult.SignedIn -> {
                        val name = menu.accountName ?: store.accountName()
                        if (menu.accountName != null) store.saveAccountName(menu.accountName)
                        lastValidatedAtMs = clockMs()
                        val next = YouTubeWebSessionState.SignedIn(accountName = name)
                        _state.value = next
                        next
                    }
                    InnerTubeParsers.AccountMenuResult.LoggedOut -> transitionExpiredLocked()
                }
            }
            is SourceResult.Failed -> when (response.error) {
                is SourceError.Unauthorized -> transitionExpiredLocked()
                is SourceError.Network, is SourceError.Timeout -> {
                    val next = YouTubeWebSessionState.Offline
                    _state.value = next
                    next
                }
                else -> {
                    // Transient server or malformed response: keep cookies intact.
                    val fallback = if (current is YouTubeWebSessionState.SignedIn) {
                        current
                    } else {
                        YouTubeWebSessionState.Offline
                    }
                    _state.value = fallback
                    fallback
                }
            }
            is SourceResult.Missing -> transitionExpiredLocked()
        }
    }

    override suspend fun onSignedIn(): YouTubeWebSessionState {
        mutex.withLock {
            lastValidatedAtMs = 0L
            if (store.isSignedIn()) {
                _state.value = YouTubeWebSessionState.SignedIn(accountName = store.accountName())
            }
        }
        return validate(force = true)
    }

    override suspend fun signOut() {
        mutex.withLock {
            lastValidatedAtMs = 0L
            store.clear()
            homeCacheDao.deleteByAuthenticated(true)
            _state.value = YouTubeWebSessionState.SignedOut
        }
        _signOuts.emit(Unit)
    }

    override suspend fun markExpired() {
        mutex.withLock {
            transitionExpiredLocked()
        }
    }

    /**
     * Returns the current cookie header only when the session is active, or
     * null when signed out / needing re-auth.
     */
    fun activeCookieHeader(): String? {
        if (_state.value is YouTubeWebSessionState.NeedsReauth) return null
        val cookies = store.cookieHeader()
        return cookies?.takeIf { store.isSignedIn() }
    }

    /**
     * Merges rotated cookies received on any authenticated InnerTube call.
     * If Google's response cleared a required session cookie, moves immediately
     * to [YouTubeWebSessionState.NeedsReauth].
     */
    suspend fun mergeResponseCookies(setCookieHeaders: List<String>) {
        if (setCookieHeaders.isEmpty()) return
        mutex.withLock {
            val stillValid = store.mergeRotatedCookies(setCookieHeaders)
            if (!stillValid) {
                transitionExpiredLocked()
            }
        }
    }

    private suspend fun transitionExpiredLocked(): YouTubeWebSessionState {
        lastValidatedAtMs = 0L
        homeCacheDao.deleteByAuthenticated(true)
        val next = YouTubeWebSessionState.NeedsReauth
        _state.value = next
        return next
    }

    internal companion object {
        const val VALIDATION_TTL_MS = 15 * 60 * 1_000L
    }
}
