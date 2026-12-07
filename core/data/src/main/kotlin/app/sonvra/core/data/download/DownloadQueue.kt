package app.sonvra.core.data.download

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import app.sonvra.core.data.settings.SettingsRepository
import app.sonvra.core.data.source.SourceRegistry
import app.sonvra.core.domain.DownloadMachine
import app.sonvra.core.domain.DownloadPolicy
import app.sonvra.core.domain.DownloadRecord
import app.sonvra.core.domain.DownloadRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/**
 * Everything the UI calls to add, pause, resume, cancel or remove a download.
 *
 * Scheduling is deliberately centralised: `WorkManager` gets one unique
 * request named [WORK_NAME] with [ExistingWorkPolicy.KEEP], so a second tap
 * cannot start a second run, and the constraints are read from Settings at the
 * moment the request is built rather than cached at install time.
 */
@Singleton
class DownloadQueue @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: DownloadRepository,
    private val settings: SettingsRepository,
    private val registry: SourceRegistry,
) {

    /** Whether the source may be downloaded from at all, right now. */
    suspend fun canDownload(sourceId: String): Boolean {
        val config = registry.config(sourceId) ?: return false
        val source = registry.source(sourceId) ?: return false
        val current = settings.current()
        return DownloadPolicy.canDownload(
            type = config.type,
            capabilities = source.capabilities,
            youTubeDownloadsAllowed = current.youtubeDownloadsAllowed,
            youTubeSourceEnabled = current.ytMusicEnabled,
        )
    }

    /**
     * Sources that may be downloaded from, recomputed whenever the configured
     * rows or the relevant settings change. The UI asks this once per track
     * instead of resolving a source for every row.
     */
    fun downloadableSources(): Flow<Set<String>> =
        combine(registry.configs, settings.settings) { configs, _ ->
            val allowed = mutableSetOf<String>()
            for (config in configs) {
                if (canDownload(config.id)) allowed += config.id
            }
            allowed
        }

    /** Inserts the row and makes sure a run is scheduled. */
    suspend fun start(record: DownloadRecord) {
        repository.enqueue(record)
        schedule()
    }

    /** Inserts every row, then schedules once for the whole batch. */
    suspend fun startAll(records: List<DownloadRecord>) {
        if (records.isEmpty()) return
        records.forEach { repository.enqueue(it) }
        schedule()
    }

    suspend fun pause(sourceId: String, trackId: String) {
        val record = repository.find(sourceId, trackId) ?: return
        if (!DownloadMachine.canPause(record.status)) return
        repository.markPaused(sourceId, trackId, record.bytesDone, record.bytesTotal)
        restart()
    }

    suspend fun resume(sourceId: String, trackId: String) {
        val record = repository.find(sourceId, trackId) ?: return
        if (!DownloadMachine.canResume(record.status)) return
        repository.markQueued(sourceId, trackId)
        schedule()
    }

    suspend fun cancel(sourceId: String, trackId: String) {
        val record = repository.find(sourceId, trackId) ?: return
        if (DownloadMachine.isTerminal(record.status)) return
        repository.markCanceled(sourceId, trackId)
        restart()
    }

    suspend fun delete(sourceId: String, trackId: String) {
        val record = repository.find(sourceId, trackId)
        if (record != null && !DownloadMachine.isTerminal(record.status)) {
            repository.markCanceled(sourceId, trackId)
        }
        repository.delete(sourceId, trackId)
        restart()
    }

    /** Notification action: every queued or running row becomes PAUSED. */
    suspend fun pauseAll() {
        repository.active().forEach { record ->
            repository.markPaused(
                record.sourceId,
                record.trackId,
                record.bytesDone,
                record.bytesTotal,
            )
        }
        cancelWork()
    }

    /** Notification action: every unfinished row is abandoned. */
    suspend fun cancelAll() {
        repository.active().forEach { record ->
            repository.markCanceled(record.sourceId, record.trackId)
        }
        cancelWork()
    }

    /** Wi-Fi-only and the download quality are read here, per request. */
    suspend fun schedule(policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP) {
        val wifiOnly = settings.current().downloadWifiOnly
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(
                        if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED,
                    )
                    // Never start a write into a partition the system already
                    // considers low; the engine checks free space again.
                    .setRequiresStorageNotLow(true)
                    .build(),
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
            .addTag(TAG)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(WORK_NAME, policy, request)
    }

    fun cancelWork() {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
    }

    /**
     * Stops the current run and starts a fresh one for whatever is left.
     * REPLACE, not KEEP: cancellation is applied asynchronously, so KEEP could
     * see the old request and refuse to enqueue anything.
     */
    private suspend fun restart() {
        cancelWork()
        if (repository.active().isNotEmpty()) schedule(ExistingWorkPolicy.REPLACE)
    }

    companion object {
        const val WORK_NAME = "downloads"
        const val TAG = "downloads"

        private const val BACKOFF_SECONDS = 30L
    }
}
