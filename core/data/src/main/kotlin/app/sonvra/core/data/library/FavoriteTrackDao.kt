package app.sonvra.core.data.library

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface FavoriteTrackDao {

    @Query("SELECT * FROM favorite_tracks ORDER BY addedAtMs DESC")
    fun observeAll(): Flow<List<FavoriteTrackEntity>>

    @Upsert
    suspend fun upsert(track: FavoriteTrackEntity)

    @Query("DELETE FROM favorite_tracks WHERE sourceId = :sourceId AND trackId = :trackId")
    suspend fun delete(sourceId: String, trackId: String)
}
