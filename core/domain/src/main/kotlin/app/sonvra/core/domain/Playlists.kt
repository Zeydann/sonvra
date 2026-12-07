package app.sonvra.core.domain

/** A user playlist. Artwork is a collage of up to four track covers. */
data class Playlist(
    val id: Long,
    val name: String,
    val trackCount: Int = 0,
    val totalDurationMs: Long = 0L,
    val coverArtworkUris: List<String> = emptyList(),
    val updatedAtMs: Long = 0L,
    /** Present when this playlist was imported from a remote service. */
    val remote: PlaylistRemoteInfo? = null,
)

/**
 * One playlist entry. [track] always has enough metadata to render, even when
 * the source no longer has the file; [isAvailable] says whether it can play.
 */
data class PlaylistTrack(
    val entryId: Long,
    val playlistId: Long,
    val track: Track,
    val position: Int,
    val isAvailable: Boolean,
)

enum class PlaylistAddResult {
    ADDED,
    ALREADY_PRESENT,
}

/** Everything needed to reverse a delete while the snackbar is visible. */
data class DeletedPlaylist(
    val name: String,
    val entries: List<PlaylistTrack>,
)

/**
 * Playlists are keyed by (sourceId, sourceTrackId), never by a local media id,
 * so remote and imported tracks can use the same tables later.
 */
interface PlaylistRepository {
    fun playlists(): kotlinx.coroutines.flow.Flow<List<Playlist>>
    fun playlist(id: Long): kotlinx.coroutines.flow.Flow<Playlist?>
    fun tracks(playlistId: Long): kotlinx.coroutines.flow.Flow<List<PlaylistTrack>>

    suspend fun create(name: String): Long
    suspend fun rename(id: Long, name: String)
    suspend fun delete(id: Long): DeletedPlaylist?
    suspend fun restore(deleted: DeletedPlaylist): Long

    suspend fun addTracks(playlistId: Long, tracks: List<Track>): PlaylistAddResult
    suspend fun removeEntry(entryId: Long)
    suspend fun moveEntry(playlistId: Long, from: Int, to: Int)

    /**
     * Creates a playlist from a resolved review, preserving remote order and
     * deduplicating by (sourceId, trackId). [remote] is stored so the same
     * playlist can be updated later.
     */
    suspend fun createImported(
        name: String,
        remote: PlaylistRemoteInfo,
        tracks: List<Track>,
    ): ImportedPlaylist

    /** Null when the playlist has no remote origin (or was deleted). */
    fun remoteInfo(playlistId: Long): kotlinx.coroutines.flow.Flow<PlaylistRemoteInfo?>

    /**
     * One-way refresh from the remote service. [KEEP_MINE] never removes a
     * local row; [REPLACE_FROM_REMOTE] makes remote order and membership win.
     */
    suspend fun resync(
        playlistId: Long,
        remote: PlaylistRemoteInfo,
        tracks: List<Track>,
        mode: ResyncMode,
    ): ImportedPlaylist
}

/**
 * Records qualified plays so Recents and "most played" are real, not guessed.
 * The whole [Track] is passed so a remote entry can be rendered offline from
 * its own metadata snapshot.
 */
interface PlayHistoryRepository {
    suspend fun recordPlay(track: Track)

    /** Played tracks from every source, newest first. */
    fun recent(limit: Int): kotlinx.coroutines.flow.Flow<List<Track>>
}
