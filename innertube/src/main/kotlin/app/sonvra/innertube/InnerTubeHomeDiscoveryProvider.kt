package app.sonvra.innertube

import app.sonvra.core.domain.HomeDiscoveryProvider
import app.sonvra.core.domain.HomeSection
import app.sonvra.core.domain.SourceError
import app.sonvra.core.domain.SourceResult
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Provides YouTube Music discovery shelves via the isolated InnerTube client.
 * Public shelves never send cookies; authenticated shelves use the stored
 * browser session, merge rotated cookies, and transition cleanly to re-auth on
 * rejection.
 */
@Singleton
class InnerTubeHomeDiscoveryProvider @Inject constructor(
    private val client: InnerTubeClient,
    private val sessions: YouTubeWebSessionManager,
) : HomeDiscoveryProvider {

    override suspend fun publicHome(sourceId: String): SourceResult<List<HomeSection>> {
        val homeResult = client.browsePublic(browseId = InnerTubeConfig.BROWSE_HOME)
        when (homeResult) {
            is SourceResult.Success -> {
                val shelves = InnerTubeParsers.parseHomeShelves(
                    root = homeResult.value,
                    sourceId = sourceId,
                    authenticated = false,
                )
                if (shelves.isNotEmpty()) {
                    return SourceResult.Success(shelves.take(MAX_PUBLIC_SHELVES))
                }
            }
            is SourceResult.Failed -> return homeResult
            is SourceResult.Missing -> Unit
        }

        // Some regions return an empty anonymous FEmusic_home; fall back to
        // public Explore so discovery still has real charts/releases.
        return when (val explore = client.browsePublic(browseId = InnerTubeConfig.BROWSE_EXPLORE)) {
            is SourceResult.Success -> SourceResult.Success(
                InnerTubeParsers.parseHomeShelves(
                    root = explore.value,
                    sourceId = sourceId,
                    authenticated = false,
                ).take(MAX_PUBLIC_SHELVES),
            )
            is SourceResult.Failed -> explore
            is SourceResult.Missing -> SourceResult.Success(emptyList())
        }
    }

    override suspend fun authenticatedHome(sourceId: String): SourceResult<List<HomeSection>> {
        val cookies = sessions.activeCookieHeader()
            ?: return SourceResult.Failed(SourceError.Unauthorized("Not signed in"))
        val result = client.browseAuthenticated(
            cookieHeader = cookies,
            browseId = InnerTubeConfig.BROWSE_HOME,
            onSetCookies = sessions::mergeResponseCookies,
        )
        return when (result) {
            is SourceResult.Success -> {
                val shelves = InnerTubeParsers.parseHomeShelves(
                    root = result.value,
                    sourceId = sourceId,
                    authenticated = true,
                ).take(MAX_AUTH_SHELVES)
                SourceResult.Success(shelves)
            }
            is SourceResult.Failed -> {
                if (result.error is SourceError.Unauthorized) {
                    sessions.markExpired()
                }
                result
            }
            is SourceResult.Missing -> SourceResult.Success(emptyList())
        }
    }

    private companion object {
        const val MAX_PUBLIC_SHELVES = 6
        const val MAX_AUTH_SHELVES = 8
    }
}
