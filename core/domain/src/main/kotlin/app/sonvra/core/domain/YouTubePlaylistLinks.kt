package app.sonvra.core.domain

import java.net.URI

/**
 * Strict parser for a pasted YouTube playlist link. Only https on the four
 * hosts a playlist link is served from, no credentials, no port, no fragment,
 * and a playlist id that looks like one. Anything else is rejected before a
 * request is made, so a pasted link cannot point the extractor at another
 * service or scheme.
 */
object YouTubePlaylistLinks {

    private val ID = Regex("[A-Za-z0-9_-]{6,80}")

    private val HOSTS = setOf(
        "youtube.com",
        "www.youtube.com",
        "m.youtube.com",
        "music.youtube.com",
    )

    /** The playlist id from a link, or null when the link is not acceptable. */
    fun parseId(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val uri = runCatching { URI(raw.trim()) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true)) return null
        if (!uri.rawUserInfo.isNullOrEmpty()) return null
        if (uri.host?.lowercase() !in HOSTS) return null
        if (uri.port != -1) return null
        if (uri.rawFragment != null) return null
        val path = uri.rawPath.orEmpty().trimEnd('/')
        if (path != "/playlist" && path != "/watch") return null
        val id = queryParam(uri.rawQuery, "list") ?: return null
        return id.takeIf { ID.matches(it) }
    }

    /** The canonical link used for extraction once the id is known. */
    fun canonicalUrl(playlistId: String): String? {
        val id = playlistId.trim()
        if (!ID.matches(id)) return null
        return "https://www.youtube.com/playlist?list=$id"
    }

    private fun queryParam(rawQuery: String?, name: String): String? =
        rawQuery.orEmpty()
            .split('&')
            .firstOrNull { it.substringBefore('=') == name }
            ?.substringAfter('=', "")
            ?.takeIf { it.isNotBlank() }
}
