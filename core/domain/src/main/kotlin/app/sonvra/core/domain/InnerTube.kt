package app.sonvra.core.domain

import kotlinx.coroutines.flow.StateFlow

/**
 * Isolated contract for YouTube Music InnerTube discovery shelves so the rest
 * of the app stays decoupled from the unofficial `:innertube` module.
 */
interface HomeDiscoveryProvider {
    suspend fun publicHome(sourceId: String): SourceResult<List<HomeSection>>

    suspend fun authenticatedHome(sourceId: String): SourceResult<List<HomeSection>>

    suspend fun collectionDetail(
        sourceId: String,
        browseId: String,
    ): SourceResult<SourceAlbumDetail> = SourceResult.Failed(SourceError.Unsupported("Collection detail"))
}

/**
 * Lifecycle state of the unofficial YouTube Music browser-cookie session.
 */
sealed interface YouTubeWebSessionState {
    data object SignedOut : YouTubeWebSessionState
    data class SignedIn(val accountName: String? = null) : YouTubeWebSessionState
    data object NeedsReauth : YouTubeWebSessionState
    data object Offline : YouTubeWebSessionState
}

/**
 * Read-only session lifecycle controller for the browser-cookie session.
 */
interface YouTubeWebSessionController {
    val state: StateFlow<YouTubeWebSessionState>

    /** Validates the stored session politely (TTL-cached unless [force] is true). */
    suspend fun validate(force: Boolean = false): YouTubeWebSessionState

    /** Updates state immediately after a fresh WebView sign-in finishes. */
    suspend fun onSignedIn(): YouTubeWebSessionState

    /** Clears cookies, cached account metadata, and any authenticated Room cache. */
    suspend fun signOut()

    /** Transitions to [YouTubeWebSessionState.NeedsReauth] when a request is rejected. */
    suspend fun markExpired()
}

/**
 * Provides algorithm-matched "Up Next" / radio track suggestions for a
 * YouTube Music seed track (personalized to the signed-in account when a
 * session is active, public related radio otherwise).
 */
interface QueueRadioProvider {
    suspend fun upNext(
        seedTrack: Track,
        excludeIds: Set<String>,
        limit: Int = 20,
    ): SourceResult<List<Track>>
}
