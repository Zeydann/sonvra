package app.sonvra.core.data.library

import app.sonvra.core.domain.Album
import app.sonvra.core.domain.Artist
import app.sonvra.core.domain.LOCAL_SOURCE_ID
import app.sonvra.core.domain.Track

internal fun LibraryTrackEntity.toDomain(): Track = Track(
    id = id,
    title = title,
    artist = artist,
    album = album.ifBlank { null },
    albumId = albumId.toString(),
    durationMs = durationMs,
    artworkUri = artworkUri,
    mimeType = mimeType,
    sourceId = LOCAL_SOURCE_ID,
    isFavorite = isFavorite,
    dateAddedSeconds = dateAddedSeconds,
)

internal fun LibraryTrackWithStats.toDomain(): Track =
    track.toDomain().copy(
        playCount = playCount,
        lastPlayedAtMs = lastPlayedAtMs,
    )

internal fun RecentPlayRow.toDomain(): Track = Track(
    id = sourceTrackId,
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    artworkUri = artworkUri,
    mimeType = mimeType,
    sourceId = sourceId,
    playCount = playCount,
    lastPlayedAtMs = lastPlayedAtMs,
)

internal fun AlbumRow.toDomain(): Album = Album(
    id = id.toString(),
    title = album,
    artist = artist.orEmpty(),
    artworkUri = artworkUri,
    trackCount = trackCount,
)

internal fun ArtistRow.toDomain(): Artist = Artist(
    id = name,
    name = name,
    artworkUri = artworkUri,
    trackCount = trackCount,
)

internal fun FavoriteTrackEntity.toDomain(): Track = Track(
    id = trackId,
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    artworkUri = artworkUri,
    mimeType = mimeType,
    sourceId = sourceId,
    isFavorite = true,
)

internal fun Track.toFavoriteEntity(addedAtMs: Long): FavoriteTrackEntity =
    FavoriteTrackEntity(
        sourceId = sourceId,
        trackId = id,
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        artworkUri = artworkUri,
        mimeType = mimeType,
        addedAtMs = addedAtMs,
    )

internal fun ScannedTrack.toEntity(scanToken: Long, isFavorite: Boolean): LibraryTrackEntity =
    LibraryTrackEntity(
        id = id,
        mediaId = mediaId,
        title = title,
        artist = artist,
        album = album,
        albumId = albumId,
        trackNumber = trackNumber,
        durationMs = durationMs,
        mimeType = mimeType,
        artworkUri = artworkUri,
        dateAddedSeconds = dateAddedSeconds,
        isFavorite = isFavorite,
        lastSeenScan = scanToken,
    )
