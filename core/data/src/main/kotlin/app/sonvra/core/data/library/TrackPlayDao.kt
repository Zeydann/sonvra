package app.sonvra.core.data.library

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface TrackPlayDao {

    @Query(
        "SELECT * FROM track_play_stats WHERE sourceId = :sourceId " +
            "AND sourceTrackId = :sourceTrackId",
    )
    suspend fun stats(sourceId: String, sourceTrackId: String): TrackPlayEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(stats: TrackPlayEntity)

    @Query(
        "SELECT * FROM track_play_stats WHERE sourceId = :sourceId " +
            "AND sourceTrackId = :sourceTrackId",
    )
    fun observeStats(sourceId: String, sourceTrackId: String): kotlinx.coroutines.flow.Flow<TrackPlayEntity?>

    /**
     * `rowid` breaks ties: two plays can land in the same millisecond, and the
     * upsert replaces the row, so the later play is the newer one.
     */
    @Query(
        "SELECT s.* FROM track_play_stats s " +
            "LEFT JOIN library_tracks t " +
            "ON s.sourceId = 'local' AND s.sourceTrackId = t.id " +
            "WHERE s.sourceId != 'local' OR t.id IS NOT NULL " +
            "ORDER BY s.lastPlayedAtMs DESC, s.rowid DESC LIMIT :limit",
    )
    suspend fun recentPlays(limit: Int): List<TrackPlayEntity>

    /**
     * Recents across every source. Local rows must still exist in `library_tracks`;
     * remote rows fall back to the snapshot written when the play was recorded.
     */
    @Query(
        "SELECT s.sourceId AS sourceId, s.sourceTrackId AS sourceTrackId, " +
            "COALESCE(NULLIF(t.title, ''), s.title, '') AS title, " +
            "COALESCE(NULLIF(t.artist, ''), s.artist, '') AS artist, " +
            "COALESCE(t.album, s.album) AS album, " +
            "CASE WHEN t.id IS NOT NULL THEN t.durationMs ELSE s.durationMs END AS durationMs, " +
            "COALESCE(t.artworkUri, s.artworkUri) AS artworkUri, " +
            "COALESCE(t.mimeType, s.mimeType) AS mimeType, " +
            "s.playCount AS playCount, s.lastPlayedAtMs AS lastPlayedAtMs " +
            "FROM track_play_stats s " +
            "LEFT JOIN library_tracks t " +
            "ON s.sourceId = 'local' AND s.sourceTrackId = t.id " +
            "WHERE s.lastPlayedAtMs > 0 " +
            "AND ((s.sourceId = 'local' AND t.id IS NOT NULL) " +
            "OR (s.sourceId != 'local' AND s.title != '')) " +
            "ORDER BY s.lastPlayedAtMs DESC, s.rowid DESC LIMIT :limit",
    )
    fun observeRecentPlays(limit: Int): kotlinx.coroutines.flow.Flow<List<RecentPlayRow>>

    @Query(
        "DELETE FROM track_play_stats " +
            "WHERE sourceId = 'local' " +
            "AND sourceTrackId NOT IN (SELECT id FROM library_tracks)",
    )
    suspend fun deleteOrphanLocalPlays(): Int
}
