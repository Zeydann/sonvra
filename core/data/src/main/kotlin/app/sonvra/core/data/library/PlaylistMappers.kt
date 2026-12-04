package app.sonvra.core.data.library

import app.sonvra.core.domain.LOCAL_SOURCE_ID
import app.sonvra.core.domain.Playlist
import app.sonvra.core.domain.PlaylistTrack
import app.sonvra.core.domain.Track

internal fun PlaylistTrackEntity.snapshotTrack(): Track = Track(
    id = sourceTrackId,
    title = title,
    artist = artist,
    album = album?.takeIf { it.isNotBlank() },
    durationMs = durationMs,
    artworkUri = artworkUri,
    mimeType = mimeType,
    sourceId = sourceId,
)

internal fun PlaylistTrackEntity.toDomain(libraryTrack: Track?): PlaylistTrack {
    val resolved = libraryTrack ?: snapshotTrack()
    return PlaylistTrack(
        entryId = id,
        playlistId = playlistId,
        // Live library metadata wins; the snapshot is only a fallback.
        track = if (libraryTrack != null) {
            resolved.copy(
                isFavorite = libraryTrack.isFavorite,
                playCount = libraryTrack.playCount,
                lastPlayedAtMs = libraryTrack.lastPlayedAtMs,
            )
        } else {
            resolved
        },
        position = position,
        // Remote sources are unknown here, so only a missing local file is
        // reported unavailable until a source can answer for itself.
        isAvailable = libraryTrack != null || sourceId != LOCAL_SOURCE_ID,
    )
}
