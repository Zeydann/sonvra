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

    @Query("SELECT * FROM track_play_stats ORDER BY lastPlayedAtMs DESC LIMIT :limit")
    suspend fun recentPlays(limit: Int): List<TrackPlayEntity>
}
