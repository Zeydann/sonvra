package app.sonvra.innertube

import app.sonvra.core.data.settings.SettingsRepository
import app.sonvra.core.data.source.SourceRegistry
import app.sonvra.core.domain.ImportMatchStatus
import app.sonvra.core.domain.ImportReviewItem
import app.sonvra.core.domain.ImportSkipReason
import app.sonvra.core.domain.ImportSource
import app.sonvra.core.domain.ImportedPlaylist
import app.sonvra.core.domain.PlaylistImportProgress
import app.sonvra.core.domain.PlaylistImportReview
import app.sonvra.core.domain.PlaylistImportWriter
import app.sonvra.core.domain.PlaylistImporter
import app.sonvra.core.domain.PlaylistRepository
import app.sonvra.core.domain.RemotePlaylistSummary
import app.sonvra.core.domain.ResyncMode
import app.sonvra.core.domain.SourceError
import app.sonvra.core.domain.SourceResult
import app.sonvra.core.domain.SourceType
import app.sonvra.core.domain.Track
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Strictly read-only YouTube Music library & playlist importer backed by the
 * isolated InnerTube client and browser session.
 *
 * Video id = track id (exact match). Unavailable, private, deleted, or
 * non-music items are reported as [ImportMatchStatus.NOT_FOUND] with an
 * explicit [ImportSkipReason] instead of being dropped silently. Writes go
 * strictly one-way into local Sonvra playlists via [PlaylistImportWriter].
 */
@Singleton
class InnerTubePlaylistImporter @Inject constructor(
    private val client: InnerTubeClient,
    private val sessions: YouTubeWebSessionManager,
    private val registry: SourceRegistry,
    private val settings: SettingsRepository,
    private val repository: PlaylistRepository,
) : PlaylistImporter {

    override val kind: ImportSource = ImportSource.YOUTUBE_MUSIC_WEB

    override val canListAccountPlaylists: Boolean = true

    override suspend fun listPlaylists(): SourceResult<List<RemotePlaylistSummary>> {
        val sourceId = targetSourceId() ?: return disabled()
        val cookies = sessions.activeCookieHeader() ?: return unauthorized()

        val result = client.browseAuthenticated(
            cookieHeader = cookies,
            browseId = InnerTubeConfig.BROWSE_LIKED_PLAYLISTS,
            onSetCookies = sessions::mergeResponseCookies,
        )
        return when (result) {
            is SourceResult.Success -> {
                val parsed = InnerTubeParsers.parseLibraryPlaylists(result.value, sourceId).toMutableList()
                // Ensure Liked Songs (LM) is always listed even if the library
                // grid omitted the auto-playlist tile in a given region.
                if (parsed.none { it.id == LIKED_SONGS_ID }) {
                    fetchLikedSongsSummary(cookies, sourceId)?.let { parsed.add(0, it) }
                } else {
                    val idx = parsed.indexOfFirst { it.id == LIKED_SONGS_ID }
                    if (idx > 0) {
                        val liked = parsed.removeAt(idx)
                        parsed.add(0, liked)
                    }
                }
                SourceResult.Success(parsed.distinctBy { it.id })
            }
            is SourceResult.Failed -> {
                if (result.error is SourceError.Unauthorized) sessions.markExpired()
                result
            }
            is SourceResult.Missing -> SourceResult.Success(emptyList())
        }
    }

    override suspend fun review(
        remotePlaylistId: String,
        onProgress: (PlaylistImportProgress) -> Unit,
    ): SourceResult<PlaylistImportReview> {
        val sourceId = targetSourceId() ?: return disabled()
        val cookies = sessions.activeCookieHeader() ?: return unauthorized()
        val cleanId = remotePlaylistId.trim()
        if (cleanId.isBlank()) {
            return SourceResult.Failed(SourceError.InvalidInput("Missing playlist id"))
        }

        val isLiked = cleanId == LIKED_SONGS_ID ||
            cleanId == InnerTubeConfig.BROWSE_LIKED_MUSIC_PLAYLIST ||
            cleanId == InnerTubeConfig.BROWSE_LIKED_VIDEOS
        val browseId = when {
            isLiked -> InnerTubeConfig.BROWSE_LIKED_MUSIC_PLAYLIST
            cleanId.startsWith("VL") -> cleanId
            else -> "VL$cleanId"
        }

        var firstResponse = client.browseAuthenticated(
            cookieHeader = cookies,
            browseId = browseId,
            onSetCookies = sessions::mergeResponseCookies,
        )
        if (firstResponse is SourceResult.Failed) {
            if (firstResponse.error is SourceError.Unauthorized) sessions.markExpired()
            return firstResponse
        }
        var firstPage = (firstResponse as? SourceResult.Success)?.value?.let {
            InnerTubeParsers.parsePlaylistPage(it, sourceId, startPosition = 0)
        } ?: return SourceResult.Failed(SourceError.Unavailable("Could not read playlist"))

        // Fallback to FEmusic_liked_videos if VLLM returned an empty page.
        if (isLiked && firstPage.items.isEmpty()) {
            val fallbackCookies = sessions.activeCookieHeader() ?: cookies
            val fallback = client.browseAuthenticated(
                cookieHeader = fallbackCookies,
                browseId = InnerTubeConfig.BROWSE_LIKED_VIDEOS,
                onSetCookies = sessions::mergeResponseCookies,
            )
            if (fallback is SourceResult.Success) {
                firstPage = InnerTubeParsers.parsePlaylistPage(fallback.value, sourceId, startPosition = 0)
            }
        }

        val allEntries = mutableListOf<InnerTubeParsers.InnerTubePlaylistTrack>()
        allEntries += firstPage.items
        var title = firstPage.title
        var artworkUri = firstPage.artworkUri
        var continuation = firstPage.continuation
        var pageNumber = 1
        onProgress(PlaylistImportProgress.Fetching(page = pageNumber, items = allEntries.size))

        while (!continuation.isNullOrBlank() && pageNumber < MAX_PAGES) {
            currentCoroutineContext().ensureActive()
            val latestCookies = sessions.activeCookieHeader() ?: return unauthorized()
            val nextResult = client.browseAuthenticated(
                cookieHeader = latestCookies,
                continuation = continuation,
                onSetCookies = sessions::mergeResponseCookies,
            )
            when (nextResult) {
                is SourceResult.Success -> {
                    val page = InnerTubeParsers.parsePlaylistPage(
                        root = nextResult.value,
                        sourceId = sourceId,
                        startPosition = allEntries.size,
                    )
                    if (title.isNullOrBlank()) title = page.title
                    if (artworkUri.isNullOrBlank()) artworkUri = page.artworkUri
                    allEntries += page.items
                    continuation = page.continuation.takeIf { it != continuation && page.items.isNotEmpty() }
                    pageNumber += 1
                    onProgress(PlaylistImportProgress.Fetching(page = pageNumber, items = allEntries.size))
                }
                is SourceResult.Failed -> {
                    if (nextResult.error is SourceError.Unauthorized) {
                        sessions.markExpired()
                        return nextResult
                    }
                    // Keep items fetched so far on transient continuation error only if none fetched.
                    if (allEntries.isEmpty()) return nextResult
                    break
                }
                is SourceResult.Missing -> break
            }
        }

        val reviewItems = allEntries.map { entry -> mapToReviewItem(entry, sourceId) }
        val resolvedTitle = title?.takeIf { it.isNotBlank() }
            ?: if (isLiked) DEFAULT_LIKED_TITLE else DEFAULT_PLAYLIST_TITLE

        return SourceResult.Success(
            PlaylistImportReview(
                source = kind,
                remotePlaylistId = if (isLiked) LIKED_SONGS_ID else cleanId.removePrefix("VL"),
                title = resolvedTitle,
                artworkUri = artworkUri,
                items = reviewItems,
            ),
        )
    }

    override suspend fun importNew(
        review: PlaylistImportReview,
        name: String,
        onProgress: (PlaylistImportProgress) -> Unit,
    ): SourceResult<ImportedPlaylist> {
        if (targetSourceId() == null) return disabled()
        return PlaylistImportWriter(repository).importNew(name, review, onProgress)
    }

    override suspend fun resync(
        review: PlaylistImportReview,
        playlistId: Long,
        mode: ResyncMode,
        onProgress: (PlaylistImportProgress) -> Unit,
    ): SourceResult<ImportedPlaylist> {
        if (targetSourceId() == null) return disabled()
        return PlaylistImportWriter(repository).resync(review, playlistId, mode, onProgress)
    }

    private suspend fun fetchLikedSongsSummary(
        cookies: String,
        sourceId: String,
    ): RemotePlaylistSummary? {
        val result = client.browseAuthenticated(
            cookieHeader = cookies,
            browseId = InnerTubeConfig.BROWSE_LIKED_MUSIC_PLAYLIST,
            onSetCookies = sessions::mergeResponseCookies,
        )
        val root = (result as? SourceResult.Success)?.value ?: return null
        val page = InnerTubeParsers.parsePlaylistPage(root, sourceId)
        if (page.items.isEmpty() && page.title.isNullOrBlank()) return null
        return RemotePlaylistSummary(
            id = LIKED_SONGS_ID,
            title = page.title?.takeIf { it.isNotBlank() } ?: DEFAULT_LIKED_TITLE,
            trackCount = page.items.size,
            artworkUri = page.artworkUri,
        )
    }

    private suspend fun targetSourceId(): String? {
        if (!settings.current().ytMusicEnabled) return null
        return registry.all()
            .firstOrNull { it.type == SourceType.YOUTUBE_MUSIC && it.enabled }
            ?.id
    }

    private fun disabled(): SourceResult<Nothing> =
        SourceResult.Failed(SourceError.Unsupported("YOUTUBE_DISABLED"))

    private fun unauthorized(): SourceResult<Nothing> =
        SourceResult.Failed(SourceError.Unauthorized("YOUTUBE_REAUTH"))

    internal companion object {
        const val LIKED_SONGS_ID = "LM"
        const val MAX_PAGES = 50
        const val DEFAULT_LIKED_TITLE = "Liked Music"
        const val DEFAULT_PLAYLIST_TITLE = "YouTube Music playlist"

        fun mapToReviewItem(
            entry: InnerTubeParsers.InnerTubePlaylistTrack,
            sourceId: String,
        ): ImportReviewItem {
            val base = ImportReviewItem(
                position = entry.position,
                videoId = entry.videoId.orEmpty(),
                title = entry.title,
                artist = entry.artist,
                durationMs = entry.durationMs,
                artworkUri = entry.artworkUri,
            )
            if (entry.isDeleted) {
                return base.copy(status = ImportMatchStatus.NOT_FOUND, reason = ImportSkipReason.DELETED)
            }
            if (entry.isPrivate) {
                return base.copy(status = ImportMatchStatus.NOT_FOUND, reason = ImportSkipReason.PRIVATE)
            }
            if (!entry.isAvailable || entry.videoId.isNullOrBlank()) {
                return base.copy(status = ImportMatchStatus.NOT_FOUND, reason = ImportSkipReason.UNAVAILABLE)
            }
            if (entry.isNonMusic) {
                return base.copy(status = ImportMatchStatus.NOT_FOUND, reason = ImportSkipReason.NOT_MUSIC)
            }

            val cleanArtist = entry.artist.trim()
            val track = Track(
                id = entry.videoId,
                title = entry.title,
                artist = cleanArtist.ifBlank { "Unknown artist" },
                album = entry.album,
                durationMs = entry.durationMs,
                artworkUri = entry.artworkUri,
                sourceId = sourceId,
            )
            return if (cleanArtist.isBlank()) {
                base.copy(
                    status = ImportMatchStatus.UNCERTAIN,
                    track = track,
                )
            } else {
                base.copy(
                    status = ImportMatchStatus.MATCHED,
                    track = track,
                )
            }
        }
    }
}
