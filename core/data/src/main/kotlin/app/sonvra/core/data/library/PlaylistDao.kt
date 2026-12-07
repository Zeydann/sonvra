package app.sonvra.core.data.library

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaylistDao {

    @Query(
        "SELECT p.id AS id, p.name AS name, COUNT(e.id) AS trackCount, " +
            "COALESCE(SUM(e.durationMs), 0) AS totalDurationMs, p.updatedAtMs AS updatedAtMs, " +
            "p.remoteSource AS remoteSource, p.remotePlaylistId AS remotePlaylistId, " +
            "p.lastSyncedAtMs AS lastSyncedAtMs " +
            "FROM playlists p LEFT JOIN playlist_tracks e ON e.playlistId = p.id " +
            "GROUP BY p.id ORDER BY p.updatedAtMs DESC, p.name COLLATE NOCASE",
    )
    fun observeSummaries(): Flow<List<PlaylistSummaryRow>>

    @Query(
        "SELECT p.id AS id, p.name AS name, COUNT(e.id) AS trackCount, " +
            "COALESCE(SUM(e.durationMs), 0) AS totalDurationMs, p.updatedAtMs AS updatedAtMs, " +
            "p.remoteSource AS remoteSource, p.remotePlaylistId AS remotePlaylistId, " +
            "p.lastSyncedAtMs AS lastSyncedAtMs " +
            "FROM playlists p LEFT JOIN playlist_tracks e ON e.playlistId = p.id " +
            "WHERE p.id = :playlistId GROUP BY p.id",
    )
    fun observeSummary(playlistId: Long): Flow<PlaylistSummaryRow?>

    @Query(
        "SELECT playlistId, artworkUri FROM playlist_tracks " +
            "WHERE artworkUri IS NOT NULL AND artworkUri != '' " +
            "ORDER BY playlistId, position",
    )
    fun observeArtworks(): Flow<List<PlaylistArtworkRow>>

    @Query("SELECT * FROM playlists WHERE id = :id")
    suspend fun playlistById(id: Long): PlaylistEntity?

    @Query("SELECT * FROM playlists WHERE nameKey = :nameKey AND id != :excludeId LIMIT 1")
    suspend fun findByKey(nameKey: String, excludeId: Long = 0L): PlaylistEntity?

    @Query("SELECT * FROM playlists ORDER BY nameKey")
    suspend fun allPlaylists(): List<PlaylistEntity>

    @Insert
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Update
    suspend fun updatePlaylist(playlist: PlaylistEntity)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deletePlaylist(id: Long)

    @Query("SELECT * FROM playlist_tracks WHERE playlistId = :playlistId ORDER BY position")
    fun observeEntries(playlistId: Long): Flow<List<PlaylistTrackEntity>>

    @Query("SELECT * FROM playlist_tracks WHERE playlistId = :playlistId ORDER BY position")
    suspend fun entriesOnce(playlistId: Long): List<PlaylistTrackEntity>

    @Query(
        "SELECT playlistId FROM playlist_tracks " +
            "WHERE sourceId = :sourceId AND sourceTrackId = :sourceTrackId",
    )
    fun observePlaylistIdsContaining(
        sourceId: String,
        sourceTrackId: String,
    ): Flow<List<Long>>

    @Query(
        "SELECT EXISTS(SELECT 1 FROM playlist_tracks WHERE playlistId = :playlistId " +
            "AND sourceId = :sourceId AND sourceTrackId = :sourceTrackId)",
    )
    suspend fun contains(playlistId: Long, sourceId: String, sourceTrackId: String): Boolean

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertEntries(entries: List<PlaylistTrackEntity>): List<Long>

    @Query("SELECT COALESCE(MAX(position), -1) FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun maxPosition(playlistId: Long): Int

    @Query("SELECT playlistId FROM playlist_tracks WHERE id = :entryId")
    suspend fun playlistIdOfEntry(entryId: Long): Long?

    @Query("DELETE FROM playlist_tracks WHERE id = :entryId")
    suspend fun deleteEntry(entryId: Long)

    @Query("UPDATE playlist_tracks SET position = :position WHERE id = :entryId")
    suspend fun updateEntryPosition(entryId: Long, position: Int)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun clearEntries(playlistId: Long)

    /** Clear-and-insert in one transaction so a killed process cannot lose a playlist. */
    @Transaction
    suspend fun replaceEntries(playlistId: Long, entries: List<PlaylistTrackEntity>) {
        clearEntries(playlistId)
        insertEntries(entries)
    }

    @Query(
        "UPDATE playlists SET remoteSource = :source, remotePlaylistId = :remoteId, " +
            "lastSyncedAtMs = :syncedAtMs WHERE id = :playlistId",
    )
    suspend fun setRemote(
        playlistId: Long,
        source: String,
        remoteId: String,
        syncedAtMs: Long,
    )

    @Query("UPDATE playlists SET updatedAtMs = :updatedAtMs WHERE id = :playlistId")
    suspend fun touch(playlistId: Long, updatedAtMs: Long)
}
