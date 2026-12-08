package app.sonvra.ui.art

import java.net.URI

/**
 * Display resolution tier for [app.sonvra.ui.player.TrackArtwork].
 *
 * Separating memory cache keys per tier prevents a 48 dp list or MiniPlayer
 * thumbnail (decoded with `isSampled = false` at ~132 px) from being reused
 * and upscaled inside the full-screen Now Playing artwork or hero cards.
 */
enum class ArtworkResolution(val targetPx: Int?, val cacheSuffix: String) {
    /** Row icons, mini player, queue rows (~44-64 dp): view-sized, low-RAM RGB_565. */
    Thumbnail(targetPx = null, cacheSuffix = ""),

    /** Home and library grid cards (~140-180 dp): crisp 544 px RGB_565. */
    Card(targetPx = 544, cacheSuffix = "#card"),

    /** Now Playing hero and album/artist detail headers: full 1200 px ARGB_8888. */
    Hero(targetPx = 1_200, cacheSuffix = "#hd"),
}

internal object ArtworkDisplayUrl {

    /**
     * Upgrades direct Google image URLs (`lh3.googleusercontent.com`,
     * `yt3.ggpht.com`, etc.) when displayed in [ArtworkResolution.Card] or
     * [ArtworkResolution.Hero] slots. `sonvra-source://` URIs are already
     * upgraded by `SourceArtworkFetcher` using the request's target size.
     */
    fun forResolution(raw: String, resolution: ArtworkResolution): String {
        val targetPx = resolution.targetPx ?: return raw
        if (!raw.startsWith("https://", ignoreCase = true)) return raw
        val host = runCatching { URI(raw).host?.lowercase() }.getOrNull() ?: return raw
        val isGooglePhoto = host == "googleusercontent.com" ||
            host.endsWith(".googleusercontent.com") ||
            host == "ggpht.com" ||
            host.endsWith(".ggpht.com")
        if (!isGooglePhoto) return raw
        return raw.replace(GOOGLE_SIZE_SUFFIX, "=w$targetPx-h$targetPx-l90-rj")
    }

    fun cacheKey(raw: String, resolution: ArtworkResolution): String =
        raw + resolution.cacheSuffix

    private val GOOGLE_SIZE_SUFFIX = Regex("=(?:w\\d+-h\\d+|s\\d+)(?:-[A-Za-z0-9_]+)*$")
}
