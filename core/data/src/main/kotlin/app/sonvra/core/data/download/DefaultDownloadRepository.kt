package app.sonvra.core.data.download

import app.sonvra.core.domain.DownloadFailure
import app.sonvra.core.domain.DownloadNaming
import app.sonvra.core.domain.DownloadQualityFacts
import app.sonvra.core.domain.DownloadRecord
import app.sonvra.core.domain.DownloadRepository
import app.sonvra.core.domain.DownloadStatus
import app.sonvra.core.domain.DownloadStorage
import app.sonvra.core.domain.StreamHandle
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Room-backed download state. File deletion lives here too, because a row that
 * outlives its file (or a file that outlives its row) is the bug this class
 * exists to prevent: every path removes both.
 */
@Singleton
class DefaultDownloadRepository @Inject constructor(
    private val dao: DownloadDao,
    private val storage: DownloadFileStore,
) : DownloadRepository {

    private val clock: () -> Long = System::currentTimeMillis

    override fun observe(): Flow<List<DownloadRecord>> =
        dao.observeAll().map { rows -> rows.map { it.toDomain() } }

    override fun observeOne(sourceId: String, trackId: String): Flow<DownloadRecord?> =
        dao.observeOne(sourceId, trackId).map { it?.toDomain() }

    override fun observeStorage(): Flow<DownloadStorage> =
        dao.observeStorage().map { row -> DownloadStorage(row.count, row.bytes) }

    override suspend fun find(sourceId: String, trackId: String): DownloadRecord? =
        dao.find(sourceId, trackId)?.toDomain()

    override suspend fun localFile(sourceId: String, trackId: String): String? {
        val path = dao.localFilePath(sourceId, trackId) ?: return null
        val file = File(path)
        if (!file.isFile || file.length() <= 0L) return null
        return path
    }

    override suspend fun playbackHandle(sourceId: String, trackId: String): StreamHandle? {
        val row = dao.find(sourceId, trackId)?.toDomain() ?: return null
        if (!row.isDownloaded) return null
        val path = localFile(sourceId, trackId) ?: return null
        return StreamHandle(
            url = "file://$path",
            mimeType = row.mimeType,
            codec = row.codec,
            bitrateKbps = row.bitrateKbps,
            sampleRateHz = row.sampleRateHz,
            bitDepth = row.bitDepth,
            lossless = row.lossless,
            transcoded = row.transcoded,
            durationMs = row.durationMs.takeIf { it > 0L },
            sourceName = row.sourceName.orEmpty(),
        )
    }

    override suspend fun enqueue(record: DownloadRecord) {
        val existing = dao.find(record.sourceId, record.trackId)?.toDomain()
        // A running download owns the row; a second tap must not restart it.
        if (existing?.status == DownloadStatus.RUNNING) return
        if (existing != null) storage.deleteFiles(existing)
        val now = clock()
        val partPath = storage.partFile(
            record,
            DownloadNaming.extensionFor(record.mimeType, record.codec),
        ).absolutePath
        dao.upsert(
            record.copy(
                status = DownloadStatus.QUEUED,
                failure = null,
                failureDetail = null,
                filePath = null,
                partPath = partPath,
                bytesDone = 0L,
                sizeBytes = 0L,
                attempts = 0,
                createdAtMs = if (record.createdAtMs > 0L) record.createdAtMs else now,
                updatedAtMs = now,
                completedAtMs = 0L,
            ).toEntity(),
        )
    }

    override suspend fun markRunning(sourceId: String, trackId: String, bytesTotal: Long) {
        dao.markRunning(sourceId, trackId, bytesTotal, clock())
    }

    override suspend fun updateProgress(
        sourceId: String,
        trackId: String,
        bytesDone: Long,
        bytesTotal: Long,
    ) {
        dao.updateProgress(sourceId, trackId, bytesDone, bytesTotal, clock())
    }

    override suspend fun markPaused(
        sourceId: String,
        trackId: String,
        bytesDone: Long,
        bytesTotal: Long,
    ) {
        dao.markPaused(sourceId, trackId, bytesDone, bytesTotal, clock())
    }

    override suspend fun markFailed(
        sourceId: String,
        trackId: String,
        failure: DownloadFailure,
        detail: String?,
        bytesDone: Long,
        bytesTotal: Long,
    ) {
        dao.markFailed(
            sourceId = sourceId,
            sourceTrackId = trackId,
            failure = failure.name,
            detail = detail?.take(MAX_DETAIL_LENGTH),
            bytesDone = bytesDone,
            bytesTotal = bytesTotal,
            now = clock(),
        )
    }

    override suspend fun markCompleted(
        sourceId: String,
        trackId: String,
        filePath: String,
        sizeBytes: Long,
        artworkPath: String?,
        facts: DownloadQualityFacts,
    ) {
        dao.markCompleted(
            sourceId = sourceId,
            sourceTrackId = trackId,
            filePath = filePath,
            sizeBytes = sizeBytes,
            artworkPath = artworkPath,
            container = DownloadNaming.containerFor(filePath),
            mimeType = facts.mimeType,
            codec = facts.codec,
            bitrateKbps = facts.bitrateKbps,
            sampleRateHz = facts.sampleRateHz,
            bitDepth = facts.bitDepth,
            lossless = facts.lossless,
            transcoded = facts.transcoded,
            sourceName = facts.sourceName,
            now = clock(),
        )
    }

    override suspend fun markCanceled(sourceId: String, trackId: String) {
        val row = dao.find(sourceId, trackId) ?: return
        val record = row.toDomain()
        // A cancel keeps a completed file; it only discards work in progress.
        storage.deleteQuietly(record.partPath?.let { File(it) })
        dao.markCanceled(sourceId, trackId, clock())
    }

    override suspend fun delete(sourceId: String, trackId: String) {
        val record = dao.find(sourceId, trackId)?.toDomain()
        if (record != null) storage.deleteFiles(record)
        dao.delete(sourceId, trackId)
    }

    override suspend fun deleteAll() {
        dao.all().forEach { storage.deleteFiles(it.toDomain()) }
        dao.deleteAll()
    }

    override suspend fun resumable(): List<DownloadRecord> =
        dao.resumable().map { it.toDomain() }

    override suspend fun queued(): List<DownloadRecord> =
        dao.queued().map { it.toDomain() }

    override suspend fun active(): List<DownloadRecord> =
        dao.active().map { it.toDomain() }

    override suspend fun markRetryQueued(
        sourceId: String,
        trackId: String,
        bytesDone: Long,
        bytesTotal: Long,
    ) {
        dao.markRetryQueued(sourceId, trackId, bytesDone, bytesTotal, clock())
    }

    override suspend fun markQueued(sourceId: String, trackId: String) {
        dao.markQueued(sourceId, trackId, clock())
    }

    override suspend fun requeueStalled(sourceId: String, trackId: String) {
        dao.requeueStalled(sourceId, trackId, clock())
    }

    override suspend fun requeueAllStalled(): Int = dao.requeueAllStalled(clock())

    companion object {
        private const val MAX_DETAIL_LENGTH = 200
    }
}
