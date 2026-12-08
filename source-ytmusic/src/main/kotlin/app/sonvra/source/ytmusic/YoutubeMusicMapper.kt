package app.sonvra.source.ytmusic

import app.sonvra.core.domain.QualityLevel
import java.net.URI

/**
 * Pure decisions, kept out of the extractor call so they can be unit-tested
 * without network access.
 */
internal object YoutubeMusicMapper {

    private val VIDEO_ID = Regex("[A-Za-z0-9_-]{6,20}")

    fun videoIdFromUrl(raw: String?): String? {
        val uri = runCatching { URI(raw ?: return null) }.getOrNull() ?: return null
        val candidate = when (uri.host?.lowercase()) {
            "youtu.be" -> uri.path?.trim('/')?.substringBefore('/')
            "youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com" ->
                queryParam(uri.rawQuery, "v")
            else -> null
        }
        return candidate?.takeIf { VIDEO_ID.matches(it) }
    }

    /**
     * Chooses by bitrate only. YouTube never offers lossless audio, so a
     * lossless request lands on the highest lossy stream; the caller still
     * reports `lossless = false`.
     */
    fun selectAudioIndex(bitrates: List<Int>, level: QualityLevel): Int? {
        if (bitrates.isEmpty()) return null
        val order = bitrates.indices.sortedBy { bitrates[it] }
        return when (level) {
            QualityLevel.LOW -> order.first()
            QualityLevel.MEDIUM -> order.minBy { kotlin.math.abs(bitrates[it] - MEDIUM_TARGET_KBPS) }
            QualityLevel.HIGH, QualityLevel.LOSSLESS -> order.last()
        }
    }

    /**
     * Extractor-supplied artwork is fetched later; only Google image hosts are
     * allowed so a malformed result cannot turn the app into an open fetcher.
     */
    fun artworkHostAllowed(raw: String): Boolean {
        val uri = runCatching { URI(raw) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        val host = uri.host?.lowercase() ?: return false
        return ALLOWED_ARTWORK_HOSTS.any { host == it || host.endsWith(".$it") }
    }

    /**
     * YouTube thumbnails ship at a fixed low resolution (`=w120-h120-…` or
     * `=s120-…`). The same image can be requested larger by rewriting that
     * suffix; no new host or extra request is introduced, only a bigger
     * rendition of the same file.
     */
    fun resizedArtworkUrl(raw: String, sizePx: Int?): String {
        if (sizePx == null || sizePx <= 0 || !artworkHostAllowed(raw)) return raw
        val host = runCatching { URI(raw).host?.lowercase() }.getOrNull() ?: return raw
        val isGooglePhoto = host == "googleusercontent.com" ||
            host.endsWith(".googleusercontent.com") ||
            host == "ggpht.com" ||
            host.endsWith(".ggpht.com")
        if (!isGooglePhoto) return raw
        val target = sizePx.coerceIn(60, MAX_ARTWORK_PX)
        return raw.replace(SIZE_SUFFIX, "=w$target-h$target-l90-rj")
    }

    /**
     * `i.ytimg.com/vi/<id>/hqdefault.jpg?sqp=...&rs=...` is often server-downscaled
     * by the `sqp` parameter (as small as 168×94), and its `rs` signature only
     * validates that exact filename. Request clean public JPEG renditions on
     * `/vi/<id>/` first (`maxresdefault` 1280×720 -> `hq720` -> `sddefault` ->
     * `hqdefault`) and fall back to the original URL last.
     */
    fun thumbnailCandidates(raw: String, sizePx: Int?): List<String> {
        if (sizePx == null || sizePx <= 0) return listOf(raw)
        val match = VIDEO_THUMBNAIL.find(raw) ?: return listOf(raw)
        val hostBase = match.groupValues[1]
        val videoId = match.groupValues[2]
        val cleanBase = "${hostBase}vi/$videoId/"
        val bySize = when {
            // Small shelf/list tiles already fit inside the signed thumbnail.
            sizePx <= 268 -> return listOf(raw)
            sizePx <= 360 -> listOf("sddefault", "hqdefault")
            else -> listOf("maxresdefault", "hq720", "sddefault", "hqdefault")
        }
        return (bySize.map { "$cleanBase$it.jpg" } + raw).distinct()
    }

    /** Playlist id from a `…/playlist?list=` URL, used by album cards. */
    fun playlistIdFromUrl(raw: String?): String? {
        val uri = runCatching { URI(raw ?: return null) }.getOrNull() ?: return null
        return queryParam(uri.rawQuery, "list")?.takeIf { PLAYLIST_ID.matches(it) }
    }

    private val SIZE_SUFFIX = Regex("=(?:w\\d+-h\\d+|s\\d+)(?:-[A-Za-z0-9_]+)*$")
    private val VIDEO_THUMBNAIL = Regex(
        "^(https://[^/]+/)vi(?:_webp)?/([A-Za-z0-9_-]+)/([a-z0-9]+)\\.(jpg|webp)(\\?\\S*)?$",
        RegexOption.IGNORE_CASE,
    )
    private val PLAYLIST_ID = Regex("[A-Za-z0-9_-]{6,80}")

    private const val MAX_ARTWORK_PX = 1_200

    private val ALLOWED_ARTWORK_HOSTS = listOf(
        "ytimg.com",
        "ggpht.com",
        "googleusercontent.com",
    )

    private const val MEDIUM_TARGET_KBPS = 128

    private fun queryParam(rawQuery: String?, name: String): String? =
        rawQuery.orEmpty()
            .split('&')
            .firstOrNull { it.substringBefore('=') == name }
            ?.substringAfter('=', "")
            ?.takeIf { it.isNotBlank() }
}
