package app.sonvra.core.domain

/**
 * The public identity of the signed-in YouTube channel. Only the title and
 * avatar are kept; no email, name or account id is ever requested.
 */
data class YouTubeChannel(
    val id: String = "",
    val title: String = "",
    val thumbnailUri: String? = null,
)

/**
 * The account surface in one value. Each state is distinct on purpose: an
 * expired consent ("sign in again") is not an offline connection, and a quota
 * wall is neither. Rendering them as one "error" sends people to fix the wrong
 * thing.
 */
sealed interface YouTubeAccountState {
    /** No OAuth client id was compiled into this build. */
    data object NotConfigured : YouTubeAccountState

    data object SignedOut : YouTubeAccountState

    data class SignedIn(val channel: YouTubeChannel) : YouTubeAccountState

    /** The refresh token was rejected; the user must grant access again. */
    data object NeedsReauth : YouTubeAccountState

    /** The network or Google is unreachable; the stored token is still valid. */
    data object Offline : YouTubeAccountState

    /** The YouTube Data API daily quota is exhausted. */
    data object QuotaExceeded : YouTubeAccountState
}
