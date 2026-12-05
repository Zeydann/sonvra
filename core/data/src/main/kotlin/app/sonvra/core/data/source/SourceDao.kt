package app.sonvra.core.data.source

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface SourceDao {

    @Query("SELECT * FROM sources ORDER BY priority ASC, createdAtMs ASC")
    fun observeAll(): Flow<List<SourceEntity>>

    @Query("SELECT * FROM sources ORDER BY priority ASC, createdAtMs ASC")
    suspend fun all(): List<SourceEntity>

    @Query("SELECT * FROM sources WHERE id = :id")
    suspend fun byId(id: String): SourceEntity?

    @Query("SELECT * FROM sources WHERE enabled = 1 ORDER BY priority ASC, createdAtMs ASC")
    suspend fun enabled(): List<SourceEntity>

    @Upsert
    suspend fun upsert(entity: SourceEntity)

    @Upsert
    suspend fun upsertAll(entities: List<SourceEntity>)

    @Query("DELETE FROM sources WHERE id = :id")
    suspend fun delete(id: String)

    @Query("UPDATE sources SET priority = :priority WHERE id = :id")
    suspend fun updatePriority(id: String, priority: Int)
}

@Dao
interface SourceTrackDao {

    @Query("SELECT * FROM source_tracks WHERE sourceId = :sourceId ORDER BY title COLLATE NOCASE")
    fun observeForSource(sourceId: String): Flow<List<SourceTrackEntity>>

    @Upsert
    suspend fun upsertAll(entities: List<SourceTrackEntity>)

    @Query("DELETE FROM source_tracks WHERE sourceId = :sourceId")
    suspend fun deleteForSource(sourceId: String)

    @Query("SELECT COUNT(*) FROM source_tracks WHERE sourceId = :sourceId")
    suspend fun countForSource(sourceId: String): Int
}
