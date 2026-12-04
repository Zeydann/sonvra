package app.sonvra.core.data.library

/**
 * Reports what a container actually is. Only containers that carry samples
 * without lossy compression are listed here; anything unknown is treated as
 * lossy so the UI never overstates quality.
 */
object LosslessFormats {

    private val LOSSLESS_MIME_TYPES = setOf(
        "audio/flac",
        "audio/x-flac",
        "audio/alac",
        "audio/x-alac",
        "audio/wav",
        "audio/x-wav",
        "audio/wave",
        "audio/aiff",
        "audio/x-aiff",
        "audio/ape",
        "audio/x-ape",
        "audio/wavpack",
        "audio/x-wavpack",
        "audio/dsd",
        "audio/x-dsd",
        "audio/x-dsf",
        "audio/x-dff",
    )

    fun isLossless(mimeType: String?): Boolean =
        mimeType?.trim()?.lowercase() in LOSSLESS_MIME_TYPES

    fun mimeTypeForFileName(fileName: String): String? =
        when (fileName.substringAfterLast('.', "").lowercase()) {
            "flac" -> "audio/flac"
            "wav" -> "audio/wav"
            "aif", "aiff" -> "audio/aiff"
            "ape" -> "audio/ape"
            "wv" -> "audio/wavpack"
            "dsf" -> "audio/x-dsf"
            "dff" -> "audio/x-dff"
            else -> null
        }
}
