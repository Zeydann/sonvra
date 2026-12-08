package app.sonvra.core.data.download

import app.sonvra.core.domain.DownloadFailure
import app.sonvra.core.domain.DownloadNaming
import app.sonvra.core.domain.DownloadQualityFacts
import app.sonvra.core.domain.DownloadRecord
import app.sonvra.core.domain.DownloadRepository
import app.sonvra.core.domain.DownloadSpace
import app.sonvra.core.domain.DownloadStatus
import app.sonvra.core.domain.DownloadVerifier
import app.sonvra.core.domain.MusicRepository
import app.sonvra.core.domain.SourceResult
import app.sonvra.core.domain.StreamHandle
import app.sonvra.core.domain.toDownloadFailure
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** What one queued row produced, for [DownloadBatch] and the worker. */
enum class DownloadRunResult {
    COMPLETED,
    FAILED,
    RETRY,

    /** Not started, or no longer QUEUED when its turn came. */
    STOPPED,
}

/**
 * One download from a queued row to a finalized file: resolve the stream at
 * the *download* quality, fetch the bytes onto the row's `.part`, rename to the
 * extension the received bytes actually are, and write the result back.
 *
 * Nothing here touches WorkManager, so the whole pipeline is testable on the
 * JVM with a fake repository and a MockWebServer.
 */
fun interface DownloadRunner {

    suspend fun run(record: DownloadRecord): DownloadRunResult
}

@Singleton
class DownloadEngine @Inject constructor(
    private val repository: DownloadRepository,
    private val music: MusicRepository,
    private val clients: DownloadClients,
    private val preferences: DownloadPreferences,
    private val freeSpace: FreeSpace,
    private val files: DownloadFileStore,
    private val downloader: DownloadTransport,
    private val verifier: DownloadVerifier,
) : DownloadRunner {

    override suspend fun run(record: DownloadRecord): DownloadRunResult =
        run(record) { _, _ -> }

    suspend fun run(
        record: DownloadRecord,
        onProgress: suspend (bytesDone: Long, bytesTotal: Long) -> Unit,
    ): DownloadRunResult = try {
        runInner(record, onProgress)
    } catch (cancel: CancellationException) {
        // The worker was stopped by the system, not by the user: hand the row
        // back to the queue with its `.part` intact. Pause and cancel already
        // moved the row off RUNNING, so this cannot undo either of them.
        withContext(NonCancellable) {
            repository.requeueStalled(record.sourceId, record.trackId)
        }
        throw cancel
    }

    private suspend fun runInner(
        record: DownloadRecord,
        onProgress: suspend (Long, Long) -> Unit,
    ): DownloadRunResult {
        val current = repository.find(record.sourceId, record.trackId)
            ?: return DownloadRunResult.STOPPED
        if (current.status != DownloadStatus.QUEUED) return DownloadRunResult.STOPPED

        // Before the source names a size, keep a conservative margin. The
        // downloader reports a full disk mid-stream as STORAGE_FULL.
        if (!DownloadSpace.hasRoomForUnknown(freeSpace.bytes())) {
            return fail(current, DownloadFailure.STORAGE_FULL, "no free space", current.bytesDone)
        }

        val level = preferences.current().downloadQuality
        val track = current.toTrack()
        val handle = when (val resolved = music.resolve(track, level, forceRefresh = false)) {
            is SourceResult.Success -> resolved.value
            is SourceResult.Missing ->
                return fail(current, DownloadFailure.NOT_FOUND, "missing", current.bytesDone)
            is SourceResult.Failed -> return fail(
                current,
                resolved.error.toDownloadFailure(),
                resolved.error::class.simpleName,
                current.bytesDone,
            )
        }

        if (handle.mimeType.equals("application/x-mpegURL", ignoreCase = true)) {
            return fail(
                current,
                DownloadFailure.UNSUPPORTED,
                "live stream cannot be downloaded",
                current.bytesDone,
            )
        }

        val client = clients.clientFor(current.sourceId)
            ?: return fail(current, DownloadFailure.UNSUPPORTED, "source unavailable", current.bytesDone)

        repository.markRunning(current.sourceId, current.trackId, current.bytesTotal)

        // A signed URL that expired mid-file is re-resolved here. The downloader
        // drops the `.part` when the fresh URL differs, because bytes from two
        // different streams must never be spliced.
        val refresh: suspend () -> DownloadRequest? = {
            when (val again = music.resolve(track, level, forceRefresh = true)) {
                is SourceResult.Success -> requestFor(current, again.value)
                else -> null
            }
        }

        val outcome = downloader.download(
            client = client,
            request = requestFor(current, handle),
            refresh = refresh,
            onProgress = { bytesDone, bytesTotal ->
                repository.updateProgress(
                    current.sourceId,
                    current.trackId,
                    bytesDone,
                    bytesTotal,
                )
                onProgress(bytesDone, bytesTotal)
            },
        )

        return when (outcome) {
            is DownloadOutcome.Success -> complete(current, handle, outcome)
            is DownloadOutcome.Failure -> fail(current, outcome.failure, outcome.detail, outcome.bytesDone)
        }
    }

    private suspend fun complete(
        record: DownloadRecord,
        handle: StreamHandle,
        success: DownloadOutcome.Success,
    ): DownloadRunResult {
        val extension = DownloadNaming.extensionFor(success.mimeType ?: handle.mimeType, handle.codec)
        val file = withExtension(success.file, extension)
        val bytes = file.length()

        // A file only counts as downloaded when the byte count matches what the
        // server promised and Media3 can prepare it. Anything else is deleted
        // and reported, so offline playback never meets a broken file.
        val sizeOk = bytes > 0L &&
            bytes == success.bytes &&
            (record.bytesTotal <= 0L || bytes == record.bytesTotal)
        if (!sizeOk || !verifier.canPlay(file.absolutePath)) {
            files.deleteQuietly(file)
            return fail(record, DownloadFailure.INTEGRITY, "verification failed", bytes)
        }

        repository.markCompleted(
            sourceId = record.sourceId,
            trackId = record.trackId,
            filePath = file.absolutePath,
            sizeBytes = file.length(),
            artworkPath = null,
            facts = DownloadQualityFacts(
                mimeType = success.mimeType ?: handle.mimeType,
                codec = handle.codec,
                bitrateKbps = handle.bitrateKbps,
                sampleRateHz = handle.sampleRateHz,
                bitDepth = handle.bitDepth,
                lossless = handle.lossless,
                transcoded = handle.transcoded,
                sourceName = handle.sourceName,
            ),
        )
        return DownloadRunResult.COMPLETED
    }

    private suspend fun fail(
        record: DownloadRecord,
        failure: DownloadFailure,
        detail: String?,
        bytesDone: Long,
    ): DownloadRunResult {
        val attempts = record.attempts + 1
        if (failure in RETRYABLE && attempts < MAX_ATTEMPTS) {
            repository.markRetryQueued(
                sourceId = record.sourceId,
                trackId = record.trackId,
                bytesDone = bytesDone,
                bytesTotal = record.bytesTotal,
            )
            return DownloadRunResult.RETRY
        }
        repository.markFailed(
            sourceId = record.sourceId,
            trackId = record.trackId,
            failure = failure,
            detail = detail,
            bytesDone = bytesDone,
            bytesTotal = record.bytesTotal,
        )
        return DownloadRunResult.FAILED
    }

    private fun requestFor(record: DownloadRecord, handle: StreamHandle): DownloadRequest {
        val part = record.partPath
            ?.takeIf { it.isNotBlank() }
            ?.let(::File)
            ?: files.partFile(record, DownloadNaming.extensionFor(handle.mimeType, handle.codec))
        return DownloadRequest(
            sourceId = record.sourceId,
            url = handle.url,
            partFile = part,
            headers = handle.headers,
            // Lets the downloader finish instantly when a previous process died
            // right after the last byte landed but before the rename.
            expectedBytes = record.bytesTotal.takeIf { it > 0L },
        )
    }

    /**
     * The `.part` was named from what the track claimed; the response says what
     * it really is. Renaming here keeps the extension, and therefore the
     * container in stats, honest.
     */
    private fun withExtension(file: File, extension: String): File {
        val name = file.name
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val target = File(file.parentFile, "$base.$extension")
        if (target.path == file.path) return file
        if (target.exists()) target.delete()
        return if (file.renameTo(target)) target else file
    }

    private companion object {
        const val MAX_ATTEMPTS = 3

        /** Worth another attempt after a backoff; everything else is terminal. */
        val RETRYABLE = setOf(
            DownloadFailure.NETWORK,
            DownloadFailure.TIMEOUT,
            DownloadFailure.SERVER,
        )
    }
}
