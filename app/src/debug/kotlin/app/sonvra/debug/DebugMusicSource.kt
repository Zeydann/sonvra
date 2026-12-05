package app.sonvra.debug

import android.content.Context
import app.sonvra.R
import app.sonvra.core.domain.BrowseNode
import app.sonvra.core.domain.BrowsePage
import app.sonvra.core.domain.MusicSource
import app.sonvra.core.domain.QualityLevel
import app.sonvra.core.domain.SearchPage
import app.sonvra.core.domain.SourceCapabilities
import app.sonvra.core.domain.SourceError
import app.sonvra.core.domain.SourceHealth
import app.sonvra.core.domain.SourceResult
import app.sonvra.core.domain.SourceType
import app.sonvra.core.domain.StreamHandle
import app.sonvra.core.domain.Track
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Debug-only source.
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
    override val type: SourceType = SourceType.DEBUG
    override val displayName: String = "Sonvra test tones"
    override val capabilities: SourceCapabilities = SourceCapabilities(
        browse = false,
        coverArt = false,
        lossless = true,
        maxBitrateKbps = 1411,
    )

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

    override suspend fun health(): SourceHealth = SourceHealth.Ok()

    override suspend fun search(
        query: String,
        limit: Int,
        cursor: String?,
    ): SourceResult<SearchPage> {
        val matches = if (query.isBlank()) {
            tracks
        } else {
            tracks.filter { it.title.contains(query, ignoreCase = true) }
        }
        return SourceResult.Success(SearchPage(matches.take(limit)))
    }

    override suspend fun browse(node: BrowseNode): SourceResult<BrowsePage> =
        SourceResult.Failed(SourceError.Unsupported("Debug source has no browse tree"))

    override suspend fun stream(
        track: Track,
        level: QualityLevel,
    ): SourceResult<StreamHandle> {
        val rawId = rawByTrackId[track.id] ?: return SourceResult.Missing("track")
        return SourceResult.Success(
            StreamHandle(
                url = "android.resource://${context.packageName}/$rawId",
                mimeType = "audio/wav",
                codec = "pcm",
                bitrateKbps = 1_411,
                sampleRateHz = 44_100,
                bitDepth = 16,
                lossless = true,
                transcoded = false,
                durationMs = track.durationMs,
                sourceName = displayName,
            ),
        )
    }

    override suspend fun coverArt(
        coverArtId: String,
        sizePx: Int?,
    ): SourceResult<ByteArray> = SourceResult.Failed(
        SourceError.Unsupported("Debug source has no artwork"),
    )

    override suspend fun star(trackId: String, starred: Boolean): SourceResult<Unit> =
        SourceResult.Failed(SourceError.Unsupported("Debug source cannot star"))
}
