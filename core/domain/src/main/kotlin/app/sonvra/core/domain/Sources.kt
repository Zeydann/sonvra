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
