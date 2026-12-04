package app.sonvra.core.data.library

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LyricsCacheDao {

    @Query(
        "SELECT * FROM lyrics_cache WHERE sourceId = :sourceId " +
            "AND sourceTrackId = :sourceTrackId LIMIT 1",
    )
    fun observe(sourceId: String, sourceTrackId: String): Flow<LyricsCacheEntity?>

    @Query(
        "SELECT * FROM lyrics_cache WHERE sourceId = :sourceId " +
            "AND sourceTrackId = :sourceTrackId LIMIT 1",
    )
    suspend fun find(sourceId: String, sourceTrackId: String): LyricsCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entity: LyricsCacheEntity)

    @Query(
        "UPDATE lyrics_cache SET lastAccessedAtMs = :accessedAtMs " +
            "WHERE sourceId = :sourceId AND sourceTrackId = :sourceTrackId",
    )
    suspend fun touch(sourceId: String, sourceTrackId: String, accessedAtMs: Long)

    /** Keeps at most [keep] rows, deleting the least recently used first. */
    @Query(
        "DELETE FROM lyrics_cache WHERE rowid NOT IN " +
            "(SELECT rowid FROM lyrics_cache ORDER BY lastAccessedAtMs DESC LIMIT :keep)",
    )
    suspend fun trimTo(keep: Int)

    @Query("SELECT COUNT(*) FROM lyrics_cache")
    suspend fun count(): Int

    @Query("DELETE FROM lyrics_cache")
    suspend fun clear()
}
