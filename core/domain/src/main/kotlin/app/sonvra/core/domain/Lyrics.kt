package app.sonvra.core.domain

/** Metadata sent to a lyrics provider. [durationMs] is 0 when the length is unknown. */
data class LyricsQuery(
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationMs: Long = 0L,
    val sourceId: String = "",
    val trackId: String = "",
)

/** One timed line. [timeMs] is measured from the start of the recording. */
data class LyricLine(
    val timeMs: Long,
    val text: String,
)

/**
 * Lyrics for one track. A result is either timed ([lines] sorted by time) or
 * plain ([plainText]); providers may supply both. [instrumental] means the
 * provider explicitly reports no vocals, which is not the same as "not found".
 */
data class Lyrics(
    val lines: List<LyricLine> = emptyList(),
    val plainText: String? = null,
    val instrumental: Boolean = false,
    val providerId: String = "",
) {
    val hasSyncedLines: Boolean get() = lines.isNotEmpty()
    val isEmpty: Boolean get() = lines.isEmpty() && plainText.isNullOrBlank() && !instrumental
}

/** Query used when searching instead of an exact match. */
data class LyricsCandidate(
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationMs: Long = 0L,
    val lyrics: Lyrics,
)

sealed interface LyricsProviderResult {
    data class Found(val lyrics: Lyrics) : LyricsProviderResult
    data object NotFound : LyricsProviderResult

    /** The provider asked us to slow down. [retryAfterMs] is 0 when unknown. */
    data class RateLimited(val retryAfterMs: Long = 0L) : LyricsProviderResult

    data class Failure(val message: String) : LyricsProviderResult
}

/**
 * A lyrics backend. Implementations must not throw for ordinary failures:
 * map HTTP 404 to [LyricsProviderResult.NotFound], 429 to
 * [LyricsProviderResult.RateLimited], and everything else to
 * [LyricsProviderResult.Failure].
 */
interface LyricsProvider {
    val id: String

    /** Lower numbers are queried first. */
    val priority: Int get() = 100

    suspend fun lookup(query: LyricsQuery): LyricsProviderResult
}

sealed interface LyricsResult {
    data class Success(val lyrics: Lyrics, val fromCache: Boolean) : LyricsResult

    /** The provider answered but has nothing for this track. */
    data object NotFound : LyricsResult

    /** The user turned online lyrics off and nothing is cached. */
    data object Disabled : LyricsResult

    data class Failure(val message: String) : LyricsResult
}

/**
 * Local-first lyrics access. [cached] emits cache changes for the Now Playing
 * screen; [load] reads cache first and only then asks a provider (when online
 * lookup is enabled).
 */
interface LyricsRepository {
    fun cached(track: Track): kotlinx.coroutines.flow.Flow<Lyrics?>

    suspend fun load(track: Track, forceRefresh: Boolean = false): LyricsResult

    suspend fun clearCache()
}
