package app.sonvra.account.google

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
import app.sonvra.core.domain.SourceArtwork
import app.sonvra.core.domain.SourceError
import app.sonvra.core.domain.SourceResult
import app.sonvra.core.domain.SourceType
import app.sonvra.core.domain.Track
import app.sonvra.core.domain.YouTubePlaylistLinks
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Imports the signed-in channel's playlists through the official YouTube Data
 * API. The video id from YouTube is the track id, so the same row can later be
 * played through the public extractor without a second matching step.
 */
@Singleton
class YouTubePlaylistImporter @Inject constructor(
    private val data: YouTubeDataClient,
    private val registry: SourceRegistry,
    private val settings: SettingsRepository,
    private val repository: PlaylistRepository,
) : PlaylistImporter {

    override val kind: ImportSource = ImportSource.YOUTUBE_ACCOUNT

    override val canListAccountPlaylists: Boolean = true

    override suspend fun listPlaylists(): SourceResult<List<RemotePlaylistSummary>> {
        if (!allowed()) return disabled()
        val page = mutableListOf<RemotePlaylistSummary>()
        var token: String? = null
        var seenPages = 0
        do {
            currentCoroutineContext().ensureActive()
            when (val result = data.myPlaylists(token)) {
                is ApiResult.Success -> {
                    page += result.value.playlists
                    token = result.value.nextPageToken
                }
                else -> return SourceResult.Failed(result.toSourceError())
            }
            seenPages += 1
        } while (token != null && seenPages < MAX_PAGES)
        return SourceResult.Success(page.distinctBy { it.id })
    }

    override suspend fun review(
        remotePlaylistId: String,
        onProgress: (PlaylistImportProgress) -> Unit,
    ): SourceResult<PlaylistImportReview> {
        if (!allowed()) return disabled()
        val playlistId = YouTubePlaylistLinks.parseId(remotePlaylistId)
            ?: remotePlaylistId.trim().takeIf { it.isNotBlank() }
            ?: return SourceResult.Failed(SourceError.InvalidInput("Missing playlist id"))
        val sourceId = targetSourceId() ?: return disabled()

        val summary = when (val result = data.playlistInfo(playlistId)) {
            is ApiResult.Success -> result.value
            else -> return SourceResult.Failed(result.toSourceError())
        }

        val entries = mutableListOf<RemotePlaylistEntry>()
        var token: String? = null
        var pageNumber = 0
        do {
            currentCoroutineContext().ensureActive()
            when (val result = data.playlistItems(playlistId, token)) {
                is ApiResult.Success -> {
                    entries += result.value.items
                    token = result.value.nextPageToken
                }
                else -> return SourceResult.Failed(result.toSourceError())
            }
            pageNumber += 1
            onProgress(
                PlaylistImportProgress.Fetching(
                    page = pageNumber,
                    items = entries.size,
                    total = summary.trackCount.takeIf { it > 0 },
                ),
            )
        } while (token != null && pageNumber < MAX_PAGES)

        val metas = mutableMapOf<String, VideoMeta>()
        val ids = entries.map { it.videoId }.distinct()
        ids.chunked(VIDEO_BATCH).forEachIndexed { index, chunk ->
            currentCoroutineContext().ensureActive()
            when (val result = data.videos(chunk)) {
                is ApiResult.Success -> metas += result.value
                else -> return SourceResult.Failed(result.toSourceError())
            }
            onProgress(
                PlaylistImportProgress.Matching(
                    done = minOf((index + 1) * VIDEO_BATCH, ids.size),
                    total = ids.size,
                ),
            )
        }

        val items = entries.map { entry -> entry.toReviewItem(metas[entry.videoId], sourceId) }
        return SourceResult.Success(
            PlaylistImportReview(
                source = kind,
                remotePlaylistId = playlistId,
                title = summary.title.ifBlank { UNTITLED },
                artworkUri = summary.artworkUri,
                items = items,
            ),
        )
    }

    override suspend fun importNew(
        review: PlaylistImportReview,
        name: String,
        onProgress: (PlaylistImportProgress) -> Unit,
    ): SourceResult<ImportedPlaylist> {
        if (!allowed()) return disabled()
        return PlaylistImportWriter(repository).importNew(name, review, onProgress)
    }

    override suspend fun resync(
        review: PlaylistImportReview,
        playlistId: Long,
        mode: ResyncMode,
        onProgress: (PlaylistImportProgress) -> Unit,
    ): SourceResult<ImportedPlaylist> {
        if (!allowed()) return disabled()
        return PlaylistImportWriter(repository).resync(review, playlistId, mode, onProgress)
    }

    private suspend fun targetSourceId(): String? {
        if (!settings.current().ytMusicEnabled) return null
        return registry.all()
            .firstOrNull { it.type == SourceType.YOUTUBE_MUSIC && it.enabled }
            ?.id
    }

    private suspend fun allowed(): Boolean = targetSourceId() != null

    private fun disabled(): SourceResult<Nothing> =
        SourceResult.Failed(SourceError.Unsupported(YOUTUBE_DISABLED))

    private fun ApiResult<*>.toSourceError(): SourceError = when (this) {
        is ApiResult.Success -> SourceError.Unavailable("No error")
        ApiResult.Unauthorized -> SourceError.Unauthorized(YOUTUBE_REAUTH)
        ApiResult.NotConfigured -> SourceError.Unsupported(GOOGLE_NOT_CONFIGURED)
        ApiResult.QuotaExceeded -> SourceError.Forbidden(QUOTA_EXCEEDED)
        ApiResult.Missing -> SourceError.Server(404, "Not found")
        is ApiResult.Http -> SourceError.Server(code)
        ApiResult.Timeout -> SourceError.Timeout("Google took too long")
        ApiResult.Network -> SourceError.Network("No connection to Google")
        ApiResult.Malformed -> SourceError.MalformedResponse("Google returned an unexpected answer")
    }

    private companion object {
        const val VIDEO_BATCH = 50
        const val MAX_PAGES = 200
        const val UNTITLED = "YouTube playlist"
        const val YOUTUBE_DISABLED = "YOUTUBE_DISABLED"
        const val GOOGLE_NOT_CONFIGURED = "GOOGLE_NOT_CONFIGURED"
        const val QUOTA_EXCEEDED = "QUOTA_EXCEEDED"
        const val YOUTUBE_REAUTH = "YOUTUBE_REAUTH"
    }
}

/** YouTube's `videoCategoryId` for Music; anything else is not importable. */
internal const val YOUTUBE_MUSIC_CATEGORY = "10"

/**
 * Maps one playlist entry plus its video metadata to a review row. The YouTube
 * video id becomes the track id, so playback later resolves it through the
 * public extractor. A null category means the app cannot tell whether it is
 * music, which is reported as [ImportMatchStatus.UNCERTAIN] rather than
 * silently dropped or silently accepted.
 */
internal fun RemotePlaylistEntry.toReviewItem(
    meta: VideoMeta?,
    sourceId: String,
): ImportReviewItem {
    val base = ImportReviewItem(
        position = position,
        videoId = videoId,
        title = title,
        artist = artist,
        artworkUri = thumbnailUrl,
    )
    if (meta == null) {
        return base.copy(status = ImportMatchStatus.NOT_FOUND, reason = ImportSkipReason.UNAVAILABLE)
    }
    if (meta.privacyStatus == "private") {
        return base.copy(status = ImportMatchStatus.NOT_FOUND, reason = ImportSkipReason.PRIVATE)
    }
    if (meta.uploadStatus != null && meta.uploadStatus != "processed") {
        return base.copy(status = ImportMatchStatus.NOT_FOUND, reason = ImportSkipReason.UNAVAILABLE)
    }
    val artwork = (meta.thumbnailUrl ?: thumbnailUrl)
        ?.let { SourceArtwork.uri(sourceId, it) }
    val track = Track(
        id = videoId,
        title = meta.title.ifBlank { title },
        artist = meta.artist.ifBlank { artist },
        durationMs = meta.durationMs,
        artworkUri = artwork,
        sourceId = sourceId,
    )
    return when {
        meta.categoryId == null -> base.copy(
            title = track.title,
            artist = track.artist,
            durationMs = track.durationMs,
            artworkUri = track.artworkUri,
            status = ImportMatchStatus.UNCERTAIN,
            track = track,
        )
        meta.categoryId != YOUTUBE_MUSIC_CATEGORY -> base.copy(
            status = ImportMatchStatus.NOT_FOUND,
            reason = ImportSkipReason.NOT_MUSIC,
        )
        else -> base.copy(
            title = track.title,
            artist = track.artist,
            durationMs = track.durationMs,
            artworkUri = track.artworkUri,
            status = ImportMatchStatus.MATCHED,
            track = track,
        )
    }
}
