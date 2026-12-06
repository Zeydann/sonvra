package app.sonvra.source.ytmusic

import app.sonvra.core.domain.BrowseNode
import app.sonvra.core.domain.BrowsePage
import app.sonvra.core.domain.MusicSource
import app.sonvra.core.domain.QualityLevel
import app.sonvra.core.domain.SearchPage
import app.sonvra.core.domain.SourceArtwork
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
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.exceptions.ExtractionException
import org.schabi.newpipe.extractor.exceptions.HttpResponseException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.exceptions.YoutubeMusicPremiumContentException
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.services.youtube.extractors.YoutubeMusicSearchExtractor
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem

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
        synchronized(EXTRACTOR_LOCK) {
            NewPipe.init(YoutubeMusicDownloader(client))
        }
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
        sourceCall {
            val url = service.streamLHFactory.getUrl(track.id)
            val info = StreamInfo.getInfo(service, url)
            val audio = info.audioStreams
                .filter { it.isPlayableAudio() }
                .sortedBy { it.bitrateBps() }
            if (audio.isEmpty()) {
                throw ExtractionException("No playable audio stream")
            }
            val bitrates = audio.map { it.bitrateBps() }
            val index = YoutubeMusicMapper.selectAudioIndex(bitrates, level)
                ?: throw ExtractionException("No playable audio stream")
            val chosen = audio[index]
            StreamHandle(
                url = chosen.url.orEmpty(),
                mimeType = chosen.format?.mimeType,
                codec = chosen.codecLabel(),
                bitrateKbps = chosen.bitrateBps().takeIf { it > 0 }?.div(1_000),
                sampleRateHz = chosen.sampleRateOrNull(),
                bitDepth = null,
                lossless = false,
                transcoded = false,
                durationMs = info.duration.takeIf { it > 0 }?.times(1_000),
                sourceName = displayName,
            )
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
            val request = Request.Builder().url(coverArtId).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw HttpResponseException(
                    org.schabi.newpipe.extractor.downloader.Response(
                        response.code,
                        response.message,
                        response.headers.toMultimap(),
                        "",
                        request.url.toString(),
                    ),
                )
                response.body.bytes()
            }
        }
    }

    override suspend fun star(trackId: String, starred: Boolean): SourceResult<Unit> =
        SourceResult.Failed(SourceError.Unsupported("Starring"))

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
        val EXTRACTOR_LOCK = Any()
        const val HEALTH_QUERY = "music"
        const val UNKNOWN_ARTIST = "YouTube Music"
    }
}
