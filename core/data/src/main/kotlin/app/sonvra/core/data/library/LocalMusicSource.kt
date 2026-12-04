package app.sonvra.core.data.library

import app.sonvra.core.domain.LOCAL_SOURCE_ID
import app.sonvra.core.domain.LibraryRepository
import app.sonvra.core.domain.MusicSource
import app.sonvra.core.domain.Quality
import app.sonvra.core.domain.SourceHealth
import app.sonvra.core.domain.Stream
import app.sonvra.core.domain.Track
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Audio files already on the device. Streams are MediaStore content URIs that
 * the app can read with the audio permission; nothing is copied or uploaded.
 */
@Singleton
class LocalMusicSource @Inject constructor(
    private val libraryRepository: LibraryRepository,
) : MusicSource {

    override val id: String = LOCAL_SOURCE_ID
    override val displayName: String = "On this device"

    /**
     * The library may hold FLAC, WAV or ALAC files. Per-track lossless state is
     * still derived from the real MIME type, so lossy files are never reported
     * as lossless.
     */
    override val canServeLossless: Boolean = true

    override suspend fun health(): SourceHealth = SourceHealth.OK

    override suspend fun search(query: String, limit: Int): List<Track> =
        libraryRepository.searchNow(query, limit)

    override suspend fun stream(trackId: String, quality: Quality): Stream? {
        val track = libraryRepository.track(trackId) ?: return null
        return Stream(
            url = track.id,
            mimeType = track.mimeType,
            lossless = LosslessFormats.isLossless(track.mimeType),
        )
    }
}
