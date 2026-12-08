package app.sonvra.innertube

import app.sonvra.core.data.settings.SettingsRepository
import app.sonvra.core.data.source.SourceRegistry
import app.sonvra.core.domain.QueueRadioProvider
import app.sonvra.core.domain.SourceError
import app.sonvra.core.domain.SourceResult
import app.sonvra.core.domain.SourceType
import app.sonvra.core.domain.Track
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Fetches YouTube Music's own "Up Next" / Radio track suggestions via
 * `/youtubei/v1/next` (`RDAMVM<videoId>`). Uses the signed-in session when
 * active so suggestions follow the user's YouTube Music account algorithm,
 * falling back to public related radio when signed out.
 */
@Singleton
class InnerTubeQueueRadioProvider @Inject constructor(
    private val client: InnerTubeClient,
    private val sessions: YouTubeWebSessionManager,
    private val registry: SourceRegistry,
    private val settings: SettingsRepository,
) : QueueRadioProvider {

    override suspend fun upNext(
        seedTrack: Track,
        excludeIds: Set<String>,
        limit: Int,
    ): SourceResult<List<Track>> {
        if (!settings.current().ytMusicEnabled) {
            return SourceResult.Success(emptyList())
        }
        val config = registry.config(seedTrack.sourceId)
        if (config == null || !config.enabled || config.type != SourceType.YOUTUBE_MUSIC) {
            return SourceResult.Success(emptyList())
        }
        val videoId = seedTrack.id.trim()
        if (videoId.isBlank()) return SourceResult.Success(emptyList())

        val cookies = sessions.activeCookieHeader()
        val response = if (cookies != null) {
            val authResult = client.nextAuthenticated(
                cookieHeader = cookies,
                videoId = videoId,
                playlistId = "RDAMVM$videoId",
                onSetCookies = sessions::mergeResponseCookies,
            )
            if (authResult is SourceResult.Failed && authResult.error is SourceError.Unauthorized) {
                sessions.markExpired()
                client.nextPublic(videoId = videoId, playlistId = "RDAMVM$videoId")
            } else {
                authResult
            }
        } else {
            client.nextPublic(videoId = videoId, playlistId = "RDAMVM$videoId")
        }

        return when (response) {
            is SourceResult.Success -> {
                val blocked = excludeIds + videoId
                val suggested = InnerTubeParsers.parseNextQueue(response.value, seedTrack.sourceId)
                    .filterNot { it.id in blocked }
                    .distinctBy { it.id }
                    .take(limit.coerceAtLeast(1))
                SourceResult.Success(suggested)
            }
            is SourceResult.Failed -> response
            is SourceResult.Missing -> SourceResult.Success(emptyList())
        }
    }
}
