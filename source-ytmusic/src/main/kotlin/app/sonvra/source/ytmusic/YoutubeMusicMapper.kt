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
