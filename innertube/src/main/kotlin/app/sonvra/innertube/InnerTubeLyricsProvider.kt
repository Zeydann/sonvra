package app.sonvra.innertube

import app.sonvra.core.data.settings.SettingsRepository
import app.sonvra.core.data.source.SourceRegistry
import app.sonvra.core.domain.LyricsProvider
import app.sonvra.core.domain.LyricsProviderResult
import app.sonvra.core.domain.LyricsQuery
import app.sonvra.core.domain.SourceError
import app.sonvra.core.domain.SourceResult
import app.sonvra.core.domain.SourceType
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Fetches YouTube Music's own track lyrics (`MPLYt_...` via `/youtubei/v1/next`
 * + `/youtubei/v1/browse`). Matches strictly by the track's YouTube video id,
 * covering regional and live tracks absent from LRCLIB or KuGou.
 */
@Singleton
class InnerTubeLyricsProvider @Inject constructor(
    private val client: InnerTubeClient,
    private val sessions: YouTubeWebSessionManager,
    private val registry: SourceRegistry,
    private val settings: SettingsRepository,
) : LyricsProvider {

    override val id: String = PROVIDER_ID
    override val priority: Int = 30

    override suspend fun lookup(query: LyricsQuery): LyricsProviderResult {
        if (!settings.current().ytMusicEnabled) return LyricsProviderResult.NotFound
        val videoId = query.trackId.trim()
        if (videoId.isBlank() || query.sourceId.isBlank()) return LyricsProviderResult.NotFound
        val config = registry.config(query.sourceId)
        if (config == null || !config.enabled || config.type != SourceType.YOUTUBE_MUSIC) {
            return LyricsProviderResult.NotFound
        }

        val cookies = sessions.activeCookieHeader()
        val nextResponse = if (cookies != null) {
            val auth = client.nextAuthenticated(
                cookieHeader = cookies,
                videoId = videoId,
                onSetCookies = sessions::mergeResponseCookies,
            )
            if (auth is SourceResult.Failed && auth.error is SourceError.Unauthorized) {
                sessions.markExpired()
                client.nextPublic(videoId = videoId)
            } else {
                auth
            }
        } else {
            client.nextPublic(videoId = videoId)
        }

        val nextRoot = when (nextResponse) {
            is SourceResult.Success -> nextResponse.value
            is SourceResult.Failed -> return LyricsProviderResult.Failure(
                nextResponse.error.detail ?: "YouTube Music lyrics lookup failed",
            )
            is SourceResult.Missing -> return LyricsProviderResult.NotFound
        }

        val browseId = InnerTubeParsers.parseLyricsBrowseId(nextRoot)
            ?: return LyricsProviderResult.NotFound

        val latestCookies = sessions.activeCookieHeader()
        val browseResponse = if (latestCookies != null) {
            val auth = client.browseAuthenticated(
                cookieHeader = latestCookies,
                browseId = browseId,
                onSetCookies = sessions::mergeResponseCookies,
            )
            if (auth is SourceResult.Failed && auth.error is SourceError.Unauthorized) {
                sessions.markExpired()
                client.browsePublic(browseId = browseId)
            } else {
                auth
            }
        } else {
            client.browsePublic(browseId = browseId)
        }

        val browseRoot = when (browseResponse) {
            is SourceResult.Success -> browseResponse.value
            is SourceResult.Failed -> return LyricsProviderResult.Failure(
                browseResponse.error.detail ?: "YouTube Music lyrics browse failed",
            )
            is SourceResult.Missing -> return LyricsProviderResult.NotFound
        }

        val lyrics = InnerTubeParsers.parseLyricsBrowse(browseRoot, PROVIDER_ID)
            ?: return LyricsProviderResult.NotFound
        return LyricsProviderResult.Found(lyrics)
    }

    companion object {
        const val PROVIDER_ID = "ytmusic"
    }
}
