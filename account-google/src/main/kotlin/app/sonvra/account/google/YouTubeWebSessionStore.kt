package app.sonvra.account.google

import app.sonvra.core.data.source.SecretStore
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stores the browser cookie jar for the unofficial YouTube Music session in the
 * same Keystore-backed [SecretStore] as source passwords. Nothing is written to
 * Room, DataStore or logs, and [clear] removes the only copy.
 */
@Singleton
class YouTubeWebSessionStore @Inject constructor(
    private val secrets: SecretStore,
) {

    fun save(cookieHeader: String) {
        secrets.put(YouTubeWebAuth.SECRET_KEY, cookieHeader)
    }

    fun cookieHeader(): String? = secrets.get(YouTubeWebAuth.SECRET_KEY)

    fun isSignedIn(): Boolean = YouTubeWebAuth.hasSession(cookieHeader())

    fun authorizationHeader(
        timestampSeconds: Long = System.currentTimeMillis() / 1_000L,
    ): String? = cookieHeader()?.let {
        YouTubeWebAuth.authorizationHeader(it, timestampSeconds)
    }

    fun clear() {
        secrets.remove(YouTubeWebAuth.SECRET_KEY)
    }
}
