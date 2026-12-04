package app.sonvra.core.data.music

import app.sonvra.core.domain.MusicRepository
import app.sonvra.core.domain.MusicSource
import app.sonvra.core.domain.Quality
import app.sonvra.core.domain.Stream
import app.sonvra.core.domain.Track
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DefaultMusicRepository @Inject constructor(
    private val sources: Set<@JvmSuppressWildcards MusicSource>,
) : MusicRepository {

    override suspend fun search(query: String, limit: Int): List<Track> =
        sources
            .sortedBy { it.id }
            .flatMap { source ->
                runCatching { source.search(query, limit) }.getOrDefault(emptyList())
            }

    override suspend fun resolve(track: Track, quality: Quality): Stream? =
        sources
            .firstOrNull { it.id == track.sourceId }
            ?.let { source -> runCatching { source.stream(track.id, quality) }.getOrNull() }
}
