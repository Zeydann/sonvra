package app.sonvra.core.data.network

/**
 * Logging helper. URLs are reduced to scheme, host, port and path: query
 * strings carry Subsonic salts and tokens, and user-info must never be
 * printed. Everything else is discarded rather than filtered field by field,
 * so a new auth parameter cannot leak by being forgotten.
 */
object Redaction {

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
}
