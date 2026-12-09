package app.sonvra.core.domain

import java.net.URI

/**
 * Strict parser for a pasted Spotify playlist link or URI. Only the public
 * open.spotify.com playlist path and the `spotify:playlist:` URI are accepted;
 * anything else is rejected before a request is made, so a pasted value cannot
 * point the fetcher at another host or scheme.
 */
object SpotifyPlaylistLinks {

    private val ID = Regex("[A-Za-z0-9]{16,40}")

    private val HOSTS = setOf("open.spotify.com", "play.spotify.com")

    /** The playlist id from a link, or null when the link is not acceptable. */
    fun parseId(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val value = raw.trim()
        spotifyUriId(value)?.let { return it }
        val uri = runCatching { URI(value) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true)) return null
        if (!uri.rawUserInfo.isNullOrEmpty()) return null
        if (uri.host?.lowercase() !in HOSTS) return null
        if (uri.port != -1) return null
        if (uri.rawFragment != null) return null
        val segments = uri.rawPath.orEmpty().trim('/').split('/')
        val marker = segments.indexOf("playlist")
        if (marker < 0 || marker + 1 >= segments.size) return null
        return segments[marker + 1].takeIf { ID.matches(it) }
    }

    /** The public embed page that carries the playlist for a logged-out reader. */
    fun canonicalEmbedUrl(playlistId: String): String? {
        val id = playlistId.trim()
        if (!ID.matches(id)) return null
        return "https://open.spotify.com/embed/playlist/$id"
    }

    private fun spotifyUriId(value: String): String? {
        if (!value.startsWith("spotify:", ignoreCase = true)) return null
        val parts = value.split(':')
        if (parts.size != 3 || !parts[1].equals("playlist", ignoreCase = true)) return null
        return parts[2].takeIf { ID.matches(it) }
    }
}
