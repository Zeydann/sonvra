package app.sonvra.core.data.source.addon

import app.sonvra.core.domain.Track
import kotlin.math.abs
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

/** Normalizes user-pasted addon URLs (either root URL or full `/manifest.json`). */
object AddonUrl {
    fun normalizeBase(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) return ""
        val lower = trimmed.lowercase()
        return if (lower.endsWith("/manifest.json")) {
            trimmed.dropLast("/manifest.json".length).trimEnd('/')
        } else {
            trimmed
        }
    }

    fun manifestUrl(baseUrl: String): String {
        val base = normalizeBase(baseUrl)
        return if (base.isEmpty()) "" else "$base/manifest.json"
    }
}

@Serializable
data class AddonManifest(
    @SerialName("id") val id: String = "",
    @SerialName("name") val name: String = "",
    @SerialName("version") val version: String = "",
    @SerialName("description") val description: String = "",
    @SerialName("resources") val resources: List<String> = emptyList(),
) {
    val displayName: String get() = name.ifBlank { id.ifBlank { "HTTP Addon" } }

    fun summaryLine(): String {
        val parts = buildList {
            add(displayName)
            if (version.isNotBlank()) add("v${version.removePrefix("v")}")
            add("FLAC · Lossless · Hi-Res")
        }
        return parts.joinToString(" · ")
    }
}

@Serializable
data class AddonSearchResponse(
    @SerialName("tracks") val tracks: List<AddonTrack> = emptyList(),
)

@Serializable
data class AddonTrack(
    @SerialName("id") val id: String = "",
    @SerialName("title") val title: String = "",
    @SerialName("artist") val artist: String = "",
    @SerialName("album") val album: String = "",
    @SerialName("duration") val duration: Double = 0.0,
    @SerialName("format") val format: String = "",
    @SerialName("audioQuality") val audioQuality: String = "",
    @SerialName("quality") val quality: String = "",
    @SerialName("bitDepth") val bitDepth: JsonElement? = null,
    @SerialName("sampleRate") val sampleRate: JsonElement? = null,
    @SerialName("artworkURL") val artworkURL: String? = null,
) {
    val durationMs: Long
        get() = when {
            duration <= 0.0 -> 0L
            duration > 10_000.0 -> duration.toLong()
            else -> (duration * 1_000.0).toLong()
        }

    val isHiResOrLossless: Boolean
        get() {
            val combined = "$format $audioQuality $quality".lowercase()
            return combined.contains("flac") ||
                combined.contains("lossless") ||
                combined.contains("hi_res") ||
                combined.contains("hi-res") ||
                combined.contains("hires") ||
                combined.contains("24")
        }
}

@Serializable
data class AddonStream(
    @SerialName("url") val url: String = "",
    @SerialName("streamUrl") val streamUrl: String = "",
    @SerialName("mimeType") val mimeType: String = "",
    @SerialName("mime_type") val mimeTypeSnake: String = "",
    @SerialName("format") val format: String = "",
    @SerialName("codec") val codec: String = "",
    @SerialName("quality") val quality: String = "",
    @SerialName("audioQuality") val audioQuality: String = "",
    @SerialName("bitDepth") val bitDepth: JsonElement? = null,
    @SerialName("bit_depth") val bitDepthSnake: JsonElement? = null,
    @SerialName("sampleRate") val sampleRate: JsonElement? = null,
    @SerialName("sample_rate") val sampleRateSnake: JsonElement? = null,
    @SerialName("bitrate") val bitrate: JsonElement? = null,
    @SerialName("headers") val headers: Map<String, String> = emptyMap(),
) {
    fun resolvedUrl(): String = url.ifBlank { streamUrl }.trim()

    fun resolvedMimeType(): String {
        val direct = mimeType.ifBlank { mimeTypeSnake }.trim()
        if (direct.isNotEmpty()) return direct
        val hint = "$format $codec $quality $audioQuality ${resolvedUrl()}".lowercase()
        return when {
            hint.contains("flac") -> "audio/flac"
            hint.contains("alac") -> "audio/mp4"
            hint.contains("wav") -> "audio/wav"
            hint.contains("opus") -> "audio/webm"
            hint.contains("mp3") -> "audio/mpeg"
            else -> "audio/mp4"
        }
    }

    fun isLosslessStream(): Boolean {
        val hint = "${resolvedMimeType()} $format $codec $quality $audioQuality".lowercase()
        return hint.contains("flac") ||
            hint.contains("alac") ||
            hint.contains("wav") ||
            hint.contains("pcm") ||
            hint.contains("lossless") ||
            hint.contains("hi_res") ||
            hint.contains("hi-res")
    }

    fun resolvedSampleRateHz(): Int? {
        val raw = (sampleRate ?: sampleRateSnake) as? JsonPrimitive ?: return null
        val n = raw.doubleOrNull ?: return null
        return if (n > 0.0 && n < 1_000.0) (n * 1_000.0).toInt() else n.toInt().takeIf { it > 0 }
    }

    fun resolvedBitrateKbps(): Int? {
        val raw = bitrate as? JsonPrimitive ?: return null
        val n = raw.intOrNull ?: return null
        return if (n > 10_000) n / 1_000 else n.takeIf { it > 0 }
    }
}

/**
 * Strict track matcher preventing wrong recordings (live, remix, karaoke,
 * instrumental, slowed/sped-up) from replacing a YouTube Music track.
 */
object AddonTrackMatcher {

    private val NOISE_PARENS = Regex(
        """\s*[\(\[](?:official\s*(?:music\s*)?(?:video|audio|mv|m/v|lyric\s*video|visualizer)|lyrics?|hd|4k|hq|audio|video|mv|m/v|topic|remaster(?:ed)?(?:\s*\d{4})?)[\)\]]""",
        RegexOption.IGNORE_CASE,
    )
    private val FEAT_SUFFIX = Regex("""\s*[\(\[]?(?:feat\.?|ft\.?|featuring)\s+[^\)\]]+[\)\]]?""", RegexOption.IGNORE_CASE)
    private val NON_ALNUM = Regex("""[^\p{L}\p{N}\s]+""")
    private val MULTI_SPACE = Regex("""\s+""")

    private val VARIANT_TAGS = listOf(
        "live",
        "remix",
        "karaoke",
        "instrumental",
        "acoustic",
        "sped up",
        "slowed",
        "nightcore",
        "cover",
        "8d",
    )

    private const val MAX_DURATION_DIFF_MS = 20_000L

    fun bestMatch(target: Track, candidates: List<AddonTrack>): AddonTrack? {
        if (candidates.isEmpty()) return null
        val targetTitle = normalizeTitle(target.title)
        val targetArtist = normalizeArtist(target.artist)
        if (targetTitle.isBlank()) return null
        val targetVariants = variantFlags(target.title)

        return candidates
            .mapNotNull { candidate ->
                val score = scoreCandidate(
                    targetTitle = targetTitle,
                    targetArtist = targetArtist,
                    targetDurationMs = target.durationMs,
                    targetVariants = targetVariants,
                    candidate = candidate,
                )
                if (score >= MIN_ACCEPT_SCORE) candidate to score else null
            }
            .maxByOrNull { it.second }
            ?.first
    }

    private fun scoreCandidate(
        targetTitle: String,
        targetArtist: String,
        targetDurationMs: Long,
        targetVariants: Set<String>,
        candidate: AddonTrack,
    ): Double {
        if (candidate.id.isBlank() || candidate.title.isBlank()) return -1.0
        val candTitle = normalizeTitle(candidate.title)
        val candArtist = normalizeArtist(candidate.artist)
        if (candTitle.isBlank()) return -1.0

        val candVariants = variantFlags(candidate.title)
        if (candVariants != targetVariants) return -1.0

        val candDuration = candidate.durationMs
        if (targetDurationMs > 0L && candDuration > 0L) {
            if (abs(targetDurationMs - candDuration) > MAX_DURATION_DIFF_MS) return -1.0
        }

        val titleScore = tokenSimilarity(targetTitle, candTitle)
        if (titleScore < 0.65) return -1.0

        val artistScore = if (targetArtist.isBlank() || candArtist.isBlank()) {
            0.5
        } else {
            val direct = tokenSimilarity(targetArtist, candArtist)
            val contains = if (candArtist.contains(targetArtist) || targetArtist.contains(candArtist)) 0.9 else 0.0
            maxOf(direct, contains)
        }
        if (targetArtist.isNotBlank() && candArtist.isNotBlank() && artistScore < 0.45) {
            return -1.0
        }

        val durationBonus = if (targetDurationMs > 0L && candDuration > 0L) {
            val diff = abs(targetDurationMs - candDuration)
            (1.0 - (diff.toDouble() / MAX_DURATION_DIFF_MS)).coerceIn(0.0, 1.0) * 0.15
        } else {
            0.0
        }
        val losslessBonus = if (candidate.isHiResOrLossless) 0.10 else 0.0
        return titleScore * 0.55 + artistScore * 0.30 + durationBonus + losslessBonus
    }

    internal fun normalizeTitle(raw: String): String {
        var s = raw
        s = NOISE_PARENS.replace(s, " ")
        s = FEAT_SUFFIX.replace(s, " ")
        s = NON_ALNUM.replace(s.lowercase(), " ")
        return MULTI_SPACE.replace(s, " ").trim()
    }

    internal fun normalizeArtist(raw: String): String {
        val cleaned = raw
            .replace(" - Topic", "", ignoreCase = true)
            .replace("VEVO", "", ignoreCase = true)
        val s = NON_ALNUM.replace(cleaned.lowercase(), " ")
        return MULTI_SPACE.replace(s, " ").trim()
    }

    private fun variantFlags(raw: String): Set<String> {
        val lower = raw.lowercase()
        return VARIANT_TAGS.filterTo(mutableSetOf()) { tag ->
            Regex("""\b${Regex.escape(tag)}\b""").containsMatchIn(lower)
        }
    }

    private fun tokenSimilarity(a: String, b: String): Double {
        if (a == b) return 1.0
        val tokensA = a.split(' ').filter { it.isNotEmpty() }.toSet()
        val tokensB = b.split(' ').filter { it.isNotEmpty() }.toSet()
        if (tokensA.isEmpty() || tokensB.isEmpty()) return 0.0
        val inter = tokensA.intersect(tokensB).size.toDouble()
        val union = tokensA.union(tokensB).size.toDouble()
        return inter / union
    }

    private const val MIN_ACCEPT_SCORE = 0.62
}
