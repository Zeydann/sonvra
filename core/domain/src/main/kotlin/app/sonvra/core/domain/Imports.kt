package app.sonvra.core.domain

/** Which route a playlist came from. */
enum class ImportSource {
    YOUTUBE_ACCOUNT,
    YOUTUBE_PUBLIC_LINK,
    YOUTUBE_MUSIC_WEB,
    SPOTIFY_LINK,
}

/** One playlist the user can pick, without its tracks. */
data class RemotePlaylistSummary(
    val id: String,
    val title: String,
    val trackCount: Int = 0,
    val artworkUri: String? = null,
)

/**
 * A remote entry is never silently dropped: it is either playable, kept with
 * a caveat, or reported with a reason. [UNCERTAIN] means the metadata was
 * incomplete (for example a missing category) but the video id is usable.
 */
enum class ImportMatchStatus {
    MATCHED,
    UNCERTAIN,
    NOT_FOUND,
}

enum class ImportSkipReason {
    UNAVAILABLE,
    NOT_MUSIC,
    PRIVATE,
    DELETED,
    MALFORMED,
}

/** One row of the review sheet, in remote order. */
data class ImportReviewItem(
    val position: Int,
    val videoId: String,
    val title: String,
    val artist: String,
    val durationMs: Long = 0L,
    val artworkUri: String? = null,
    val status: ImportMatchStatus = ImportMatchStatus.MATCHED,
    val reason: ImportSkipReason? = null,
    /** Non-null for [ImportMatchStatus.MATCHED] and [ImportMatchStatus.UNCERTAIN]. */
    val track: Track? = null,
)

/**
 * A whole remote playlist resolved against the local source. Nothing is
 * written until the caller confirms this review.
 */
data class PlaylistImportReview(
    val source: ImportSource,
    val remotePlaylistId: String,
    val title: String,
    val description: String? = null,
    val artworkUri: String? = null,
    val items: List<ImportReviewItem> = emptyList(),
) {
    val matchedCount: Int get() = items.count { it.status == ImportMatchStatus.MATCHED }
    val uncertainCount: Int get() = items.count { it.status == ImportMatchStatus.UNCERTAIN }
    val notFoundCount: Int get() = items.count { it.status == ImportMatchStatus.NOT_FOUND }

    /** Matched and uncertain rows, in remote order, deduplicated by id. */
    val importableTracks: List<Track>
        get() {
            val seen = mutableSetOf<String>()
            return items.asSequence()
                .filter { it.status != ImportMatchStatus.NOT_FOUND }
                .mapNotNull { it.track }
                .filter { seen.add("${it.sourceId}\u0000${it.id}") }
                .toList()
        }
}

/** Coarse progress, enough for a determinate bar without inventing precision. */
sealed interface PlaylistImportProgress {
    data class Fetching(
        val page: Int,
        val items: Int,
        val total: Int? = null,
    ) : PlaylistImportProgress

    data class Matching(val done: Int, val total: Int) : PlaylistImportProgress

    data class Writing(val done: Int, val total: Int) : PlaylistImportProgress
}

sealed interface PlaylistImportOutcome {
    data class Ready(val review: PlaylistImportReview) : PlaylistImportOutcome
    data class Imported(val summary: ImportedPlaylist) : PlaylistImportOutcome
    data object Cancelled : PlaylistImportOutcome
    data class Failed(val error: SourceError) : PlaylistImportOutcome
}

data class ImportedPlaylist(
    val localPlaylistId: Long,
    val added: Int,
    val skipped: Int,
    val uncertain: Int = 0,
    val alreadyPresent: Int = 0,
    val removed: Int = 0,
)

enum class ResyncMode {
    /** Local order and local edits stay; only new remote rows are appended. */
    KEEP_MINE,

    /** The remote order wins; local extra rows are removed. */
    REPLACE_FROM_REMOTE,
}

data class PlaylistRemoteInfo(
    val source: String,
    val remotePlaylistId: String,
    val lastSyncedAtMs: Long = 0L,
)

/**
 * A playlist that can be reviewed and then written through
 * [PlaylistRepository]. Implementations only talk to their service; they never
 * touch Room directly, so the dedupe and ordering rules stay in one place.
 */
interface PlaylistImporter {
    val kind: ImportSource

    /** Only the account importer can enumerate the user's own playlists. */
    val canListAccountPlaylists: Boolean

    suspend fun listPlaylists(): SourceResult<List<RemotePlaylistSummary>>

    suspend fun review(
        remotePlaylistId: String,
        onProgress: (PlaylistImportProgress) -> Unit = {},
    ): SourceResult<PlaylistImportReview>

    suspend fun importNew(
        review: PlaylistImportReview,
        name: String,
        onProgress: (PlaylistImportProgress) -> Unit = {},
    ): SourceResult<ImportedPlaylist>

    suspend fun resync(
        review: PlaylistImportReview,
        playlistId: Long,
        mode: ResyncMode,
        onProgress: (PlaylistImportProgress) -> Unit = {},
    ): SourceResult<ImportedPlaylist>
}
