package app.sonvra.innertube

import java.net.URI
import java.util.Locale
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * Endpoints, host allowlist and `WEB_REMIX` request metadata for the isolated
 * YouTube Music InnerTube module.
 */
object InnerTubeConfig {

    const val BASE_URL = "https://music.youtube.com"
    const val ORIGIN = "https://music.youtube.com"
    const val REFERER = "https://music.youtube.com/"
    const val CLIENT_NAME = "WEB_REMIX"
    const val CLIENT_NAME_ID = "67"
    const val CLIENT_VERSION = "1.20261201.01.00"
    const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    const val BROWSE_HOME = "FEmusic_home"
    const val BROWSE_EXPLORE = "FEmusic_explore"
    const val BROWSE_CHARTS = "FEmusic_charts"
    const val BROWSE_NEW_RELEASES = "FEmusic_new_releases"
    const val BROWSE_LIKED_PLAYLISTS = "FEmusic_liked_playlists"
    const val BROWSE_LIKED_VIDEOS = "FEmusic_liked_videos"
    const val BROWSE_LIKED_MUSIC_PLAYLIST = "VLLM"

    private val ALLOWED_API_HOSTS = setOf(
        "music.youtube.com",
        "www.youtube.com",
        "youtube.com",
    )

    private val ALLOWED_ARTWORK_HOSTS = listOf(
        "ytimg.com",
        "ggpht.com",
        "googleusercontent.com",
    )

    /** Only HTTPS calls to YouTube's own hosts are ever permitted. */
    fun urlAllowed(raw: String): Boolean {
        val uri = runCatching { URI(raw) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        val host = uri.host?.lowercase(Locale.ROOT) ?: return false
        return host in ALLOWED_API_HOSTS
    }

    /** Only HTTPS thumbnails from Google image hosts are kept. */
    fun artworkHostAllowed(raw: String): Boolean {
        val uri = runCatching { URI(raw) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        val host = uri.host?.lowercase(Locale.ROOT) ?: return false
        return ALLOWED_ARTWORK_HOSTS.any { host == it || host.endsWith(".$it") }
    }

    fun clientContext(locale: Locale = Locale.getDefault()): JsonObject {
        val hl = locale.language.ifBlank { "en" }
        val gl = locale.country.ifBlank { "US" }
        return buildJsonObject {
            putJsonObject("client") {
                put("clientName", CLIENT_NAME)
                put("clientVersion", CLIENT_VERSION)
                put("hl", hl)
                put("gl", gl)
            }
        }
    }
}
