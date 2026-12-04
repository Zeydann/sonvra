package app.sonvra.core.data.library

import app.sonvra.core.domain.PlayHistoryRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Singleton
class DefaultPlayHistoryRepository @Inject constructor(
    private val dao: TrackPlayDao,
) : PlayHistoryRepository {

    private val mutex = Mutex()

    override suspend fun recordPlay(sourceId: String, sourceTrackId: String) {
        if (sourceId.isBlank() || sourceTrackId.isBlank()) return
        mutex.withLock {
            val current = dao.stats(sourceId, sourceTrackId)
            dao.upsert(
                TrackPlayEntity(
                    sourceId = sourceId,
                    sourceTrackId = sourceTrackId,
                    playCount = (current?.playCount ?: 0) + 1,
                    lastPlayedAtMs = System.currentTimeMillis(),
                ),
            )
        }
    }
}
