package app.sonvra.debug

import android.content.Context
import app.sonvra.core.domain.MusicSource
import app.sonvra.core.domain.Quality
import app.sonvra.core.domain.SourceHealth
import app.sonvra.core.domain.Stream
import app.sonvra.R
import app.sonvra.core.domain.Track
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Debug-only source. Exists because M2 has no real music source yet.
 *
 * Audio files are synthesized for Sonvra and released as CC0-1.0:
 * `sonvra_debug_1.wav` (Aurora Drift), `sonvra_debug_2.wav` (Night Bus),
 * `sonvra_debug_3.wav` (Paper Lantern). No third-party recording is used.
 *
 * Compiled into debug builds only. Delete this file, the matching Hilt module
 * and `src/debug/res/raw/sonvra_debug_*.wav` to remove it completely.
 */
@Singleton
class DebugMusicSource @Inject constructor(
    @ApplicationContext private val context: Context,
) : MusicSource {

    override val id: String = "debug-tones"
    override val displayName: String = "Sonvra test tones"
    override val canServeLossless: Boolean = false

    private val tracks: List<Track> = listOf(
        Track(
            id = "debug-1",
            title = "Aurora Drift",
            artist = "Sonvra Test Tones",
            album = "Debug Sessions",
            durationMs = 24_000L,
            sourceId = id,
        ),
        Track(
            id = "debug-2",
            title = "Night Bus",
            artist = "Sonvra Test Tones",
            album = "Debug Sessions",
            durationMs = 24_000L,
            sourceId = id,
        ),
        Track(
            id = "debug-3",
            title = "Paper Lantern",
            artist = "Sonvra Test Tones",
            album = "Debug Sessions",
            durationMs = 24_000L,
            sourceId = id,
        ),
    )

    private val rawByTrackId = mapOf(
        "debug-1" to R.raw.sonvra_debug_1,
        "debug-2" to R.raw.sonvra_debug_2,
        "debug-3" to R.raw.sonvra_debug_3,
    )

    override suspend fun health(): SourceHealth = SourceHealth.OK

    override suspend fun search(query: String, limit: Int): List<Track> {
        if (query.isBlank()) return tracks.take(limit)
        return tracks
            .filter { it.title.contains(query, ignoreCase = true) }
            .take(limit)
    }

    override suspend fun stream(trackId: String, quality: Quality): Stream? {
        val rawId = rawByTrackId[trackId] ?: return null
        return Stream(
            url = "android.resource://${context.packageName}/$rawId",
            mimeType = "audio/wav",
            lossless = false,
        )
    }
}

