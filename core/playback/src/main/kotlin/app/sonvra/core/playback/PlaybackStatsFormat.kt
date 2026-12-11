package app.sonvra.core.playback

/** Decoder-reported MIME, i.e. the stream has already been decoded to PCM. */
private const val AUDIO_RAW_MIME = "audio/raw"

/**
 * Readable codec name for the player pill. Media3 often reports only a
 * container MIME, so both the decoder string and the requested source codec
 * are accepted and normalised here instead of in the UI.
 */
fun PlaybackStats.codecLabel(losslessLabel: String): String? {
    if (lossless) return losslessLabel
    return codecName(codec ?: mimeType)
}

/**
 * Keeps the decoder's codec string when it has one and falls back to the
 * source's codec otherwise, unless the decoder already reports raw PCM: a
 * decoded stream is not the codec that was requested.
 */
internal fun resolveCodec(
    formatCodecs: String?,
    formatMimeType: String?,
    sourceCodec: String?,
): String? {
    formatCodecs?.takeIf { it.isNotBlank() }?.let { return it }
    if (formatMimeType == AUDIO_RAW_MIME) return null
    return sourceCodec?.takeIf { it.isNotBlank() }
}

private fun codecName(raw: String?): String? {
    val value = raw?.takeIf { it.isNotBlank() } ?: return null
    val lower = value.lowercase()
    return when {
        "opus" in lower -> "Opus"
        "flac" in lower -> "FLAC"
        "alac" in lower -> "ALAC"
        "mp4a" in lower || "aac" in lower || "latm" in lower || "mp4" in lower -> "AAC"
        "mpeg" in lower || "mp3" in lower -> "MP3"
        "vorbis" in lower -> "Vorbis"
        "pcm" in lower -> "PCM"
        "webm" in lower || "ogg" in lower || "matroska" in lower -> null
        else -> value.uppercase()
    }
}
