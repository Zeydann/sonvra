package app.sonvra.core.domain

/** Progress of a library sync, reported page by page. */
data class SyncProgress(
    val tracks: Int = 0,
    val albums: Int = 0,
    val artists: Int = 0,
    val done: Boolean = false,
)

data class SyncSummary(
    val tracks: Int,
    val albums: Int,
    val artists: Int,
)

/**
 * A source that can mirror its catalogue into the local cache. Optional: a
 * source that does not advertise `capabilities.librarySync` is never asked.
 */
interface LibrarySyncProvider {
    suspend fun sync(onProgress: (SyncProgress) -> Unit): SourceResult<SyncSummary>
}

data class ImportedPlaylist(
    val localPlaylistId: Long,
    val added: Int,
    val skipped: Int,
)

/**
 * A source whose playlists can become Sonvra playlists. Optional, and reserved
 * for a later milestone; the contract exists so callers never need a cast.
 */
interface PlaylistImporter {
    suspend fun importPlaylist(remotePlaylistId: String): SourceResult<ImportedPlaylist>
}
