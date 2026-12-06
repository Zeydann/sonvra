package app.sonvra.core.data.download

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException

/**
 * The only WorkManager entry point for downloads. One unique work drains the
 * queue, so there is a single foreground notification and the system sees one
 * `dataSync` job instead of one per track.
 *
 * A run that still has QUEUED rows left returns [Result.retry]: WorkManager
 * applies the backoff and starts again, and because the bytes live in `.part`
 * files the next run resumes instead of restarting.
 */
@HiltWorker
class DownloadWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val batch: DownloadBatch,
    private val notifications: DownloadNotifications,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val queued = batch.prepare()
        if (queued.isEmpty()) return Result.success()

        notifications.ensureChannel()
        // On Android 12+ a foreground service may not be startable while the
        // app is in the background. The work still runs; losing the process is
        // survivable because every byte lives in a `.part` file.
        val canNotify = runCatching {
            setForeground(notifications.foreground(BatchProgress(0, queued.size)))
        }.isSuccess

        return try {
            val result = batch.run(queued) { progress ->
                if (canNotify) {
                    runCatching { setForeground(notifications.foreground(progress)) }
                }
            }
            // WorkManager stops the foreground service, and its notification,
            // when this worker completes.
            if (result.remaining > 0) Result.retry() else Result.success()
        } catch (cancel: CancellationException) {
            // Pause, cancel or a system stop. The repository already reflects
            // whichever of the three it was.
            throw cancel
        } catch (error: Throwable) {
            Result.failure()
        }
    }
}
