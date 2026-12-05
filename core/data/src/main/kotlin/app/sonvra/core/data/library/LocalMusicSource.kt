package app.sonvra.core.data.library

import app.sonvra.core.domain.BrowseNode
import app.sonvra.core.domain.BrowsePage
import app.sonvra.core.domain.LOCAL_SOURCE_ID
import app.sonvra.core.domain.LibraryRepository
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
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Audio files already on the device. Streams are MediaStore content URIs that
 * the app can read with the audio permission; nothing is copied or uploaded.
 * Quality is whatever the file already is: there is nothing to transcode and
 * nothing to upsample.
 */
@Singleton
class LocalMusicSource @Inject constructor(
    private val libraryRepository: LibraryRepository,
) : MusicSource {

    override val id: String = LOCAL_SOURCE_ID
    override val type: SourceType = SourceType.LOCAL
    override val displayName: String = "On this device"

    override val capabilities: SourceCapabilities = SourceCapabilities.LOCAL

    override suspend fun health(): SourceHealth = SourceHealth.Ok()

    override suspend fun search(
        query: String,
        limit: Int,
        cursor: String?,
    ): SourceResult<SearchPage> = SourceResult.Success(
        SearchPage(libraryRepository.searchNow(query, limit)),
    )

    override suspend fun browse(node: BrowseNode): SourceResult<BrowsePage> =
        SourceResult.Failed(SourceError.Unsupported("Local browse uses the Library tab"))

    override suspend fun stream(
        track: Track,
        level: QualityLevel,
    ): SourceResult<StreamHandle> {
        val entity = libraryRepository.track(track.id)
            ?: return SourceResult.Missing("track")
        return SourceResult.Success(
            StreamHandle(
                url = entity.id,
                mimeType = entity.mimeType,
                codec = codecOf(entity.mimeType),
                lossless = LosslessFormats.isLossless(entity.mimeType),
                transcoded = false,
                durationMs = entity.durationMs,
                sourceName = displayName,
            ),
        )
    }

    override suspend fun coverArt(
        coverArtId: String,
        sizePx: Int?,
    ): SourceResult<ByteArray> = SourceResult.Failed(
        SourceError.Unsupported("Local artwork uses the MediaStore URI"),
    )

    override suspend fun star(trackId: String, starred: Boolean): SourceResult<Unit> {
        libraryRepository.setFavorite(trackId, starred)
        return SourceResult.Success(Unit)
    }

    private fun codecOf(mimeType: String?): String? = when (mimeType?.lowercase()) {
        "audio/flac", "audio/x-flac" -> "flac"
        "audio/mpeg" -> "mp3"
        "audio/mp4", "audio/aac" -> "aac"
        "audio/ogg" -> "vorbis"
        "audio/opus" -> "opus"
        "audio/wav", "audio/x-wav", "audio/wave" -> "pcm"
        "audio/alac", "audio/x-alac" -> "alac"
        "audio/aiff", "audio/x-aiff" -> "pcm"
        else -> null
    }
}
