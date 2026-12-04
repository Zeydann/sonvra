package app.sonvra.core.domain

/** Source id for audio files already stored on the device. */
const val LOCAL_SOURCE_ID = "local"

/** A playable track. Stream location is resolved lazily by [MusicSource]. */
data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val albumId: String? = null,
    val durationMs: Long = 0L,
    val artworkUri: String? = null,
    val mimeType: String? = null,
    val sourceId: String = "",
    val isFavorite: Boolean = false,
    val dateAddedSeconds: Long = 0L,
    val playCount: Int = 0,
    val lastPlayedAtMs: Long = 0L,
)

/** A resolved stream. [lossless] reports what the source actually returns. */
data class Stream(
    val url: String,
    val mimeType: String? = null,
    val lossless: Boolean = false,
)

enum class Quality {
    BEST,
    LOSSLESS,
}

enum class SourceHealth {
    OK,
    UNREACHABLE,
    REJECTED,
}

/**
 * Contract every music source implements. A null [stream] means "no copy here",
 * so the caller can move on to the next source without treating it as an error.
 */
interface MusicSource {
    val id: String
    val displayName: String
    val canServeLossless: Boolean

    suspend fun health(): SourceHealth
    suspend fun search(query: String, limit: Int = 25): List<Track>
    suspend fun stream(trackId: String, quality: Quality = Quality.BEST): Stream?
}

interface MusicRepository {
    suspend fun search(query: String, limit: Int = 25): List<Track>
    suspend fun resolve(track: Track, quality: Quality = Quality.BEST): Stream?
}
