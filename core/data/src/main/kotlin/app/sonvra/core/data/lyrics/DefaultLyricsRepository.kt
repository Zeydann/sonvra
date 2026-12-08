package app.sonvra.core.data.lyrics

import app.sonvra.core.data.library.LyricsCacheDao
import app.sonvra.core.data.library.LyricsCacheEntity
import app.sonvra.core.data.settings.SettingsRepository
import app.sonvra.core.domain.Lyrics
import app.sonvra.core.domain.LyricsProvider
import app.sonvra.core.domain.LyricsProviderResult
import app.sonvra.core.domain.LyricsQuery
import app.sonvra.core.domain.LyricsRepository
import app.sonvra.core.domain.LyricsResult
import app.sonvra.core.domain.Track
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * Local-first lyrics. A fresh cache entry wins; the network is only used when
 * the setting is on. An expired entry is still shown when the network fails or
 * is disabled, but it never blocks a refresh while online.
 */
@Singleton
class DefaultLyricsRepository @Inject constructor(
    private val cache: LyricsCacheDao,
    private val providers: Set<@JvmSuppressWildcards LyricsProvider>,
    private val settingsRepository: SettingsRepository,
) : LyricsRepository {

    override fun cached(track: Track): Flow<Lyrics?> = cache
        .observe(track.sourceId, track.id)
        .map { entity -> entity?.toLyrics() }

    override suspend fun load(track: Track, forceRefresh: Boolean): LyricsResult {
        val now = System.currentTimeMillis()
        val cached = cache.find(track.sourceId, track.id)
        val staleLyrics = cached?.toLyrics()

        if (!forceRefresh && cached != null && staleLyrics != null && cached.isFresh(now)) {
            cache.touch(track.sourceId, track.id, now)
            return LyricsResult.Success(staleLyrics, fromCache = true)
        }

        val onlineEnabled = settingsRepository.settings.first().fetchLyricsOnline
        if (!onlineEnabled) {
            return staleLyrics
                ?.let { LyricsResult.Success(it, fromCache = true) }
                ?: LyricsResult.Disabled
        }

        val query = LyricsQuery(
            title = track.title,
            artist = track.artist,
            album = track.album,
            durationMs = track.durationMs,
            sourceId = track.sourceId,
            trackId = track.id,
        )

        var lastFailure: String? = null
        var plainFallback: Lyrics? = null
        val ordered = providers.sortedWith(compareBy<LyricsProvider> { it.priority }.thenBy { it.id })
        for (provider in ordered) {
            when (val result = provider.lookup(query)) {
                is LyricsProviderResult.Found -> {
                    val lyrics = result.lyrics.copy(providerId = provider.id)
                    if (lyrics.isEmpty) {
                        lastFailure = "Empty lyrics"
                        continue
                    }
                    if (lyrics.hasSyncedLines || lyrics.instrumental) {
                        cache.put(lyrics.toEntity(track, now))
                        cache.trimTo(MAX_CACHE_ENTRIES)
                        return LyricsResult.Success(lyrics, fromCache = false)
                    }
                    if (plainFallback == null) {
                        plainFallback = lyrics
                    }
                }

                LyricsProviderResult.NotFound -> Unit

                is LyricsProviderResult.RateLimited -> {
                    lastFailure = "Rate limited"
                }

                is LyricsProviderResult.Failure -> {
                    lastFailure = result.message
                }
            }
        }

        if (plainFallback != null) {
            cache.put(plainFallback.toEntity(track, now))
            cache.trimTo(MAX_CACHE_ENTRIES)
            return LyricsResult.Success(plainFallback, fromCache = false)
        }

        return staleLyrics
            ?.let { LyricsResult.Success(it, fromCache = true) }
            ?: lastFailure?.let { LyricsResult.Failure(it) }
            ?: LyricsResult.NotFound
    }

    override suspend fun clearCache() {
        cache.clear()
    }

    private fun LyricsCacheEntity.isFresh(now: Long): Boolean =
        now - fetchedAtMs <= CACHE_TTL_MS

    private fun LyricsCacheEntity.toLyrics(): Lyrics? {
        val lines = LyricsCacheCodec.decode(syncedLinesJson)
        if (lines.isEmpty() && plainText.isNullOrBlank() && !instrumental) return null
        return Lyrics(
            lines = lines,
            plainText = plainText?.takeIf { it.isNotBlank() },
            instrumental = instrumental,
            providerId = providerId,
        )
    }

    private fun Lyrics.toEntity(track: Track, now: Long): LyricsCacheEntity =
        LyricsCacheEntity(
            sourceId = track.sourceId,
            sourceTrackId = track.id,
            title = track.title,
            artist = track.artist,
            albumName = track.album,
            durationMs = track.durationMs,
            providerId = providerId,
            instrumental = instrumental,
            plainText = plainText,
            syncedLinesJson = LyricsCacheCodec.encode(lines),
            fetchedAtMs = now,
            lastAccessedAtMs = now,
        )

    companion object {
        /** LRCLIB lyrics rarely change; a month keeps offline reads useful. */
        const val CACHE_TTL_MS = 30L * 24 * 60 * 60 * 1_000
        const val MAX_CACHE_ENTRIES = 200
    }
}
