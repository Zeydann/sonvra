package app.sonvra.core.domain

/**
 * The one place a review is turned into Room rows. Both import routes share it
 * so ordering, dedupe and the "skipped" count cannot drift between them.
 */
class PlaylistImportWriter(private val repository: PlaylistRepository) {

    suspend fun importNew(
        name: String,
        review: PlaylistImportReview,
        onProgress: (PlaylistImportProgress) -> Unit = {},
    ): SourceResult<ImportedPlaylist> {
        val tracks = review.importableTracks
        if (tracks.isEmpty()) {
            return SourceResult.Failed(SourceError.InvalidInput("Nothing to import"))
        }
        onProgress(PlaylistImportProgress.Writing(0, tracks.size))
        val created = repository.createImported(
            name = name,
            remote = review.remoteInfo(),
            tracks = tracks,
        )
        onProgress(PlaylistImportProgress.Writing(tracks.size, tracks.size))
        return SourceResult.Success(
            created.copy(
                skipped = created.skipped + review.notFoundCount,
                uncertain = review.uncertainCount,
            ),
        )
    }

    suspend fun resync(
        review: PlaylistImportReview,
        playlistId: Long,
        mode: ResyncMode,
        onProgress: (PlaylistImportProgress) -> Unit = {},
    ): SourceResult<ImportedPlaylist> {
        val tracks = review.importableTracks
        onProgress(PlaylistImportProgress.Writing(0, tracks.size))
        val updated = repository.resync(
            playlistId = playlistId,
            remote = review.remoteInfo(),
            tracks = tracks,
            mode = mode,
        )
        onProgress(PlaylistImportProgress.Writing(tracks.size, tracks.size))
        return SourceResult.Success(
            updated.copy(
                skipped = updated.skipped + review.notFoundCount,
                uncertain = review.uncertainCount,
            ),
        )
    }

    private fun PlaylistImportReview.remoteInfo(): PlaylistRemoteInfo = PlaylistRemoteInfo(
        source = source.name,
        remotePlaylistId = remotePlaylistId,
        lastSyncedAtMs = System.currentTimeMillis(),
    )
}
