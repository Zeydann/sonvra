package app.sonvra.core.data.download

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {

    /**
     * Running first, then queued, then paused, failed, done. A stable order
     * inside each group so the Downloads tab does not jump while bytes tick.
     */
    @Query(
        "SELECT * FROM downloads ORDER BY CASE status " +
            "WHEN 'RUNNING' THEN 0 WHEN 'QUEUED' THEN 1 WHEN 'PAUSED' THEN 2 " +
            "WHEN 'FAILED' THEN 3 ELSE 4 END, updatedAtMs DESC",
    )
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query(
        "SELECT * FROM downloads WHERE sourceId = :sourceId " +
            "AND sourceTrackId = :sourceTrackId",
    )
    fun observeOne(sourceId: String, sourceTrackId: String): Flow<DownloadEntity?>

    @Query(
        "SELECT * FROM downloads WHERE sourceId = :sourceId " +
            "AND sourceTrackId = :sourceTrackId",
    )
    suspend fun find(sourceId: String, sourceTrackId: String): DownloadEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DownloadEntity)

    @Query(
        "UPDATE downloads SET status = 'RUNNING', failure = NULL, " +
            "failureDetail = NULL, bytesTotal = :bytesTotal, updatedAtMs = :now " +
            "WHERE sourceId = :sourceId AND sourceTrackId = :sourceTrackId",
    )
    suspend fun markRunning(
        sourceId: String,
        sourceTrackId: String,
        bytesTotal: Long,
        now: Long,
    )

    @Query(
        "UPDATE downloads SET bytesDone = :bytesDone, bytesTotal = :bytesTotal, " +
            "updatedAtMs = :now WHERE sourceId = :sourceId " +
            "AND sourceTrackId = :sourceTrackId AND status = 'RUNNING'",
    )
    suspend fun updateProgress(
        sourceId: String,
        sourceTrackId: String,
        bytesDone: Long,
        bytesTotal: Long,
        now: Long,
    )

    @Query(
        "UPDATE downloads SET status = 'PAUSED', bytesDone = :bytesDone, " +
            "bytesTotal = :bytesTotal, updatedAtMs = :now WHERE sourceId = :sourceId " +
            "AND sourceTrackId = :sourceTrackId",
    )
    suspend fun markPaused(
        sourceId: String,
        sourceTrackId: String,
        bytesDone: Long,
        bytesTotal: Long,
        now: Long,
    )

    @Query(
        "UPDATE downloads SET status = 'FAILED', failure = :failure, " +
            "failureDetail = :detail, bytesDone = :bytesDone, bytesTotal = :bytesTotal, " +
            "attempts = attempts + 1, updatedAtMs = :now " +
            "WHERE sourceId = :sourceId AND sourceTrackId = :sourceTrackId",
    )
    suspend fun markFailed(
        sourceId: String,
        sourceTrackId: String,
        failure: String,
        detail: String?,
        bytesDone: Long,
        bytesTotal: Long,
        now: Long,
    )

    @Query(
        "UPDATE downloads SET status = 'COMPLETED', filePath = :filePath, " +
            "sizeBytes = :sizeBytes, bytesDone = :sizeBytes, partPath = NULL, " +
            "container = :container, artworkPath = COALESCE(:artworkPath, artworkPath), " +
            "mimeType = COALESCE(:mimeType, mimeType), " +
            "codec = COALESCE(:codec, codec), " +
            "bitrateKbps = COALESCE(:bitrateKbps, bitrateKbps), " +
            "sampleRateHz = COALESCE(:sampleRateHz, sampleRateHz), " +
            "bitDepth = COALESCE(:bitDepth, bitDepth), lossless = :lossless, " +
            "transcoded = :transcoded, " +
            "sourceName = COALESCE(:sourceName, sourceName), " +
            "failure = NULL, failureDetail = NULL, completedAtMs = :now, updatedAtMs = :now " +
            "WHERE sourceId = :sourceId AND sourceTrackId = :sourceTrackId",
    )
    suspend fun markCompleted(
        sourceId: String,
        sourceTrackId: String,
        filePath: String,
        sizeBytes: Long,
        artworkPath: String?,
        container: String?,
        mimeType: String?,
        codec: String?,
        bitrateKbps: Int?,
        sampleRateHz: Int?,
        bitDepth: Int?,
        lossless: Boolean,
        transcoded: Boolean,
        sourceName: String?,
        now: Long,
    )

    @Query(
        "UPDATE downloads SET status = 'CANCELED', partPath = NULL, updatedAtMs = :now " +
            "WHERE sourceId = :sourceId AND sourceTrackId = :sourceTrackId",
    )
    suspend fun markCanceled(sourceId: String, sourceTrackId: String, now: Long)

    @Query("DELETE FROM downloads WHERE sourceId = :sourceId AND sourceTrackId = :sourceTrackId")
    suspend fun delete(sourceId: String, sourceTrackId: String)

    @Query("DELETE FROM downloads")
    suspend fun deleteAll()

    @Query(
        "SELECT filePath FROM downloads WHERE sourceId = :sourceId " +
            "AND sourceTrackId = :sourceTrackId AND status = 'COMPLETED' " +
            "AND filePath IS NOT NULL",
    )
    suspend fun localFilePath(sourceId: String, sourceTrackId: String): String?

    @Query(
        "SELECT COUNT(*) AS count, COALESCE(SUM(sizeBytes), 0) AS bytes " +
            "FROM downloads WHERE status = 'COMPLETED'",
    )
    fun observeStorage(): Flow<DownloadStorageRow>

    @Query("SELECT * FROM downloads")
    suspend fun all(): List<DownloadEntity>

    @Query("SELECT * FROM downloads WHERE status IN ('QUEUED', 'PAUSED')")
    suspend fun resumable(): List<DownloadEntity>

    @Query("SELECT * FROM downloads WHERE status = 'QUEUED' ORDER BY createdAtMs ASC")
    suspend fun queued(): List<DownloadEntity>

    @Query("SELECT * FROM downloads WHERE status IN ('QUEUED', 'RUNNING') ORDER BY createdAtMs ASC")
    suspend fun active(): List<DownloadEntity>

    @Query(
        "UPDATE downloads SET status = 'QUEUED', bytesDone = :bytesDone, " +
            "bytesTotal = :bytesTotal, attempts = attempts + 1, updatedAtMs = :now " +
            "WHERE sourceId = :sourceId AND sourceTrackId = :sourceTrackId",
    )
    suspend fun markRetryQueued(
        sourceId: String,
        sourceTrackId: String,
        bytesDone: Long,
        bytesTotal: Long,
        now: Long,
    )

    @Query(
        "UPDATE downloads SET status = 'QUEUED', failure = NULL, failureDetail = NULL, " +
            "attempts = 0, updatedAtMs = :now WHERE sourceId = :sourceId " +
            "AND sourceTrackId = :sourceTrackId AND status IN ('PAUSED', 'FAILED')",
    )
    suspend fun markQueued(sourceId: String, sourceTrackId: String, now: Long)

    @Query(
        "UPDATE downloads SET status = 'QUEUED', updatedAtMs = :now " +
            "WHERE sourceId = :sourceId AND sourceTrackId = :sourceTrackId " +
            "AND status = 'RUNNING'",
    )
    suspend fun requeueStalled(sourceId: String, sourceTrackId: String, now: Long): Int

    @Query("UPDATE downloads SET status = 'QUEUED', updatedAtMs = :now WHERE status = 'RUNNING'")
    suspend fun requeueAllStalled(now: Long): Int
}

data class DownloadStorageRow(
    val count: Int,
    val bytes: Long,
)
