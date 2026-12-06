package app.sonvra.core.data.library

import app.sonvra.core.domain.LOCAL_SOURCE_ID
import app.sonvra.core.domain.PlayHistoryRepository
import app.sonvra.core.domain.Track
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Singleton
class DefaultPlayHistoryRepository @Inject constructor(
    private val dao: TrackPlayDao,
) : PlayHistoryRepository {

    private val mutex = Mutex()

    override suspend fun recordPlay(track: Track) {
        val sourceId = track.sourceId.ifBlank { LOCAL_SOURCE_ID }
        if (track.id.isBlank()) return
        mutex.withLock {
            val current = dao.stats(sourceId, track.id)
            dao.upsert(
                TrackPlayEntity(
                    sourceId = sourceId,
                    sourceTrackId = track.id,
                    playCount = (current?.playCount ?: 0) + 1,
                    lastPlayedAtMs = System.currentTimeMillis(),
                    title = track.title,
                    artist = track.artist,
                    album = track.album,
                    durationMs = track.durationMs,
                    artworkUri = track.artworkUri,
                    mimeType = track.mimeType,
                ),
            )
        }
    }

    override fun recent(limit: Int): Flow<List<Track>> =
        dao.observeRecentPlays(limit).map { rows -> rows.map { it.toDomain() } }
}
