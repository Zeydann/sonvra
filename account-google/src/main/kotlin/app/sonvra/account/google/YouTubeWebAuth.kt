package app.sonvra.account.google

import java.net.URI
import java.security.MessageDigest

/**
 * Behaviour of the unofficial browser session, kept free of Android classes so
 * the cookie decisions and the authorization header can be unit-tested.
 *
 * Sonvra never sends the cookies anywhere except YouTube's own hosts, and the
 * header follows the same `SAPISIDHASH` construction the web client uses. The
 * cookies are read-only for this feature: nothing here writes likes or edits.
 */
object YouTubeWebAuth {

    const val SECRET_KEY = "youtube-web-session"
    const val ORIGIN = "https://music.youtube.com"

    /** Sign-in and player hosts; every other navigation is blocked by the WebView. */
    private val ALLOWED_DOMAINS = listOf(
        "accounts.google.com",
        "accounts.youtube.com",
        "myaccount.google.com",
        "consent.google.com",
        "consent.youtube.com",
        "music.youtube.com",
        "www.youtube.com",
        "m.youtube.com",
        "youtube.com",
        "www.google.com",
        "google.com",
        "gstatic.com",
        "googleusercontent.com",
        "ggpht.com",
    )

    fun hostAllowed(host: String?): Boolean {
        val normalized = host?.lowercase() ?: return false
        return ALLOWED_DOMAINS.any { domain ->
            normalized == domain || normalized.endsWith(".$domain")
        }
    }

    /** Only HTTPS navigation inside the allowlist is ever loaded. */
    fun urlAllowed(raw: String): Boolean {
        val uri = runCatching { URI(raw) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        return hostAllowed(uri.host)
    }

    /** Splits a `Cookie` header into name/value pairs, ignoring malformed parts. */
    fun parseCookies(header: String?): Map<String, String> {
        if (header.isNullOrBlank()) return emptyMap()
        return header.split(';')
            .mapNotNull { part ->
                val index = part.indexOf('=')
                if (index <= 0) return@mapNotNull null
                val name = part.substring(0, index).trim()
                val value = part.substring(index + 1).trim()
                if (name.isEmpty() || value.isEmpty()) null else name to value
            }
            .toMap()
    }

    /** A real session needs the two cookies YouTube always sets for an account. */
    fun hasSession(cookieHeader: String?): Boolean {
        val cookies = parseCookies(cookieHeader)
        val sid = cookies["SID"] ?: cookies["__Secure-3PSID"]
        val sapisid = cookies["SAPISID"] ?: cookies["__Secure-3PAPISID"]
        return !sid.isNullOrBlank() && !sapisid.isNullOrBlank()
    }

    /**
     * `SAPISIDHASH <seconds>_<sha1(seconds + " " + SAPISID + " " + origin)>`,
     * exactly as the YouTube web client derives it.
     */
    fun authorizationHeader(
        cookieHeader: String,
        timestampSeconds: Long,
        origin: String = ORIGIN,
    ): String? {
        val cookies = parseCookies(cookieHeader)
        val sapisid = cookies["SAPISID"] ?: cookies["__Secure-3PAPISID"] ?: return null
        if (sapisid.isBlank() || timestampSeconds <= 0L) return null
        val digest = sha1Hex("$timestampSeconds $sapisid $origin")
        return "SAPISIDHASH ${timestampSeconds}_$digest"
    }

    /**
     * Merges `Set-Cookie` response headers into an existing `Cookie` header jar
     * so rotated Google session cookies (such as `__Secure-1PSIDTS` or refreshed
     * `SAPISID`) persist without forcing re-login.
     *
     * Returns `null` when nothing in the jar changed. A cookie with `Max-Age=0`,
     * a 1970 expiry, or an empty value is removed from the jar.
     */
    fun mergeSetCookies(
        existingCookieHeader: String?,
        setCookieHeaders: List<String>,
    ): String? {
        if (setCookieHeaders.isEmpty()) return null
        val jar = LinkedHashMap(parseCookies(existingCookieHeader))
        var changed = false

        setCookieHeaders.forEach { rawHeader ->
            val segments = rawHeader.split(';')
            val pair = segments.firstOrNull()?.trim().orEmpty()
            val eq = pair.indexOf('=')
            if (eq <= 0) return@forEach
            val name = pair.substring(0, eq).trim()
            val value = pair.substring(eq + 1).trim()
            if (name.isEmpty()) return@forEach

            val attributes = segments.drop(1).map { it.trim().lowercase() }
            val expired = value.isEmpty() ||
                attributes.any { attr ->
                    attr == "max-age=0" ||
                        (attr.startsWith("max-age=") && (attr.substringAfter('=').toLongOrNull() ?: 1L) <= 0L) ||
                        (attr.startsWith("expires=") && attr.contains("1970"))
                }

            if (expired) {
                if (jar.remove(name) != null) changed = true
            } else if (jar[name] != value) {
                jar[name] = value
                changed = true
            }
        }

        if (!changed) return null
        return jar.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    private fun sha1Hex(value: String): String {
        val bytes = MessageDigest.getInstance("SHA-1").digest(value.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { byte -> "%02x".format(byte) }
    }
}
