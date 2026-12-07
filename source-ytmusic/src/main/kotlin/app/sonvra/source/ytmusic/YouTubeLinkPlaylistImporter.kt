package app.sonvra.source.ytmusic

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
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.exceptions.ExtractionException
import org.schabi.newpipe.extractor.exceptions.HttpResponseException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.stream.ContentAvailability
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType

/**
 * Imports a public playlist from a pasted link through the same unofficial
 * extractor the search screen already uses. No account, no cookies: only what
 * a logged-out visitor can see, and only after the YouTube Music source is
 * enabled. The video id is kept as the track id so playback goes through the
 * normal [app.sonvra.core.domain.MusicSource] path.
 */
class YouTubeLinkPlaylistImporter(
    client: OkHttpClient,
    private val registry: SourceRegistry,
    private val settings: SettingsRepository,
    private val repository: PlaylistRepository,
) : PlaylistImporter {

    init {
        NewPipeRuntime.init(client)
    }

    override val kind: ImportSource = ImportSource.YOUTUBE_PUBLIC_LINK

    override val canListAccountPlaylists: Boolean = false

    override suspend fun listPlaylists(): SourceResult<List<RemotePlaylistSummary>> =
        SourceResult.Failed(SourceError.Unsupported("Paste a playlist link instead"))

    override suspend fun review(
        remotePlaylistId: String,
        onProgress: (PlaylistImportProgress) -> Unit,
    ): SourceResult<PlaylistImportReview> = withContext(Dispatchers.IO) {
        if (!allowed()) return@withContext disabled()
        val playlistId = YouTubePlaylistLinks.parseId(remotePlaylistId)
            ?: remotePlaylistId.trim().takeIf { YouTubePlaylistLinks.canonicalUrl(it) != null }
            ?: return@withContext SourceResult.Failed(SourceError.InvalidInput(BAD_PLAYLIST_LINK))
        val url = YouTubePlaylistLinks.canonicalUrl(playlistId)
            ?: return@withContext SourceResult.Failed(SourceError.InvalidInput(BAD_PLAYLIST_LINK))
        val sourceId = targetSourceId() ?: return@withContext disabled()

        try {
            val info = PlaylistInfo.getInfo(ServiceList.YouTube, url)
            val entries = mutableListOf<StreamInfoItem>()
            entries += info.relatedItems.filterIsInstance<StreamInfoItem>()
            var page = info.nextPage
            var pageNumber = 1
            onProgress(
                PlaylistImportProgress.Fetching(
                    page = pageNumber,
                    items = entries.size,
                    total = info.streamCount.toInt().takeIf { it > 0 },
                ),
            )
            while (org.schabi.newpipe.extractor.Page.isValid(page) && pageNumber < MAX_PAGES) {
                currentCoroutineContext().ensureActive()
                val more = PlaylistInfo.getMoreItems(ServiceList.YouTube, url, page)
                entries += more.items.filterIsInstance<StreamInfoItem>()
                page = more.nextPage
                pageNumber += 1
                onProgress(
                    PlaylistImportProgress.Fetching(
                        page = pageNumber,
                        items = entries.size,
                        total = info.streamCount.toInt().takeIf { it > 0 },
                    ),
                )
            }

            val seen = mutableSetOf<String>()
            val items = entries.mapIndexedNotNull { index, item ->
                val videoId = YoutubeMusicMapper.videoIdFromUrl(item.url) ?: return@mapIndexedNotNull null
                if (!seen.add(videoId)) return@mapIndexedNotNull null
                item.toReviewItem(index, videoId, sourceId)
            }
            SourceResult.Success(
                PlaylistImportReview(
                    source = kind,
                    remotePlaylistId = playlistId,
                    title = info.name?.trim().orEmpty().ifBlank { UNTITLED },
                    artworkUri = bestThumbnail(info.thumbnails)?.let { SourceArtwork.uri(sourceId, it) },
                    items = items,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            SourceResult.Failed(e.toSourceError())
        }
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

    private fun StreamInfoItem.toReviewItem(
        position: Int,
        videoId: String,
        sourceId: String,
    ): ImportReviewItem {
        val title = name?.trim().orEmpty()
        val artist = uploaderName?.trim().orEmpty()
        val artwork = bestThumbnail(thumbnails)?.let { SourceArtwork.uri(sourceId, it) }
        val base = ImportReviewItem(
            position = position,
            videoId = videoId,
            title = title,
            artist = artist.ifBlank { UNKNOWN_ARTIST },
            durationMs = duration.takeIf { it > 0 }?.times(1_000) ?: 0L,
            artworkUri = artwork,
        )
        if (title.isBlank()) {
            return base.copy(status = ImportMatchStatus.NOT_FOUND, reason = ImportSkipReason.MALFORMED)
        }
        if (contentAvailability != ContentAvailability.AVAILABLE &&
            contentAvailability != ContentAvailability.UNKNOWN
        ) {
            return base.copy(status = ImportMatchStatus.NOT_FOUND, reason = ImportSkipReason.UNAVAILABLE)
        }
        if (streamType == StreamType.LIVE_STREAM ||
            streamType == StreamType.AUDIO_LIVE_STREAM ||
            streamType == StreamType.POST_LIVE_STREAM ||
            streamType == StreamType.POST_LIVE_AUDIO_STREAM
        ) {
            return base.copy(status = ImportMatchStatus.NOT_FOUND, reason = ImportSkipReason.UNAVAILABLE)
        }
        val track = Track(
            id = videoId,
            title = title,
            artist = artist.ifBlank { UNKNOWN_ARTIST },
            durationMs = base.durationMs,
            artworkUri = artwork,
            sourceId = sourceId,
        )
        return if (artist.isBlank()) {
            base.copy(status = ImportMatchStatus.UNCERTAIN, track = track)
        } else {
            base.copy(status = ImportMatchStatus.MATCHED, track = track)
        }
    }

    private fun bestThumbnail(images: List<Image>?): String? =
        images.orEmpty().asSequence()
            .filter { YoutubeMusicMapper.artworkHostAllowed(it.url.orEmpty()) }
            .maxByOrNull { image -> image.width.coerceAtLeast(0).toLong() * image.height.coerceAtLeast(0) }
            ?.url

    private fun Exception.toSourceError(): SourceError = when (this) {
        is ReCaptchaException -> SourceError.Forbidden(message ?: "Captcha required")
        is HttpResponseException -> SourceError.Forbidden(message ?: "Request refused")
        is ExtractionException -> SourceError.Unavailable(message ?: "Extractor failed")
        is java.net.SocketTimeoutException -> SourceError.Timeout(message ?: "Timed out")
        is java.io.IOException -> SourceError.Network(message ?: "Network error")
        else -> SourceError.MalformedResponse(message ?: javaClass.simpleName)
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

    private companion object {
        const val MAX_PAGES = 200
        const val UNTITLED = "YouTube playlist"
        const val UNKNOWN_ARTIST = "YouTube Music"
        const val YOUTUBE_DISABLED = "YOUTUBE_DISABLED"
        const val BAD_PLAYLIST_LINK = "BAD_PLAYLIST_LINK"
    }
}
