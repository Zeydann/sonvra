package app.sonvra.source.ytmusic

import app.sonvra.core.domain.BrowseNode
import app.sonvra.core.domain.BrowsePage
import app.sonvra.core.domain.MusicSource
import app.sonvra.core.domain.QualityLevel
import app.sonvra.core.domain.SearchPage
import app.sonvra.core.domain.SourceArtwork
import app.sonvra.core.domain.SourceAlbum
import app.sonvra.core.domain.SourceAlbumDetail
import app.sonvra.core.domain.SourceCapabilities
import app.sonvra.core.domain.SourceConfig
import app.sonvra.core.domain.SourceError
import app.sonvra.core.domain.SourceHealth
import app.sonvra.core.domain.SourceResult
import app.sonvra.core.domain.SourceType
import app.sonvra.core.domain.StreamHandle
import app.sonvra.core.domain.Track
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.ExtractionException
import org.schabi.newpipe.extractor.exceptions.HttpResponseException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.exceptions.YoutubeMusicPremiumContentException
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.services.youtube.extractors.YoutubeMixPlaylistExtractor
import org.schabi.newpipe.extractor.services.youtube.extractors.YoutubeMusicSearchExtractor
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubePlaylistLinkHandlerFactory
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.VideoStream

/**
 * Public YouTube Music search and playback through NewPipe Extractor.
 *
 * Deliberately no account, cookie, OAuth or premium path: only what a logged
 * out visitor can see. This module is enabled by default and can be switched
 * off entirely from Settings, because the extractor depends on an unofficial
 * endpoint.
 */
internal class YoutubeMusicSource(
    private val config: SourceConfig,
    private val client: OkHttpClient,
) : MusicSource {

    override val id: String = config.id
    override val type: SourceType = SourceType.YOUTUBE_MUSIC
    override val displayName: String = config.displayName

    override val capabilities: SourceCapabilities = SourceCapabilities(
        search = true,
        browse = false,
        stream = true,
        coverArt = true,
        starring = false,
        lossless = false,
        download = false,
        librarySync = false,
        maxBitrateKbps = 256,
    )

    private val service = ServiceList.YouTube

    init {
        NewPipeRuntime.init(client)
    }

    override suspend fun health(): SourceHealth = withContext(Dispatchers.IO) {
        try {
            val page = searchPage(HEALTH_QUERY, limit = 1)
            if (page.tracks.isNotEmpty()) {
                SourceHealth.Ok("YouTube Music reachable")
            } else {
                SourceHealth.Unreachable("YouTube Music returned no results")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            when (val error = toSourceError(e)) {
                is SourceError.Forbidden -> SourceHealth.Rejected(error.detail.orEmpty())
                else -> SourceHealth.Unreachable(error.detail.orEmpty())
            }
        }
    }

    override suspend fun warmUp() = withContext(Dispatchers.IO) {
        // Fetches and caches the Music client version used to build request
        // headers. Without it the first real call in a process pays the cost
        // (and once built a null header).
        runCatching { YoutubeParsingHelper.getYoutubeMusicClientVersion() }
        Unit
    }

    override suspend fun search(
        query: String,
        limit: Int,
        cursor: String?,
    ): SourceResult<SearchPage> = withContext(Dispatchers.IO) {
        sourceCall { searchPage(query, limit) }
    }

    override suspend fun browse(node: BrowseNode): SourceResult<BrowsePage> =
        SourceResult.Failed(SourceError.Unsupported("Browse"))

    override suspend fun stream(
        track: Track,
        level: QualityLevel,
    ): SourceResult<StreamHandle> = withContext(Dispatchers.IO) {
        try {
            val url = service.streamLHFactory.getUrl(track.id)
            val info = StreamInfo.getInfo(service, url)
            val durationMs = info.duration.takeIf { it > 0 }?.times(1_000)

            val progressiveAudio = info.audioStreams
                .filter { it.isPlayableAudio() }
                .sortedBy { it.bitrateBps() }
            if (progressiveAudio.isNotEmpty()) {
                val index = YoutubeMusicMapper.selectAudioIndex(
                    progressiveAudio.map { it.bitrateBps() },
                    level,
                ) ?: progressiveAudio.lastIndex
                val chosen = progressiveAudio[index]
                return@withContext SourceResult.Success(
                    StreamHandle(
                        url = chosen.url.orEmpty(),
                        mimeType = chosen.format?.mimeType,
                        codec = chosen.codecLabel(),
                        bitrateKbps = chosen.bitrateBps().takeIf { it > 0 }?.div(1_000),
                        sampleRateHz = chosen.sampleRateOrNull(),
                        bitDepth = null,
                        lossless = false,
                        transcoded = false,
                        durationMs = durationMs,
                        sourceName = displayName,
                    ),
                )
            }

            // Live stations ("Listen together") and HLS-only uploads expose an
            // HLS audio stream or manifest URL instead of progressive audio.
            val hlsAudio = info.audioStreams
                .filter { it.isHlsAudio() }
                .sortedBy { it.bitrateBps() }
            if (hlsAudio.isNotEmpty()) {
                val index = YoutubeMusicMapper.selectAudioIndex(
                    hlsAudio.map { it.bitrateBps() },
                    level,
                ) ?: hlsAudio.lastIndex
                val chosen = hlsAudio[index]
                return@withContext SourceResult.Success(
                    StreamHandle(
                        url = chosen.url.orEmpty(),
                        mimeType = HLS_MIME_TYPE,
                        codec = chosen.codecLabel() ?: "aac",
                        bitrateKbps = chosen.bitrateBps().takeIf { it > 0 }?.div(1_000),
                        sampleRateHz = chosen.sampleRateOrNull(),
                        bitDepth = null,
                        lossless = false,
                        transcoded = false,
                        durationMs = durationMs,
                        sourceName = displayName,
                    ),
                )
            }

            val hlsManifest = info.hlsUrl?.takeIf { it.isNotBlank() }
            if (hlsManifest != null) {
                return@withContext SourceResult.Success(
                    StreamHandle(
                        url = hlsManifest,
                        mimeType = HLS_MIME_TYPE,
                        codec = "aac",
                        bitrateKbps = null,
                        sampleRateHz = null,
                        bitDepth = null,
                        lossless = false,
                        transcoded = false,
                        durationMs = durationMs,
                        sourceName = displayName,
                    ),
                )
            }

            val muxedFallback = info.videoStreams
                .filter { it.isPlayableMuxed() }
                .minByOrNull { it.bitrate.takeIf { bps -> bps > 0 } ?: Int.MAX_VALUE }
            if (muxedFallback != null) {
                return@withContext SourceResult.Success(
                    StreamHandle(
                        url = muxedFallback.url.orEmpty(),
                        mimeType = muxedFallback.format?.mimeType,
                        codec = muxedFallback.format?.name,
                        bitrateKbps = muxedFallback.bitrate.takeIf { it > 0 }?.div(1_000),
                        sampleRateHz = null,
                        bitDepth = null,
                        lossless = false,
                        transcoded = false,
                        durationMs = durationMs,
                        sourceName = displayName,
                    ),
                )
            }

            SourceResult.Missing("playable audio stream")
        } catch (e: CancellationException) {
            throw e
        } catch (e: ContentNotAvailableException) {
            SourceResult.Missing(e.message ?: "track")
        } catch (e: Exception) {
            SourceResult.Failed(toSourceError(e))
        }
    }

    override suspend fun coverArt(
        coverArtId: String,
        sizePx: Int?,
    ): SourceResult<ByteArray> = withContext(Dispatchers.IO) {
        if (!YoutubeMusicMapper.artworkHostAllowed(coverArtId)) {
            return@withContext SourceResult.Failed(SourceError.InvalidInput("artwork host"))
        }
        sourceCall {
            var failure: Exception? = null
            val candidates = YoutubeMusicMapper.thumbnailCandidates(coverArtId, sizePx)
                .map { YoutubeMusicMapper.resizedArtworkUrl(it, sizePx) }
                .distinct()
            for (candidate in candidates) {
                val request = Request.Builder().url(candidate).build()
                val response = try {
                    client.newCall(request).execute()
                } catch (error: java.io.IOException) {
                    // Offline or DNS trouble: another rendition will not help.
                    throw error
                }
                response.use {
                    if (!it.isSuccessful) {
                        failure = HttpResponseException(
                            org.schabi.newpipe.extractor.downloader.Response(
                                it.code,
                                it.message,
                                it.headers.toMultimap(),
                                "",
                                request.url.toString(),
                            ),
                        )
                        return@use
                    }
                    val bytes = it.body.bytes()
                    // A placeholder rendition is worse than the smaller real one.
                    val width = JpegDimensions.width(bytes)
                    val isVideoThumb = candidate.contains("ytimg.com") && candidate.contains("/vi")
                    if (isVideoThumb && !candidate.contains("hqdefault") &&
                        width != null && width < 320
                    ) {
                        failure = HttpResponseException(
                            org.schabi.newpipe.extractor.downloader.Response(
                                it.code,
                                "placeholder rendition",
                                it.headers.toMultimap(),
                                "",
                                request.url.toString(),
                            ),
                        )
                        return@use
                    }
                    return@sourceCall bytes
                }
            }
            throw failure ?: HttpResponseException(
                org.schabi.newpipe.extractor.downloader.Response(
                    404,
                    "no artwork rendition",
                    emptyMap<String, MutableList<String>>(),
                    "",
                    coverArtId,
                ),
            )
        }
    }

    override suspend fun star(trackId: String, starred: Boolean): SourceResult<Unit> =
        SourceResult.Failed(SourceError.Unsupported("Starring"))

    /** Radio/mix for one seed track: `list=RD<videoId>`, 25 public items in practice. */
    override suspend fun mix(
        seedTrackId: String,
        limit: Int,
    ): SourceResult<List<Track>> = withContext(Dispatchers.IO) {
        sourceCall {
            YoutubeParsingHelper.getYoutubeMusicClientVersion()
            val url = "https://www.youtube.com/watch?v=$seedTrackId&list=RD$seedTrackId"
            val handler = YoutubePlaylistLinkHandlerFactory.getInstance().fromUrl(url)
            val extractor = YoutubeMixPlaylistExtractor(service, handler)
            extractor.fetchPage()
            extractor.initialPage.items
                .filterIsInstance<StreamInfoItem>()
                .mapNotNull { it.toTrack() }
                .take(limit.coerceAtLeast(1))
        }
    }

    override suspend fun searchAlbums(
        query: String,
        limit: Int,
    ): SourceResult<List<SourceAlbum>> = withContext(Dispatchers.IO) {
        sourceCall {
            YoutubeParsingHelper.getYoutubeMusicClientVersion()
            val handler = service.searchQHFactory.fromQuery(
                query,
                listOf(YoutubeSearchQueryHandlerFactory.MUSIC_ALBUMS),
                "",
            )
            val extractor = YoutubeMusicSearchExtractor(service, handler)
            extractor.fetchPage()
            extractor.initialPage.items
                .filterIsInstance<PlaylistInfoItem>()
                .mapNotNull { it.toAlbum() }
                .take(limit.coerceAtLeast(1))
        }
    }

    override suspend fun albumDetail(
        albumId: String,
    ): SourceResult<SourceAlbumDetail> = withContext(Dispatchers.IO) {
        sourceCall {
            YoutubeParsingHelper.getYoutubeMusicClientVersion()
            val info = PlaylistInfo.getInfo(
                service,
                "https://www.youtube.com/playlist?list=$albumId",
            )
            val tracks = info.relatedItems
                .filterIsInstance<StreamInfoItem>()
                .mapNotNull { it.toTrack() }
            val title = info.name
                ?.removePrefix("Album – ")
                ?.removePrefix("Album - ")
                ?.trim()
                .orEmpty()
            SourceAlbumDetail(
                album = SourceAlbum(
                    id = albumId,
                    title = title.ifBlank { UNKNOWN_ARTIST },
                    artist = info.uploaderName?.trim().orEmpty()
                        .ifBlank { tracks.firstOrNull()?.artist.orEmpty() },
                    artworkUri = bestThumbnail(info.thumbnails)
                        ?.let { SourceArtwork.uri(id, it) },
                    trackCount = tracks.size,
                ),
                tracks = tracks,
            )
        }
    }

    private fun PlaylistInfoItem.toAlbum(): SourceAlbum? {
        val playlistId = YoutubeMusicMapper.playlistIdFromUrl(url) ?: return null
        val albumTitle = name?.trim().orEmpty().ifBlank { return null }
        return SourceAlbum(
            id = playlistId,
            title = albumTitle,
            artist = uploaderName?.trim().orEmpty().ifBlank { UNKNOWN_ARTIST },
            artworkUri = bestThumbnail(thumbnails)?.let { SourceArtwork.uri(id, it) },
            trackCount = streamCount.toInt(),
        )
    }

    private fun searchPage(query: String, limit: Int): SearchPage {
        // The extractor reads a cached YouTube Music client version from a
        // static field; without this it builds a null header and fails.
        YoutubeParsingHelper.getYoutubeMusicClientVersion()
        val handler = service.searchQHFactory.fromQuery(
            query,
            listOf(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS),
            "",
        )
        val extractor = YoutubeMusicSearchExtractor(service, handler)
        extractor.fetchPage()
        val items = extractor.initialPage.items
        val tracks = items.asSequence()
            .filterIsInstance<StreamInfoItem>()
            .mapNotNull { it.toTrack() }
            .take(limit.coerceAtLeast(1))
            .toList()
        return SearchPage(tracks = tracks)
    }

    private fun StreamInfoItem.toTrack(): Track? {
        val videoId = YoutubeMusicMapper.videoIdFromUrl(url) ?: return null
        val title = name?.trim().orEmpty().ifBlank { return null }
        val thumb = bestThumbnail(thumbnails)
        return Track(
            id = videoId,
            title = title,
            artist = uploaderName?.trim().orEmpty().ifBlank { UNKNOWN_ARTIST },
            album = null,
            albumId = null,
            durationMs = duration.takeIf { it > 0 }?.times(1_000) ?: 0L,
            artworkUri = thumb?.let { SourceArtwork.uri(id, it) },
            mimeType = null,
            sourceId = id,
        )
    }

    private fun bestThumbnail(images: List<Image>): String? =
        images.asSequence()
            .filter { YoutubeMusicMapper.artworkHostAllowed(it.url.orEmpty()) }
            .maxByOrNull { image ->
                image.width.coerceAtLeast(0).toLong() * image.height.coerceAtLeast(0)
            }
            ?.url

    private fun AudioStream.isPlayableAudio(): Boolean =
        deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP &&
            !url.isNullOrBlank() &&
            format?.mimeType?.startsWith("audio/") == true

    private fun AudioStream.isHlsAudio(): Boolean =
        deliveryMethod == DeliveryMethod.HLS && !url.isNullOrBlank()

    private fun VideoStream.isPlayableMuxed(): Boolean =
        deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && !url.isNullOrBlank()

    /** YouTube sometimes reports 0 in the stream itself; the itag table has the real number. */
    private fun AudioStream.bitrateBps(): Int =
        averageBitrate.takeIf { it > 0 }
            ?: runCatching { itagItem?.averageBitrate }.getOrNull()?.takeIf { it > 0 }
            ?: 0

    private fun AudioStream.codecLabel(): String? =
        runCatching { itagItem?.codec }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: format?.name

    private fun AudioStream.sampleRateOrNull(): Int? =
        runCatching { itagItem?.sampleRate }.getOrNull()?.takeIf { it > 0 }

    private fun toSourceError(error: Exception): SourceError = when (error) {
        is ReCaptchaException -> SourceError.Forbidden(error.message ?: "Captcha required")
        is YoutubeMusicPremiumContentException ->
            SourceError.Forbidden(error.message ?: "Premium content")
        is HttpResponseException -> SourceError.Forbidden(error.message ?: "Request refused")
        is ExtractionException -> SourceError.Unavailable(error.message ?: "Extractor failed")
        is java.net.SocketTimeoutException ->
            SourceError.Timeout(error.message ?: "Timed out")
        is java.io.IOException -> SourceError.Network(error.message ?: "Network error")
        else -> SourceError.MalformedResponse(error.message ?: error.javaClass.simpleName)
    }

    private inline fun <T> sourceCall(block: () -> T): SourceResult<T> = try {
        SourceResult.Success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        SourceResult.Failed(toSourceError(e))
    }

    private companion object {
        const val HEALTH_QUERY = "music"
        const val UNKNOWN_ARTIST = "YouTube Music"
        const val HLS_MIME_TYPE = "application/x-mpegURL"
    }
}
