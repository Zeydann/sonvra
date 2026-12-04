package app.sonvra.core.domain

/** A user playlist. Artwork is a collage of up to four track covers. */
data class Playlist(
    val id: Long,
    val name: String,
    val trackCount: Int = 0,
    val totalDurationMs: Long = 0L,
    val coverArtworkUris: List<String> = emptyList(),
    val updatedAtMs: Long = 0L,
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
}

/** Records starts so "most played" is real, not guessed. */
interface PlayHistoryRepository {
    suspend fun recordPlay(sourceId: String, sourceTrackId: String)
}
