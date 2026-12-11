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

/** The four listening levels the app exposes. A source reports what it can do. */
enum class QualityLevel {
    LOSSLESS,
    HIGH,
    MEDIUM,
    LOW,
}

/**
 * What a source says it can do. Playback never assumes a capability that is
 * not declared here, and a missing lossless flag greys the option out rather
 * than letting a lossy stream be labelled lossless.
 */
data class SourceCapabilities(
    val search: Boolean = true,
    val browse: Boolean = true,
    val stream: Boolean = true,
    val coverArt: Boolean = true,
    val starring: Boolean = false,
    val lossless: Boolean = false,
    val download: Boolean = false,
    val librarySync: Boolean = false,
    val playlistImport: Boolean = false,
    /** Best lossy bitrate the source promises, when it can be named. */
    val maxBitrateKbps: Int? = null,
) {
    companion object {
        val LOCAL = SourceCapabilities(
            browse = false,
            coverArt = false,
            starring = true,
            lossless = true,
        )
    }
}

/** Source kinds the app can add at runtime, plus the two built-ins. */
enum class SourceType {
    SUBSONIC,
    YOUTUBE_MUSIC,
    ADDON,
    JIOSAAVN,
    LOCAL,
    DEBUG,
}

/**
 * Reachability and credentials, as distinct states: a server that is down is
 * worth retrying and worth leaving enabled, one that refused the credentials
 * is neither. Rendering both as "offline" sends people to re-type a password
 * that was never wrong.
 */
sealed interface SourceHealth {
    data class Ok(val detail: String? = null) : SourceHealth
    data class Unreachable(val reason: String) : SourceHealth
    data class Rejected(val reason: String) : SourceHealth

    val isOk: Boolean get() = this is Ok
}

/** Everything that can go wrong at a source boundary. */
sealed class SourceError {
    abstract val detail: String?

    data class Timeout(override val detail: String? = null) : SourceError()
    data class Network(override val detail: String? = null) : SourceError()
    data class Unauthorized(override val detail: String? = null) : SourceError()
    data class Forbidden(override val detail: String? = null) : SourceError()
    data class Server(val code: Int, override val detail: String? = null) : SourceError()
    data class MalformedResponse(override val detail: String? = null) : SourceError()
    data class Unsupported(override val detail: String? = null) : SourceError()
    data class InvalidUrl(override val detail: String? = null) : SourceError()
    data class InvalidInput(override val detail: String? = null) : SourceError()
    data class Certificate(override val detail: String? = null) : SourceError()
    data class Unavailable(override val detail: String? = null) : SourceError()
    data class Cancelled(override val detail: String? = null) : SourceError()
}

/**
 * Result of talking to a source. [Missing] is not a failure: a catalogue
 * saying "no such track" is a normal answer and must not be logged as one.
 */
sealed interface SourceResult<out T> {
    data class Success<T>(val value: T) : SourceResult<T>
    data class Missing(val what: String) : SourceResult<Nothing>
    data class Failed(val error: SourceError) : SourceResult<Nothing>
}

fun <T> SourceResult<T>.valueOrNull(): T? = (this as? SourceResult.Success)?.value

data class SearchPage(
    val tracks: List<Track>,
    val nextCursor: String? = null,
)

enum class BrowseKind {
    ROOT,
    ARTISTS,
    ALBUMS,
    PLAYLISTS,
    ARTIST,
    ALBUM,
    PLAYLIST,
}

/** A node in a source's browse tree; [id] is the source's own id for it. */
data class BrowseNode(val kind: BrowseKind, val id: String? = null)

data class SourcePlaylist(
    val id: String,
    val name: String,
    val trackCount: Int = 0,
    val artworkUri: String? = null,
)

data class BrowsePage(
    val title: String? = null,
    val artists: List<Artist> = emptyList(),
    val albums: List<Album> = emptyList(),
    val playlists: List<SourcePlaylist> = emptyList(),
    val tracks: List<Track> = emptyList(),
)

/**
 * A resolved stream plus the facts the stats sheet shows. [transcoded] is true
 * only when the server was asked to transcode; it is never guessed from the
 * requested level alone by the caller.
 */
data class StreamHandle(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val mimeType: String? = null,
    val codec: String? = null,
    val bitrateKbps: Int? = null,
    val sampleRateHz: Int? = null,
    val bitDepth: Int? = null,
    val lossless: Boolean = false,
    val transcoded: Boolean = false,
    val durationMs: Long? = null,
    val sourceName: String = "",
)

/** One configured source. Secrets are not part of this model. */
data class SourceConfig(
    val id: String,
    val type: SourceType,
    val displayName: String,
    val serverUrl: String,
    val username: String,
    val enabled: Boolean = true,
    val priority: Int = 0,
    val allowSelfSigned: Boolean = false,
    val allowCleartext: Boolean = false,
    val certificatePin: String? = null,
    val health: SourceHealth = SourceHealth.Unreachable("Not checked yet"),
    val lastCheckedAtMs: Long = 0L,
    val createdAtMs: Long = 0L,
)

/** Search results from one source, labelled so merged lists stay attributable. */
data class SourceSearchGroup(
    val sourceId: String,
    val sourceName: String,
    val sourceType: SourceType,
    val tracks: List<Track>,
    val error: SourceError? = null,
)

/** A remotely catalogueued album or single, resolved later into [SourceAlbumDetail]. */
data class SourceAlbum(
    val id: String,
    val title: String,
    val artist: String,
    val artworkUri: String? = null,
    val trackCount: Int = 0,
    /** "Album", "Single"… only when the source actually says so. */
    val releaseType: String? = null,
)

data class SourceAlbumDetail(
    val album: SourceAlbum,
    val tracks: List<Track>,
)

interface MusicSource {
    /** Configured instance id, unique across the app. */
    val id: String
    val type: SourceType
    val displayName: String
    val capabilities: SourceCapabilities

    suspend fun health(): SourceHealth

    /**
     * Optional cheap warm-up run off the main thread at app start. Sources
     * that cache a client version or handshake override it; most do nothing.
     */
    suspend fun warmUp() {}

    suspend fun search(
        query: String,
        limit: Int = 25,
        cursor: String? = null,
    ): SourceResult<SearchPage>

    suspend fun browse(node: BrowseNode): SourceResult<BrowsePage>

    suspend fun stream(track: Track, level: QualityLevel): SourceResult<StreamHandle>

    suspend fun coverArt(coverArtId: String, sizePx: Int? = null): SourceResult<ByteArray>

    suspend fun star(trackId: String, starred: Boolean): SourceResult<Unit>

    /**
     * Optional discovery extensions. A source that cannot provide them returns
     * [SourceError.Unsupported], so the Home feed simply omits the shelf instead
     * of showing an empty or fake one.
     */
    suspend fun mix(seedTrackId: String, limit: Int = 20): SourceResult<List<Track>> =
        SourceResult.Failed(SourceError.Unsupported("Mix"))

    suspend fun searchAlbums(query: String, limit: Int = 10): SourceResult<List<SourceAlbum>> =
        SourceResult.Failed(SourceError.Unsupported("Album search"))

    suspend fun albumDetail(albumId: String): SourceResult<SourceAlbumDetail> =
        SourceResult.Failed(SourceError.Unsupported("Album detail"))
}

interface MusicRepository {
    /**
     * Fan-out search over every enabled source, in priority order. A failing
     * source contributes a labelled error, never an empty silent failure.
     */
    suspend fun searchAll(query: String, limit: Int = 25): List<SourceSearchGroup>

    /** Resolves only through the track's own source; never substitutes audio. */
    suspend fun resolve(
        track: Track,
        level: QualityLevel? = null,
        forceRefresh: Boolean = false,
    ): SourceResult<StreamHandle>

    suspend fun browse(sourceId: String, node: BrowseNode): SourceResult<BrowsePage>

    suspend fun coverArt(
        sourceId: String,
        artworkId: String,
        sizePx: Int? = null,
    ): SourceResult<ByteArray>

    suspend fun star(track: Track, starred: Boolean): SourceResult<Unit>

    /** Display names for every source that exists, enabled or not. */
    suspend fun sourceNames(): Map<String, String>

    /** Configured type for a source id, when it still exists. */
    suspend fun sourceType(sourceId: String): SourceType?
}

/**
 * Remote artwork is referenced as `sonvra-source://<sourceId>/<artworkId>`,
 * never as a URL carrying a token. The image loader turns this back into an
 * authenticated fetch at display time, so nothing secret is persisted.
 */
object SourceArtwork {
    const val SCHEME = "sonvra-source"

    fun uri(sourceId: String, artworkId: String): String =
        "$SCHEME://$sourceId/${encode(artworkId)}"

    fun parse(uri: String): Reference? {
        val parsed = runCatching { java.net.URI(uri) }.getOrNull() ?: return null
        if (parsed.scheme != SCHEME) return null
        val sourceId = parsed.authority?.takeIf { it.isNotBlank() } ?: return null
        val artworkId = parsed.path?.removePrefix("/")?.takeIf { it.isNotBlank() } ?: return null
        return Reference(sourceId, decode(artworkId))
    }

    data class Reference(val sourceId: String, val artworkId: String)

    private fun encode(value: String): String =
        java.net.URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun decode(value: String): String =
        runCatching { java.net.URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
}

enum class UrlProblem {
    BLANK,
    MALFORMED,
    UNSUPPORTED_SCHEME,
    MISSING_HOST,
    HAS_CREDENTIALS,
}

sealed interface UrlCheck {
    data class Ok(val normalized: String, val cleartext: Boolean) : UrlCheck
    data class Invalid(val problem: UrlProblem) : UrlCheck
}

/**
 * Pure URL validation, shared by the editor and the client. A base URL may
 * carry a path (`https://host/subsonic`) but never user-info, a query or a
 * fragment: credentials belong in a field, and a fragment is meaningless.
 */
object SourceUrl {
    fun validate(raw: String): UrlCheck {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return UrlCheck.Invalid(UrlProblem.BLANK)
        val uri = runCatching { java.net.URI(trimmed) }.getOrNull()
            ?: return UrlCheck.Invalid(UrlProblem.MALFORMED)
        val scheme = uri.scheme?.lowercase() ?: return UrlCheck.Invalid(UrlProblem.MALFORMED)
        if (scheme != "http" && scheme != "https") {
            return UrlCheck.Invalid(UrlProblem.UNSUPPORTED_SCHEME)
        }
        if (uri.host.isNullOrBlank()) return UrlCheck.Invalid(UrlProblem.MISSING_HOST)
        if (!uri.rawUserInfo.isNullOrEmpty()) return UrlCheck.Invalid(UrlProblem.HAS_CREDENTIALS)
        if (uri.rawQuery != null || uri.rawFragment != null) {
            return UrlCheck.Invalid(UrlProblem.MALFORMED)
        }
        return UrlCheck.Ok(normalized = trimmed.trimEnd('/'), cleartext = scheme == "http")
    }
}

/** Chooses the level actually used; a lossy source is never asked for lossless. */
object QualitySelection {

    fun available(level: QualityLevel, capabilities: SourceCapabilities): Boolean =
        level != QualityLevel.LOSSLESS || capabilities.lossless

    fun effective(requested: QualityLevel, capabilities: SourceCapabilities): QualityLevel =
        if (requested == QualityLevel.LOSSLESS && !capabilities.lossless) {
            QualityLevel.HIGH
        } else {
            requested
        }
}

/**
 * Optional capability for sources (such as HTTP lossless addons or JioSaavn)
 * that can substitute a higher-quality recording for a track from another
 * catalogue (for example YouTube Music) by strictly matching title, artist,
 * and duration.
 */
interface StreamMatchSource : MusicSource {
    suspend fun resolveMatch(
        track: Track,
        level: QualityLevel,
    ): SourceResult<StreamHandle>
}
