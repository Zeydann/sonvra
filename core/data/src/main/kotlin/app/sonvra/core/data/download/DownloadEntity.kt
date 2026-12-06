package app.sonvra.core.data.download

import androidx.room.Entity
import androidx.room.Index
import app.sonvra.core.domain.DownloadRecord
import app.sonvra.core.domain.DownloadStatus
import app.sonvra.core.domain.QualityLevel

/**
 * One download, keyed by `(sourceId, sourceTrackId)`. Progress, failure and
 * the finalized path live in the row so a worker, a UI process and the next
 * cold start all read the same truth.
 */
@Entity(
    tableName = "downloads",
    primaryKeys = ["sourceId", "sourceTrackId"],
    indices = [
        Index("status"),
        Index("completedAtMs"),
    ],
)
data class DownloadEntity(
    val sourceId: String,
    val sourceTrackId: String,
    val title: String,
    val artist: String,
    val album: String?,
    val albumId: String?,
    val durationMs: Long,
    val artworkUri: String?,
    val artworkPath: String?,
    val filePath: String?,
    val partPath: String?,
    val mimeType: String?,
    val codec: String?,
    val container: String?,
    val bitrateKbps: Int?,
    val sampleRateHz: Int?,
    val bitDepth: Int?,
    val lossless: Boolean,
    val transcoded: Boolean,
    val quality: String,
    val sizeBytes: Long,
    val bytesDone: Long,
    val bytesTotal: Long,
    val status: String,
    val failure: String?,
    val failureDetail: String?,
    val attempts: Int,
    val sourceName: String?,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val completedAtMs: Long,
)

internal fun DownloadEntity.toDomain(): DownloadRecord = DownloadRecord(
    sourceId = sourceId,
    trackId = sourceTrackId,
    title = title,
    artist = artist,
    album = album,
    albumId = albumId,
    durationMs = durationMs,
    artworkUri = artworkUri,
    artworkPath = artworkPath,
    filePath = filePath,
    partPath = partPath,
    mimeType = mimeType,
    codec = codec,
    container = container,
    bitrateKbps = bitrateKbps,
    sampleRateHz = sampleRateHz,
    bitDepth = bitDepth,
    lossless = lossless,
    transcoded = transcoded,
    quality = runCatching { QualityLevel.valueOf(quality) }.getOrDefault(QualityLevel.HIGH),
    sizeBytes = sizeBytes,
    bytesDone = bytesDone,
    bytesTotal = bytesTotal,
    status = runCatching { DownloadStatus.valueOf(status) }
        .getOrDefault(DownloadStatus.FAILED),
    failure = failure?.let { stored ->
        runCatching { app.sonvra.core.domain.DownloadFailure.valueOf(stored) }.getOrNull()
    },
    failureDetail = failureDetail,
    attempts = attempts,
    sourceName = sourceName,
    createdAtMs = createdAtMs,
    updatedAtMs = updatedAtMs,
    completedAtMs = completedAtMs,
)

internal fun DownloadRecord.toEntity(): DownloadEntity = DownloadEntity(
    sourceId = sourceId,
    sourceTrackId = trackId,
    title = title,
    artist = artist,
    album = album,
    albumId = albumId,
    durationMs = durationMs,
    artworkUri = artworkUri,
    artworkPath = artworkPath,
    filePath = filePath,
    partPath = partPath,
    mimeType = mimeType,
    codec = codec,
    container = container,
    bitrateKbps = bitrateKbps,
    sampleRateHz = sampleRateHz,
    bitDepth = bitDepth,
    lossless = lossless,
    transcoded = transcoded,
    quality = quality.name,
    sizeBytes = sizeBytes,
    bytesDone = bytesDone,
    bytesTotal = bytesTotal,
    status = status.name,
    failure = failure?.name,
    failureDetail = failureDetail,
    attempts = attempts,
    sourceName = sourceName,
    createdAtMs = createdAtMs,
    updatedAtMs = updatedAtMs,
    completedAtMs = completedAtMs,
)
