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
     * YouTube thumbnails ship at a fixed low resolution (`=w120-h120-…`). The
     * same image can be requested larger by rewriting that suffix; no new host
     * or extra request is introduced, only a bigger rendition of the same file.
     */
    fun resizedArtworkUrl(raw: String, sizePx: Int?): String {
        if (sizePx == null || sizePx <= 0 || !artworkHostAllowed(raw)) return raw
        val host = runCatching { URI(raw).host?.lowercase() }.getOrNull() ?: return raw
        if (!host.endsWith("googleusercontent.com")) return raw
        val target = sizePx.coerceIn(60, 1_024)
        return raw.replace(SIZE_SUFFIX, "=w$target-h$target-l90-rj")
    }

    /**
     * `i.ytimg.com/vi/<id>/hqdefault.jpg` is only 480×360, and its dark bars
     * leave a 268 px square once trimmed. That is not enough for a tablet-sized
     * hero, so ask for a bigger rendition of the same video first and fall back
     * when YouTube never generated it (404 for older uploads).
     *
     * The query string carries the CDN signature and is kept as-is; only the
     * file name changes, so the host allowlist still applies.
     */
    fun thumbnailCandidates(raw: String, sizePx: Int?): List<String> {
        if (sizePx == null || sizePx <= 0) return listOf(raw)
        val match = VIDEO_THUMBNAIL.find(raw) ?: return listOf(raw)
        val prefix = match.groupValues[1]
        val extension = match.groupValues[3]
        val suffix = match.groupValues[4]
        val bySize = when {
            // Effective square after trimming the bars: hq 268, sd 360, maxres 720.
            sizePx <= 268 -> listOf("hqdefault")
            sizePx <= 360 -> listOf("sddefault", "hqdefault")
            else -> listOf("maxresdefault", "sddefault", "hqdefault")
        }
        return (bySize.map { "$prefix$it.$extension$suffix" } + raw).distinct()
    }

    /** Playlist id from a `…/playlist?list=` URL, used by album cards. */
    fun playlistIdFromUrl(raw: String?): String? {
        val uri = runCatching { URI(raw ?: return null) }.getOrNull() ?: return null
        return queryParam(uri.rawQuery, "list")?.takeIf { PLAYLIST_ID.matches(it) }
    }

    private val SIZE_SUFFIX = Regex("=w\\d+-h\\d+(-[A-Za-z0-9-]+)*$")
    private val VIDEO_THUMBNAIL = Regex(
        "^(https://[^/]+/vi(?:_webp)?/[A-Za-z0-9_-]+/)([a-z0-9]+)\\.(jpg|webp)(\\?\\S*)?$",
        RegexOption.IGNORE_CASE,
    )
    private val PLAYLIST_ID = Regex("[A-Za-z0-9_-]{6,80}")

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
