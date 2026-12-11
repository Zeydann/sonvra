package app.sonvra.innertube

import app.sonvra.core.domain.HomeDiscoveryProvider
import app.sonvra.core.domain.HomeSection
import app.sonvra.core.domain.SourceAlbum
import app.sonvra.core.domain.SourceAlbumDetail
import app.sonvra.core.domain.SourceError
import app.sonvra.core.domain.SourceResult
import app.sonvra.core.domain.Track
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Provides YouTube Music discovery shelves via the isolated InnerTube client.
 * Follows Home continuations so both signed-in and public Home feeds feel full
 * and varied rather than stopping after the first 2–3 shelves.
 */
@Singleton
class InnerTubeHomeDiscoveryProvider @Inject constructor(
    private val client: InnerTubeClient,
    private val sessions: YouTubeWebSessionManager,
) : HomeDiscoveryProvider {

    override suspend fun publicHome(sourceId: String): SourceResult<List<HomeSection>> {
        val collected = mutableListOf<HomeSection>()
        val seenTitles = mutableSetOf<String>()

        fun append(shelves: List<HomeSection>) {
            shelves.forEach { shelf ->
                val key = shelf.title?.trim()?.lowercase().orEmpty()
                if (key.isNotEmpty() && seenTitles.add(key)) {
                    collected += shelf.copy(id = "discovery:${collected.size}")
                }
            }
        }

        val homeResult = client.browsePublic(browseId = InnerTubeConfig.BROWSE_HOME)
        var continuation: String? = null
        when (homeResult) {
            is SourceResult.Success -> {
                val page = InnerTubeParsers.parseHomePage(
                    root = homeResult.value,
                    sourceId = sourceId,
                    authenticated = false,
                )
                append(page.shelves)
                continuation = page.continuation
            }
            is SourceResult.Failed -> return homeResult
            is SourceResult.Missing -> Unit
        }

        var extraPages = 0
        while (!continuation.isNullOrBlank() &&
            collected.size < MAX_PUBLIC_SHELVES &&
            extraPages < MAX_PUBLIC_CONTINUATIONS
        ) {
            val next = client.browsePublic(continuation = continuation)
            val root = (next as? SourceResult.Success)?.value ?: break
            val page = InnerTubeParsers.parseHomePage(
                root = root,
                sourceId = sourceId,
                authenticated = false,
                startIndex = collected.size,
            )
            append(page.shelves)
            continuation = page.continuation.takeIf { it != continuation }
            extraPages += 1
        }

        // Supplement signed-out Home with Explore, Charts, and New Releases so
        // users without a Google account still get a full, lively music feed.
        val supplementalBrowseIds = listOf(
            InnerTubeConfig.BROWSE_EXPLORE,
            InnerTubeConfig.BROWSE_CHARTS,
            InnerTubeConfig.BROWSE_NEW_RELEASES,
        )
        for (browseId in supplementalBrowseIds) {
            if (collected.size >= MAX_PUBLIC_SHELVES) break
            when (val extra = client.browsePublic(browseId = browseId)) {
                is SourceResult.Success -> {
                    val page = InnerTubeParsers.parseHomePage(
                        root = extra.value,
                        sourceId = sourceId,
                        authenticated = false,
                        startIndex = collected.size,
                    )
                    append(page.shelves)
                }
                is SourceResult.Failed -> if (collected.isEmpty() && browseId == InnerTubeConfig.BROWSE_EXPLORE) {
                    return extra
                }
                is SourceResult.Missing -> Unit
            }
        }

        return SourceResult.Success(collected.take(MAX_PUBLIC_SHELVES))
    }

    override suspend fun authenticatedHome(sourceId: String): SourceResult<List<HomeSection>> {
        val cookies = sessions.activeCookieHeader()
            ?: return SourceResult.Failed(SourceError.Unauthorized("Not signed in"))

        val firstResult = client.browseAuthenticated(
            cookieHeader = cookies,
            browseId = InnerTubeConfig.BROWSE_HOME,
            onSetCookies = sessions::mergeResponseCookies,
        )
        val firstRoot = when (firstResult) {
            is SourceResult.Success -> firstResult.value
            is SourceResult.Failed -> {
                if (firstResult.error is SourceError.Unauthorized) sessions.markExpired()
                return firstResult
            }
            is SourceResult.Missing -> return SourceResult.Success(emptyList())
        }

        val collected = mutableListOf<HomeSection>()
        val seenTitles = mutableSetOf<String>()

        fun append(shelves: List<HomeSection>) {
            shelves.forEach { shelf ->
                val key = shelf.title?.trim()?.lowercase().orEmpty()
                if (key.isNotEmpty() && seenTitles.add(key)) {
                    collected += shelf.copy(id = "auth:${collected.size}")
                }
            }
        }

        val firstPage = InnerTubeParsers.parseHomePage(
            root = firstRoot,
            sourceId = sourceId,
            authenticated = true,
        )
        append(firstPage.shelves)

        // Follow up to 2 Home continuations so shelves like Quick picks, Listen
        // again, Mixed for you, Forgotten favorites and Recommended albums load.
        var continuation = firstPage.continuation
        var extraPages = 0
        while (!continuation.isNullOrBlank() &&
            collected.size < MAX_AUTH_SHELVES &&
            extraPages < MAX_AUTH_CONTINUATIONS
        ) {
            val latestCookies = sessions.activeCookieHeader() ?: break
            val next = client.browseAuthenticated(
                cookieHeader = latestCookies,
                continuation = continuation,
                onSetCookies = sessions::mergeResponseCookies,
            )
            when (next) {
                is SourceResult.Success -> {
                    val page = InnerTubeParsers.parseHomePage(
                        root = next.value,
                        sourceId = sourceId,
                        authenticated = true,
                        startIndex = collected.size,
                    )
                    append(page.shelves)
                    continuation = page.continuation.takeIf { it != continuation }
                    extraPages += 1
                }
                is SourceResult.Failed -> {
                    if (next.error is SourceError.Unauthorized) {
                        sessions.markExpired()
                        return next
                    }
                    break
                }
                is SourceResult.Missing -> break
            }
        }

        return SourceResult.Success(collected.take(MAX_AUTH_SHELVES))
    }

    override suspend fun collectionDetail(
        sourceId: String,
        browseId: String,
    ): SourceResult<SourceAlbumDetail> {
        val clean = browseId.trim()
        if (clean.isBlank()) {
            return SourceResult.Failed(SourceError.InvalidInput("Missing collection id"))
        }
        val targetBrowseId = when {
            clean.startsWith("MPREb_") || clean.startsWith("VL") -> clean
            else -> "VL$clean"
        }
        val cookies = sessions.activeCookieHeader()
        val response = if (cookies != null) {
            client.browseAuthenticated(
                cookieHeader = cookies,
                browseId = targetBrowseId,
                onSetCookies = sessions::mergeResponseCookies,
            )
        } else {
            client.browsePublic(browseId = targetBrowseId)
        }
        val root = when (response) {
            is SourceResult.Success -> response.value
            is SourceResult.Failed -> return response
            is SourceResult.Missing -> return SourceResult.Missing("collection")
        }
        val page = InnerTubeParsers.parsePlaylistPage(root, sourceId)
        val tracks = page.items.mapNotNull { item ->
            val videoId = item.videoId?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            if (!item.isAvailable || item.isNonMusic) return@mapNotNull null
            Track(
                id = videoId,
                title = item.title,
                artist = item.artist.ifBlank { "Unknown artist" },
                album = item.album ?: page.title,
                durationMs = item.durationMs,
                artworkUri = item.artworkUri ?: page.artworkUri,
                sourceId = sourceId,
            )
        }
        if (tracks.isEmpty()) return SourceResult.Missing("collection")
        return SourceResult.Success(
            SourceAlbumDetail(
                album = SourceAlbum(
                    id = clean,
                    title = page.title?.takeIf { it.isNotBlank() } ?: tracks.first().title,
                    artist = tracks.first().artist,
                    artworkUri = page.artworkUri ?: tracks.first().artworkUri,
                    trackCount = tracks.size,
                ),
                tracks = tracks,
            ),
        )
    }

    private companion object {
        const val MAX_PUBLIC_SHELVES = 14
        const val MAX_PUBLIC_CONTINUATIONS = 2
        const val MAX_AUTH_SHELVES = 14
        const val MAX_AUTH_CONTINUATIONS = 3
    }
}
