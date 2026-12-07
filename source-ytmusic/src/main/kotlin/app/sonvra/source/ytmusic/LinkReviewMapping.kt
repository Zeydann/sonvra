package app.sonvra.source.ytmusic

import app.sonvra.core.domain.ImportMatchStatus
import app.sonvra.core.domain.ImportReviewItem
import app.sonvra.core.domain.ImportSkipReason
import app.sonvra.core.domain.SourceArtwork
import app.sonvra.core.domain.Track
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.stream.ContentAvailability
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType

/**
 * Turns an extractor playlist entry into a review row. Kept outside the
 * importer so the rules can be pinned without a network round trip.
 */
internal fun StreamInfoItem.toImportReviewItem(
    position: Int,
    videoId: String,
    sourceId: String,
): ImportReviewItem {
    val title = name?.trim().orEmpty()
    val artist = uploaderName?.trim().orEmpty()
    val artwork = bestThumbnailOf(thumbnails)?.let { SourceArtwork.uri(sourceId, it) }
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

/** Largest thumbnail the artwork proxy is allowed to fetch, or null. */
internal fun bestThumbnailOf(images: List<Image>?): String? =
    images.orEmpty().asSequence()
        .filter { YoutubeMusicMapper.artworkHostAllowed(it.url.orEmpty()) }
        .maxByOrNull { image -> image.width.coerceAtLeast(0).toLong() * image.height.coerceAtLeast(0) }
        ?.url

internal const val UNKNOWN_ARTIST = "YouTube Music"
