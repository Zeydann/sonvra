package app.sonvra.account.google

import app.sonvra.core.data.source.SecretStore
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stores the browser cookie jar and optional display name for the unofficial
 * YouTube Music session in the same Keystore-backed [SecretStore] as source
 * passwords. Nothing is written to Room, DataStore or logs, and [clear]
 * removes every stored value.
 */
@Singleton
class YouTubeWebSessionStore @Inject constructor(
    private val secrets: SecretStore,
) {

    @Synchronized
    fun save(cookieHeader: String) {
        secrets.put(YouTubeWebAuth.SECRET_KEY, cookieHeader)
    }

    @Synchronized
    fun cookieHeader(): String? = secrets.get(YouTubeWebAuth.SECRET_KEY)

    @Synchronized
    fun isSignedIn(): Boolean = YouTubeWebAuth.hasSession(cookieHeader())

    @Synchronized
    fun authorizationHeader(
        timestampSeconds: Long = System.currentTimeMillis() / 1_000L,
    ): String? = cookieHeader()?.let {
        YouTubeWebAuth.authorizationHeader(it, timestampSeconds)
    }

    /**
     * Merges rotated `Set-Cookie` headers into the encrypted cookie jar.
     * Returns true when the resulting jar still holds a valid session.
     */
    @Synchronized
    fun mergeRotatedCookies(setCookieHeaders: List<String>): Boolean {
        val current = cookieHeader() ?: return false
        val merged = YouTubeWebAuth.mergeSetCookies(current, setCookieHeaders)
        if (merged != null) {
            if (merged.isBlank()) {
                secrets.remove(YouTubeWebAuth.SECRET_KEY)
                return false
            }
            secrets.put(YouTubeWebAuth.SECRET_KEY, merged)
            return YouTubeWebAuth.hasSession(merged)
        }
        return YouTubeWebAuth.hasSession(current)
    }

    @Synchronized
    fun saveAccountName(name: String?) {
        val clean = name?.trim()?.takeIf { it.isNotEmpty() }
        if (clean == null) {
            secrets.remove(ACCOUNT_NAME_KEY)
        } else {
            secrets.put(ACCOUNT_NAME_KEY, clean)
        }
    }

    @Synchronized
    fun accountName(): String? = secrets.get(ACCOUNT_NAME_KEY)?.takeIf { it.isNotBlank() }

    @Synchronized
    fun clear() {
        secrets.remove(YouTubeWebAuth.SECRET_KEY)
        secrets.remove(ACCOUNT_NAME_KEY)
    }

    private companion object {
        const val ACCOUNT_NAME_KEY = "youtube-web-account-name"
    }
}
