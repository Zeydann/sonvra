package app.sonvra.core.data.download

import app.sonvra.core.domain.DownloadRecord
import app.sonvra.core.domain.DownloadRepository
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

/** Progress for the foreground notification: finished rows out of this batch. */
data class BatchProgress(val finished: Int, val total: Int)

data class BatchResult(
    val completed: Int = 0,
    val failed: Int = 0,
    /** Rows still QUEUED, i.e. the next worker run has something to do. */
    val remaining: Int = 0,
)

/**
 * The queue behind one WorkManager run.
 *
 * A single run drains what is QUEUED with at most [PARALLEL] downloads at once,
 * so the foreground notification is one notification for the whole batch
 * instead of one per track. [budgetMs] bounds a run: Android 15 gives a
 * `dataSync` foreground service a 6 hour / 24 hour quota and can stop it at any
 * moment, so a long transfer is deliberately cut into runs. Every stop leaves
 * the `.part` in place and the row QUEUED, and the next run resumes.
 */
@Singleton
class DownloadBatch @Inject constructor(
    private val repository: DownloadRepository,
    private val engine: DownloadRunner,
) {

    /**
     * RUNNING rows from a killed process are put back in the queue first, then
     * the work list is read. Returns the rows this run should attempt.
     */
    suspend fun prepare(): List<DownloadRecord> {
        repository.requeueAllStalled()
        return repository.queued()
    }

    suspend fun run(
        queued: List<DownloadRecord>,
        budgetMs: Long = MAX_RUN_MS,
        onProgress: suspend (BatchProgress) -> Unit = {},
    ): BatchResult {
        if (queued.isEmpty()) return BatchResult(remaining = repository.queued().size)

        val deadline = System.currentTimeMillis() + budgetMs
        val permits = Semaphore(PARALLEL)
        val report = Mutex()
        val finished = AtomicInteger(0)
        val outcomes = ConcurrentHashMap<String, DownloadRunResult>()

        onProgress(BatchProgress(0, queued.size))

        coroutineScope {
            queued.map { record ->
                async {
                    permits.withPermit {
                        if (System.currentTimeMillis() >= deadline) {
                            // Out of budget: leave it QUEUED for the next run.
                            return@withPermit
                        }
                        val result = engine.run(record)
                        outcomes[record.key] = result
                        val done = finished.incrementAndGet()
                        report.withLock { onProgress(BatchProgress(done, queued.size)) }
                    }
                }
            }.awaitAll()
        }

        return BatchResult(
            completed = outcomes.values.count { it == DownloadRunResult.COMPLETED },
            failed = outcomes.values.count { it == DownloadRunResult.FAILED },
            remaining = repository.queued().size,
        )
    }

    private companion object {
        const val PARALLEL = 2

        /**
         * Nine minutes of continuous foreground work per run. Short enough to
         * stay inside every foreground window Android has, long enough that
         * ordinary album-sized files finish in one go.
         */
        const val MAX_RUN_MS = 9L * 60L * 1000L
    }
}
