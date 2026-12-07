package app.sonvra.account.google

import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import app.sonvra.core.data.source.SecretStore
import app.sonvra.core.domain.SourceError
import app.sonvra.core.domain.YouTubeAccountState
import app.sonvra.core.domain.YouTubeChannel
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import net.openid.appauth.AuthorizationRequest
import net.openid.appauth.AuthorizationServiceConfiguration
import net.openid.appauth.ResponseTypeValues

/** How the browser was launched. */
sealed interface GoogleSignInLaunch {
    data class Ready(val intent: Intent) : GoogleSignInLaunch
    data object NotConfigured : GoogleSignInLaunch
}

/** What came back from the redirect. */
sealed interface GoogleSignInOutcome {
    data class SignedIn(val channel: YouTubeChannel) : GoogleSignInOutcome
    data object NotConfigured : GoogleSignInOutcome
    data object Denied : GoogleSignInOutcome

    /** Malformed, forged or stale redirect; nothing was exchanged. */
    data object Rejected : GoogleSignInOutcome
    data class Failed(val error: SourceError) : GoogleSignInOutcome
}

/**
 * The account surface: the OAuth redirect, the persisted channel snapshot and
 * the six states the Settings card renders. The authorization request is kept
 * in memory only; if Android kills the process while the browser is open the
 * hand-off is lost and the user simply tries again, which is safer than
 * persisting a code verifier.
 */
@Singleton
class YouTubeAccountRepository @Inject constructor(
    private val config: GoogleOAuthConfig,
    private val tokens: GoogleTokenStore,
    private val tokenApi: GoogleTokenApi,
    private val data: YouTubeDataClient,
    private val secrets: SecretStore,
) {

    private val pending = AtomicReference<AuthorizationRequest?>(null)
    private val json = Json { ignoreUnknownKeys = true }
    private val _state = MutableStateFlow(restore())
    val state: StateFlow<YouTubeAccountState> = _state.asStateFlow()
    private val _signInResults = MutableSharedFlow<GoogleSignInOutcome>(extraBufferCapacity = 1)
    val signInResults: SharedFlow<GoogleSignInOutcome> = _signInResults.asSharedFlow()

    /** Emitted after the grant is gone, so running imports stop immediately. */
    private val _signOuts = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val signOuts: SharedFlow<Unit> = _signOuts.asSharedFlow()

    /** Builds the Custom Tabs intent, or reports that this build has no client. */
    fun signInIntent(): GoogleSignInLaunch {
        if (!config.configured) return GoogleSignInLaunch.NotConfigured
        val request = newRequest()
        pending.set(request)
        val intent = CustomTabsIntent.Builder()
            .setShowTitle(true)
            .setShareState(CustomTabsIntent.SHARE_STATE_OFF)
            .build()
            .intent
        intent.data = Uri.parse(request.toUri().toString())
        return GoogleSignInLaunch.Ready(intent)
    }

    /** Drops a stale in-memory request when the user leaves the browser. */
    fun cancelSignIn() {
        pending.set(null)
    }

    /**
     * Validates and completes the redirect. The exported activity is reachable
     * by any app, so the scheme/path check, the state match and the nonce
     * match (when Google echoes one) are all enforced before the code is used.
     */
    suspend fun completeAuthorization(rawUri: String?): GoogleSignInOutcome =
        complete(rawUri).also { _signInResults.emit(it) }

    private suspend fun complete(rawUri: String?): GoogleSignInOutcome {
        if (!config.configured) return GoogleSignInOutcome.NotConfigured
        val request = pending.getAndSet(null) ?: return GoogleSignInOutcome.Rejected
        if (!GoogleRedirectValidator.accepts(rawUri, config.redirectScheme)) {
            return GoogleSignInOutcome.Rejected
        }
        val uri = Uri.parse(rawUri)
        val error = uri.getQueryParameter("error")
        if (error != null) {
            return if (error == "access_denied") {
                GoogleSignInOutcome.Denied
            } else {
                GoogleSignInOutcome.Failed(SourceError.Unauthorized("Google rejected the sign-in"))
            }
        }
        if (uri.getQueryParameter("state") != request.state) {
            return GoogleSignInOutcome.Rejected
        }
        val echoedNonce = uri.getQueryParameter("nonce")
        if (echoedNonce != null && echoedNonce != request.nonce) {
            return GoogleSignInOutcome.Rejected
        }
        val code = uri.getQueryParameter("code") ?: return GoogleSignInOutcome.Rejected
        val verifier = request.codeVerifier ?: return GoogleSignInOutcome.Rejected

        return when (val result = tokens.accept(tokenApi.exchange(code, verifier))) {
            is TokenResult.Success -> finishSignIn()
            TokenResult.InvalidGrant, TokenResult.InvalidClient -> {
                _state.value = YouTubeAccountState.NeedsReauth
                GoogleSignInOutcome.Failed(SourceError.Unauthorized("Sign in again"))
            }
            TokenResult.Timeout -> GoogleSignInOutcome.Failed(SourceError.Timeout("Google took too long"))
            TokenResult.Network -> GoogleSignInOutcome.Failed(SourceError.Network("No connection to Google"))
            is TokenResult.HttpError ->
                GoogleSignInOutcome.Failed(SourceError.Server(result.code))
            TokenResult.Malformed ->
                GoogleSignInOutcome.Failed(SourceError.MalformedResponse("Google returned an unexpected answer"))
        }
    }

    /**
     * Refreshes the cached channel. Used when Settings opens or the user taps
     * retry, so one API unit is spent on demand instead of on every launch.
     */
    suspend fun refreshChannel(): YouTubeAccountState {
        val next = if (!config.configured) {
            YouTubeAccountState.NotConfigured
        } else if (!tokens.granted) {
            YouTubeAccountState.SignedOut
        } else {
            when (val result = data.channel()) {
                is ApiResult.Success -> {
                    if (result.value.title.isNotBlank()) cacheChannel(result.value)
                    YouTubeAccountState.SignedIn(result.value)
                }
                ApiResult.Unauthorized -> YouTubeAccountState.NeedsReauth
                ApiResult.NotConfigured -> YouTubeAccountState.NotConfigured
                ApiResult.QuotaExceeded -> YouTubeAccountState.QuotaExceeded
                ApiResult.Missing -> YouTubeAccountState.SignedIn(
                    cachedChannel() ?: YouTubeChannel(),
                )
                ApiResult.Timeout, ApiResult.Network, ApiResult.Malformed -> YouTubeAccountState.Offline
                is ApiResult.Http -> if (result.code == 401) {
                    YouTubeAccountState.NeedsReauth
                } else {
                    YouTubeAccountState.Offline
                }
            }
        }
        _state.value = next
        return next
    }

    /**
     * Revokes the grant when Google can be reached, then wipes the refresh
     * token and the cached channel. Running imports are cancelled by the
     * importer that observes this transition.
     */
    suspend fun signOut() {
        pending.set(null)
        runCatching { tokens.signOut() }
        secrets.remove(CHANNEL_KEY)
        _state.value = if (config.configured) {
            YouTubeAccountState.SignedOut
        } else {
            YouTubeAccountState.NotConfigured
        }
        _signOuts.emit(Unit)
    }

    private suspend fun finishSignIn(): GoogleSignInOutcome {
        val channel = when (val result = data.channel()) {
            is ApiResult.Success -> result.value
            ApiResult.Unauthorized -> {
                _state.value = YouTubeAccountState.NeedsReauth
                return GoogleSignInOutcome.Failed(SourceError.Unauthorized("Sign in again"))
            }
            else -> YouTubeChannel()
        }
        if (channel.title.isNotBlank()) cacheChannel(channel)
        _state.value = YouTubeAccountState.SignedIn(channel)
        return GoogleSignInOutcome.SignedIn(channel)
    }

    private fun restore(): YouTubeAccountState = when {
        !config.configured -> YouTubeAccountState.NotConfigured
        !tokens.granted -> YouTubeAccountState.SignedOut
        else -> YouTubeAccountState.SignedIn(cachedChannel() ?: YouTubeChannel())
    }

    private fun newRequest(): AuthorizationRequest {
        val verifier = Pkce.randomVerifier()
        val service = AuthorizationServiceConfiguration(
            Uri.parse(config.authorizationEndpoint),
            Uri.parse(config.tokenEndpoint),
        )
        return AuthorizationRequest.Builder(
            service,
            config.clientId,
            ResponseTypeValues.CODE,
            Uri.parse(config.redirectUri),
        )
            .setScope(config.scope)
            .setCodeVerifier(verifier, Pkce.challengeS256(verifier), "S256")
            .setState(Pkce.randomState())
            .setNonce(Pkce.randomState())
            .build()
    }

    private fun cacheChannel(channel: YouTubeChannel) {
        val encoded = buildJsonObject {
            put("id", channel.id)
            put("title", channel.title)
            put("thumbnail", channel.thumbnailUri)
        }.toString()
        runCatching { secrets.put(CHANNEL_KEY, encoded) }
    }

    private fun cachedChannel(): YouTubeChannel? {
        val raw = secrets.get(CHANNEL_KEY) ?: return null
        return runCatching {
            val root = json.parseToJsonElement(raw).jsonObject
            YouTubeChannel(
                id = root["id"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                title = root["title"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                thumbnailUri = root["thumbnail"]?.jsonPrimitive?.contentOrNull,
            )
        }.getOrNull()
    }

    private companion object {
        const val CHANNEL_KEY = "google:youtube:channel"
    }
}
