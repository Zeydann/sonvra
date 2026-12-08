package app.sonvra.core.data.network

/**
 * Logging helper. URLs are reduced to scheme, host, port and path: query
 * strings carry Subsonic salts and tokens, and user-info must never be
 * printed. Everything else is discarded rather than filtered field by field,
 * so a new auth parameter cannot leak by being forgotten.
 */
object Redaction {

    /**
     * Names whose values are credentials on every service Sonvra talks to:
     * OAuth authorization codes and tokens, PKCE verifiers, CSRF state, nonce.
     */
    private val SECRET_PARAMETERS = setOf(
        "code",
        "state",
        "nonce",
        "access_token",
        "refresh_token",
        "id_token",
        "client_secret",
        "code_verifier",
        "code_challenge",
        "token",
        // Browser session cookies used by the unofficial YouTube login.
        "cookie",
        "set-cookie",
        "sapisid",
        "apisid",
        "sid",
        "hsid",
        "ssid",
        "__secure-1psid",
        "__secure-3psid",
        "__secure-1papisid",
        "__secure-3papisid",
        "__secure-1psidts",
        "__secure-3psidts",
        "__secure-1psidcc",
        "__secure-3psidcc",
        "login_info",
        "sapisidhash",
        "sapisid1phash",
        "sapisid3phash",
        "authorization",
        "visitor_data",
        "visitordata",
    )

    fun url(raw: String?): String {
        if (raw.isNullOrBlank()) return "<none>"
        val uri = runCatching { java.net.URI(raw) }.getOrNull() ?: return "<redacted-url>"
        val scheme = uri.scheme?.lowercase() ?: return "<redacted-url>"
        val host = uri.host ?: return "<redacted-url>"
        val port = if (uri.port > 0) ":${uri.port}" else ""
        val path = uri.rawPath.orEmpty()
        return "$scheme://$host$port$path"
    }

    fun host(raw: String?): String {
        if (raw.isNullOrBlank()) return "<none>"
        return runCatching { java.net.URI(raw).host }.getOrNull() ?: "<redacted-url>"
    }

    /** A credential value: presence only, never the bytes. */
    fun secret(raw: String?): String = if (raw.isNullOrBlank()) "<none>" else "<redacted>"

    /**
     * A header line for logs. Authorization schemes are useful; the credential
     * after them is not.
     */
    fun header(name: String, value: String?): String {
        if (value.isNullOrBlank()) return "$name: <none>"
        if (name.equals("Cookie", ignoreCase = true) ||
            name.equals("Set-Cookie", ignoreCase = true)
        ) {
            return "$name: <redacted>"
        }
        val isAuth = name.equals("Authorization", ignoreCase = true) ||
            name.equals("Proxy-Authorization", ignoreCase = true)
        if (!isAuth) return "$name: $value"
        val scheme = value.substringBefore(' ').trim()
        return "$name: ${scheme.ifBlank { "<redacted>" }} <redacted>"
    }

    /** A cookie jar or cookie header: never logged, only its presence. */
    fun cookies(raw: String?): String = if (raw.isNullOrBlank()) "<none>" else "<redacted>"

    /**
     * A query or form parameter for logs. Secret-named parameters collapse to
     * a marker; anything else is shown as-is unless the caller redacts it.
     */
    fun parameter(name: String, value: String?): String {
        val shown = if (name.lowercase() in SECRET_PARAMETERS) secret(value) else value.orEmpty()
        return "$name=$shown"
    }
}
